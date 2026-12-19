import {
  handleAdminDocumentUrl,
  handleAdminDocuments,
  handleAdminProperties,
  handleAdminPropertyDecision,
  handleAdminPropertyReview,
  handleAdminVerificationDecision,
  handleAdminVerifications,
  handleAdminUserStatus,
  handleAdminUsers,
  handleAdminSendMessage,
  handleAdminMessages,
  handleMyMessages,
  renderAdminPage,
} from "./admin";
import { authenticate } from "./auth";
import {
  ValidationError,
  errorResponse,
  failureEnvelope,
  jsonResponse,
  successEnvelope,
} from "./errors";
import {
  handleMediaFinalize,
  handleMediaUploadUrl,
  handleVerificationFinalize,
  handleVerificationUploadUrl,
} from "./media";
// admin handlers are imported from ./admin
import { handleBookingStatus } from "./bookingStatus";
import { handleMigrateBase64 } from "./migration";
import { handleCreateBookingRequest } from "./freeBookings";
import {
  handleCancelListing,
  handleResubmitListing,
} from "./listingLifecycle";
import {
  handleGetListingPayment,
  handleListingPaymentIntent,
  handleListingPriceAdjustment,
} from "./listingPayments";
import {
  handleTestNotification,
  processNotificationsOutbox,
} from "./fcm";
import { handleChapaWebhook, handleGetPayment, handlePaymentIntent } from "./payments";
import { handleAdminDeleteReview, handleSubmitReview } from "./reviews";
import type { AuthContext, Env, HealthData } from "./types";

interface Route {
  method: "GET" | "POST";
  pattern: RegExp;
  publicRoute?: boolean;
  handle: (params: string[], auth: AuthContext | undefined) => Promise<Response>;
}

function makeRequestId(): string {
  const bytes = crypto.getRandomValues(new Uint8Array(8));
  return Array.from(bytes, (byte) => byte.toString(16).padStart(2, "0")).join("");
}

function withRequestId(response: Response, requestId: string): Response {
  const headers = new Headers(response.headers);
  headers.set("x-request-id", requestId);
  return new Response(response.body, {
    status: response.status,
    statusText: response.statusText,
    headers,
  });
}

function decodeParam(value: string): string {
  try {
    return decodeURIComponent(value);
  } catch {
    throw new ValidationError("Invalid URL parameter.");
  }
}

function normalizePath(pathname: string): string {
  if (pathname.length <= 1) return pathname;
  return pathname.replace(/\/+$/, "");
}

function notFoundResponse(requestId: string): Response {
  return jsonResponse(
    failureEnvelope({ code: "NOT_FOUND", message: "Endpoint not found." }),
    404,
    requestId,
  );
}

function methodNotAllowedResponse(requestId: string, methods: Route["method"][]): Response {
  const unique = Array.from(new Set(methods));
  const allow = unique.join(", ");
  const message =
    unique.length === 1
      ? `Use ${unique[0]} for this endpoint.`
      : `Method not allowed. Use ${allow} for this endpoint.`;
  const response = jsonResponse(
    failureEnvelope({
      code: "VALIDATION_ERROR",
      message,
    }),
    405,
    requestId,
  );
  response.headers.set("allow", allow);
  return response;
}

function buildRoutes(request: Request, env: Env): Route[] {
  return [
    {
      method: "GET",
      pattern: /^\/health$/,
      publicRoute: true,
      handle: async () => {
        const data: HealthData = {
          ok: true,
          version: env.WORKER_VERSION || "unknown",
          environment: env.ENVIRONMENT || "dev",
        };
        return jsonResponse(successEnvelope(data));
      },
    },
    {
      method: "GET",
      pattern: /^\/admin$/,
      publicRoute: true,
      handle: async () => {
        const apiKey =
          typeof env.FIREBASE_WEB_API_KEY === "string"
            ? env.FIREBASE_WEB_API_KEY.trim()
            : "";
        return new Response(renderAdminPage(apiKey), {
          status: 200,
          headers: {
            "content-type": "text/html; charset=utf-8",
            "cache-control": "no-store",
            "x-content-type-options": "nosniff",
            "referrer-policy": "no-referrer",
            "content-security-policy": [
              "default-src 'none'",
              "base-uri 'none'",
              "form-action 'self'",
              "img-src 'self' data: https:",
              "style-src 'unsafe-inline'",
              "script-src 'unsafe-inline'",
              "connect-src 'self' https://identitytoolkit.googleapis.com https://securetoken.googleapis.com",
            ].join("; "),
          },
        });
      },
    },
    {
      method: "GET",
      pattern: /^\/admin\/verifications$/,
      handle: (_params, auth) =>
        handleAdminVerifications(auth as AuthContext, env, request),
    },
    {
      method: "POST",
      pattern: /^\/admin\/verifications\/([^/]+)\/decision$/,
      handle: (params, auth) =>
        handleAdminVerificationDecision(
          auth as AuthContext,
          env,
          params[0] ?? "",
          request,
        ),
    },
    {
      method: "GET",
      pattern: /^\/admin\/users$/,
      handle: (_params, auth) => handleAdminUsers(auth as AuthContext, env, request),
    },
    {
      method: "POST",
      pattern: /^\/admin\/users\/([^/]+)\/status$/,
      handle: (params, auth) =>
        handleAdminUserStatus(auth as AuthContext, env, params[0] ?? "", request),
    },
    {
      method: "POST",
      pattern: /^\/admin\/messages$/,
      handle: (_params, auth) => handleAdminSendMessage(auth as AuthContext, env, request),
    },
    {
      method: "GET",
      pattern: /^\/admin\/messages$/,
      handle: (_params, auth) => handleAdminMessages(auth as AuthContext, env, request),
    },
    {
      method: "GET",
      pattern: /^\/my\/messages$/,
      handle: (_params, auth) => handleMyMessages(auth as AuthContext, env),
    },
    {
      method: "GET",
      pattern: /^\/admin\/properties$/,
      handle: (_params, auth) =>
        handleAdminProperties(auth as AuthContext, env, request),
    },
    {
      method: "POST",
      pattern: /^\/admin\/properties\/([^/]+)\/decision$/,
      handle: (params, auth) =>
        handleAdminPropertyDecision(
          auth as AuthContext,
          env,
          params[0] ?? "",
          request,
        ),
    },
    {
      method: "POST",
      pattern: /^\/media\/upload-url$/,
      handle: (_params, auth) => handleMediaUploadUrl(request, auth as AuthContext, env),
    },
    {
      method: "POST",
      pattern: /^\/media\/finalize$/,
      handle: (_params, auth) => handleMediaFinalize(request, auth as AuthContext, env),
    },
    {
      method: "POST",
      pattern: /^\/verifications\/upload-url$/,
      handle: (_params, auth) => handleVerificationUploadUrl(request, auth as AuthContext, env),
    },
    {
      method: "POST",
      pattern: /^\/verifications\/finalize$/,
      handle: (_params, auth) => handleVerificationFinalize(request, auth as AuthContext, env),
    },
    {
      method: "GET",
      pattern: /^\/admin\/verifications\/([^/]+)\/documents$/,
      handle: (params, auth) => handleAdminDocuments(auth as AuthContext, env, params[0] ?? ""),
    },
    {
      method: "GET",
      pattern: /^\/admin\/verifications\/([^/]+)\/documents\/([^/]+)\/url$/,
      handle: (params, auth) =>
        handleAdminDocumentUrl(
          auth as AuthContext,
          env,
          params[0] ?? "",
          params[1] ?? "",
        ),
    },
    {
      method: "POST",
      pattern: /^\/webhooks\/chapa$/,
      publicRoute: true,
      handle: () => handleChapaWebhook(request, env),
    },
    {
      method: "POST",
      pattern: /^\/payments\/intent$/,
      handle: (_params, auth) => handlePaymentIntent(request, auth as AuthContext, env),
    },
    {
      method: "GET",
      pattern: /^\/payments\/([^/]+)$/,
      handle: (params, auth) =>
        handleGetPayment(request, auth as AuthContext, env, params[0] ?? ""),
    },
    {
      method: "POST",
      pattern: /^\/reviews$/,
      handle: (_params, auth) => handleSubmitReview(request, auth as AuthContext, env),
    },
    {
      method: "POST",
      pattern: /^\/listings\/payment\/intent$/,
      handle: (_params, auth) =>
        handleListingPaymentIntent(request, auth as AuthContext, env),
    },
    {
      method: "GET",
      pattern: /^\/listings\/payment\/([^/]+)$/,
      handle: (params, auth) =>
        handleGetListingPayment(request, auth as AuthContext, env, params[0] ?? ""),
    },
    {
      method: "POST",
      pattern: /^\/listings\/([^/]+)\/price-adjustment$/,
      handle: (params, auth) =>
        handleListingPriceAdjustment(request, auth as AuthContext, env, params[0] ?? ""),
    },
    {
      method: "POST",
      pattern: /^\/listings\/([^/]+)\/cancel$/,
      handle: (params, auth) =>
        handleCancelListing(request, auth as AuthContext, env, params[0] ?? ""),
    },
    {
      method: "POST",
      pattern: /^\/listings\/([^/]+)\/resubmit$/,
      handle: (params, auth) =>
        handleResubmitListing(request, auth as AuthContext, env, params[0] ?? ""),
    },
    {
      method: "POST",
      pattern: /^\/admin\/properties\/([^/]+)\/review$/,
      handle: (params, auth) =>
        handleAdminPropertyReview(request, auth as AuthContext, env, params[0] ?? ""),
    },
    {
      method: "POST",
      pattern: /^\/admin\/migrate\/base64$/,
      handle: (_params, auth) => handleMigrateBase64(request, auth as AuthContext, env),
    },
    {
      method: "POST",
      pattern: /^\/bookings\/request$/,
      handle: (_params, auth) =>
        handleCreateBookingRequest(request, auth as AuthContext, env),
    },
    {
      method: "POST",
      pattern: /^\/bookings\/([^/]+)\/status$/,
      handle: (params, auth) =>
        handleBookingStatus(request, auth as AuthContext, env, params[0] ?? ""),
    },
    {
      method: "POST",
      pattern: /^\/notifications\/test$/,
      handle: (_params, auth) =>
        handleTestNotification(request, auth as AuthContext, env),
    },
    {
      method: "POST",
      pattern: /^\/admin\/reviews\/([^/]+)\/([^/]+)\/delete$/,
      handle: (params, auth) =>
        handleAdminDeleteReview(auth as AuthContext, env, params[0] ?? "", params[1] ?? ""),
    },
  ];
}

async function routeRequest(request: Request, env: Env, requestId: string): Promise<Response> {
  let pathname: string;
  try {
    pathname = normalizePath(new URL(request.url).pathname);
  } catch {
    throw new ValidationError("Invalid request URL.");
  }

  const allowedMethods: Route["method"][] = [];
  for (const route of buildRoutes(request, env)) {
    const match = route.pattern.exec(pathname);
    if (!match) continue;
    if (request.method !== route.method) {
      allowedMethods.push(route.method);
      continue;
    }
    const auth = route.publicRoute ? undefined : await authenticate(request, env);
    return await route.handle(
      match.slice(1).map(decodeParam),
      auth,
    );
  }

  if (allowedMethods.length > 0) {
    return methodNotAllowedResponse(requestId, allowedMethods);
  }
  return notFoundResponse(requestId);
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const requestId = makeRequestId();
    try {
      const response = await routeRequest(request, env, requestId);
      return withRequestId(response, requestId);
    } catch (error) {
      let path = "unknown";
      try {
        path = new URL(request.url).pathname;
      } catch {
        // Keep the fallback path; the original error is still returned safely.
      }
      return withRequestId(
        errorResponse(error, {
          requestId,
          method: request.method,
          path,
        }),
        requestId,
      );
    }
  },
  async scheduled(_controller: ScheduledController, env: Env): Promise<void> {
    await processNotificationsOutbox(env);
  },
} satisfies ExportedHandler<Env>;

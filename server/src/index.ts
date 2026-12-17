import {
  handleAdminDocumentUrl,
  handleAdminDocuments,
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
import { handleGetPayment, handlePaymentIntent } from "./payments";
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

function methodNotAllowedResponse(requestId: string, method: Route["method"]): Response {
  const response = jsonResponse(
    failureEnvelope({
      code: "VALIDATION_ERROR",
      message: `Use ${method} for this endpoint.`,
    }),
    405,
    requestId,
  );
  response.headers.set("allow", method);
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
      pattern: /^\/payments\/intent$/,
      handle: (_params, auth) => handlePaymentIntent(request, auth as AuthContext, env),
    },
    {
      method: "GET",
      pattern: /^\/payments\/([^/]+)$/,
      handle: (params, auth) =>
        handleGetPayment(request, auth as AuthContext, env, params[0] ?? ""),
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

  for (const route of buildRoutes(request, env)) {
    const match = route.pattern.exec(pathname);
    if (!match) continue;
    if (request.method !== route.method) {
      return methodNotAllowedResponse(requestId, route.method);
    }
    const auth = route.publicRoute ? undefined : await authenticate(request, env);
    return await route.handle(
      match.slice(1).map(decodeParam),
      auth,
    );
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
} satisfies ExportedHandler<Env>;

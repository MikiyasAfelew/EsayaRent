import {
  ForbiddenError,
  ValidationError,
  errorResponse,
  jsonResponse,
  successEnvelope,
} from "./errors";
import { createFirestoreClient, getOAuthAccessToken } from "./firebase";
import type { AuthContext, Env, FirestoreDocument } from "./types";

const MAX_TITLE_LEN = 120;
const MAX_BODY_LEN = 240;
const MAX_OUTBOX_BATCH = 25;
const MAX_RETRIES = 3;

export type NotificationEventType =
  | "CHAT_MESSAGE"
  | "ADMIN_MESSAGE"
  | "BOOKING_STATUS"
  | "VERIFICATION_DECISION"
  | "LISTING_REVIEW"
  | "PRICE_ALERT";

export interface NotificationPayload {
  userId: string;
  eventType: NotificationEventType;
  title: string;
  body: string;
  /** Safe IDs only — never include document URLs, ID numbers, or secrets. */
  data?: Record<string, string>;
}

function sanitizeText(value: unknown, maxLen: number): string {
  if (typeof value !== "string") return "";
  return value.trim().slice(0, maxLen);
}

/** Filters payload data to safe short identifier strings only. */
function sanitizeData(raw?: Record<string, string>): Record<string, string> {
  const out: Record<string, string> = {};
  if (!raw) return out;
  for (const [key, value] of Object.entries(raw)) {
    if (!/^[a-zA-Z0-9_]{1,40}$/.test(key)) continue;
    if (typeof value !== "string") continue;
    const lowerKey = key.toLowerCase();
    // Never leak URLs, tokens, or secret-like fields in push payloads.
    if (lowerKey.includes("url") || lowerKey.includes("token") || lowerKey.includes("secret")) {
      continue;
    }
    if (/^https?:\/\//i.test(value) || value.startsWith("data:")) continue;
    out[key] = value.slice(0, 128);
  }
  return out;
}

function isInvalidTokenError(status: number, bodyText: string): boolean {
  if (status === 404) return true;
  if (status === 400 && /INVALID_ARGUMENT|registration token/i.test(bodyText)) return true;
  return /UNREGISTERED|NotRegistered/i.test(bodyText);
}

/** Writes a notification record to `notifications_outbox` for reliable delivery/retry. */
export async function enqueueNotification(
  env: Env,
  payload: NotificationPayload,
): Promise<string> {
  const firestore = createFirestoreClient(env);
  const id = Array.from(crypto.getRandomValues(new Uint8Array(12)), (b) =>
    b.toString(16).padStart(2, "0"),
  ).join("");
  const now = Date.now();
  const doc: FirestoreDocument = {
    userId: payload.userId,
    eventType: payload.eventType,
    title: sanitizeText(payload.title, MAX_TITLE_LEN),
    body: sanitizeText(payload.body, MAX_BODY_LEN),
    data: sanitizeData(payload.data),
    status: "PENDING",
    attempts: 0,
    createdAt: now,
    updatedAt: now,
  };
  await firestore.patchDocument(`notifications_outbox/${id}`, doc);
  return id;
}

/**
 * Sends a notification via FCM HTTP v1 to all tokens registered under
 * `users/{userId}/devices`. Removes invalid/expired tokens automatically.
 */
export async function sendFcmNotification(
  env: Env,
  payload: NotificationPayload,
): Promise<{ sent: number; failed: number; removedTokens: number }> {
  const projectId = env.FCM_PROJECT_ID || env.FIREBASE_PROJECT_ID;
  if (!projectId) {
    return { sent: 0, failed: 0, removedTokens: 0 };
  }

  const firestore = createFirestoreClient(env);
  const devices = await firestore.queryCollection(`users/${payload.userId}/devices`, {
    limit: 20,
  });
  if (devices.length === 0) {
    return { sent: 0, failed: 0, removedTokens: 0 };
  }

  const accessToken = await getOAuthAccessToken(env);
  const url = `https://fcm.googleapis.com/v1/projects/${encodeURIComponent(projectId)}/messages:send`;
  const title = sanitizeText(payload.title, MAX_TITLE_LEN);
  const body = sanitizeText(payload.body, MAX_BODY_LEN);
  const data = {
    eventType: payload.eventType,
    ...sanitizeData(payload.data),
  };

  let sent = 0;
  let failed = 0;
  let removedTokens = 0;

  for (const device of devices) {
    const token =
      typeof device.data.token === "string" && device.data.token.trim().length > 0
        ? device.data.token.trim()
        : device.id;
    if (!token) continue;

    try {
      const response = await fetch(url, {
        method: "POST",
        headers: {
          authorization: `Bearer ${accessToken}`,
          "content-type": "application/json",
        },
        body: JSON.stringify({
          message: {
            token,
            notification: { title, body },
            data,
          },
        }),
      });

      if (response.ok) {
        sent += 1;
        continue;
      }

      const errorText = await response.text().catch(() => "");
      if (isInvalidTokenError(response.status, errorText)) {
        await firestore.commit([
          {
            delete: `projects/${env.FIREBASE_PROJECT_ID}/databases/(default)/documents/users/${payload.userId}/devices/${device.id}`,
          },
        ]);
        removedTokens += 1;
      } else {
        failed += 1;
      }
    } catch {
      failed += 1;
    }
  }

  return { sent, failed, removedTokens };
}

/** Cron worker: drains pending entries from `notifications_outbox`. */
export async function processNotificationsOutbox(env: Env): Promise<number> {
  const firestore = createFirestoreClient(env);
  const pending = await firestore.queryCollection("notifications_outbox", {
    whereEquals: { field: "status", value: "PENDING" },
    limit: MAX_OUTBOX_BATCH,
  });

  let processed = 0;
  for (const { id, data } of pending) {
    const userId = typeof data.userId === "string" ? data.userId : "";
    const attempts =
      typeof data.attempts === "number" && Number.isFinite(data.attempts) ? data.attempts : 0;
    if (!userId || attempts >= MAX_RETRIES) {
      await firestore.patchDocument(
        `notifications_outbox/${id}`,
        { status: "FAILED", updatedAt: Date.now() },
        ["status", "updatedAt"],
      );
      continue;
    }

    const result = await sendFcmNotification(env, {
      userId,
      eventType: (typeof data.eventType === "string"
        ? data.eventType
        : "CHAT_MESSAGE") as NotificationEventType,
      title: typeof data.title === "string" ? data.title : "RentEasy",
      body: typeof data.body === "string" ? data.body : "",
      data:
        typeof data.data === "object" && data.data !== null
          ? (data.data as Record<string, string>)
          : undefined,
    });

    const nextStatus =
      result.failed === 0 ? "SENT" : attempts + 1 >= MAX_RETRIES ? "FAILED" : "PENDING";
    await firestore.patchDocument(
      `notifications_outbox/${id}`,
      { status: nextStatus, attempts: attempts + 1, updatedAt: Date.now() },
      ["status", "attempts", "updatedAt"],
    );
    processed += 1;
  }
  return processed;
}

/** POST /notifications/test — admin-only endpoint to verify FCM delivery on a device. */
export async function handleTestNotification(
  request: Request,
  auth: AuthContext,
  env: Env,
): Promise<Response> {
  try {
    if (!auth.admin) {
      throw new ForbiddenError("Admin claim required.");
    }
    let parsed: unknown;
    try {
      parsed = await request.json();
    } catch {
      throw new ValidationError("The request body must be valid JSON.");
    }
    const body = (parsed ?? {}) as Record<string, unknown>;
    const userId = typeof body.userId === "string" ? body.userId.trim() : auth.uid;
    const title = sanitizeText(body.title, MAX_TITLE_LEN) || "RentEasy Test";
    const message =
      sanitizeText(body.body, MAX_BODY_LEN) || "Push notifications are working.";

    const result = await sendFcmNotification(env, {
      userId,
      eventType: "CHAT_MESSAGE",
      title,
      body: message,
      data: { senderId: auth.uid },
    });
    return jsonResponse(successEnvelope({ userId, ...result }));
  } catch (error) {
    return errorResponse(error);
  }
}

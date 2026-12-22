import {
  NotFoundError,
  ValidationError,
  errorResponse,
  jsonResponse,
  successEnvelope,
} from "../errors";
import { enqueueNotification, sendFcmNotification } from "../fcm";
import { createFirestoreClient } from "../firebase";
import { randomAuditId, readJsonObject, requireAdmin, stringField, toAuditRecord } from "./common";
import type { AuthContext, Env, FirestoreDocument } from "../types";

interface AdminMessageItem {
  id: string;
  userId: string;
  userName: string;
  userEmail: string;
  subject: string;
  message: string;
  fromName: string;
  createdAt: number;
  read: boolean;
}

function parseMessage(body: Record<string, unknown>) {
  const userId = typeof body.userId === "string" ? body.userId.trim() : "";
  const subject = typeof body.subject === "string" ? body.subject.trim() : "";
  const message = typeof body.message === "string" ? body.message.trim() : "";
  if (!userId) throw new ValidationError("Select a user.");
  if (!subject) throw new ValidationError("Subject is required.");
  if (!message) throw new ValidationError("Message is required.");
  if (subject.length > 120) throw new ValidationError("Subject is too long.");
  if (message.length > 2000) throw new ValidationError("Message is too long.");
  return { userId, subject, message };
}

function toMessageItem(id: string, data: FirestoreDocument): AdminMessageItem {
  return {
    id,
    userId: stringField(data, "userId"),
    userName: stringField(data, "userName"),
    userEmail: stringField(data, "userEmail"),
    subject: stringField(data, "subject"),
    message: stringField(data, "message"),
    fromName: stringField(data, "fromName") || "RentEasy",
    createdAt: typeof data.createdAt === "number" ? data.createdAt : 0,
    read: data.read === true,
  };
}

export async function handleAdminSendMessage(
  auth: AuthContext,
  env: Env,
  request: Request,
): Promise<Response> {
  try {
    requireAdmin(auth);
    const body = await readJsonObject(request);
    const { userId, subject, message } = parseMessage(body);

    const firestore = createFirestoreClient(env);
    const user = await firestore.getDocument(`users/${userId}`);
    if (!user) throw new NotFoundError("User not found.");

    const now = Date.now();
    const id = randomAuditId();
    const data: FirestoreDocument = {
      userId,
      userName: stringField(user, "fullName") || stringField(user, "name") || "User",
      userEmail: stringField(user, "email"),
      subject,
      message,
      fromName: "RentEasy",
      createdAt: now,
      read: false,
      sentBy: auth.uid,
    };

    await firestore.patchDocument(`admin_messages/${id}`, data);
    await firestore.patchDocument(`admin_audit_logs/${randomAuditId()}`, toAuditRecord({
      action: "ADMIN_MESSAGE_SENT",
      adminId: auth.uid,
      targetType: "user",
      targetId: userId,
      reason: subject,
      createdAt: new Date(now).toISOString(),
    }));

    const notifPayload = {
      userId,
      eventType: "ADMIN_MESSAGE" as const,
      title: `RentEasy: ${subject}`,
      body: message,
      data: { messageId: id, sender: "RentEasy" },
    };
    let pushSent = 0;
    try {
      const pushResult = await sendFcmNotification(env, notifPayload);
      pushSent = pushResult.sent;
      if (pushSent === 0) {
        await enqueueNotification(env, notifPayload);
      }
    } catch {
      try {
        await enqueueNotification(env, notifPayload);
      } catch {
        // Message is already saved in admin_messages for in-app retrieval.
      }
    }

    return jsonResponse(successEnvelope({ id, userId, sent: true, pushSent, fromName: "RentEasy" }));
  } catch (error) {
    return errorResponse(error);
  }
}

export async function handleAdminMessages(
  auth: AuthContext,
  env: Env,
  request: Request,
): Promise<Response> {
  try {
    requireAdmin(auth);
    const url = new URL(request.url);
    const userId = (url.searchParams.get("userId") || "").trim();
    const firestore = createFirestoreClient(env);

    const rows = userId
      ? await firestore.queryCollection("admin_messages", {
          whereEquals: { field: "userId", value: userId },
          limit: 100,
        })
      : await firestore.queryCollection("admin_messages", { limit: 100 });

    const messages = rows
      .map(({ id, data }) => toMessageItem(id, data))
      .sort((a, b) => b.createdAt - a.createdAt);

    return jsonResponse(successEnvelope({ messages }));
  } catch (error) {
    return errorResponse(error);
  }
}

export async function handleMyMessages(
  auth: AuthContext,
  env: Env,
): Promise<Response> {
  try {
    const firestore = createFirestoreClient(env);
    const rows = await firestore.queryCollection("admin_messages", {
      whereEquals: { field: "userId", value: auth.uid },
      limit: 100,
    });
    const messages = rows
      .map(({ id, data }) => toMessageItem(id, data))
      .sort((a, b) => b.createdAt - a.createdAt);
    return jsonResponse(successEnvelope({ messages }));
  } catch (error) {
    return errorResponse(error);
  }
}

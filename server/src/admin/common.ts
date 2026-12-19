import { ForbiddenError, ValidationError } from "../errors";
import { createFirestoreClient } from "../firebase";
import type { AuthContext, Env, FirestoreDocument } from "../types";

export const MAX_REASON_LENGTH = 500;
export const ADMIN_LIST_LIMIT = 200;

export function requireAdmin(auth: AuthContext): void {
  if (!auth.admin) {
    throw new ForbiddenError("Admin claim required.");
  }
}

export function requireUidParam(uid: string): string {
  const value = typeof uid === "string" ? uid.trim() : "";
  if (!value || value.includes("/") || value.includes("..") || value.includes("?") || value.includes("#")) {
    throw new ValidationError("Invalid user id.");
  }
  return value;
}

export async function readJsonObject(request: Request): Promise<Record<string, unknown>> {
  let parsed: unknown;
  try {
    parsed = await request.json();
  } catch {
    throw new ValidationError("The request body must be valid JSON.");
  }
  if (typeof parsed !== "object" || parsed === null || Array.isArray(parsed)) {
    throw new ValidationError("The request body must be a JSON object.");
  }
  return parsed as Record<string, unknown>;
}

export function stringField(document: FirestoreDocument, field: string): string {
  const value = document[field];
  return typeof value === "string" ? value : "";
}

export function numberField(document: FirestoreDocument, field: string, fallback = 0): number {
  const value = document[field];
  return typeof value === "number" && Number.isFinite(value) ? value : fallback;
}

export function boolField(document: FirestoreDocument, field: string): boolean {
  return document[field] === true;
}

export function safeImageValue(value: unknown): string | undefined {
  if (typeof value !== "string") return undefined;
  const trimmed = value.trim();
  if (trimmed.startsWith("data:image/") || trimmed.startsWith("https://")) {
    return trimmed;
  }
  return undefined;
}

export function randomAuditId(): string {
  const bytes = crypto.getRandomValues(new Uint8Array(16));
  return Array.from(bytes, (byte) => byte.toString(16).padStart(2, "0")).join("");
}

export interface AuditLogWrite {
  action: string;
  adminId: string;
  targetType: string;
  targetId: string;
  reason?: string;
  slot?: string;
  createdAt: string;
}

export function toAuditRecord(log: AuditLogWrite): FirestoreDocument {
  const record: FirestoreDocument = {
    action: log.action,
    adminId: log.adminId,
    targetType: log.targetType,
    targetId: log.targetId,
    createdAt: log.createdAt,
  };
  if (log.reason) record.reason = log.reason;
  if (log.slot) record.slot = log.slot;
  return record;
}

export async function writeAuditLog(env: Env, log: AuditLogWrite): Promise<void> {
  const firestore = createFirestoreClient(env);
  await firestore.patchDocument(`admin_audit_logs/${randomAuditId()}`, toAuditRecord(log));
}

export function parseListStatus(
  request: Request,
  allowed: Set<string>,
  defaultStatus: string,
): string | undefined {
  const raw = new URL(request.url).searchParams.get("status");
  if (raw === null || raw.trim() === "") return defaultStatus;
  const normalized = raw.trim().toUpperCase();
  if (normalized === "ALL") return undefined;
  if (!allowed.has(normalized)) {
    throw new ValidationError("Invalid status filter.");
  }
  return normalized;
}

export function parseDecisionBody(body: Record<string, unknown>): {
  decision: "APPROVE" | "REJECT";
  reason?: string;
} {
  const rawDecision =
    typeof body.decision === "string" ? body.decision.trim().toUpperCase() : "";
  let decision: "APPROVE" | "REJECT";
  if (rawDecision === "APPROVE" || rawDecision === "APPROVED") {
    decision = "APPROVE";
  } else if (rawDecision === "REJECT" || rawDecision === "REJECTED") {
    decision = "REJECT";
  } else {
    throw new ValidationError("decision must be APPROVE or REJECT.");
  }

  const rawReason = typeof body.reason === "string" ? body.reason.trim() : "";
  if (decision === "REJECT" && rawReason.length === 0) {
    throw new ValidationError("A rejection reason is required.");
  }
  if (rawReason.length > MAX_REASON_LENGTH) {
    throw new ValidationError(`reason must be ${MAX_REASON_LENGTH} characters or fewer.`);
  }
  return {
    decision,
    reason: rawReason.length > 0 ? rawReason : undefined,
  };
}

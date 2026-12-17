import {
  ForbiddenError,
  NotFoundError,
  ValidationError,
  WorkerError,
  errorResponse,
  jsonResponse,
  successEnvelope,
} from "./errors";
import { createFirestoreClient } from "./firebase";
import {
  DEFAULT_DOWNLOAD_URL_TTL_SECONDS,
  createStorage,
  getBuckets,
} from "./supabase";
import type {
  AdminDocument,
  AdminDocumentsData,
  AuthContext,
  Env,
  FirestoreDocument,
  SignedUrlData,
  VerificationSlot,
} from "./types";

const VERIFICATION_SLOTS: readonly VerificationSlot[] = [
  "ID_FRONT",
  "ID_BACK",
  "SELFIE",
  "OWNERSHIP_PROOF",
];

const VERIFICATION_DOCUMENT_VIEWED = "VERIFICATION_DOCUMENT_VIEWED";
const AUDIT_TARGET_TYPE = "verification";
const OBJECT_KEY_ID_LENGTH = 32;

/** Mirrors the plan's `admin_audit_logs/{id}` fields. Exported for decision routes. */
export interface AuditLogWrite {
  action: string;
  adminId: string;
  targetType: string;
  targetId: string;
  reason?: string;
  slot?: VerificationSlot;
  createdAt: string;
}

function requireAdmin(auth: AuthContext): void {
  if (!auth.admin) {
    throw new ForbiddenError("Admin claim required.");
  }
}

function requireUidParam(uid: string): string {
  const value = typeof uid === "string" ? uid.trim() : "";
  if (!value || value.includes("/") || value.includes("..") || value.includes("?") || value.includes("#")) {
    throw new ValidationError("Invalid user id.");
  }
  return value;
}

function parseSlotParam(slot: string): VerificationSlot {
  const normalized = (typeof slot === "string" ? slot.trim() : "").toUpperCase();
  if (!VERIFICATION_SLOTS.includes(normalized as VerificationSlot)) {
    throw new ValidationError("slot is not a supported verification document.");
  }
  return normalized as VerificationSlot;
}

function escapeRegExp(value: string): string {
  return value.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
}

function isValidVerificationKey(objectKey: string, uid: string, slot: VerificationSlot): boolean {
  if (
    typeof objectKey !== "string" ||
    objectKey.startsWith("/") ||
    objectKey.includes("..") ||
    objectKey.includes("?") ||
    objectKey.includes("#")
  ) {
    return false;
  }
  const pattern = new RegExp(
    `^verifications/${escapeRegExp(uid)}/${slot}/[0-9a-f]{${OBJECT_KEY_ID_LENGTH}}\\.(jpg|png|webp)$`,
  );
  return pattern.test(objectKey);
}

function asRecord(value: unknown): Record<string, unknown> | null {
  if (typeof value !== "object" || value === null || Array.isArray(value)) return null;
  return value as Record<string, unknown>;
}

function readDocuments(verification: FirestoreDocument, uid: string): AdminDocument[] {
  const stored = asRecord(verification.documents);
  if (!stored) return [];

  const documents: AdminDocument[] = [];
  for (const slot of VERIFICATION_SLOTS) {
    const entry = asRecord(stored[slot]);
    if (!entry) continue;
    const objectKey = entry.objectKey;
    if (!isValidVerificationKey(String(objectKey ?? ""), uid, slot)) {
      throw new WorkerError(
        "INTERNAL_ERROR",
        500,
        "Stored verification document path is invalid.",
      );
    }
    documents.push({
      slot,
      objectKey: String(objectKey),
      createdAt: typeof entry.createdAt === "string" ? entry.createdAt : "",
    });
  }

  return documents.sort((a, b) => b.createdAt.localeCompare(a.createdAt));
}

function findObjectKey(documents: AdminDocument[], slot: VerificationSlot): string {
  const document = documents.find((item) => item.slot === slot);
  if (!document) {
    throw new NotFoundError("That verification document was not found.");
  }
  return document.objectKey;
}

function randomAuditId(): string {
  const bytes = crypto.getRandomValues(new Uint8Array(16));
  return Array.from(bytes, (byte) => byte.toString(16).padStart(2, "0")).join("");
}

/** Writes one immutable audit record. Decision routes should call this after a successful write. */
export async function writeAuditLog(env: Env, log: AuditLogWrite): Promise<void> {
  const record: FirestoreDocument = {
    action: log.action,
    adminId: log.adminId,
    targetType: log.targetType,
    targetId: log.targetId,
    createdAt: log.createdAt,
  };
  if (log.reason) record.reason = log.reason;
  if (log.slot) record.slot = log.slot;

  const firestore = createFirestoreClient(env);
  await firestore.patchDocument(`admin_audit_logs/${randomAuditId()}`, record);
}

/** GET /admin/verifications/{uid}/documents — admin-only metadata list, no URLs. */
export async function handleAdminDocuments(
  auth: AuthContext,
  env: Env,
  uidParam: string,
): Promise<Response> {
  try {
    requireAdmin(auth);
    const uid = requireUidParam(uidParam);
    const firestore = createFirestoreClient(env);
    const verification = await firestore.getDocument(`verifications/${uid}`);
    if (!verification) {
      throw new NotFoundError("Verification record not found.");
    }

    const data: AdminDocumentsData = { documents: readDocuments(verification, uid) };
    return jsonResponse(successEnvelope(data));
  } catch (error) {
    return errorResponse(error);
  }
}

/** GET /admin/verifications/{uid}/documents/{slot}/url — short-lived signed URL + audit. */
export async function handleAdminDocumentUrl(
  auth: AuthContext,
  env: Env,
  uidParam: string,
  slotParam: string,
): Promise<Response> {
  try {
    requireAdmin(auth);
    const uid = requireUidParam(uidParam);
    const slot = parseSlotParam(slotParam);
    const firestore = createFirestoreClient(env);
    const verification = await firestore.getDocument(`verifications/${uid}`);
    if (!verification) {
      throw new NotFoundError("Verification record not found.");
    }

    const objectKey = findObjectKey(readDocuments(verification, uid), slot);
    const buckets = getBuckets(env);
    const storage = createStorage(env);
    if (!(await storage.objectExists(buckets.private, objectKey))) {
      throw new NotFoundError("That verification document was not found.");
    }

    const url = await storage.createDownloadUrl(
      buckets.private,
      objectKey,
      DEFAULT_DOWNLOAD_URL_TTL_SECONDS,
    );
    await writeAuditLog(env, {
      action: VERIFICATION_DOCUMENT_VIEWED,
      adminId: auth.uid,
      targetType: AUDIT_TARGET_TYPE,
      targetId: uid,
      slot,
      createdAt: new Date().toISOString(),
    });

    const data: SignedUrlData = {
      url,
      expiresInSeconds: DEFAULT_DOWNLOAD_URL_TTL_SECONDS,
    };
    return jsonResponse(successEnvelope(data));
  } catch (error) {
    return errorResponse(error);
  }
}

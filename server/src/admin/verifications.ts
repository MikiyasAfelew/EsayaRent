import {
  NotFoundError,
  ValidationError,
  WorkerError,
  errorResponse,
  jsonResponse,
  successEnvelope,
} from "../errors";
import { createFirestoreClient } from "../firebase";
import {
  DEFAULT_DOWNLOAD_URL_TTL_SECONDS,
  createStorage,
  getBuckets,
} from "../supabase";
import {
  ADMIN_LIST_LIMIT,
  numberField,
  parseDecisionBody,
  parseListStatus,
  randomAuditId,
  readJsonObject,
  requireAdmin,
  requireUidParam,
  safeImageValue,
  stringField,
  toAuditRecord,
  writeAuditLog,
} from "./common";
import type {
  AdminDocument,
  AdminDocumentsData,
  AdminVerificationDecisionData,
  AdminVerificationListItem,
  AdminVerificationsData,
  AuthContext,
  Env,
  FirestoreDocument,
  SignedUrlData,
  VerificationSlot,
} from "../types";

const VERIFICATION_SLOTS: readonly VerificationSlot[] = [
  "ID_FRONT",
  "ID_BACK",
  "SELFIE",
  "OWNERSHIP_PROOF",
  "BUSINESS_LICENSE",
];

const VERIFICATION_STATUS_FILTERS = new Set(["PENDING_REVIEW", "APPROVED", "REJECTED"]);
const VERIFICATION_DOCUMENT_VIEWED = "VERIFICATION_DOCUMENT_VIEWED";
const AUDIT_TARGET_TYPE = "verification";
const OBJECT_KEY_ID_LENGTH = 32;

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
    const objectKey = String(entry.objectKey ?? "");
    if (!isValidVerificationKey(objectKey, uid, slot)) {
      throw new WorkerError("INTERNAL_ERROR", 500, "Stored verification document path is invalid.");
    }
    documents.push({
      slot,
      objectKey,
      createdAt: typeof entry.createdAt === "string" ? entry.createdAt : "",
    });
  }
  return documents.sort((a, b) => b.createdAt.localeCompare(a.createdAt));
}

function findObjectKey(documents: AdminDocument[], slot: VerificationSlot): string {
  const document = documents.find((item) => item.slot === slot);
  if (!document) throw new NotFoundError("That verification document was not found.");
  return document.objectKey;
}

function readInlineDocuments(verification: FirestoreDocument): AdminVerificationListItem["documents"] {
  const documents: AdminVerificationListItem["documents"] = {};
  const idFront = safeImageValue(verification.idFrontUrl);
  const idBack = safeImageValue(verification.idBackUrl);
  const selfie = safeImageValue(verification.selfieUrl);
  const ownershipProof = safeImageValue(verification.ownershipProofUrl);
  const businessLicense = safeImageValue(verification.businessLicenseUrl);
  if (idFront) documents.idFront = idFront;
  if (idBack) documents.idBack = idBack;
  if (selfie) documents.selfie = selfie;
  if (ownershipProof) documents.ownershipProof = ownershipProof;
  if (businessLicense) documents.businessLicense = businessLicense;
  return documents;
}

export async function handleAdminDocuments(auth: AuthContext, env: Env, uidParam: string): Promise<Response> {
  try {
    requireAdmin(auth);
    const uid = requireUidParam(uidParam);
    const firestore = createFirestoreClient(env);
    const verification = await firestore.getDocument(`verifications/${uid}`);
    if (!verification) throw new NotFoundError("Verification record not found.");
    const data: AdminDocumentsData = { documents: readDocuments(verification, uid) };
    return jsonResponse(successEnvelope(data));
  } catch (error) {
    return errorResponse(error);
  }
}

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
    if (!verification) throw new NotFoundError("Verification record not found.");

    const objectKey = findObjectKey(readDocuments(verification, uid), slot);
    const buckets = getBuckets(env);
    const storage = createStorage(env);
    if (!(await storage.objectExists(buckets.private, objectKey))) {
      throw new NotFoundError("That verification document was not found.");
    }

    const url = await storage.createDownloadUrl(buckets.private, objectKey, DEFAULT_DOWNLOAD_URL_TTL_SECONDS);
    await writeAuditLog(env, {
      action: VERIFICATION_DOCUMENT_VIEWED,
      adminId: auth.uid,
      targetType: AUDIT_TARGET_TYPE,
      targetId: uid,
      slot,
      createdAt: new Date().toISOString(),
    });
    const data: SignedUrlData = { url, expiresInSeconds: DEFAULT_DOWNLOAD_URL_TTL_SECONDS };
    return jsonResponse(successEnvelope(data));
  } catch (error) {
    return errorResponse(error);
  }
}

function readStoredSlots(verification: FirestoreDocument, uid: string): VerificationSlot[] {
  const stored = asRecord(verification.documents);
  if (!stored) return [];
  const slots: VerificationSlot[] = [];
  for (const slot of VERIFICATION_SLOTS) {
    const entry = asRecord(stored[slot]);
    if (!entry) continue;
    const objectKey = String(entry.objectKey ?? "");
    if (isValidVerificationKey(objectKey, uid, slot)) {
      slots.push(slot);
    }
  }
  return slots;
}

export async function handleAdminVerifications(auth: AuthContext, env: Env, request: Request): Promise<Response> {
  try {
    requireAdmin(auth);
    const statusFilter = parseListStatus(request, VERIFICATION_STATUS_FILTERS, "PENDING_REVIEW");
    const firestore = createFirestoreClient(env);
    const rows = await firestore.queryCollection("verifications", {
      whereEquals: statusFilter ? { field: "status", value: statusFilter } : undefined,
      limit: ADMIN_LIST_LIMIT,
    });

    const verifications: AdminVerificationListItem[] = rows
      .map(({ id, data }) => {
        const item: AdminVerificationListItem = {
          uid: id,
          userName: stringField(data, "userName"),
          userEmail: stringField(data, "userEmail"),
          isOwner: data.isOwner === true,
          status: stringField(data, "status"),
          submittedAt: numberField(data, "submittedAt"),
          documents: readInlineDocuments(data),
          storedSlots: readStoredSlots(data, id),
        };
        const reviewedAt = numberField(data, "reviewedAt", Number.NaN);
        if (Number.isFinite(reviewedAt)) item.reviewedAt = reviewedAt;
        const rejectionReason = stringField(data, "rejectionReason");
        if (rejectionReason) item.rejectionReason = rejectionReason;
        return item;
      })
      .sort((a, b) => a.submittedAt - b.submittedAt);

    const data: AdminVerificationsData = { verifications };
    return jsonResponse(successEnvelope(data));
  } catch (error) {
    return errorResponse(error);
  }
}

export async function handleAdminVerificationDecision(
  auth: AuthContext,
  env: Env,
  uidParam: string,
  request: Request,
): Promise<Response> {
  try {
    requireAdmin(auth);
    const uid = requireUidParam(uidParam);
    const { decision, reason } = parseDecisionBody(await readJsonObject(request));
    const firestore = createFirestoreClient(env);
    const verification = await firestore.getDocument(`verifications/${uid}`);
    if (!verification) throw new NotFoundError("Verification record not found.");
    if (stringField(verification, "status") !== "PENDING_REVIEW") {
      throw new ValidationError("This verification is not awaiting review.");
    }

    const approved = decision === "APPROVE";
    const isOwner = verification.isOwner === true;
    const status = approved ? "APPROVED" : "REJECTED";
    const verificationLevel = approved ? (isOwner ? "FULLY_VERIFIED" : "ID_VERIFIED") : "BASIC";
    const reviewedAt = Date.now();

    const verificationUpdate: FirestoreDocument = { status, reviewedAt, reviewedBy: auth.uid };
    if (!approved && reason) verificationUpdate.rejectionReason = reason;
    const userUpdate: FirestoreDocument = { verificationLevel };
    if (approved && isOwner) userUpdate.isOwner = true;

    await firestore.commitPatches([
      { path: `verifications/${uid}`, data: verificationUpdate },
      { path: `users/${uid}`, data: userUpdate },
      {
        path: `admin_audit_logs/${randomAuditId()}`,
        data: toAuditRecord({
          action: approved ? "VERIFICATION_APPROVED" : "VERIFICATION_REJECTED",
          adminId: auth.uid,
          targetType: AUDIT_TARGET_TYPE,
          targetId: uid,
          reason,
          createdAt: new Date(reviewedAt).toISOString(),
        }),
      },
    ]);

    const data: AdminVerificationDecisionData = {
      id: uid,
      status,
      verificationLevel,
      isOwner,
      ...(reason ? { reason } : {}),
    };
    return jsonResponse(successEnvelope(data));
  } catch (error) {
    return errorResponse(error);
  }
}

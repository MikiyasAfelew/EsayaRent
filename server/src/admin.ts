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
  AdminPropertyDecisionData,
  AdminPropertyListItem,
  AdminPropertiesData,
  AdminVerificationDecisionData,
  AdminVerificationListItem,
  AdminVerificationsData,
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
  "BUSINESS_LICENSE",
];

const VERIFICATION_DOCUMENT_VIEWED = "VERIFICATION_DOCUMENT_VIEWED";
const AUDIT_TARGET_TYPE = "verification";
const OBJECT_KEY_ID_LENGTH = 32;
const MAX_REASON_LENGTH = 500;
const MAX_REVIEW_IMAGES = 6;
const ADMIN_LIST_LIMIT = 50;

const VERIFICATION_STATUS_FILTERS = new Set([
  "PENDING_REVIEW",
  "APPROVED",
  "REJECTED",
]);
const PROPERTY_STATUS_FILTERS = new Set([
  "DRAFT",
  "PENDING",
  "PENDING_REVIEW",
  "CHANGES_REQUESTED",
  "APPROVED",
  "REJECTED",
  "CANCELLED",
  "AVAILABLE",
  "RESERVED",
  "RENTED",
]);
const PROPERTY_ID_PATTERN = /^[A-Za-z0-9_-]{1,128}$/;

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

function toAuditRecord(log: AuditLogWrite): FirestoreDocument {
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

/** Writes one immutable audit record. Decision routes should call this after a successful write. */
export async function writeAuditLog(env: Env, log: AuditLogWrite): Promise<void> {
  const firestore = createFirestoreClient(env);
  await firestore.patchDocument(
    `admin_audit_logs/${randomAuditId()}`,
    toAuditRecord(log),
  );
}

function requirePropertyIdParam(id: string): string {
  const value = typeof id === "string" ? id.trim() : "";
  if (!PROPERTY_ID_PATTERN.test(value)) {
    throw new ValidationError("Invalid property id.");
  }
  return value;
}

async function readJsonObject(request: Request): Promise<Record<string, unknown>> {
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

function parseDecisionBody(body: Record<string, unknown>): {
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

function parseListStatus(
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

function stringField(document: FirestoreDocument, field: string): string {
  const value = document[field];
  return typeof value === "string" ? value : "";
}

function numberField(document: FirestoreDocument, field: string, fallback = 0): number {
  const value = document[field];
  return typeof value === "number" && Number.isFinite(value) ? value : fallback;
}

/**
 * Only inline fallback data URIs and HTTPS URLs are returned to the admin browser.
 * Storage object keys are never exposed here.
 */
function safeImageValue(value: unknown): string | undefined {
  if (typeof value !== "string") return undefined;
  const trimmed = value.trim();
  if (trimmed.startsWith("data:image/") || trimmed.startsWith("https://")) {
    return trimmed;
  }
  return undefined;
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

function readInlineDocuments(
  verification: FirestoreDocument,
): AdminVerificationListItem["documents"] {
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

/** GET /admin/verifications?status=PENDING_REVIEW — admin-only review queue. */
export async function handleAdminVerifications(
  auth: AuthContext,
  env: Env,
  request: Request,
): Promise<Response> {
  try {
    requireAdmin(auth);
    const statusFilter = parseListStatus(
      request,
      VERIFICATION_STATUS_FILTERS,
      "PENDING_REVIEW",
    );
    const firestore = createFirestoreClient(env);
    const rows = await firestore.queryCollection("verifications", {
      whereEquals: statusFilter
        ? { field: "status", value: statusFilter }
        : undefined,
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

/** GET /admin/properties?status=PENDING — admin-only listing review queue. */
export async function handleAdminProperties(
  auth: AuthContext,
  env: Env,
  request: Request,
): Promise<Response> {
  try {
    requireAdmin(auth);
    const statusFilter = parseListStatus(
      request,
      PROPERTY_STATUS_FILTERS,
      "PENDING",
    );
    const firestore = createFirestoreClient(env);
    const rows = await firestore.queryCollection("properties", {
      whereEquals: statusFilter
        ? { field: "status", value: statusFilter }
        : undefined,
      limit: ADMIN_LIST_LIMIT,
    });

    const properties: AdminPropertyListItem[] = rows
      .map(({ id, data }) => {
        const rawImages = Array.isArray(data.images) ? data.images : [];
        const images = rawImages
          .map((value) => safeImageValue(value))
          .filter((value): value is string => typeof value === "string")
          .slice(0, 4);
        const item: AdminPropertyListItem = {
          id,
          title: stringField(data, "title"),
          location: stringField(data, "location"),
          district: stringField(data, "district"),
          pricePerMonth: numberField(data, "pricePerMonth"),
          currency: stringField(data, "currency") || "ETB",
          category: stringField(data, "category") || "HOUSE",
          bedrooms: numberField(data, "bedrooms"),
          bathrooms: numberField(data, "bathrooms"),
          areaM2: numberField(data, "areaM2"),
          description: stringField(data, "description"),
          ownerId: stringField(data, "ownerId"),
          ownerName: stringField(data, "ownerName"),
          status: stringField(data, "status"),
          isVerified: data.isVerified === true,
          createdAt: numberField(data, "createdAt"),
          images,
        };
        const rejectionReason = stringField(data, "rejectionReason");
        if (rejectionReason) item.rejectionReason = rejectionReason;
        item.listingPaymentStatus = stringField(data, "listingPaymentStatus") || "UNPAID";
        item.listingFeePaidTotal = numberField(data, "listingFeePaidTotal");
        const adminComment = stringField(data, "adminComment");
        if (adminComment) item.adminComment = adminComment;
        return item;
      })
      .sort((a, b) => a.createdAt - b.createdAt);

    const data: AdminPropertiesData = { properties };
    return jsonResponse(successEnvelope(data));
  } catch (error) {
    return errorResponse(error);
  }
}

/** POST /admin/verifications/{uid}/decision — approve or reject an applicant. */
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
    if (!verification) {
      throw new NotFoundError("Verification record not found.");
    }
    if (stringField(verification, "status") !== "PENDING_REVIEW") {
      throw new ValidationError("This verification is not awaiting review.");
    }

    const approved = decision === "APPROVE";
    const isOwner = verification.isOwner === true;
    const status = approved ? "APPROVED" : "REJECTED";
    const verificationLevel = approved
      ? isOwner
        ? "FULLY_VERIFIED"
        : "ID_VERIFIED"
      : "BASIC";
    const reviewedAt = Date.now();

    const verificationUpdate: FirestoreDocument = {
      status,
      reviewedAt,
      reviewedBy: auth.uid,
    };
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

/** POST /admin/properties/{id}/decision — approve or reject a listing. */
export async function handleAdminPropertyDecision(
  auth: AuthContext,
  env: Env,
  idParam: string,
  request: Request,
): Promise<Response> {
  try {
    requireAdmin(auth);
    const id = requirePropertyIdParam(idParam);
    const { decision, reason } = parseDecisionBody(await readJsonObject(request));
    const firestore = createFirestoreClient(env);
    const property = await firestore.getDocument(`properties/${id}`);
    if (!property) {
      throw new NotFoundError("Property not found.");
    }
    if (stringField(property, "status") !== "PENDING") {
      throw new ValidationError("This listing is not awaiting review.");
    }

    const approved = decision === "APPROVE";
    const status = approved ? "APPROVED" : "REJECTED";
    const isVerified = approved;
    const reviewedAt = Date.now();

    const propertyUpdate: FirestoreDocument = {
      status,
      isVerified,
      reviewedAt,
      reviewedBy: auth.uid,
    };
    if (!approved && reason) propertyUpdate.rejectionReason = reason;

    await firestore.commitPatches([
      { path: `properties/${id}`, data: propertyUpdate },
      {
        path: `admin_audit_logs/${randomAuditId()}`,
        data: toAuditRecord({
          action: approved ? "PROPERTY_APPROVED" : "PROPERTY_REJECTED",
          adminId: auth.uid,
          targetType: "property",
          targetId: id,
          reason,
          createdAt: new Date(reviewedAt).toISOString(),
        }),
      },
    ]);

    const data: AdminPropertyDecisionData = {
      id,
      status,
      isVerified,
      ...(reason ? { reason } : {}),
    };
    return jsonResponse(successEnvelope(data));
  } catch (error) {
    return errorResponse(error);
  }
}

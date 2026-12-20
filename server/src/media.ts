import {
  ForbiddenError,
  NotFoundError,
  UnauthorizedError,
  ValidationError,
  errorResponse,
  jsonResponse,
  successEnvelope,
} from "./errors";
import { createFirestoreClient } from "./firebase";
import {
  UPLOAD_URL_TTL_SECONDS,
  assertImageUpload,
  assertSafeObjectKey,
  createStorage,
  getBuckets,
} from "./supabase";
import type {
  AuthContext,
  Env,
  FirestoreDocument,
  MediaFinalizeData,
  MediaKind,
  SignedUploadData,
  VerificationFinalizeData,
  VerificationSlot,
} from "./types";

const MEDIA_KINDS = new Set<string>(["AVATAR", "PROPERTY_PHOTO"]);
const VERIFICATION_SLOTS = new Set<string>([
  "ID_FRONT",
  "ID_BACK",
  "SELFIE",
  "OWNERSHIP_PROOF",
  "BUSINESS_LICENSE",
]);

const DOCUMENT_ID_PATTERN = /^[A-Za-z0-9_-]{1,128}$/;
const RANDOM_ID_BYTES = 16;
const OBJECT_KEY_ID_LENGTH = RANDOM_ID_BYTES * 2;

function escapeRegExp(value: string): string {
  return value.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
}

function randomObjectId(): string {
  const bytes = crypto.getRandomValues(new Uint8Array(RANDOM_ID_BYTES));
  return Array.from(bytes, (byte) => byte.toString(16).padStart(2, "0")).join("");
}

function extensionFor(contentType: string): "jpg" | "png" | "webp" {
  if (contentType === "image/png") return "png";
  if (contentType === "image/webp") return "webp";
  return "jpg";
}

function requirePlainObject(value: unknown, field = "body"): Record<string, unknown> {
  if (typeof value !== "object" || value === null || Array.isArray(value)) {
    throw new ValidationError(`The request ${field} must be a JSON object.`);
  }
  return value as Record<string, unknown>;
}

async function readJsonObject(request: Request): Promise<Record<string, unknown>> {
  let parsed: unknown;
  try {
    parsed = await request.json();
  } catch {
    throw new ValidationError("The request body must be valid JSON.");
  }
  return requirePlainObject(parsed);
}

function requireString(value: unknown, field: string): string {
  if (typeof value !== "string" || value.trim().length === 0) {
    throw new ValidationError(`${field} is required.`);
  }
  return value.trim();
}

function requirePositiveInteger(value: unknown, field: string): number {
  if (typeof value !== "number" || !Number.isFinite(value) || !Number.isInteger(value) || value <= 0) {
    throw new ValidationError(`${field} must be a positive whole number.`);
  }
  return value;
}

function requireDocumentId(value: unknown, field: string): string {
  const id = requireString(value, field);
  if (!DOCUMENT_ID_PATTERN.test(id)) {
    throw new ValidationError(`${field} contains invalid characters.`);
  }
  return id;
}

function optionalDocumentId(value: unknown, field: string): string | null {
  if (value === undefined || value === null) return null;
  return requireDocumentId(value, field);
}

function safeUid(uid: string): string {
  if (!uid || uid.includes("/") || uid.includes("..") || uid.includes("?") || uid.includes("#")) {
    throw new UnauthorizedError("Invalid account identifier.");
  }
  return uid;
}

function parseMediaKind(value: unknown): MediaKind {
  const kind = requireString(value, "kind");
  if (!MEDIA_KINDS.has(kind)) {
    throw new ValidationError("kind must be AVATAR or PROPERTY_PHOTO.");
  }
  return kind as MediaKind;
}

function parseVerificationSlot(value: unknown): VerificationSlot {
  const slot = requireString(value, "slot");
  if (!VERIFICATION_SLOTS.has(slot)) {
    throw new ValidationError("slot is not a supported verification document.");
  }
  return slot as VerificationSlot;
}

function validateImageUpload(body: Record<string, unknown>): string {
  const contentType = requireString(body.contentType, "contentType").toLowerCase();
  const sizeBytes = requirePositiveInteger(body.sizeBytes, "sizeBytes");
  assertImageUpload(contentType, sizeBytes);
  return contentType;
}

function assertAvatarKey(objectKey: string, uid: string): void {
  assertSafeObjectKey(objectKey);
  const pattern = new RegExp(
    `^avatars/${escapeRegExp(safeUid(uid))}/[0-9a-f]{${OBJECT_KEY_ID_LENGTH}}\\.(jpg|png|webp)$`,
  );
  if (!pattern.test(objectKey)) {
    throw new ValidationError("Invalid avatar object key.");
  }
}

function assertPropertyPhotoKey(objectKey: string, propertyId: string): void {
  assertSafeObjectKey(objectKey);
  const pattern = new RegExp(
    `^properties/${escapeRegExp(propertyId)}/[0-9a-f]{${OBJECT_KEY_ID_LENGTH}}\\.(jpg|png|webp)$`,
  );
  if (!pattern.test(objectKey)) {
    throw new ValidationError("Invalid property photo object key.");
  }
}

function assertVerificationKey(objectKey: string, uid: string, slot: VerificationSlot): void {
  assertSafeObjectKey(objectKey);
  const pattern = new RegExp(
    `^verifications/${escapeRegExp(safeUid(uid))}/${slot}/[0-9a-f]{${OBJECT_KEY_ID_LENGTH}}\\.(jpg|png|webp)$`,
  );
  if (!pattern.test(objectKey)) {
    throw new ValidationError("Invalid verification document object key.");
  }
}

async function requireOwnedProperty(
  firestore: ReturnType<typeof createFirestoreClient>,
  propertyId: string,
  auth: AuthContext,
): Promise<void> {
  const property = await firestore.getDocument(`properties/${propertyId}`);
  if (!property) {
    throw new NotFoundError("Property not found.");
  }
  if (property.ownerId !== auth.uid) {
    throw new ForbiddenError("You do not own this property.");
  }
}

function verifyUploadedObject(
  storage: ReturnType<typeof createStorage>,
  bucket: string,
  objectKey: string,
): Promise<boolean> {
  return storage.objectExists(bucket, objectKey);
}

/** POST /media/upload-url — issues a signed Supabase upload URL for public media. */
export async function handleMediaUploadUrl(
  request: Request,
  auth: AuthContext,
  env: Env,
): Promise<Response> {
  try {
    const body = await readJsonObject(request);
    const kind = parseMediaKind(body.kind);
    const contentType = validateImageUpload(body);
    const uid = safeUid(auth.uid);
    const buckets = getBuckets(env);
    const storage = createStorage(env);

    let objectKey: string;
    let propertyId: string | null = null;

    if (kind === "AVATAR") {
      if (body.propertyId !== undefined && body.propertyId !== null) {
        throw new ValidationError("propertyId is not allowed for avatars.");
      }
      objectKey = `avatars/${uid}/${randomObjectId()}.${extensionFor(contentType)}`;
    } else {
      propertyId = optionalDocumentId(body.propertyId, "propertyId");
      if (!propertyId) {
        throw new ValidationError("propertyId is required for property photos.");
      }
      await requireOwnedProperty(createFirestoreClient(env), propertyId, auth);
      objectKey = `properties/${propertyId}/${randomObjectId()}.${extensionFor(contentType)}`;
    }

    const { uploadUrl } = await storage.createUploadUrl(buckets.public, objectKey);
    const data: SignedUploadData = {
      uploadUrl,
      method: "PUT",
      objectKey,
      publicUrl: storage.getPublicUrl(buckets.public, objectKey),
      expiresInSeconds: UPLOAD_URL_TTL_SECONDS,
    };
    return jsonResponse(successEnvelope(data));
  } catch (error) {
    return errorResponse(error);
  }
}

export async function handleMediaFinalize(
  request: Request,
  auth: AuthContext,
  env: Env,
): Promise<Response> {
  try {
    const body = await readJsonObject(request);
    const objectKey = requireString(body.objectKey, "objectKey");
    const propertyId = optionalDocumentId(body.propertyId, "propertyId");
    const uid = safeUid(auth.uid);
    const buckets = getBuckets(env);
    const storage = createStorage(env);
    const firestore = createFirestoreClient(env);

    let publicUrl: string;

    if (propertyId) {
      await requireOwnedProperty(firestore, propertyId, auth);
      assertPropertyPhotoKey(objectKey, propertyId);
      if (!(await verifyUploadedObject(storage, buckets.public, objectKey))) {
        throw new ValidationError("The uploaded photo was not found. Please retry.");
      }
      publicUrl = storage.getPublicUrl(buckets.public, objectKey);
      const property = await firestore.getDocument(`properties/${propertyId}`);
      const images = Array.isArray(property?.images)
        ? property.images.filter((item): item is string => typeof item === "string")
        : [];
      if (!images.includes(publicUrl)) images.push(publicUrl);
      await firestore.patchDocument(`properties/${propertyId}`, { images }, ["images"]);
    } else {
      assertAvatarKey(objectKey, uid);
      if (!(await verifyUploadedObject(storage, buckets.public, objectKey))) {
        throw new ValidationError("The uploaded avatar was not found. Please retry.");
      }
      publicUrl = storage.getPublicUrl(buckets.public, objectKey);
      await firestore.patchDocument(`users/${uid}`, { avatarUrl: publicUrl }, ["avatarUrl"]);
    }

    const data: MediaFinalizeData = { objectKey, publicUrl };
    return jsonResponse(successEnvelope(data));
  } catch (error) {
    return errorResponse(error);
  }
}

/** POST /verifications/upload-url — issues a signed URL for a private document. */
export async function handleVerificationUploadUrl(
  request: Request,
  auth: AuthContext,
  env: Env,
): Promise<Response> {
  try {
    const body = await readJsonObject(request);
    const slot = parseVerificationSlot(body.slot);
    const contentType = validateImageUpload(body);
    const uid = safeUid(auth.uid);
    const buckets = getBuckets(env);
    const storage = createStorage(env);

    const objectKey = `verifications/${uid}/${slot}/${randomObjectId()}.${extensionFor(contentType)}`;
    const { uploadUrl } = await storage.createUploadUrl(buckets.private, objectKey);
    const data: SignedUploadData = {
      uploadUrl,
      method: "PUT",
      objectKey,
      expiresInSeconds: UPLOAD_URL_TTL_SECONDS,
    };
    return jsonResponse(successEnvelope(data));
  } catch (error) {
    return errorResponse(error);
  }
}

/** POST /verifications/finalize — stores only the private object path in Firestore. */
export async function handleVerificationFinalize(
  request: Request,
  auth: AuthContext,
  env: Env,
): Promise<Response> {
  try {
    const body = await readJsonObject(request);
    const objectKey = requireString(body.objectKey, "objectKey");
    const slot = parseVerificationSlot(body.slot);
    const uid = safeUid(auth.uid);
    const buckets = getBuckets(env);
    const storage = createStorage(env);
    const firestore = createFirestoreClient(env);

    assertVerificationKey(objectKey, uid, slot);
    if (!(await verifyUploadedObject(storage, buckets.private, objectKey))) {
      throw new ValidationError("The uploaded document was not found. Please retry.");
    }

    const user = await firestore.getDocument(`users/${uid}`);
    const document: FirestoreDocument = {
      userId: uid,
      userName: typeof user?.fullName === "string" ? user.fullName : "",
      userEmail: typeof user?.email === "string" ? user.email : "",
      isOwner: user?.isOwner === true,
      status: "PENDING_REVIEW",
      submittedAt: Date.now(),
      documents: {
        [slot]: {
          objectKey,
          createdAt: new Date().toISOString(),
        },
      },
    };
    await firestore.patchDocument(`verifications/${uid}`, document, [
      "userId",
      "userName",
      "userEmail",
      "isOwner",
      "status",
      "submittedAt",
      `documents.${slot}`,
    ]);
    await firestore.patchDocument(
      `users/${uid}`,
      { verificationLevel: "PENDING_REVIEW" },
      ["verificationLevel"],
    );

    const data: VerificationFinalizeData = { objectKey, status: "PENDING_REVIEW" };
    return jsonResponse(successEnvelope(data));
  } catch (error) {
    return errorResponse(error);
  }
}

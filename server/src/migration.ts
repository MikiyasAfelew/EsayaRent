import {
  ForbiddenError,
  NotFoundError,
  ValidationError,
  jsonResponse,
  successEnvelope,
} from "./errors";
import { createFirestoreClient } from "./firebase";
import {
  assertImageUpload,
  createStorage,
  getBuckets,
} from "./supabase";
import type { AuthContext, Env, FirestoreDocument, VerificationSlot } from "./types";

const DOCUMENT_ID_PATTERN = /^[A-Za-z0-9_-]{1,128}$/;
const VERIFICATION_SLOTS = new Set<string>([
  "ID_FRONT",
  "ID_BACK",
  "SELFIE",
  "OWNERSHIP_PROOF",
  "BUSINESS_LICENSE",
]);
const VERIFICATION_LEGACY_FIELDS: Record<string, VerificationSlot> = {
  idFrontUrl: "ID_FRONT",
  idBackUrl: "ID_BACK",
  selfieUrl: "SELFIE",
  ownershipProofUrl: "OWNERSHIP_PROOF",
  businessLicenseUrl: "BUSINESS_LICENSE",
};

type MigrationCollection = "properties" | "users" | "verifications";
type MigrationBucket = "public" | "private";

interface MigrationRequest {
  collection: MigrationCollection;
  docId: string;
  field: string;
  index?: number;
  slot?: VerificationSlot;
  contentType: string;
  base64: string;
}

function requireAdmin(auth: AuthContext): void {
  if (!auth.admin) {
    throw new ForbiddenError("Admin claim required.");
  }
}

function asRecord(value: unknown): Record<string, unknown> | null {
  if (typeof value !== "object" || value === null || Array.isArray(value)) return null;
  return value as Record<string, unknown>;
}

function readBody(value: unknown): Record<string, unknown> {
  if (typeof value !== "object" || value === null || Array.isArray(value)) {
    throw new ValidationError("The request body must be a JSON object.");
  }
  return value as Record<string, unknown>;
}

function requireString(value: unknown, field: string): string {
  if (typeof value !== "string" || value.trim().length === 0) {
    throw new ValidationError(`${field} is required.`);
  }
  return value.trim();
}

async function parseRequest(request: Request): Promise<MigrationRequest> {
  let parsed: unknown;
  try {
    parsed = await request.json();
  } catch {
    throw new ValidationError("The request body must be valid JSON.");
  }
  const body = readBody(parsed);
  const collection = requireString(body.collection, "collection");
  if (collection !== "properties" && collection !== "users" && collection !== "verifications") {
    throw new ValidationError("Unsupported migration collection.");
  }
  const docId = requireString(body.docId, "docId");
  if (!DOCUMENT_ID_PATTERN.test(docId)) {
    throw new ValidationError("Invalid document id.");
  }
  const field = requireString(body.field, "field");
  const contentType = requireString(body.contentType, "contentType").toLowerCase();
  assertImageUpload(contentType, 1);
  const base64 = requireString(body.base64, "base64");

  const migration: MigrationRequest = { collection, docId, field, contentType, base64 };
  if (collection === "properties" && field === "images") {
    if (typeof body.index !== "number" || !Number.isInteger(body.index) || body.index < 0) {
      throw new ValidationError("index must be a non-negative whole number.");
    }
    migration.index = body.index;
  }
  if (collection === "verifications") {
    const slot = VERIFICATION_LEGACY_FIELDS[field];
    if (!slot || !VERIFICATION_SLOTS.has(slot)) {
      throw new ValidationError("Unsupported verification field.");
    }
    migration.slot = slot;
  } else if (collection === "properties" && field !== "images" && field !== "ownerAvatarUrl") {
    throw new ValidationError("Unsupported property field.");
  } else if (collection === "users" && field !== "avatarUrl") {
    throw new ValidationError("Unsupported user field.");
  }
  return migration;
}

function decodeBase64(value: string): Uint8Array {
  const commaIndex = value.indexOf(",");
  const payload = (commaIndex >= 0 ? value.slice(commaIndex + 1) : value).replace(/\s+/g, "");
  if (!/^[A-Za-z0-9+/]+={0,2}$/.test(payload)) {
    throw new ValidationError("The legacy image payload is not valid Base64.");
  }
  let binary: string;
  try {
    binary = atob(payload);
  } catch {
    throw new ValidationError("The legacy image payload is not valid Base64.");
  }
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i += 1) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes;
}

function extensionFor(contentType: string): "jpg" | "png" | "webp" {
  if (contentType === "image/png") return "png";
  if (contentType === "image/webp") return "webp";
  return "jpg";
}

function randomObjectId(): string {
  const bytes = crypto.getRandomValues(new Uint8Array(16));
  return Array.from(bytes, (byte) => byte.toString(16).padStart(2, "0")).join("");
}

function objectKeyFor(request: MigrationRequest): string {
  const ext = extensionFor(request.contentType);
  const id = randomObjectId();
  if (request.collection === "properties") {
    return request.field === "images"
      ? `properties/${request.docId}/${id}.${ext}`
      : `avatars/${request.docId}/${id}.${ext}`;
  }
  if (request.collection === "users") {
    return `avatars/${request.docId}/${id}.${ext}`;
  }
  return `verifications/${request.docId}/${request.slot}/${id}.${ext}`;
}

async function patchMigratedField(
  request: MigrationRequest,
  env: Env,
  replacement: string | { objectKey: string; createdAt: string },
): Promise<void> {
  const firestore = createFirestoreClient(env);
  const path = `${request.collection}/${request.docId}`;

  if (request.collection === "properties" && request.field === "images") {
    const document = await firestore.getDocument(path);
    if (!document) throw new NotFoundError("Property not found.");
    const images = Array.isArray(document.images) ? [...document.images] : [];
    const index = request.index as number;
    if (index >= images.length || typeof images[index] !== "string" || !images[index].startsWith("data:image/")) {
      throw new ValidationError("The target image is no longer a legacy Base64 value.");
    }
    images[index] = replacement as string;
    await firestore.patchDocument(path, { images }, ["images"]);
    return;
  }

  if (request.collection === "verifications") {
    const document = await firestore.getDocument(path);
    if (!document) throw new NotFoundError("Verification record not found.");
    const existing = asRecord(document.documents) ?? {};
    const entry = replacement as { objectKey: string; createdAt: string };
    await firestore.patchDocument(
      path,
      { documents: { ...existing, [request.slot as string]: entry } },
      [`documents.${request.slot}`, request.field],
    );
    return;
  }

  const field = request.field;
  await firestore.patchDocument(path, { [field]: replacement as string }, [field]);
}


export async function handleMigrateBase64(request: Request, auth: AuthContext, env: Env): Promise<Response> {
  requireAdmin(auth);
  const parsed = await parseRequest(request);
  const bytes = decodeBase64(parsed.base64);
  assertImageUpload(parsed.contentType, bytes.byteLength);

  const buckets = getBuckets(env);
  const bucket = parsed.collection === "verifications" ? buckets.private : buckets.public;
  const objectKey = objectKeyFor(parsed);
  const storage = createStorage(env);
  await storage.uploadBytes(bucket, objectKey, bytes, parsed.contentType);

  const replacement =
    parsed.collection === "verifications"
      ? { objectKey, createdAt: new Date().toISOString() }
      : storage.getPublicUrl(bucket, objectKey);

  await patchMigratedField(parsed, env, replacement);

  return jsonResponse(
    successEnvelope({
      collection: parsed.collection,
      docId: parsed.docId,
      field: parsed.field,
      index: parsed.index,
      slot: parsed.slot,
      bucket: (parsed.collection === "verifications" ? "private" : "public") as MigrationBucket,
      objectKey,
      replacement,
    }),
  );
}

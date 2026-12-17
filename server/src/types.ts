/**
 * Shared types for the RentEasy Worker.
 * This file contains no runtime logic and no secret values.
 */

/** Bindings supplied by Wrangler vars/secrets. Secrets are strings only. */
export interface Env {
  [key: string]: unknown;

  ENVIRONMENT: string;
  WORKER_VERSION: string;
  FIREBASE_PROJECT_ID: string;

  // Secrets: set with `wrangler secret put ...`, never committed.
  FIREBASE_SERVICE_ACCOUNT: string;
  CHAPA_SECRET_KEY: string;
  CHAPA_WEBHOOK_SECRET: string;
  FCM_PROJECT_ID: string;
  SUPABASE_URL: string;
  SUPABASE_SERVICE_ROLE_KEY: string;

  // Optional vars; defaults are applied in the Supabase module.
  SUPABASE_PUBLIC_BUCKET?: string;
  SUPABASE_PRIVATE_BUCKET?: string;

  // Optional OAuth token cache binding. If absent, the Worker uses memory only.
  OAUTH_CACHE?: KVNamespace;
}

export interface AuthContext {
  uid: string;
  email?: string;
  admin: boolean;
  claims: Record<string, unknown>;
}

export type ApiErrorCode =
  | "UNAUTHORIZED"
  | "FORBIDDEN"
  | "VALIDATION_ERROR"
  | "NOT_FOUND"
  | "UPLOAD_LIMIT_EXCEEDED"
  | "STORAGE_UNAVAILABLE"
  | "UPSTREAM_ERROR"
  | "INTERNAL_ERROR";

export interface ApiError {
  code: ApiErrorCode;
  message: string;
}

/** Matches the Android `ApiEnvelope<T>` DTO: { ok, data?, error? }. */
export interface ApiEnvelope<T> {
  ok: boolean;
  data?: T | null;
  error?: ApiError | null;
}

export interface FirestoreServiceAccount {
  type: "service_account";
  project_id: string;
  private_key_id: string;
  private_key: string;
  client_email: string;
  client_id: string;
  auth_uri: string;
  token_uri: string;
  auth_provider_x509_cert_url: string;
  client_x509_cert_url?: string;
}

export type FirestoreDocument = Record<string, unknown>;

export type MediaKind = "AVATAR" | "PROPERTY_PHOTO";

export type VerificationSlot =
  | "ID_FRONT"
  | "ID_BACK"
  | "SELFIE"
  | "OWNERSHIP_PROOF";

export interface SignedUploadRequest {
  kind: MediaKind;
  contentType: string;
  sizeBytes: number;
  propertyId?: string | null;
}

export interface VerificationUploadRequest {
  slot: VerificationSlot;
  contentType: string;
  sizeBytes: number;
}

export interface SignedUploadData {
  uploadUrl: string;
  method: "PUT";
  objectKey: string;
  publicUrl?: string;
  expiresInSeconds: number;
}

export interface MediaFinalizeRequest {
  objectKey: string;
  propertyId?: string | null;
}

export interface MediaFinalizeData {
  objectKey: string;
  publicUrl: string;
}

export interface VerificationFinalizeRequest {
  objectKey: string;
  slot: VerificationSlot;
}

export interface VerificationFinalizeData {
  objectKey: string;
  status: "PENDING_REVIEW";
}

export interface AdminDocument {
  slot: VerificationSlot;
  objectKey: string;
  createdAt: string;
}

export interface AdminDocumentsData {
  documents: AdminDocument[];
}

export interface SignedUrlData {
  url: string;
  expiresInSeconds: number;
}

export interface AuditLog {
  action: string;
  adminId: string;
  targetUid?: string;
  targetId?: string;
  reason?: string;
  createdAt: string;
}

export interface HealthData {
  ok: boolean;
  version: string;
  environment: string;
}

export interface RequestMeta {
  requestId: string;
  method: string;
  path: string;
}

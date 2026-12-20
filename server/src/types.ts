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
  | "ALREADY_REVIEWED"
  | "BOOKING_NOT_ELIGIBLE"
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
  | "OWNERSHIP_PROOF"
  | "BUSINESS_LICENSE";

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

export type AdminDecision = "APPROVE" | "REJECT";

export interface AdminDecisionRequest {
  decision: AdminDecision;
  reason?: string;
}

export interface AdminVerificationDecisionData {
  id: string;
  status: "APPROVED" | "REJECTED";
  verificationLevel: "ID_VERIFIED" | "FULLY_VERIFIED" | "BASIC";
  isOwner: boolean;
  reason?: string;
}

export interface AdminPropertyDecisionData {
  id: string;
  status: "APPROVED" | "REJECTED";
  isVerified: boolean;
  reason?: string;
}

export interface AdminVerificationListItem {
  uid: string;
  userName: string;
  userEmail: string;
  isOwner: boolean;
  status: string;
  submittedAt: number;
  reviewedAt?: number;
  rejectionReason?: string;
  documents: {
    idFront?: string;
    idBack?: string;
    selfie?: string;
    ownershipProof?: string;
    businessLicense?: string;
  };
  storedSlots?: VerificationSlot[];
}

export interface AdminVerificationsData {
  verifications: AdminVerificationListItem[];
}

export interface AdminPropertyListItem {
  id: string;
  title: string;
  location: string;
  district: string;
  pricePerMonth: number;
  currency: string;
  category: string;
  bedrooms: number;
  bathrooms: number;
  areaM2: number;
  description: string;
  ownerId: string;
  ownerName: string;
  status: string;
  isVerified: boolean;
  createdAt: number;
  images: string[];
  rejectionReason?: string;
  listingPaymentStatus?: string;
  listingFeePaidTotal?: number;
  listingFeeTxRef?: string;
  listingFeePaidAt?: number;
  paidForPrice?: number;
  adminComment?: string;
}

export interface AdminPropertiesData {
  properties: AdminPropertyListItem[];
}

export interface AdminUserListItem {
  uid: string;
  fullName: string;
  email: string;
  phone: string;
  role: "OWNER" | "RENTER" | "ADMIN" | "UNKNOWN";
  isOwner: boolean;
  verificationLevel: string;
  disabled: boolean;
  createdAt: number;
}

export interface AdminUsersData {
  users: AdminUserListItem[];
  total: number;
  owners: number;
  renters: number;
  active: number;
  disabled: number;
}

export interface AdminUserStatusData {
  uid: string;
  disabled: boolean;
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

import { createClient, type SupabaseClient } from "@supabase/supabase-js";
import {
  StorageUnavailableError,
  UploadLimitError,
  ValidationError,
  WorkerError,
} from "./errors";
import type { Env } from "./types";

export const ALLOWED_IMAGE_TYPES = new Set([
  "image/jpeg",
  "image/png",
  "image/webp",
]);

export const MAX_UPLOAD_BYTES = 5 * 1024 * 1024;

/** Supabase signed upload URLs are valid for 2 hours (fixed by the service). */
export const UPLOAD_URL_TTL_SECONDS = 7200;
export const DEFAULT_DOWNLOAD_URL_TTL_SECONDS = 300;

const DEFAULT_PUBLIC_BUCKET = "public-media";
const DEFAULT_PRIVATE_BUCKET = "verifications";

export interface StorageBuckets {
  public: string;
  private: string;
}

export interface StoredObjectSummary {
  name: string;
  createdAt: string;
  size?: number;
}

function requireConfig(env: Env): { url: string; key: string } {
  if (!env.SUPABASE_URL || !env.SUPABASE_SERVICE_ROLE_KEY) {
    throw new WorkerError("INTERNAL_ERROR", 500, "Supabase is not configured.");
  }
  return {
    url: env.SUPABASE_URL.replace(/\/+$/, ""),
    key: env.SUPABASE_SERVICE_ROLE_KEY,
  };
}

export function getBuckets(env: Env): StorageBuckets {
  return {
    public: env.SUPABASE_PUBLIC_BUCKET || DEFAULT_PUBLIC_BUCKET,
    private: env.SUPABASE_PRIVATE_BUCKET || DEFAULT_PRIVATE_BUCKET,
  };
}

export function createSupabaseClient(env: Env): SupabaseClient {
  const config = requireConfig(env);
  return createClient(config.url, config.key, {
    auth: {
      persistSession: false,
      autoRefreshToken: false,
      detectSessionInUrl: false,
    },
  });
}

function assertBucket(bucket: string): void {
  if (!bucket || !/^[A-Za-z0-9._-]+$/.test(bucket)) {
    throw new ValidationError("Invalid storage bucket.");
  }
}

export function assertSafeObjectKey(objectKey: string): void {
  if (
    typeof objectKey !== "string" ||
    objectKey.length === 0 ||
    objectKey.startsWith("/") ||
    objectKey.endsWith("/") ||
    objectKey.includes("//") ||
    objectKey.includes("..") ||
    objectKey.includes("?") ||
    objectKey.includes("#")
  ) {
    throw new ValidationError("Invalid storage object key.");
  }
}

export function assertImageUpload(contentType: string, sizeBytes: number): void {
  if (!ALLOWED_IMAGE_TYPES.has(contentType)) {
    throw new ValidationError("Only JPEG, PNG, and WebP images are accepted.");
  }
  if (!Number.isFinite(sizeBytes) || sizeBytes <= 0) {
    throw new ValidationError("Invalid file size.");
  }
  if (sizeBytes > MAX_UPLOAD_BYTES) {
    throw new UploadLimitError("The file exceeds the allowed upload size.");
  }
}

function absoluteUrl(env: Env, url: string): string {
  if (/^https?:\/\//i.test(url)) return url;
  const config = requireConfig(env);
  return `${config.url}/${url.replace(/^\/+/, "")}`;
}

/** Low-level Supabase Storage operations used by the media routes. */
export class SupabaseStorage {
  private readonly client: SupabaseClient;

  constructor(private readonly env: Env) {
    this.client = createSupabaseClient(env);
  }

  getPublicUrl(bucket: string, objectKey: string): string {
    assertBucket(bucket);
    assertSafeObjectKey(objectKey);
    const { data } = this.client.storage.from(bucket).getPublicUrl(objectKey);
    return data.publicUrl;
  }

  async createUploadUrl(
    bucket: string,
    objectKey: string,
  ): Promise<{ uploadUrl: string; token: string }> {
    assertBucket(bucket);
    assertSafeObjectKey(objectKey);
    const { data, error } = await this.client.storage
      .from(bucket)
      .createSignedUploadUrl(objectKey, { upsert: false });
    if (error || !data) {
      throw new StorageUnavailableError("Unable to create an upload URL.");
    }
    return {
      uploadUrl: absoluteUrl(this.env, data.signedUrl),
      token: data.token,
    };
  }

  async uploadBytes(
    bucket: string,
    objectKey: string,
    bytes: Uint8Array,
    contentType: string,
  ): Promise<void> {
    assertBucket(bucket);
    assertSafeObjectKey(objectKey);
    assertImageUpload(contentType, bytes.byteLength);
    const arrayBuffer = bytes.buffer.slice(
      bytes.byteOffset,
      bytes.byteOffset + bytes.byteLength,
    ) as ArrayBuffer;
    const { error } = await this.client.storage
      .from(bucket)
      .upload(objectKey, new Blob([arrayBuffer], { type: contentType }), {
        contentType,
        upsert: false,
      });
    if (error) {
      throw new StorageUnavailableError("Unable to store image.");
    }
    if (!(await this.objectExists(bucket, objectKey))) {
      throw new StorageUnavailableError("Uploaded image could not be verified.");
    }
  }

  async createDownloadUrl(
    bucket: string,
    objectKey: string,
    expiresInSeconds = DEFAULT_DOWNLOAD_URL_TTL_SECONDS,
  ): Promise<string> {
    assertBucket(bucket);
    assertSafeObjectKey(objectKey);
    if (!Number.isFinite(expiresInSeconds) || expiresInSeconds <= 0) {
      throw new ValidationError("Invalid URL lifetime.");
    }
    const { data, error } = await this.client.storage
      .from(bucket)
      .createSignedUrl(objectKey, Math.floor(expiresInSeconds));
    if (error || !data?.signedUrl) {
      throw new StorageUnavailableError("Unable to create a document URL.");
    }
    return absoluteUrl(this.env, data.signedUrl);
  }

  async objectExists(bucket: string, objectKey: string): Promise<boolean> {
    assertBucket(bucket);
    assertSafeObjectKey(objectKey);
    const { error } = await this.client.storage.from(bucket).info(objectKey);
    if (!error) return true;
    const message = String(error.message ?? "").toLowerCase();
    if (message.includes("not found") || message.includes("does not exist")) {
      return false;
    }
    throw new StorageUnavailableError("Unable to verify uploaded media.");
  }

  async listObjects(
    bucket: string,
    prefix: string,
    limit = 200,
  ): Promise<StoredObjectSummary[]> {
    assertBucket(bucket);
    if (!prefix || prefix.includes("..") || prefix.startsWith("/")) {
      throw new ValidationError("Invalid list prefix.");
    }
    const { data, error } = await this.client.storage.from(bucket).list(prefix, {
      limit,
      sortBy: { column: "created_at", order: "desc" },
    });
    if (error || !data) {
      throw new StorageUnavailableError("Unable to list documents.");
    }
    return data.map((object) => ({
      name: object.name,
      createdAt: String(object.created_at ?? ""),
      size: typeof object.metadata?.size === "number" ? object.metadata.size : undefined,
    }));
  }
}

export function createStorage(env: Env): SupabaseStorage {
  return new SupabaseStorage(env);
}

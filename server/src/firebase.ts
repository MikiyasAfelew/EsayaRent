import {
  UpstreamError,
  ValidationError,
  WorkerError,
} from "./errors";
import type {
  Env,
  FirestoreDocument,
  FirestoreServiceAccount,
} from "./types";

const GOOGLE_OAUTH_SCOPE = [
  "https://www.googleapis.com/auth/firebase.database",
  "https://www.googleapis.com/auth/datastore",
  "https://www.googleapis.com/auth/cloud-platform",
  "https://www.googleapis.com/auth/userinfo.email",
].join(" ");

const OAUTH_CACHE_KEY = "renteasy:firebase:access-token";
const TOKEN_EXPIRY_BUFFER_SECONDS = 60;
const DEFAULT_TOKEN_TTL_SECONDS = 3600;

interface CachedToken {
  token: string;
  expiresAtMs: number;
}

let memoryTokenCache: CachedToken | null = null;

function encodeBase64Url(bytes: Uint8Array): string {
  let binary = "";
  for (const byte of bytes) {
    binary += String.fromCharCode(byte);
  }
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
}

function decodePemPrivateKey(privateKey: string): Uint8Array {
  const normalized = privateKey.replace(/\\n/g, "\n").trim();
  if (!normalized.includes("-----BEGIN PRIVATE KEY-----")) {
    throw new WorkerError(
      "INTERNAL_ERROR",
      500,
      "Service account private key must be PKCS#8.",
    );
  }
  const base64 = normalized
    .replace(/-----BEGIN PRIVATE KEY-----/g, "")
    .replace(/-----END PRIVATE KEY-----/g, "")
    .replace(/\s/g, "");
  const binary = atob(base64);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i += 1) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes;
}

function parseServiceAccount(env: Env): FirestoreServiceAccount {
  let parsed: unknown;
  try {
    parsed = JSON.parse(env.FIREBASE_SERVICE_ACCOUNT);
  } catch {
    throw new WorkerError("INTERNAL_ERROR", 500, "Service account is not configured.");
  }
  if (typeof parsed !== "object" || parsed === null) {
    throw new WorkerError("INTERNAL_ERROR", 500, "Service account is invalid.");
  }
  const account = parsed as Partial<FirestoreServiceAccount>;
  if (
    account.type !== "service_account" ||
    !account.project_id ||
    !account.client_email ||
    !account.private_key ||
    !account.token_uri
  ) {
    throw new WorkerError("INTERNAL_ERROR", 500, "Service account is incomplete.");
  }
  if (account.project_id !== env.FIREBASE_PROJECT_ID) {
    throw new WorkerError(
      "INTERNAL_ERROR",
      500,
      "Service account project does not match this Worker.",
    );
  }
  return account as FirestoreServiceAccount;
}

async function importSigningKey(account: FirestoreServiceAccount): Promise<CryptoKey> {
  const der = decodePemPrivateKey(account.private_key);
  return crypto.subtle.importKey(
    "pkcs8",
    der,
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"],
  );
}

async function mintAccessToken(env: Env): Promise<CachedToken> {
  const account = parseServiceAccount(env);
  const now = Math.floor(Date.now() / 1000);
  const header = encodeBase64Url(
    new TextEncoder().encode(
      JSON.stringify({
        alg: "RS256",
        typ: "JWT",
        kid: account.private_key_id,
      }),
    ),
  );
  const claims = encodeBase64Url(
    new TextEncoder().encode(
      JSON.stringify({
        iss: account.client_email,
        scope: GOOGLE_OAUTH_SCOPE,
        aud: account.token_uri,
        iat: now,
        exp: now + DEFAULT_TOKEN_TTL_SECONDS,
      }),
    ),
  );
  const signingKey = await importSigningKey(account);
  const signature = await crypto.subtle.sign(
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    signingKey,
    new TextEncoder().encode(`${header}.${claims}`),
  );
  const assertion = `${header}.${claims}.${encodeBase64Url(new Uint8Array(signature))}`;

  let response: Response;
  try {
    response = await fetch(account.token_uri, {
      method: "POST",
      headers: { "content-type": "application/x-www-form-urlencoded" },
      body: new URLSearchParams({
        grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
        assertion,
      }).toString(),
    });
  } catch {
    throw new UpstreamError("Unable to reach Google OAuth service.");
  }
  if (!response.ok) {
    throw new UpstreamError("Unable to obtain Google access token.");
  }

  const body: unknown = await response.json();
  if (typeof body !== "object" || body === null) {
    throw new UpstreamError("Invalid Google OAuth response.");
  }
  const token = (body as { access_token?: unknown }).access_token;
  if (typeof token !== "string" || token.length === 0) {
    throw new UpstreamError("Google OAuth response has no access token.");
  }
  const rawTtl = (body as { expires_in?: unknown }).expires_in;
  const ttlSeconds =
    typeof rawTtl === "number" && Number.isFinite(rawTtl) && rawTtl > 0
      ? rawTtl
      : DEFAULT_TOKEN_TTL_SECONDS;

  return {
    token,
    expiresAtMs: Date.now() + Math.max(ttlSeconds - TOKEN_EXPIRY_BUFFER_SECONDS, 30) * 1000,
  };
}

export async function getOAuthAccessToken(env: Env): Promise<string> {
  return getAccessToken(env);
}

async function getAccessToken(env: Env): Promise<string> {
  const now = Date.now();
  if (memoryTokenCache && memoryTokenCache.expiresAtMs > now) {
    return memoryTokenCache.token;
  }

  if (env.OAUTH_CACHE) {
    const cached = await env.OAUTH_CACHE.get(OAUTH_CACHE_KEY);
    if (cached) {
      try {
        const parsed: unknown = JSON.parse(cached);
        if (
          typeof parsed === "object" &&
          parsed !== null &&
          typeof (parsed as CachedToken).token === "string" &&
          typeof (parsed as CachedToken).expiresAtMs === "number" &&
          (parsed as CachedToken).expiresAtMs > now
        ) {
          memoryTokenCache = parsed as CachedToken;
          return memoryTokenCache.token;
        }
      } catch {
        // Ignore malformed cache entry and mint a fresh token.
      }
    }
  }

  const fresh = await mintAccessToken(env);
  memoryTokenCache = fresh;
  if (env.OAUTH_CACHE) {
    const ttlSeconds = Math.max(
      Math.floor((fresh.expiresAtMs - now) / 1000),
      30,
    );
    await env.OAUTH_CACHE.put(OAUTH_CACHE_KEY, JSON.stringify(fresh), {
      expirationTtl: ttlSeconds,
    });
  }
  return fresh.token;
}

function assertSafePath(path: string): void {
  if (
    typeof path !== "string" ||
    path.length === 0 ||
    path.startsWith("/") ||
    path.endsWith("/") ||
    path.includes("//") ||
    path.includes("..")
  ) {
    throw new ValidationError("Invalid document path.");
  }
}

function documentsUrl(env: Env, path: string): string {
  assertSafePath(path);
  const encoded = path
    .split("/")
    .map((segment) => encodeURIComponent(segment))
    .join("/");
  return `https://firestore.googleapis.com/v1/projects/${encodeURIComponent(
    env.FIREBASE_PROJECT_ID,
  )}/databases/(default)/documents/${encoded}`;
}

function toFieldValue(value: unknown): Record<string, unknown> {
  if (value === null || value === undefined) return { nullValue: null };
  if (typeof value === "boolean") return { booleanValue: value };
  if (typeof value === "number") {
    return Number.isInteger(value)
      ? { integerValue: String(value) }
      : { doubleValue: value };
  }
  if (typeof value === "string") return { stringValue: value };
  if (value instanceof Date) return { timestampValue: value.toISOString() };
  if (Array.isArray(value)) {
    return { arrayValue: { values: value.map(toFieldValue) } };
  }
  if (typeof value === "object") {
    const fields: Record<string, unknown> = {};
    for (const [key, nested] of Object.entries(value as Record<string, unknown>)) {
      fields[key] = toFieldValue(nested);
    }
    return { mapValue: { fields } };
  }
  throw new ValidationError("Unsupported Firestore field type.");
}

function toFields(document: FirestoreDocument): Record<string, unknown> {
  const fields: Record<string, unknown> = {};
  for (const [key, value] of Object.entries(document)) {
    fields[key] = toFieldValue(value);
  }
  return fields;
}

function fromFieldValue(value: unknown): unknown {
  if (typeof value !== "object" || value === null) return null;
  const field = value as Record<string, unknown>;
  if ("stringValue" in field) return field.stringValue;
  if ("booleanValue" in field) return field.booleanValue;
  if ("integerValue" in field) return Number.parseInt(String(field.integerValue), 10);
  if ("doubleValue" in field) return Number(field.doubleValue);
  if ("timestampValue" in field) return field.timestampValue;
  if ("nullValue" in field) return null;
  if ("arrayValue" in field) {
    const array = (field.arrayValue as { values?: unknown[] } | undefined)?.values ?? [];
    return array.map(fromFieldValue);
  }
  if ("mapValue" in field) {
    const map = (field.mapValue as { fields?: Record<string, unknown> } | undefined)?.fields ?? {};
    return fromFields(map);
  }
  return null;
}

function fromFields(fields: Record<string, unknown>): FirestoreDocument {
  const document: FirestoreDocument = {};
  for (const [key, value] of Object.entries(fields)) {
    document[key] = fromFieldValue(value);
  }
  return document;
}

export interface FirestoreWrite {
  update?: {
    name: string;
    fields: Record<string, unknown>;
  };
  updateMask?: { fieldPaths: string[] };
  delete?: string;
  transform?: {
    document: string;
    fieldTransforms: unknown[];
  };
}

/** Thin Firestore Admin REST client. Never logs tokens or document contents. */
export class FirestoreClient {
  constructor(private readonly env: Env) {}

  private async authorizedFetch(url: string, init: RequestInit = {}): Promise<Response> {
    const token = await getAccessToken(this.env);
    const headers = new Headers(init.headers);
    headers.set("authorization", `Bearer ${token}`);
    headers.set("accept", "application/json");
    return fetch(url, { ...init, headers });
  }

  async getDocument(path: string): Promise<FirestoreDocument | null> {
    const response = await this.authorizedFetch(documentsUrl(this.env, path));
    if (response.status === 404) return null;
    if (!response.ok) throw new UpstreamError("Firestore read failed.");
    const body: unknown = await response.json();
    if (typeof body !== "object" || body === null) {
      throw new UpstreamError("Invalid Firestore read response.");
    }
    const fields = (body as { fields?: Record<string, unknown> }).fields;
    return fields ? fromFields(fields) : {};
  }

  async patchDocument(
    path: string,
    data: FirestoreDocument,
    fieldPaths?: string[],
  ): Promise<FirestoreDocument> {
    const mask = fieldPaths ?? Object.keys(data);
    if (mask.length === 0) throw new ValidationError("Update mask cannot be empty.");
    const query = mask
      .map((field) => `updateMask.fieldPaths=${encodeURIComponent(field)}`)
      .join("&");
    const response = await this.authorizedFetch(`${documentsUrl(this.env, path)}?${query}`, {
      method: "PATCH",
      headers: { "content-type": "application/json" },
      body: JSON.stringify({ fields: toFields(data) }),
    });
    if (!response.ok) throw new UpstreamError("Firestore write failed.");
    const body: unknown = await response.json();
    if (typeof body !== "object" || body === null) {
      throw new UpstreamError("Invalid Firestore write response.");
    }
    const fields = (body as { fields?: Record<string, unknown> }).fields;
    return fields ? fromFields(fields) : {};
  }

  async commit(writes: FirestoreWrite[]): Promise<void> {
    if (writes.length === 0) throw new ValidationError("No Firestore writes supplied.");
    const base = documentsUrl(this.env, "__commit__").replace(/\/__commit__$/, ":commit");
    const response = await this.authorizedFetch(base, {
      method: "POST",
      headers: { "content-type": "application/json" },
      body: JSON.stringify({ writes }),
    });
    if (!response.ok) throw new UpstreamError("Firestore commit failed.");
  }

  /** Atomically writes several full or partial documents in one commit. */
  async commitPatches(
    patches: Array<{ path: string; data: FirestoreDocument }>,
  ): Promise<void> {
    const writes: FirestoreWrite[] = patches.map(({ path, data }) => {
      assertSafePath(path);
      const fieldPaths = Object.keys(data);
      if (fieldPaths.length === 0) {
        throw new ValidationError("Update mask cannot be empty.");
      }
      return {
        update: {
          name: `projects/${this.env.FIREBASE_PROJECT_ID}/databases/(default)/documents/${path}`,
          fields: toFields(data),
        },
        updateMask: { fieldPaths },
      };
    });
    await this.commit(writes);
  }

  /** Runs a bounded collection query; only equality filters on safe field names are supported. */
  async queryCollection(
    collectionId: string,
    options: {
      whereEquals?: { field: string; value: string };
      limit?: number;
    } = {},
  ): Promise<Array<{ id: string; data: FirestoreDocument }>> {
    const collection = collectionId.trim();
    if (!/^[A-Za-z0-9_-]{1,128}$/.test(collection)) {
      throw new ValidationError("Invalid collection name.");
    }
    const requestedLimit = options.limit ?? 100;
    const limit = Math.min(Math.max(Math.trunc(requestedLimit), 1), 200);

    const structuredQuery: Record<string, unknown> = {
      from: [{ collectionId: collection }],
      limit,
    };
    if (options.whereEquals) {
      const field = options.whereEquals.field.trim();
      if (!/^[A-Za-z0-9_]{1,128}$/.test(field)) {
        throw new ValidationError("Invalid query field.");
      }
      structuredQuery.where = {
        fieldFilter: {
          field: { fieldPath: field },
          op: "EQUAL",
          value: { stringValue: String(options.whereEquals.value) },
        },
      };
    }

    const url = `https://firestore.googleapis.com/v1/projects/${encodeURIComponent(
      this.env.FIREBASE_PROJECT_ID,
    )}/databases/(default)/documents:runQuery`;
    const response = await this.authorizedFetch(url, {
      method: "POST",
      headers: { "content-type": "application/json" },
      body: JSON.stringify({ structuredQuery }),
    });
    if (!response.ok) throw new UpstreamError("Firestore query failed.");
    const body: unknown = await response.json();
    if (!Array.isArray(body)) {
      throw new UpstreamError("Invalid Firestore query response.");
    }

    const results: Array<{ id: string; data: FirestoreDocument }> = [];
    for (const entry of body) {
      if (typeof entry !== "object" || entry === null) continue;
      const document = (entry as { document?: unknown }).document;
      if (typeof document !== "object" || document === null) continue;
      const doc = document as { name?: unknown; fields?: unknown };
      const name = typeof doc.name === "string" ? doc.name : "";
      const id = name.substring(name.lastIndexOf("/") + 1);
      if (!id) continue;
      const fields =
        typeof doc.fields === "object" && doc.fields !== null
          ? (doc.fields as Record<string, unknown>)
          : {};
      results.push({ id, data: fromFields(fields) });
    }
    return results;
  }
}

export function createFirestoreClient(env: Env): FirestoreClient {
  return new FirestoreClient(env);
}

/** Exported for focused unit tests only. */
export function firestoreFieldsForTest(document: FirestoreDocument): Record<string, unknown> {
  return toFields(document);
}

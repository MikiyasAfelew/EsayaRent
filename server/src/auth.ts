import {
  UnauthorizedError,
  UpstreamError,
  WorkerError,
} from "./errors";
import type { AuthContext, Env } from "./types";

const FIREBASE_PUBLIC_KEYS_URL =
  "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com";

const CLOCK_SKEW_SECONDS = 60;
const DEFAULT_KEY_CACHE_SECONDS = 3600;

interface RsaJwk {
  kty: "RSA";
  kid: string;
  n: string;
  e: string;
  alg?: string;
  use?: string;
}

interface KeyCache {
  keys: Map<string, RsaJwk>;
  expiresAtMs: number;
}

let keyCache: KeyCache | null = null;

function decodeBase64Url(value: string): Uint8Array {
  const base64 = value
    .replace(/-/g, "+")
    .replace(/_/g, "/")
    .padEnd(Math.ceil(value.length / 4) * 4, "=");
  const binary = atob(base64);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i += 1) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes;
}

function parseJson(bytes: Uint8Array): Record<string, unknown> {
  const text = new TextDecoder().decode(bytes);
  const parsed: unknown = JSON.parse(text);
  if (typeof parsed !== "object" || parsed === null || Array.isArray(parsed)) {
    throw new UnauthorizedError("Malformed token.");
  }
  return parsed as Record<string, unknown>;
}

function cacheLifetimeSeconds(cacheControl: string | null): number {
  if (!cacheControl) return DEFAULT_KEY_CACHE_SECONDS;
  const matched = /max-age=(\d+)/.exec(cacheControl);
  if (!matched) return DEFAULT_KEY_CACHE_SECONDS;
  const seconds = Number.parseInt(matched[1] ?? "", 10);
  if (!Number.isFinite(seconds)) return DEFAULT_KEY_CACHE_SECONDS;
  return Math.min(Math.max(seconds, 60), 86400);
}

async function fetchPublicKeys(force = false): Promise<Map<string, RsaJwk>> {
  const now = Date.now();
  if (!force && keyCache && keyCache.expiresAtMs > now) {
    return keyCache.keys;
  }

  let response: Response;
  try {
    response = await fetch(FIREBASE_PUBLIC_KEYS_URL);
  } catch {
    throw new UpstreamError("Unable to reach Firebase key service.");
  }
  if (!response.ok) {
    throw new UpstreamError("Unable to fetch Firebase public keys.");
  }

  const body: unknown = await response.json();
  if (typeof body !== "object" || body === null || !Array.isArray((body as { keys?: unknown }).keys)) {
    throw new UpstreamError("Invalid Firebase key response.");
  }

  const keys = new Map<string, RsaJwk>();
  for (const candidate of (body as { keys: unknown[] }).keys) {
    if (typeof candidate !== "object" || candidate === null) continue;
    const key = candidate as Partial<RsaJwk>;
    if (key.kty !== "RSA" || !key.kid || !key.n || !key.e) continue;
    keys.set(key.kid, {
      kty: "RSA",
      kid: key.kid,
      n: key.n,
      e: key.e,
      alg: key.alg,
      use: key.use,
    });
  }

  if (keys.size === 0) {
    throw new UpstreamError("No Firebase keys available.");
  }

  const lifetime = cacheLifetimeSeconds(response.headers.get("cache-control"));
  keyCache = { keys, expiresAtMs: now + lifetime * 1000 };
  return keys;
}

async function importVerificationKey(jwk: RsaJwk): Promise<CryptoKey> {
  return crypto.subtle.importKey(
    "jwk",
    { ...jwk, alg: "RS256", use: "sig" } as JsonWebKey,
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["verify"],
  );
}

function requireString(value: unknown, field: string): string {
  if (typeof value !== "string" || value.length === 0) {
    throw new UnauthorizedError(`Token is missing ${field}.`);
  }
  return value;
}

function requireNumber(value: unknown, field: string): number {
  if (typeof value !== "number" || !Number.isFinite(value)) {
    throw new UnauthorizedError(`Token has invalid ${field}.`);
  }
  return value;
}

/** Verifies signature, issuer, audience, expiry, and returns the trusted caller. */
export async function verifyFirebaseIdToken(
  token: string,
  env: Env,
): Promise<AuthContext> {
  const projectId = env.FIREBASE_PROJECT_ID;
  if (!projectId) {
    throw new WorkerError("INTERNAL_ERROR", 500, "Server configuration error.");
  }

  const parts = token.split(".");
  if (parts.length !== 3) {
    throw new UnauthorizedError("Malformed token.");
  }
  const [encodedHeader, encodedPayload, encodedSignature] = parts as [string, string, string];

  const header = parseJson(decodeBase64Url(encodedHeader));
  if (header.alg !== "RS256") {
    throw new UnauthorizedError("Unsupported token algorithm.");
  }
  if (typeof header.typ === "string" && header.typ.toUpperCase() !== "JWT") {
    throw new UnauthorizedError("Unsupported token type.");
  }
  const kid = requireString(header.kid, "key id");

  let keys = await fetchPublicKeys();
  let jwk = keys.get(kid);
  if (!jwk) {
    keys = await fetchPublicKeys(true);
    jwk = keys.get(kid);
  }
  if (!jwk) {
    throw new UnauthorizedError("Token signing key is unknown.");
  }

  const signature = decodeBase64Url(encodedSignature);
  const signedData = new TextEncoder().encode(`${encodedHeader}.${encodedPayload}`);
  const key = await importVerificationKey(jwk);
  const signatureValid = await crypto.subtle.verify(
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    key,
    signature,
    signedData,
  );
  if (!signatureValid) {
    throw new UnauthorizedError("Invalid token signature.");
  }

  const payload = parseJson(decodeBase64Url(encodedPayload));
  const nowSeconds = Math.floor(Date.now() / 1000);
  const expiresAt = requireNumber(payload.exp, "expiration");
  const issuedAt = requireNumber(payload.iat, "issued-at");

  if (expiresAt + CLOCK_SKEW_SECONDS <= nowSeconds) {
    throw new UnauthorizedError("Token has expired.");
  }
  if (issuedAt - CLOCK_SKEW_SECONDS > nowSeconds) {
    throw new UnauthorizedError("Token is not yet valid.");
  }
  if (payload.aud !== projectId) {
    throw new UnauthorizedError("Token audience is invalid.");
  }
  if (payload.iss !== `https://securetoken.google.com/${projectId}`) {
    throw new UnauthorizedError("Token issuer is invalid.");
  }

  const uid = requireString(payload.sub, "subject");
  const email = typeof payload.email === "string" ? payload.email : undefined;
  const admin = payload.admin === true;

  return {
    uid,
    email,
    admin,
    claims: payload,
  };
}

/** Extracts and verifies the Bearer token from an incoming request. */
export async function authenticate(request: Request, env: Env): Promise<AuthContext> {
  const authorization = request.headers.get("authorization");
  if (!authorization) {
    throw new UnauthorizedError("Missing Authorization header.");
  }
  const matched = /^Bearer\s+(.+)$/i.exec(authorization.trim());
  if (!matched) {
    throw new UnauthorizedError("Authorization header must use Bearer.");
  }
  return verifyFirebaseIdToken((matched[1] ?? "").trim(), env);
}

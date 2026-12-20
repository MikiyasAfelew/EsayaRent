import { UpstreamError, ValidationError, WorkerError } from "./errors";
import { getOAuthAccessToken } from "./firebase";
import type { Env } from "./types";

interface AuthAccount {
  localId?: string;
  disabled?: boolean;
  createdAt?: string;
}

function requireUid(uid: string): string {
  const value = uid.trim();
  if (!value || value.includes("/") || value.includes("?") || value.includes("#")) {
    throw new ValidationError("Invalid user id.");
  }
  return value;
}

async function postIdentityToolkit<T>(
  env: Env,
  path: string,
  body: Record<string, unknown>,
): Promise<T> {
  const token = await getOAuthAccessToken(env);
  const url = `https://identitytoolkit.googleapis.com/v1/projects/${encodeURIComponent(env.FIREBASE_PROJECT_ID)}${path}`;

  let response: Response;
  try {
    response = await fetch(url, {
      method: "POST",
      headers: {
        authorization: `Bearer ${token}`,
        "content-type": "application/json",
      },
      body: JSON.stringify(body),
    });
  } catch {
    throw new UpstreamError("Unable to reach Firebase Auth service.");
  }

  if (!response.ok) {
    throw new UpstreamError("Firebase Auth update failed.");
  }

  const parsed: unknown = await response.json();
  if (typeof parsed !== "object" || parsed === null) {
    throw new UpstreamError("Invalid Firebase Auth response.");
  }
  return parsed as T;
}

/** Disables or enables a Firebase Auth account. This blocks or restores sign-in. */
export async function setAuthUserDisabled(
  env: Env,
  uid: string,
  disabled: boolean,
): Promise<void> {
  const localId = requireUid(uid);
  await postIdentityToolkit<AuthAccount>(env, "/accounts:update", {
    localId,
    disableUser: disabled,
  });
}

export async function getAuthUserDisabled(env: Env, uid: string): Promise<boolean> {
  const localId = requireUid(uid);
  const body = await postIdentityToolkit<{ users?: AuthAccount[] }>(env, "/accounts:lookup", {
    localId: [localId],
  });
  const account = Array.isArray(body.users) ? body.users[0] : undefined;
  if (!account) {
    throw new WorkerError("NOT_FOUND", 404, "Auth user not found.");
  }
  return account.disabled === true;
}

/** Batch-reads Firebase Auth account creation timestamps (epoch ms) for the given UIDs. */
export async function getAuthUsersCreatedAt(
  env: Env,
  uids: string[],
): Promise<Map<string, number>> {
  const result = new Map<string, number>();
  const cleanUids = Array.from(
    new Set(
      uids
        .map((id) => (typeof id === "string" ? id.trim() : ""))
        .filter((id) => id.length > 0 && !id.includes("/") && !id.includes("?") && !id.includes("#")),
    ),
  );
  const BATCH_SIZE = 100;
  for (let i = 0; i < cleanUids.length; i += BATCH_SIZE) {
    const chunk = cleanUids.slice(i, i + BATCH_SIZE);
    const body = await postIdentityToolkit<{ users?: AuthAccount[] }>(env, "/accounts:lookup", {
      localId: chunk,
    });
    const users = Array.isArray(body.users) ? body.users : [];
    for (const account of users) {
      if (!account.localId || !account.createdAt) continue;
      const ms = Number(account.createdAt);
      if (Number.isFinite(ms) && ms > 0) {
        result.set(account.localId, ms);
      }
    }
  }
  return result;
}

import {
  NotFoundError,
  ValidationError,
  errorResponse,
  jsonResponse,
  successEnvelope,
} from "../errors";
import { createFirestoreClient } from "../firebase";
import { getAuthUsersCreatedAt, setAuthUserDisabled } from "../firebaseAuth";
import {
  ADMIN_LIST_LIMIT,
  boolField,
  numberField,
  randomAuditId,
  readJsonObject,
  requireAdmin,
  requireUidParam,
  stringField,
  toAuditRecord,
} from "./common";
import type {
  AdminUserListItem,
  AdminUsersData,
  AdminUserStatusData,
  AuthContext,
  Env,
  FirestoreDocument,
} from "../types";

function roleFor(document: FirestoreDocument): AdminUserListItem["role"] {
  if (document.isAdmin === true) return "ADMIN";
  if (document.isOwner === true) return "OWNER";
  const raw = stringField(document, "role").trim().toUpperCase();
  if (raw === "OWNER") return "OWNER";
  if (raw === "RENTER") return "RENTER";
  return "RENTER";
}

function parseTimestampMs(value: unknown): number {
  if (typeof value === "number" && Number.isFinite(value) && value > 0) {
    return value;
  }
  if (typeof value === "string" && value.trim().length > 0) {
    const numeric = Number(value);
    if (Number.isFinite(numeric) && numeric > 0) return numeric;
    const parsed = Date.parse(value);
    if (Number.isFinite(parsed) && parsed > 0) return parsed;
  }
  return 0;
}

function createdAtFor(document: FirestoreDocument): number {
  return (
    parseTimestampMs(document.createdAt) ||
    parseTimestampMs(document.joinedAt) ||
    parseTimestampMs(document.created_at) ||
    numberField(document, "createdAt") ||
    numberField(document, "joinedAt")
  );
}

function toUserItem(id: string, data: FirestoreDocument): AdminUserListItem {
  const role = roleFor(data);
  return {
    uid: id,
    fullName: stringField(data, "fullName") || stringField(data, "name") || "Unnamed user",
    email: stringField(data, "email"),
    phone: stringField(data, "phone") || stringField(data, "phoneNumber"),
    role,
    isOwner: role === "OWNER" || data.isOwner === true,
    verificationLevel: stringField(data, "verificationLevel") || "BASIC",
    disabled: boolField(data, "disabled"),
    createdAt: createdAtFor(data),
  };
}

function matchesRole(user: AdminUserListItem, role: string): boolean {
  if (role === "ALL") return true;
  if (role === "OWNER") return user.role === "OWNER";
  if (role === "RENTER") return user.role === "RENTER";
  if (role === "ADMIN") return user.role === "ADMIN";
  return true;
}

function matchesStatus(user: AdminUserListItem, status: string): boolean {
  if (status === "ALL") return true;
  if (status === "DISABLED") return user.disabled;
  if (status === "ACTIVE") return !user.disabled;
  return true;
}

function matchesSearch(user: AdminUserListItem, query: string): boolean {
  if (!query) return true;
  const haystack = `${user.fullName} ${user.email} ${user.phone} ${user.uid}`.toLowerCase();
  return haystack.includes(query);
}

export async function handleAdminUsers(
  auth: AuthContext,
  env: Env,
  request: Request,
): Promise<Response> {
  try {
    requireAdmin(auth);
    const url = new URL(request.url);
    const role = (url.searchParams.get("role") || "ALL").trim().toUpperCase();
    const status = (url.searchParams.get("status") || "ALL").trim().toUpperCase();
    const q = (url.searchParams.get("q") || "").trim().toLowerCase();

    const firestore = createFirestoreClient(env);
    const rows = await firestore.queryCollection("users", { limit: ADMIN_LIST_LIMIT });
    const allUsers = rows.map(({ id, data }) => toUserItem(id, data));

    const missingCreatedAtUids = allUsers
      .filter((user) => !user.createdAt)
      .map((user) => user.uid);
    if (missingCreatedAtUids.length > 0) {
      try {
        const authDates = await getAuthUsersCreatedAt(env, missingCreatedAtUids);
        for (const user of allUsers) {
          if (!user.createdAt) {
            user.createdAt = authDates.get(user.uid) ?? 0;
          }
        }
      } catch {
        // Keep Firestore timestamps if Auth lookup is temporarily unavailable.
      }
    }

    allUsers.sort((a, b) => b.createdAt - a.createdAt || a.fullName.localeCompare(b.fullName));

    const users = allUsers.filter((user) => {
      return matchesRole(user, role) && matchesStatus(user, status) && matchesSearch(user, q);
    });

    const data: AdminUsersData = {
      users,
      total: allUsers.length,
      owners: allUsers.filter((user) => user.role === "OWNER").length,
      renters: allUsers.filter((user) => user.role === "RENTER").length,
      active: allUsers.filter((user) => !user.disabled).length,
      disabled: allUsers.filter((user) => user.disabled).length,
    };

    return jsonResponse(successEnvelope(data));
  } catch (error) {
    return errorResponse(error);
  }
}

export async function handleAdminUserStatus(
  auth: AuthContext,
  env: Env,
  uidParam: string,
  request: Request,
): Promise<Response> {
  try {
    requireAdmin(auth);
    const uid = requireUidParam(uidParam);
    if (uid === auth.uid) {
      throw new ValidationError("You cannot disable your own admin account.");
    }

    const body = await readJsonObject(request);
    if (typeof body.disabled !== "boolean") {
      throw new ValidationError("disabled must be true or false.");
    }
    const disabled = body.disabled;

    const firestore = createFirestoreClient(env);
    const existing = await firestore.getDocument(`users/${uid}`);
    if (!existing) {
      throw new NotFoundError("User not found.");
    }

    await setAuthUserDisabled(env, uid, disabled);

    const now = Date.now();
    const userPatch: FirestoreDocument = {
      disabled,
      updatedAt: now,
      statusUpdatedBy: auth.uid,
      statusUpdatedAt: now,
    };

    await firestore.commitPatches([
      { path: `users/${uid}`, data: userPatch },
      {
        path: `admin_audit_logs/${randomAuditId()}`,
        data: toAuditRecord({
          action: disabled ? "USER_DISABLED" : "USER_ENABLED",
          adminId: auth.uid,
          targetType: "user",
          targetId: uid,
          createdAt: new Date(now).toISOString(),
        }),
      },
    ]);

    const data: AdminUserStatusData = { uid, disabled };
    return jsonResponse(successEnvelope(data));
  } catch (error) {
    return errorResponse(error);
  }
}

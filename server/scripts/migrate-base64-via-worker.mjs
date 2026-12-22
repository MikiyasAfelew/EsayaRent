/**
 * Safe one-time migration runner for legacy Base64 images.
 *
 * Dry-run reads Firestore with a local service account and only prints what would move.
 * Apply mints an admin custom token with the same local service account and sends each image
 * to the deployed Worker. The Worker uploads to Supabase with its own secrets, verifies the
 * object, then patches Firestore. No admin password is needed or logged.
 *
 * Usage (run from server/):
 *   node scripts/migrate-base64-via-worker.mjs --dry-run
 *   node scripts/migrate-base64-via-worker.mjs --apply
 */
import crypto from "node:crypto";
import fs from "node:fs";
import path from "node:path";

const WORKER_URL = (process.env.WORKER_URL || "https://renteasy-worker.renteasy-dev.workers.dev").replace(/\/+$/, "");
const APPLY = process.argv.includes("--apply");
const SERVICE_ACCOUNT = process.env.FIREBASE_SERVICE_ACCOUNT || "";
const ADMIN_UID = process.env.ADMIN_UID || "VJV9DL4V8BMCq4FLqfUNYvGONDn2";

function readWebApiKey() {
  if (process.env.FIREBASE_WEB_API_KEY) return process.env.FIREBASE_WEB_API_KEY;
  const file = path.resolve(process.cwd(), "..", "app", "google-services.json");
  if (!fs.existsSync(file)) return "";
  const config = JSON.parse(fs.readFileSync(file, "utf8"));
  return String(config?.client?.[0]?.api_key?.[0]?.current_key || config?.api_key?.[0]?.current_key || "");
}

function base64Url(input) {
  return Buffer.from(input).toString("base64url");
}

function parseServiceAccount(raw) {
  const trimmed = String(raw || "").trim();
  if (!trimmed) throw new Error("Set FIREBASE_SERVICE_ACCOUNT to the service account JSON path.");
  if (trimmed.startsWith("{")) return JSON.parse(trimmed);
  return JSON.parse(fs.readFileSync(trimmed, "utf8"));
}

async function googleToken() {
  const sa = parseServiceAccount(SERVICE_ACCOUNT);
  const now = Math.floor(Date.now() / 1000);
  const header = base64Url(JSON.stringify({ alg: "RS256", typ: "JWT", kid: sa.private_key_id }));
  const claim = base64Url(JSON.stringify({
    iss: sa.client_email,
    scope: "https://www.googleapis.com/auth/datastore",
    aud: sa.token_uri,
    iat: now,
    exp: now + 3600,
  }));
  const pem = String(sa.private_key || "").replace(/\\n/g, "\n");
  const key = crypto.createPrivateKey({ key: pem, format: "pem", type: "pkcs8" });
  const signer = crypto.createSign("RSA-SHA256");
  signer.update(`${header}.${claim}`);
  const assertion = `${header}.${claim}.${signer.sign(key).toString("base64url")}`;
  const res = await fetch(sa.token_uri, {
    method: "POST",
    headers: { "content-type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion,
    }),
  });
  if (!res.ok) throw new Error(`Google OAuth failed: HTTP ${res.status}`);
  return { token: (await res.json()).access_token, projectId: sa.project_id };
}

async function firestoreList(token, projectId, collection) {
  const docs = [];
  let pageToken = "";
  do {
    const suffix = pageToken ? `&pageToken=${encodeURIComponent(pageToken)}` : "";
    const url = `https://firestore.googleapis.com/v1/projects/${projectId}/databases/(default)/documents/${collection}?pageSize=100${suffix}`;
    const res = await fetch(url, { headers: { authorization: `Bearer ${token}` } });
    if (!res.ok) throw new Error(`Firestore list ${collection} failed: HTTP ${res.status}`);
    const body = await res.json();
    if (Array.isArray(body.documents)) docs.push(...body.documents);
    pageToken = body.nextPageToken || "";
  } while (pageToken);
  return docs;
}

async function signInAdmin() {
  const apiKey = readWebApiKey();
  if (!apiKey) throw new Error("Set FIREBASE_WEB_API_KEY or add app/google-services.json.");
  const sa = parseServiceAccount(SERVICE_ACCOUNT);
  const now = Math.floor(Date.now() / 1000);
  const header = base64Url(JSON.stringify({ alg: "RS256", typ: "JWT", kid: sa.private_key_id }));
  const claim = base64Url(JSON.stringify({
    iss: sa.client_email,
    sub: sa.client_email,
    aud: "https://identitytoolkit.googleapis.com/google.identity.identitytoolkit.v1.IdentityToolkit",
    iat: now,
    exp: now + 3600,
    uid: ADMIN_UID,
    claims: { admin: true },
  }));
  const pem = String(sa.private_key || "").replace(/\\n/g, "\n");
  const key = crypto.createPrivateKey({ key: pem, format: "pem", type: "pkcs8" });
  const signer = crypto.createSign("RSA-SHA256");
  signer.update(`${header}.${claim}`);
  const customToken = `${header}.${claim}.${signer.sign(key).toString("base64url")}`;

  const res = await fetch(
    `https://identitytoolkit.googleapis.com/v1/accounts:signInWithCustomToken?key=${encodeURIComponent(apiKey)}`,
    {
      method: "POST",
      headers: { "content-type": "application/json" },
      body: JSON.stringify({ token: customToken, returnSecureToken: true }),
    },
  );
  const body = await res.json();
  if (!res.ok) throw new Error(`Admin sign-in failed: ${body?.error?.message || `HTTP ${res.status}`}`);
  return body.idToken;
}

function parseDataUri(uri) {
  const match = /^data:(image\/[a-zA-Z0-9+.-]+);base64,(.+)$/s.exec(uri);
  if (!match) return null;
  return { contentType: match[1].toLowerCase(), base64: match[2] };
}

function collectLegacyImage(value) {
  if (typeof value !== "string" || !value.startsWith("data:image/")) return null;
  const parsed = parseDataUri(value);
  if (!parsed) return null;
  return { ...parsed, bytes: Buffer.from(parsed.base64, "base64") };
}

function collectItems(collections) {
  const items = [];
  for (const [collection, docs] of collections) {
    for (const doc of docs) {
      const id = doc.name.split("/").pop();
      const fields = doc.fields || {};
      if (collection === "properties") {
        const images = fields.images?.arrayValue?.values || [];
        images.forEach((entry, index) => {
          const image = collectLegacyImage(entry?.stringValue);
          if (image) items.push({ collection, docId: id, field: "images", index, ...image });
        });
        const avatar = collectLegacyImage(fields.ownerAvatarUrl?.stringValue);
        if (avatar) items.push({ collection, docId: id, field: "ownerAvatarUrl", ...avatar });
      } else if (collection === "users") {
        const avatar = collectLegacyImage(fields.avatarUrl?.stringValue);
        if (avatar) items.push({ collection, docId: id, field: "avatarUrl", ...avatar });
      } else {
        const fieldsToSlots = {
          idFrontUrl: "ID_FRONT",
          idBackUrl: "ID_BACK",
          selfieUrl: "SELFIE",
          ownershipProofUrl: "OWNERSHIP_PROOF",
          businessLicenseUrl: "BUSINESS_LICENSE",
        };
        for (const [field, slot] of Object.entries(fieldsToSlots)) {
          const image = collectLegacyImage(fields[field]?.stringValue);
          if (image) items.push({ collection, docId: id, field, slot, ...image });
        }
      }
    }
  }
  return items;
}

function summariseStorageState(collections) {
  let propertyImages = 0;
  let propertyAvatars = 0;
  let userAvatars = 0;
  const verifications = [];
  for (const [collection, docs] of collections) {
    for (const doc of docs) {
      const uid = doc.name.split("/").pop();
      const fields = doc.fields || {};
      if (collection === "properties") {
        propertyImages += (fields.images?.arrayValue?.values || []).filter((entry) =>
          String(entry?.stringValue || "").startsWith("https://"),
        ).length;
        if (String(fields.ownerAvatarUrl?.stringValue || "").startsWith("https://")) propertyAvatars += 1;
      } else if (collection === "users") {
        if (String(fields.avatarUrl?.stringValue || "").startsWith("https://")) userAvatars += 1;
      } else {
        verifications.push({
          uid,
          slots: Object.keys(fields.documents?.mapValue?.fields || {}),
        });
      }
    }
  }
  return { propertyImages, propertyAvatars, userAvatars, verifications };
}

async function migrateOne(idToken, item) {
  const body = {
    collection: item.collection,
    docId: item.docId,
    field: item.field,
    contentType: item.contentType,
    base64: item.base64,
  };
  if (typeof item.index === "number") body.index = item.index;
  const res = await fetch(`${WORKER_URL}/admin/migrate/base64`, {
    method: "POST",
    headers: {
      authorization: `Bearer ${idToken}`,
      "content-type": "application/json",
    },
    body: JSON.stringify(body),
  });
  const response = await res.json().catch(() => ({}));
  if (!res.ok || response.ok !== true) {
    throw new Error(response?.error?.message || `Migration failed: HTTP ${res.status}`);
  }
  return response.data;
}

async function main() {
  console.log(`Mode: ${APPLY ? "APPLY" : "DRY-RUN"} (${WORKER_URL})`);
  const { token, projectId } = await googleToken();
  const names = ["properties", "users", "verifications"];
  const lists = [];
  for (const name of names) {
    lists.push([name, await firestoreList(token, projectId, name)]);
  }
  const items = collectItems(lists);
  const idToken = APPLY ? await signInAdmin() : "";

  for (const item of items) {
    const label = `${item.collection}/${item.docId} ${item.field}${typeof item.index === "number" ? `[${item.index}]` : ""}`;
    console.log(`  ${label} ${Math.round(item.bytes.length / 1024)} KB`);
    if (APPLY) {
      const data = await migrateOne(idToken, item);
      console.log(`    -> ${data.objectKey}`);
    }
  }

  console.log(`\nFound ${items.length} legacy Base64 image(s); ${APPLY ? "processed" : "previewed"} ${items.length}.`);
  if (!APPLY) {
    const state = summariseStorageState(lists);
    console.log(`Remote property images: ${state.propertyImages}`);
    console.log(`Remote property owner avatars: ${state.propertyAvatars}`);
    console.log(`Remote user avatars: ${state.userAvatars}`);
    for (const verification of state.verifications) {
      const slots = verification.slots.length > 0 ? verification.slots.join(", ") : "none";
      console.log(`Verification documents ${verification.uid}: ${slots}`);
    }
    if (items.length > 0) {
      console.log("Use --apply to migrate them through the Worker.");
    }
  }
}

main().catch((error) => {
  console.error(`Migration failed: ${error.message}`);
  process.exit(1);
});

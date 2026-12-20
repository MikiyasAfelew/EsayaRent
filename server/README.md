# RentEasy Worker

Trusted backend for RentEasy (Person B). The Android app remains Kotlin/Compose; this Worker is a separate TypeScript Cloudflare Worker.

The Android app should never contain:
- the Firebase service-account private key,
- the Supabase service-role key,
- the Chapa secret key,
- the Chapa webhook secret.

Those values live only in Worker secrets.

## Current status

Implemented:
- Firebase ID-token verification
- Firestore Admin REST access
- Supabase Storage signed upload URLs
- Public avatar/property-photo finalize
- Private verification-document upload/finalize
- Admin verification document list and signed download URLs
- `admin_audit_logs` writes for document views
- Health check and consistent JSON envelopes

Still pending:
- B3 payment intents and Chapa webhook
- notification routes
- admin verification/property decision routes
- Android `MediaApi`/`MediaStorageRepository` consumption
- admin UI consumption

Until the Android consumption work lands, the app still contains the old Firebase Storage fallback paths.

## Requirements

- Node.js 20 or newer
- npm
- Cloudflare account for deployment
- Supabase project with Storage enabled
- Firebase service account with Firestore access

## Install

```bash
cd server
npm install --no-audit --no-fund
```

If npm reports blocked install scripts, approve the Worker tooling:

```bash
npm install-scripts approve esbuild workerd
```

Check types:

```bash
npm run typecheck
```

## Supabase setup

Create two buckets in the Supabase dashboard:

| Bucket | Access | Purpose |
|---|---|---|
| `public-media` | public read | avatars and property photos |
| `verifications` | private | ID documents, selfie, ownership proof |

The Worker uses the service-role key, so it can sign URLs for both buckets. Only `public-media` should be publicly readable by the Android app.

## Local development

```bash
Copy-Item .dev.vars.example .dev.vars   # PowerShell
# or: cp .dev.vars.example .dev.vars    # macOS/Linux
```

Fill `.dev.vars` with real local values. It is git-ignored.

Important: `FIREBASE_SERVICE_ACCOUNT` must be a single-line JSON string and its `project_id` must match `FIREBASE_PROJECT_ID` in `wrangler.toml` (`renteasy-app-bfd0a`).

Start the local Worker:

```bash
npm run dev
```

Health check:

```bash
curl http://127.0.0.1:8787/health
```

## Deployed secrets

Set these on Cloudflare, never in source code:

```bash
npx wrangler secret put FIREBASE_SERVICE_ACCOUNT
npx wrangler secret put CHAPA_SECRET_KEY
npx wrangler secret put CHAPA_WEBHOOK_SECRET
npx wrangler secret put FCM_PROJECT_ID
npx wrangler secret put SUPABASE_URL
npx wrangler secret put SUPABASE_SERVICE_ROLE_KEY
```

Optional bucket overrides can stay as Wrangler vars if the defaults are not suitable:

```bash
npx wrangler secret put SUPABASE_PUBLIC_BUCKET
npx wrangler secret put SUPABASE_PRIVATE_BUCKET
```

Deploy:

```bash
npm run deploy
```

## API contract

All JSON responses use the Android-compatible envelope:

```json
{
  "ok": true,
  "data": {},
  "error": null
}
```

Errors use:

```json
{
  "ok": false,
  "data": null,
  "error": {
    "code": "UNAUTHORIZED",
    "message": "A valid Firebase ID token is required."
  }
}
```

Protected endpoints require:

```http
Authorization: Bearer <Firebase ID token>
```

| Method | Path | Access | Purpose |
|---|---|---|---|
| `GET` | `/health` | public | Worker health |
| `POST` | `/media/upload-url` | signed-in user | signed public upload URL |
| `POST` | `/media/finalize` | signed-in user | verify upload and save Firestore URL/path |
| `POST` | `/verifications/upload-url` | signed-in user | signed private document upload URL |
| `POST` | `/verifications/finalize` | signed-in user | save private object path |
| `GET` | `/admin/verifications/{uid}/documents` | admin | list document metadata |
| `GET` | `/admin/verifications/{uid}/documents/{slot}/url` | admin | 5-minute signed document URL |

Allowed image types: `image/jpeg`, `image/png`, `image/webp`.
Maximum upload size: 5 MB.

Valid verification slots:
- `ID_FRONT`
- `ID_BACK`
- `SELFIE`
- `OWNERSHIP_PROOF`

## Storage object keys

The Worker generates all keys:

```text
avatars/{uid}/{random-id}.jpg
properties/{propertyId}/{random-id}.jpg
verifications/{uid}/{slot}/{random-id}.jpg
```

The client cannot choose arbitrary Storage paths.

## Firestore writes

Public media finalize writes:

```text
users/{uid}.avatarUrl
properties/{propertyId}.images[]
```

Verification finalize writes only private paths:

```text
verifications/{uid}.userId
verifications/{uid}.status = PENDING_REVIEW
verifications/{uid}.submittedAt
verifications/{uid}.documents.{slot}.objectKey
verifications/{uid}.documents.{slot}.createdAt

users/{uid}.verificationLevel = PENDING_REVIEW
```

No private download URL is stored in Firestore.

Document-view requests write:

```text
admin_audit_logs/{id}
  action: VERIFICATION_DOCUMENT_VIEWED
  adminId
  targetType: verification
  targetId
  slot
  createdAt
```

## Security notes

- Firebase ID tokens are verified by signature, issuer, audience, and expiry.
- Admin routes require `admin === true` in the verified token claims.
- Supabase service credentials are never returned to the client.
- Private verification URLs are short-lived and audited.
- Every response includes `x-request-id` for debugging; tokens and file contents are never logged.

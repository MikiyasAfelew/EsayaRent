# Security Policy & Architecture

This document covers the threat model, secret handling, access controls, and incident response for **RentEasy / EsayaRent**.

## 1. Architecture & Trust Boundary
- **Clients (Android app & Admin Web UI)** are untrusted. They authenticate via Firebase Auth and send Firebase ID tokens (`Authorization: Bearer <token>`) to the Cloudflare Worker.
- **Cloudflare Worker (`server/src/`)** is the sole trusted backend for:
  - Chapa checkout creation & verification (renter bookings & one-time 3% owner listing fees)
  - Price adjustment upgrades & refund ledger writes (`listing_payments`)
  - Signed Supabase Storage upload/download URLs
  - Admin verification & property review decisions (`admin == true` custom claim required)
  - Verified review submissions & rating aggregates (`POST /reviews`)
  - FCM push notifications (`server/src/fcm.ts`)

## 2. Firestore Security Controls (`firestore.rules`)
- **Users:** self-read/update only for safe fields. `isAdmin`, `rating`, `reviewCount`, `isOwner`, `joinedAt` are locked. `verificationLevel` can only transition `BASIC → PENDING_REVIEW` from clients.
- **Properties:** public read only for `APPROVED`, `AVAILABLE`, `RESERVED`, `RENTED`. Owners may create `DRAFT` / `PENDING` with `UNPAID` fee status and `0` paid total. Trust/payment fields (`status`, `isVerified`, `adminComment`, `listingPaymentStatus`, `listingFeePaidTotal`, `paidForPrice`, `listingFeeTxRef`, `listingFeePaidAt`) are Worker/Admin only. Once `listingPaymentStatus == 'PAID'`, `pricePerMonth` cannot be modified directly from the client.
- **Payments, Listing Payments, Reviews, Outbox, Audit Logs:** `allow write: if false;` from clients — Worker service account only.
- **Chats:** restricted to `renterId` and `ownerId`; `senderId` must equal `request.auth.uid`.

## 3. Secret Handling
- Never commit secrets (`server/.dev.vars`, `*.jks`, `*.keystore`, `*service-account*.json`, `.env*`, `local.properties`).
- Production Worker secrets are stored in Cloudflare (`wrangler secret put ...`):
  - `FIREBASE_SERVICE_ACCOUNT`
  - `CHAPA_SECRET_KEY`, `CHAPA_WEBHOOK_SECRET`
  - `SUPABASE_URL`, `SUPABASE_SERVICE_ROLE_KEY`
- Push notification payloads (`server/src/fcm.ts`) strip URLs, tokens, and secret-like keys — only safe IDs and human-readable text are sent.

## 4. Incident Response
1. **Suspected leaked secret:** rotate immediately in Firebase / Chapa / Supabase / Cloudflare (`wrangler secret put`), then purge from git history if committed.
2. **Webhook anomaly:** check `admin_audit_logs`, `payments`, and `listing_payments` in Firestore and Cloudflare Worker logs (`npx wrangler tail`).
3. **Abuse / spam listing:** reject or delete via `/admin`, revoke user token if needed in Firebase Auth.

## 5. Known Limitations (MVP / Academic Simulation)
- Chapa refunds for price decreases and listing cancellations are recorded as **simulated ledger entries** (`simulated: true`) in `listing_payments` while using test-mode keys.
- `SupportEmailSender.kt` still contains a client-side Web3Forms key; move support submissions behind the Worker before production release.
- Legacy Base64 images remain readable through `Base64Fetcher.kt` until existing Firestore records are migrated to Supabase URLs.

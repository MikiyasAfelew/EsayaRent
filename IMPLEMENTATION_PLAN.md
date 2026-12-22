# RentEasy — Comprehensive Implementation Plan (Merged)

**Status:** Planning only. No application source files were modified.  
**Merged from:** `RENTEASY_IMPROVED_IMPLEMENTATION_PLAN.md` (draft v1) and `RENTEASY_IMPLEMENTATION_PLAN_V2.md` (audited v2)  
**Supersedes both source plans.**  
**Audit date:** 2 December 2026  
**Audience:** RentEasy team, supervisor, project jury

---

## 0. Purpose and merge record

This is the single implementation plan for RentEasy. It merges the draft plan and the audited revision into one document rather than leaving the team with two competing versions.

| Source | Role in the merge | What was kept |
|---|---|---|
| `RENTEASY_IMPROVED_IMPLEMENTATION_PLAN.md` | Draft v1 | Product framing, the seven enhancement themes, module/file targets, Addis Ababa coordinate examples, test intentions |
| `RENTEASY_IMPLEMENTATION_PLAN_V2.md` | Audited v2 | Verified code audit, trusted serverless architecture, security rules, payment state machine, admin/FCM designs, acceptance tests, risk register |

**Conflict rule:** where the two documents disagree, the audited v2 design wins. The v1 proposals for client-direct Chapa verification, `isAdmin` as a client-writable field, and Room caching of bookings are rejected. Appendix D records every material difference.

### 0.1 Why the merged plan changes the v1 approach

The draft plan correctly identifies the product gaps and the right broad technologies: OpenStreetMap, Firestore persistence, Room, FCM, and an admin verification flow. It has three weaknesses that would fail a technical defence:

1. **Its payment-security design is not secure.** It proposes calling Chapa’s verification endpoint from the Android app using a secret key stored in `BuildConfig`. A secret shipped in an APK is not a secret. The app already contains a Chapa test secret in `local.properties`, Git history, and the compiled APK.
2. **It assumes security rules that do not exist in the repository.** There are no `firestore.rules` or `storage.rules` files. The current code lets clients write payment status, verification level, property approval status, and admin-like fields.
3. **It treats UI wiring as equivalent to a trusted workflow.** An admin screen without custom claims and rules is cosmetic; FCM without a sender is not push notification; a review dialog that shows a Toast is not a review system.

This merged plan keeps the v1 scope and adds:

- a verified code audit with file-level evidence;
- a **trusted zero-cost serverless tier** for payments, admin decisions, and FCM;
- version-controlled security rules and abuse tests;
- a clear separation between **demo/sandbox** and **production** behaviour;
- an explicit resolution of the “six vs seven” inconsistency;
- acceptance criteria, a test plan, a risk register, and a jury demo script.

**Constraint:** development and the academic pilot must remain free of service fees and credit-card requirements. Section 9 explains where that is genuinely possible and where the proposal must stop claiming “zero cost”.

---

## 1. Executive summary

### 1.1 Product overview

RentEasy is a mobile rental platform for the Ethiopian housing market, focused on urban centres such as Addis Ababa. It connects property owners and prospective renters through property discovery, saved listings, budget-driven price alerts, real-time in-app chat, digital bookings, Chapa/Telebirr payments, and identity/ownership verification flows.

### 1.2 Current state

RentEasy is a strong Compose/Hilt/Firebase prototype with a polished UI. The trust-critical parts are still simulated:

- the map is a static Yandex image with pseudo-random pins;
- price alerts live in `remember` and disappear on navigation;
- Chapa/Telebirr checkout can mark a payment successful without server verification;
- an owner can mark a booking as paid from the owner dashboard;
- there is no Room database, no FCM, no admin panel, no security rules, and no test suite;
- identity documents can fall back to Base64 data inside a user-writable Firestore document.

The correct next step is **not more screens**. It is a small trusted layer plus enforceable rules:

```text
Android app (untrusted)  ──HTTPS──►  Cloudflare Worker (trusted)
        │                                  │
        ├─ Firebase Auth / Firestore        ├─ Chapa initialize + verify
        ├─ Firebase Storage uploads         ├─ Chapa webhook endpoint
        ├─ FCM receiver                     ├─ Firestore Admin REST
        └─ Room cache                       └─ FCM HTTP v1 sender
```

The plan normalises the work into:

- **7 audited gaps**;
- **7 feature outcomes**;
- **6 feature delivery phases**, preceded by a **Phase 0 security gate**.

That resolves the reviewer’s numerical inconsistency without hiding any work.

### 1.3 Critical findings that must be fixed first

| ID | Severity | Finding | Evidence |
|---|---|---|---|
| P0-1 | Critical | A Chapa test secret is tracked in Git and compiled into the APK through `BuildConfig`. | `local.properties`, `app/build.gradle.kts:31`, `CheckoutViewModel.kt:17` |
| P0-2 | Critical | Simulated checkout marks a booking paid without any verification. | `CheckoutViewModel.kt:218`, `CheckoutScreen.kt:400,415` |
| P0-3 | Critical | The owner dashboard sets `PaymentStatus.SUCCESS` when accepting a booking. | `OwnerDashboardViewModel.kt:88-95` |
| P0-4 | Critical | A signed-in user can set their own verification level to any value. | `FirebaseAuthRepository.kt:258-269` |
| P0-5 | Critical | No Firestore/Storage rules are version-controlled; client writes are effectively trusted. | no `firestore.rules` / `storage.rules` in repo |
| P0-6 | High | ID documents can fall back to Base64 inside Firestore instead of private Storage. | `IdentityVerificationScreen.kt:398-442` |
| P0-7 | High | Owners can approve their own property listing from client code. | `OwnerDashboardViewModel.kt:108-112` |
| P0-8 | High | Build artefacts, `.gradle/`, `local.properties`, and `google-services.json` are tracked. | `git ls-files`: 4,745 files under `app/build`, 34 under `.gradle` |
| P1-1 | High | No FCM dependency or service exists, so no device notifications can be delivered. | `app/build.gradle.kts`, `AndroidManifest.xml` |
| P1-2 | High | No unit, instrumentation, DAO, rules, or Worker tests exist. | `app/src/test` and `app/src/androidTest` absent |
| P1-3 | Medium | Reviews are a Toast only; the `Review` model is unused. | `MyBookingsScreen.kt:768-771`, `Review.kt` |
| P1-4 | Medium | Chat contains seeded fake messages and AI auto-replies for demo owners. | `ChatScreen.kt:90-94,335-368` |

**Rule for the team:** do not demo a “secure payment”, “verified admin”, or “push notification” claim until the corresponding P0/P1 item is fixed and tested.

---

## 2. Verified baseline: what exists, what is simulated, what is missing

### 2.1 Strengths worth preserving

| Area | Evidence | Why it matters |
|---|---|---|
| Clean package separation | `data/`, `domain/`, `ui/`, `di/` | Room, repositories, and Worker clients can be added without rewriting the UI. |
| Hilt DI | `AppModule.kt:48-54`, `NetworkModule.kt` | New repositories and the database module slot in cleanly. |
| Compose + Material 3 | `ui/theme/`, all screens | Consistent visual language and dynamic themes. |
| StateFlow ViewModels | `HomeViewModel.kt`, `MapViewModel.kt`, etc. | Survives configuration changes and supports testable state. |
| Email-verification gate | `FirebaseAuthRepository.kt:44-50,89-106` | Unverified users are signed out before entering the app. |
| Firestore real-time reads | `FirebasePropertyRepository.kt:100-164` | Existing feed can remain the remote source of truth. |
| Storage upload with compression fallback | `FirebasePropertyRepository.kt:168-249` | Good low-end-device intent, but the Base64 fallback must not be used for identity documents. |
| Ethiopian branding and ETB formatting | `ui/theme/Color.kt`, checkout/detail screens | Local-context fit is already strong. |
| Existing APK | `app/build/outputs/apk/debug/app-debug.apk` (~23 MB) | There is a runnable baseline; this audit did not rebuild it. |

### 2.2 Gap audit

| # | Gap | Current evidence | Actual behaviour | User/business impact |
|---|---|---|---|---|
| 1 | Static map | `MapScreen.kt:49` static Yandex URL; `:143-147` `seed % 73` pins; `:62` gradient hides copyright | Pins are decorative and unrelated to addresses | Users cannot locate or compare real properties; OSM attribution is hidden, which is a licence problem if OSM is later used |
| 2 | Non-persistent alerts | `PriceAlertsScreen.kt:33-41` `remember { mutableStateOf(...) }`; `:21-26` UI-local model | Three seeded alerts vanish on navigation/restart | The core “price alert” promise is not implemented |
| 3 | Simulated payments | `CheckoutViewModel.kt:101-120` local gateway; `:218` `paymentVerified = !isSandboxApiMode`; `CheckoutScreen.kt:190-203` simulator overlay | A mock OTP/card flow can set `paymentStatus = SUCCESS` | No financial integrity; the reviewer’s first question is unanswered |
| 4 | Missing Room | `app/build.gradle.kts:90-93` declares Room; no `@Entity`, `@Dao`, or `@Database` | Feed is Firestore-only; favourites use `SharedPreferences` | No explicit offline cache; cold start and airplane mode are weak |
| 5 | Unmoderated verification | `IdentityVerificationScreen.kt:450-468` writes `verifications/{uid}` and `PENDING_REVIEW`; `ProfileScreen.kt:259-261` shows “Admin Panel (Web only)” with no action; no route in `Screen.kt` | Documents remain pending forever unless edited in the console | No trust and safety workflow; reviewers cannot approve/reject in-app |
| 6 | No push notifications | No `firebase-messaging` dependency; no service in `AndroidManifest.xml`; no token registration | Chat/booking events are visible only while the app is open | Users miss messages and booking decisions |
| 7 | Dead controls | `PropertyDetailScreen.kt:116` Share; `ChatScreen.kt:181-182,283,302`; `PaymentMethodsScreen.kt:89`; `OwnerDashboardScreen.kt:203,292-297`; `MyBookingsScreen.kt:127`; `MapScreen.kt:100`; `ChatScreen.kt:476` | Buttons do nothing | Feels unfinished and undermines demo credibility |
| 8 | Fake reviews | `MyBookingsScreen.kt:768-771` Toast; `Review.kt` never persisted | “Submit Review” writes nothing | No tenant trust signal; owner rating never changes |
| 9 | No rules/tests/repo hygiene | No rules files; no test dirs; `local.properties` tracked; 4,745 build files tracked | Security depends on console settings and client goodwill | Cannot defend the system technically |

### 2.3 Corrections to claims in the proposal and current plan

| Claim | Reality | Correction in this plan |
|---|---|---|
| “Payment secrets such as `CHAPA_SECRET_KEY` are excluded from version control.” | A `CHASECK_TEST…` key is tracked in `local.properties` and compiled into the APK. | Rotate the key, remove it from the Android build entirely, and put it only in the Worker secret store. |
| “Client-direct verification via Chapa’s verify endpoint is sufficient.” | A secret in an APK can be extracted; a client can also fake a success response. | All Chapa calls move server-side; the app only opens the hosted checkout and observes Firestore. |
| “Add `isAdmin` to the User model and build an admin screen.” | `isAdmin` exists in `User.kt:19` but `FirebaseAuthRepository` never maps it; the profile row has no action. | Use Firebase custom claims plus rules; map the claim; add the route and Worker-backed decisions. |
| “FCM integration will deliver chat and booking notifications.” | FCM requires a trusted sender; a client cannot reliably notify another device. | Add a Worker sender or an outbox + cron; document the free-tier constraint. |
| “Room will be the single source of truth for properties and bookings.” | Caching bookings/payments in unencrypted Room creates a new sensitive-data risk. | Cache public property data and favourites; keep bookings/payments/verifications online-only unless encrypted. |
| “The map will use real GPS coordinates.” | `Property` and `PropertyDto` have no latitude/longitude; Add Property has no coordinate picker. | Add fields, a picker, validation, and a backfill script; mark approximate locations. |
| “Call buttons on property detail and chat.” | Property detail has no call button; chat has a dead call icon; no `ownerPhone` field exists. | Add `ownerPhone`/contact lookup and wire `ACTION_DIAL`; hide when unavailable. |
| “Six prioritised improvements” while listing seven. | The proposal has 7 audited gaps, 6 enhancement headings, and a roadmap that adds FCM. | Use 7 feature outcomes and 6 feature phases; see §3.5. |
| “Entirely zero-cost.” | Firebase Spark is free, but Cloud Functions requires Blaze; Chapa/Telebirr production processing may charge fees. | Zero-cost development/pilot within Spark + Workers free tier; production payment fees are a separate commercial matter. |
| “Documents are encrypted end-to-end.” | Firebase provides TLS and at-rest encryption, not end-to-end encryption. | Change the copy to “encrypted in transit and at rest; restricted to authorised reviewers.” |

---

## 3. Reviewer feedback: resolved answers

### 3.1 Payment security — how real verification and confirmation will work

**Principle:** the Android app is untrusted. It never sees the Chapa secret and never writes `paymentStatus`. Only the Worker, using a service account, can confirm a payment.

#### 3.1.1 Components

| Component | Responsibility |
|---|---|
| Android checkout | Collects billing details, asks the Worker to create a payment intent, opens the returned `checkout_url`, then observes the booking document. |
| Cloudflare Worker `/payments/intent` | Authenticates the Firebase ID token, validates the property/amount/dates, creates the booking, calls Chapa initialize, returns `checkout_url` and `txRef`. |
| Chapa hosted checkout | Performs the actual payment (card, Telebirr, CBE Birr, etc.). |
| Worker `/webhooks/chapa` | Verifies the Chapa signature, re-queries Chapa verify, checks amount/currency/tx_ref, and idempotently marks the booking paid. |
| Firestore `payments/{txRef}` | Immutable audit record written only by the Worker. |
| Firestore rules | Deny all client writes to `payments` and to payment fields on `bookings`. |

#### 3.1.2 End-to-end flow

1. Renter taps **Book Now**. The app calls `POST /payments/intent` with a Firebase ID token, `propertyId`, and rental dates.
2. Worker validates that the property is approved/available and computes the amount **server-side** from the property price and duration. It never trusts an amount sent by the app.
3. Worker creates `bookings/{bookingId}` with `status = PENDING`, `paymentStatus = UNPAID`, and a unique `txRef`.
4. Worker calls `POST https://api.chapa.co/v1/transaction/initialize` with `Authorization: Bearer <CHAPA_SECRET_KEY>` and returns the `checkout_url`.
5. App opens the checkout URL in **Chrome Custom Tabs** (preferred) or a restricted WebView. The user pays with Telebirr/card/CBE Birr on Chapa’s page.
6. Chapa redirects the user to `renteasy://payment/return?tx_ref=...`. The app treats this only as a hint and shows “Verifying payment…”. It does **not** mark anything paid.
7. Chapa sends a webhook to `POST /webhooks/chapa`. The Worker:
   - verifies the signature;
   - re-queries `GET https://api.chapa.co/v1/transaction/verify/{tx_ref}`;
   - checks `status == success`, `amount`, `currency == ETB`, and `tx_ref`;
   - writes `payments/{txRef}` once (idempotent);
   - updates `bookings/{bookingId}` to `CONFIRMED` / `PAID`;
   - updates the property to `RENTED`;
   - queues an FCM notification to renter and owner.
8. If the app is closed, the webhook still completes. On reopen, the Firestore listener shows the paid booking.
9. If verification fails, the booking remains unpaid and the app shows a retry path. The app must fail closed, never open.

#### 3.1.3 Chapa webhook verification details

According to Chapa’s webhook documentation:

- `x-chapa-signature` is the HMAC-SHA256 of the raw JSON event body, signed with the webhook secret.
- `chapa-signature` is the HMAC-SHA256 of the secret key, signed with the secret key.
- Verify **either** header using a timing-safe comparison; reject the request if neither matches.
- Read the raw body before JSON parsing.
- After signature verification, **always** re-query the verify endpoint. Chapa explicitly recommends this.
- Return `200 OK` quickly. Chapa retries every 10 minutes for up to 10 attempts over 72 hours.
- Make processing idempotent: `payments/{txRef}` creation must fail if it already exists, and a repeated webhook must return 200 without double-crediting.

#### 3.1.4 Booking and payment state machine

| State | Set by | Meaning | Allowed next states |
|---|---|---|---|
| `PENDING` + `UNPAID` | Worker on intent | Request created, not paid | `CANCELLED`, `CONFIRMED` |
| `PENDING` + `INITIATED` | Worker before checkout | Checkout opened | `CONFIRMED`, `FAILED`, `CANCELLED` |
| `CONFIRMED` + `PAID` | Worker after verified webhook | Money confirmed | `COMPLETED`, `REFUNDED` (manual) |
| `CANCELLED` + `FAILED` | Worker/owner before payment | Request cancelled | terminal |
| `COMPLETED` + `PAID` | Worker cron/manual after end date | Stay finished | terminal |

**Do not** let the owner’s “Accept” button set `PaymentStatus.SUCCESS`. Owner acceptance is a separate decision (`APPROVED`/`CANCELLED`) and must not imply payment. Add `APPROVED` to `BookingStatus` if the product needs owner approval before payment.

#### 3.1.5 Telebirr decision

The current app has a custom mock OTP/card flow and a direct Chapa initialize path. The cleanest zero-cost approach is:

- **Use Chapa hosted checkout for Telebirr, CBE Birr, and cards.** Chapa supports Telebirr as a payment method, so the user still pays with Telebirr, but RentEasy does not maintain a separate mock OTP flow.
- Remove the mock OTP, card form, 3-D Secure simulator, and “authorize” button from the production path.
- If the project specifically requires a **direct Telebirr H5/API** integration, treat it as a separate stretch goal. It requires merchant credentials, RSA keys, and a callback endpoint; it cannot be claimed as free or complete until those credentials exist.

#### 3.1.6 What must be deleted or disabled

- `CHAPA_SECRET_KEY` from `app/build.gradle.kts` and `BuildConfig`.
- The `CHAPA_TEST_SECRET_KEY` global in `CheckoutViewModel.kt`.
- The “fallback to interactive local gateway” branch in `CheckoutViewModel.kt:101-120`.
- `paymentVerified = !isSandboxApiMode` and any client-side success path in `finalizeBookingStatus`.
- The simulator overlay and mock OTP/card screens in `CheckoutScreen.kt`.
- The owner-dashboard `acceptBooking` setting `PaymentStatus.SUCCESS`.

A debug-only “demo payment” may exist behind a build flag, but it must never write `PAID` to Firestore and must be visibly labelled **DEMO — NOT A REAL PAYMENT**.

#### 3.1.7 Payment acceptance tests

- Normal sandbox payment → webhook → booking `CONFIRMED`/`PAID`, payment audit record present.
- Cancelled payment → booking remains unpaid, property released.
- Failed verification → no paid state.
- Replayed webhook → one payment record, no duplicate effects.
- Wrong signature → HTTP 400, no state change.
- Amount mismatch → rejected.
- Client direct write to `bookings.paymentStatus` or `payments` → permission denied.
- Owner “Accept” → no payment status change.
- App killed after checkout → webhook still completes; reopening shows paid.

---

### 3.2 Admin verification — access control and sensitive documents

**Principle:** `isAdmin` in a user document is not an access-control mechanism. A user can write their own document unless rules prevent it. Admin rights must be a **server-issued custom claim**, enforced by Firestore/Storage rules and by the Worker.

#### 3.2.1 Admin provisioning

- A one-off local script (`tools/set_admin.ts`) uses the Firebase Admin SDK and a service-account key that is never committed.
- It sets the custom claim `admin: true` and writes `admins/{uid}` for auditability.
- The script is run by the team lead/supervisor, not shipped in the app.
- To revoke: set `admin: false` and force token refresh.
- The app reads `getIdTokenResult(true).claims["admin"] == true` after login. The existing `User.isAdmin` field may remain for UI convenience, but it must be derived from the claim, not from a user-writable Firestore field.

#### 3.2.2 Current code gaps

- `User.kt:19` has `isAdmin`, but `FirebaseAuthRepository.kt:70-79` does not map it.
- `ProfileScreen.kt:259-261` renders “Admin Panel (Web only)” with no `onClick`.
- There is no admin route in `Screen.kt` or `RentEasyNavGraph.kt`.
- `IdentityVerificationScreen.kt` writes documents and sets `PENDING_REVIEW` directly from the client.
- `FirebaseAuthRepository.updateVerificationLevel` lets a client set any level.

#### 3.2.3 Required access rules

- `verifications/{uid}`:
  - owner can create/update only their own submission, only with `status = PENDING_REVIEW`, and cannot change `status` afterwards;
  - owner and admin can read;
  - admin decisions are written by the Worker (Admin SDK) and logged;
  - no client can set `VERIFIED`, `FULLY_VERIFIED`, or `REJECTED`.
- `properties/{id}`:
  - owner can create with `status = PENDING`, `isVerified = false`;
  - owner can edit descriptive fields but not `status`, `isVerified`, `ownerId`, `ownerRating`, `reviewCount`;
  - only an admin/Worker can approve/reject/verify.
- `admin_audit_logs/{id}`:
  - admin read only; writes only by the Worker/Admin SDK.
- `admins/{uid}`:
  - read by the user/admin; write only by the Admin SDK.

#### 3.2.4 Sensitive document handling

Current behaviour stores Firebase Storage download URLs in `verifications/{uid}`, and falls back to Base64 data in Firestore if Storage fails. Both are problematic:

- download URLs are bearer tokens and can leak through logs/screenshots;
- Base64 identity documents in a user-writable Firestore document are a serious privacy risk.

Target design:

- Store only the **Storage path** (for example `verifications/{uid}/id_front.jpg`) in Firestore, not a download URL.
- Upload to a private path; do not use public download URLs.
- Storage rules allow read only to the document owner and admins; write only to the owner, with size/type limits.
- The admin app fetches the image through the Storage SDK under admin rules, or the Worker issues a short-lived signed URL.
- Remove the Base64 fallback for identity documents. If Storage fails, the submission fails with a retry message; it must not degrade to Firestore.
- Apply `FLAG_SECURE` to admin document viewers to reduce screenshots.
- Do not cache identity images in Room/Coil disk cache; use in-memory or no cache.
- Log admin access (who viewed/approved/rejected, when).
- Retention: delete rejected documents after a defined period (for example 90 days) and delete all documents after account deletion; document this in a privacy note.
- Change the UI copy from “encrypted end-to-end” to “encrypted in transit and at rest; access restricted to authorised reviewers”.

#### 3.2.5 Admin UI scope

- `AdminVerificationScreen`: list pending submissions, filter by owner/renter, open a detail view, preview ID front/back, selfie, ownership proof, business licence; approve/reject with a reason.
- `AdminPropertyModerationScreen`: list `PENDING` properties; preview images and coordinates; approve/reject; set `isVerified`; log the decision.
- `AdminAuditScreen`: read-only decision history.
- Route guard: if the claim is not `admin`, do not render the screens; rules also deny access.
- The admin row in `ProfileScreen` must have an `onClick` and a real route; remove “Web only”.

#### 3.2.6 Admin acceptance tests

- Non-admin cannot read `verifications` or `admin_audit_logs`.
- Non-admin cannot update `verificationLevel`, `isAdmin`, `properties.status`, or `isVerified`.
- Admin can approve/reject a submission; the user sees the new status in real time.
- Rejection requires a reason; the user sees the reason.
- Unauthenticated access to a verification image is denied.
- Every admin decision creates an audit log.
- A user cannot submit a document with `status = VERIFIED`.

---

### 3.3 Push notifications — how chat and booking notifications are delivered

**Principle:** FCM is a delivery channel, not a sender. A trusted component must decide who receives a notification and call FCM HTTP v1.

#### 3.3.1 Why the current plan is insufficient

The current plan says “add `firebase-messaging-ktx`, register the token, and show notifications”. That only covers the receiving device. It does not explain how a message written by user A causes a notification on user B’s device. Without a sender, FCM will never deliver anything.

#### 3.3.2 Token lifecycle

- Add `com.google.firebase:firebase-messaging-ktx`.
- On login, call `FirebaseMessaging.getInstance().token` and write `users/{uid}/devices/{token}` with `platform`, `updatedAt`, `appVersion`.
- On `onNewToken`, update the device document.
- On logout, delete the device document and call `FirebaseMessaging.deleteToken()`.
- On Android 13+, request `POST_NOTIFICATIONS` at a sensible moment (after login, with rationale). If denied, keep in-app notifications and explain how to enable them.
- Create notification channels in `RentEasyApp.onCreate`: `chat`, `bookings`, `verification`, `price_alerts`.

#### 3.3.3 Sending paths

| Event | Sender | Recipient | Notes |
|---|---|---|---|
| New chat message | Worker `POST /notifications/chat` after the message is written | Other chat participant | Worker verifies the sender is a participant; fetches recipient tokens; sends FCM. |
| Booking approved/rejected/paid | Worker after owner decision or Chapa webhook | Renter and owner as appropriate | Server-generated; never trust a client-supplied recipient. |
| Verification approved/rejected | Worker after admin decision | Applicant | Includes reason in data payload; no sensitive document data in the notification. |
| New property matches price alert | Worker after property approval | Users with matching alerts | Query active alerts by district/price; deduplicate by alert + property. |

For reliability, server-generated events can be written to `notifications_outbox/{id}` and a Worker cron (every minute) can send/retry them. Chat can use a direct Worker call for near-real-time delivery, with the outbox as a retry path.

#### 3.3.4 Notification payload and navigation

- Use a data payload with `type`, `chatId`, `bookingId`, `propertyId`, and a human-readable `title`/`body`.
- Background: FCM displays the notification; tapping opens `MainActivity` with a deep link.
- Foreground: `onMessageReceived` builds a local notification or shows an in-app banner; it must not silently drop the event.
- Add deep links:
  - `renteasy://chat/{chatId}`
  - `renteasy://booking/{bookingId}`
  - `renteasy://property/{propertyId}`
- Use unique `PendingIntent` request codes so notifications do not overwrite each other.
- Do not put ID numbers, document URLs, or payment secrets in notification payloads.

#### 3.3.5 Chat prerequisite

The current chat is not ready for notifications:

- messages are written directly from the Composable to Firestore;
- empty chats are seeded with fake messages (`ChatScreen.kt:90-94`);
- demo owners receive AI auto-replies (`ChatScreen.kt:335-368`);
- guests can write with `senderId = "guest"`.

Before FCM, refactor chat into a `ChatRepository`:

- require authentication;
- enforce that the sender is a participant;
- use `FieldValue.serverTimestamp()` for ordering;
- support message types (`TEXT`, `IMAGE`, `SYSTEM`);
- remove fake seeds and AI replies from release builds;
- validate `chatId`/participants in rules;
- add read receipts/unread counts only if time allows.

#### 3.3.6 Zero-cost caveat

FCM itself is free. The sender is the constraint:

- Firebase Cloud Functions requires the Blaze plan, which requires a billing account/card. That violates the project constraint.
- Use the free Cloudflare Worker tier (or an equivalent free-tier Node host) for the sender. Workers Free currently allows 100,000 requests/day and cron triggers, with no card; CPU is limited to 10 ms per request, so cache the Google OAuth token in KV and keep handlers lean.
- If the team refuses to run any serverless component, then the honest scope is **in-app notifications only**, not push notifications. Do not claim FCM delivery in that case.

#### 3.3.7 Notification acceptance tests

- Chat message from user A produces a notification on user B’s device when the app is backgrounded and foregrounded.
- Tapping the notification opens the correct chat/booking/property.
- Booking approval/rejection notifies the renter.
- Verification decision notifies the applicant.
- Invalid/expired token is removed without crashing.
- Notification permission denial does not break the app.
- No notification contains a document URL or secret.

---

### 3.4 Implementation scope — existing vs proposed

The proposal mixes existing features, simulated features, and future features. This matrix fixes that.

| Area | Current state (evidence) | Proposed in this plan | Classification |
|---|---|---|---|
| Authentication | Email/password, email verification gate (`FirebaseAuthRepository`) | Keep; add custom-claim admin mapping | Existing, harden |
| Property feed | Firestore real-time feed, filters (`HomeViewModel`) | Keep; add Room cache and alert banner | Existing, extend |
| Favourites | `SharedPreferences` (`FavoritesManager`) | Move to Room, per user; migrate existing IDs | Existing, replace |
| Map | Static image + random pins (`MapScreen`) | OSMDroid map, real coordinates, marker selection | Simulated → real |
| Price alerts | In-memory seeded list (`PriceAlertsScreen`) | Firestore CRUD + matching + optional push | Simulated → real |
| Chat | Direct Firestore writes, fake seeds, AI replies | Repository, auth/participant rules, FCM | Partial → production |
| Bookings | Client-created booking, client status updates | Worker-created, server state machine | Partial → production |
| Payments | Chapa initialize + mock OTP/card fallback | Worker intent + webhook + verify + audit | Simulated → real (sandbox) |
| Verification | Client uploads + `PENDING_REVIEW`; no admin | Private Storage + admin decisions + audit | Partial → production |
| Admin | `isAdmin` field not mapped; “Web only” row | Custom claims, in-app verification/property moderation | Missing → real |
| Notifications | None | FCM + Worker sender + channels | Missing → real |
| Reviews | Toast only | Firestore reviews + verified-booking eligibility + aggregates | Simulated → real |
| Offline | Firestore cache only | Room property/favourite cache + offline banner | Missing → real |
| Intents | Dead Share/Call/More/Add/Emoji | Wire or remove every control | Broken → complete |
| Security rules | Not in repo | `firestore.rules`, `storage.rules`, emulator tests | Missing → mandatory |
| Tests | None | Unit, DAO, rules, Worker, UI, manual security | Missing → mandatory |

#### 3.4.1 Demo vs production

| Capability | Academic demo | Production claim |
|---|---|---|
| Chapa | Sandbox test cards/Telebirr; webhook to Worker | Requires live merchant account and fees |
| Telebirr | Via Chapa hosted checkout | Direct Telebirr API only with merchant credentials |
| Admin | Seeded admin account with custom claim | Same, with MFA and audit retention |
| FCM | Worker free tier | Same, with monitoring and quota alerts |
| Map | OSM tiles with attribution | Check OSM tile usage policy or use a free/commercial provider |
| Reviews | Real Firestore records from completed test bookings | Same, plus moderation policy |
| Room | Property/favourite cache | Same; do not cache sensitive documents |

#### 3.4.2 Explicit non-goals

- Real escrow or holding client money.
- Automated refunds/disputes.
- Direct Telebirr production integration without merchant credentials.
- A web admin portal.
- iOS or web client.
- Advanced KYC vendor integration (Smile ID, etc.).
- Multi-language UI.
- Recommendation engine/analytics.
- Storing card numbers/CVV in the app.

---

### 3.5 Project consistency — resolving six vs seven

The original text is internally inconsistent:

- Section 5.2 lists **7 gaps**.
- Sections 6.1–6.6 contain **6 enhancement headings**.
- The roadmap’s Phase 5 adds **FCM**, which is not one of those six headings.
- Therefore “six prioritised improvements” is a drafting error, not a scope decision.

This plan normalises the work as:

**7 feature outcomes**

1. Native intents and dead-control completion
2. Interactive OpenStreetMap
3. Persistent price alerts
4. Room offline cache
5. Admin verification and property moderation
6. Server-verified payments
7. FCM notifications and verified reviews

The seven themes from the draft plan map directly to the work packages:

| Draft v1 theme | Merged work package |
|---|---|
| Native Android system intents (Call & Share) | WP1 |
| Interactive OpenStreetMap (OSMDroid) | WP2 |
| Persistent Firestore price alerts and matching engine | WP3 |
| Room database offline caching | WP4 |
| In-app admin verification and moderation panel | WP5 |
| Secure payment verification and transaction audit logging | WP6 |
| FCM push notifications and verified renter reviews | WP7 |

**6 feature delivery phases** (plus Phase 0 security gate)

| Phase | Features included | Why grouped |
|---|---|---|
| 1 | F1 | Independent, low-risk UX work |
| 2 | F2 + F3 | Both need property coordinates/district data and feed integration |
| 3 | F4 | Depends on the property model being stable after Phase 2 |
| 4 | F5 + F6 | Both need the trusted Worker and rules; admin/payment decisions share audit patterns |
| 5 | F7 | FCM depends on chat/booking events; reviews share the engagement surface |
| 6 | Hardening | Tests, docs, demo, defence |

So: **7 features, 6 phases, 1 security gate**. The count is now explicit and defensible.

---

## 4. Target architecture

### 4.1 High-level diagram

```text
┌─────────────────────────────────────────────────────────────────────┐
│ Android app (untrusted)                                             │
│  Compose + Material 3 · MVVM · Hilt · StateFlow                     │
│                                                                     │
│  UI screens ──► ViewModels ──► Repository interfaces               │
│                                    │                                │
│        ┌───────────────────────────┼───────────────────────────┐    │
│        ▼                           ▼                           ▼    │
│  Firebase Auth             Firestore listeners             Room DB  │
│  Firebase Storage          FCM receiver                     (cache) │
│        │                           │                           │    │
│        └───────────────┬───────────┴───────────────────────────┘    │
│                        │ HTTPS + Firebase ID token                  │
└────────────────────────┼────────────────────────────────────────────┘
                         ▼
┌─────────────────────────────────────────────────────────────────────┐
│ Trusted serverless tier — Cloudflare Worker (free tier)             │
│                                                                     │
│  /payments/intent      /webhooks/chapa       /admin/*               │
│  /notifications/chat   /reviews              /health                │
│                                                                     │
│  Secrets: CHAPA_SECRET_KEY, CHAPA_WEBHOOK_SECRET,                   │
│           FIREBASE_SERVICE_ACCOUNT, FCM_PROJECT_ID                  │
│                                                                     │
│  Calls: Chapa API · Firestore Admin REST · FCM HTTP v1              │
└─────────────────────────────────────────────────────────────────────┘
                         ▲
                         │ webhook (signature verified)
                    ┌────┴────┐
                    │  Chapa  │
                    └─────────┘
```

### 4.2 Trust boundaries

| Boundary | Trusted? | Rule |
|---|---|---|
| Android app | No | May read public data, create own content, and call Worker; may not set payment/verification/admin/property-approval fields. |
| Firestore/Storage rules | Yes | The enforceable contract; every client read/write must pass them. |
| Cloudflare Worker | Yes | Holds secrets; uses Firebase Admin SDK/service account; validates every request. |
| Chapa | External | Webhook signature + re-query; never trust the redirect alone. |
| FCM | External | Delivery only; Worker decides recipients. |
| Admin device | Semi-trusted | Custom claim + rules + audit; `FLAG_SECURE`; no offline caching of documents. |

### 4.3 Why a Worker instead of Firebase Cloud Functions

| Option | Verdict | Reason |
|---|---|---|
| Client-side Chapa verification | Reject | Secret in APK; client can fake success. |
| Firebase Cloud Functions | Reject for this constraint | Requires Blaze/billing account/card, even though usage may be free. |
| Cloudflare Worker + Firebase Admin REST | **Adopt** | Free tier, no card, HTTPS webhook, cron, secrets, enough for a pilot. |
| No backend, keep simulation | Reject for production claims | Cannot satisfy payment verification, admin security, or push notifications. |

**Implementation note:** Cloudflare Workers Free has a 10 ms CPU limit per request. Cache the Google OAuth access token in Workers KV and refresh it on a cron; keep JSON parsing and crypto minimal. If the team cannot make the Worker reliable, the honest fallback is to scope payments/notifications as “sandbox/demo only” and say so in the defence.

### 4.4 Package layout

```text
com.renteasy.app
├── data
│   ├── api/                 # Worker API (not Chapa secret calls)
│   ├── dto/                 # Firestore/Worker DTOs
│   ├── local/               # Room: PropertyEntity, PropertyDao, AppDatabase
│   ├── repository/          # Firebase + Room + Worker implementations
│   └── notifications/       # FCM service, token manager
├── domain
│   ├── model/               # Property, User, Booking, PriceAlert, Review, Payment
│   └── repository/          # Interfaces
├── di/                      # AppModule, NetworkModule, DatabaseModule
└── ui
    ├── navigation/          # Screen routes, admin guards, deep links
    ├── screens/
    │   ├── admin/           # Admin verification + property moderation
    │   ├── alerts/          # Persistent price alerts
    │   ├── map/             # OSMDroid
    │   ├── checkout/        # Worker-based checkout
    │   └── ...
    └── components/          # Intent utils, shared UI
```

**Server repository (new):**

```text
server/
├── wrangler.toml
├── package.json
├── src/
│   ├── index.ts             # Router
│   ├── auth.ts              # Firebase ID token verification
│   ├── firebase.ts          # Firestore Admin REST + OAuth token cache
│   ├── chapa.ts             # Initialize, verify, webhook signature
│   ├── fcm.ts               # HTTP v1 sender
│   ├── payments.ts
│   ├── admin.ts
│   ├── reviews.ts
│   └── notifications.ts
└── test/
```

---

## 5. Data contracts and security rules

### 5.1 Firestore collections

| Collection | Key fields | Read | Write |
|---|---|---|---|
| `users/{uid}` | `fullName`, `phone`, `email`, `isOwner`, `verificationLevel`, `rating`, `reviewCount`, `joinedAt` | Owner + admin; public profile subset if needed | Owner may update safe fields only; `verificationLevel`, `rating`, `isAdmin` server-only |
| `users/{uid}/price_alerts/{alertId}` | `district`, `maxPrice`, `category?`, `isEnabled`, `createdAt`, `lastNotifiedAt` | Owner | Owner CRUD |
| `users/{uid}/devices/{token}` | `platform`, `appVersion`, `updatedAt` | Owner/admin | Owner create/delete; Worker read |
| `properties/{id}` | `title`, `district`, `pricePerMonth`, `latitude`, `longitude`, `locationPrecision`, `ownerId`, `ownerPhone`, `status`, `isVerified`, `averageRating`, `reviewCount` | Public if approved/available; owner/admin otherwise | Owner safe fields only; status/verification/rating server-only |
| `properties/{id}/reviews/{reviewId}` | `bookingId`, `userId`, `rating`, `comment`, `createdAt` | Public | Worker only |
| `bookings/{id}` | `propertyId`, `userId`, `ownerId`, `amount`, `status`, `paymentStatus`, `txRef`, dates | Participant + admin | Worker only |
| `payments/{txRef}` | `bookingId`, `userId`, `amount`, `currency`, `method`, `status`, `chapaRef`, `verifiedAt` | Participant + admin | Worker only |
| `verifications/{uid}` | `status`, `idFrontPath`, `idBackPath`, `selfiePath`, `ownershipPath`, `submittedAt`, `reviewedAt`, `reviewedBy`, `rejectionReason` | Owner + admin | Owner create/update with status PENDING; admin decisions via Worker |
| `admin_audit_logs/{id}` | `adminId`, `action`, `targetType`, `targetId`, `reason`, `createdAt` | Admin | Worker only |
| `chats/{chatId}` | `renterId`, `ownerId`, `lastMessage`, `timestamp` | Participants | Participants; validated |
| `chats/{chatId}/messages/{id}` | `senderId`, `text`, `type`, `timestamp` | Participants | Sender only; server timestamp |
| `notifications_outbox/{id}` | `userId`, `type`, `title`, `body`, `data`, `status`, `attempts`, `createdAt` | Admin | Worker only |
| `alert_matches/{alertId_propertyId}` | `alertId`, `userId`, `propertyId`, `notifiedAt` | Owner/admin | Worker only |
| `reports/{id}` | `reporterId`, `targetType`, `targetId`, `reason`, `status` | Reporter/admin | Reporter create; admin update via Worker |

### 5.2 Kotlin model changes

| Model | Change | Reason |
|---|---|---|
| `Property` | Add `latitude: Double?`, `longitude: Double?`, `locationPrecision: LocationPrecision = APPROXIMATE`, `ownerPhone: String?`, `averageRating: Float`, `reviewCount: Int` | Map, call intent, reviews |
| `PropertyDto` | Mirror new fields; default null/0 for old documents | Backward compatibility |
| `User` | Keep `isAdmin` for UI but derive from custom claim; add `rating`, `reviewCount`; map them in `FirebaseAuthRepository` | Admin/reviews |
| `Booking` | Add `txRef`, `amount`, `currency`; add `APPROVED` status if owner approval is required | Payment audit/state machine |
| `PaymentStatus` | Keep `UNPAID`, `INITIATED`, `SUCCESS`, `FAILED`; optionally add `REFUNDED` | State machine |
| New `PriceAlert` | Move out of `PriceAlertsScreen.kt` into `domain/model` | Persistence and testing |
| New `Payment` | `txRef`, `bookingId`, `amount`, `status`, `method`, `verifiedAt` | Audit |
| New `DeviceToken` | `token`, `platform`, `updatedAt` | FCM |
| `Review` | Reuse; add `createdAt` (already), optional `ownerReply` | Persistence |

### 5.3 Worker API endpoints

| Method | Path | Auth | Purpose |
|---|---|---|---|
| `POST` | `/payments/intent` | Firebase ID token | Validate property, compute amount, create booking, call Chapa initialize |
| `POST` | `/webhooks/chapa` | Chapa signature | Verify and confirm payment idempotently |
| `GET` | `/payments/{txRef}` | Firebase ID token + participant | Return server payment status for polling |
| `POST` | `/bookings/{id}/decision` | Firebase ID token + owner | Approve/reject a request without touching payment |
| `POST` | `/admin/verifications/{uid}/decision` | Admin claim | Approve/reject verification; write audit; notify |
| `POST` | `/admin/properties/{id}/decision` | Admin claim | Approve/reject/verify listing; write audit; notify |
| `POST` | `/notifications/chat` | Firebase ID token + participant | Send FCM for a new message |
| `POST` | `/reviews` | Firebase ID token + completed booking | Create review + update aggregates |
| `POST` | `/internal/price-alert-match` | Service token/admin | Match a newly approved property to alerts |
| `GET` | `/health` | Public | Liveness/version check |

All endpoints return a stable JSON envelope: `{ ok: boolean, data?: ..., error?: { code, message } }`. Do not leak stack traces or Firestore paths.

### 5.4 Firestore rules outline

These are illustrative; the final rules must be tested in the Firebase emulator. The key point is that **client writes to trust fields are denied**, not merely hidden in the UI.

```javascript
rules_version = '2';
service cloud.firestore {
  match /databases/{database}/documents {

    function signedIn() { return request.auth != null; }
    function isAdmin() { return signedIn() && request.auth.token.admin == true; }
    function isSelf(uid) { return signedIn() && request.auth.uid == uid; }

    match /users/{uid} {
      allow read: if isSelf(uid) || isAdmin();
      allow create: if isSelf(uid)
        && request.resource.data.isAdmin == false
        && request.resource.data.verificationLevel == 'BASIC';
      allow update: if isSelf(uid)
        && !request.resource.data.diff(resource.data).affectedKeys()
             .hasAny(['isAdmin', 'verificationLevel', 'rating', 'reviewCount', 'isOwner']);
      allow delete: if false;
    }

    match /properties/{id} {
      allow read: if resource.data.status in ['APPROVED', 'AVAILABLE', 'RESERVED', 'RENTED']
        || isAdmin()
        || (signedIn() && resource.data.ownerId == request.auth.uid);
      allow create: if signedIn()
        && request.resource.data.ownerId == request.auth.uid
        && request.resource.data.status == 'PENDING'
        && request.resource.data.isVerified == false;
      allow update: if isAdmin()
        || (signedIn() && resource.data.ownerId == request.auth.uid
            && !request.resource.data.diff(resource.data).affectedKeys()
                 .hasAny(['status', 'isVerified', 'ownerId', 'averageRating', 'reviewCount']));
      allow delete: if isAdmin()
        || (signedIn() && resource.data.ownerId == request.auth.uid
            && resource.data.status == 'PENDING');
    }

    // Trusted writes only: bookings, payments, reviews, audit logs, outbox.
    match /bookings/{id} {
      allow read: if signedIn() && (resource.data.userId == request.auth.uid
        || resource.data.ownerId == request.auth.uid || isAdmin());
      allow write: if false;
    }
    match /payments/{txRef} {
      allow read: if signedIn() && (resource.data.userId == request.auth.uid || isAdmin());
      allow write: if false;
    }
    match /properties/{id}/reviews/{reviewId} {
      allow read: if true;
      allow write: if false;
    }
    match /admin_audit_logs/{id} {
      allow read: if isAdmin();
      allow write: if false;
    }
    match /notifications_outbox/{id} {
      allow read, write: if false;
    }

    match /verifications/{uid} {
      allow read: if isSelf(uid) || isAdmin();
      allow create: if isSelf(uid)
        && request.resource.data.status == 'PENDING_REVIEW'
        && request.resource.data.userId == uid;
      allow update: if isSelf(uid)
        && request.resource.data.status == resource.data.status; // cannot self-approve
      allow delete: if false;
    }

    match /users/{uid}/price_alerts/{alertId} {
      allow read, write: if isSelf(uid);
    }

    match /chats/{chatId} {
      allow read: if signedIn()
        && (resource.data.renterId == request.auth.uid || resource.data.ownerId == request.auth.uid);
      allow create: if signedIn()
        && (request.resource.data.renterId == request.auth.uid
            || request.resource.data.ownerId == request.auth.uid);
      allow update: if signedIn()
        && (resource.data.renterId == request.auth.uid || resource.data.ownerId == request.auth.uid);

      match /messages/{messageId} {
        allow read: if signedIn()
          && (get(/databases/$(database)/documents/chats/$(chatId)).data.renterId == request.auth.uid
              || get(/databases/$(database)/documents/chats/$(chatId)).data.ownerId == request.auth.uid);
        allow create: if signedIn()
          && request.resource.data.senderId == request.auth.uid
          && (get(/databases/$(database)/documents/chats/$(chatId)).data.renterId == request.auth.uid
              || get(/databases/$(database)/documents/chats/$(chatId)).data.ownerId == request.auth.uid);
        allow update, delete: if false;
      }
    }
  }
}
```

**Rules testing is mandatory.** Use the Firebase Emulator Suite and `@firebase/rules-unit-testing` to prove that a normal user cannot:

- set `isAdmin`, `verificationLevel`, `rating`, or `isOwner`;
- set `properties.status = APPROVED` or `isVerified = true`;
- update `bookings.paymentStatus` or create `payments`;
- read another user’s verification or documents;
- write a review without a completed booking (Worker check);
- send a chat message as another user.

### 5.5 Storage layout and rules

```text
avatars/{uid}.jpg                         public read; owner write
properties/{propertyId}/{index}.jpg       public read; property owner write
verifications/{uid}/id_front.jpg          owner + admin read; owner write; private
verifications/{uid}/id_back.jpg           owner + admin read; owner write; private
verifications/{uid}/selfie.jpg            owner + admin read; owner write; private
verifications/{uid}/ownership_proof.jpg   owner + admin read; owner write; private
```

```javascript
rules_version = '2';
service firebase.storage {
  match /b/{bucket}/o {
    match /verifications/{uid}/{file} {
      allow read: if request.auth != null
        && (request.auth.uid == uid || request.auth.token.admin == true);
      allow write: if request.auth != null
        && request.auth.uid == uid
        && request.resource.size < 5 * 1024 * 1024
        && request.resource.contentType.matches('image/.*');
    }
    match /avatars/{uid}.jpg {
      allow read: if true;
      allow write: if request.auth != null && request.auth.uid == uid
        && request.resource.size < 2 * 1024 * 1024
        && request.resource.contentType.matches('image/.*');
    }
    match /properties/{propertyId}/{file} {
      allow read: if true;
      allow write: if request.auth != null
        && request.resource.size < 5 * 1024 * 1024
        && request.resource.contentType.matches('image/.*');
      // Tighten with a Firestore get() ownership check if needed.
    }
  }
}
```

### 5.6 Booking/payment schema migration

- Add `txRef`, `amount`, `currency`, `paymentMethod` to `Booking`/DTO with defaults.
- Existing bookings without `txRef` remain readable; they cannot be marked paid by the new flow. Add a one-off migration only if needed for the demo.
- Do not rename existing `PENDING`/`CONFIRMED` values in a way that breaks old documents. Add `APPROVED` if needed; map unknown values to `PENDING` in DTO parsing.
- Keep `PaymentStatus.SUCCESS` as the persisted value if you prefer; the important change is **who writes it** (Worker only), not the label.

---

## 6. Detailed work packages

Each work package lists the outcome, current evidence, changes, acceptance criteria, tests, and risks. Phases in §7 group them.

### WP1 — Native intents and dead-control completion (F1)

**Outcome:** Every visible control either works, is disabled with an explanation, or is removed. No dead buttons remain.

**Primary files:** `PropertyDetailScreen.kt`, `ChatScreen.kt`, `PaymentMethodsScreen.kt`, `OwnerDashboardScreen.kt`, `MapScreen.kt`, `MyBookingsScreen.kt`, `RentEasyNavGraph.kt`; new `ui/components/IntentUtils.kt`; `Property.kt`, `PropertyDto.kt`, `AddPropertyViewModel.kt`.

**Current evidence:**

- Share: `PropertyDetailScreen.kt:116` empty lambda.
- Call/More: `ChatScreen.kt:181-182` empty lambdas.
- Add attachment/emoji: `ChatScreen.kt:283,302` empty lambdas.
- Add payment method: `PaymentMethodsScreen.kt:89` empty lambda.
- Owner dashboard “View All”, search, location: `OwnerDashboardScreen.kt:203,292-297`.
- Map search: `MapScreen.kt:100`.
- Chat list search: `ChatScreen.kt:476`.
- Bookings dead icon: `MyBookingsScreen.kt:127`.
- Verification “Contact Support”: `RentEasyNavGraph.kt:361` empty lambda.

**Changes:**

1. Create `ui/components/IntentUtils.kt`:
   - `dial(context, phone)` using `Intent.ACTION_DIAL` and `tel:`; no `CALL_PHONE` permission; catch `ActivityNotFoundException`; hide/disable when phone is blank.
   - `shareProperty(context, property)` using `Intent.ACTION_SEND`, `type = "text/plain"`, `EXTRA_TEXT` with title, district, price, and deep link; `Intent.createChooser`.
2. Add `ownerPhone` to `Property`/`PropertyDto`; populate from the owner’s profile in `AddPropertyViewModel`; backfill existing properties from `users/{ownerId}` or hide the call action until available.
3. Add a call button to property detail only if `ownerPhone` exists; wire chat call to the other participant’s phone. Gate to authenticated users; do not expose phone to guests.
4. Add deep links (`https://renteasy.app/p/{id}` and `renteasy://property/{id}`) and an intent filter; share the link.
5. Chat “More”: open a bottom sheet with View profile, Report, Clear chat. “Report” writes `reports/{id}`; “Clear chat” is local; “Block” is local. If not implemented in time, remove the icon.
6. Attachments/emoji: implement image attachment (Storage + message type `IMAGE`) and a simple emoji row, or remove both icons. Do not leave them dead.
7. Payment methods: rename to **Payout preferences** for owners; store only Telebirr/CBE mobile numbers (masked) in `users/{uid}/payout_methods`; no PAN/CVV. If renters do not need it, remove the screen from the renter profile.
8. Owner dashboard: “View All” → My Listings; search/location → filter or remove; map search → search dialog or remove; chat search → filter conversations or remove; bookings icon → booking detail; support → email/chat intent.

**Acceptance criteria:**

- Tapping Share opens the Android chooser with a useful message and link.
- Tapping Call opens the dialler with the correct number; no call is placed automatically.
- No empty `onClick = { }` remains in `ui/screens` (grep check).
- A missing phone/email produces a disabled control or a clear message, not a crash.
- Payment preferences never store full card numbers/CVV.

**Tests:** Espresso Intents for `ACTION_DIAL`/`ACTION_SEND`; manual chooser test; grep/CI check for empty lambdas.

**Risks:** owner phone privacy; deep-link domain ownership; scope creep in chat attachments. Mitigate by gating call to signed-in users and removing unimplemented controls.

---

### WP2 — Interactive OpenStreetMap (F2)

**Outcome:** A pan/zoom map with real property coordinates, visible attribution, and a selected-property card.

**Primary files:** `app/build.gradle.kts`, `Property.kt`, `PropertyDto.kt`, `MapScreen.kt`, `MapViewModel.kt`, `AddPropertyScreen.kt`, `AddPropertyViewModel.kt`.

**Current evidence:** `MapScreen.kt:49` static Yandex image; `:143-147` seeded pins; `:62` hides copyright; `MapViewModel` has no coordinates; `Property`/`PropertyDto`/`AddPropertyViewModel` have no lat/lng.

**Changes:**

1. Add `org.osmdroid:osmdroid-android:6.1.20` (current stable).
2. Add `latitude`, `longitude`, `locationPrecision` to `Property` and `PropertyDto`; default null/APPROXIMATE for old docs.
3. Add a coordinate picker to Add Property:
   - tap map to set pin, or “use current location” with runtime permission;
   - validate Addis Ababa bounds (approximately 8.8–9.2 N, 38.6–39.0 E);
   - fall back to a district centroid with `locationPrecision = APPROXIMATE`.
4. Backfill existing properties with a script or admin action using district centroids; label approximate pins. The draft plan’s seed values are a useful starting point, but verify them with a geocoder before use:

   | District | Approximate centroid (lat, lng) |
   |---|---|
   | Bole | 9.008, 38.789 |
   | Kazanchis | 9.022, 38.763 |
   | Sarbet | 8.995, 38.735 |
   | Piassa | 9.035, 38.751 |

   These are neighbourhood centroids for backfill only; they are not a substitute for a landlord-confirmed pin.
5. Replace `MapScreen` with `AndroidView(MapView)`:
   - lifecycle-aware `onResume`/`onPause`/`onDetach`;
   - `TileSourceFactory.MAPNIK`, user agent, tile cache;
   - keep “© OpenStreetMap contributors” visible — do not hide it with a gradient;
   - markers for approved/available properties; use price-badge markers where space allows; marker click selects; bottom card navigates to detail;
   - show a clear empty state when no property has coordinates.
6. Map search: for MVP, filter the already-loaded approved properties client-side; document that a geohash/range query is the scaling path.
7. Optional: cluster markers if the feed grows; do not add a paid map SDK.

**Acceptance criteria:**

- Pinch-to-zoom, pan, and marker taps work on a physical device.
- Pins correspond to stored coordinates, not `id.hashCode()`.
- A property without coordinates shows an approximate district pin or is excluded with an explanation.
- OSM attribution is visible.
- Map works after rotation and app background/foreground.
- No Google Maps API key or billing account is required.

**Tests:** unit tests for bounds/centroid; manual pan/zoom/rotation; screenshot for attribution; offline tile-cache check.

**Risks:** OSM tile usage policy; approximate locations may mislead. Mitigate with attribution, user agent, caching, and an “approximate location” label. Do not bulk-download tiles.

---

### WP3 — Persistent price alerts (F3)

**Outcome:** Alerts survive navigation/restart, can be created/toggled/deleted, and match new listings.

**Primary files:** `PriceAlertsScreen.kt`; new `domain/model/PriceAlert.kt`, `domain/repository/PriceAlertRepository.kt`; `HomeScreen.kt`, `HomeViewModel.kt`.

**Current evidence:** `PriceAlertsScreen.kt:33-41` in-memory list; `:21-26` UI-local model; three seeded alerts; no repository.

**Changes:**

1. Move `PriceAlert` to `domain/model` with `id`, `district`, `maxPrice`, `category?`, `isEnabled`, `createdAt`, `lastNotifiedAt`.
2. Add `PriceAlertRepository`:
   - Firestore `users/{uid}/price_alerts/{alertId}`;
   - `observeAlerts()`, `createAlert()`, `setEnabled()`, `deleteAlert()`;
   - validate max 10 alerts per user, positive price, non-blank district.
3. Add `PriceAlertsViewModel`; remove `remember` state and seeded alerts; show loading/empty/error states.
4. Add a pure `PriceAlertMatcher`:
   ```kotlin
   fun matches(alert: PriceAlert, property: Property): Boolean =
       alert.isEnabled &&
       alert.district.equals(property.district, ignoreCase = true) &&
       property.pricePerMonth <= alert.maxPrice
   ```
5. Home feed: combine properties + alerts; show “N properties match your alerts” banner; dismiss/seen state stored locally or in `users/{uid}`.
6. Optional push: after property approval, Worker queries active alerts by district/price and sends FCM; deduplicate in `alert_matches`.
7. Rules: owner-only CRUD under `users/{uid}/price_alerts`.

**Acceptance criteria:**

- Create an alert, navigate away/back, restart the app: alert still exists.
- Toggle/delete persists.
- A newly approved matching property appears in the banner/count.
- A non-matching property does not match.
- Another user cannot read/write the alerts.
- No seeded demo alerts appear for a new user.

**Tests:** matcher unit tests (district case, price boundary, disabled alert, category); repository emulator test; UI restart test.

**Risks:** collection-group query indexes for push; alert spam. Mitigate with a max-alert limit and dedupe.

---

### WP4 — Room offline cache (F4)

**Outcome:** The feed opens instantly from cache and remains usable in airplane mode; favourites are per-user and persistent.

**Primary files:** new `data/local/PropertyEntity.kt`, `FavoriteEntity.kt`, `PropertyDao.kt`, `AppDatabase.kt`, `di/DatabaseModule.kt`; `FirebasePropertyRepository.kt`; `FavoritesManager.kt`.

**Current evidence:** Room declared in `app/build.gradle.kts:90-93`; no `@Entity`/`@Dao`/`@Database`; favourites in `SharedPreferences` (`FavoritesManager`).

**Scope decision:** cache **public property data and favourites only**. Do not cache `bookings`, `payments`, `verifications`, or identity documents in unencrypted Room. Those remain online-only. This is a deliberate correction to the current plan’s “PropertyEntity, BookingEntity” proposal.

**Changes:**

1. Create `data/local/PropertyEntity.kt`:
   - scalar fields plus `imagesJson`, `amenitiesJson`, `cachedAt`, `latitude`, `longitude`, `locationPrecision`.
2. Create `data/local/FavoriteEntity.kt`:
   - `propertyId`, `userId`, `createdAt`; composite key.
3. Create `PropertyDao`:
   - `observeAll(): Flow<List<PropertyEntity>>`
   - `observeById(id): Flow<PropertyEntity?>`
   - `upsertAll(list)`, `deleteMissing(ids)`, `clear()`, `count()`.
4. Create `AppDatabase` (`@Database`, version 1, export schema) and `DatabaseModule` (Hilt `@Singleton`).
5. Update `FirebasePropertyRepository`:
   - emit Room cache first;
   - attach Firestore listener and upsert on snapshot;
   - on network error, keep cache and expose `isOffline`/`lastSynced`;
   - `addProperty`/`updateProperty`/`deleteProperty` write Firestore, then update Room;
   - filter cached data to approved/available statuses.
6. Update `FavoritesManager` to use Room or keep SharedPreferences but migrate existing IDs; ensure favourites are scoped to the signed-in user and cleared on logout.
7. Add an offline banner (“Showing cached listings”) and disable booking/payment actions while offline.
8. Cache eviction: keep the most recent N properties (for example 200) or 7 days; do not let the DB grow unbounded.
9. Note: Firestore already has offline persistence; Room is an explicit, queryable cache and satisfies the academic requirement. Do not claim Room is the only offline mechanism.

**Acceptance criteria:**

- First online launch populates Room.
- Airplane mode + cold start shows the cached feed.
- A favourite toggled offline survives restart and syncs when online.
- A different user does not see the previous user’s favourites.
- Room contains no booking/payment/verification data.
- Schema export is committed.

**Tests:** in-memory Room DAO tests; repository cache-first test with a fake Firestore; airplane-mode manual test; migration test.

**Risks:** cache staleness; duplicate source of truth; sensitive data leakage. Mitigate with timestamps, approved-only caching, and no sensitive entities.

---

### WP5 — Admin verification and property moderation (F5)

**Outcome:** An in-app admin can review identity documents and property listings, approve/reject with a reason, and every decision is audited.

**Primary files:** `User.kt`, `FirebaseAuthRepository.kt`, `ProfileScreen.kt`, `Screen.kt`, `RentEasyNavGraph.kt`; new `ui/screens/admin/AdminVerificationScreen.kt`, `AdminPropertyModerationScreen.kt`, `AdminAuditScreen.kt` and ViewModels; `IdentityVerificationScreen.kt`, `VerificationStatusScreen.kt`; `server/` admin endpoints.

**Current evidence:** `User.isAdmin` exists but is not mapped (`FirebaseAuthRepository.kt:70-79`); `ProfileScreen.kt:259-261` has a dead “Admin Panel (Web only)” row; no route; verification submissions are client-written; owners can self-approve properties (`OwnerDashboardViewModel.kt:108-112`).

**Changes:**

1. Provision admin custom claims with `tools/set_admin.ts` (Admin SDK, local only).
2. Map the claim in `FirebaseAuthRepository`:
   ```kotlin
   val token = firebaseUser.getIdToken(true).await()
   val isAdmin = token.claims["admin"] == true
   ```
   Use the claim for `User.isAdmin`; do not read a user-writable field.
3. Add `Screen.AdminVerification`, `Screen.AdminProperties`, `Screen.AdminAudit`; route guards; wire the profile row.
4. Build `AdminVerificationScreen`:
   - list pending `verifications`;
   - detail viewer for ID front/back, selfie, ownership proof, business licence;
   - approve (`ID_VERIFIED`/`FULLY_VERIFIED`) or reject with reason;
   - call Worker `/admin/verifications/{uid}/decision`;
   - show status/reason to the applicant in `VerificationStatusScreen`.
5. Build `AdminPropertyModerationScreen`:
   - list `PENDING` properties;
   - preview images, price, district, coordinates;
   - approve/reject/verify; call Worker `/admin/properties/{id}/decision`;
   - remove owner self-approval from `OwnerDashboardViewModel`.
6. Harden document upload:
   - store Storage paths, not download URLs;
   - remove the Base64 fallback for identity docs;
   - apply Storage rules;
   - `FLAG_SECURE` on admin viewers;
   - audit log on view/approve/reject;
   - retention/deletion policy.
7. Update UI copy: “encrypted in transit and at rest; restricted to authorised reviewers”.

**Acceptance criteria:**

- A normal user sees no admin entry point and cannot read pending verifications.
- An admin sees pending submissions and can approve/reject.
- Approval updates the applicant’s status in real time; rejection shows the reason.
- Every decision creates an audit log with admin ID, target, action, reason, timestamp.
- An owner cannot approve their own property.
- Verification images are not publicly readable.
- No Base64 identity document is written to Firestore.

**Tests:** rules tests for non-admin denial; Worker tests for decisions/audit; UI test for approve/reject; manual test with two accounts (admin + applicant).

**Risks:** custom-claim propagation (force refresh); sensitive document leakage (private Storage, no cache); admin account compromise (MFA, audit, revocation).

---

### WP6 — Server-verified payments (F6)

**Outcome:** A booking becomes paid only after Chapa confirms the transaction to the Worker; no client can mark it paid.

**Primary files:** `CheckoutViewModel.kt`, `CheckoutScreen.kt`, `ChapaApiService.kt`, `FirebaseBookingRepository.kt`, `OwnerDashboardViewModel.kt`; new `data/repository/PaymentRepository.kt`; `server/` Worker payment and webhook endpoints.

**Current evidence:** `CheckoutViewModel.kt` calls Chapa initialize with a client secret; `:101-120` falls back to a local simulator; `:218` treats simulation as verified; `OwnerDashboardViewModel.kt:88-95` marks paid on owner acceptance; no `payments` audit collection.

**Changes:**

1. Stand up the Worker:
   - `wrangler.toml`, secrets, `/health`;
   - Firebase ID token verification;
   - Firestore Admin REST client with cached OAuth token;
   - Chapa initialize/verify client.
2. Implement `POST /payments/intent`:
   - authenticate the user;
   - validate property status/ownership/dates;
   - compute amount server-side;
   - create booking with `PENDING`/`UNPAID`;
   - call Chapa initialize;
   - return `checkoutUrl`, `txRef`, `bookingId`.
3. Implement `POST /webhooks/chapa`:
   - verify `x-chapa-signature` or `chapa-signature` with timing-safe comparison;
   - re-query verify;
   - check status/amount/currency/tx_ref;
   - idempotently write `payments/{txRef}` and update booking/property;
   - queue FCM notifications.
4. Update Android:
   - remove Chapa secret and `ChapaApiService` secret usage;
   - `CheckoutViewModel` calls `PaymentRepository.createIntent(...)`;
   - open `checkoutUrl` in Chrome Custom Tabs (add `androidx.browser:browser`);
   - on return, poll `GET /payments/{txRef}` or observe the booking; show “Verifying…” until the Worker confirms;
   - remove the simulator overlay/mock OTP/card screens from release;
   - show explicit success/failure/cancel states.
5. Update `OwnerDashboardViewModel`:
   - accept/reject only changes booking status (not payment);
   - remove `PaymentStatus.SUCCESS` from owner acceptance.
6. Add Firestore rules: deny client writes to `bookings`, `payments`; participants can read their own.
7. Add audit fields: `txRef`, `amount`, `currency`, `method`, `chapaReference`, `verifiedAt`, `rawStatus`. The `payments/{txRef}` record carried over from the draft plan should look like this (written only by the Worker):

   ```json
   {
     "txRef": "TX-1718000000",
     "bookingId": "BOOK-102",
     "userId": "user_abc",
     "amount": 35000,
     "currency": "ETB",
     "method": "CHAPA",
     "status": "SUCCESS",
     "chapaReference": "CHAPA-REF-...",
     "verifiedAt": "SERVER_TIMESTAMP"
   }
   ```
8. Add a `payments` admin/read-only view for reconciliation (optional).
9. Telebirr: use Chapa’s hosted Telebirr option; defer direct Telebirr H5 until merchant credentials exist.

**Acceptance criteria:**

- No Chapa secret in the APK; `strings`/`BuildConfig` check passes.
- Normal sandbox payment → booking paid after webhook, not after redirect.
- Closing the app after checkout still results in a paid booking.
- Wrong signature/amount/tx_ref → rejected.
- Replayed webhook → no duplicate payment.
- Client cannot write `paymentStatus`/`payments`.
- Owner accept does not mark paid.
- Failure/cancel leaves booking unpaid and releases the property.

**Tests:** Worker unit tests with mocked Chapa/Firestore; webhook replay/signature tests; rules tests; manual sandbox end-to-end; app-killed test.

**Risks:** Worker free-tier CPU; Chapa sandbox availability; webhook delivery; state-machine bugs. Mitigate with OAuth token caching, idempotency, retries, and a manual reconciliation view.

---

### WP7 — FCM notifications and verified reviews (F7)

**Outcome:** Users receive chat/booking/verification notifications, and verified renters can review completed stays with aggregate ratings.

**Primary files:** `app/build.gradle.kts`, `AndroidManifest.xml`; new `data/notifications/RentEasyFirebaseMessagingService.kt`, `TokenManager.kt`; `ChatScreen.kt`; new `data/repository/ChatRepository.kt`; `MyBookingsScreen.kt`; new `domain/repository/ReviewRepository.kt`; `PropertyDetailScreen.kt`; `server/` FCM and review endpoints.

**Current evidence:** no FCM dependency/service/token registration; `Review.kt` unused; `RatingDialog` only shows a Toast (`MyBookingsScreen.kt:768-771`); chat is direct Firestore with fake seeds/AI replies.

**Changes:**

#### FCM

1. Add `firebase-messaging-ktx`; declare `RentEasyFirebaseMessagingService` in the manifest; add `POST_NOTIFICATIONS`.
2. Create notification channels in `RentEasyApp`.
3. Register/refresh/delete device tokens under `users/{uid}/devices`.
4. Refactor chat to `ChatRepository`:
   - require auth; enforce participants;
   - server timestamps; message types;
   - remove fake seeds/AI replies from release;
   - after a message is written, call Worker `/notifications/chat`.
5. Worker FCM sender:
   - fetch recipient tokens;
   - send HTTP v1 messages;
   - remove invalid tokens;
   - retry/outbox for server events.
6. Deep links and PendingIntents for chat/booking/property.
7. Booking/verification/payment events send notifications from the Worker.

#### Reviews

1. Add `ReviewRepository`:
   - `submitReview(propertyId, bookingId, rating, comment)`;
   - `observeReviews(propertyId)`;
   - `getAverageRating(propertyId)`.
2. Eligibility: the booking belongs to the user, is `COMPLETED`, and the property matches. Enforce in the Worker; also hide the review button for ineligible bookings.
3. Firestore `properties/{id}/reviews/{reviewId}`; one review per booking/user (deterministic ID).
4. Worker transaction updates `properties/{id}.averageRating`, `reviewCount`, and `users/{ownerId}.rating`, `reviewCount`.
5. Wire `RatingDialog` to the repository; remove the Toast-only path; show loading/error/success.
6. Display reviews on property detail: average, count, list, verified badge.
7. Admin moderation: delete abusive reviews via Worker; optional report flow.
8. Mark bookings `COMPLETED` after the end date (Worker cron or manual) so eligibility is real.

**Acceptance criteria:**

- Chat message produces a device notification in foreground/background; tap opens the chat.
- Booking approval/rejection/paid produces a notification.
- Verification decision produces a notification.
- A user without a completed booking cannot submit a review.
- A completed booking can submit one review; duplicate submission is rejected.
- Property average/count and owner rating update.
- Reviews display on detail; admin can remove abusive content.
- No fake chat messages/AI replies in release builds.

**Tests:** Worker FCM mock tests; review eligibility/duplicate/aggregate tests; rules tests; manual notification matrix; UI review flow.

**Risks:** FCM token churn; notification permission denial; fake reviews; aggregate race conditions. Mitigate with token cleanup, Worker transactions, and eligibility checks.

---

## 7. Phased roadmap

### Phase 0 — Security gate (must complete before feature work)

**Duration:** 3–5 days  
**Goal:** Remove immediate exposures and create the guardrails.

| Task | Output |
|---|---|
| Rotate/revoke the Chapa test key | New key stored only in Worker secrets; old key invalid |
| Remove `CHAPA_SECRET_KEY` from Android build | No Chapa secret in `BuildConfig`/APK |
| Add `.gitignore` and untrack `local.properties`, `.gradle/`, `app/build/`, `build/`, `application.backup` | Clean repository; no build artefacts in Git |
| Decide on `google-services.json` | Keep with restricted API key, or untrack and inject in CI; document |
| Add `firestore.rules`, `storage.rules`, `firebase.json`, `firestore.indexes.json` | Rules are version-controlled |
| Add rules tests and CI skeleton | `./gradlew testDebugUnitTest` + emulator rules tests |
| Disable the simulated payment success path | Fail closed before the next demo |
| Create the Worker skeleton and secret store | `/health` deployed; Chapa/Firebase secrets set |
| Spike Firebase Admin REST + Chapa verify | A signed test request can verify a sandbox transaction |

**Exit criteria:** no secret in the APK/Git; rules deployed to a staging project; simulation cannot mark a booking paid; Worker health check passes.

### Phase 1 — UX completion (F1)

**Duration:** 4–5 days  
**Depends on:** Phase 0  
**Deliverables:** intents, ownerPhone, deep links, dead-control decisions, payout preferences.  
**Exit criteria:** no empty `onClick` remains; Share/Call work; all removed controls are gone.

### Phase 2 — Discovery: map + alerts (F2 + F3)

**Duration:** 8–10 days  
**Depends on:** Phase 1 (ownerPhone/property model), Phase 0 (rules)  
**Deliverables:** OSMDroid map, coordinates/picker/backfill, persistent alerts, matching banner.  
**Exit criteria:** real pins, attribution, restart-safe alerts, matching tests pass.

### Phase 3 — Offline cache (F4)

**Duration:** 6–8 days  
**Depends on:** Phase 2 (stable property model)  
**Deliverables:** Room entities/DAO/DB, cache-first repository, per-user favourites, offline banner.  
**Exit criteria:** airplane-mode cold start shows cached feed; no sensitive entities cached.

### Phase 4 — Trust and payments (F5 + F6)

**Duration:** 10–12 days  
**Depends on:** Phase 0 Worker, Phase 3 property model  
**Deliverables:** admin custom claims, verification/property moderation, private documents, Worker payment intent/webhook/verify/audit, checkout rewrite.  
**Exit criteria:** admin rules tests pass; sandbox payment end-to-end passes; client cannot mark paid; audit records exist.

### Phase 5 — Engagement: FCM + reviews (F7)

**Duration:** 8–10 days  
**Depends on:** Phase 4 (booking/payment states), Phase 1 chat refactor  
**Deliverables:** FCM service/tokens/channels, Worker sender, deep links, review repository/aggregates/UI.  
**Exit criteria:** foreground/background notifications; verified-review eligibility; aggregates correct.

### Phase 6 — Hardening, documentation, defence

**Duration:** 5–7 days  
**Depends on:** all feature phases  
**Deliverables:** full test pass, security abuse tests, performance/quota check, README/SECURITY/PRIVACY/DEMO docs, final APK, defence slides.  
**Exit criteria:** CI green; demo script rehearsed; no false claims; backup APK and source tagged.

### 7.1 Critical path and parallel tracks

The draft plan used seven sequential phases. The merge re-sequences them so shared trust work is done once:

| Draft v1 phase | Merged phase | Reason |
|---|---|---|
| 1. Intents and dead UI | Phase 1 | Unchanged |
| 2. OSMDroid | Phase 2 | Grouped with alerts because both depend on coordinates/district data |
| 3. Room | Phase 3 | Depends on the property model stabilising in Phase 2 |
| 4. Price alerts | Phase 2 | Same data dependency as the map |
| 5. Payment verification | Phase 4 | Shares the Worker, rules, and audit pattern with admin |
| 6. Admin moderation | Phase 4 | Shares the Worker, rules, and audit pattern with payments |
| 7. FCM and reviews | Phase 5 | Depends on chat/booking events from earlier phases |

```text
Phase 0 ──► Phase 1 ──► Phase 2 ──► Phase 3 ──► Phase 4 ──► Phase 5 ──► Phase 6
                │                         │
                └── chat refactor ────────┴──► FCM
```

- **Critical path:** Phase 0 → Worker → Phase 4 payments/admin → Phase 5.
- **Parallelisable:** Phase 1 intents, Phase 2 map, Phase 3 Room, and documentation can run alongside Worker work.
- **Team roles (5 people):**
  - Android lead: architecture, navigation, review.
  - Backend/security lead: Worker, Chapa, Firebase Admin, rules.
  - Data/offline: Room, repositories, cache, tests.
  - UI/map: OSMDroid, intents, alerts UI.
  - QA/docs: test matrix, rules abuse tests, demo script, README.

### 7.2 Effort summary

| Phase | Person-days (approx.) |
|---|---|
| 0 | 15–25 |
| 1 | 20–25 |
| 2 | 40–50 |
| 3 | 30–40 |
| 4 | 50–60 |
| 5 | 40–50 |
| 6 | 25–35 |
| **Total** | **220–285 person-days** |

With five team members, this is roughly 9–12 working weeks, assuming parallel work and no major blockers. If the timeline is shorter, cut scope in this order: direct Telebirr (already deferred), admin audit screen, chat attachments/emoji, price-alert push (keep in-app banner), owner replies to reviews.

---

## 8. Testing and acceptance

### 8.1 Test pyramid

| Level | What | Tooling |
|---|---|---|
| Unit | Price matcher, payment state machine, validation, formatting | JUnit, Kotlin coroutines test |
| DAO | Room insert/query/eviction/favourites | Room in-memory DB |
| Repository | Cache-first, offline fallback, error mapping | Fake Firestore/DAO, Turbine |
| Rules | Unauthorized writes/reads, admin access, payment fields | Firebase Emulator + `@firebase/rules-unit-testing` |
| Worker | Signature verification, idempotency, amount checks, FCM payloads | Vitest/Miniflare, mocked fetch |
| UI | Navigation, dialogs, intents, review flow | Compose UI tests, Espresso Intents |
| Manual | Map gestures, notifications, offline, low-end device | Physical device checklist |

Named suites carried over from the draft plan: `PropertyDaoTest` (insert/query/eviction), `CheckoutViewModelTest` (payment state transitions), `AdminVerificationViewModelTest` (approve/reject), `PriceAlertsViewModelTest` (create/toggle/match), and a repository-fallback test for network failure. The merged plan expands these into the levels above; no test intention from the draft is dropped.

### 8.2 Security abuse tests (must pass before defence)

1. Normal user PATCHes own `users/{uid}` with `isAdmin=true` → denied.
2. Normal user sets `verificationLevel=FULLY_VERIFIED` → denied.
3. Normal user PATCHes `bookings/{id}` with `paymentStatus=SUCCESS` → denied.
4. Normal user PATCHes `properties/{id}` with `status=APPROVED`/`isVerified=true` → denied.
5. Normal user reads another user’s `verifications/{uid}` → denied.
6. Unauthenticated GET of a verification image → denied.
7. Wrong Chapa webhook signature → 400, no state change.
8. Replayed valid webhook → 200, one payment record, no duplicate.
9. Tampered amount in payment intent → rejected.
10. Review without a completed booking → rejected.
11. Chat message with another user’s `senderId` → denied.
12. Admin decision without `admin` claim → denied.

### 8.3 Manual QA matrix

| Scenario | Expected |
|---|---|
| Rotate device on every screen | No state loss; ViewModels retain state |
| Kill app during checkout | Booking remains unpaid until webhook; reopening shows correct state |
| Airplane mode cold start | Cached properties/favourites visible; booking/payment disabled |
| Slow network / timeout | Loading/error states; no crash; retry |
| Low-end device / 1 GB RAM | No OOM from images; Base64 fallback not used for IDs |
| Notification permission denied | App works; in-app notifications still shown |
| Notification tap (foreground/background) | Correct screen opens |
| Admin approve/reject | Applicant sees status/reason in real time |
| Owner accept/reject | No payment status change |
| Review duplicate | Second submission rejected |
| Map with no coordinates | Clear empty/approximate state |
| Share/call with missing data | Disabled control/message, no crash |

### 8.4 Jury demo script

1. Renter signs up; email verification is enforced.
2. Renter submits ID + selfie; admin signs in on another device, reviews documents, approves; renter sees “Verified”.
3. Owner adds a property with a map pin; admin approves the listing; it appears on the map/feed.
4. Renter creates a price alert; a matching new listing triggers the banner (and push, if implemented).
5. Renter books; Chapa sandbox checkout opens; payment completes; webhook verifies; booking becomes paid; owner receives a notification.
6. Renter and owner chat; message notification arrives; Call opens the dialler; Share opens the chooser.
7. Airplane mode: cached feed still opens.
8. Renter completes a stay; submits a review; property average updates.
9. Show the security tests: a normal user cannot mark paid, self-approve, or read another user’s ID.
10. Close with the zero-cost architecture and the explicit limitations.

---

## 9. Operations, zero-cost budget, and honest limitations

### 9.1 Free-tier plan

| Service | Free tier relevant to RentEasy | Caveat |
|---|---|---|
| Firebase Auth | Email/password, email verification | Free |
| Firestore Spark | 1 GiB storage, 50K reads/day, 20K writes/day, 20K deletes/day | Quotas are project-wide; monitor; use pagination/cache |
| Firebase Storage | ~5 GB stored, daily download/operation quotas | Check current region/quota terms; private verification files count |
| FCM | Free | Sender still needed |
| Cloudflare Workers Free | 100K requests/day, cron triggers, 10 ms CPU/request | Cache OAuth token; keep handlers lean; no card |
| OSMDroid + OSM tiles | Free, open source | Attribution and tile usage policy required |
| Chapa sandbox | Free for development | Live processing may charge fees and requires a merchant account |
| Room/Compose/Hilt | Free/open source | No cost |
| GitHub Actions | Free tier for the repo | Minutes may be limited; cache Gradle |

### 9.2 Secrets management

- **Never** put `CHAPA_SECRET_KEY`, `CHAPA_WEBHOOK_SECRET`, or the Firebase service-account JSON in the Android project, Git, screenshots, or logs.
- Store them as Worker secrets (`wrangler secret put ...`).
- Use separate sandbox and live keys.
- Rotate any key that has ever been committed or shipped in an APK.
- Restrict the Firebase Android API key to the app’s package/SHA-1; this is not a substitute for rules, but reduces abuse.
- Use a dedicated service account with least privilege (Firestore + FCM + custom claims), not an owner key.

### 9.3 Monitoring and operations

- Worker: log request ID, route, status, latency, and error code; never log ID numbers, document URLs, tokens, or payment payloads.
- Firestore: monitor daily reads/writes; add indexes for alert queries and review queries.
- FCM: track send failures/invalid tokens; clean up.
- Crashlytics (free) is optional but useful for the demo; if added, do not log PII.
- Backups: export Firestore before the demo; keep a known-good APK and seed script.
- Incident plan: if the Worker is down, payments fail closed; show “Payment temporarily unavailable” rather than falling back to simulation.

### 9.4 Honest limitations to state in the defence

- Payments are verified in **sandbox**; live money movement requires a merchant account and may incur fees.
- Telebirr is via Chapa’s hosted checkout, not a direct Telebirr merchant integration.
- No escrow, automated refunds, or dispute resolution.
- OSM’s public tile service is suitable for a pilot, not guaranteed for production scale.
- Cloudflare Workers Free has CPU/request limits; this is a pilot architecture, not a high-scale one.
- Firebase Spark quotas can be exceeded; the app is not production-scale.
- Admin access is only as secure as the admin device/account; MFA and audit are required for a real deployment.
- Room caches public listings, not sensitive identity/payment data.
- The app is an academic prototype; it is not a licensed rental or payment service.

---

## 10. Risk register

| Risk | Likelihood | Impact | Mitigation |
|---|---|---|---|
| Chapa key already exposed | High | High | Rotate now; remove from APK/Git; monitor; purge history if public |
| Worker complexity/skill gap | Medium | High | Phase 0 spike; pair programming; keep endpoints small; test with mocked Chapa |
| Worker 10 ms CPU limit | Medium | Medium | Cache OAuth token in KV; minimise JSON/crypto; monitor errors; fallback to a free Node host if needed |
| Chapa webhook missed | Medium | High | Re-query on app open; reconciliation job; idempotent records; manual check |
| Admin claim not refreshed | Medium | Medium | `getIdToken(true)` after login; force refresh after provisioning; rules tests |
| Identity document leak | Low–Medium | Critical | Private Storage, rules, no Base64, no caching, audit, retention, `FLAG_SECURE` |
| OSM tile policy violation | Medium | Medium | Attribution, user agent, caching, low volume; consider a free provider/self-host |
| Room stale data | Medium | Low | Timestamps, offline banner, refresh on reconnect, eviction |
| FCM token churn | High | Low | Clean invalid tokens; re-register on login; test |
| Scope creep | High | High | Phase gates; non-goals; cut list in §7.2 |
| Timeline slip | Medium | High | Parallel tracks; prioritise Phase 0/4/5; reduce admin audit/chat extras |
| Academic policy on ID docs | Low–Medium | High | Consent, privacy note, retention, supervisor approval, synthetic demo docs |
| “Zero cost” claim challenged | Medium | Medium | State sandbox vs live; payment fees are commercial; free tiers have limits |

---

## 11. Deliverables and definition of done

### 11.1 Deliverables

- Updated Android source with Room, OSMDroid, intents, admin, payments, FCM, reviews.
- `server/` Worker with deployable code and tests.
- `firestore.rules`, `storage.rules`, `firebase.json`, `firestore.indexes.json`.
- Unit/DAO/rules/Worker/UI tests and a CI workflow.
- Updated `README.md`, `SECURITY.md`, `PRIVACY.md`, `DEMO.md`, and this plan.
- A final debug APK and a tagged source release.
- Defence slides and a rehearsed demo script.

### 11.2 Definition of Done (project-level)

- [ ] No secret in the APK/Git; Chapa calls only from the Worker.
- [ ] Client cannot write payment, verification, admin, property-approval, or rating fields.
- [ ] A sandbox payment becomes paid only after webhook verification.
- [ ] Admin approval/rejection works in-app with audit logs.
- [ ] Identity documents are private, path-based, and not Base64 in Firestore.
- [ ] Map has real coordinates, pan/zoom, markers, and visible OSM attribution.
- [ ] Price alerts survive restart and match new listings.
- [ ] Room cache works in airplane mode; no sensitive entities cached.
- [ ] FCM notifications work in foreground/background; deep links open the right screen.
- [ ] Reviews are persisted, eligibility-checked, and aggregated.
- [ ] No dead controls remain; Share/Call work.
- [ ] Rules abuse tests and unit tests pass in CI.
- [ ] Documentation and demo script are complete.
- [ ] The team can state the limitations honestly.

### 11.3 What not to claim

- “End-to-end encrypted documents.”
- “Real Telebirr integration” unless direct merchant credentials are implemented.
- “Escrow” unless money is actually held/released by a licensed party.
- “Zero-cost production payments.”
- “Six improvements” while delivering seven (use the §3.5 wording).
- “Push notifications” if only in-app banners are implemented.
- “Admin panel” if it is only a hidden button without rules.
- “Payment verified” if the app only returned from checkout.

---

## 12. Immediate next actions (next 72 hours)

1. **Revoke/rotate the Chapa test key** and remove `CHAPA_SECRET_KEY` from the Android build. Assume the current key is compromised.
2. **Add `.gitignore` and untrack** `local.properties`, `.gradle/`, `app/build/`, `build/`, and `application.backup`; decide whether `google-services.json` stays (with API-key restrictions) or moves to CI injection.
3. **Disable the simulated payment success path** in `CheckoutViewModel.finalizeBookingStatus`; make it fail closed.
4. **Write the first rules files** and a rules test proving a normal user cannot set `isAdmin`, `verificationLevel`, `paymentStatus`, `properties.status`, or `isVerified`.
5. **Create the Worker skeleton** (`/health`, secret store, Firebase token verification) and spike one Chapa verify call in sandbox.
6. **Fix the admin mapping** (`FirebaseAuthRepository` custom claim) and add a guarded placeholder route; do not ship a dead “Web only” row.
7. **Add test scaffolding** (`app/src/test`, `app/src/androidTest`) and a CI workflow that runs unit tests and builds the APK.
8. **Remove demo artefacts from release**: seeded properties (`FirebasePropertyRepository`), seeded chat messages, and AI auto-replies.
9. **Schedule the Phase 0 review** with the supervisor; do not start Phase 2–5 feature work until the security gate passes.

---

## Appendix A — File-by-file change map

| File / area | Change | Phase |
|---|---|---|
| `.gitignore` (new) | Ignore `local.properties`, `.gradle/`, `build/`, `app/build/`, `*.apk`, `*.jks`, `google-services.json` (decision), `application.backup` | 0 |
| `local.properties` | Remove `CHAPA_SECRET_KEY`; keep only `sdk.dir`; untrack | 0 |
| `app/build.gradle.kts` | Remove Chapa `buildConfigField`; add OSMDroid, FCM, browser, test deps; keep Room | 0/2/5 |
| `app/src/main/AndroidManifest.xml` | Add `POST_NOTIFICATIONS`, FCM service, deep-link intent filter | 5 |
| `firestore.rules` (new) | Users/properties/bookings/payments/verifications/reviews/chats/alerts/audit rules | 0 |
| `storage.rules` (new) | Private verification paths, avatar/property image limits | 0 |
| `firebase.json`, `firestore.indexes.json` (new) | Emulator/rules/index configuration | 0 |
| `server/` (new) | Worker: payments, webhook, admin, notifications, reviews | 0/4/5 |
| `domain/model/Property.kt` | Add lat/lng, precision, ownerPhone, rating/count | 2 |
| `data/dto/PropertyDto.kt` | Mirror new fields with defaults | 2 |
| `ui/screens/map/MapScreen.kt` | Replace static image with OSMDroid `AndroidView`; keep attribution | 2 |
| `ui/screens/map/MapViewModel.kt` | Real coordinates, selection, bounds | 2 |
| `ui/screens/owner/AddPropertyScreen.kt` | Coordinate picker, validation | 2 |
| `ui/screens/owner/AddPropertyViewModel.kt` | Coordinates, ownerPhone, validation | 1/2 |
| `ui/screens/alerts/PriceAlertsScreen.kt` | Remove `remember`/seeds; use ViewModel/repository | 3 |
| `domain/model/PriceAlert.kt` (new) | Persistent model | 3 |
| `domain/repository/PriceAlertRepository.kt` (new) | Firestore CRUD | 3 |
| `data/local/PropertyEntity.kt` (new) | Room entity | 3 |
| `data/local/FavoriteEntity.kt` (new) | Room entity | 3 |
| `data/local/PropertyDao.kt` (new) | Queries/upserts | 3 |
| `data/local/AppDatabase.kt` (new) | Database | 3 |
| `di/DatabaseModule.kt` (new) | Hilt providers | 3 |
| `data/repository/FirebasePropertyRepository.kt` | Cache-first Room sync; remove demo seeds; no Base64 for IDs | 3 |
| `data/FavoritesManager.kt` | Room/per-user favourites; migrate | 3 |
| `domain/model/User.kt` | Map claim/rating; keep UI field | 4 |
| `data/repository/FirebaseAuthRepository.kt` | Map `isAdmin` claim, rating; remove client verification-level writes | 4 |
| `ui/screens/profile/ProfileScreen.kt` | Wire admin row to route | 4 |
| `ui/navigation/Screen.kt` / `RentEasyNavGraph.kt` | Admin routes, guards, deep links | 4/5 |
| `ui/screens/admin/AdminVerificationScreen.kt` (new) | Review/approve/reject | 4 |
| `ui/screens/admin/AdminPropertyModerationScreen.kt` (new) | Approve/reject/verify listings | 4 |
| `ui/screens/verification/IdentityVerificationScreen.kt` | Private Storage paths; remove Base64 fallback; copy fix | 4 |
| `ui/screens/verification/VerificationStatusScreen.kt` | Show rejection reason/status | 4 |
| `ui/screens/checkout/CheckoutViewModel.kt` | Worker intent/polling; remove secret/simulator | 4 |
| `ui/screens/checkout/CheckoutScreen.kt` | Remove mock OTP/card; Custom Tabs; verifying state | 4 |
| `data/api/ChapaApiService.kt` | Remove from app or keep only non-secret Worker calls | 4 |
| `data/repository/FirebaseBookingRepository.kt` | No client payment writes; state machine | 4 |
| `ui/screens/owner/OwnerDashboardViewModel.kt` | Remove owner payment success/self-approval | 4 |
| `data/repository/PaymentRepository.kt` (new) | Worker client | 4 |
| `data/notifications/RentEasyFirebaseMessagingService.kt` (new) | FCM receiver | 5 |
| `data/notifications/TokenManager.kt` (new) | Token registration | 5 |
| `ui/screens/chat/ChatScreen.kt` | Repository, auth, remove fake seeds/AI, attachments/emoji decision | 1/5 |
| `data/repository/ChatRepository.kt` (new) | Messages/participants | 5 |
| `ui/screens/bookings/MyBookingsScreen.kt` | Wire review dialog to repository | 5 |
| `domain/repository/ReviewRepository.kt` (new) | Submit/observe/aggregate | 5 |
| `ui/screens/detail/PropertyDetailScreen.kt` | Share/call, reviews section | 1/5 |
| `ui/screens/profile/PaymentMethodsScreen.kt` | Payout preferences or remove | 1 |
| `ui/components/IntentUtils.kt` (new) | Dial/share helpers | 1 |
| `README.md`, `SECURITY.md`, `PRIVACY.md`, `DEMO.md` | Setup, threat model, retention, demo | 6 |

---

## Appendix B — Reviewer question → answer map

| Reviewer question | Answer in this plan | Evidence/acceptance |
|---|---|---|
| How will real payment verification and confirmation work? | §3.1: Worker intent + Chapa webhook + verify + amount/currency/tx_ref checks + idempotent Firestore audit; client never writes payment status | Sandbox end-to-end test; webhook replay/signature tests; rules denial test |
| How is admin access controlled and sensitive documents handled? | §3.2: custom claims, rules, Worker decisions, private Storage paths, no Base64, audit, retention, `FLAG_SECURE` | Non-admin denial tests; audit log; private image test |
| How will chat and booking notifications be delivered? | §3.3: FCM HTTP v1 via Worker, token lifecycle, channels, deep links, outbox/retry | Foreground/background notification tests; deep-link test |
| What is existing vs proposed? | §3.4: matrix with evidence and demo/production split; non-goals | Matrix rows map to files/features |
| Six vs seven? | §3.5: 7 feature outcomes, 6 feature phases, Phase 0 gate; explicit mapping | Roadmap table |
| Is it zero-cost? | §9: Spark + Workers free tier for development/pilot; production payment fees are separate; honest limitations | Free-tier table and caveats |

---

## Appendix C — Glossary

| Term | Meaning |
|---|---|
| Custom claim | A trusted key/value on a Firebase ID token, set by the Admin SDK, used by rules (`request.auth.token.admin`). |
| Worker | The Cloudflare serverless function that holds secrets and performs trusted operations. |
| Idempotent | Processing the same webhook twice produces the same result and no duplicate payment. |
| Fail closed | If verification is unavailable, do not mark the payment successful. |
| Outbox | A Firestore collection of notifications to send/retry asynchronously. |
| Approximate location | A district-level pin used when exact coordinates are unavailable, clearly labelled. |
| Sandbox | Chapa’s test environment; no real money moves. |
| SSOT | Single source of truth; in this plan, Firestore is authoritative and Room is a cache. |

---

## Appendix D — Merge reconciliation

| Draft v1 section | Disposition in this merged plan |
|---|---|
| Executive summary | Kept; product overview added in §1.1 |
| 1.1 six vs seven | Kept; normalised in §3.5 |
| 1.2 client-direct Chapa verification | **Rejected**; replaced by Worker intent + webhook + verify in §3.1 |
| 1.2 local Telebirr reference-hash validation | **Rejected**; Telebirr is handled by Chapa’s hosted checkout until direct merchant credentials exist |
| 1.3 `isAdmin` RBAC | **Rejected as sole control**; replaced by custom claims + rules + Worker in §3.2 |
| 1.4 FCM token registration | Kept for the receiver; trusted sender added in §3.3 |
| 1.5 scope matrix | Merged into the evidence-based matrix in §3.4 |
| Architecture diagram | Replaced by the trust-boundary architecture in §4 |
| Module 1 — intents | Merged into WP1 |
| Module 2 — OSMDroid | Merged into WP2; coordinate seeds retained |
| Module 3 — price alerts | Merged into WP3 |
| Module 4 — Room | Merged into WP4; `BookingEntity` caching rejected |
| Module 5 — admin panel | Merged into WP5; client-side `isAdmin` check replaced |
| Module 6 — payments | Merged into WP6; client secret removed |
| Module 7 — FCM + reviews | Merged into WP7 |
| 7-phase roadmap | Re-sequenced into 6 phases + Phase 0; mapping in §7.1 |
| Testing plan | Expanded into §8; named v1 suites retained |
| Payment JSON example | Kept in WP6 with `currency` and `chapaReference` added |

**Net result:** all seven v1 enhancement themes are present, but three insecure mechanisms are replaced. No v1 feature is silently dropped.

---

**End of plan.**

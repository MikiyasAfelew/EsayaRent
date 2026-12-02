# RentEasy — 3-Person Implementation Execution Plan

**Status:** Execution planning only. No application source files are changed by this document.  
**Based on:** `IMPLEMENTATION_PLAN.md` (merged technical plan)  
**Team size:** 3 developers  
**Task count:** 18 tasks (6 per person)  
**Estimated effort:** 246 person-days, **82 person-days per person**  
**Target duration:** 22–24 calendar weeks (dependency-bound) + 2 weeks buffer and demo preparation  
**Audience:** RentEasy team, supervisor, project jury

---

## 0. How to use this document

This document turns the merged technical plan into an executable assignment for three people. It does not replace `IMPLEMENTATION_PLAN.md`; it is the delivery layer on top of it.

Rules of use:

1. Every task has an ID, an owner, an estimate, dependencies, a full description, deliverables, and a **Definition of Done (DoD)**.
2. A task is not complete because code compiles. It is complete only when every DoD checkbox is satisfied and the PR is reviewed.
3. Estimates include implementation, tests, documentation, and review fixes — not just coding.
4. The merged plan remains the technical source of truth. If this document and the merged plan disagree, the merged plan wins and this document must be corrected.
5. Work outside the task list is allowed only for blockers, review, or an approved scope change. No silent scope creep.

---

## 1. Team roles

| Person | Role | Primary responsibility | Secondary responsibility |
|---|---|---|---|
| **A** | Android Core & Offline Lead | Secrets/payment fail-closed work, intents, Room, checkout UI, reviews UI, Android hardening | Reviews B’s API contracts and C’s map/model changes |
| **B** | Backend, Security & Payments Lead | Security rules, Worker, Chapa verification, admin endpoints, FCM sender, security operations | Reviews A’s payment/checkout work and C’s admin UI |
| **C** | Discovery, Admin UI & Engagement Lead | Test scaffolding, OSMDroid map, price alerts, admin screens, FCM client/chat, QA and demo | Reviews A’s offline work and B’s Worker contracts |

**Review rule:** nobody merges their own PR. Every PR gets one approval from another person. Security-sensitive PRs (rules, Worker, payment, verification) require B’s review even if B is not the author.

---

## 2. Workload balance

| Person | Task IDs | Estimated days | Main phases |
|---|---|---:|---|
| A | A1–A6 | **82** | 0, 1, 3, 4, 5, 6 |
| B | B1–B6 | **82** | 0, 4, 5, 6 |
| C | C1–C6 | **82** | 0, 2, 4, 5, 6 |
| **Total** | **18 tasks** | **246** | |

The workload is equal by person-days. Task sizes differ because some tasks absorb cross-cutting work:

- **A6** covers Android-wide hardening, test coverage, accessibility, performance, and the release build.
- **B6** covers the final security audit, monitoring, and operations documentation.
- **C6** covers the manual QA matrix, demo script, and user documentation.

If one person finishes early, they take review work or the next task in the cut list — not another person’s active task.

### 2.1 Task summary

| ID | Task | Owner | Days | Depends on | Phase |
|---|---|---|---:|---|---|
| A1 | Remove payment secrets and make checkout fail closed | A | 6 | — | 0 |
| A2 | Intents, deep links, and dead-control completion | A | 12 | A1 | 1 |
| A3 | Room offline cache and per-user favourites | A | 20 | A2, C2 model merge | 3 |
| A4 | Checkout rewrite against the Worker | A | 14 | B3 API contract, A1 | 4 |
| A5 | Verified reviews UI | A | 10 | B5 review API, A4 | 5 |
| A6 | Android hardening, tests, and release | A | 20 | A1–A5 | 6 |
| B1 | Security rules and repository hygiene | B | 12 | — | 0 |
| B2 | Worker foundation and Firebase Admin access | B | 12 | B1 | 4 |
| B3 | Payment intent, Chapa webhook, and audit | B | 22 | B2 | 4 |
| B4 | Admin claims, decisions, and audit endpoints | B | 16 | B1, B2 | 4 |
| B5 | FCM sender and review endpoints | B | 12 | B2, B3, B4 | 5 |
| B6 | Security verification and operations | B | 8 | B1–B5 | 6 |
| C1 | Test scaffolding, CI, and emulator setup | C | 6 | — | 0 |
| C2 | Interactive OSMDroid map and coordinates | C | 24 | A2 model merge, C1 | 2 |
| C3 | Persistent price alerts and matching | C | 12 | C2 | 2 |
| C4 | Admin verification and property moderation UI | C | 18 | B4 endpoints, B1 rules | 4 |
| C5 | FCM client, deep links, and chat repository | C | 16 | B5, A2 chat decisions | 5 |
| C6 | QA matrix, demo script, and user documentation | C | 6 | All tasks | 6 |

---

## 3. Operating rules

### 3.1 Branching and review

- `main` is protected. No direct pushes.
- Branch naming: `a1-secret-removal`, `b3-chapa-webhook`, `c2-osmdroid-map`.
- One task per branch. Do not mix unrelated changes.
- PR title must start with the task ID: `[A1] Remove Chapa secret from Android build`.
- PR description must link the task and list the DoD items that are now satisfied.
- Maximum PR size: about 400 changed lines. Split larger tasks into reviewable slices.
- CI must be green before review. A red PR is not reviewed.
- At least one approval required; security PRs also need B.

### 3.2 Shared-file ownership

| File / area | Merge owner | Coordination rule |
|---|---|---|
| `app/build.gradle.kts` | A1 first, then C2/C5 | A1 removes Chapa config; C2 adds osmdroid; C5 adds FCM. Rebase before each merge. |
| `Property.kt`, `PropertyDto.kt` | C2 | A2 adds `ownerPhone` first; C2 rebases and adds `latitude`, `longitude`, `locationPrecision`. |
| `FirebasePropertyRepository.kt` | A3 | C2 and C3 must not edit it; request changes through A3. |
| `CheckoutViewModel.kt`, `CheckoutScreen.kt` | A4 | B3 defines the API contract before A4 starts. |
| `ChatScreen.kt` | C5 | A2 finishes dead-control decisions first; C5 then refactors to `ChatRepository`. |
| `ProfileScreen.kt`, `RentEasyNavGraph.kt` | C4 | A2 adds deep-link routes first; C4 adds admin routes and guards. |
| `firestore.rules`, `storage.rules` | B1 | Only B edits rules; A and C request changes through B. |
| `server/` | B2–B5 | B owns all Worker code; A/C may add tests but not merge server changes. |

### 3.3 Communication

- **Daily:** 15-minute standup — yesterday, today, blockers.
- **Monday:** 30-minute planning — confirm the week’s tasks and dependencies.
- **Wednesday:** integration check — merge order, shared files, API contracts.
- **Friday:** demo of completed work + 15-minute retrospective.
- **Blockers:** raise the same day. A blocker older than one working day is escalated to the supervisor.
- **Decisions:** record architecture decisions in `docs/decisions/` or the PR description; do not rely on chat history.

### 3.4 Quality and security rules

- Never commit secrets, service-account JSON, keystores, or real identity documents.
- Use synthetic identity documents for the demo.
- Every new repository method has a unit test or a documented manual test.
- Every rules change has an emulator test proving the denied case.
- Every Worker endpoint validates the Firebase ID token and the caller’s role.
- No client write to payment, verification, admin, property-approval, or rating fields.
- Payment code fails closed: if verification is unavailable, the booking stays unpaid.
- No demo seed data or AI auto-replies in release builds.

---

## 4. Dependencies and schedule

### 4.1 Dependency graph

```text
A1 ─┐
B1 ─┼─► Gate 0 ─► A2 ─► A3 ─► A4 ─► A5 ─► A6
C1 ─┘             │       ▲
                  │       └── C2 ─► C3 ─► C4 ─► C5 ─► C6
                  └──► B2 ─► B3 ─► B4 ─► B5 ─► B6
```

Key dependencies:

- **Gate 0** (A1 + B1 + C1) blocks all feature work.
- **B2** blocks B3, B4, and B5.
- **B3** must publish the payment API contract before A4 starts.
- **B4** must publish admin endpoints before C4 starts.
- **B5** must publish FCM and review endpoints before A5 and C5 start.
- **C2** must merge the coordinate model before A3 starts caching properties.
- **A2** must merge `ownerPhone` and deep links before C2 and C4 edit the same model/navigation files.

### 4.2 Target schedule

The 82 person-days per person are the workload, not the calendar duration. The backend dependency chain (B1 → B2 → B3 → B4 → B5 → B6) sets the critical path, so the realistic calendar target is 22–24 weeks.

| Weeks | A | B | C | Milestone |
|---|---|---|---|---|
| 1–3 | A1 | B1 | C1 | **Gate 0:** no secrets, rules tested, CI running |
| 4–6 | A2 | B2 | C2 starts week 5 after A2 model merge | **Gate 1:** intents, dead controls, map model |
| 7–11 | A3 | B3 | C2, then C3 | **Gate 2:** map and alerts complete |
| 12–15 | A4 | B4 | C3, then C4 design/prep | **Gate 3a:** payments and admin backend ready |
| 16–19 | A6 preparation | B5 | C4 | **Gate 3:** admin UI complete |
| 19–22 | A5, then A6 | B6 | C5 | **Gate 4:** notifications and reviews complete |
| 22–24 | A6 | B6 | C6 | **Gate 5:** release candidate |
| 25–26 | Buffer | Buffer | Buffer | Final rehearsal and submission |

This is a target, not a promise. If a week slips, protect Gate 0, B3, and B4 first. Cut from the list in §8.2.

---

## 5. Task catalog

Each task below is specific enough to start without a separate design meeting. Read the linked section of `IMPLEMENTATION_PLAN.md` before beginning.

---

### 5.1 Person A — Android Core & Offline

#### A1 — Remove payment secrets and make checkout fail closed

**Owner:** A  
**Estimate:** 6 days  
**Phase:** 0 (security gate)  
**Depends on:** none  
**Maps to:** merged plan Phase 0 and WP6 pre-work

**Full description**

Remove the Chapa secret and every client-side path that can mark a payment successful:

- Remove the `CHAPA_SECRET_KEY` `buildConfigField` from `app/build.gradle.kts` and any `local.properties` read.
- Delete `CHAPA_TEST_SECRET_KEY` and the “fallback to interactive local gateway” branch in `CheckoutViewModel`.
- Replace `finalizeBookingStatus` success logic with a fail-closed error state. A simulated OTP or card flow must never write `PaymentStatus.SUCCESS` or `PAID`.
- Remove `ChapaApiService` secret usage from the app. If a client interface remains, it may only call the Worker, never Chapa directly.
- Add a debug-only demo path if the team still needs it for UI review. It must be clearly labelled **DEMO — NOT A REAL PAYMENT**, must not write paid status to Firestore, and must be excluded from release.
- Add a CI/grep check that fails if `CHASECK`, `CHAPA_SECRET`, or `BuildConfig.CHAPA` appears in app source or the APK.
- Coordinate with B1 so the exposed key is rotated at the same time.

**Deliverables**

- PR removing the secret and simulation path.
- Updated `CheckoutViewModel` and `CheckoutScreen` with explicit unavailable/error states.
- CI check or script for secret leakage.
- Unit test proving simulation cannot produce a paid booking.

**Definition of Done**

- [ ] `./gradlew assembleDebug` passes.
- [ ] `grep -R "CHAPA_SECRET\|CHASECK" app/src app/build.gradle.kts` returns no secret value.
- [ ] APK `strings` scan finds no Chapa secret.
- [ ] Simulated checkout cannot write `paymentStatus = SUCCESS`; the unit test proves it.
- [ ] The debug demo path, if present, is labelled and cannot write paid status.
- [ ] B1 confirms the old key is revoked.
- [ ] PR reviewed by B.

---

#### A2 — Intents, deep links, and dead-control completion

**Owner:** A  
**Estimate:** 12 days  
**Phase:** 1  
**Depends on:** A1  
**Maps to:** merged plan WP1

**Full description**

Make every visible control work, disable it with an explanation, or remove it.

- Create `ui/components/IntentUtils.kt`:
  - `dial(context, phone)` using `Intent.ACTION_DIAL` and `tel:`. Do not request `CALL_PHONE`; do not place a call automatically. Catch `ActivityNotFoundException`. Hide or disable the control when the phone is blank.
  - `shareProperty(context, property)` using `Intent.ACTION_SEND`, `type = "text/plain"`, and a message with title, district, price, and deep link. Wrap in `Intent.createChooser`.
- Add `ownerPhone` to `Property` and `PropertyDto`; populate it from the owner profile in `AddPropertyViewModel`; backfill existing properties or hide the call action until a phone exists.
- Add a call button to property detail and the chat screen. Gate it to authenticated users. Do not expose phone numbers to guests.
- Add deep links:
  - `https://renteasy.app/p/{propertyId}`
  - `renteasy://property/{propertyId}`
  - Add the matching intent filter to `AndroidManifest.xml`.
- Complete or remove these dead controls:
  - Property detail Share.
  - Chat call, More, attachment, and emoji buttons.
  - Payment methods “Add” (rename to payout preferences or remove for renters).
  - Owner dashboard “View All”, search, and location.
  - Map search.
  - Chat list search.
  - My Bookings dead icon.
  - Verification “Contact Support”.
- For chat “More”, implement View profile, Report, and Clear chat; remove Block if not implemented. Report writes `reports/{id}`.
- For attachments/emoji, either implement image messages plus a simple emoji row or remove both icons. Do not leave them dead.
- Remove all empty `onClick = { }` lambdas in `ui/screens`.

**Deliverables**

- `IntentUtils.kt`.
- Updated property model/DTO and `AddPropertyViewModel`.
- Updated screens and manifest deep-link filter.
- Espresso Intents tests and a grep/CI check for empty lambdas.

**Definition of Done**

- [ ] Share opens the Android chooser with title, district, price, and link.
- [ ] Call opens the dialer with the correct number; no call is placed automatically.
- [ ] Missing phone/email produces a disabled control or clear message, not a crash.
- [ ] Both deep-link forms open the correct property.
- [ ] `grep -R "onClick = { }" app/src/main/java/com/renteasy/app/ui/screens` returns no matches.
- [ ] Every dead control listed above is either working or removed with a note in the PR.
- [ ] Payout preferences store only Telebirr/CBE mobile numbers; no PAN/CVV.
- [ ] Espresso Intents tests pass.
- [ ] PR reviewed by C.

---

#### A3 — Room offline cache and per-user favourites

**Owner:** A  
**Estimate:** 20 days  
**Phase:** 3  
**Depends on:** A2, C2 coordinate model merge  
**Maps to:** merged plan WP4

**Full description**

Add an explicit Room cache for public property data and favourites. Do **not** cache bookings, payments, verifications, or identity documents.

- Create `data/local/PropertyEntity.kt` with scalar fields, `imagesJson`, `amenitiesJson`, `cachedAt`, `latitude`, `longitude`, and `locationPrecision`.
- Create `data/local/FavoriteEntity.kt` with `propertyId`, `userId`, `createdAt`, and a composite key.
- Create `PropertyDao`:
  - `observeAll(): Flow<List<PropertyEntity>>`
  - `observeById(id): Flow<PropertyEntity?>`
  - `upsertAll(list)`, `deleteMissing(ids)`, `clear()`, `count()`
- Create `AppDatabase` (version 1, export schema) and `di/DatabaseModule` with Hilt providers.
- Update `FirebasePropertyRepository`:
  - emit Room cache first;
  - attach the Firestore listener and upsert snapshots;
  - keep cache on network error and expose `isOffline`/`lastSynced`;
  - filter cached data to approved/available statuses;
  - write Firestore first, then update Room for owner mutations.
- Replace or migrate `FavoritesManager` to Room, scoped to the signed-in user and cleared on logout.
- Add an offline banner (“Showing cached listings”) and disable booking/payment actions while offline.
- Add eviction: keep the most recent 200 properties or 7 days, whichever is appropriate.
- Commit the exported Room schema.

**Deliverables**

- Room entities, DAO, database, and Hilt module.
- Cache-first repository and per-user favourites.
- Offline banner and tests.
- Exported schema JSON.

**Definition of Done**

- [ ] First online launch populates Room.
- [ ] Airplane mode + cold start shows the cached feed.
- [ ] A favourite toggled offline survives restart and syncs when online.
- [ ] A different user does not see the previous user’s favourites.
- [ ] Room contains no booking/payment/verification entities.
- [ ] Eviction works and the database does not grow unbounded.
- [ ] DAO tests and a migration test pass.
- [ ] Schema export is committed.
- [ ] PR reviewed by B or C.

---

#### A4 — Checkout rewrite against the Worker

**Owner:** A  
**Estimate:** 14 days  
**Phase:** 4  
**Depends on:** B3 API contract, A1  
**Maps to:** merged plan WP6 Android work

**Full description**

Replace the client-side Chapa flow with a Worker-backed checkout.

- Add `data/repository/PaymentRepository.kt`:
  - `createIntent(propertyId, dates)` calls `POST /payments/intent` with the Firebase ID token;
  - `getPayment(txRef)` calls `GET /payments/{txRef}`;
  - map success/error envelopes to a sealed result type.
- Update `CheckoutViewModel`:
  - call `createIntent`;
  - open `checkoutUrl` in Chrome Custom Tabs (add `androidx.browser:browser`);
  - on return, show “Verifying payment…” and poll `getPayment` or observe the booking;
  - show explicit success, failure, cancel, and timeout states;
  - never write `paymentStatus` locally.
- Remove the simulator overlay, mock OTP, card form, 3-D Secure simulator, and “authorize” button from release.
- Handle the payment return deep link and the app-killed case.
- Add retry when the Worker is unreachable; fail closed, never simulate success.
- Add `PaymentStatus` UI mapping and a reconciliation message if verification is delayed.
- Write tests for intent success, failure, cancel, timeout, and app restart.

**Deliverables**

- `PaymentRepository`.
- Rewritten checkout ViewModel/screen.
- Custom Tabs integration and return deep link.
- Unit/UI tests for all payment states.

**Definition of Done**

- [ ] Sandbox payment becomes paid only after the webhook; the app shows “Verifying…” first.
- [ ] Closing the app after checkout still results in a paid booking on reopen.
- [ ] Cancel/failure leaves the booking unpaid and releases the property.
- [ ] Retry works after a network error; the app never falls back to simulation.
- [ ] No mock OTP/card UI appears in a release build.
- [ ] Client cannot write `paymentStatus`; rules test evidence attached.
- [ ] Payment state tests pass.
- [ ] PR reviewed by B.

---

#### A5 — Verified reviews UI

**Owner:** A  
**Estimate:** 10 days  
**Phase:** 5  
**Depends on:** B5 review API, A4 booking states  
**Maps to:** merged plan WP7 reviews

**Full description**

Turn the Toast-only rating dialog into a persisted, eligibility-checked review flow.

- Add a `ReviewRepository` client:
  - `submitReview(propertyId, bookingId, rating, comment)`;
  - `observeReviews(propertyId)`;
  - `getAverageRating(propertyId)`.
- Wire `RatingDialog` in `MyBookingsScreen`:
  - submit to the Worker;
  - show loading, error, and success states;
  - remove the Toast-only path;
  - reject duplicate submissions with a clear message.
- Hide or disable the review action when the booking is not `COMPLETED` or does not belong to the user.
- Display reviews on `PropertyDetailScreen`:
  - average rating and count;
  - review list with verified badge;
  - empty state.
- Update owner rating display from the aggregate.
- Add Compose UI tests for eligible, ineligible, duplicate, and error cases.

**Deliverables**

- Review repository client.
- Updated rating dialog and property detail review section.
- UI tests.

**Definition of Done**

- [ ] A completed booking can submit exactly one review.
- [ ] A duplicate submission is rejected with a clear message.
- [ ] An ineligible booking hides or disables the review action.
- [ ] Property detail shows average, count, list, and verified badge.
- [ ] The Toast-only submission path is gone.
- [ ] Aggregates update after submission.
- [ ] UI tests pass.
- [ ] PR reviewed by C.

---

#### A6 — Android hardening, tests, and release

**Owner:** A  
**Estimate:** 20 days  
**Phase:** 6  
**Depends on:** A1–A5  
**Maps to:** merged plan Phase 6 and project DoD

**Full description**

Harden the Android app and produce the release candidate.

- Raise unit/UI test coverage for A-owned areas: intents, Room, checkout, reviews.
- Fix flaky tests and remove test-only hacks from production code.
- Accessibility pass:
  - content descriptions for icons and images;
  - touch targets at least 48 dp;
  - contrast and font scaling;
  - TalkBack smoke test on the main flows.
- Performance pass:
  - cold-start time;
  - image loading and memory;
  - Room query performance;
  - map memory and lifecycle;
  - no main-thread Firestore work.
- Rotation, process-death, and offline QA for A-owned screens.
- Remove demo seeds, fake chat messages, and AI auto-replies from release.
- Bump the version, build the final debug APK, and write a release checklist.
- Support the jury demo rehearsal and fix release-blocking issues.

**Deliverables**

- Test coverage report and fixes.
- Accessibility/performance checklist.
- Release APK and version bump.
- Release checklist.

**Definition of Done**

- [ ] CI is green.
- [ ] All A-owned acceptance criteria pass.
- [ ] No P0/P1 crash in the smoke test.
- [ ] Release build contains no demo seeds, fake chat, AI replies, or secrets.
- [ ] Accessibility and performance checklists are complete.
- [ ] APK installs and runs on a clean device.
- [ ] Demo flow works end-to-end.
- [ ] Release checklist signed off by B or C.

---

### 5.2 Person B — Backend, Security & Payments

#### B1 — Security rules and repository hygiene

**Owner:** B  
**Estimate:** 12 days  
**Phase:** 0 (security gate)  
**Depends on:** none  
**Maps to:** merged plan Phase 0, §5.4, §5.5

**Full description**

Create the enforceable security contract and clean the repository.

- Add `.gitignore` and untrack:
  - `local.properties`
  - `.gradle/`
  - `app/build/`
  - `build/`
  - `application.backup`
  - APKs, keystores, and service-account files
- Decide `google-services.json`: keep it with a restricted API key, or untrack it and inject it in CI. Document the decision.
- Rotate/revoke the exposed Chapa test key. Record the date and confirm the old key is invalid.
- Write `firestore.rules` covering:
  - users (safe fields only; no self-admin, no self-verification);
  - properties (owner safe fields; no self-approval);
  - bookings and payments (Worker-only writes);
  - verifications (owner submits PENDING only; admin decisions via Worker);
  - reviews (Worker-only writes);
  - chats/messages (participants only);
  - price alerts (owner only);
  - admin audit logs and notifications outbox (no client writes).
- Write `storage.rules` covering:
  - private `verifications/{uid}/...`;
  - avatars and property images with size/type limits;
  - no public read for identity documents.
- Add `firebase.json` and `firestore.indexes.json`.
- Add emulator rules tests for the abuse cases in merged plan §8.2.
- Add a CI job for rules tests.

**Deliverables**

- Clean repository and `.gitignore`.
- `firestore.rules`, `storage.rules`, `firebase.json`, `firestore.indexes.json`.
- Rules test suite and CI job.
- Secret rotation record.

**Definition of Done**

- [ ] `git ls-files` shows no `local.properties`, `.gradle/`, `app/build/`, or `build/`.
- [ ] No secret is tracked.
- [ ] Rules deploy to the staging project.
- [ ] A normal user cannot set `isAdmin`, `verificationLevel`, `paymentStatus`, `properties.status`, `isVerified`, `rating`, or `reviewCount`.
- [ ] A normal user cannot read another user’s verification.
- [ ] Rules tests pass in CI.
- [ ] Old Chapa key is confirmed revoked.
- [ ] PR reviewed by A or C.

---

#### B2 — Worker foundation and Firebase Admin access

**Owner:** B  
**Estimate:** 12 days  
**Phase:** 4 (preparation can start after Gate 0)  
**Depends on:** B1  
**Maps to:** merged plan §4.3, §5.3

**Full description**

Stand up the trusted serverless tier.

- Create `server/` with:
  - `wrangler.toml`
  - `package.json`
  - TypeScript router
  - `src/index.ts`, `src/auth.ts`, `src/firebase.ts`, `src/errors.ts`
- Implement Firebase ID token verification:
  - fetch Google’s public keys;
  - verify signature, issuer, audience, and expiry;
  - reject missing/invalid tokens with 401.
- Implement a Firestore Admin REST client:
  - service-account OAuth token;
  - cache the access token in Workers KV and refresh on a cron;
  - typed get/patch/create/transaction helpers.
- Add secret management:
  - `CHAPA_SECRET_KEY`
  - `CHAPA_WEBHOOK_SECRET`
  - `FIREBASE_SERVICE_ACCOUNT`
  - `FCM_PROJECT_ID`
- Add `/health` returning `{ ok, version }`.
- Add request IDs, structured error envelopes, and logging that never includes tokens, ID numbers, document URLs, or payment payloads.
- Deploy to the free Worker tier and document local development and deployment.

**Deliverables**

- Deployable Worker skeleton.
- Auth and Firestore Admin modules.
- `/health` endpoint.
- Deployment/secret documentation.

**Definition of Done**

- [ ] `/health` returns `ok` and a version.
- [ ] A valid Firebase token reaches a protected test route.
- [ ] An invalid/expired token gets 401.
- [ ] Worker can read and write Firestore with the service account.
- [ ] OAuth token caching works and survives a cold start.
- [ ] No secret is in the repository.
- [ ] Deployment is reproducible from the README.
- [ ] PR reviewed by A or C.

---

#### B3 — Payment intent, Chapa webhook, and audit

**Owner:** B  
**Estimate:** 22 days  
**Phase:** 4  
**Depends on:** B2  
**Maps to:** merged plan §3.1, WP6

**Full description**

Implement server-verified payments.

- `POST /payments/intent`:
  - authenticate the user;
  - validate property status, ownership, and rental dates;
  - compute the amount server-side from the property price and duration;
  - create `bookings/{id}` with `PENDING`/`UNPAID` and a unique `txRef`;
  - call Chapa `POST /v1/transaction/initialize`;
  - return `checkoutUrl`, `txRef`, and `bookingId`.
- `POST /webhooks/chapa`:
  - read the raw body before JSON parsing;
  - verify `x-chapa-signature` or `chapa-signature` with a timing-safe comparison;
  - re-query `GET /v1/transaction/verify/{txRef}`;
  - check `status`, `amount`, `currency == ETB`, and `tx_ref`;
  - idempotently create `payments/{txRef}`;
  - update booking to `CONFIRMED`/`PAID` and the property to `RENTED`;
  - queue FCM notifications;
  - return 200 quickly; return 400 on invalid signature or mismatch.
- `GET /payments/{txRef}`:
  - authenticate the participant;
  - return server payment status for polling.
- Add the booking/payment state machine and audit fields.
- Add retry/reconciliation handling for missed webhooks.
- Write tests with mocked Chapa and Firestore:
  - success;
  - wrong signature;
  - amount mismatch;
  - replay;
  - verify failure;
  - app-killed flow.

**Deliverables**

- Payment intent, webhook, and status endpoints.
- Payment state machine and audit records.
- API contract document for A4.
- Test suite.

**Definition of Done**

- [ ] Sandbox end-to-end: intent → checkout → webhook → paid.
- [ ] Booking becomes paid only after webhook verification.
- [ ] Wrong signature, amount, currency, or tx_ref is rejected.
- [ ] Replayed webhook produces one payment record and no duplicate effects.
- [ ] App-killed flow completes via webhook.
- [ ] Client cannot write `paymentStatus` or `payments`.
- [ ] Worker logs contain no secrets or PII.
- [ ] API contract shared with A before A4 starts.
- [ ] PR reviewed by A.

---

#### B4 — Admin claims, decisions, and audit endpoints

**Owner:** B  
**Estimate:** 16 days  
**Phase:** 4  
**Depends on:** B1, B2  
**Maps to:** merged plan §3.2, WP5 backend

**Full description**

Implement trusted admin provisioning and decisions.

- Create `tools/set_admin.ts` using the Firebase Admin SDK:
  - set `admin: true` custom claim;
  - write `admins/{uid}` for auditability;
  - support revocation with `admin: false`;
  - never ship the service-account key in the app.
- Implement:
  - `POST /admin/verifications/{uid}/decision`
  - `POST /admin/properties/{id}/decision`
- Both endpoints must:
  - require `request.auth.token.admin == true`;
  - validate the target and decision;
  - run a Firestore transaction;
  - write `admin_audit_logs/{id}` with admin ID, action, target, reason, timestamp;
  - update the applicant/owner status;
  - queue a notification;
  - return a stable JSON envelope.
- Enforce private document handling:
  - store only Storage paths in Firestore;
  - never return download URLs in admin list responses;
  - validate file paths and MIME types.
- Add tests for non-admin 403, admin success, audit creation, and rejection reason.
- Publish the API contract for C4.

**Deliverables**

- Admin provisioning script.
- Decision endpoints and audit logging.
- API contract for C4.
- Tests.

**Definition of Done**

- [ ] Non-admin gets 403 on both endpoints.
- [ ] Admin can approve/reject a verification and a property.
- [ ] Every decision writes an audit log with the required fields.
- [ ] Rejection requires a reason and the applicant sees it.
- [ ] Owner cannot self-approve a property.
- [ ] Identity document paths are private and never returned as public URLs.
- [ ] Tests pass.
- [ ] API contract shared with C before C4 starts.
- [ ] PR reviewed by C.

---

#### B5 — FCM sender and review endpoints

**Owner:** B  
**Estimate:** 12 days  
**Phase:** 5  
**Depends on:** B2, B3, B4  
**Maps to:** merged plan §3.3, WP7 backend

**Full description**

Implement the trusted notification sender and review backend.

**FCM**

- Implement FCM HTTP v1 sending:
  - fetch recipient device tokens from `users/{uid}/devices`;
  - obtain and cache the Google OAuth token;
  - send data + notification payloads;
  - remove invalid/expired tokens;
  - retry transient failures.
- Implement `notifications_outbox`:
  - server events write an outbox record;
  - a Worker cron sends and retries every minute;
  - chat can use a direct send with outbox fallback.
- Add triggers for:
  - chat message;
  - booking approved/rejected/paid;
  - verification approved/rejected;
  - price-alert match.
- Ensure payloads contain only IDs and human-readable text — no document URLs, ID numbers, or secrets.

**Reviews**

- Implement `POST /reviews`:
  - authenticate the user;
  - verify the booking belongs to the user, is `COMPLETED`, and matches the property;
  - use a deterministic review ID to prevent duplicates;
  - write the review and update property/owner aggregates in a transaction.
- Implement moderation delete for admins.
- Add tests for eligibility, duplicate, aggregate update, and FCM payloads.

**Deliverables**

- FCM sender module and outbox.
- Review endpoints and aggregate updates.
- API contract for A5 and C5.
- Tests.

**Definition of Done**

- [ ] A test message reaches a real device.
- [ ] Invalid tokens are removed.
- [ ] Chat/booking/verification events enqueue or send notifications.
- [ ] A user without a completed booking cannot submit a review.
- [ ] A duplicate review is rejected.
- [ ] Property and owner aggregates update correctly.
- [ ] Notification payloads contain no sensitive data.
- [ ] API contract shared with A5/C5.
- [ ] PR reviewed by A or C.

---

#### B6 — Security verification and operations

**Owner:** B  
**Estimate:** 8 days  
**Phase:** 6  
**Depends on:** B1–B5  
**Maps to:** merged plan Phase 6, §9, §10

**Full description**

Prove the security model and prepare operations.

- Run the full abuse test suite from merged plan §8.2 against the staging project.
- Attempt client writes to:
  - `isAdmin`, `verificationLevel`, `rating`, `reviewCount`;
  - `properties.status`, `isVerified`;
  - `bookings.paymentStatus`;
  - `payments`;
  - another user’s verification;
  - chat messages with a forged sender.
- Verify webhook signature, replay, amount mismatch, and admin 403 cases.
- Add monitoring/alerts for:
  - Worker 5xx and latency;
  - FCM send failures;
  - Firestore quota/usage;
  - rules-denied spikes.
- Write `SECURITY.md` and `PRIVACY.md`:
  - threat model;
  - secret handling;
  - document retention/deletion;
  - incident response;
  - known limitations.
- Create a backup/restore and demo-day runbook.
- Support the jury demo.

**Deliverables**

- Security test report with evidence.
- Monitoring/alerts.
- `SECURITY.md`, `PRIVACY.md`, and runbook.

**Definition of Done**

- [ ] All 12 abuse tests pass with attached evidence.
- [ ] No critical/high finding remains open.
- [ ] Monitoring and alerts are active.
- [ ] Security/privacy docs are reviewed.
- [ ] Retention/deletion policy is implemented or explicitly scheduled.
- [ ] Backup/restore is tested.
- [ ] Sign-off by A or C.

---

### 5.3 Person C — Discovery, Admin UI & Engagement

#### C1 — Test scaffolding, CI, and emulator setup

**Owner:** C  
**Estimate:** 6 days  
**Phase:** 0 (security gate)  
**Depends on:** none  
**Maps to:** merged plan Phase 0 and §8

**Full description**

Create the test and CI foundation before feature work.

- Create `app/src/test` and `app/src/androidTest`.
- Add test dependencies:
  - JUnit
  - Kotlin coroutines test
  - Turbine
  - Room testing
  - Compose UI test
  - Espresso Intents
  - Firebase rules unit testing (Node side)
- Add a CI workflow:
  - `./gradlew testDebugUnitTest`
  - lint
  - `assembleDebug`
  - Gradle cache
  - APK artifact upload
- Add Firebase Emulator configuration and a local rules-test script.
- Document test naming, coverage expectations, and how to run everything locally.
- Add at least one passing unit test and one passing instrumentation test so CI is meaningful.

**Deliverables**

- Test source sets and dependencies.
- CI workflow.
- Emulator/rules test setup.
- Testing documentation.

**Definition of Done**

- [ ] `./gradlew testDebugUnitTest` runs with at least one passing test.
- [ ] CI is green on a PR and produces an APK artifact.
- [ ] Rules tests can run locally with the emulator.
- [ ] Test documentation is in the README or `docs/testing.md`.
- [ ] PR reviewed by B.

---

#### C2 — Interactive OSMDroid map and coordinates

**Owner:** C  
**Estimate:** 24 days  
**Phase:** 2  
**Depends on:** A2 model merge, C1  
**Maps to:** merged plan WP2

**Full description**

Replace the static Yandex image with a real OpenStreetMap.

- Add `org.osmdroid:osmdroid-android:6.1.20`.
- Add `latitude`, `longitude`, and `locationPrecision` to `Property` and `PropertyDto`; default null/APPROXIMATE for old documents.
- Add a coordinate picker to Add Property:
  - tap the map to set a pin;
  - “use current location” with runtime permission;
  - validate Addis Ababa bounds (approximately 8.8–9.2 N, 38.6–39.0 E);
  - fall back to a district centroid with `locationPrecision = APPROXIMATE`.
- Backfill existing properties using district centroids. The draft plan’s seed values are a starting point; verify them with a geocoder:

  | District | Approximate centroid (lat, lng) |
  |---|---|
  | Bole | 9.008, 38.789 |
  | Kazanchis | 9.022, 38.763 |
  | Sarbet | 8.995, 38.735 |
  | Piassa | 9.035, 38.751 |

  These are neighbourhood centroids for backfill only, not landlord-confirmed pins.
- Replace `MapScreen` with `AndroidView(MapView)`:
  - lifecycle-aware `onResume`/`onPause`/`onDetach`;
  - `TileSourceFactory.MAPNIK`;
  - proper user agent and tile cache;
  - keep “© OpenStreetMap contributors” visible — do not hide it with a gradient;
  - markers for approved/available properties with price badges where space allows;
  - marker click selects; bottom card navigates to detail;
  - empty state when no property has coordinates.
- Map search: filter already-loaded approved properties client-side for MVP; document geohash/range query as the scaling path.
- Optional clustering only if the feed grows; no paid map SDK.
- Add unit tests for bounds/centroid and manual device tests for gestures, rotation, and background/foreground.

**Deliverables**

- OSMDroid integration.
- Coordinate fields, picker, validation, and backfill.
- Updated `MapScreen`/`MapViewModel`.
- Tests and attribution screenshot.

**Definition of Done**

- [ ] Pinch-to-zoom, pan, and marker taps work on a physical device.
- [ ] Pins use stored coordinates, not `id.hashCode()`.
- [ ] A property without coordinates shows an approximate pin or a clear empty state.
- [ ] OSM attribution is visible and not covered.
- [ ] Map survives rotation and app background/foreground.
- [ ] No Google Maps API key or billing account is required.
- [ ] Bounds/centroid tests pass.
- [ ] PR reviewed by A.

---

#### C3 — Persistent price alerts and matching

**Owner:** C  
**Estimate:** 12 days  
**Phase:** 2  
**Depends on:** C2  
**Maps to:** merged plan WP3

**Full description**

Make price alerts persistent and useful.

- Move `PriceAlert` to `domain/model` with:
  - `id`, `district`, `maxPrice`, `category?`, `isEnabled`, `createdAt`, `lastNotifiedAt`.
- Add `PriceAlertRepository`:
  - Firestore `users/{uid}/price_alerts/{alertId}`;
  - `observeAlerts()`, `createAlert()`, `setEnabled()`, `deleteAlert()`;
  - validate max 10 alerts per user, positive price, non-blank district.
- Add `PriceAlertsViewModel`; remove `remember` state and seeded demo alerts; add loading/empty/error states.
- Add a pure `PriceAlertMatcher`:
  ```kotlin
  fun matches(alert: PriceAlert, property: Property): Boolean =
      alert.isEnabled &&
      alert.district.equals(property.district, ignoreCase = true) &&
      property.pricePerMonth <= alert.maxPrice
  ```
- Home feed: combine properties and alerts; show “N properties match your alerts” banner; store dismissed/seen state locally or in `users/{uid}`.
- Optional push: after property approval, Worker queries active alerts and sends FCM; deduplicate in `alert_matches`.
- Add rules tests proving another user cannot read/write the alerts.

**Deliverables**

- Persistent model and repository.
- Updated screen and ViewModel.
- Matcher, banner, and tests.

**Definition of Done**

- [ ] An alert survives navigation and app restart.
- [ ] Toggle and delete persist.
- [ ] A newly approved matching property appears in the banner/count.
- [ ] A non-matching property does not match.
- [ ] Another user cannot read/write the alerts.
- [ ] No seeded demo alerts appear for a new user.
- [ ] Matcher unit tests and repository emulator tests pass.
- [ ] PR reviewed by A.

---

#### C4 — Admin verification and property moderation UI

**Owner:** C  
**Estimate:** 18 days  
**Phase:** 4  
**Depends on:** B4 endpoints, B1 rules  
**Maps to:** merged plan §3.2, WP5 UI

**Full description**

Build the in-app admin experience.

- Add routes and guards:
  - `AdminVerificationScreen`
  - `AdminPropertyModerationScreen`
  - `AdminAuditScreen`
  - Guard by the `admin` custom claim; rules also deny access.
- Wire the Profile row: remove “Admin Panel (Web only)”, add a real `onClick`, and hide it for non-admins.
- Verification screen:
  - list pending submissions;
  - detail view for ID front/back, selfie, ownership proof, business licence;
  - approve `ID_VERIFIED`/`FULLY_VERIFIED` or reject with a reason;
  - call the Worker decision endpoint;
  - show loading/error states.
- Property moderation screen:
  - list `PENDING` properties;
  - preview images, price, district, coordinates;
  - approve/reject/verify via the Worker.
- Audit screen: read-only decision history.
- Secure document viewer:
  - `FLAG_SECURE`;
  - no disk cache;
  - no public download URLs;
  - no identity images in Room/Coil disk cache.
- Show rejection reasons to the applicant in `VerificationStatusScreen`.
- Add UI tests for non-admin denial, approve, reject, and reason display.

**Deliverables**

- Admin screens, ViewModels, routes, and guards.
- Secure document viewer.
- Updated profile entry point and verification status.
- UI tests.

**Definition of Done**

- [ ] A non-admin sees no admin entry and cannot open the routes.
- [ ] An admin sees pending submissions and can approve/reject.
- [ ] Approval updates the applicant’s status in real time.
- [ ] Rejection shows the reason to the applicant.
- [ ] Every decision appears in the audit screen.
- [ ] The document viewer uses `FLAG_SECURE` and no disk cache.
- [ ] No “Web only” dead row remains.
- [ ] UI tests pass.
- [ ] PR reviewed by B.

---

#### C5 — FCM client, deep links, and chat repository

**Owner:** C  
**Estimate:** 16 days  
**Phase:** 5  
**Depends on:** B5, A2 chat decisions  
**Maps to:** merged plan §3.3, WP7 client

**Full description**

Implement the device side of notifications and refactor chat.

**FCM client**

- Add `com.google.firebase:firebase-messaging-ktx`.
- Declare `RentEasyFirebaseMessagingService` in the manifest.
- Add `POST_NOTIFICATIONS` for Android 13+ and request it with rationale after login.
- Create notification channels: `chat`, `bookings`, `verification`, `price_alerts`.
- Register/refresh/delete device tokens under `users/{uid}/devices`.
- Handle foreground and background messages:
  - foreground builds a local notification or in-app banner;
  - background uses the system notification;
  - tapping opens the correct screen.
- Add deep links and unique `PendingIntent` request codes:
  - `renteasy://chat/{chatId}`
  - `renteasy://booking/{bookingId}`
  - `renteasy://property/{propertyId}`
- Handle permission denial gracefully; keep in-app notifications.

**Chat repository**

- Refactor `ChatScreen` to use `ChatRepository`:
  - require authentication;
  - enforce participant membership;
  - use `FieldValue.serverTimestamp()`;
  - support `TEXT`, `IMAGE`, and `SYSTEM` message types;
  - remove fake seed messages and AI auto-replies from release;
  - reject `senderId = "guest"`;
  - call the Worker notification endpoint after a message is written.
- Add tests for token lifecycle, notification tap, and chat authorization.

**Deliverables**

- FCM service and token manager.
- Notification channels and deep links.
- `ChatRepository` and refactored chat screen.
- Tests and manual notification matrix.

**Definition of Done**

- [ ] A chat message notifies the other device in foreground and background.
- [ ] Tapping the notification opens the correct chat.
- [ ] Booking/verification notifications open the correct screen.
- [ ] Invalid tokens are cleaned up without crashing.
- [ ] Permission denial does not break the app.
- [ ] Chat requires auth and rejects forged senders.
- [ ] No fake messages or AI replies appear in release.
- [ ] Notification payloads contain no sensitive data.
- [ ] PR reviewed by A.

---

#### C6 — QA matrix, demo script, and user documentation

**Owner:** C  
**Estimate:** 6 days  
**Phase:** 6  
**Depends on:** all tasks  
**Maps to:** merged plan §8.3, §8.4, §11

**Full description**

Prepare the project for demonstration and handover.

- Build and execute a manual QA matrix:
  - rotation on every screen;
  - app killed during checkout;
  - airplane-mode cold start;
  - slow network/timeout;
  - low-end device/1 GB RAM;
  - notification permission denied;
  - notification tap foreground/background;
  - admin approve/reject;
  - owner accept/reject does not mark paid;
  - duplicate review;
  - map with no coordinates;
  - share/call with missing data.
- Write `DEMO.md`:
  - demo accounts and seed data;
  - step-by-step jury script;
  - expected result for each step;
  - fallback if the Worker or Chapa sandbox is down.
- Update `README.md` with setup, test, and troubleshooting instructions.
- Record known limitations honestly: sandbox payments, Chapa-hosted Telebirr, OSM tile policy, free-tier quotas, no escrow/refunds.
- Rehearse the demo twice and log failures.

**Deliverables**

- QA report with pass/fail evidence.
- `DEMO.md` and updated `README.md`.
- Rehearsal notes.

**Definition of Done**

- [ ] The full QA matrix is executed and documented.
- [ ] The demo runs end-to-end twice without failure.
- [ ] Demo accounts and seed data are reproducible.
- [ ] Fallbacks are documented for Worker/Chapa outages.
- [ ] README setup/test instructions are accurate.
- [ ] Known limitations are documented without overclaiming.
- [ ] Sign-off by A and B.

---

## 6. Phase gates and milestones

| Gate | When | Required tasks | Exit criteria |
|---|---|---|---|
| **Gate 0 — Security** | End of week 3 | A1, B1, C1 | No secret in Git/APK; rules deployed and tested; CI running; simulation cannot mark paid |
| **Gate 1 — UX** | End of week 6 | A2, C2 model merge | No dead controls; Share/Call work; deep links work; property model has coordinates |
| **Gate 2 — Discovery** | End of week 11 | C2, C3, A3 | Map works with attribution; alerts persist and match; offline cache works |
| **Gate 3 — Trust** | End of week 19 | B3, B4, A4, C4 | Sandbox payment end-to-end; admin approve/reject with audit; client cannot write trust fields |
| **Gate 4 — Engagement** | End of week 22 | B5, A5, C5 | Foreground/background notifications; reviews persisted and aggregated |
| **Gate 5 — Release** | End of week 24 | A6, B6, C6 | CI green; abuse tests pass; APK ready; demo rehearsed; docs complete |

A gate is not passed because the date arrived. It is passed when the exit criteria are demonstrated to the other two people.

---

## 7. Quality gates

### 7.1 Pull request checklist

Every PR must include:

- [ ] Task ID in the title.
- [ ] Short description of the change and the user-visible effect.
- [ ] Linked merged-plan section.
- [ ] Tests added or updated.
- [ ] Screenshots for UI changes.
- [ ] No secrets, tokens, real identity data, or debug keys.
- [ ] Rules/Worker changes include denied-case tests.
- [ ] Reviewer approval from another person.
- [ ] CI green.

### 7.2 Test levels

| Level | Owner | Minimum evidence |
|---|---|---|
| Unit | A/C | Matcher, state machine, validation, formatting |
| DAO | A | Insert/query/eviction/favourites |
| Repository | A/C | Cache-first, offline fallback, error mapping |
| Rules | B | Unauthorized read/write denial |
| Worker | B | Signature, idempotency, amount checks, FCM payload |
| UI | A/C | Navigation, dialogs, intents, review flow |
| Manual | C | Map gestures, notifications, offline, low-end device |

### 7.3 Mandatory abuse tests

Before the final demo, all of these must fail safely:

1. Normal user sets `isAdmin = true`.
2. Normal user sets `verificationLevel = FULLY_VERIFIED`.
3. Normal user sets `bookings.paymentStatus = SUCCESS`.
4. Normal user sets `properties.status = APPROVED` or `isVerified = true`.
5. Normal user reads another user’s verification.
6. Unauthenticated access to a verification image.
7. Wrong Chapa webhook signature.
8. Replayed valid webhook.
9. Tampered amount in payment intent.
10. Review without a completed booking.
11. Chat message with another user’s `senderId`.
12. Admin decision without the `admin` claim.

---

## 8. Risks, buffers, and scope cuts

### 8.1 Main risks

| Risk | Owner | Mitigation |
|---|---|---|
| Worker free-tier CPU limit | B | Cache OAuth token in KV; keep handlers lean; monitor latency |
| Chapa sandbox instability | B | Mock tests; retry; manual reconciliation; demo fallback |
| FCM token churn | C | Clean invalid tokens; re-register on login; test on two devices |
| OSM tile policy/attribution | C | Visible attribution, user agent, caching, low volume |
| Shared-file conflicts | All | Ownership matrix; merge order; rebase before review |
| Identity document leakage | B/C | Private Storage, rules, no Base64, no disk cache, `FLAG_SECURE` |
| Timeline slip | All | Weekly gate review; cut list below |
| “Zero cost” challenged | B | State sandbox vs production; payment fees are commercial |

### 8.2 Cut list, in order

If the schedule slips, cut in this order:

1. Chat attachments and emoji (remove icons).
2. Admin audit screen (keep audit records, hide the screen).
3. Price-alert push (keep in-app banner).
4. Owner replies to reviews.
5. Map clustering.
6. Direct Telebirr H5 (already deferred; use Chapa hosted checkout).

Do **not** cut:

- Gate 0 security work.
- Server-side payment verification.
- Admin custom claims/rules.
- Private identity document handling.
- FCM token registration.
- Rules abuse tests.

---

## 9. Definition of Done

### 9.1 Task-level DoD

A task is done only when:

- [ ] The implementation matches the task description.
- [ ] All task-specific DoD checkboxes are checked.
- [ ] Unit/UI/rules/Worker tests are added and pass.
- [ ] The PR is reviewed and approved by another person.
- [ ] CI is green.
- [ ] Documentation or API contract is updated.
- [ ] No secret, real identity data, or debug-only success path is included.
- [ ] The task’s acceptance evidence is attached to the PR or task ticket.

### 9.2 Phase-level DoD

A phase is done only when:

- [ ] All tasks in the phase meet task-level DoD.
- [ ] The phase gate exit criteria are demonstrated.
- [ ] The next phase’s dependencies are unblocked.
- [ ] The merged plan’s phase exit criteria are met.
- [ ] A short demo of the phase is recorded or shown at Friday review.

### 9.3 Project-level DoD

The project is done only when:

- [ ] No secret is in the APK or Git; Chapa calls run only from the Worker.
- [ ] Clients cannot write payment, verification, admin, property-approval, or rating fields.
- [ ] A sandbox payment becomes paid only after webhook verification.
- [ ] Admin approval/rejection works in-app with audit logs.
- [ ] Identity documents are private, path-based, and not Base64 in Firestore.
- [ ] The map has real coordinates, pan/zoom, markers, and visible OSM attribution.
- [ ] Price alerts survive restart and match new listings.
- [ ] Room cache works in airplane mode and contains no sensitive entities.
- [ ] FCM notifications work in foreground/background and deep links open the right screen.
- [ ] Reviews are persisted, eligibility-checked, and aggregated.
- [ ] No dead controls remain; Share and Call work.
- [ ] Rules abuse tests and unit tests pass in CI.
- [ ] `README.md`, `SECURITY.md`, `PRIVACY.md`, and `DEMO.md` are complete.
- [ ] The demo runs end-to-end twice.
- [ ] The team can state the limitations honestly.

---

## 10. Weekly cadence

| Day | Activity | Output |
|---|---|---|
| Monday | 30-minute planning | Week’s tasks, dependencies, risks |
| Daily | 15-minute standup | Yesterday/today/blockers |
| Wednesday | Integration check | Merge order, shared files, API contracts |
| Friday | Demo + retrospective | Working software, updated gate status |

Weekly status update (one paragraph per person):

- Tasks completed this week.
- Tasks planned next week.
- Blockers and dependencies.
- Gate status: on track / at risk / blocked.
- Scope changes requested.

---

## Appendix A — Shared-file ownership

| File / area | Merge owner | Notes |
|---|---|---|
| `app/build.gradle.kts` | A1 → C2 → C5 | One dependency change per PR; rebase each time |
| `Property.kt`, `PropertyDto.kt` | C2 | A2 adds `ownerPhone` first; C2 adds coordinates |
| `AddPropertyViewModel.kt` | C2 | A2 adds owner phone before C2 adds coordinates |
| `FirebasePropertyRepository.kt` | A3 | C2/C3 request changes through A3 |
| `CheckoutViewModel.kt`, `CheckoutScreen.kt` | A4 | B3 publishes the contract first |
| `ChatScreen.kt` | C5 | A2 completes dead-control decisions first |
| `ProfileScreen.kt`, `RentEasyNavGraph.kt` | C4 | A2 adds deep links first; C4 adds admin routes |
| `firestore.rules`, `storage.rules` | B1 | Only B merges rules changes |
| `server/` | B2–B5 | Only B merges Worker code |
| `MyBookingsScreen.kt` | A5 | Review dialog and booking actions |
| `PropertyDetailScreen.kt` | A2/A5 | A2 Share/Call; A5 reviews section |

---

## Appendix B — Task dependency matrix

| Task | Hard dependencies | Soft dependencies |
|---|---|---|
| A1 | — | B1 key rotation |
| A2 | A1 | C2 model merge order |
| A3 | A2, C2 model | C3 alert data |
| A4 | B3 contract, A1 | B4 admin states |
| A5 | B5 review API, A4 | C4 admin moderation |
| A6 | A1–A5 | B6/C6 release evidence |
| B1 | — | A1 secret removal |
| B2 | B1 | — |
| B3 | B2 | A4 checkout UI |
| B4 | B1, B2 | C4 admin UI |
| B5 | B2, B3, B4 | A5/C5 clients |
| B6 | B1–B5 | A6/C6 release |
| C1 | — | A1/B1 CI needs |
| C2 | A2 model, C1 | A3 cache fields |
| C3 | C2 | B5 price-alert push |
| C4 | B4, B1 | A5 review moderation |
| C5 | B5, A2 | A5 review notifications |
| C6 | All | Release candidate |

---

## Appendix C — PR review checklist

Use this for every PR:

- [ ] Task ID and merged-plan section are linked.
- [ ] The change does what the task says, no unrelated refactor.
- [ ] Tests cover the happy path and at least one failure path.
- [ ] Security-sensitive fields are not client-writable.
- [ ] No secret, token, real ID, or service-account JSON.
- [ ] No empty `onClick` or dead button introduced.
- [ ] UI changes have screenshots or a short recording.
- [ ] Rules/Worker changes have denied-case tests.
- [ ] Error states are user-visible and fail closed.
- [ ] Reviewer has run the relevant tests locally or in CI.
- [ ] The PR is small enough to review properly.

---

**End of execution plan.**

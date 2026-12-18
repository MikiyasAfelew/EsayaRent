# Operations & Demo-Day Runbook

## 1. Live Endpoints
- **Cloudflare Worker:** `https://renteasy-worker.renteasy-dev.workers.dev`
- **Admin Web Panel:** `https://renteasy-worker.renteasy-dev.workers.dev/admin`
- **Health Check:** `GET https://renteasy-worker.renteasy-dev.workers.dev/health`
- **Firebase Project:** `renteasy-app-bfd0a`

## 2. Deploying Updates
### Worker
```powershell
cd server
npm run typecheck
npx wrangler deploy
```

### Firestore Rules
```powershell
npx firebase-tools deploy --only firestore:rules --project renteasy-app-bfd0a
```

### Android Debug Build
```powershell
.\gradlew.bat :app:compileDebugKotlin
```

## 3. Monitoring & Logs
- **Live Worker logs:** `cd server; npx wrangler tail`
- **Cloudflare Dashboard:** monitor 5xx rate, CPU time, and request latency on `renteasy-worker`.
- **Firebase Console:** monitor Firestore read/write quota, Auth sign-ins, and rules-denied spikes.

## 4. Outbox Cron & FCM
- Pending push notifications sit in `notifications_outbox` with `status == "PENDING"`.
- The Worker `scheduled()` handler drains up to 25 items per run, retrying transient errors up to 3 times and removing invalid device tokens.
- Admin test endpoint: `POST /notifications/test` (requires `admin == true` custom claim).

## 5. Backup & Restore
- Periodically export Firestore collections (`properties`, `users`, `bookings`, `payments`, `listing_payments`) via Firebase Console / `gcloud firestore export`.
- Supabase Storage buckets (`public-media`, `verifications`) are managed from the Supabase dashboard.

## 6. Demo-Day Checklist
1. Hit `GET /health` and confirm `{ "ok": true }`.
2. Sign in to `/admin` with the admin account and confirm pending queues load.
3. Verify one approved property renders cleanly on Android (`HomeScreen` + `MapScreen`).
4. Verify owner flow: create `DRAFT` listing → preview 3% fee → pay (Chapa test) → admin reviews & sends adjustment comment → owner adjusts price → approve.
5. Verify renter flow: browse approved listings (free, no Chapa) → send viewing request → submit review on completed booking.

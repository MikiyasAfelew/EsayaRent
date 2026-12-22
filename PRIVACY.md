# Privacy & Data Handling

## 1. Data Collected
- **Account data (Firebase Auth & Firestore `users/{uid}`):** full name, email, phone, location, role (`isOwner`), verification level, avatar URL.
- **Property listings (`properties/{id}`):** title, location, district, coordinates (approximate or exact), price, description, public photo URLs (Supabase public bucket).
- **Identity & ownership verification (`verifications/{uid}`):** ID front/back, selfie, ownership proof, and business license stored in the **private** Supabase Storage bucket (`verifications`). Only object keys are stored in Firestore; admins view images via short-lived signed URLs.
- **Bookings & listing fee ledger (`bookings`, `payments`, `listing_payments`):** dates, amounts, statuses, transaction references.
- **Device push tokens (`users/{uid}/devices`):** FCM registration tokens used only for app notifications. Invalid/expired tokens are deleted automatically on send failure.

## 2. Public vs Private Storage
- **Public bucket (`public-media`):** user avatars and approved listing photos.
- **Private bucket (`verifications`):** ID documents, selfies, ownership proof, and business licenses. Never exposed publicly.

## 3. Retention & Deletion Policy
- **Verification documents:** retained while the account/listing is under review or active; can be deleted by admin upon account deletion request or post-verification retention schedule.
- **Invalid FCM tokens:** automatically deleted when FCM returns `UNREGISTERED` / `INVALID_ARGUMENT` / `404`.
- **Chat & bookings:** retained for dispute history while the account is active.
- **Offline cache (Room):** stores **public listings only** (`APPROVED`/`AVAILABLE`/`RESERVED`/`RENTED`) with a 7-day TTL and 200-item cap. Favourites are cleared immediately on logout.

## 4. Reporting Privacy Concerns
Contact the project maintainers through the RentEasy support channel.

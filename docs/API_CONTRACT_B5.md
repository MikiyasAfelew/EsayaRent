# B5 API Contract — Reviews & FCM Notifications

Base URL: `https://renteasy-worker.renteasy-dev.workers.dev`  
All endpoints return the standard envelope: `{ "ok": boolean, "data": T | null, "error": { "code", "message" } | null }`.

## 1. Submit Review (Authenticated Renter)
`POST /reviews`  
Header: `Authorization: Bearer <firebase-id-token>`

Request:
```json
{
  "propertyId": "prop_123",
  "bookingId": "book_456",
  "rating": 5,
  "comment": "Clean apartment and responsive owner."
}
```

Rules:
- Booking must exist, belong to caller, match `propertyId`, and have `status == "COMPLETED"`.
- One review per booking (`reviewId == bookingId`); duplicates return `409 ALREADY_REVIEWED`.
- Ineligible bookings return `422 BOOKING_NOT_ELIGIBLE`.

Response (`200`):
```json
{
  "ok": true,
  "data": {
    "review": {
      "id": "book_456",
      "bookingId": "book_456",
      "propertyId": "prop_123",
      "userId": "uid_abc",
      "userName": "Abebe",
      "userAvatarUrl": "https://...",
      "rating": 5,
      "comment": "Clean apartment and responsive owner.",
      "createdAt": 1734567890000,
      "verified": true
    },
    "averageRating": 4.75,
    "reviewCount": 4
  },
  "error": null
}
```

## 2. Admin Moderation Delete Review
`POST /admin/reviews/:propertyId/:reviewId/delete`  
Header: `Authorization: Bearer <admin-firebase-id-token>`

Deletes the review and atomically recalculates `averageRating` and `reviewCount`.

## 3. Admin Test Push Notification (FCM)
`POST /notifications/test`  
Header: `Authorization: Bearer <admin-firebase-id-token>`

Request:
```json
{
  "userId": "uid_abc",
  "title": "RentEasy Test",
  "body": "Push notifications are working."
}
```

Response (`200`):
```json
{
  "ok": true,
  "data": {
    "userId": "uid_abc",
    "sent": 1,
    "failed": 0,
    "removedTokens": 0
  },
  "error": null
}
```

### Push Payload Safety
`server/src/fcm.ts` sends only `eventType`, safe IDs, and human-readable `title`/`body`. URLs, tokens, and secret-like fields are stripped automatically. Invalid/expired tokens under `users/{uid}/devices` are deleted automatically on FCM error.

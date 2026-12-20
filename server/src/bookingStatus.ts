import {
  ForbiddenError,
  NotFoundError,
  ValidationError,
  WorkerError,
  jsonResponse,
  successEnvelope,
} from "./errors";
import { enqueueNotification, sendFcmNotification } from "./fcm";
import { createFirestoreClient } from "./firebase";
import type { AuthContext, Env, FirestoreDocument } from "./types";

const DOCUMENT_ID_PATTERN = /^[A-Za-z0-9_-]{1,128}$/;
const CLIENT_STATUS_UPDATES = new Set(["CONFIRMED", "COMPLETED", "CANCELLED"]);

function requireString(value: unknown, field: string): string {
  if (typeof value !== "string" || value.trim().length === 0) {
    throw new ValidationError(`${field} is required.`);
  }
  return value.trim();
}

async function readJsonObject(request: Request): Promise<Record<string, unknown>> {
  let parsed: unknown;
  try {
    parsed = await request.json();
  } catch {
    throw new ValidationError("The request body must be valid JSON.");
  }
  if (typeof parsed !== "object" || parsed === null || Array.isArray(parsed)) {
    throw new ValidationError("The request body must be a JSON object.");
  }
  return parsed as Record<string, unknown>;
}

function notEligible(message: string): WorkerError {
  return new WorkerError("BOOKING_NOT_ELIGIBLE", 409, message);
}

/**
 * Trusted booking status transition. Clients may request only owner confirmation or
 * participant cancellation; Firestore rules allow no direct client writes to bookings.
 */
export async function handleBookingStatus(
  request: Request,
  auth: AuthContext,
  env: Env,
  bookingId: string,
): Promise<Response> {
  const id = requireString(bookingId, "bookingId");
  if (!DOCUMENT_ID_PATTERN.test(id)) {
    throw new ValidationError("Invalid booking id.");
  }

  const body = await readJsonObject(request);
  const status = requireString(body.status, "status").toUpperCase();
  if (!CLIENT_STATUS_UPDATES.has(status)) {
    throw new ValidationError("Unsupported booking status.");
  }

  const firestore = createFirestoreClient(env);
  const path = `bookings/${id}`;
  const booking = await firestore.getDocument(path);
  if (!booking) throw new NotFoundError("Booking not found.");

  const renterId = typeof booking.userId === "string" ? booking.userId : "";
  const ownerId = typeof booking.ownerId === "string" ? booking.ownerId : "";
  const currentStatus = typeof booking.status === "string" ? booking.status.toUpperCase() : "";
  const uid = requireString(auth.uid, "uid");
  const isRenter = renterId === uid;
  const isOwner = ownerId === uid;

  if (status === "CONFIRMED") {
    if (!isOwner && !auth.admin) {
      throw new ForbiddenError("Only the property owner can confirm a booking.");
    }
    if (currentStatus !== "PENDING") {
      throw notEligible("Only a pending booking can be confirmed.");
    }
  } else if (status === "COMPLETED") {
    if (!isOwner && !auth.admin) {
      throw new ForbiddenError("Only the property owner can mark a home as reserved.");
    }
    if (currentStatus !== "CONFIRMED") {
      throw notEligible("Accept the booking request first before marking it reserved.");
    }
  } else {
    if (!isRenter && !isOwner && !auth.admin) {
      throw new ForbiddenError("Only the renter or property owner can cancel a booking.");
    }
    if (currentStatus !== "PENDING" && currentStatus !== "CONFIRMED") {
      throw notEligible("This booking can no longer be cancelled.");
    }
  }

  const updatedAt = new Date().toISOString();
  const propertyId = typeof booking.propertyId === "string" ? booking.propertyId.trim() : "";
  const propertyTitle = typeof booking.propertyTitle === "string" ? booking.propertyTitle : "your booking";
  const patches: Array<{ path: string; data: FirestoreDocument }> = [
    {
      path,
      data: {
        status,
        statusUpdatedAt: updatedAt,
        statusUpdatedBy: uid,
      },
    },
  ];

  if (propertyId && DOCUMENT_ID_PATTERN.test(propertyId)) {
    if (status === "COMPLETED") {
      // Only mark the property RESERVED once the renter has taken the home.
      patches.push({
        path: `properties/${propertyId}`,
        data: { status: "RESERVED", updatedAt: Date.now() },
      });
    } else if (status === "CANCELLED" && currentStatus === "CONFIRMED") {
      const property = await firestore.getDocument(`properties/${propertyId}`);
      if (property && String(property.status || "").toUpperCase() === "RESERVED") {
        patches.push({
          path: `properties/${propertyId}`,
          data: { status: "APPROVED", updatedAt: Date.now() },
        });
      }
    }
  }

  await firestore.commitPatches(patches);

  if (renterId) {
    const title = status === "CONFIRMED"
      ? `RentEasy: Request accepted (${propertyTitle})`
      : status === "COMPLETED"
        ? `RentEasy: Home reserved (${propertyTitle})`
        : `RentEasy: Booking cancelled (${propertyTitle})`;
    const message = status === "CONFIRMED"
      ? `The owner accepted your request for "${propertyTitle}". Your booking is in progress — arrange a visit to confirm.`
      : status === "COMPLETED"
        ? `"${propertyTitle}" has been marked as reserved for you.`
        : `Your booking request for "${propertyTitle}" was cancelled.`;
    const notifPayload = {
      userId: renterId,
      eventType: "BOOKING_STATUS" as const,
      title,
      body: message,
      data: { bookingId: id, status, sender: "RentEasy" },
    };
    try {
      const res = await sendFcmNotification(env, notifPayload);
      if (res.sent === 0) await enqueueNotification(env, notifPayload);
    } catch {
      try {
        await enqueueNotification(env, notifPayload);
      } catch {
      }
    }
  }

  if (propertyId && DOCUMENT_ID_PATTERN.test(propertyId)) {
    if (status === "CONFIRMED") {
      patches.push({
        path: `properties/${propertyId}`,
        data: { status: "RESERVED", updatedAt: Date.now() },
      });
    } else if (status === "CANCELLED" && currentStatus === "CONFIRMED") {
      const property = await firestore.getDocument(`properties/${propertyId}`);
      if (property && String(property.status || "").toUpperCase() === "RESERVED") {
        patches.push({
          path: `properties/${propertyId}`,
          data: { status: "APPROVED", updatedAt: Date.now() },
        });
      }
    }
  }

  await firestore.commitPatches(patches);

  if (renterId) {
    const title = status === "CONFIRMED"
      ? `RentEasy: Booking accepted (${propertyTitle})`
      : `RentEasy: Booking cancelled (${propertyTitle})`;
    const message = status === "CONFIRMED"
      ? `The owner accepted your request for "${propertyTitle}".`
      : `Your booking request for "${propertyTitle}" was cancelled.`;
    const notifPayload = {
      userId: renterId,
      eventType: "BOOKING_STATUS" as const,
      title,
      body: message,
      data: { bookingId: id, status, sender: "RentEasy" },
    };
    try {
      const res = await sendFcmNotification(env, notifPayload);
      if (res.sent === 0) await enqueueNotification(env, notifPayload);
    } catch {
      try {
        await enqueueNotification(env, notifPayload);
      } catch {
        // Booking status update already committed.
      }
    }
  }

  return jsonResponse(successEnvelope({ id, status, updatedAt }));
}

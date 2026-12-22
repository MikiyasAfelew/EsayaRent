import {
  ForbiddenError,
  NotFoundError,
  ValidationError,
  errorResponse,
  jsonResponse,
  successEnvelope,
} from "./errors";
import { createFirestoreClient } from "./firebase";
import type { AuthContext, Env, FirestoreDocument } from "./types";

const DOCUMENT_ID_PATTERN = /^[A-Za-z0-9_-]{1,128}$/;
const PUBLIC_BOOKABLE_STATUSES = new Set(["APPROVED", "AVAILABLE"]);

function randomId(byteCount = 16): string {
  const bytes = crypto.getRandomValues(new Uint8Array(byteCount));
  return Array.from(bytes, (b) => b.toString(16).padStart(2, "0")).join("");
}

/**
 * POST /bookings/request — creates a FREE viewing/booking request for a renter.
 * No Chapa payment is charged to renters.
 */
export async function handleCreateBookingRequest(
  request: Request,
  auth: AuthContext,
  env: Env,
): Promise<Response> {
  try {
    let parsed: unknown;
    try {
      parsed = await request.json();
    } catch {
      throw new ValidationError("The request body must be valid JSON.");
    }
    if (typeof parsed !== "object" || parsed === null || Array.isArray(parsed)) {
      throw new ValidationError("The request body must be a JSON object.");
    }
    const body = parsed as Record<string, unknown>;
    const propertyId = typeof body.propertyId === "string" ? body.propertyId.trim() : "";
    if (!DOCUMENT_ID_PATTERN.test(propertyId)) {
      throw new ValidationError("propertyId is required.");
    }

    const firestore = createFirestoreClient(env);
    const renter = await firestore.getDocument(`users/${auth.uid}`);
    const verificationLevel = typeof renter?.verificationLevel === "string"
      ? renter.verificationLevel.toUpperCase()
      : "BASIC";
    if (verificationLevel !== "ID_VERIFIED" && verificationLevel !== "FULLY_VERIFIED") {
      throw new ForbiddenError("Identity verification is required before requesting a booking.");
    }

    const property = await firestore.getDocument(`properties/${propertyId}`);
    if (!property) throw new NotFoundError("Property not found.");

    const status = typeof property.status === "string" ? property.status.toUpperCase() : "";
    if (!PUBLIC_BOOKABLE_STATUSES.has(status)) {
      throw new ValidationError("This property is not available for requests.");
    }
    const ownerId = typeof property.ownerId === "string" ? property.ownerId : "";
    if (ownerId === auth.uid) {
      throw new ForbiddenError("You cannot request your own property.");
    }

    const images = Array.isArray(property.images)
      ? property.images.filter((i): i is string => typeof i === "string" && i.length > 0)
      : [];
    const now = Date.now();
    const bookingId = randomId();
    const startDate =
      typeof body.startDate === "number" && Number.isFinite(body.startDate)
        ? Math.trunc(body.startDate)
        : now;
    const endDate =
      typeof body.endDate === "number" && Number.isFinite(body.endDate)
        ? Math.trunc(body.endDate)
        : startDate + 30 * 86_400_000;

    const booking: FirestoreDocument = {
      propertyId,
      propertyTitle: typeof property.title === "string" ? property.title : "",
      propertyImageUrl: images[0] ?? "",
      userId: auth.uid,
      ownerId,
      startDate,
      endDate,
      totalPrice: 0,
      currency: "ETB",
      status: "PENDING",
      paymentStatus: "FREE_REQUEST",
      createdAt: now,
      updatedAt: now,
    };

    await firestore.patchDocument(`bookings/${bookingId}`, booking);
    return jsonResponse(
      successEnvelope({
        bookingId,
        propertyId,
        status: "PENDING",
        paymentStatus: "FREE_REQUEST",
      }),
    );
  } catch (error) {
    return errorResponse(error);
  }
}

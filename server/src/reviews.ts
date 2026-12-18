import {
  ForbiddenError,
  NotFoundError,
  ValidationError,
  WorkerError,
  errorResponse,
  jsonResponse,
  successEnvelope,
} from "./errors";
import { createFirestoreClient } from "./firebase";
import type { AuthContext, Env, FirestoreDocument } from "./types";

const DOCUMENT_ID_PATTERN = /^[A-Za-z0-9_-]{1,128}$/;
const MAX_COMMENT_CHARS = 1000;

function requireDocumentId(value: unknown, field: string): string {
  if (typeof value !== "string" || value.trim().length === 0) {
    throw new ValidationError(`${field} is required.`);
  }
  const id = value.trim();
  if (!DOCUMENT_ID_PATTERN.test(id)) {
    throw new ValidationError(`${field} contains invalid characters.`);
  }
  return id;
}

function requireRating(value: unknown): number {
  if (
    typeof value !== "number" ||
    !Number.isFinite(value) ||
    !Number.isInteger(value) ||
    value < 1 ||
    value > 5
  ) {
    throw new ValidationError("rating must be a whole number between 1 and 5.");
  }
  return value;
}

function requireComment(value: unknown): string {
  if (value === undefined || value === null) return "";
  if (typeof value !== "string") {
    throw new ValidationError("comment must be a string.");
  }
  const trimmed = value.trim();
  if (trimmed.length > MAX_COMMENT_CHARS) {
    throw new ValidationError(`Reviews must be ${MAX_COMMENT_CHARS} characters or fewer.`);
  }
  return trimmed;
}

function nonNegativeNumber(value: unknown): number {
  return typeof value === "number" && Number.isFinite(value) && value >= 0 ? value : 0;
}

/**
 * POST /reviews — trusted review submission.
 *
 * Uses `bookingId` as the deterministic review document ID under
 * `properties/{propertyId}/reviews/{bookingId}` so each completed booking
 * can be reviewed at most once, then atomically updates the property aggregate.
 */
export async function handleSubmitReview(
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

    const propertyId = requireDocumentId(body.propertyId, "propertyId");
    const bookingId = requireDocumentId(body.bookingId, "bookingId");
    const rating = requireRating(body.rating);
    const comment = requireComment(body.comment);

    const firestore = createFirestoreClient(env);

    const booking = await firestore.getDocument(`bookings/${bookingId}`);
    if (!booking) {
      throw new NotFoundError("Booking not found.");
    }
    if (booking.userId !== auth.uid) {
      throw new ForbiddenError("You can only review your own completed stays.");
    }
    if (booking.propertyId !== propertyId) {
      throw new ValidationError("Booking does not match this property.");
    }
    const status = typeof booking.status === "string" ? booking.status.toUpperCase() : "";
    if (status !== "COMPLETED") {
      throw new WorkerError(
        "BOOKING_NOT_ELIGIBLE",
        422,
        "Only completed stays can be reviewed.",
      );
    }

    const reviewPath = `properties/${propertyId}/reviews/${bookingId}`;
    const existing = await firestore.getDocument(reviewPath);
    if (existing) {
      throw new WorkerError(
        "ALREADY_REVIEWED",
        409,
        "You have already reviewed this booking.",
      );
    }

    const property = await firestore.getDocument(`properties/${propertyId}`);
    if (!property) {
      throw new NotFoundError("Property not found.");
    }

    const user = await firestore.getDocument(`users/${auth.uid}`);
    const userName =
      typeof user?.fullName === "string" && user.fullName.trim().length > 0
        ? user.fullName.trim()
        : "Verified Renter";
    const userAvatarUrl =
      typeof user?.avatarUrl === "string" && user.avatarUrl.trim().length > 0
        ? user.avatarUrl.trim()
        : "";

    const prevCount = Math.trunc(nonNegativeNumber(property.reviewCount));
    const prevAverage = nonNegativeNumber(property.averageRating);
    const reviewCount = prevCount + 1;
    const averageRating = Number(
      (((prevAverage * prevCount) + rating) / reviewCount).toFixed(2),
    );
    const createdAt = Date.now();

    const reviewDoc: FirestoreDocument = {
      bookingId,
      propertyId,
      userId: auth.uid,
      userName,
      userAvatarUrl,
      rating,
      comment,
      createdAt,
      verified: true,
    };

    await firestore.commitPatches([
      { path: reviewPath, data: reviewDoc },
      { path: `properties/${propertyId}`, data: { averageRating, reviewCount } },
    ]);

    return jsonResponse(
      successEnvelope({
        review: {
          id: bookingId,
          ...reviewDoc,
        },
        averageRating,
        reviewCount,
      }),
    );
  } catch (error) {
    return errorResponse(error);
  }
}

/**
 * POST /admin/reviews/:propertyId/:reviewId/delete — admin moderation delete.
 * Deletes the review and recalculates `averageRating` and `reviewCount`.
 */
export async function handleAdminDeleteReview(
  auth: AuthContext,
  env: Env,
  propertyIdParam: string,
  reviewIdParam: string,
): Promise<Response> {
  try {
    if (!auth.admin) {
      throw new ForbiddenError("Admin claim required.");
    }
    const propertyId = requireDocumentId(propertyIdParam, "propertyId");
    const reviewId = requireDocumentId(reviewIdParam, "reviewId");

    const firestore = createFirestoreClient(env);
    const reviewPath = `properties/${propertyId}/reviews/${reviewId}`;
    const existing = await firestore.getDocument(reviewPath);
    if (!existing) {
      throw new NotFoundError("Review not found.");
    }

    const property = await firestore.getDocument(`properties/${propertyId}`);
    if (!property) {
      throw new NotFoundError("Property not found.");
    }

    const deletedRating = nonNegativeNumber(existing.rating);
    const prevCount = Math.trunc(nonNegativeNumber(property.reviewCount));
    const prevAverage = nonNegativeNumber(property.averageRating);
    const reviewCount = Math.max(0, prevCount - 1);
    const averageRating =
      reviewCount === 0
        ? 0
        : Number(
            Math.max(0, ((prevAverage * prevCount) - deletedRating) / reviewCount).toFixed(2),
          );

    await firestore.commit([
      {
        delete: `projects/${env.FIREBASE_PROJECT_ID}/databases/(default)/documents/${reviewPath}`,
      },
      {
        update: {
          name: `projects/${env.FIREBASE_PROJECT_ID}/databases/(default)/documents/properties/${propertyId}`,
          fields: {
            averageRating: { doubleValue: averageRating },
            reviewCount: { integerValue: String(reviewCount) },
          },
        },
        updateMask: { fieldPaths: ["averageRating", "reviewCount"] },
      },
    ]);

    return jsonResponse(
      successEnvelope({
        propertyId,
        reviewId,
        deleted: true,
        averageRating,
        reviewCount,
      }),
    );
  } catch (error) {
    return errorResponse(error);
  }
}

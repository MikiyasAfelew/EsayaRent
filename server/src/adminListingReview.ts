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
const MAX_COMMENT_LENGTH = 1000;

/**
 * POST /admin/properties/:propertyId/review — admin reviews a property listing.
 *
 * Supports:
 * - `APPROVE`         → status: `APPROVED`, isVerified: true (visible to renters)
 * - `REQUEST_CHANGES` → status: `CHANGES_REQUESTED`, stores `adminComment` for owner
 * - `REJECT`          → status: `REJECTED`, stores `rejectionReason` / `adminComment`
 */
export async function handleAdminPropertyReview(
  request: Request,
  auth: AuthContext,
  env: Env,
  propertyIdParam: string,
): Promise<Response> {
  try {
    if (!auth.admin) {
      throw new ForbiddenError("Admin claim required.");
    }

    const propertyId = propertyIdParam.trim();
    if (!DOCUMENT_ID_PATTERN.test(propertyId)) {
      throw new ValidationError("Invalid property id.");
    }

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
    const decision =
      typeof body.decision === "string" ? body.decision.trim().toUpperCase() : "";
    const comment =
      typeof body.comment === "string" ? body.comment.trim() : "";

    if (!["APPROVE", "REQUEST_CHANGES", "REJECT"].includes(decision)) {
      throw new ValidationError("decision must be APPROVE, REQUEST_CHANGES, or REJECT.");
    }
    if (comment.length > MAX_COMMENT_LENGTH) {
      throw new ValidationError(`Comment must be ${MAX_COMMENT_LENGTH} characters or fewer.`);
    }
    if (decision === "REQUEST_CHANGES" && comment.length === 0) {
      throw new ValidationError("A comment explaining required adjustments is required.");
    }

    const firestore = createFirestoreClient(env);
    const property = await firestore.getDocument(`properties/${propertyId}`);
    if (!property) throw new NotFoundError("Property not found.");

    const now = Date.now();
    let patch: FirestoreDocument;
    if (decision === "APPROVE") {
      patch = {
        status: "APPROVED",
        isVerified: true,
        adminComment: comment || null,
        reviewedAt: now,
        updatedAt: now,
      };
    } else if (decision === "REQUEST_CHANGES") {
      patch = {
        status: "CHANGES_REQUESTED",
        isVerified: false,
        adminComment: comment,
        reviewedAt: now,
        updatedAt: now,
      };
    } else {
      patch = {
        status: "REJECTED",
        isVerified: false,
        adminComment: comment || null,
        rejectionReason: comment || null,
        reviewedAt: now,
        updatedAt: now,
      };
    }

    await firestore.patchDocument(`properties/${propertyId}`, patch);

    return jsonResponse(
      successEnvelope({
        id: propertyId,
        status: patch.status,
        isVerified: patch.isVerified,
        adminComment: comment || null,
        listingPaymentStatus: property.listingPaymentStatus ?? "UNPAID",
        listingFeePaidTotal: property.listingFeePaidTotal ?? 0,
      }),
    );
  } catch (error) {
    return errorResponse(error);
  }
}

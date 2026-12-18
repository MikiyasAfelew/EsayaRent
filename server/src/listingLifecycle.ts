import {
  ForbiddenError,
  NotFoundError,
  ValidationError,
  errorResponse,
  jsonResponse,
  successEnvelope,
} from "./errors";
import { createFirestoreClient } from "./firebase";
import {
  CURRENCY,
  computeCancellationRefund,
  type ListingLedgerType,
} from "./listingFees";
import type { AuthContext, Env, FirestoreDocument } from "./types";

const DOCUMENT_ID_PATTERN = /^[A-Za-z0-9_-]{1,128}$/;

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

function nonNegativeInt(value: unknown): number {
  return typeof value === "number" && Number.isFinite(value) && value >= 0
    ? Math.trunc(value)
    : 0;
}

function randomId(byteCount = 8): string {
  const bytes = crypto.getRandomValues(new Uint8Array(byteCount));
  return Array.from(bytes, (b) => b.toString(16).padStart(2, "0")).join("");
}

async function requireOwnedProperty(
  firestore: ReturnType<typeof createFirestoreClient>,
  propertyId: string,
  uid: string,
): Promise<FirestoreDocument> {
  const property = await firestore.getDocument(`properties/${propertyId}`);
  if (!property) throw new NotFoundError("Property not found.");
  if (property.ownerId !== uid) {
    throw new ForbiddenError("You do not own this property.");
  }
  return property;
}

/**
 * POST /listings/:propertyId/cancel — cancels an owner's listing and records
 * a refund for the remaining paid listing fee balance.
 */
export async function handleCancelListing(
  _request: Request,
  auth: AuthContext,
  env: Env,
  propertyIdParam: string,
): Promise<Response> {
  try {
    const propertyId = requireDocumentId(propertyIdParam, "propertyId");
    const firestore = createFirestoreClient(env);
    const property = await requireOwnedProperty(firestore, propertyId, auth.uid);

    if (property.status === "CANCELLED") {
      throw new ValidationError("This listing is already cancelled.");
    }

    const paidTotal = nonNegativeInt(property.listingFeePaidTotal);
    const refundAmount = computeCancellationRefund(paidTotal);
    const now = Date.now();
    const patches: Array<{ path: string; data: FirestoreDocument }> = [
      {
        path: `properties/${propertyId}`,
        data: {
          status: "CANCELLED",
          listingPaymentStatus: refundAmount > 0 ? "REFUNDED" : "UNPAID",
          listingFeePaidTotal: 0,
          cancelledAt: now,
          updatedAt: now,
        },
      },
    ];

    const refundTxRef = refundAmount > 0 ? `RC-${randomId(8)}` : null;
    if (refundTxRef) {
      patches.push({
        path: `listing_payments/${refundTxRef}`,
        data: {
          txRef: refundTxRef,
          propertyId,
          ownerId: auth.uid,
          type: "CANCELLATION_REFUND" satisfies ListingLedgerType,
          status: "REFUNDED",
          simulated: true,
          amount: refundAmount,
          currency: CURRENCY,
          createdAt: now,
          updatedAt: now,
        },
      });
    }

    await firestore.commitPatches(patches);
    return jsonResponse(
      successEnvelope({
        propertyId,
        status: "CANCELLED",
        refundTxRef,
        refundAmount,
        currency: CURRENCY,
      }),
    );
  } catch (error) {
    return errorResponse(error);
  }
}

/**
 * POST /listings/:propertyId/resubmit — owner resubmits a CHANGES_REQUESTED
 * listing after fixing admin's requested adjustments (no extra fee).
 */
export async function handleResubmitListing(
  _request: Request,
  auth: AuthContext,
  env: Env,
  propertyIdParam: string,
): Promise<Response> {
  try {
    const propertyId = requireDocumentId(propertyIdParam, "propertyId");
    const firestore = createFirestoreClient(env);
    const property = await requireOwnedProperty(firestore, propertyId, auth.uid);

    if (property.listingPaymentStatus !== "PAID") {
      throw new ValidationError("Pay the one-time listing fee before submitting for review.");
    }
    if (property.status !== "CHANGES_REQUESTED") {
      throw new ValidationError("Only listings with requested changes can be resubmitted.");
    }

    await firestore.patchDocument(
      `properties/${propertyId}`,
      { status: "PENDING_REVIEW", updatedAt: Date.now() },
      ["status", "updatedAt"],
    );

    return jsonResponse(
      successEnvelope({
        propertyId,
        status: "PENDING_REVIEW",
      }),
    );
  } catch (error) {
    return errorResponse(error);
  }
}

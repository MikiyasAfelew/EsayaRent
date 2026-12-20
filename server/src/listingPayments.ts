import {
  createHostedCheckout,
  createIdempotencyKey,
  createMerchantReference,
  getPaymentMismatchReason,
  verifyPayment,
} from "./chapa";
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
  MAX_PRICE_ETB,
  computeInitialListingFee,
  computePriceAdjustment,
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

function requirePositiveInt(value: unknown, field: string): number {
  if (
    typeof value !== "number" ||
    !Number.isFinite(value) ||
    !Number.isInteger(value) ||
    value <= 0 ||
    value > MAX_PRICE_ETB
  ) {
    throw new ValidationError(`${field} must be a positive whole number.`);
  }
  return value;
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

function httpsEnvUrl(value: unknown): string | undefined {
  return typeof value === "string" && /^https:\/\//i.test(value.trim())
    ? value.trim()
    : undefined;
}

function nonNegativeInt(value: unknown): number {
  return typeof value === "number" && Number.isFinite(value) && value >= 0
    ? Math.trunc(value)
    : 0;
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


export async function handleListingPaymentIntent(
  request: Request,
  auth: AuthContext,
  env: Env,
): Promise<Response> {
  try {
    const body = await readJsonObject(request);
    const propertyId = requireDocumentId(body.propertyId, "propertyId");
    const firestore = createFirestoreClient(env);
    const property = await requireOwnedProperty(firestore, propertyId, auth.uid);

    if (property.status === "CANCELLED") {
      throw new ValidationError("Cancelled listings cannot be published.");
    }
    if (property.listingPaymentStatus === "PAID") {
      throw new ValidationError("The listing fee has already been paid.");
    }

    const pricePerMonth = requirePositiveInt(property.pricePerMonth, "pricePerMonth");
    const fee = computeInitialListingFee(pricePerMonth);
    const txRef = createMerchantReference("RL");
    const now = Date.now();

    const ledgerEntry: FirestoreDocument = {
      txRef,
      propertyId,
      ownerId: auth.uid,
      type: "INITIAL" satisfies ListingLedgerType,
      status: "INITIATED",
      amount: fee.amountEtb,
      amountCents: fee.amountCents,
      currency: CURRENCY,
      previousPrice: 0,
      targetPrice: pricePerMonth,
      createdAt: now,
      updatedAt: now,
    };

    await firestore.commitPatches([
      { path: `listing_payments/${txRef}`, data: ledgerEntry },
      {
        path: `properties/${propertyId}`,
        data: {
          listingPaymentStatus: "INITIATED",
          listingFeeTxRef: txRef,
          updatedAt: now,
        },
      },
    ]);

    const checkout = await createHostedCheckout(env, {
      amountCents: fee.amountCents,
      currency: CURRENCY,
      merchantReference: txRef,
      idempotencyKey: createIdempotencyKey(`listing-${propertyId}-${txRef}`),
      customer: auth.email ? { email: auth.email } : undefined,
      returnUrl: httpsEnvUrl(env.CHAPA_RETURN_URL),
    });

    await firestore.patchDocument(
      `listing_payments/${txRef}`,
      {
        checkoutUrl: checkout.checkoutUrl,
        chapaReference: checkout.chapaReference ?? "",
        updatedAt: Date.now(),
      },
      ["checkoutUrl", "chapaReference", "updatedAt"],
    );

    return jsonResponse(
      successEnvelope({
        txRef,
        propertyId,
        checkoutUrl: checkout.checkoutUrl,
        amount: fee.amountEtb,
        currency: CURRENCY,
        type: "INITIAL",
      }),
    );
  } catch (error) {
    return errorResponse(error);
  }
}


export async function handleListingPriceAdjustment(
  request: Request,
  auth: AuthContext,
  env: Env,
  propertyIdParam: string,
): Promise<Response> {
  try {
    const propertyId = requireDocumentId(propertyIdParam, "propertyId");
    const body = await readJsonObject(request);
    const newPrice = requirePositiveInt(body.newPrice, "newPrice");

    const firestore = createFirestoreClient(env);
    const property = await requireOwnedProperty(firestore, propertyId, auth.uid);
    if (property.status === "CANCELLED") {
      throw new ValidationError("Cannot adjust price on a cancelled listing.");
    }

    const now = Date.now();
    if (property.listingPaymentStatus !== "PAID") {
      await firestore.patchDocument(
        `properties/${propertyId}`,
        { pricePerMonth: newPrice, updatedAt: now },
        ["pricePerMonth", "updatedAt"],
      );
      const preview = computeInitialListingFee(newPrice);
      return jsonResponse(
        successEnvelope({
          action: "UPDATED_UNPAID",
          propertyId,
          newPrice,
          feeDue: preview.amountEtb,
          currency: CURRENCY,
        }),
      );
    }

    const paidForPrice = nonNegativeInt(property.paidForPrice) || nonNegativeInt(property.pricePerMonth);
    const paidTotal = nonNegativeInt(property.listingFeePaidTotal);
    const plan = computePriceAdjustment(paidForPrice, newPrice, paidTotal);

    if (plan.direction === "NONE") {
      return jsonResponse(
        successEnvelope({
          action: "NO_CHANGE",
          propertyId,
          newPrice,
          currency: CURRENCY,
        }),
      );
    }

    if (plan.direction === "REFUND") {
      const txRef = createMerchantReference("RR");
      const newPaidTotal = Math.max(0, paidTotal - plan.amountEtb);
      await firestore.commitPatches([
        {
          path: `listing_payments/${txRef}`,
          data: {
            txRef,
            propertyId,
            ownerId: auth.uid,
            type: "PRICE_DECREASE_REFUND" satisfies ListingLedgerType,
            status: "REFUNDED",
            simulated: true,
            amount: plan.amountEtb,
            currency: CURRENCY,
            previousPrice: paidForPrice,
            targetPrice: newPrice,
            createdAt: now,
            updatedAt: now,
          },
        },
        {
          path: `properties/${propertyId}`,
          data: {
            pricePerMonth: newPrice,
            paidForPrice: newPrice,
            listingFeePaidTotal: newPaidTotal,
            updatedAt: now,
          },
        },
      ]);
      return jsonResponse(
        successEnvelope({
          action: "REFUNDED",
          txRef,
          propertyId,
          newPrice,
          refundAmount: plan.amountEtb,
          listingFeePaidTotal: newPaidTotal,
          currency: CURRENCY,
        }),
      );
    }

    // UPGRADE: charge only 3% of the added price via Chapa
    const txRef = createMerchantReference("RU");
    await firestore.patchDocument(`listing_payments/${txRef}`, {
      txRef,
      propertyId,
      ownerId: auth.uid,
      type: "PRICE_UPGRADE" satisfies ListingLedgerType,
      status: "INITIATED",
      amount: plan.amountEtb,
      amountCents: plan.amountCents,
      currency: CURRENCY,
      previousPrice: paidForPrice,
      targetPrice: newPrice,
      createdAt: now,
      updatedAt: now,
    });

    const checkout = await createHostedCheckout(env, {
      amountCents: plan.amountCents,
      currency: CURRENCY,
      merchantReference: txRef,
      idempotencyKey: createIdempotencyKey(`upgrade-${propertyId}-${txRef}`),
      customer: auth.email ? { email: auth.email } : undefined,
      returnUrl: httpsEnvUrl(env.CHAPA_RETURN_URL),
    });

    await firestore.patchDocument(
      `listing_payments/${txRef}`,
      {
        checkoutUrl: checkout.checkoutUrl,
        chapaReference: checkout.chapaReference ?? "",
        updatedAt: Date.now(),
      },
      ["checkoutUrl", "chapaReference", "updatedAt"],
    );

    return jsonResponse(
      successEnvelope({
        action: "PAYMENT_REQUIRED",
        txRef,
        propertyId,
        newPrice,
        checkoutUrl: checkout.checkoutUrl,
        amount: plan.amountEtb,
        currency: CURRENCY,
        type: "PRICE_UPGRADE",
      }),
    );
  } catch (error) {
    return errorResponse(error);
  }
}


export interface ListingPaymentState {
  txRef: string;
  propertyId: string;
  status: string;
  type?: string;
  amount: number;
  currency: string;
  rawStatus?: string;
  mismatchReason?: string;
}

/**
 * Re-verifies a listing fee with Chapa and applies the trusted Firestore patches.
 * Shared by the owner poll route and the Chapa webhook so both paths behave identically.
 */
export async function verifyAndApplyListingPayment(
  firestore: ReturnType<typeof createFirestoreClient>,
  env: Env,
  txRefParam: string,
  existingLedger?: FirestoreDocument | null,
): Promise<ListingPaymentState> {
  const txRef = requireDocumentId(txRefParam, "txRef");
  const ledger = existingLedger ?? await firestore.getDocument(`listing_payments/${txRef}`);
  if (!ledger) throw new NotFoundError("Listing payment not found.");

  const propertyId = requireDocumentId(ledger.propertyId, "propertyId");
  const amountEtb = nonNegativeInt(ledger.amount);
  const type = typeof ledger.type === "string" ? ledger.type : undefined;
  const base = { txRef, propertyId, type, amount: amountEtb, currency: CURRENCY };

  if (ledger.status === "PAID" || ledger.status === "REFUNDED") {
    return { ...base, status: ledger.status === "PAID" ? "PAID" : "REFUNDED" };
  }

  const chapaRef =
    typeof ledger.chapaReference === "string" && ledger.chapaReference.length > 0
      ? ledger.chapaReference
      : txRef;
  const verification = await verifyPayment(env, chapaRef);
  const amountCents = nonNegativeInt(ledger.amountCents) || amountEtb * 100;
  const mismatchReason = getPaymentMismatchReason(verification, {
    amountCents,
    currency: CURRENCY,
    merchantReference: verification.merchantReference ? txRef : undefined,
  });

  if (mismatchReason !== null) {
    console.warn("listing_payment_verify_mismatch", {
      txRef,
      chapaRef,
      mismatchReason,
      rawStatus: verification.status ?? "PENDING",
      expectedAmountCents: amountCents,
      actualAmount: verification.amount ?? null,
      serviceFee: verification.serviceFee ?? null,
      expectedCurrency: CURRENCY,
      actualCurrency: verification.currency ?? null,
      actualMerchantRef: verification.merchantReference ?? null,
    });
    return {
      ...base,
      status: "PENDING",
      rawStatus: verification.status ?? "PENDING",
      mismatchReason,
    };
  }

  const property = await firestore.getDocument(`properties/${propertyId}`);
  if (!property) throw new NotFoundError("Property not found.");
  const now = Date.now();
  const targetPrice = nonNegativeInt(ledger.targetPrice);
  const previousTotal = nonNegativeInt(property.listingFeePaidTotal);
  const isUpgrade = ledger.type === "PRICE_UPGRADE";

  const propertyPatch: FirestoreDocument = isUpgrade
    ? {
        pricePerMonth: targetPrice,
        paidForPrice: targetPrice,
        listingFeePaidTotal: previousTotal + amountEtb,
        updatedAt: now,
      }
    : {
        status: "PENDING_REVIEW",
        listingPaymentStatus: "PAID",
        paidForPrice: targetPrice || nonNegativeInt(property.pricePerMonth),
        listingFeePaidTotal: previousTotal + amountEtb,
        listingFeePaidAt: now,
        listingFeeTxRef: txRef,
        updatedAt: now,
      };

  await firestore.commitPatches([
    {
      path: `listing_payments/${txRef}`,
      data: { status: "PAID", verifiedAt: now, updatedAt: now },
    },
    { path: `properties/${propertyId}`, data: propertyPatch },
  ]);

  return { ...base, status: "PAID" };
}

export async function handleGetListingPayment(
  _request: Request,
  auth: AuthContext,
  env: Env,
  txRefParam: string,
): Promise<Response> {
  try {
    const txRef = requireDocumentId(txRefParam, "txRef");
    const firestore = createFirestoreClient(env);
    const ledger = await firestore.getDocument(`listing_payments/${txRef}`);
    if (!ledger) throw new NotFoundError("Listing payment not found.");
    if (ledger.ownerId !== auth.uid && !auth.admin) {
      throw new ForbiddenError("You are not authorized to view this payment.");
    }

    const state = await verifyAndApplyListingPayment(firestore, env, txRef, ledger);
    return jsonResponse(successEnvelope(state));
  } catch (error) {
    return errorResponse(error);
  }
}

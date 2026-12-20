export const LISTING_FEE_RATE = 0.03;
export const CHAPA_AMOUNT_MULTIPLIER = 100;
export const CURRENCY = "ETB";
export const MAX_PRICE_ETB = 100_000_000;

export type ListingPaymentStatus = "UNPAID" | "INITIATED" | "PAID" | "REFUNDED";

export type ListingLedgerType =
  | "INITIAL"
  | "PRICE_UPGRADE"
  | "PRICE_DECREASE_REFUND"
  | "CANCELLATION_REFUND";

export interface FeeAdjustmentPlan {
  direction: "NONE" | "UPGRADE" | "REFUND";
  priceDeltaEtb: number;
  amountEtb: number;
  amountCents: number;
}

export function computeInitialListingFee(pricePerMonth: number): {
  amountEtb: number;
  amountCents: number;
} {
  if (!Number.isFinite(pricePerMonth) || pricePerMonth <= 0 || pricePerMonth > MAX_PRICE_ETB) {
    throw new Error("A valid positive listing price is required.");
  }
  const amountEtb = Math.max(1, Math.ceil(pricePerMonth * LISTING_FEE_RATE));
  return {
    amountEtb,
    amountCents: amountEtb * CHAPA_AMOUNT_MULTIPLIER,
  };
}


export function computePriceAdjustment(
  paidForPrice: number,
  newPrice: number,
  listingFeePaidTotal: number,
): FeeAdjustmentPlan {
  if (!Number.isFinite(newPrice) || newPrice <= 0 || newPrice > MAX_PRICE_ETB) {
    throw new Error("A valid positive listing price is required.");
  }
  const safePaidPrice = Math.max(0, Math.trunc(paidForPrice));
  const safePaidTotal = Math.max(0, Math.trunc(listingFeePaidTotal));
  const diff = Math.trunc(newPrice) - safePaidPrice;

  if (diff === 0) {
    return { direction: "NONE", priceDeltaEtb: 0, amountEtb: 0, amountCents: 0 };
  }

  if (diff > 0) {
    const amountEtb = Math.max(1, Math.ceil(diff * LISTING_FEE_RATE));
    return {
      direction: "UPGRADE",
      priceDeltaEtb: diff,
      amountEtb,
      amountCents: amountEtb * CHAPA_AMOUNT_MULTIPLIER,
    };
  }

  const rawRefund = Math.floor(Math.abs(diff) * LISTING_FEE_RATE);
  const amountEtb = Math.min(rawRefund, safePaidTotal);
  return {
    direction: "REFUND",
    priceDeltaEtb: diff,
    amountEtb,
    amountCents: amountEtb * CHAPA_AMOUNT_MULTIPLIER,
  };
}

export function computeCancellationRefund(listingFeePaidTotal: number): number {
  if (!Number.isFinite(listingFeePaidTotal) || listingFeePaidTotal <= 0) return 0;
  return Math.trunc(listingFeePaidTotal);
}

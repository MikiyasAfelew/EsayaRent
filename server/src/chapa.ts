import {
  UpstreamError,
  ValidationError,
  WorkerError,
} from "./errors";
import type { Env } from "./types";

export const CHAPA_API_BASE = "https://api.chapa.global";

const MIN_AMOUNT_CENTS = 100;
const MAX_MERCHANT_REFERENCE_LENGTH = 20;
const MERCHANT_REFERENCE_PATTERN = /^[A-Za-z0-9_-]+$/;

interface ChapaEnvelope<T> {
  status?: string;
  message?: string;
  data?: T;
  error?: {
    code?: string;
    details?: unknown;
  };
}

export interface ChapaCustomer {
  firstName?: string;
  lastName?: string;
  email?: string;
  phoneNumber?: string;
}

export interface ChapaCustomization {
  title?: string;
  description?: string;
  logo?: string;
}

export interface CreateHostedCheckoutInput {
  amountCents: number;
  currency: string;
  merchantReference: string;
  idempotencyKey: string;
  customer?: ChapaCustomer;
  preferredPaymentMethods?: string[];
  callbackUrl?: string;
  returnUrl?: string;
  meta?: Record<string, string>;
  customization?: ChapaCustomization;
}

export interface ChapaCheckoutData {
  checkoutUrl: string;
  chapaReference?: string;
  createdAt?: string;
  expiresAt?: string;
}

export interface ChapaPaymentVerification {
  chapaReference?: string;
  merchantReference?: string;
  amount?: number;
  currency?: string;
  status?: string;
  paymentMethod?: string;
  processorReference?: string;
  serviceFee?: number;
  customer?: Record<string, unknown>;
  createdAt?: string;
  updatedAt?: string;
}

export interface ExpectedPayment {
  amountCents: number;
  currency: string;
  merchantReference?: string;
}

function requireChapaKey(env: Env): string {
  const key = typeof env.CHAPA_SECRET_KEY === "string" ? env.CHAPA_SECRET_KEY.trim() : "";
  if (!key) {
    throw new WorkerError("INTERNAL_ERROR", 500, "Chapa is not configured.");
  }
  return key;
}

function compact(input: Record<string, unknown>): Record<string, unknown> {
  return Object.fromEntries(
    Object.entries(input).filter(([, value]) => value !== undefined && value !== null),
  );
}

function assertAmount(amountCents: number): number {
  if (
    typeof amountCents !== "number" ||
    !Number.isFinite(amountCents) ||
    !Number.isInteger(amountCents) ||
    amountCents < MIN_AMOUNT_CENTS
  ) {
    throw new ValidationError(`Amount must be at least ${MIN_AMOUNT_CENTS} cents.`);
  }
  return amountCents;
}

function assertCurrency(currency: string): string {
  const value = typeof currency === "string" ? currency.trim().toUpperCase() : "";
  if (!/^[A-Z]{3}$/.test(value)) {
    throw new ValidationError("Currency must be a 3-letter code.");
  }
  return value;
}

function assertMerchantReference(reference: string): string {
  const value = typeof reference === "string" ? reference.trim() : "";
  if (
    value.length === 0 ||
    value.length > MAX_MERCHANT_REFERENCE_LENGTH ||
    !MERCHANT_REFERENCE_PATTERN.test(value)
  ) {
    throw new ValidationError("Invalid merchant reference.");
  }
  return value;
}

function assertIdempotencyKey(key: string): string {
  const value = typeof key === "string" ? key.trim() : "";
  if (!value || value.length > 255) {
    throw new ValidationError("Invalid idempotency key.");
  }
  return value;
}

function optionalString(value: unknown): string | undefined {
  return typeof value === "string" && value.length > 0 ? value : undefined;
}

function optionalNumber(value: unknown): number | undefined {
  if (typeof value === "number" && Number.isFinite(value)) return value;
  if (typeof value === "string" && value.trim() !== "") {
    const parsed = Number(value);
    if (Number.isFinite(parsed)) return parsed;
  }
  return undefined;
}

function asRecord(value: unknown): Record<string, unknown> | undefined {
  if (typeof value !== "object" || value === null || Array.isArray(value)) return undefined;
  return value as Record<string, unknown>;
}

function chapaHttpError(status: number): UpstreamError | ValidationError {
  if (status === 400) return new ValidationError("Invalid payment request.");
  if (status === 401 || status === 403) {
    return new UpstreamError("Payment provider rejected the server credential.");
  }
  if (status === 409) {
    return new UpstreamError("That payment reference was already used.");
  }
  if (status === 404) return new UpstreamError("Payment provider resource not found.");
  return new UpstreamError("Payment provider request failed.");
}

async function readEnvelope<T>(response: Response): Promise<ChapaEnvelope<T>> {
  let parsed: unknown;
  try {
    parsed = await response.json();
  } catch {
    throw new UpstreamError("Payment provider returned an invalid response.");
  }
  const envelope = asRecord(parsed);
  if (!envelope) {
    throw new UpstreamError("Payment provider returned an invalid response.");
  }
  return envelope as ChapaEnvelope<T>;
}

function assertSuccessfulEnvelope<T>(envelope: ChapaEnvelope<T>): void {
  if (envelope.status && envelope.status.toLowerCase() !== "success") {
    throw new UpstreamError("Payment provider rejected the request.");
  }
}

function referenceFromCheckoutUrl(checkoutUrl: string): string | undefined {
  try {
    const segments = new URL(checkoutUrl).pathname.split("/").filter(Boolean);
    return segments.length > 0 ? segments[segments.length - 1] : undefined;
  } catch {
    return undefined;
  }
}

function buildCustomer(customer?: ChapaCustomer): Record<string, unknown> | undefined {
  if (!customer) return undefined;
  return compact({
    first_name: customer.firstName,
    last_name: customer.lastName,
    email: customer.email,
    phone_number: customer.phoneNumber,
  });
}

/** Creates a Chapa hosted checkout. The secret key never leaves the Worker. */
export async function createHostedCheckout(
  env: Env,
  input: CreateHostedCheckoutInput,
): Promise<ChapaCheckoutData> {
  const key = requireChapaKey(env);
  const amountCents = assertAmount(input.amountCents);
  const currency = assertCurrency(input.currency);
  const merchantReference = assertMerchantReference(input.merchantReference);
  const idempotencyKey = assertIdempotencyKey(input.idempotencyKey);

  const body = compact({
    amount: amountCents,
    currency,
    merchant_reference: merchantReference,
    preferred_payment_methods: input.preferredPaymentMethods,
    customer: buildCustomer(input.customer),
    callback_url: input.callbackUrl,
    return_url: input.returnUrl,
    meta: input.meta,
    customization: input.customization
      ? compact({
          title: input.customization.title,
          description: input.customization.description,
          logo: input.customization.logo,
        })
      : undefined,
  });

  let response: Response;
  try {
    response = await fetch(`${CHAPA_API_BASE}/v2/payments/hosted`, {
      method: "POST",
      headers: {
        authorization: `Bearer ${key}`,
        "content-type": "application/json",
        accept: "application/json",
        "idempotency-key": idempotencyKey,
      },
      body: JSON.stringify(body),
    });
  } catch {
    throw new UpstreamError("Unable to reach the payment provider.");
  }

  const envelope = await readEnvelope<Record<string, unknown>>(response);
  if (!response.ok) throw chapaHttpError(response.status);
  assertSuccessfulEnvelope(envelope);

  const data = asRecord(envelope.data);
  const checkoutUrl = optionalString(data?.checkout_url ?? data?.checkoutUrl);
  if (!checkoutUrl) {
    throw new UpstreamError("Payment provider returned no checkout URL.");
  }

  return {
    checkoutUrl,
    chapaReference: referenceFromCheckoutUrl(checkoutUrl),
    createdAt: optionalString(data?.created_at ?? data?.createdAt),
    expiresAt: optionalString(data?.expires_at ?? data?.expiresAt),
  };
}

/** Verifies payment state server-side. Never trust the redirect alone. */
export async function verifyPayment(
  env: Env,
  paymentReference: string,
): Promise<ChapaPaymentVerification> {
  const key = requireChapaKey(env);
  const reference = typeof paymentReference === "string" ? paymentReference.trim() : "";
  if (!reference) {
    throw new ValidationError("Payment reference is required.");
  }

  let response: Response;
  try {
    response = await fetch(
      `${CHAPA_API_BASE}/v2/payments/${encodeURIComponent(reference)}/verify`,
      {
        method: "GET",
        headers: {
          authorization: `Bearer ${key}`,
          accept: "application/json",
        },
      },
    );
  } catch {
    throw new UpstreamError("Unable to reach the payment provider.");
  }

  const envelope = await readEnvelope<Record<string, unknown>>(response);
  if (!response.ok) throw chapaHttpError(response.status);
  assertSuccessfulEnvelope(envelope);

  const data = asRecord(envelope.data);
  if (!data) {
    throw new UpstreamError("Payment provider returned no verification data.");
  }

  return {
    chapaReference: optionalString(data.chapa_reference ?? data.chapaReference),
    merchantReference: optionalString(data.merchant_reference ?? data.merchantReference),
    amount: optionalNumber(data.amount),
    currency: optionalString(data.currency),
    status: optionalString(data.status),
    paymentMethod: optionalString(data.payment_method ?? data.paymentMethod),
    processorReference: optionalString(data.processor_reference ?? data.processorReference),
    serviceFee: optionalNumber(data.service_fee ?? data.serviceFee),
    customer: asRecord(data.customer),
    createdAt: optionalString(data.created_at ?? data.createdAt),
    updatedAt: optionalString(data.updated_at ?? data.updatedAt),
  };
}

export type PaymentMismatchReason =
  | "STATUS_NOT_SUCCESS"
  | "AMOUNT_MISMATCH"
  | "CURRENCY_MISMATCH"
  | "REFERENCE_MISMATCH";

/**
 * Returns the exact verification failure reason, or null if the payment is valid.
 * Accepts either the exact expected subtotal or expected subtotal + Chapa serviceFee.
 */
export function getPaymentMismatchReason(
  verification: ChapaPaymentVerification,
  expected: ExpectedPayment,
): PaymentMismatchReason | null {
  if ((verification.status ?? "").toUpperCase() !== "SUCCESS") {
    return "STATUS_NOT_SUCCESS";
  }
  const hasFee =
    typeof verification.serviceFee === "number" &&
    Number.isFinite(verification.serviceFee) &&
    verification.serviceFee >= 0;
  const amountMatches =
    verification.amount === expected.amountCents ||
    (hasFee && verification.amount === expected.amountCents + verification.serviceFee!);
  if (!amountMatches) {
    return "AMOUNT_MISMATCH";
  }
  if ((verification.currency ?? "").toUpperCase() !== expected.currency.toUpperCase()) {
    return "CURRENCY_MISMATCH";
  }
  if (
    expected.merchantReference &&
    verification.merchantReference !== expected.merchantReference
  ) {
    return "REFERENCE_MISMATCH";
  }
  return null;
}

/** Fulfillment rule: verified success plus matching amount, currency, and reference. */
export function isSuccessfulPayment(
  verification: ChapaPaymentVerification,
  expected: ExpectedPayment,
): boolean {
  return getPaymentMismatchReason(verification, expected) === null;
}

function randomHex(byteCount: number): string {
  const bytes = crypto.getRandomValues(new Uint8Array(byteCount));
  return Array.from(bytes, (byte) => byte.toString(16).padStart(2, "0")).join("");
}

export function createIdempotencyKey(prefix = "renteasy"): string {
  const safePrefix = /^[A-Za-z0-9_-]+$/.test(prefix) ? prefix : "renteasy";
  return `${safePrefix}-${randomHex(16)}`;
}

export function createMerchantReference(prefix = "RE"): string {
  const safePrefix = /^[A-Za-z0-9_-]+$/.test(prefix) ? prefix.slice(0, 4) : "RE";
  const timestamp = Date.now().toString(36).toUpperCase();
  const reference = `${safePrefix}${timestamp}${randomHex(3).toUpperCase()}`;
  return reference.slice(0, MAX_MERCHANT_REFERENCE_LENGTH);
}

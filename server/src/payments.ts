import {
  createHostedCheckout,
  createIdempotencyKey,
  createMerchantReference,
  isSuccessfulPayment,
  verifyPayment,
} from "./chapa";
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

/**
 * Worker-owned payment flow. The Android client only receives references and a
 * checkout URL. It can never write booking, payment, or property state itself.
 *
 * Currency/unit contract:
 * - Internally and on the wire to Android, `amount` is a whole ETB amount.
 * - Chapa API v2 expects integer cents, so we convert only at that boundary.
 */

interface PaymentIntentData {
  txRef: string;
  checkoutUrl: string;
  bookingId: string;
  amount: number;
  currency: string;
}

interface PaymentStatusData {
  txRef: string;
  bookingId: string;
  amount: number;
  currency: string;
  status: string;
  method?: string;
  /** Epoch milliseconds as a decimal string; Android parses it with toLongOrNull(). */
  verifiedAt?: string;
  rawStatus?: string;
}

const DAY_MS = 86_400_000;
const MAX_RENTAL_DAYS = 365;
const MAX_PRICE_ETB = 100_000_000;
const CURRENCY = "ETB";
const CHAPA_AMOUNT_MULTIPLIER = 100;

const DATE_PATTERN = /^(\d{4})-(\d{2})-(\d{2})$/;
const DOCUMENT_ID_PATTERN = /^[A-Za-z0-9_-]{1,128}$/;
const BLOCKED_PROPERTY_STATUSES = new Set(["REJECTED", "RENTED", "RESERVED"]);

function requirePlainObject(value: unknown, field = "body"): Record<string, unknown> {
  if (typeof value !== "object" || value === null || Array.isArray(value)) {
    throw new ValidationError(`The request ${field} must be a JSON object.`);
  }
  return value as Record<string, unknown>;
}

async function readJsonObject(request: Request): Promise<Record<string, unknown>> {
  let parsed: unknown;
  try {
    parsed = await request.json();
  } catch {
    throw new ValidationError("The request body must be valid JSON.");
  }
  return requirePlainObject(parsed);
}

function requireString(value: unknown, field: string): string {
  if (typeof value !== "string" || value.trim().length === 0) {
    throw new ValidationError(`${field} is required.`);
  }
  return value.trim();
}

function requireDocumentId(value: unknown, field: string): string {
  const id = requireString(value, field);
  if (!DOCUMENT_ID_PATTERN.test(id)) {
    throw new ValidationError(`${field} contains invalid characters.`);
  }
  return id;
}

function optionalString(value: unknown): string | undefined {
  return typeof value === "string" && value.trim().length > 0 ? value.trim() : undefined;
}

function safeUid(uid: string): string {
  if (!uid || uid.includes("/") || uid.includes("..") || uid.includes("?") || uid.includes("#")) {
    throw new WorkerError("UNAUTHORIZED", 401, "Invalid account identifier.");
  }
  return uid;
}

/** Accepts only real UTC calendar dates in yyyy-MM-dd form. */
function parseUtcDate(value: string, field: string): number {
  const match = DATE_PATTERN.exec(value);
  if (!match) {
    throw new ValidationError(`${field} must be a UTC date in yyyy-MM-dd format.`);
  }
  const year = Number.parseInt(match[1] ?? "", 10);
  const month = Number.parseInt(match[2] ?? "", 10);
  const day = Number.parseInt(match[3] ?? "", 10);
  const millis = Date.UTC(year, month - 1, day);
  const roundTrip = new Date(millis);
  if (
    roundTrip.getUTCFullYear() !== year ||
    roundTrip.getUTCMonth() !== month - 1 ||
    roundTrip.getUTCDate() !== day
  ) {
    throw new ValidationError(`${field} is not a valid calendar date.`);
  }
  return millis;
}

function requirePositiveInteger(value: unknown, field: string): number {
  if (
    typeof value !== "number" ||
    !Number.isFinite(value) ||
    !Number.isInteger(value) ||
    value <= 0
  ) {
    throw new ValidationError(`${field} must be a positive whole number.`);
  }
  return value;
}

function randomId(byteCount: number): string {
  const bytes = crypto.getRandomValues(new Uint8Array(byteCount));
  return Array.from(bytes, (byte) => byte.toString(16).padStart(2, "0")).join("");
}

/** Mirrors the Android estimateCheckoutTotal(): whole months, rounded up from days. */
function computeRentalAmount(
  startMs: number,
  endMs: number,
  pricePerMonth: number,
): { days: number; months: number; amountEtb: number } {
  const days = Math.round((endMs - startMs) / DAY_MS);
  if (days <= 0) {
    throw new ValidationError("The check-out date must be after the check-in date.");
  }
  if (days > MAX_RENTAL_DAYS) {
    throw new ValidationError(`Bookings longer than ${MAX_RENTAL_DAYS} days are not supported.`);
  }
  const months = Math.ceil(days / 30);
  const amountEtb = pricePerMonth * months;
  if (!Number.isSafeInteger(amountEtb) || amountEtb <= 0 || amountEtb > MAX_PRICE_ETB) {
    throw new ValidationError("The calculated rental amount is invalid.");
  }
  return { days, months, amountEtb };
}

function httpsEnvUrl(value: unknown): string | undefined {
  const url = optionalString(value);
  return url && /^https:\/\//i.test(url) ? url : undefined;
}

function firstImage(document: FirestoreDocument): string {
  const images = document.images;
  if (!Array.isArray(images)) return "";
  const first = images.find((item): item is string => typeof item === "string" && item.length > 0);
  return first ?? "";
}

function chapaStatusToPaymentStatus(raw: string): string {
  const status = raw.trim().toUpperCase();
  if (["FAILED", "ERROR", "DECLINED", "REJECTED"].includes(status)) return "FAILED";
  if (["CANCELLED", "CANCELED", "ABORTED"].includes(status)) return "CANCELLED";
  if (["TIMED_OUT", "TIMEOUT", "EXPIRED"].includes(status)) return "TIMED_OUT";
  return "PENDING";
}

function toPaymentData(
  txRef: string,
  bookingId: string,
  amountEtb: number,
  status: string,
  payment?: FirestoreDocument | null,
  rawStatus?: string,
): PaymentStatusData {
  const verifiedAt = payment?.verifiedAt;
  return {
    txRef,
    bookingId,
    amount: amountEtb,
    currency: CURRENCY,
    status,
    method: optionalString(payment?.method),
    verifiedAt: typeof verifiedAt === "number" ? String(verifiedAt) : undefined,
    rawStatus: optionalString(rawStatus),
  };
}

/** POST /payments/intent — validates server-side, writes the booking, then opens Chapa checkout. */
export async function handlePaymentIntent(
  request: Request,
  auth: AuthContext,
  env: Env,
): Promise<Response> {
  try {
    const body = await readJsonObject(request);
    const propertyId = requireDocumentId(body.propertyId, "propertyId");
    const startMs = parseUtcDate(requireString(body.startDate, "startDate"), "startDate");
    const endMs = parseUtcDate(requireString(body.endDate, "endDate"), "endDate");
    const uid = safeUid(auth.uid);

    const firestore = createFirestoreClient(env);
    const property = await firestore.getDocument(`properties/${propertyId}`);
    if (!property) {
      throw new NotFoundError("Property not found.");
    }

    const propertyStatus = typeof property.status === "string" ? property.status.toUpperCase() : "";
    if (BLOCKED_PROPERTY_STATUSES.has(propertyStatus)) {
      throw new ValidationError("This property is not available for booking.");
    }
    const ownerId = typeof property.ownerId === "string" ? property.ownerId : "";
    if (ownerId === uid) {
      throw new ForbiddenError("You cannot book your own property.");
    }

    const pricePerMonth = requirePositiveInteger(property.pricePerMonth, "pricePerMonth");
    const { days, months, amountEtb } = computeRentalAmount(startMs, endMs, pricePerMonth);
    const amountCents = amountEtb * CHAPA_AMOUNT_MULTIPLIER;
    if (!Number.isSafeInteger(amountCents)) {
      throw new ValidationError("The calculated payment amount is invalid.");
    }

    const bookingId = randomId(16);
    const txRef = createMerchantReference("RE");
    const now = Date.now();

    const booking: FirestoreDocument = {
      propertyId,
      propertyTitle: typeof property.title === "string" ? property.title : "",
      propertyImageUrl: firstImage(property),
      userId: uid,
      ownerId,
      startDate: startMs,
      endDate: endMs,
      numberOfDays: days,
      numberOfMonths: months,
      totalPrice: amountEtb,
      amountCents,
      currency: CURRENCY,
      status: "PENDING",
      paymentStatus: "INITIATED",
      txRef,
      createdAt: now,
      updatedAt: now,
    };

    // Atomically write the pending booking and txRef mapping before calling Chapa
    // so the app-killed flow always has a consistent record.
    await firestore.commitPatches([
      { path: `bookings/${bookingId}`, data: booking },
      {
        path: `paymentRefs/${txRef}`,
        data: {
          bookingId,
          userId: uid,
          createdAt: now,
        },
      },
    ]);

    let checkoutUrl: string;
    try {
      const checkout = await createHostedCheckout(env, {
        amountCents,
        currency: CURRENCY,
        merchantReference: txRef,
        idempotencyKey: createIdempotencyKey(`booking-${bookingId}`),
        customer: auth.email ? { email: auth.email } : undefined,
        returnUrl: httpsEnvUrl(env.CHAPA_RETURN_URL),
      });
      checkoutUrl = checkout.checkoutUrl;
      await firestore.patchDocument(
        `bookings/${bookingId}`,
        {
          checkoutUrl,
          chapaReference: checkout.chapaReference ?? "",
          updatedAt: Date.now(),
        },
        ["checkoutUrl", "chapaReference", "updatedAt"],
      );
    } catch (error) {
      // Never leave an unreachable "initiated" booking reserved forever.
      try {
        await firestore.patchDocument(
          `bookings/${bookingId}`,
          { paymentStatus: "FAILED", status: "CANCELLED", updatedAt: Date.now() },
          ["paymentStatus", "status", "updatedAt"],
        );
      } catch {
        // Keep the original Chapa/Firestore error as the client-visible cause.
      }
      throw error;
    }

    const data: PaymentIntentData = {
      txRef,
      checkoutUrl,
      bookingId,
      amount: amountEtb,
      currency: CURRENCY,
    };
    return jsonResponse(successEnvelope(data));
  } catch (error) {
    return errorResponse(error);
  }
}

async function verifyAndApplyPayment(
  firestore: ReturnType<typeof createFirestoreClient>,
  env: Env,
  txRef: string,
  bookingId: string,
  booking: FirestoreDocument,
): Promise<PaymentStatusData> {
  const amountEtb = requirePositiveInteger(booking.totalPrice, "totalPrice");
  const amountCents =
    typeof booking.amountCents === "number" && Number.isFinite(booking.amountCents)
      ? booking.amountCents
      : amountEtb * CHAPA_AMOUNT_MULTIPLIER;

  const existingPayment = await firestore.getDocument(`payments/${txRef}`);
  if (existingPayment?.status === "SUCCESS" || booking.paymentStatus === "SUCCESS") {
    return toPaymentData(
      txRef,
      bookingId,
      amountEtb,
      "SUCCESS",
      existingPayment ?? booking,
      optionalString(existingPayment?.chapaStatus ?? booking.chapaStatus),
    );
  }

  const chapaReference =
    typeof booking.chapaReference === "string" && booking.chapaReference.length > 0
      ? booking.chapaReference
      : txRef;
  const verification = await verifyPayment(env, chapaReference);
  const verified = isSuccessfulPayment(verification, {
    amountCents,
    currency: CURRENCY,
    // Some Chapa responses omit merchant_reference; the txRef -> booking
    // mapping above already binds this verification to the correct booking.
    merchantReference: verification.merchantReference ? txRef : undefined,
  });

  const verifiedAt = Date.now();
  const rawStatus = verification.status ?? "UNKNOWN";

  if (verified) {
    const payment: FirestoreDocument = {
      txRef,
      bookingId,
      propertyId: typeof booking.propertyId === "string" ? booking.propertyId : "",
      userId: typeof booking.userId === "string" ? booking.userId : "",
      ownerId: typeof booking.ownerId === "string" ? booking.ownerId : "",
      amount: amountEtb,
      currency: CURRENCY,
      status: "SUCCESS",
      chapaReference: verification.chapaReference ?? chapaReference,
      method: verification.paymentMethod ?? "",
      verifiedAt,
      createdAt: verifiedAt,
    };
    const patches: Array<{ path: string; data: FirestoreDocument }> = [];
    if (!existingPayment) {
      patches.push({ path: `payments/${txRef}`, data: payment });
    }
    patches.push({
      path: `bookings/${bookingId}`,
      data: {
        status: "CONFIRMED",
        paymentStatus: "SUCCESS",
        chapaStatus: rawStatus,
        verifiedAt,
        updatedAt: verifiedAt,
      },
    });
    const propertyId = typeof booking.propertyId === "string" ? booking.propertyId : "";
    if (propertyId) {
      patches.push({ path: `properties/${propertyId}`, data: { status: "RENTED" } });
    }
    await firestore.commitPatches(patches);
    return toPaymentData(txRef, bookingId, amountEtb, "SUCCESS", payment, rawStatus);
  }

  // Fail closed if Chapa claims success but amount/currency/reference did not match.
  if (rawStatus.trim().toUpperCase() === "SUCCESS") {
    throw new ValidationError("Payment verification did not match the booking.");
  }

  const status = chapaStatusToPaymentStatus(rawStatus);
  if (status !== "PENDING") {
    await firestore.patchDocument(
      `bookings/${bookingId}`,
      {
        status: "CANCELLED",
        paymentStatus: status,
        chapaStatus: rawStatus,
        updatedAt: verifiedAt,
      },
      ["status", "paymentStatus", "chapaStatus", "updatedAt"],
    );
  }
  return toPaymentData(
    txRef,
    bookingId,
    amountEtb,
    status,
    { method: verification.paymentMethod ?? "" },
    rawStatus,
  );
}

async function hmacSha256Hex(secret: string, message: string): Promise<string> {
  const encoder = new TextEncoder();
  const key = await crypto.subtle.importKey(
    "raw",
    encoder.encode(secret),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const signature = await crypto.subtle.sign("HMAC", key, encoder.encode(message));
  return Array.from(new Uint8Array(signature))
    .map((byte) => byte.toString(16).padStart(2, "0"))
    .join("");
}

function timingSafeEqualHex(actual: string, expected: string): boolean {
  const a = actual.trim().toLowerCase();
  const b = expected.trim().toLowerCase();
  if (!/^[0-9a-f]+$/.test(a) || a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i += 1) {
    diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return diff === 0;
}

async function verifyChapaWebhookSignature(
  request: Request,
  rawBody: string,
  env: Env,
): Promise<boolean> {
  const payloadSignature = request.headers.get("x-chapa-signature");
  const secretSignature = request.headers.get("chapa-signature");
  const webhookSecret =
    typeof env.CHAPA_WEBHOOK_SECRET === "string" ? env.CHAPA_WEBHOOK_SECRET.trim() : "";
  const secretKey = typeof env.CHAPA_SECRET_KEY === "string" ? env.CHAPA_SECRET_KEY.trim() : "";

  if (webhookSecret && payloadSignature) {
    const expected = await hmacSha256Hex(webhookSecret, rawBody);
    if (timingSafeEqualHex(payloadSignature, expected)) return true;
  }

  if (secretSignature) {
    if (webhookSecret) {
      const expected = await hmacSha256Hex(webhookSecret, webhookSecret);
      if (timingSafeEqualHex(secretSignature, expected)) return true;
    }
    if (secretKey) {
      const expected = await hmacSha256Hex(secretKey, secretKey);
      if (timingSafeEqualHex(secretSignature, expected)) return true;
    }
  }
  return false;
}

function webhookStringField(
  record: Record<string, unknown> | null,
  ...keys: string[]
): string | null {
  if (!record) return null;
  for (const key of keys) {
    const value = record[key];
    if (typeof value === "string" && value.trim().length > 0) return value.trim();
  }
  return null;
}

function extractWebhookTxRef(payload: Record<string, unknown>): string | null {
  const nested = asRecord(payload.data);
  return (
    webhookStringField(
      payload,
      "tx_ref",
      "txRef",
      "merchant_reference",
      "merchantReference",
    ) ??
    webhookStringField(
      nested,
      "tx_ref",
      "txRef",
      "merchant_reference",
      "merchantReference",
    )
  );
}

function asRecord(value: unknown): Record<string, unknown> | null {
  return typeof value === "object" && value !== null && !Array.isArray(value)
    ? (value as Record<string, unknown>)
    : null;
}

/**
 * POST /webhooks/chapa — public route authenticated by Chapa's HMAC signature.
 * Re-queries Chapa verification before changing any booking state and is idempotent.
 */
export async function handleChapaWebhook(request: Request, env: Env): Promise<Response> {
  try {
    const rawBody = await request.text();
    const signatureValid = await verifyChapaWebhookSignature(request, rawBody, env);
    if (!signatureValid) {
      throw new ValidationError("Invalid webhook signature.");
    }

    let parsed: unknown;
    try {
      parsed = JSON.parse(rawBody);
    } catch {
      throw new ValidationError("Invalid webhook payload.");
    }
    const payload = asRecord(parsed);
    if (!payload) throw new ValidationError("Invalid webhook payload.");

    const event = webhookStringField(payload, "event", "type");
    if (event && event.toLowerCase().startsWith("payout")) {
      return jsonResponse(successEnvelope({ status: "IGNORED" }));
    }

    const txRefRaw = extractWebhookTxRef(payload);
    if (!txRefRaw) throw new ValidationError("Webhook payload has no transaction reference.");
    const txRef = requireDocumentId(txRefRaw, "tx_ref");

    const firestore = createFirestoreClient(env);
    const mapping = await firestore.getDocument(`paymentRefs/${txRef}`);
    if (!mapping) {
      throw new NotFoundError("Payment reference not found.");
    }
    const bookingId = requireDocumentId(mapping.bookingId, "bookingId");
    const booking = await firestore.getDocument(`bookings/${bookingId}`);
    if (!booking) {
      throw new NotFoundError("Booking not found.");
    }
    const storedTxRef = typeof booking.txRef === "string" ? booking.txRef : txRef;
    if (storedTxRef !== txRef) {
      throw new ValidationError("Payment reference does not match this booking.");
    }

    const data = await verifyAndApplyPayment(firestore, env, txRef, bookingId, booking);
    return jsonResponse(successEnvelope(data));
  } catch (error) {
    return errorResponse(error);
  }
}

/**
 * GET /payments/{txRef} — re-verifies with Chapa on each poll. This remains the
 * source of truth after an app restart, alongside POST /webhooks/chapa.
 */
export async function handleGetPayment(
  _request: Request,
  auth: AuthContext,
  env: Env,
  txRefParam: string,
): Promise<Response> {
  try {
    const txRef = requireDocumentId(txRefParam, "txRef");
    const uid = safeUid(auth.uid);
    const firestore = createFirestoreClient(env);

    const mapping = await firestore.getDocument(`paymentRefs/${txRef}`);
    if (!mapping) {
      throw new NotFoundError("Payment reference not found.");
    }
    const bookingId = requireDocumentId(mapping.bookingId, "bookingId");
    const booking = await firestore.getDocument(`bookings/${bookingId}`);
    if (!booking) {
      throw new NotFoundError("Booking not found.");
    }
    if (booking.userId !== uid && booking.ownerId !== uid && !auth.admin) {
      throw new ForbiddenError("You are not a participant in this payment.");
    }

    const storedTxRef = typeof booking.txRef === "string" ? booking.txRef : txRef;
    if (storedTxRef !== txRef) {
      throw new ValidationError("Payment reference does not match this booking.");
    }

    const data = await verifyAndApplyPayment(firestore, env, txRef, bookingId, booking);
    return jsonResponse(successEnvelope(data));
  } catch (error) {
    return errorResponse(error);
  }
}

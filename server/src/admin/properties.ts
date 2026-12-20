import {
  NotFoundError,
  ValidationError,
  errorResponse,
  jsonResponse,
  successEnvelope,
} from "../errors";
import { createFirestoreClient } from "../firebase";
import {
  ADMIN_LIST_LIMIT,
  numberField,
  parseDecisionBody,
  parseListStatus,
  randomAuditId,
  readJsonObject,
  requireAdmin,
  safeImageValue,
  stringField,
  toAuditRecord,
} from "./common";
import type {
  AdminPropertyDecisionData,
  AdminPropertyListItem,
  AdminPropertiesData,
  AuthContext,
  Env,
  FirestoreDocument,
} from "../types";

const PROPERTY_STATUS_FILTERS = new Set([
  "DRAFT",
  "PENDING",
  "PENDING_REVIEW",
  "CHANGES_REQUESTED",
  "APPROVED",
  "REJECTED",
  "CANCELLED",
  "AVAILABLE",
  "RESERVED",
  "RENTED",
  "ACTIVE",
  "BOOKED",
]);
const ACTIVE_STATUSES = new Set(["APPROVED", "AVAILABLE"]);
const BOOKED_STATUSES = new Set(["RESERVED", "RENTED"]);
const PROPERTY_ID_PATTERN = /^[A-Za-z0-9_-]{1,128}$/;

function requirePropertyIdParam(id: string): string {
  const value = typeof id === "string" ? id.trim() : "";
  if (!PROPERTY_ID_PATTERN.test(value)) {
    throw new ValidationError("Invalid property id.");
  }
  return value;
}

export async function handleAdminProperties(
  auth: AuthContext,
  env: Env,
  request: Request,
): Promise<Response> {
  try {
    requireAdmin(auth);
    const statusFilter = parseListStatus(request, PROPERTY_STATUS_FILTERS, "PENDING_REVIEW");
    const firestore = createFirestoreClient(env);
    const isGroupFilter = statusFilter === "ACTIVE" || statusFilter === "BOOKED";
    const rawRows = await firestore.queryCollection("properties", {
      whereEquals: statusFilter && !isGroupFilter ? { field: "status", value: statusFilter } : undefined,
      limit: ADMIN_LIST_LIMIT,
    });
    const rows = isGroupFilter
      ? rawRows.filter(({ data }) => {
          const st = stringField(data, "status").toUpperCase();
          return statusFilter === "ACTIVE" ? ACTIVE_STATUSES.has(st) : BOOKED_STATUSES.has(st);
        })
      : rawRows;

    const properties: AdminPropertyListItem[] = rows
      .map(({ id, data }) => {
        const rawImages = Array.isArray(data.images) ? data.images : [];
        const images = rawImages
          .map((value) => safeImageValue(value))
          .filter((value): value is string => typeof value === "string")
          .slice(0, 4);
        const item: AdminPropertyListItem = {
          id,
          title: stringField(data, "title"),
          location: stringField(data, "location"),
          district: stringField(data, "district"),
          pricePerMonth: numberField(data, "pricePerMonth"),
          currency: stringField(data, "currency") || "ETB",
          category: stringField(data, "category") || "HOUSE",
          bedrooms: numberField(data, "bedrooms"),
          bathrooms: numberField(data, "bathrooms"),
          areaM2: numberField(data, "areaM2"),
          description: stringField(data, "description"),
          ownerId: stringField(data, "ownerId"),
          ownerName: stringField(data, "ownerName"),
          status: stringField(data, "status"),
          isVerified: data.isVerified === true,
          createdAt: numberField(data, "createdAt"),
          images,
        };
        const rejectionReason = stringField(data, "rejectionReason");
        if (rejectionReason) item.rejectionReason = rejectionReason;
        item.listingPaymentStatus = stringField(data, "listingPaymentStatus") || "UNPAID";
        item.listingFeePaidTotal = numberField(data, "listingFeePaidTotal");
        const listingFeeTxRef = stringField(data, "listingFeeTxRef");
        if (listingFeeTxRef) item.listingFeeTxRef = listingFeeTxRef;
        const listingFeePaidAt = numberField(data, "listingFeePaidAt");
        if (listingFeePaidAt > 0) item.listingFeePaidAt = listingFeePaidAt;
        const paidForPrice = numberField(data, "paidForPrice");
        if (paidForPrice > 0) item.paidForPrice = paidForPrice;
        const adminComment = stringField(data, "adminComment");
        if (adminComment) item.adminComment = adminComment;
        return item;
      })
      .sort((a, b) => a.createdAt - b.createdAt);

    const data: AdminPropertiesData = { properties };
    return jsonResponse(successEnvelope(data));
  } catch (error) {
    return errorResponse(error);
  }
}

export async function handleAdminPropertyDecision(
  auth: AuthContext,
  env: Env,
  idParam: string,
  request: Request,
): Promise<Response> {
  try {
    requireAdmin(auth);
    const id = requirePropertyIdParam(idParam);
    const { decision, reason } = parseDecisionBody(await readJsonObject(request));
    const firestore = createFirestoreClient(env);
    const property = await firestore.getDocument(`properties/${id}`);
    if (!property) throw new NotFoundError("Property not found.");
    const currentStatus = stringField(property, "status");
    if (currentStatus !== "PENDING" && currentStatus !== "PENDING_REVIEW") {
      throw new ValidationError("This listing is not awaiting review.");
    }

    const approved = decision === "APPROVE";
    const status = approved ? "APPROVED" : "REJECTED";
    const isVerified = approved;
    const reviewedAt = Date.now();

    const propertyUpdate: FirestoreDocument = {
      status,
      isVerified,
      reviewedAt,
      reviewedBy: auth.uid,
    };
    if (!approved && reason) propertyUpdate.rejectionReason = reason;

    await firestore.commitPatches([
      { path: `properties/${id}`, data: propertyUpdate },
      {
        path: `admin_audit_logs/${randomAuditId()}`,
        data: toAuditRecord({
          action: approved ? "PROPERTY_APPROVED" : "PROPERTY_REJECTED",
          adminId: auth.uid,
          targetType: "property",
          targetId: id,
          reason,
          createdAt: new Date(reviewedAt).toISOString(),
        }),
      },
    ]);

    const data: AdminPropertyDecisionData = {
      id,
      status,
      isVerified,
      ...(reason ? { reason } : {}),
    };
    return jsonResponse(successEnvelope(data));
  } catch (error) {
    return errorResponse(error);
  }
}

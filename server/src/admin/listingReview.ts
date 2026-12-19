import {
  NotFoundError,
  ValidationError,
  errorResponse,
  jsonResponse,
  successEnvelope,
} from "../errors";
import { enqueueNotification, sendFcmNotification } from "../fcm";
import { createFirestoreClient } from "../firebase";
import { randomAuditId, readJsonObject, requireAdmin, stringField, toAuditRecord } from "./common";
import type { AuthContext, Env, FirestoreDocument } from "../types";

const DOCUMENT_ID_PATTERN = /^[A-Za-z0-9_-]{1,128}$/;
const MAX_COMMENT_LENGTH = 1000;
const REVIEWABLE_STATUSES = new Set(["PENDING", "PENDING_REVIEW", "CHANGES_REQUESTED"]);


export async function handleAdminPropertyReview(
  request: Request,
  auth: AuthContext,
  env: Env,
  propertyIdParam: string,
): Promise<Response> {
  try {
    requireAdmin(auth);

    const propertyId = propertyIdParam.trim();
    if (!DOCUMENT_ID_PATTERN.test(propertyId)) {
      throw new ValidationError("Invalid property id.");
    }

    const body = await readJsonObject(request);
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

    const currentStatus = stringField(property, "status").toUpperCase();
    if (currentStatus === "CANCELLED") {
      throw new ValidationError("Cancelled listings cannot be reviewed.");
    }
    if (!REVIEWABLE_STATUSES.has(currentStatus)) {
      throw new ValidationError("This listing is not awaiting review.");
    }

    const now = Date.now();
    let patch: FirestoreDocument;
    let auditAction: string;
    if (decision === "APPROVE") {
      auditAction = "PROPERTY_APPROVED";
      patch = {
        status: "APPROVED",
        isVerified: true,
        adminComment: comment || null,
        reviewedAt: now,
        reviewedBy: auth.uid,
        updatedAt: now,
      };
    } else if (decision === "REQUEST_CHANGES") {
      auditAction = "PROPERTY_CHANGES_REQUESTED";
      patch = {
        status: "CHANGES_REQUESTED",
        isVerified: false,
        adminComment: comment,
        reviewedAt: now,
        reviewedBy: auth.uid,
        updatedAt: now,
      };
    } else {
      auditAction = "PROPERTY_REJECTED";
      patch = {
        status: "REJECTED",
        isVerified: false,
        adminComment: comment || null,
        rejectionReason: comment || null,
        reviewedAt: now,
        reviewedBy: auth.uid,
        updatedAt: now,
      };
    }

    const ownerId = stringField(property, "ownerId");
    const propertyTitle = stringField(property, "title") || "your listing";
    const subjectMap: Record<string, string> = {
      APPROVE: `Listing approved: ${propertyTitle}`,
      REQUEST_CHANGES: `Changes requested: ${propertyTitle}`,
      REJECT: `Listing rejected: ${propertyTitle}`,
    };
    const bodyMap: Record<string, string> = {
      APPROVE: comment || `Your listing "${propertyTitle}" has been approved and is now live for renters.`,
      REQUEST_CHANGES: comment,
      REJECT: comment || `Your listing "${propertyTitle}" was not approved.`,
    };
    const patches: Array<{ path: string; data: FirestoreDocument }> = [
      { path: `properties/${propertyId}`, data: patch },
      {
        path: `admin_audit_logs/${randomAuditId()}`,
        data: toAuditRecord({
          action: auditAction,
          adminId: auth.uid,
          targetType: "property",
          targetId: propertyId,
          reason: comment || undefined,
          createdAt: new Date(now).toISOString(),
        }),
      },
    ];
    if (ownerId) {
      const messageId = randomAuditId();
      patches.push({
        path: `admin_messages/${messageId}`,
        data: {
          userId: ownerId,
          userName: stringField(property, "ownerName") || "Owner",
          userEmail: "",
          subject: subjectMap[decision] ?? `Listing update: ${propertyTitle}`,
          message: bodyMap[decision] ?? comment,
          fromName: "RentEasy",
          createdAt: now,
          read: false,
          sentBy: auth.uid,
        },
      });
    }
    await firestore.commitPatches(patches);

    if (ownerId) {
      const notifPayload = {
        userId: ownerId,
        eventType: "LISTING_REVIEW" as const,
        title: `RentEasy: ${subjectMap[decision] ?? propertyTitle}`,
        body: bodyMap[decision] ?? comment,
        data: { propertyId, decision, sender: "RentEasy" },
      };
      try {
        const pushResult = await sendFcmNotification(env, notifPayload);
        if (pushResult.sent === 0) {
          await enqueueNotification(env, notifPayload);
        }
      } catch {
        try {
          await enqueueNotification(env, notifPayload);
        } catch {
          // Review and in-app message are already persisted.
        }
      }
    }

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

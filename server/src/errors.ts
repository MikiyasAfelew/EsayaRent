import type { ApiEnvelope, ApiError, ApiErrorCode, RequestMeta } from "./types";

/** Base error for anything safe to return to an Android client. */
export class WorkerError extends Error {
  readonly code: ApiErrorCode;
  readonly status: number;
  readonly publicMessage: string;

  constructor(
    code: ApiErrorCode,
    status: number,
    publicMessage: string,
    internalMessage: string = publicMessage,
  ) {
    super(internalMessage);
    this.name = new.target.name;
    this.code = code;
    this.status = status;
    this.publicMessage = publicMessage;
    Object.setPrototypeOf(this, new.target.prototype);
  }
}

export class UnauthorizedError extends WorkerError {
  constructor(message = "A valid Firebase ID token is required.") {
    super("UNAUTHORIZED", 401, message);
  }
}

export class ForbiddenError extends WorkerError {
  constructor(message = "You are not allowed to perform this action.") {
    super("FORBIDDEN", 403, message);
  }
}

export class ValidationError extends WorkerError {
  constructor(message = "The request is invalid.") {
    super("VALIDATION_ERROR", 400, message);
  }
}

export class NotFoundError extends WorkerError {
  constructor(message = "The requested resource was not found.") {
    super("NOT_FOUND", 404, message);
  }
}

export class UploadLimitError extends WorkerError {
  constructor(message = "The file exceeds the allowed upload size.") {
    super("UPLOAD_LIMIT_EXCEEDED", 413, message);
  }
}

export class StorageUnavailableError extends WorkerError {
  constructor(message = "Media storage is temporarily unavailable.") {
    super("STORAGE_UNAVAILABLE", 502, message);
  }
}

export class UpstreamError extends WorkerError {
  constructor(message = "An upstream service request failed.") {
    super("UPSTREAM_ERROR", 502, message);
  }
}

/** Converts any thrown value into a client-safe API error. */
export function toApiError(error: unknown): ApiError {
  if (error instanceof WorkerError) {
    return { code: error.code, message: error.publicMessage };
  }
  return {
    code: "INTERNAL_ERROR",
    message: "Unexpected server error.",
  };
}

export function successEnvelope<T>(data: T): ApiEnvelope<T> {
  return { ok: true, data, error: null };
}

export function failureEnvelope(error: ApiError): ApiEnvelope<null> {
  return { ok: false, data: null, error };
}

export function jsonResponse<T>(
  body: ApiEnvelope<T>,
  status = 200,
  requestId?: string,
): Response {
  const headers: Record<string, string> = {
    "content-type": "application/json; charset=utf-8",
    "cache-control": "no-store",
  };
  if (requestId) headers["x-request-id"] = requestId;
  return new Response(JSON.stringify(body), { status, headers });
}

/** Use in route-level try/catch blocks. Never logs tokens or request bodies. */
export function errorResponse(error: unknown, meta?: Partial<RequestMeta>): Response {
  const apiError = toApiError(error);
  const status = error instanceof WorkerError ? error.status : 500;
  return jsonResponse(failureEnvelope(apiError), status, meta?.requestId);
}

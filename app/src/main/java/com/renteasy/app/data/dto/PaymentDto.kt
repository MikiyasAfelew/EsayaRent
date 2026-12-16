package com.renteasy.app.data.dto

import com.google.gson.annotations.SerializedName

/** Stable Worker envelope: `{ ok, data?, error? }`. */
data class ApiEnvelope<T>(
    val ok: Boolean = false,
    val data: T? = null,
    val error: ApiError? = null
)

data class ApiError(
    val code: String? = null,
    val message: String? = null
)

data class ErrorEnvelope(
    val error: ApiError? = null
)

data class PaymentIntentRequest(
    val propertyId: String,
    /** ISO-8601 calendar date (`yyyy-MM-dd`, UTC). */
    val startDate: String,
    /** ISO-8601 calendar date (`yyyy-MM-dd`, UTC). */
    val endDate: String
)

data class PaymentIntentDto(
    @SerializedName(value = "txRef", alternate = ["tx_ref"])
    val txRef: String? = null,
    @SerializedName(value = "checkoutUrl", alternate = ["checkout_url"])
    val checkoutUrl: String? = null,
    @SerializedName(value = "bookingId", alternate = ["booking_id"])
    val bookingId: String? = null,
    val amount: Double? = null,
    val currency: String? = null
)

data class PaymentDto(
    @SerializedName(value = "txRef", alternate = ["tx_ref"])
    val txRef: String? = null,
    @SerializedName(value = "bookingId", alternate = ["booking_id"])
    val bookingId: String? = null,
    val amount: Double? = null,
    val currency: String? = null,
    val status: String? = null,
    val method: String? = null,
    @SerializedName(value = "verifiedAt", alternate = ["verified_at"])
    val verifiedAt: String? = null,
    @SerializedName(value = "rawStatus", alternate = ["raw_status"])
    val rawStatus: String? = null
)

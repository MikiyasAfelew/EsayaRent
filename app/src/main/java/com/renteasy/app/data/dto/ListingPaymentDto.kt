package com.renteasy.app.data.dto

/** Request body for `POST /listings/payment/intent`. */
data class ListingPaymentIntentRequest(
    val propertyId: String
)

/** Request body for `POST /listings/{propertyId}/price-adjustment`. */
data class PriceAdjustmentRequest(
    val newPrice: Int
)

/** Request body for `POST /bookings/request` (free renter viewing/booking request). */
data class FreeBookingRequest(
    val propertyId: String,
    val startDate: Long? = null,
    val endDate: Long? = null
)

data class ListingPaymentIntentDto(
    val txRef: String? = null,
    val propertyId: String? = null,
    val checkoutUrl: String? = null,
    val amount: Int? = null,
    val currency: String? = null,
    val type: String? = null
)

data class ListingPaymentStatusDto(
    val txRef: String? = null,
    val propertyId: String? = null,
    val status: String? = null,
    val type: String? = null,
    val amount: Int? = null,
    val currency: String? = null,
    val rawStatus: String? = null
)

data class PriceAdjustmentDto(
    val action: String? = null,
    val txRef: String? = null,
    val propertyId: String? = null,
    val newPrice: Int? = null,
    val checkoutUrl: String? = null,
    val amount: Int? = null,
    val refundAmount: Int? = null,
    val feeDue: Int? = null,
    val listingFeePaidTotal: Int? = null,
    val currency: String? = null,
    val type: String? = null
)

data class CancelListingDto(
    val propertyId: String? = null,
    val status: String? = null,
    val refundTxRef: String? = null,
    val refundAmount: Int? = null,
    val currency: String? = null
)

data class ResubmitListingDto(
    val propertyId: String? = null,
    val status: String? = null
)

data class FreeBookingResponseDto(
    val bookingId: String? = null,
    val propertyId: String? = null,
    val status: String? = null,
    val paymentStatus: String? = null
)

package com.renteasy.app.domain.model

enum class BookingStatus {
    PENDING,    // waiting for payment
    CONFIRMED,  // payment done
    COMPLETED,  // stay finished
    CANCELLED   // cancelled
}

enum class PaymentStatus {
    UNPAID, INITIATED, PENDING, SUCCESS, FAILED, CANCELLED, TIMED_OUT;

    companion object {
        /**
         * Unknown or malformed server statuses map to [PENDING], never [SUCCESS].
         * Only the Worker can report a payment as paid.
         */
        fun fromServer(raw: String?): PaymentStatus = when (raw?.trim()?.uppercase()) {
            "UNPAID" -> UNPAID
            "INITIATED" -> INITIATED
            "PENDING", "PROCESSING" -> PENDING
            "SUCCESS", "PAID", "COMPLETED", "VERIFIED" -> SUCCESS
            "FAILED", "ERROR" -> FAILED
            "CANCELLED", "CANCELED", "ABORTED" -> CANCELLED
            "TIMED_OUT", "TIMEOUT", "EXPIRED" -> TIMED_OUT
            else -> PENDING
        }
    }
}

data class Booking(
    val id: String,
    val propertyId: String,
    val propertyTitle: String,
    val propertyImageUrl: String,
    val userId: String,
    val ownerId: String,
    val startDate: Long,
    val endDate: Long,
    val totalPrice: Int,
    val status: BookingStatus = BookingStatus.PENDING,
    val paymentStatus: PaymentStatus = PaymentStatus.UNPAID,
    val createdAt: Long = System.currentTimeMillis()
)

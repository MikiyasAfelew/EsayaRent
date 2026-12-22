package com.renteasy.app.data.dto

import com.renteasy.app.domain.model.Booking
import com.renteasy.app.domain.model.BookingStatus
import com.renteasy.app.domain.model.PaymentStatus

data class BookingDto(
    val id: String = "",
    val propertyId: String = "",
    val propertyTitle: String = "",
    val propertyImageUrl: String = "",
    val userId: String = "",
    val ownerId: String = "",
    val startDate: Long = 0L,
    val endDate: Long = 0L,
    val totalPrice: Int = 0,
    val status: String = "PENDING",
    val paymentStatus: String = "UNPAID",
    val createdAt: Long = 0L
) {
    /** Worker-created bookings are never written from the client; this DTO is read-only. */
    fun toDomain(): Booking = Booking(
        id = id,
        propertyId = propertyId,
        propertyTitle = propertyTitle,
        propertyImageUrl = propertyImageUrl,
        userId = userId,
        ownerId = ownerId,
        startDate = startDate,
        endDate = endDate,
        totalPrice = totalPrice,
        status = try { BookingStatus.valueOf(status) } catch (e: Exception) { BookingStatus.PENDING },
        paymentStatus = PaymentStatus.fromServer(paymentStatus),
        createdAt = createdAt
    )
}

/** Client request for a trusted booking status transition. */
data class UpdateBookingStatusRequest(val status: String)

/** Worker response for a booking status transition. */
data class BookingStatusData(
    val id: String? = null,
    val status: String? = null,
    val updatedAt: String? = null
)

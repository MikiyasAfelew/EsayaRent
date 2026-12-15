package com.renteasy.app.data.dto

import com.renteasy.app.domain.model.PaymentStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class BookingDtoTest {

    @Test
    fun `booking dto maps worker payment statuses safely`() {
        assertEquals(PaymentStatus.SUCCESS, BookingDto(paymentStatus = "PAID").toDomain().paymentStatus)
        assertEquals(PaymentStatus.SUCCESS, BookingDto(paymentStatus = "SUCCESS").toDomain().paymentStatus)
        assertEquals(PaymentStatus.FAILED, BookingDto(paymentStatus = "FAILED").toDomain().paymentStatus)
        assertEquals(PaymentStatus.PENDING, BookingDto(paymentStatus = "SOMETHING_NEW").toDomain().paymentStatus)
        assertEquals(PaymentStatus.UNPAID, BookingDto(paymentStatus = "UNPAID").toDomain().paymentStatus)
    }
}

package com.renteasy.app.data.api

import com.renteasy.app.data.dto.ApiEnvelope
import com.renteasy.app.data.dto.BookingStatusData
import com.renteasy.app.data.dto.UpdateBookingStatusRequest
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path

/** Trusted Worker endpoint for booking status transitions. */
interface BookingStatusApi {

    @POST("bookings/{id}/status")
    suspend fun updateStatus(
        @Header("Authorization") authorization: String,
        @Path("id") bookingId: String,
        @Body request: UpdateBookingStatusRequest
    ): ApiEnvelope<BookingStatusData>
}

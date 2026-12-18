package com.renteasy.app.data.api

import com.renteasy.app.data.dto.ApiEnvelope
import com.renteasy.app.data.dto.CancelListingDto
import com.renteasy.app.data.dto.FreeBookingRequest
import com.renteasy.app.data.dto.FreeBookingResponseDto
import com.renteasy.app.data.dto.ListingPaymentIntentDto
import com.renteasy.app.data.dto.ListingPaymentIntentRequest
import com.renteasy.app.data.dto.ListingPaymentStatusDto
import com.renteasy.app.data.dto.PriceAdjustmentDto
import com.renteasy.app.data.dto.PriceAdjustmentRequest
import com.renteasy.app.data.dto.ResubmitListingDto
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path

/** Worker endpoints for the one-time 3% owner listing fee, adjustments, refunds, and free bookings. */
interface ListingPaymentApi {

    @POST("listings/payment/intent")
    suspend fun createListingPaymentIntent(
        @Header("Authorization") authorization: String,
        @Body request: ListingPaymentIntentRequest
    ): ApiEnvelope<ListingPaymentIntentDto>

    @GET("listings/payment/{txRef}")
    suspend fun getListingPaymentStatus(
        @Header("Authorization") authorization: String,
        @Path("txRef") txRef: String
    ): ApiEnvelope<ListingPaymentStatusDto>

    @POST("listings/{propertyId}/price-adjustment")
    suspend fun adjustListingPrice(
        @Header("Authorization") authorization: String,
        @Path("propertyId") propertyId: String,
        @Body request: PriceAdjustmentRequest
    ): ApiEnvelope<PriceAdjustmentDto>

    @POST("listings/{propertyId}/cancel")
    suspend fun cancelListing(
        @Header("Authorization") authorization: String,
        @Path("propertyId") propertyId: String
    ): ApiEnvelope<CancelListingDto>

    @POST("listings/{propertyId}/resubmit")
    suspend fun resubmitListing(
        @Header("Authorization") authorization: String,
        @Path("propertyId") propertyId: String
    ): ApiEnvelope<ResubmitListingDto>

    @POST("bookings/request")
    suspend fun createFreeBookingRequest(
        @Header("Authorization") authorization: String,
        @Body request: FreeBookingRequest
    ): ApiEnvelope<FreeBookingResponseDto>
}

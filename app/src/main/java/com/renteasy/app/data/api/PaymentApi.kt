package com.renteasy.app.data.api

import com.renteasy.app.data.dto.ApiEnvelope
import com.renteasy.app.data.dto.PaymentDto
import com.renteasy.app.data.dto.PaymentIntentDto
import com.renteasy.app.data.dto.PaymentIntentRequest
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path

/** Worker payment endpoints. Every response uses the stable `ApiEnvelope` shape. */
interface PaymentApi {

    @POST("payments/intent")
    suspend fun createIntent(
        @Header("Authorization") authorization: String,
        @Body request: PaymentIntentRequest
    ): ApiEnvelope<PaymentIntentDto>

    @GET("payments/{txRef}")
    suspend fun getPayment(
        @Header("Authorization") authorization: String,
        @Path("txRef") txRef: String
    ): ApiEnvelope<PaymentDto>
}

package com.renteasy.app.data.api

import com.renteasy.app.data.dto.ApiEnvelope
import com.renteasy.app.data.dto.ReviewDto
import com.renteasy.app.data.dto.SubmitReviewRequest
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST

/** Trusted Worker review endpoints. Responses use the stable `ApiEnvelope` shape. */
interface ReviewApi {

    @POST("reviews")
    suspend fun submitReview(
        @Header("Authorization") authorization: String,
        @Body request: SubmitReviewRequest
    ): ApiEnvelope<ReviewDto>
}

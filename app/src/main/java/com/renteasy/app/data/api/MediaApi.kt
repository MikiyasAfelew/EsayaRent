package com.renteasy.app.data.api

import com.renteasy.app.data.dto.ApiEnvelope
import com.renteasy.app.data.dto.MediaFinalizeDto
import com.renteasy.app.data.dto.MediaFinalizeRequest
import com.renteasy.app.data.dto.MediaUploadUrlRequest
import com.renteasy.app.data.dto.SignedUploadDto
import com.renteasy.app.data.dto.VerificationFinalizeDto
import com.renteasy.app.data.dto.VerificationFinalizeRequest
import com.renteasy.app.data.dto.VerificationUploadUrlRequest
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST

/** Worker endpoints that issue signed Supabase Storage upload URLs and finalize uploads. */
interface MediaApi {

    @POST("media/upload-url")
    suspend fun createMediaUploadUrl(
        @Header("Authorization") authorization: String,
        @Body request: MediaUploadUrlRequest
    ): ApiEnvelope<SignedUploadDto>

    @POST("media/finalize")
    suspend fun finalizeMedia(
        @Header("Authorization") authorization: String,
        @Body request: MediaFinalizeRequest
    ): ApiEnvelope<MediaFinalizeDto>

    @POST("verifications/upload-url")
    suspend fun createVerificationUploadUrl(
        @Header("Authorization") authorization: String,
        @Body request: VerificationUploadUrlRequest
    ): ApiEnvelope<SignedUploadDto>

    @POST("verifications/finalize")
    suspend fun finalizeVerification(
        @Header("Authorization") authorization: String,
        @Body request: VerificationFinalizeRequest
    ): ApiEnvelope<VerificationFinalizeDto>
}

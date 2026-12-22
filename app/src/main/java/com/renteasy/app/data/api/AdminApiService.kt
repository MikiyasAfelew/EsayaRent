package com.renteasy.app.data.api

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path

data class AdminDecisionRequest(
    val status: String,
    val reason: String?
)

interface AdminApiService {
    @POST("admin/verifications/{uid}/decision")
    suspend fun decideVerification(
        @Header("Authorization") authorization: String,
        @Path("uid") uid: String,
        @Body request: AdminDecisionRequest
    ): Response<Unit>

    @POST("admin/properties/{id}/decision")
    suspend fun decideProperty(
        @Header("Authorization") authorization: String,
        @Path("id") id: String,
        @Body request: AdminDecisionRequest
    ): Response<Unit>
}

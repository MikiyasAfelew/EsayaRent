package com.renteasy.app.data.api

import com.renteasy.app.data.dto.ApiEnvelope
import com.renteasy.app.data.dto.MyMessagesData
import retrofit2.http.GET
import retrofit2.http.Header

interface MessagesApi {
    @GET("my/messages")
    suspend fun getMyMessages(
        @Header("Authorization") authorization: String
    ): ApiEnvelope<MyMessagesData>
}

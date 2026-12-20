package com.renteasy.app.data.repository

import com.renteasy.app.data.api.MessagesApi
import com.renteasy.app.data.dto.AdminMessageDto
import com.renteasy.app.data.network.IdTokenProvider
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WorkerMessagesRepository @Inject constructor(
    private val api: MessagesApi,
    private val tokenProvider: IdTokenProvider
) {
    suspend fun getMyMessages(): Result<List<AdminMessageDto>> = runCatching {
        val token = tokenProvider.idToken()?.takeIf { it.isNotBlank() }
            ?: throw Exception("Please sign in to view messages.")
        val response = api.getMyMessages("Bearer $token")
        if (!response.ok) {
            throw Exception(response.error?.message ?: "Could not load messages.")
        }
        response.data?.messages ?: emptyList()
    }
}

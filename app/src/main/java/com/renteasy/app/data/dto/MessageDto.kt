package com.renteasy.app.data.dto

data class AdminMessageDto(
    val id: String? = null,
    val userId: String? = null,
    val userName: String? = null,
    val userEmail: String? = null,
    val subject: String? = null,
    val message: String? = null,
    val fromName: String? = null,
    val createdAt: Long? = null,
    val read: Boolean? = null
)

data class MyMessagesData(
    val messages: List<AdminMessageDto> = emptyList()
)

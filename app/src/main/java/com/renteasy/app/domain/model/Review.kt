package com.renteasy.app.domain.model

data class Review(
    val id: String,
    val bookingId: String,
    val propertyId: String,
    val userId: String,
    val userName: String = "Verified Renter",
    val userAvatarUrl: String? = null,
    val rating: Int, // 1-5
    val comment: String,
    val createdAt: Long = System.currentTimeMillis(),
    /**
     * Reviews are only written by the trusted Worker after it verifies that the booking is
     * completed and belongs to the reviewer. Public review documents therefore carry a
     * verified-stay badge.
     */
    val isVerified: Boolean = true
)

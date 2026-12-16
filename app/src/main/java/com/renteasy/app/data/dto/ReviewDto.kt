package com.renteasy.app.data.dto

import com.google.firebase.Timestamp
import com.google.gson.annotations.SerializedName
import com.renteasy.app.domain.model.Review
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class SubmitReviewRequest(
    val propertyId: String,
    val bookingId: String,
    /** 1-5 */
    val rating: Int,
    val comment: String
)

/**
 * Worker review payload. The stable contract wraps the created review under `data.review`, but
 * older/leaner responses may return the review fields directly; both shapes are accepted.
 */
data class ReviewDto(
    val id: String? = null,
    @SerializedName(value = "bookingId", alternate = ["booking_id"])
    val bookingId: String? = null,
    @SerializedName(value = "propertyId", alternate = ["property_id"])
    val propertyId: String? = null,
    @SerializedName(value = "userId", alternate = ["user_id"])
    val userId: String? = null,
    @SerializedName(value = "userName", alternate = ["user_name", "renterName", "renter_name"])
    val userName: String? = null,
    @SerializedName(value = "userAvatarUrl", alternate = ["user_avatar_url"])
    val userAvatarUrl: String? = null,
    val rating: Int? = null,
    val comment: String? = null,
    @SerializedName(value = "createdAt", alternate = ["created_at"])
    val createdAt: Any? = null,
    @SerializedName(value = "verified", alternate = ["isVerified", "is_verified"])
    val verified: Boolean? = null,
    /** Some Worker responses wrap the created review under `data.review`. */
    val review: ReviewDto? = null,
    @SerializedName(value = "averageRating", alternate = ["average_rating"])
    val averageRating: Any? = null,
    @SerializedName(value = "reviewCount", alternate = ["review_count"])
    val reviewCount: Int? = null
) {
    /**
     * Maps a successful Worker response only when it contains the persisted created review.
     * Aggregate-only or incomplete payloads return null so the caller reports INVALID_RESPONSE
     * instead of marking a booking reviewed without a stored review.
     */
    fun toCreatedReview(request: SubmitReviewRequest): Review? {
        val source = review ?: this
        val id = source.id?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val bookingId = source.bookingId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val propertyId = source.propertyId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val mappedRating = source.rating ?: return null
        if (mappedRating !in 1..5) return null
        if (bookingId != request.bookingId ||
            propertyId != request.propertyId ||
            mappedRating != request.rating
        ) {
            return null
        }

        return Review(
            id = id,
            bookingId = bookingId,
            propertyId = propertyId,
            userId = source.userId?.trim().orEmpty(),
            userName = source.userName?.trim()?.takeIf { it.isNotEmpty() } ?: "Verified Renter",
            userAvatarUrl = source.userAvatarUrl?.trim()?.takeIf { it.isNotEmpty() },
            rating = mappedRating,
            comment = source.comment?.trim().orEmpty(),
            createdAt = parseReviewTimestamp(source.createdAt) ?: System.currentTimeMillis(),
            isVerified = source.verified ?: true
        )
    }
}

/**
 * Maps one public `properties/{propertyId}/reviews/{reviewId}` document. Malformed reviews are
 * skipped instead of crashing the listing.
 */
internal fun mapReviewDocument(
    documentId: String,
    propertyId: String,
    data: Map<String, Any?>
): Review? {
    val rating = (data["rating"] as? Number)?.toInt() ?: return null
    if (rating !in 1..5) return null

    val bookingId = (data["bookingId"] as? String)?.trim().orEmpty()
    val resolvedPropertyId = (data["propertyId"] as? String)
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?: propertyId
    val userName = (data["userName"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
        ?: (data["renterName"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
        ?: "Verified Renter"
    val verified = (data["verified"] ?: data["isVerified"]) as? Boolean ?: true

    return Review(
        id = documentId,
        bookingId = bookingId,
        propertyId = resolvedPropertyId,
        userId = (data["userId"] as? String)?.trim().orEmpty(),
        userName = userName,
        userAvatarUrl = (data["userAvatarUrl"] as? String)?.trim()?.takeIf { it.isNotEmpty() },
        rating = rating,
        comment = (data["comment"] as? String)?.trim().orEmpty(),
        createdAt = parseReviewTimestamp(data["createdAt"]) ?: 0L,
        isVerified = verified
    )
}

/**
 * Accepts Firestore timestamps, epoch millis, the REST `{seconds,nanoseconds}` shape and ISO
 * strings. Returns null for unknown values so callers can fall back safely.
 */
internal fun parseReviewTimestamp(value: Any?): Long? = when (value) {
    null -> null
    is Number -> value.toLong()
    is Timestamp -> value.seconds * 1_000L + value.nanoseconds / 1_000_000L
    is Date -> value.time
    is String -> {
        val trimmed = value.trim()
        trimmed.toLongOrNull() ?: parseIsoTimestamp(trimmed)
    }
    is Map<*, *> -> {
        val seconds = (value["seconds"] as? Number)?.toLong()
        val nanos = (value["nanoseconds"] as? Number)?.toLong() ?: 0L
        seconds?.let { it * 1_000L + nanos / 1_000_000L }
    }
    else -> null
}

private val ISO_FORMATS = listOf(
    "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
    "yyyy-MM-dd'T'HH:mm:ssXXX",
    "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
    "yyyy-MM-dd'T'HH:mm:ss'Z'"
)

private fun parseIsoTimestamp(raw: String): Long? {
    if (raw.isEmpty()) return null
    for (pattern in ISO_FORMATS) {
        val parsed = runCatching {
            SimpleDateFormat(pattern, Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
                isLenient = false
            }.parse(raw)
        }.getOrNull()
        if (parsed != null) return parsed.time
    }
    return null
}

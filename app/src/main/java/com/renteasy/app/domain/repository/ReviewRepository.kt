package com.renteasy.app.domain.repository

import com.renteasy.app.domain.model.Review
import kotlinx.coroutines.flow.Flow

const val DUPLICATE_REVIEW_MESSAGE = "You've already submitted a review for this stay."

/**
 * Result of a review call. [Failure.retryable] is true only for transient conditions
 * (network loss, timeout, 5xx). Duplicate and eligibility failures are final.
 */
sealed class ReviewResult<out T> {
    data class Success<T>(val value: T) : ReviewResult<T>()
    data class Failure(
        val code: String,
        val message: String,
        val retryable: Boolean = false,
        val httpStatus: Int? = null
    ) : ReviewResult<Nothing>()
}

/** Server-maintained aggregate stored on the property document. */
data class RatingSummary(
    val averageRating: Float = 0f,
    val reviewCount: Int = 0
) {
    val hasReviews: Boolean get() = reviewCount > 0

    companion object {
        /** Defensive mapping for Firestore/Worker values; never trusts out-of-range numbers. */
        fun fromServer(average: Any?, count: Any?): RatingSummary {
            val mappedAverage = (average as? Number)
                ?.toFloat()
                ?.takeIf { it.isFinite() }
                ?.coerceIn(0f, 5f)
                ?: 0f
            val mappedCount = (count as? Number)?.toInt()?.coerceAtLeast(0) ?: 0
            return RatingSummary(averageRating = mappedAverage, reviewCount = mappedCount)
        }

        /** Fallback used only while the server aggregate is unavailable. */
        fun fromReviews(reviews: List<Review>): RatingSummary {
            if (reviews.isEmpty()) return RatingSummary()
            val average = reviews.sumOf { it.rating }.toFloat() / reviews.size
            return RatingSummary(averageRating = average, reviewCount = reviews.size)
        }
    }
}

/**
 * Verified renter reviews. Submission is a trusted Worker write; reviews and aggregates are
 * read from Firestore so the UI updates in real time.
 */
interface ReviewRepository {
    suspend fun submitReview(
        propertyId: String,
        bookingId: String,
        rating: Int,
        comment: String
    ): ReviewResult<Review>

    fun observeReviews(propertyId: String): Flow<List<Review>>

    suspend fun getAverageRating(propertyId: String): ReviewResult<RatingSummary>
}

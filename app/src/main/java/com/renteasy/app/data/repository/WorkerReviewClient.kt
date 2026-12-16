package com.renteasy.app.data.repository

import com.google.gson.Gson
import com.google.gson.JsonParseException
import com.google.gson.stream.MalformedJsonException
import com.renteasy.app.data.api.ReviewApi
import com.renteasy.app.data.dto.ApiError
import com.renteasy.app.data.dto.ErrorEnvelope
import com.renteasy.app.data.dto.SubmitReviewRequest
import com.renteasy.app.data.network.IdTokenProvider
import com.renteasy.app.domain.model.Review
import com.renteasy.app.domain.repository.DUPLICATE_REVIEW_MESSAGE
import com.renteasy.app.domain.repository.ReviewRepository
import com.renteasy.app.domain.repository.ReviewResult
import kotlinx.coroutines.CancellationException
import retrofit2.HttpException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Trusted review submission. The client validates input, sends the Firebase ID token and never
 * writes reviews or rating aggregates directly; the Worker decides eligibility and duplicates.
 */
@Singleton
class WorkerReviewClient @Inject constructor(
    private val api: ReviewApi,
    private val tokenProvider: IdTokenProvider,
    private val gson: Gson
) {

    suspend fun submitReview(
        propertyId: String,
        bookingId: String,
        rating: Int,
        comment: String
    ): ReviewResult<Review> {
        val property = propertyId.trim()
        val booking = bookingId.trim()
        if (property.isEmpty() || booking.isEmpty()) {
            return ReviewResult.Failure(
                "INVALID_REQUEST",
                "A completed booking is required to submit a review."
            )
        }
        if (rating !in 1..5) {
            return ReviewResult.Failure(
                "INVALID_RATING",
                "Choose a rating between 1 and 5 stars."
            )
        }
        val trimmedComment = comment.trim()
        if (trimmedComment.length > MAX_COMMENT_CHARS) {
            return ReviewResult.Failure(
                "INVALID_COMMENT",
                "Reviews must be $MAX_COMMENT_CHARS characters or fewer."
            )
        }

        val token = bearerToken()
            ?: return ReviewResult.Failure("UNAUTHORIZED", "Please sign in to review your stay.")
        val request = SubmitReviewRequest(
            propertyId = property,
            bookingId = booking,
            rating = rating,
            comment = trimmedComment
        )

        return try {
            val envelope = api.submitReview(authorization = token, request = request)
            if (!envelope.ok) {
                return envelopeFailure(envelope.error)
            }
            val data = envelope.data ?: return invalidResponse()
            val review = data.toDomain(propertyIdFallback = property, request = request)
                ?: return invalidResponse()
            ReviewResult.Success(review)
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            httpFailure(e)
        } catch (e: MalformedJsonException) {
            // Gson's malformed-JSON exception extends IOException; it is a bad response, not offline.
            invalidResponse()
        } catch (e: IOException) {
            ReviewResult.Failure(
                code = "NETWORK",
                message = "We couldn't reach the review service. Check your connection and try again.",
                retryable = true
            )
        } catch (e: JsonParseException) {
            invalidResponse()
        } catch (e: Exception) {
            invalidResponse()
        }
    }

    private suspend fun bearerToken(): String? {
        val token = try {
            tokenProvider.idToken()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        return token?.takeIf { it.isNotBlank() }?.let { "Bearer $it" }
    }

    private fun envelopeFailure(error: ApiError?): ReviewResult.Failure {
        val rawCode = error?.code?.trim().orEmpty()
        if (isDuplicateCode(rawCode)) return duplicateFailure()
        val code = rawCode.ifEmpty { "REVIEW_REJECTED" }
        val message = error?.message?.takeIf { it.isNotBlank() }
            ?: when (code) {
                "BOOKING_NOT_ELIGIBLE", "NOT_ELIGIBLE", "BOOKING_NOT_COMPLETED" ->
                    "Only completed stays can be reviewed."
                else -> "The review service could not complete the request."
            }
        return ReviewResult.Failure(code = code, message = message, retryable = false)
    }

    private fun httpFailure(e: HttpException): ReviewResult.Failure {
        val status = e.code()
        val apiError = parseErrorEnvelope(e)
        val rawCode = apiError?.code?.trim().orEmpty()
        if (status == 409 || isDuplicateCode(rawCode)) {
            return duplicateFailure(httpStatus = status)
        }
        val code = rawCode.ifEmpty {
            when (status) {
                401, 403 -> "UNAUTHORIZED"
                404 -> "NOT_FOUND"
                408 -> "TIMEOUT"
                422 -> "BOOKING_NOT_ELIGIBLE"
                429 -> "RATE_LIMITED"
                else -> if (status >= 500) "SERVER_ERROR" else "HTTP_$status"
            }
        }
        val message = apiError?.message?.takeIf { it.isNotBlank() } ?: when {
            status == 401 || status == 403 -> "Your session expired. Please sign in again."
            status == 404 -> "We couldn't find that booking."
            status == 408 -> "The review service timed out. Please try again."
            status == 422 -> "Only completed stays that belong to you can be reviewed."
            status == 429 -> "Too many attempts. Please wait a moment and try again."
            status >= 500 -> "The review service is temporarily unavailable. Please try again."
            else -> "The review request was not accepted."
        }
        return ReviewResult.Failure(
            code = code,
            message = message,
            retryable = status >= 500 || status == 408 || status == 429,
            httpStatus = status
        )
    }

    private fun parseErrorEnvelope(e: HttpException): ApiError? {
        return try {
            val body = e.response()?.errorBody()?.string()
            if (body.isNullOrBlank() || body.length > MAX_ERROR_BODY_CHARS) return null
            gson.fromJson(body, ErrorEnvelope::class.java)?.error
        } catch (e: Exception) {
            null
        }
    }

    private fun duplicateFailure(httpStatus: Int? = null): ReviewResult.Failure =
        ReviewResult.Failure(
            code = "ALREADY_REVIEWED",
            message = DUPLICATE_REVIEW_MESSAGE,
            retryable = false,
            httpStatus = httpStatus
        )

    private fun invalidResponse(): ReviewResult.Failure = ReviewResult.Failure(
        code = "INVALID_RESPONSE",
        message = "The review service returned an invalid response. Please try again.",
        retryable = true
    )

    private fun isDuplicateCode(code: String): Boolean =
        code.uppercase() in DUPLICATE_CODES

    private companion object {
        const val MAX_COMMENT_CHARS = 1_000
        const val MAX_ERROR_BODY_CHARS = 8_192
        val DUPLICATE_CODES = setOf(
            "ALREADY_REVIEWED",
            "REVIEW_EXISTS",
            "REVIEW_ALREADY_EXISTS",
            "DUPLICATE_REVIEW",
            "REVIEW_DUPLICATE"
        )
    }
}

package com.renteasy.app.data.repository

import com.google.gson.Gson
import com.google.gson.JsonParseException
import com.google.gson.stream.MalformedJsonException
import com.renteasy.app.data.api.PaymentApi
import com.renteasy.app.data.dto.ApiEnvelope
import com.renteasy.app.data.dto.ErrorEnvelope
import com.renteasy.app.data.dto.PaymentDto
import com.renteasy.app.data.dto.PaymentIntentDto
import com.renteasy.app.data.dto.PaymentIntentRequest
import com.renteasy.app.data.network.IdTokenProvider
import com.renteasy.app.domain.model.Payment
import com.renteasy.app.domain.model.PaymentIntent
import com.renteasy.app.domain.model.PaymentStatus
import com.renteasy.app.domain.repository.PaymentRepository
import com.renteasy.app.domain.repository.PaymentResult
import kotlinx.coroutines.CancellationException
import retrofit2.HttpException
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Retrofit implementation of [PaymentRepository] against the Cloudflare Worker.
 * All failures map to [PaymentResult.Failure] and fail closed; nothing here writes
 * booking or payment documents.
 */
@Singleton
class WorkerPaymentRepository @Inject constructor(
    private val api: PaymentApi,
    private val tokenProvider: IdTokenProvider,
    private val gson: Gson
) : PaymentRepository {

    override suspend fun createIntent(
        propertyId: String,
        startDate: Long,
        endDate: Long
    ): PaymentResult<PaymentIntent> {
        if (propertyId.isBlank()) {
            return PaymentResult.Failure("INVALID_REQUEST", "A property is required to start checkout.")
        }
        if (endDate <= startDate) {
            return PaymentResult.Failure("INVALID_DATES", "The check-out date must be after the check-in date.")
        }
        val token = bearerToken()
            ?: return PaymentResult.Failure("UNAUTHORIZED", "Please sign in to continue with payment.")

        return runCall(
            block = {
                api.createIntent(
                    authorization = token,
                    request = PaymentIntentRequest(
                        propertyId = propertyId,
                        startDate = formatPaymentDate(startDate),
                        endDate = formatPaymentDate(endDate)
                    )
                )
            },
            transform = ::mapIntent
        )
    }

    override suspend fun getPayment(txRef: String): PaymentResult<Payment> {
        val ref = txRef.trim()
        if (ref.isBlank()) {
            return PaymentResult.Failure("INVALID_REQUEST", "Missing payment reference.")
        }
        val token = bearerToken()
            ?: return PaymentResult.Failure("UNAUTHORIZED", "Please sign in to continue with payment.")

        return runCall(
            block = { api.getPayment(authorization = token, txRef = ref) },
            transform = { dto -> mapPayment(dto, ref) }
        )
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

    private suspend fun <T, R> runCall(
        block: suspend () -> ApiEnvelope<T>,
        transform: (T) -> PaymentResult<R>
    ): PaymentResult<R> {
        return try {
            val envelope = block()
            if (!envelope.ok) {
                val error = envelope.error
                return PaymentResult.Failure(
                    code = error?.code?.takeIf { it.isNotBlank() } ?: "PAYMENT_REJECTED",
                    message = error?.message?.takeIf { it.isNotBlank() }
                        ?: "The payment service could not complete the request.",
                    retryable = false
                )
            }
            val data = envelope.data ?: return invalidResponse()
            transform(data)
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            httpFailure(e)
        } catch (e: MalformedJsonException) {
            // Gson's malformed-JSON exception extends IOException; it is a bad response, not offline.
            invalidResponse()
        } catch (e: IOException) {
            PaymentResult.Failure(
                code = "NETWORK",
                message = "We couldn't reach the payment service. Check your connection and try again.",
                retryable = true
            )
        } catch (e: JsonParseException) {
            invalidResponse()
        } catch (e: Exception) {
            invalidResponse()
        }
    }

    private fun mapIntent(dto: PaymentIntentDto): PaymentResult<PaymentIntent> {
        val txRef = dto.txRef?.trim().orEmpty()
        val checkoutUrl = dto.checkoutUrl?.trim().orEmpty()
        val bookingId = dto.bookingId?.trim().orEmpty()
        if (txRef.isBlank() || checkoutUrl.isBlank() || bookingId.isBlank()) {
            return PaymentResult.Failure(
                code = "INVALID_RESPONSE",
                message = "The payment service returned an incomplete response. Please try again.",
                retryable = true
            )
        }
        if (!checkoutUrl.startsWith("https://", ignoreCase = true)) {
            return PaymentResult.Failure(
                code = "INVALID_CHECKOUT_URL",
                message = "The payment page could not be opened securely. Nothing was charged."
            )
        }
        return PaymentResult.Success(
            PaymentIntent(
                txRef = txRef,
                checkoutUrl = checkoutUrl,
                bookingId = bookingId,
                amount = dto.amount?.toInt() ?: 0,
                currency = dto.currency?.takeIf { it.isNotBlank() } ?: "ETB"
            )
        )
    }

    private fun mapPayment(dto: PaymentDto, requestedTxRef: String): PaymentResult<Payment> {
        val rawStatus = dto.status?.trim().orEmpty()
        if (rawStatus.isBlank()) {
            return PaymentResult.Failure(
                code = "INVALID_RESPONSE",
                message = "The payment service did not return a payment status. We'll keep checking.",
                retryable = true
            )
        }
        val returnedTxRef = dto.txRef?.trim().orEmpty()
        if (returnedTxRef.isNotEmpty() && returnedTxRef != requestedTxRef) {
            return PaymentResult.Failure(
                code = "TX_REF_MISMATCH",
                message = "The payment service returned a different payment reference. Nothing was marked as paid; contact support with your reference.",
                retryable = false
            )
        }
        return PaymentResult.Success(
            Payment(
                txRef = returnedTxRef.ifEmpty { requestedTxRef },
                bookingId = dto.bookingId.orEmpty(),
                status = PaymentStatus.fromServer(rawStatus),
                amount = dto.amount?.toInt() ?: 0,
                currency = dto.currency?.takeIf { it.isNotBlank() } ?: "ETB",
                method = dto.method?.takeIf { it.isNotBlank() },
                verifiedAt = dto.verifiedAt?.toLongOrNull(),
                rawStatus = dto.rawStatus?.takeIf { it.isNotBlank() } ?: rawStatus
            )
        )
    }

    private fun httpFailure(e: HttpException): PaymentResult.Failure {
        val status = e.code()
        val apiError = parseErrorEnvelope(e)
        val code = apiError?.code?.takeIf { it.isNotBlank() } ?: when (status) {
            401, 403 -> "UNAUTHORIZED"
            404 -> "NOT_FOUND"
            408 -> "TIMEOUT"
            429 -> "RATE_LIMITED"
            else -> if (status >= 500) "SERVER_ERROR" else "HTTP_$status"
        }
        val message = apiError?.message?.takeIf { it.isNotBlank() } ?: when {
            status == 401 || status == 403 -> "Your session expired. Please sign in again."
            status == 404 -> "We couldn't find that payment."
            status == 408 -> "The payment service timed out. Please try again."
            status == 429 -> "Too many attempts. Please wait a moment and try again."
            status >= 500 -> "The payment service is temporarily unavailable. Please try again."
            else -> "The payment request was not accepted."
        }
        return PaymentResult.Failure(
            code = code,
            message = message,
            retryable = status >= 500 || status == 408 || status == 429,
            httpStatus = status
        )
    }

    private fun parseErrorEnvelope(e: HttpException): com.renteasy.app.data.dto.ApiError? {
        return try {
            val body = e.response()?.errorBody()?.string()
            if (body.isNullOrBlank() || body.length > MAX_ERROR_BODY_CHARS) return null
            gson.fromJson(body, ErrorEnvelope::class.java)?.error
        } catch (e: Exception) {
            null
        }
    }

    private fun invalidResponse(): PaymentResult.Failure = PaymentResult.Failure(
        code = "INVALID_RESPONSE",
        message = "The payment service returned an invalid response. Please try again.",
        retryable = true
    )

    private companion object {
        const val MAX_ERROR_BODY_CHARS = 8_192
    }
}

/**
 * Worker rental dates are calendar dates in UTC. Using UTC avoids the picker's
 * midnight timestamp drifting a day in local time zones.
 */
internal fun formatPaymentDate(epochMillis: Long): String {
    val formatter = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    formatter.timeZone = TimeZone.getTimeZone("UTC")
    return formatter.format(Date(epochMillis))
}

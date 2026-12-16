package com.renteasy.app.domain.repository

import com.renteasy.app.domain.model.Payment
import com.renteasy.app.domain.model.PaymentIntent

/**
 * Result of a Worker payment call. [Failure.retryable] is true only for transient
 * conditions (network loss, timeout, 5xx). Callers must fail closed on every failure.
 */
sealed class PaymentResult<out T> {
    data class Success<T>(val value: T) : PaymentResult<T>()
    data class Failure(
        val code: String,
        val message: String,
        val retryable: Boolean = false,
        val httpStatus: Int? = null
    ) : PaymentResult<Nothing>()
}

/**
 * Talks to the Cloudflare Worker that owns payment trust. The client never writes
 * `paymentStatus` or `payments/{txRef}`; only the Worker can do that.
 */
interface PaymentRepository {
    suspend fun createIntent(propertyId: String, startDate: Long, endDate: Long): PaymentResult<PaymentIntent>
    suspend fun getPayment(txRef: String): PaymentResult<Payment>
}

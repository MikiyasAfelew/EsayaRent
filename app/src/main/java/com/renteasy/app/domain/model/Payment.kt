package com.renteasy.app.domain.model

/**
 * Server-issued payment intent returned by `POST /payments/intent`.
 * The client only holds the checkout URL and references; it never marks a payment paid.
 */
data class PaymentIntent(
    val txRef: String,
    val checkoutUrl: String,
    val bookingId: String,
    val amount: Int = 0,
    val currency: String = "ETB"
)

/**
 * Server-side payment record returned by `GET /payments/{txRef}`.
 * [rawStatus] preserves the provider/Worker status string for diagnostics.
 */
data class Payment(
    val txRef: String,
    val bookingId: String,
    val status: PaymentStatus,
    val amount: Int = 0,
    val currency: String = "ETB",
    val method: String? = null,
    val verifiedAt: Long? = null,
    val rawStatus: String? = null
)

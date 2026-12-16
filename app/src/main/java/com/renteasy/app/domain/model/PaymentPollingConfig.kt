package com.renteasy.app.domain.model

/**
 * Polling cadence used while the Worker confirms a payment with Chapa.
 * Injected so tests can use millisecond intervals instead of real-time waits.
 */
data class PaymentPollingConfig(
    val intervalMs: Long = 3_000L,
    val timeoutMs: Long = 90_000L
)

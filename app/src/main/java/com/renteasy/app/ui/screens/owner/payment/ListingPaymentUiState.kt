package com.renteasy.app.ui.screens.owner.payment

enum class ListingPaymentPhase {
    IDLE,
    STARTING,
    AWAITING_PAYMENT,
    VERIFYING,
    SUCCESS,
    ERROR
}

/**
 * Small UI model for the one-time 3% listing fee.
 * The Worker remains the source of truth for the amount and final status.
 */
data class ListingPaymentUiState(
    val phase: ListingPaymentPhase = ListingPaymentPhase.IDLE,
    val propertyId: String? = null,
    val txRef: String? = null,
    val amountEtb: Int = 0,
    val message: String? = null
) {
    val isBusy: Boolean
        get() = phase == ListingPaymentPhase.STARTING ||
            phase == ListingPaymentPhase.AWAITING_PAYMENT ||
            phase == ListingPaymentPhase.VERIFYING

    fun isBusyFor(propertyId: String): Boolean = isBusy && this.propertyId == propertyId

    fun statusText(): String = when (phase) {
        ListingPaymentPhase.IDLE -> ""
        ListingPaymentPhase.STARTING -> "Opening the Chapa payment page..."
        ListingPaymentPhase.AWAITING_PAYMENT -> "Complete payment in the browser. We are checking automatically."
        ListingPaymentPhase.VERIFYING -> "Verifying your payment..."
        ListingPaymentPhase.SUCCESS -> "Listing fee paid. Your listing is waiting for admin review."
        ListingPaymentPhase.ERROR -> message ?: "Payment could not be confirmed."
    }
}

package com.renteasy.app.ui.screens.checkout

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.renteasy.app.data.network.NetworkMonitor
import com.renteasy.app.data.session.PendingPayment
import com.renteasy.app.data.session.PendingPaymentStore
import com.renteasy.app.domain.model.Payment
import com.renteasy.app.domain.model.PaymentPollingConfig
import com.renteasy.app.domain.model.PaymentStatus
import com.renteasy.app.domain.model.Property
import com.renteasy.app.domain.model.User
import com.renteasy.app.domain.repository.AuthRepository
import com.renteasy.app.domain.repository.PaymentRepository
import com.renteasy.app.domain.repository.PaymentResult
import com.renteasy.app.domain.repository.PropertyRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.util.Calendar
import java.util.TimeZone
import javax.inject.Inject

const val OFFLINE_PAYMENT_MESSAGE = "You're offline. Connect to the internet to continue."
const val SIGN_IN_REQUIRED_MESSAGE = "Please sign in to continue with payment."
const val INVALID_DATES_MESSAGE = "The check-out date must be after the check-in date."
const val PAYMENT_FAILED_MESSAGE =
    "Payment failed. The booking remains unpaid and the property has been released."
const val PAYMENT_CANCELLED_MESSAGE =
    "Payment was cancelled. The booking remains unpaid and the property has been released."
const val PAYMENT_MISMATCH_MESSAGE =
    "We couldn't match the payment details to this booking, so it was not marked as paid. Contact support with your payment reference."
const val PAYMENT_RECONCILIATION_MESSAGE =
    "We haven't received payment confirmation yet. If you were charged, your booking will update automatically. Check again in a moment."
const val NO_BROWSER_MESSAGE =
    "No browser is available to complete payment. Install or enable Chrome and try again."

private const val DAY_MS = 24L * 60L * 60L * 1000L

internal fun startOfTodayUtc(now: Long = System.currentTimeMillis()): Long {
    val calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
    calendar.timeInMillis = now
    calendar.set(Calendar.HOUR_OF_DAY, 0)
    calendar.set(Calendar.MINUTE, 0)
    calendar.set(Calendar.SECOND, 0)
    calendar.set(Calendar.MILLISECOND, 0)
    return calendar.timeInMillis
}

internal fun estimateCheckoutTotal(monthlyRent: Int, startDate: Long, endDate: Long): Int {
    if (monthlyRent <= 0) return 0
    if (endDate <= startDate) return monthlyRent
    val days = ((endDate - startDate + DAY_MS - 1) / DAY_MS).coerceAtLeast(1L)
    val months = ((days + 29) / 30).coerceAtLeast(1L)
    return (monthlyRent.toLong() * months).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
}

/** UI label for every [PaymentStatus] returned by the Worker. */
fun paymentStatusLabel(status: PaymentStatus?): String = when (status) {
    PaymentStatus.UNPAID -> "Unpaid"
    PaymentStatus.INITIATED -> "Payment initiated"
    PaymentStatus.PENDING -> "Payment pending"
    PaymentStatus.SUCCESS -> "Paid"
    PaymentStatus.FAILED -> "Payment failed"
    PaymentStatus.CANCELLED -> "Payment cancelled"
    PaymentStatus.TIMED_OUT -> "Verification delayed"
    null -> "Unknown"
}

enum class CheckoutPhase {
    IDLE,
    CREATING_INTENT,
    OPENING_CHECKOUT,
    AWAITING_PAYMENT,
    VERIFYING,
    SUCCESS,
    FAILED,
    CANCELLED,
    TIMEOUT
}

data class CheckoutUiState(
    val property: Property? = null,
    val user: User? = null,
    val startDate: Long = startOfTodayUtc(),
    val endDate: Long = startOfTodayUtc() + 30L * DAY_MS,
    val totalAmount: Int = 0,
    val email: String = "",
    val fullName: String = "",
    val phone: String = "",
    val isLoading: Boolean = false,
    val isOnline: Boolean = true,
    val phase: CheckoutPhase = CheckoutPhase.IDLE,
    val txRef: String? = null,
    val bookingId: String? = null,
    val checkoutUrl: String? = null,
    val payment: Payment? = null,
    val error: String? = null,
    val retryable: Boolean = false,
    val reconciliationMessage: String? = null
) {
    val isProcessing: Boolean
        get() = phase == CheckoutPhase.CREATING_INTENT || phase == CheckoutPhase.VERIFYING

    val canEditBooking: Boolean
        get() = phase == CheckoutPhase.IDLE ||
            phase == CheckoutPhase.CANCELLED ||
            (phase == CheckoutPhase.FAILED && txRef == null)
}

/**
 * Worker-backed checkout state machine.
 *
 * The client never creates bookings or writes `paymentStatus`. It asks the Worker for an intent,
 * opens Chapa's hosted page in Chrome Custom Tabs, then only polls the Worker until it reports a
 * terminal state. Unknown states, network failures and timeouts fail closed and are never
 * interpreted as "paid".
 */
@HiltViewModel
class CheckoutViewModel @Inject constructor(
    private val propertyRepository: PropertyRepository,
    private val paymentRepository: PaymentRepository,
    private val authRepository: AuthRepository,
    private val networkMonitor: NetworkMonitor,
    private val pendingPaymentStore: PendingPaymentStore,
    private val pollingConfig: PaymentPollingConfig
) : ViewModel() {

    private val _uiState = MutableStateFlow(CheckoutUiState())
    val uiState: StateFlow<CheckoutUiState> = _uiState.asStateFlow()

    private var verificationJob: Job? = null
    private var propertyJob: Job? = null

    init {
        viewModelScope.launch {
            networkMonitor.isOnline.collect { online ->
                _uiState.update { it.copy(isOnline = online) }
            }
        }
    }

    /**
     * Entry point for both normal checkout and the `renteasy://payment/return?tx_ref=...` route.
     * A deep-link `tx_ref` is only a hint: the Worker still decides the status.
     */
    fun onScreenStarted(propertyId: String?, resumeTxRef: String? = null) {
        if (!propertyId.isNullOrBlank()) {
            loadProperty(propertyId)
        }

        val explicitTxRef = resumeTxRef?.trim()?.takeIf { it.isNotEmpty() }
        if (explicitTxRef != null) {
            verifyPayment(explicitTxRef)
            return
        }

        viewModelScope.launch {
            val user = authRepository.currentUser.filterNotNull().firstOrNull() ?: return@launch
            val pending = pendingPaymentStore.get() ?: return@launch
            if (pending.userId != user.id) return@launch
            if (!propertyId.isNullOrBlank() && pending.propertyId != propertyId) return@launch
            verifyPayment(pending.txRef)
        }
    }

    fun loadProperty(propertyId: String) {
        propertyJob?.cancel()
        propertyJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            propertyRepository.getPropertyById(propertyId)
                .combine(authRepository.currentUser) { property, user -> property to user }
                .collect { (property, user) ->
                    if (property != null) {
                        _uiState.update { state ->
                            val total = if (state.txRef != null && state.totalAmount > 0) {
                                state.totalAmount
                            } else {
                                estimateCheckoutTotal(property.pricePerMonth, state.startDate, state.endDate)
                            }
                            state.copy(
                                property = property,
                                user = user,
                                totalAmount = total,
                                isLoading = false,
                                email = user?.email ?: "",
                                fullName = user?.fullName ?: "",
                                phone = user?.phone ?: ""
                            )
                        }
                    } else {
                        _uiState.update { it.copy(error = "Property not found", isLoading = false) }
                    }
                }
        }
    }

    fun updateStartDate(dateMillis: Long) {
        val state = _uiState.value
        if (!state.canEditBooking) return
        _uiState.update {
            it.copy(
                startDate = dateMillis,
                totalAmount = estimateCheckoutTotal(
                    it.property?.pricePerMonth ?: 0,
                    dateMillis,
                    it.endDate
                ),
                error = null
            )
        }
    }

    fun updateEndDate(dateMillis: Long) {
        val state = _uiState.value
        if (!state.canEditBooking) return
        _uiState.update {
            it.copy(
                endDate = dateMillis,
                totalAmount = estimateCheckoutTotal(
                    it.property?.pricePerMonth ?: 0,
                    it.startDate,
                    dateMillis
                ),
                error = null
            )
        }
    }

    fun startCheckout() {
        val state = _uiState.value
        if (!state.canEditBooking) return
        val property = state.property
        val user = state.user
        if (property == null || user == null) {
            _uiState.update {
                it.copy(phase = CheckoutPhase.IDLE, error = SIGN_IN_REQUIRED_MESSAGE, retryable = false)
            }
            return
        }
        if (!state.isOnline) {
            _uiState.update {
                it.copy(phase = CheckoutPhase.IDLE, error = OFFLINE_PAYMENT_MESSAGE, retryable = false)
            }
            return
        }
        if (state.endDate <= state.startDate) {
            _uiState.update {
                it.copy(phase = CheckoutPhase.IDLE, error = INVALID_DATES_MESSAGE, retryable = false)
            }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    phase = CheckoutPhase.CREATING_INTENT,
                    txRef = null,
                    bookingId = null,
                    checkoutUrl = null,
                    payment = null,
                    error = null,
                    retryable = false,
                    reconciliationMessage = null
                )
            }

            when (val result = paymentRepository.createIntent(property.id, state.startDate, state.endDate)) {
                is PaymentResult.Success -> {
                    val intent = result.value
                    pendingPaymentStore.save(
                        PendingPayment(
                            txRef = intent.txRef,
                            propertyId = property.id,
                            userId = user.id,
                            expectedAmount = if (intent.amount > 0) intent.amount else state.totalAmount,
                            currency = intent.currency,
                            createdAt = System.currentTimeMillis()
                        )
                    )
                    _uiState.update {
                        it.copy(
                            phase = CheckoutPhase.OPENING_CHECKOUT,
                            txRef = intent.txRef,
                            bookingId = intent.bookingId,
                            checkoutUrl = intent.checkoutUrl,
                            totalAmount = if (intent.amount > 0) intent.amount else it.totalAmount,
                            error = null,
                            retryable = false
                        )
                    }
                }

                is PaymentResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            phase = CheckoutPhase.FAILED,
                            error = result.message,
                            retryable = result.retryable
                        )
                    }
                }
            }
        }
    }

    /** Called by the screen after Custom Tabs accepted the checkout URL. */
    fun onCheckoutLaunched() {
        _uiState.update {
            if (it.phase == CheckoutPhase.OPENING_CHECKOUT) {
                it.copy(phase = CheckoutPhase.AWAITING_PAYMENT, checkoutUrl = null)
            } else {
                it
            }
        }
    }

    /** The app could not open any browser. Keep the pending reference for a safe retry. */
    fun onCheckoutLaunchFailed() {
        _uiState.update {
            if (it.phase == CheckoutPhase.OPENING_CHECKOUT) {
                it.copy(
                    phase = CheckoutPhase.FAILED,
                    error = NO_BROWSER_MESSAGE,
                    retryable = true
                )
            } else {
                it
            }
        }
    }

    /** Called on ON_RESUME. Returning from Custom Tabs starts Worker verification. */
    fun onAppResumed() {
        val state = _uiState.value
        if (state.phase != CheckoutPhase.AWAITING_PAYMENT && state.phase != CheckoutPhase.TIMEOUT) return
        val txRef = state.txRef?.takeIf { it.isNotBlank() }
            ?: pendingPaymentStore.get()?.takeIf {
                state.user == null || it.userId == state.user.id
            }?.txRef
            ?: return
        verifyPayment(txRef)
    }

    /** User tapped "I've completed payment" / "Check again". */
    fun verifyNow() {
        val state = _uiState.value
        val txRef = state.txRef?.takeIf { it.isNotBlank() }
            ?: pendingPaymentStore.get()?.txRef
            ?: return
        verifyPayment(txRef)
    }

    /**
     * Polls `GET /payments/{txRef}` until the Worker reports a terminal state or the timeout
     * elapses. Transient network/5xx errors keep polling; non-retryable errors stop immediately.
     */
    fun verifyPayment(txRef: String) {
        val ref = txRef.trim()
        if (ref.isEmpty()) return
        if (verificationJob?.isActive == true) return

        verificationJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    phase = CheckoutPhase.VERIFYING,
                    txRef = ref,
                    error = null,
                    retryable = false,
                    reconciliationMessage = null
                )
            }

            val outcome: PollOutcome = try {
                withTimeout(pollingConfig.timeoutMs) {
                    pollUntilTerminal(ref)
                }
            } catch (e: TimeoutCancellationException) {
                PollOutcome.TimedOut
            }

            when (outcome) {
                is PollOutcome.Terminal -> handleTerminalPayment(outcome.payment)
                is PollOutcome.Failed -> _uiState.update {
                    it.copy(
                        phase = CheckoutPhase.FAILED,
                        error = outcome.failure.message,
                        retryable = outcome.failure.retryable,
                        reconciliationMessage = null
                    )
                }
                PollOutcome.TimedOut -> _uiState.update {
                    it.copy(
                        phase = CheckoutPhase.TIMEOUT,
                        error = null,
                        retryable = true,
                        reconciliationMessage = PAYMENT_RECONCILIATION_MESSAGE
                    )
                }
            }
        }
    }

    private suspend fun pollUntilTerminal(txRef: String): PollOutcome {
        while (true) {
            when (val result = paymentRepository.getPayment(txRef)) {
                is PaymentResult.Success -> {
                    val payment = result.value
                    when (payment.status) {
                        PaymentStatus.SUCCESS,
                        PaymentStatus.FAILED,
                        PaymentStatus.CANCELLED,
                        PaymentStatus.TIMED_OUT -> return PollOutcome.Terminal(payment)
                        PaymentStatus.UNPAID,
                        PaymentStatus.INITIATED,
                        PaymentStatus.PENDING -> Unit
                    }
                }

                is PaymentResult.Failure -> {
                    if (!result.retryable) return PollOutcome.Failed(result)
                }
            }
            delay(pollingConfig.intervalMs)
        }
    }

    private fun handleTerminalPayment(payment: Payment) {
        val state = _uiState.value
        val pending = pendingPaymentStore.get()?.takeIf { it.txRef == payment.txRef }
        val expectedAmount = (pending?.expectedAmount?.takeIf { it > 0 }
            ?: state.totalAmount.takeIf { it > 0 } ?: 0)
        val expectedCurrency = pending?.currency?.takeIf { it.isNotBlank() } ?: "ETB"
        val expectedTxRef = state.txRef?.takeIf { it.isNotBlank() } ?: pending?.txRef
        val amountMismatch = expectedAmount > 0 && payment.amount != expectedAmount
        val currencyMismatch = payment.currency.isNotBlank() &&
            !payment.currency.equals(expectedCurrency, ignoreCase = true)
        val txRefMismatch = !expectedTxRef.isNullOrBlank() &&
            payment.txRef.isNotBlank() &&
            payment.txRef != expectedTxRef
        val bookingMismatch = !state.bookingId.isNullOrBlank() &&
            payment.bookingId.isNotBlank() &&
            payment.bookingId != state.bookingId

        when (payment.status) {
            PaymentStatus.SUCCESS -> {
                if (amountMismatch || currencyMismatch || txRefMismatch || bookingMismatch) {
                    _uiState.update {
                        it.copy(
                            phase = CheckoutPhase.FAILED,
                            payment = payment,
                            error = PAYMENT_MISMATCH_MESSAGE,
                            retryable = false,
                            reconciliationMessage = PAYMENT_RECONCILIATION_MESSAGE
                        )
                    }
                } else {
                    pendingPaymentStore.clear()
                    _uiState.update {
                        it.copy(
                            phase = CheckoutPhase.SUCCESS,
                            payment = payment,
                            error = null,
                            retryable = false,
                            reconciliationMessage = null
                        )
                    }
                }
            }

            PaymentStatus.CANCELLED -> {
                pendingPaymentStore.clear()
                _uiState.update {
                    it.copy(
                        phase = CheckoutPhase.CANCELLED,
                        payment = payment,
                        error = null,
                        retryable = false,
                        reconciliationMessage = null
                    )
                }
            }

            PaymentStatus.FAILED -> {
                pendingPaymentStore.clear()
                _uiState.update {
                    it.copy(
                        phase = CheckoutPhase.FAILED,
                        payment = payment,
                        error = PAYMENT_FAILED_MESSAGE,
                        retryable = false,
                        reconciliationMessage = null
                    )
                }
            }

            PaymentStatus.TIMED_OUT -> {
                pendingPaymentStore.clear()
                _uiState.update {
                    it.copy(
                        phase = CheckoutPhase.TIMEOUT,
                        payment = payment,
                        error = null,
                        retryable = true,
                        reconciliationMessage = PAYMENT_RECONCILIATION_MESSAGE
                    )
                }
            }

            else -> Unit
        }
    }

    /**
     * Retries the current step: reopens checkout if the browser failed, re-polls after a
     * transient verification error/timeout, or asks the Worker for a fresh intent after a
     * retryable intent failure. Never simulates success.
     */
    fun retry() {
        val state = _uiState.value
        if (state.phase == CheckoutPhase.CREATING_INTENT ||
            state.phase == CheckoutPhase.VERIFYING ||
            state.phase == CheckoutPhase.OPENING_CHECKOUT ||
            state.phase == CheckoutPhase.AWAITING_PAYMENT
        ) {
            return
        }

        when {
            state.phase == CheckoutPhase.FAILED && state.checkoutUrl != null && state.txRef != null -> {
                _uiState.update {
                    it.copy(phase = CheckoutPhase.OPENING_CHECKOUT, error = null, retryable = false)
                }
            }

            (state.phase == CheckoutPhase.FAILED || state.phase == CheckoutPhase.TIMEOUT) &&
                state.txRef != null -> verifyPayment(state.txRef)

            state.phase == CheckoutPhase.FAILED ||
                state.phase == CheckoutPhase.TIMEOUT ||
                state.phase == CheckoutPhase.CANCELLED -> startCheckout()

            else -> Unit
        }
    }

    /** Starts a brand-new payment intent after a terminal failure or cancellation. */
    fun startNewCheckout() {
        val state = _uiState.value
        if (state.phase == CheckoutPhase.CREATING_INTENT ||
            state.phase == CheckoutPhase.VERIFYING ||
            state.phase == CheckoutPhase.OPENING_CHECKOUT ||
            state.phase == CheckoutPhase.AWAITING_PAYMENT ||
            state.phase == CheckoutPhase.SUCCESS
        ) {
            return
        }
        if (state.property == null) return
        pendingPaymentStore.clear()
        _uiState.update {
            it.copy(
                phase = CheckoutPhase.IDLE,
                txRef = null,
                bookingId = null,
                checkoutUrl = null,
                payment = null,
                error = null,
                retryable = false,
                reconciliationMessage = null
            )
        }
        startCheckout()
    }

    /** Stops waiting locally. The Worker/webhook may still complete the payment; nothing is lost. */
    fun stopWaiting() {
        val job = verificationJob
        verificationJob = null
        job?.cancel()
        _uiState.update {
            if (it.phase == CheckoutPhase.VERIFYING) {
                it.copy(
                    phase = CheckoutPhase.TIMEOUT,
                    error = null,
                    retryable = true,
                    reconciliationMessage = PAYMENT_RECONCILIATION_MESSAGE
                )
            } else {
                it
            }
        }
    }

    private sealed interface PollOutcome {
        data class Terminal(val payment: Payment) : PollOutcome
        data class Failed(val failure: PaymentResult.Failure) : PollOutcome
        data object TimedOut : PollOutcome
    }
}

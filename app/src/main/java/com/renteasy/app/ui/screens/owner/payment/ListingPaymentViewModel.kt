package com.renteasy.app.ui.screens.owner.payment

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.renteasy.app.data.repository.WorkerListingPaymentRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import javax.inject.Inject

/** Starts the listing checkout and polls the Worker until Chapa confirms the 3% fee. */
@HiltViewModel
class ListingPaymentViewModel @Inject constructor(
    private val repository: WorkerListingPaymentRepository
) : ViewModel() {

    private val _state = MutableStateFlow(ListingPaymentUiState())
    val state: StateFlow<ListingPaymentUiState> = _state.asStateFlow()

    private var paymentJob: Job? = null

    fun pay(propertyId: String, openCheckout: (String) -> Unit) {
        val id = propertyId.trim()
        if (id.isBlank() || _state.value.isBusy) return

        paymentJob?.cancel()
        paymentJob = viewModelScope.launch {
            _state.value = ListingPaymentUiState(
                phase = ListingPaymentPhase.STARTING,
                propertyId = id
            )

            val result = repository.createInitialPaymentIntent(id)
            val intent = result.getOrNull()
            if (intent == null) {
                fail(result.exceptionOrNull()?.message ?: "Could not start the listing payment.")
                return@launch
            }

            val checkoutUrl = intent.checkoutUrl?.trim().orEmpty()
            val txRef = intent.txRef?.trim().orEmpty()
            if (checkoutUrl.isBlank() || txRef.isBlank()) {
                fail("The payment server returned an incomplete checkout.")
                return@launch
            }

            openCheckout(checkoutUrl)
            awaitPaid(id, txRef, intent.amount ?: 0)
        }
    }

    fun trackPayment(propertyId: String, txRef: String, amountEtb: Int) {
        val id = propertyId.trim()
        val ref = txRef.trim()
        if (id.isBlank() || ref.isBlank()) return
        paymentJob?.cancel()
        paymentJob = viewModelScope.launch {
            awaitPaid(id, ref, amountEtb)
        }
    }

    fun retry(openCheckout: (String) -> Unit) {
        val current = _state.value
        if (current.isBusy) return

        val txRef = current.txRef?.trim().orEmpty()
        val propertyId = current.propertyId?.trim().orEmpty()
        if (txRef.isNotBlank() && propertyId.isNotBlank()) {
            paymentJob?.cancel()
            paymentJob = viewModelScope.launch {
                awaitPaid(propertyId, txRef, current.amountEtb)
            }
            return
        }

        if (propertyId.isNotBlank()) pay(propertyId, openCheckout)
    }

    fun reportCheckoutFailure(message: String) {
        paymentJob?.cancel()
        fail(message)
    }

    fun consumeMessage() {
        _state.value = _state.value.copy(message = null)
    }

    private suspend fun awaitPaid(propertyId: String, txRef: String, amountEtb: Int) {
        _state.value = _state.value.copy(
            phase = ListingPaymentPhase.AWAITING_PAYMENT,
            propertyId = propertyId,
            txRef = txRef,
            amountEtb = amountEtb,
            message = null
        )

        try {
            withTimeout(VERIFY_TIMEOUT_MS) {
                while (isActive) {
                    val status = repository.verifyPayment(txRef)
                        .getOrNull()
                        ?.status
                        ?.trim()
                        ?.uppercase()
                        .orEmpty()

                    when (status) {
                        "PAID" -> {
                            _state.value = _state.value.copy(
                                phase = ListingPaymentPhase.SUCCESS,
                                message = "Listing fee paid. Your listing is waiting for admin review."
                            )
                            return@withTimeout
                        }
                        "FAILED", "CANCELLED", "REFUNDED", "DECLINED" -> {
                            fail("Payment was not completed. You can try again.")
                            return@withTimeout
                        }
                    }

                    delay(POLL_INTERVAL_MS)
                }
            }
        } catch (e: TimeoutCancellationException) {
            fail("Payment is still being confirmed. Tap Check again in a moment.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fail(e.message ?: "Could not confirm this payment. Please try again.")
        }
    }

    private fun fail(message: String) {
        _state.value = _state.value.copy(
            phase = ListingPaymentPhase.ERROR,
            message = message
        )
    }

    override fun onCleared() {
        paymentJob?.cancel()
        super.onCleared()
    }

    private companion object {
        const val POLL_INTERVAL_MS = 3_000L
        const val VERIFY_TIMEOUT_MS = 180_000L
    }
}

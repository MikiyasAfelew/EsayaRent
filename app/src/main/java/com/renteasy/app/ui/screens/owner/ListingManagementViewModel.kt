package com.renteasy.app.ui.screens.owner

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.renteasy.app.data.dto.CancelListingDto
import com.renteasy.app.data.dto.PriceAdjustmentDto
import com.renteasy.app.data.repository.WorkerListingPaymentRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Handles owner actions for existing listings:
 * - Pay initial 3% listing fee (`DRAFT` → `PENDING_REVIEW`)
 * - Adjust price up (pay 3% delta via Chapa) or down (refund 3% delta)
 * - Resubmit after admin requested changes (`CHANGES_REQUESTED` → `PENDING_REVIEW`)
 * - Cancel listing and record refund of remaining paid fee
 */
@HiltViewModel
class ListingManagementViewModel @Inject constructor(
    private val listingPaymentRepository: WorkerListingPaymentRepository
) : ViewModel() {

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun clearMessage() {
        _message.value = null
    }

    fun payInitialFee(
        propertyId: String,
        onCheckoutReady: (txRef: String, checkoutUrl: String, feeAmount: Int) -> Unit
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            listingPaymentRepository.createInitialPaymentIntent(propertyId)
                .onSuccess { dto ->
                    val txRef = dto.txRef
                    val url = dto.checkoutUrl
                    if (txRef != null && url != null) {
                        onCheckoutReady(txRef, url, dto.amount ?: 0)
                    } else {
                        _message.value = "Invalid payment response from server."
                    }
                }
                .onFailure { _message.value = it.message ?: "Unable to start listing payment." }
            _isBusy.value = false
        }
    }

    fun adjustPrice(
        propertyId: String,
        newPrice: Int,
        onCheckoutRequired: (txRef: String, checkoutUrl: String, deltaFee: Int) -> Unit,
        onCompleted: (PriceAdjustmentDto) -> Unit
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            listingPaymentRepository.adjustPrice(propertyId, newPrice)
                .onSuccess { dto ->
                    if (dto.action == "PAYMENT_REQUIRED" && dto.txRef != null && dto.checkoutUrl != null) {
                        onCheckoutRequired(dto.txRef, dto.checkoutUrl, dto.amount ?: 0)
                    } else {
                        _message.value = when (dto.action) {
                            "REFUNDED" -> "Price updated. Refund of ${dto.refundAmount ?: 0} ETB recorded."
                            "UPDATED_UNPAID" -> "Price updated. Listing fee is now ${dto.feeDue ?: 0} ETB."
                            else -> "No price change needed."
                        }
                        onCompleted(dto)
                    }
                }
                .onFailure { _message.value = it.message ?: "Could not adjust price." }
            _isBusy.value = false
        }
    }

    fun resubmitAfterChanges(propertyId: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            listingPaymentRepository.resubmitListing(propertyId)
                .onSuccess {
                    _message.value = "Listing resubmitted for admin review."
                    onDone()
                }
                .onFailure { _message.value = it.message ?: "Could not resubmit listing." }
            _isBusy.value = false
        }
    }

    fun cancelListing(propertyId: String, onDone: (CancelListingDto) -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            listingPaymentRepository.cancelListing(propertyId)
                .onSuccess { dto ->
                    _message.value = if ((dto.refundAmount ?: 0) > 0) {
                        "Listing cancelled. Refund of ${dto.refundAmount} ETB recorded."
                    } else {
                        "Listing cancelled."
                    }
                    onDone(dto)
                }
                .onFailure { _message.value = it.message ?: "Could not cancel listing." }
            _isBusy.value = false
        }
    }
}

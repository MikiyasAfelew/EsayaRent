package com.renteasy.app.ui.screens.checkout

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.renteasy.app.data.network.NetworkMonitor
import com.renteasy.app.domain.model.*
import com.renteasy.app.domain.repository.AuthRepository
import com.renteasy.app.domain.repository.BookingRepository
import com.renteasy.app.domain.repository.PropertyRepository
import com.renteasy.app.di.PaymentDemoEnabled
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

const val PAYMENT_UNAVAILABLE_MESSAGE = "Online payment is not available yet. You have not been charged."
const val OFFLINE_PAYMENT_MESSAGE = "You're offline. Connect to the internet to continue."

/**
 * Checkout fails closed: the app never talks to Chapa and never marks a payment as successful.
 * Real payments will go through the Worker (task A4), which verifies them server-side.
 *
 * In debug builds only, [paymentDemoEnabled] shows a clearly labelled demo gateway for UI review.
 * The demo creates no booking and writes nothing to Firestore.
 */
@HiltViewModel
class CheckoutViewModel @Inject constructor(
    private val propertyRepository: PropertyRepository,
    // Kept so the unit test can prove checkout never writes a booking or payment status.
    @Suppress("unused") private val bookingRepository: BookingRepository,
    private val authRepository: AuthRepository,
    private val networkMonitor: NetworkMonitor,
    @PaymentDemoEnabled private val paymentDemoEnabled: Boolean
) : ViewModel() {

    private val _uiState = MutableStateFlow(CheckoutUiState())
    val uiState: StateFlow<CheckoutUiState> = _uiState.asStateFlow()

    private val currentUser = authRepository.currentUser

    init {
        viewModelScope.launch {
            networkMonitor.isOnline.collect { online ->
                _uiState.update { it.copy(isOnline = online) }
            }
        }
    }

    fun loadProperty(propertyId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            propertyRepository.getPropertyById(propertyId)
                .combine(currentUser) { property, user ->
                    Pair(property, user)
                }
                .collect { (property, user) ->
                    if (property != null) {
                        val totalAmount = property.pricePerMonth // Simple formula for demo
                        _uiState.update {
                            it.copy(
                                property = property,
                                user = user,
                                totalAmount = totalAmount,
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

    fun updateEmail(email: String) { _uiState.update { it.copy(email = email) } }
    fun updateFullName(name: String) { _uiState.update { it.copy(fullName = name) } }
    fun updatePhone(phone: String) { _uiState.update { it.copy(phone = phone) } }

    // Simulation Setters
    fun updateActivePaymentStep(step: String) { _uiState.update { it.copy(activePaymentStep = step) } }
    fun updatePhoneInput(phone: String) { _uiState.update { it.copy(phoneInput = phone) } }
    fun updateOtpInput(otp: String) { _uiState.update { it.copy(otpInput = otp) } }
    fun updateCardNumber(num: String) { _uiState.update { it.copy(cardNumber = num) } }
    fun updateCardExpiry(expiry: String) { _uiState.update { it.copy(cardExpiry = expiry) } }
    fun updateCardCvv(cvv: String) { _uiState.update { it.copy(cardCvv = cvv) } }
    fun updateCardName(name: String) { _uiState.update { it.copy(cardName = name) } }
    fun updateSimulatedProgressMessage(msg: String) { _uiState.update { it.copy(simulatedProgressMessage = msg) } }

    fun initiateChapaPayment() {
        val state = _uiState.value
        if (state.property == null || state.user == null) return

        if (!state.isOnline) {
            _uiState.update { it.copy(isProcessing = false, error = OFFLINE_PAYMENT_MESSAGE) }
            return
        }

        if (!paymentDemoEnabled) {
            _uiState.update { it.copy(isProcessing = false, error = PAYMENT_UNAVAILABLE_MESSAGE) }
            return
        }

        _uiState.update {
            it.copy(
                isProcessing = false,
                error = null,
                showChapaGateway = true,
                activePaymentStep = "SELECT_METHOD",
                phoneInput = "",
                otpInput = "",
                cardNumber = "",
                cardExpiry = "",
                cardCvv = "",
                cardName = "",
                simulatedProgressMessage = ""
            )
        }
    }

    /**
     * Called when the demo gateway is closed. It never writes to Firestore and can never
     * mark a payment as paid. [success] only decides which local message the demo shows.
     */
    fun finalizeBookingStatus(success: Boolean) {
        if (!_uiState.value.showChapaGateway) return

        if (!paymentDemoEnabled) {
            _uiState.update { it.copy(showChapaGateway = false, error = PAYMENT_UNAVAILABLE_MESSAGE) }
            return
        }

        _uiState.update {
            it.copy(
                isProcessing = false,
                showChapaGateway = false,
                demoCompleted = success
            )
        }
    }

    fun resetDemoState() {
        _uiState.update { it.copy(demoCompleted = false) }
    }
}

data class CheckoutUiState(
    val property: Property? = null,
    val user: User? = null,
    val totalAmount: Int = 0,
    val email: String = "",
    val fullName: String = "",
    val phone: String = "",
    val isLoading: Boolean = false,
    val isProcessing: Boolean = false,
    val isOnline: Boolean = true,
    val showChapaGateway: Boolean = false,
    // True after the debug-only demo finishes. It is not a payment and no booking exists.
    val demoCompleted: Boolean = false,
    val error: String? = null,

    // Demo gateway fields
    val activePaymentStep: String = "SELECT_METHOD",
    val phoneInput: String = "",
    val otpInput: String = "",
    val cardNumber: String = "",
    val cardExpiry: String = "",
    val cardCvv: String = "",
    val cardName: String = "",
    val simulatedProgressMessage: String = ""
)

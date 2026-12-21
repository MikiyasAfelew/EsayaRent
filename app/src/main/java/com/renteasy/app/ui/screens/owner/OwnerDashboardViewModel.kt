package com.renteasy.app.ui.screens.owner

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.renteasy.app.domain.model.Property
import com.renteasy.app.domain.model.PropertyStatus
import com.renteasy.app.domain.repository.AuthRepository
import com.renteasy.app.domain.repository.PropertyRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import com.renteasy.app.domain.model.Booking
import com.renteasy.app.domain.model.BookingStatus
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class OwnerDashboardViewModel @Inject constructor(
    private val propertyRepository: PropertyRepository,
    private val bookingRepository: com.renteasy.app.domain.repository.BookingRepository,
    private val authRepository: AuthRepository
) : ViewModel() {

    private val currentUser = authRepository.currentUser

    val ownerName: StateFlow<String> = currentUser.map { user ->
        user?.fullName ?: "Owner"
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "Owner")

    val verificationLevel: StateFlow<com.renteasy.app.domain.model.UserVerificationLevel> = currentUser.map { user ->
        user?.verificationLevel ?: com.renteasy.app.domain.model.UserVerificationLevel.BASIC
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), com.renteasy.app.domain.model.UserVerificationLevel.BASIC)

    // Single shared Firestore listener per collection for this ViewModel
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val ownerBookings: StateFlow<List<Booking>> = currentUser
        .flatMapLatest { user ->
            if (user == null) flowOf(emptyList())
            else bookingRepository.getBookingsByOwner(user.id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pendingBookings: StateFlow<List<Booking>> = ownerBookings
        .map { list -> list.filter { it.status == BookingStatus.PENDING } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val acceptedBookings: StateFlow<List<Booking>> = ownerBookings
        .map { list -> list.filter { it.status == BookingStatus.CONFIRMED } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val totalEarnings: StateFlow<Int> = ownerBookings
        .map { bookings ->
            val gross = bookings.filter {
                (it.status == BookingStatus.CONFIRMED || it.status == BookingStatus.COMPLETED) &&
                    it.paymentStatus == com.renteasy.app.domain.model.PaymentStatus.SUCCESS
            }.sumOf { it.totalPrice }
            // Deduct 3% RentEasy system cut — owner receives 97%
            (gross * 0.97).toInt()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val ownerProperties: StateFlow<List<Property>> = currentUser
        .flatMapLatest { user ->
            if (user == null) flowOf(emptyList())
            else propertyRepository.getPropertiesByOwner(user.id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val occupancyRate: StateFlow<Int> = combine(ownerProperties, ownerBookings) { properties, bookings ->
        val listedProps = properties.filter {
            it.status == PropertyStatus.APPROVED ||
                it.status == PropertyStatus.AVAILABLE ||
                it.status == PropertyStatus.RESERVED ||
                it.status == PropertyStatus.RENTED
        }
        if (listedProps.isEmpty()) 0
        else {
            val activeBookedPropIds = bookings
                .filter { it.status == BookingStatus.COMPLETED }
                .map { it.propertyId }
                .toSet()
            val occupiedCount = listedProps.count {
                it.status == PropertyStatus.RESERVED ||
                    it.status == PropertyStatus.RENTED ||
                    it.id in activeBookedPropIds
            }
            (occupiedCount * 100) / listedProps.size
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    private val _busyBookingId = MutableStateFlow<String?>(null)
    val busyBookingId: StateFlow<String?> = _busyBookingId.asStateFlow()

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    fun consumeActionMessage() {
        _actionMessage.value = null
    }

    /** Step 1: accept request (in progress); property stays visible until reserved. */
    fun acceptBooking(bookingId: String) {
        updateBooking(bookingId, BookingStatus.CONFIRMED, "Booking accepted — now in progress.")
    }

    /** Step 2: once the renter takes the home, mark it reserved and hide it from renters. */
    fun markBookingReserved(bookingId: String) {
        updateBooking(bookingId, BookingStatus.COMPLETED, "Home marked as reserved and hidden from renters.")
    }

    fun rejectBooking(bookingId: String) {
        updateBooking(bookingId, BookingStatus.CANCELLED, "Booking request declined.")
    }

    private fun updateBooking(bookingId: String, status: BookingStatus, successMessage: String) {
        if (_busyBookingId.value != null) return
        viewModelScope.launch {
            _busyBookingId.value = bookingId
            val result = bookingRepository.updateBookingStatus(id = bookingId, status = status)
            _busyBookingId.value = null
            _actionMessage.value = result.fold(
                onSuccess = { successMessage },
                onFailure = { it.message ?: "Could not update booking request." }
            )
        }
    }

    fun deleteProperty(propertyId: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val result = propertyRepository.deleteProperty(propertyId)
            onResult(result.isSuccess)
        }
    }

    fun updateProperty(property: Property, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val result = propertyRepository.updateProperty(property)
            onResult(result.isSuccess)
        }
    }

    val pendingCount: StateFlow<Int> = ownerProperties.map { list ->
        list.count {
            it.status == PropertyStatus.DRAFT ||
                it.status == PropertyStatus.PENDING ||
                it.status == PropertyStatus.PENDING_REVIEW ||
                it.status == PropertyStatus.CHANGES_REQUESTED
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val approvedCount: StateFlow<Int> = ownerProperties.map { list ->
        list.count { it.status == PropertyStatus.APPROVED || it.status == PropertyStatus.AVAILABLE }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)
}

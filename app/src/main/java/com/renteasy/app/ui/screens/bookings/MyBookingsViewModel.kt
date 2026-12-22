package com.renteasy.app.ui.screens.bookings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.renteasy.app.domain.model.Booking
import com.renteasy.app.domain.model.BookingStatus
import com.renteasy.app.domain.repository.AuthRepository
import com.renteasy.app.domain.repository.BookingRepository
import com.renteasy.app.domain.repository.DUPLICATE_REVIEW_MESSAGE
import com.renteasy.app.domain.repository.ReviewRepository
import com.renteasy.app.domain.repository.ReviewResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

const val REVIEW_INVALID_RATING_MESSAGE = "Choose a rating between 1 and 5 stars."
const val REVIEW_SIGN_IN_MESSAGE = "Please sign in to review your stay."
const val REVIEW_GENERIC_ERROR = "We couldn't submit your review. Please try again."
const val REVIEW_COMMENT_MAX_LENGTH = 1_000

/** State of the single review dialog currently open on My Bookings. */
data class ReviewDialogState(
    val bookingId: String,
    val propertyId: String,
    val propertyTitle: String,
    val rating: Int = 5,
    val comment: String = "",
    val isSubmitting: Boolean = false,
    val isSuccess: Boolean = false,
    val isDuplicate: Boolean = false,
    val error: String? = null
)

@HiltViewModel
class MyBookingsViewModel @Inject constructor(
    private val bookingRepository: BookingRepository,
    private val authRepository: AuthRepository,
    private val reviewRepository: ReviewRepository
) : ViewModel() {

    val currentUser = authRepository.currentUser

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val renterBookings: StateFlow<List<Booking>> = currentUser
        .flatMapLatest { user ->
            if (user == null) flowOf(emptyList())
            else bookingRepository.getBookingsByRenter(user.id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _reviewDialog = MutableStateFlow<ReviewDialogState?>(null)
    val reviewDialog: StateFlow<ReviewDialogState?> = _reviewDialog.asStateFlow()

    /**
     * Booking IDs with a persisted review, merged with successful in-session submissions so the
     * action stays disabled after an app restart.
     */
    private val _reviewedBookingIds = MutableStateFlow<Set<String>>(emptySet())
    val reviewedBookingIds: StateFlow<Set<String>> = _reviewedBookingIds.asStateFlow()

    init {
        viewModelScope.launch {
            combine(currentUser, renterBookings) { user, bookings -> user to bookings }
                .collectLatest { (user, bookings) ->
                    if (user == null) {
                        _reviewedBookingIds.value = emptySet()
                        return@collectLatest
                    }
                    val completed = bookings.filter {
                        it.status == BookingStatus.COMPLETED && it.userId == user.id
                    }
                    if (completed.isEmpty()) return@collectLatest

                    val persisted = reviewRepository.getReviewedBookingIds(user.id, completed)
                    if (persisted.isNotEmpty()) {
                        _reviewedBookingIds.update { it + persisted }
                    }
                }
        }
    }

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    fun clearActionMessage() {
        _actionMessage.value = null
    }

    fun cancelBooking(bookingId: String) {
        viewModelScope.launch {
            val result = bookingRepository.updateBookingStatus(
                id = bookingId,
                status = BookingStatus.CANCELLED
            )
            _actionMessage.value = if (result.isSuccess) {
                "Booking cancelled."
            } else {
                result.exceptionOrNull()?.message ?: "Could not cancel booking."
            }
        }
    }

    /**
     * Eligibility is enforced by the Worker as well; the UI hides the action for non-completed
     * stays and bookings that do not belong to the signed-in renter.
     */
    fun isReviewEligible(booking: Booking): Boolean {
        val user = currentUser.value ?: return false
        return booking.status == BookingStatus.COMPLETED && booking.userId == user.id
    }

    fun openReviewDialog(booking: Booking) {
        if (!isReviewEligible(booking)) return
        if (booking.id in _reviewedBookingIds.value) return
        if (_reviewDialog.value != null) return
        _reviewDialog.value = ReviewDialogState(
            bookingId = booking.id,
            propertyId = booking.propertyId,
            propertyTitle = booking.propertyTitle
        )
    }

    fun updateReviewRating(rating: Int) {
        val dialog = _reviewDialog.value ?: return
        if (dialog.isSubmitting || dialog.isSuccess || dialog.isDuplicate) return
        if (rating !in 1..5) return
        _reviewDialog.value = dialog.copy(rating = rating, error = null)
    }

    fun updateReviewComment(comment: String) {
        val dialog = _reviewDialog.value ?: return
        if (dialog.isSubmitting || dialog.isSuccess || dialog.isDuplicate) return
        _reviewDialog.value = dialog.copy(
            comment = comment.take(REVIEW_COMMENT_MAX_LENGTH),
            error = null
        )
    }

    fun dismissReviewDialog() {
        if (_reviewDialog.value?.isSubmitting == true) return
        _reviewDialog.value = null
    }

    fun submitReview() {
        val dialog = _reviewDialog.value ?: return
        if (dialog.isSubmitting || dialog.isSuccess || dialog.isDuplicate) return
        if (dialog.rating !in 1..5) {
            _reviewDialog.value = dialog.copy(error = REVIEW_INVALID_RATING_MESSAGE)
            return
        }
        if (currentUser.value == null) {
            _reviewDialog.value = dialog.copy(error = REVIEW_SIGN_IN_MESSAGE)
            return
        }
        if (dialog.bookingId in _reviewedBookingIds.value) {
            _reviewDialog.value = dialog.copy(
                isDuplicate = true,
                error = DUPLICATE_REVIEW_MESSAGE
            )
            return
        }

        _reviewDialog.value = dialog.copy(isSubmitting = true, error = null)
        viewModelScope.launch {
            val result = reviewRepository.submitReview(
                propertyId = dialog.propertyId,
                bookingId = dialog.bookingId,
                rating = dialog.rating,
                comment = dialog.comment.trim()
            )
            val current = _reviewDialog.value
            if (current == null || current.bookingId != dialog.bookingId) return@launch

            when (result) {
                is ReviewResult.Success -> {
                    _reviewedBookingIds.update { it + dialog.bookingId }
                    _reviewDialog.value = current.copy(
                        isSubmitting = false,
                        isSuccess = true,
                        error = null
                    )
                }
                is ReviewResult.Failure -> {
                    val duplicate = result.code == "ALREADY_REVIEWED"
                    if (duplicate) {
                        _reviewedBookingIds.update { it + dialog.bookingId }
                    }
                    _reviewDialog.value = current.copy(
                        isSubmitting = false,
                        isSuccess = false,
                        isDuplicate = duplicate,
                        error = if (duplicate) {
                            DUPLICATE_REVIEW_MESSAGE
                        } else {
                            result.message.takeIf { it.isNotBlank() } ?: REVIEW_GENERIC_ERROR
                        }
                    )
                }
            }
        }
    }
}

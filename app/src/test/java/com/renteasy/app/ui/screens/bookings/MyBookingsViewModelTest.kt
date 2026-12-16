package com.renteasy.app.ui.screens.bookings

import com.renteasy.app.domain.model.Booking
import com.renteasy.app.domain.model.BookingStatus
import com.renteasy.app.domain.model.Review
import com.renteasy.app.domain.model.User
import com.renteasy.app.domain.model.UserVerificationLevel
import com.renteasy.app.domain.repository.AuthRepository
import com.renteasy.app.domain.repository.BookingRepository
import com.renteasy.app.domain.repository.DUPLICATE_REVIEW_MESSAGE
import com.renteasy.app.domain.repository.RatingSummary
import com.renteasy.app.domain.repository.ReviewPage
import com.renteasy.app.domain.repository.ReviewRepository
import com.renteasy.app.domain.repository.ReviewResult
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MyBookingsViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val authRepository = FakeAuthRepository()
    private val bookingRepository = FakeBookingRepository()
    private val reviewRepository = FakeReviewRepository()
    private val createdViewModels = mutableListOf<MyBookingsViewModel>()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        createdViewModels.forEach { it.viewModelScope.cancel() }
        Dispatchers.resetMain()
    }

    private fun createViewModel(): MyBookingsViewModel =
        MyBookingsViewModel(bookingRepository, authRepository, reviewRepository)
            .also { createdViewModels += it }

    @Test
    fun `completed own booking opens the dialog and submits exactly once`() = runTest(dispatcher) {
        val vm = createViewModel()
        val booking = completedBooking()
        reviewRepository.enqueue(ReviewResult.Success(review(booking)))
        assertTrue(vm.isReviewEligible(booking))

        vm.openReviewDialog(booking)
        assertEquals(booking.id, vm.reviewDialog.value?.bookingId)
        assertEquals(5, vm.reviewDialog.value?.rating)

        vm.updateReviewRating(4)
        vm.updateReviewComment("  Lovely stay  ")
        vm.submitReview()
        advanceUntilIdle()

        val state = vm.reviewDialog.value
        assertEquals(4, state?.rating)
        assertTrue(state?.isSuccess == true)
        assertFalse(state?.isSubmitting == true)
        assertTrue(booking.id in vm.reviewedBookingIds.value)
        assertEquals(
            listOf(
                FakeReviewRepository.Call(
                    propertyId = booking.propertyId,
                    bookingId = booking.id,
                    rating = 4,
                    comment = "Lovely stay"
                )
            ),
            reviewRepository.calls
        )

        vm.submitReview()
        advanceUntilIdle()
        assertEquals(1, reviewRepository.calls.size)

        vm.dismissReviewDialog()
        assertNull(vm.reviewDialog.value)
    }

    @Test
    fun `non-completed bookings and other renters bookings cannot be reviewed`() = runTest(dispatcher) {
        val vm = createViewModel()

        val pending = completedBooking(status = BookingStatus.CONFIRMED)
        assertFalse(vm.isReviewEligible(pending))
        vm.openReviewDialog(pending)
        assertNull(vm.reviewDialog.value)

        val anotherRenter = completedBooking(userId = "another-user")
        assertFalse(vm.isReviewEligible(anotherRenter))
        vm.openReviewDialog(anotherRenter)
        assertNull(vm.reviewDialog.value)

        assertEquals(0, reviewRepository.calls.size)
    }

    @Test
    fun `duplicate failure is clear and cannot be retried`() = runTest(dispatcher) {
        val vm = createViewModel()
        val booking = completedBooking()
        reviewRepository.enqueue(
            ReviewResult.Failure("ALREADY_REVIEWED", "Already reviewed.")
        )

        vm.openReviewDialog(booking)
        vm.submitReview()
        advanceUntilIdle()

        val state = vm.reviewDialog.value
        assertEquals(DUPLICATE_REVIEW_MESSAGE, state?.error)
        assertTrue(state?.isDuplicate == true)
        assertFalse(state?.isSubmitting == true)
        assertTrue(booking.id in vm.reviewedBookingIds.value)

        vm.submitReview()
        advanceUntilIdle()
        assertEquals(1, reviewRepository.calls.size)
    }

    @Test
    fun `network failure keeps the dialog open and retry succeeds`() = runTest(dispatcher) {
        val vm = createViewModel()
        val booking = completedBooking()
        reviewRepository.enqueue(
            ReviewResult.Failure(
                code = "NETWORK",
                message = "We couldn't reach the review service.",
                retryable = true
            ),
            ReviewResult.Success(review(booking))
        )

        vm.openReviewDialog(booking)
        vm.submitReview()
        advanceUntilIdle()

        assertEquals("We couldn't reach the review service.", vm.reviewDialog.value?.error)
        assertFalse(vm.reviewDialog.value?.isSuccess == true)
        assertFalse(vm.reviewDialog.value?.isDuplicate == true)
        assertFalse(booking.id in vm.reviewedBookingIds.value)

        vm.submitReview()
        advanceUntilIdle()

        assertTrue(vm.reviewDialog.value?.isSuccess == true)
        assertTrue(booking.id in vm.reviewedBookingIds.value)
        assertEquals(2, reviewRepository.calls.size)
    }

    @Test
    fun `persisted reviews disable the action after an app restart`() = runTest(dispatcher) {
        val booking = completedBooking()
        bookingRepository.bookings.value = listOf(booking)
        reviewRepository.persistedReviewed = setOf(booking.id)

        val vm = createViewModel()
        advanceUntilIdle()

        assertTrue(booking.id in vm.reviewedBookingIds.value)
        vm.openReviewDialog(booking)
        assertNull(vm.reviewDialog.value)
        assertEquals(0, reviewRepository.calls.size)
    }

    @Test
    fun `comment input is bounded to the server limit`() = runTest(dispatcher) {
        val vm = createViewModel()
        vm.openReviewDialog(completedBooking())

        vm.updateReviewComment("x".repeat(REVIEW_COMMENT_MAX_LENGTH + 50))

        assertEquals(REVIEW_COMMENT_MAX_LENGTH, vm.reviewDialog.value?.comment?.length)
    }

    private fun completedBooking(
        status: BookingStatus = BookingStatus.COMPLETED,
        userId: String = USER.id
    ) = Booking(
        id = "booking-1",
        propertyId = "property-1",
        propertyTitle = "Bole Villa",
        propertyImageUrl = "",
        userId = userId,
        ownerId = "owner-1",
        startDate = 1_700_000_000_000L,
        endDate = 1_702_000_000_000L,
        totalPrice = 45_000,
        status = status
    )

    private fun review(booking: Booking) = Review(
        id = "review-1",
        bookingId = booking.id,
        propertyId = booking.propertyId,
        userId = booking.userId,
        userName = USER.fullName,
        rating = 4,
        comment = "Lovely stay"
    )

    private class FakeBookingRepository : BookingRepository {
        val bookings = MutableStateFlow<List<Booking>>(emptyList())
        val statusUpdates = mutableListOf<Pair<String, BookingStatus>>()

        override fun getBookingsByRenter(renterId: String): Flow<List<Booking>> = bookings
        override fun getBookingsByOwner(ownerId: String): Flow<List<Booking>> = flowOf(emptyList())
        override fun getBookingById(id: String): Flow<Booking?> = flowOf(null)
        override suspend fun updateBookingStatus(id: String, status: BookingStatus): Result<Unit> {
            statusUpdates += id to status
            return Result.success(Unit)
        }
    }

    private class FakeAuthRepository : AuthRepository {
        override val currentUser: StateFlow<User?> = MutableStateFlow(USER)
        override val hasUserSession: Boolean = true
        override suspend fun signIn(email: String, password: String): Result<Unit> = error("not used")
        override suspend fun signUp(fullName: String, email: String, phone: String, password: String, isOwner: Boolean): Result<Unit> = error("not used")
        override suspend fun sendPasswordResetEmail(email: String): Result<Unit> = error("not used")
        override suspend fun sendEmailVerification(): Result<Unit> = error("not used")
        override suspend fun isEmailVerified(): Boolean = true
        override suspend fun updateProfile(fullName: String, phone: String, location: String): Result<Unit> = error("not used")
        override suspend fun uploadAvatar(uri: String): Result<String> = error("not used")
        override suspend fun updateVerificationLevel(level: UserVerificationLevel): Result<Unit> = error("not used")
        override suspend fun signOut() = Unit
    }

    private class FakeReviewRepository : ReviewRepository {
        data class Call(
            val propertyId: String,
            val bookingId: String,
            val rating: Int,
            val comment: String
        )

        val calls = mutableListOf<Call>()
        private val responses = ArrayDeque<ReviewResult<Review>>()
        var persistedReviewed: Set<String> = emptySet()

        fun enqueue(vararg results: ReviewResult<Review>) {
            responses.addAll(results)
        }

        override suspend fun submitReview(
            propertyId: String,
            bookingId: String,
            rating: Int,
            comment: String
        ): ReviewResult<Review> {
            calls += Call(propertyId, bookingId, rating, comment)
            return responses.removeFirstOrNull()
                ?: ReviewResult.Failure("NO_RESPONSE", "No queued review response")
        }

        override fun observeReviews(propertyId: String, limit: Int): Flow<ReviewPage> =
            flowOf(ReviewPage(emptyList(), hasMore = false))

        override fun observeRatingSummary(propertyId: String): Flow<RatingSummary?> =
            flowOf(null)

        override suspend fun getAverageRating(propertyId: String): ReviewResult<RatingSummary> =
            ReviewResult.Success(RatingSummary())

        override suspend fun getReviewedBookingIds(
            userId: String,
            bookings: List<Booking>
        ): Set<String> = persistedReviewed
    }

    private companion object {
        val USER = User(
            id = "user-1",
            fullName = "Test Renter",
            phone = "0911000000",
            email = "renter@example.com"
        )
    }
}

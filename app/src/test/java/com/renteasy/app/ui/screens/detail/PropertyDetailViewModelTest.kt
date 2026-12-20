package com.renteasy.app.ui.screens.detail

import androidx.lifecycle.viewModelScope
import com.renteasy.app.data.FavoritesManager
import com.renteasy.app.data.api.ListingPaymentApi
import com.renteasy.app.data.dto.ApiEnvelope
import com.renteasy.app.data.dto.CancelListingDto
import com.renteasy.app.data.dto.FreeBookingRequest
import com.renteasy.app.data.dto.FreeBookingResponseDto
import com.renteasy.app.data.dto.ListingPaymentIntentDto
import com.renteasy.app.data.dto.ListingPaymentIntentRequest
import com.renteasy.app.data.dto.ListingPaymentStatusDto
import com.renteasy.app.data.dto.PriceAdjustmentDto
import com.renteasy.app.data.dto.PriceAdjustmentRequest
import com.renteasy.app.data.dto.ResubmitListingDto
import com.renteasy.app.data.local.FavoriteDao
import com.renteasy.app.data.local.FavoriteEntity
import com.renteasy.app.data.network.IdTokenProvider
import com.renteasy.app.data.network.NetworkMonitor
import com.renteasy.app.data.repository.WorkerListingPaymentRepository
import com.renteasy.app.data.session.SessionProvider
import com.renteasy.app.domain.model.Booking
import com.renteasy.app.domain.model.BookingStatus
import com.renteasy.app.domain.model.Property
import com.renteasy.app.domain.model.PropertyCategory
import com.renteasy.app.domain.model.PropertyStatus
import com.renteasy.app.domain.model.Review
import com.renteasy.app.domain.repository.PropertyRepository
import com.renteasy.app.domain.repository.REVIEW_MAX_PAGE_SIZE
import com.renteasy.app.domain.repository.REVIEW_PAGE_SIZE
import com.renteasy.app.domain.repository.RatingSummary
import com.renteasy.app.domain.repository.ReviewPage
import com.renteasy.app.domain.repository.ReviewRepository
import com.renteasy.app.domain.repository.ReviewResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class PropertyDetailViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val createdViewModels = mutableListOf<PropertyDetailViewModel>()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        createdViewModels.forEach { it.viewModelScope.cancel() }
        Dispatchers.resetMain()
    }

    @Test
    fun `fresh server summary wins over cached property and loaded reviews`() {
        val server = RatingSummary(averageRating = 3.2f, reviewCount = 8)

        val resolved = resolveReviewSummary(
            serverSummary = server,
            cachedSummary = RatingSummary(averageRating = 4.9f, reviewCount = 25),
            loadedReviews = listOf(review(rating = 5))
        )

        assertEquals(server, resolved)
    }

    @Test
    fun `authoritative zero summary overrides a stale nonzero cache`() {
        val resolved = resolveReviewSummary(
            serverSummary = RatingSummary(averageRating = 0f, reviewCount = 0),
            cachedSummary = RatingSummary(averageRating = 4.9f, reviewCount = 25),
            loadedReviews = listOf(review(rating = 5))
        )

        assertEquals(RatingSummary(0f, 0), resolved)
    }

    @Test
    fun `cached summary bridges until fresh server data arrives`() {
        val cached = RatingSummary(averageRating = 4.5f, reviewCount = 12)

        val resolved = resolveReviewSummary(
            serverSummary = null,
            cachedSummary = cached,
            loadedReviews = listOf(review(rating = 5))
        )

        assertEquals(cached, resolved)
    }

    @Test
    fun `loaded reviews are only the last resort fallback`() {
        val resolved = resolveReviewSummary(
            serverSummary = null,
            cachedSummary = RatingSummary(),
            loadedReviews = listOf(review(rating = 4), review(rating = 5))
        )

        assertEquals(RatingSummary(averageRating = 4.5f, reviewCount = 2), resolved)
    }

    @Test
    fun `live rating summary replaces the cache and accepts later server updates`() =
        runTest(dispatcher) {
            val reviewRepository = FakeReviewRepository()
            val viewModel = createViewModel(reviewRepository)
            val collectJob = launch(UnconfinedTestDispatcher(testScheduler)) {
                viewModel.ratingSummary.collect { }
            }

            viewModel.setPropertyId("property-1")
            advanceUntilIdle()
            assertNull(viewModel.ratingSummary.value)

            reviewRepository.ratingSummary.value = RatingSummary(3.5f, 2)
            advanceUntilIdle()
            assertEquals(RatingSummary(3.5f, 2), viewModel.ratingSummary.value)

            reviewRepository.ratingSummary.value = RatingSummary(4.1f, 3)
            advanceUntilIdle()
            assertEquals(RatingSummary(4.1f, 3), viewModel.ratingSummary.value)

            collectJob.cancel()
        }

    @Test
    fun `review listener errors become a retryable error state`() = runTest(dispatcher) {
        val reviewRepository = FakeReviewRepository(failFirstPage = true)
        val viewModel = createViewModel(reviewRepository)

        viewModel.setPropertyId("property-1")
        advanceUntilIdle()

        assertEquals(
            "expected Error but was ${viewModel.reviews.value}",
            true,
            viewModel.reviews.value is ReviewsUiState.Error
        )
        assertEquals(
            REVIEWS_LOAD_ERROR,
            (viewModel.reviews.value as ReviewsUiState.Error).message
        )
        assertEquals(1, reviewRepository.reviewSubscriptions)


        viewModel.retryReviews()
        advanceUntilIdle()

        val loaded = viewModel.reviews.value as ReviewsUiState.Loaded
        assertEquals(listOf("review-1"), loaded.reviews.map { it.id })
        assertEquals(2, reviewRepository.reviewSubscriptions)
    }

    @Test
    fun `load more grows the window up to the hard cap`() = runTest(dispatcher) {
        val reviewRepository = FakeReviewRepository(hasMore = true)
        val viewModel = createViewModel(reviewRepository)

        viewModel.setPropertyId("property-1")
        advanceUntilIdle()
        assertEquals(listOf(REVIEW_PAGE_SIZE), reviewRepository.requestedLimits)
        assertEquals(
            true,
            (viewModel.reviews.value as ReviewsUiState.Loaded).hasMore
        )

        viewModel.loadMoreReviews()
        advanceUntilIdle()
        assertEquals(
            listOf(REVIEW_PAGE_SIZE, REVIEW_PAGE_SIZE * 2),
            reviewRepository.requestedLimits
        )

        repeat(20) {
            viewModel.loadMoreReviews()
            advanceUntilIdle()
        }
        assertEquals(REVIEW_MAX_PAGE_SIZE, reviewRepository.requestedLimits.last())
        assertEquals(
            true,
            reviewRepository.requestedLimits.all { it <= REVIEW_MAX_PAGE_SIZE }
        )
    }

    private fun createViewModel(
        reviewRepository: FakeReviewRepository = FakeReviewRepository()
    ): PropertyDetailViewModel {
        val favoritesManager = FavoritesManager(
            favoriteDao = FakeFavoriteDao(),
            sessionProvider = FakeSessionProvider(),
            ioDispatcher = UnconfinedTestDispatcher()
        )
        return PropertyDetailViewModel(
            repository = FakePropertyRepository(),
            favoritesManager = favoritesManager,
            reviewRepository = reviewRepository,
            listingPaymentRepository = WorkerListingPaymentRepository(
                api = FakeListingPaymentApi(),
                tokenProvider = FakeIdTokenProvider()
            ),
            networkMonitor = FakeNetworkMonitor()
        ).also { createdViewModels += it }
    }

    private fun review(rating: Int) = Review(
        id = "review-$rating-$rating",
        bookingId = "booking-$rating",
        propertyId = "property-1",
        userId = "user-$rating",
        userName = "Renter",
        rating = rating,
        comment = "Comment"
    )

    private class FakeReviewRepository(
        private val failFirstPage: Boolean = false,
        private val hasMore: Boolean = false
    ) : ReviewRepository {
        val ratingSummary = MutableStateFlow<RatingSummary?>(null)
        var reviewSubscriptions = 0
        val requestedLimits = mutableListOf<Int>()

        override suspend fun submitReview(
            propertyId: String,
            bookingId: String,
            rating: Int,
            comment: String
        ): ReviewResult<Review> = ReviewResult.Failure("NOT_USED", "Not used")

        override fun observeReviews(propertyId: String, limit: Int): Flow<ReviewPage> {
            reviewSubscriptions++
            requestedLimits += limit
            return if (failFirstPage && reviewSubscriptions == 1) {
                flow { throw IOException("review listener failed") }
            } else {
                flowOf(
                    ReviewPage(
                        reviews = listOf(
                            Review(
                                id = "review-1",
                                bookingId = "booking-1",
                                propertyId = "property-1",
                                userId = "user-1",
                                rating = 5,
                                comment = "Great"
                            )
                        ),
                        hasMore = hasMore
                    )
                )
            }
        }

        override fun observeRatingSummary(propertyId: String): Flow<RatingSummary?> =
            ratingSummary

        override suspend fun getAverageRating(propertyId: String): ReviewResult<RatingSummary> =
            ReviewResult.Success(RatingSummary())

        override suspend fun getReviewedBookingIds(
            userId: String,
            bookings: List<Booking>
        ): Set<String> = emptySet()
    }

    private class FakePropertyRepository : PropertyRepository {
        override val isOffline: StateFlow<Boolean> = MutableStateFlow(false)
        override val lastSynced: StateFlow<Long?> = MutableStateFlow(null)

        override fun getProperties(): Flow<List<Property>> = flowOf(listOf(property()))
        override fun getPropertiesByStatus(status: PropertyStatus): Flow<List<Property>> =
            flowOf(listOf(property()))
        override fun getPropertyById(id: String): Flow<Property?> = flowOf(property())
        override fun getPropertiesByOwner(ownerId: String): Flow<List<Property>> =
            flowOf(listOf(property()))
        override suspend fun addProperty(property: Property): Result<Unit> = Result.success(Unit)
        override suspend fun deleteProperty(id: String): Result<Unit> = Result.success(Unit)
        override suspend fun updateProperty(property: Property): Result<Unit> = Result.success(Unit)
    }

    private class FakeFavoriteDao : FavoriteDao {
        override fun observeIds(userId: String): Flow<List<String>> = flowOf(emptyList())
        override suspend fun getAll(userId: String): List<FavoriteEntity> = emptyList()
        override suspend fun isFavorite(userId: String, propertyId: String): Boolean = false
        override suspend fun insert(favorite: FavoriteEntity) = Unit
        override suspend fun delete(userId: String, propertyId: String) = Unit
        override suspend fun clearForUser(userId: String) = Unit
        override suspend fun clearAll() = Unit
        override suspend fun count(): Int = 0
    }

    private class FakeSessionProvider : SessionProvider {
        override val userId: StateFlow<String?> = MutableStateFlow("user-1")
    }

    private class FakeNetworkMonitor : NetworkMonitor {
        override val isOnline: StateFlow<Boolean> = MutableStateFlow(true)
    }

    private class FakeIdTokenProvider : IdTokenProvider {
        override suspend fun idToken(forceRefresh: Boolean): String? = null
    }

    private class FakeListingPaymentApi : ListingPaymentApi {
        override suspend fun createListingPaymentIntent(
            authorization: String,
            request: ListingPaymentIntentRequest
        ): ApiEnvelope<ListingPaymentIntentDto> = error("not used")

        override suspend fun getListingPaymentStatus(
            authorization: String,
            txRef: String
        ): ApiEnvelope<ListingPaymentStatusDto> = error("not used")

        override suspend fun adjustListingPrice(
            authorization: String,
            propertyId: String,
            request: PriceAdjustmentRequest
        ): ApiEnvelope<PriceAdjustmentDto> = error("not used")

        override suspend fun cancelListing(
            authorization: String,
            propertyId: String
        ): ApiEnvelope<CancelListingDto> = error("not used")

        override suspend fun resubmitListing(
            authorization: String,
            propertyId: String
        ): ApiEnvelope<ResubmitListingDto> = error("not used")

        override suspend fun createFreeBookingRequest(
            authorization: String,
            request: FreeBookingRequest
        ): ApiEnvelope<FreeBookingResponseDto> = error("not used")
    }

    private companion object {
        fun property() = Property(
            id = "property-1",
            title = "Bole Villa",
            location = "Bole, Addis Ababa",
            district = "Bole",
            pricePerMonth = 45_000,
            images = listOf("https://example.com/property.jpg"),
            category = PropertyCategory.HOUSE,
            status = PropertyStatus.APPROVED,
            averageRating = 4.9f,
            reviewCount = 25
        )
    }
}

package com.renteasy.app.ui.screens.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.renteasy.app.data.FavoritesManager
import com.renteasy.app.data.network.NetworkMonitor
import com.renteasy.app.data.repository.WorkerListingPaymentRepository
import com.renteasy.app.domain.model.Property
import com.renteasy.app.domain.model.Review
import com.renteasy.app.domain.repository.PropertyRepository
import com.renteasy.app.domain.repository.REVIEW_MAX_PAGE_SIZE
import com.renteasy.app.domain.repository.REVIEW_PAGE_SIZE
import com.renteasy.app.domain.repository.RatingSummary
import com.renteasy.app.domain.repository.ReviewRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

const val REVIEWS_LOAD_ERROR =
    "We couldn't load reviews. Check your connection and try again."

/** Distinct states so a failed listener is never rendered as an empty review list. */
sealed interface ReviewsUiState {
    data object Loading : ReviewsUiState
    data class Loaded(
        val reviews: List<Review>,
        val hasMore: Boolean,
        val isLoadingMore: Boolean = false
    ) : ReviewsUiState
    data class Error(val message: String = REVIEWS_LOAD_ERROR) : ReviewsUiState
}

/**
 * The fresh server aggregate always wins, including an authoritative zero. Cached property
 * values are only a bridge until the live property-document snapshot arrives; the review list
 * remains a last-resort fallback because it can be partial.
 */
internal fun resolveReviewSummary(
    serverSummary: RatingSummary?,
    cachedSummary: RatingSummary,
    loadedReviews: List<Review>
): RatingSummary = serverSummary
    ?: cachedSummary.takeIf { it.hasReviews }
    ?: RatingSummary.fromReviews(loadedReviews)

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@HiltViewModel
class PropertyDetailViewModel @Inject constructor(
    private val repository: PropertyRepository,
    private val favoritesManager: FavoritesManager,
    private val reviewRepository: ReviewRepository,
    private val listingPaymentRepository: WorkerListingPaymentRepository,
    networkMonitor: NetworkMonitor
) : ViewModel() {

    val isOnline: StateFlow<Boolean> = networkMonitor.isOnline

    private val _propertyId = MutableStateFlow<String?>(null)

    val property: StateFlow<Property?> = _propertyId
        .filterNotNull()
        .flatMapLatest { id -> repository.getPropertyById(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val isFavourite: StateFlow<Boolean> = _propertyId
        .filterNotNull()
        .flatMapLatest { id ->
            favoritesManager.favoriteIds.map { it.contains(id) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    private val _reviews = MutableStateFlow<ReviewsUiState>(ReviewsUiState.Loading)
    val reviews: StateFlow<ReviewsUiState> = _reviews.asStateFlow()

    private val _reviewPageSize = MutableStateFlow(REVIEW_PAGE_SIZE)
    private val _reviewsRetry = MutableStateFlow(0)

    /**
     * Live aggregate from the property document itself. Cache-only snapshots are ignored; until
     * the server value arrives the screen falls back to the cached property and review list.
     */
    val ratingSummary: StateFlow<RatingSummary?> = _propertyId
        .filterNotNull()
        .flatMapLatest { id ->
            reviewRepository.observeRatingSummary(id)
                .onStart { emit(null) }
                .catch {
                    // The repository logs listener failures; keep the cached bridge visible.
                    emit(null)
                }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    init {
        viewModelScope.launch {
            combine(
                _propertyId.filterNotNull(),
                _reviewPageSize,
                _reviewsRetry
            ) { id, pageSize, retry -> Triple(id, pageSize, retry) }
                .collectLatest { (id, pageSize, _) ->
                    try {
                        reviewRepository.observeReviews(id, pageSize).collect { page ->
                            _reviews.value = ReviewsUiState.Loaded(
                                reviews = page.reviews,
                                hasMore = page.hasMore && pageSize < REVIEW_MAX_PAGE_SIZE
                            )
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (error: Exception) {
                        // The repository logs listener failures; surface a retry state.
                        _reviews.value = ReviewsUiState.Error()
                    }
                }
        }
    }

    fun setPropertyId(id: String) {
        if (_propertyId.value == id) return
        _reviews.value = ReviewsUiState.Loading
        _reviewPageSize.value = REVIEW_PAGE_SIZE
        _propertyId.value = id
    }

    fun loadMoreReviews() {
        val current = _reviews.value as? ReviewsUiState.Loaded ?: return
        if (!current.hasMore || current.isLoadingMore) return
        if (_reviewPageSize.value >= REVIEW_MAX_PAGE_SIZE) return

        _reviews.value = current.copy(isLoadingMore = true)
        _reviewPageSize.update { size ->
            (size + REVIEW_PAGE_SIZE).coerceAtMost(REVIEW_MAX_PAGE_SIZE)
        }
    }

    fun retryReviews() {
        if (_propertyId.value == null) return
        _reviews.value = ReviewsUiState.Loading
        _reviewsRetry.update { it + 1 }
    }

    fun toggleFavourite() {
        val id = _propertyId.value ?: return
        viewModelScope.launch { favoritesManager.toggleFavorite(id) }
    }

    /** Sends a free viewing/booking request for renters (no Chapa payment). */
    fun sendFreeBookingRequest(
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val id = _propertyId.value ?: return
        viewModelScope.launch {
            listingPaymentRepository.sendFreeBookingRequest(id)
                .onSuccess { onSuccess() }
                .onFailure { onError(it.message ?: "Could not send booking request.") }
        }
    }
}

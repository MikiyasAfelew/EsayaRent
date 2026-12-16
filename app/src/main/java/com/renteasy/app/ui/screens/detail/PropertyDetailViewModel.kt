package com.renteasy.app.ui.screens.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.renteasy.app.data.network.NetworkMonitor
import com.renteasy.app.domain.model.Property
import com.renteasy.app.domain.model.Review
import com.renteasy.app.domain.repository.PropertyRepository
import com.renteasy.app.domain.repository.RatingSummary
import com.renteasy.app.domain.repository.ReviewRepository
import com.renteasy.app.domain.repository.ReviewResult
import com.renteasy.app.data.FavoritesManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@HiltViewModel
class PropertyDetailViewModel @Inject constructor(
    private val repository: PropertyRepository,
    private val favoritesManager: FavoritesManager,
    private val reviewRepository: ReviewRepository,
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

    val reviews: StateFlow<List<Review>> = _propertyId
        .filterNotNull()
        .flatMapLatest { id -> reviewRepository.observeReviews(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _ratingSummary = MutableStateFlow<RatingSummary?>(null)
    val ratingSummary: StateFlow<RatingSummary?> = _ratingSummary.asStateFlow()

    fun setPropertyId(id: String) {
        val changed = _propertyId.value != id
        _propertyId.value = id
        if (!changed) return

        _ratingSummary.value = null
        viewModelScope.launch {
            when (val result = reviewRepository.getAverageRating(id)) {
                is ReviewResult.Success -> {
                    if (_propertyId.value == id) _ratingSummary.value = result.value
                }
                is ReviewResult.Failure -> Unit
            }
        }
    }

    fun toggleFavourite() {
        val id = _propertyId.value ?: return
        viewModelScope.launch { favoritesManager.toggleFavorite(id) }
    }
}

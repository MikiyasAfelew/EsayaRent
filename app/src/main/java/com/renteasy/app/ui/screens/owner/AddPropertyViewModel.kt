package com.renteasy.app.ui.screens.owner

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.renteasy.app.data.repository.WorkerListingPaymentRepository
import com.renteasy.app.domain.model.*
import com.renteasy.app.domain.repository.PropertyRepository
import com.renteasy.app.domain.repository.AuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.*
import javax.inject.Inject

@HiltViewModel
class AddPropertyViewModel @Inject constructor(
    private val propertyRepository: PropertyRepository,
    private val authRepository: AuthRepository,
    private val listingPaymentRepository: WorkerListingPaymentRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<AddPropertyUiState>(AddPropertyUiState())
    val uiState: StateFlow<AddPropertyUiState> = _uiState.asStateFlow()

    fun updateTitle(title: String) { _uiState.value = _uiState.value.copy(title = title) }
    fun updateDescription(description: String) { _uiState.value = _uiState.value.copy(description = description) }
    fun updateLocation(location: String) { _uiState.value = _uiState.value.copy(location = location) }

    /**
     * Approximate pins follow the district while the landlord types. An exact pin placed on the
     * map is intentionally left untouched when the district text changes.
     */
    fun updateDistrict(district: String) {
        val state = _uiState.value
        if (state.locationPrecision == LocationPrecision.EXACT) {
            _uiState.value = state.copy(district = district)
            return
        }
        val centroid = AddisAbabaGeo.districtCentroid(district)
        _uiState.value = state.copy(
            district = district,
            latitude = centroid?.latitude,
            longitude = centroid?.longitude,
            locationPrecision = centroid?.let { LocationPrecision.APPROXIMATE },
            locationError = null
        )
    }

    fun updatePrice(price: String) { _uiState.value = _uiState.value.copy(price = price) }
    fun updateCategory(category: PropertyCategory) { _uiState.value = _uiState.value.copy(category = category) }
    fun updateBedrooms(count: Int) { _uiState.value = _uiState.value.copy(bedrooms = count) }
    fun updateBathrooms(count: Int) { _uiState.value = _uiState.value.copy(bathrooms = count) }
    fun updateArea(area: String) { _uiState.value = _uiState.value.copy(areaM2 = area) }
    fun addImage(url: String) {
        addImages(listOf(url))
    }

    fun addImages(urls: List<String>) {
        val current = _uiState.value.images
        val remaining = MAX_IMAGES - current.size
        if (remaining <= 0 || urls.isEmpty()) return
        val toAdd = urls.take(remaining)
        _uiState.value = _uiState.value.copy(images = current + toAdd)
    }

    fun removeImage(url: String) {
        _uiState.value = _uiState.value.copy(images = _uiState.value.images - url)
    }

    /** Stores a map tap or device-located pin after validating the Addis Ababa bounds. */
    fun updateCoordinates(
        latitude: Double,
        longitude: Double,
        precision: String = LocationPrecision.EXACT
    ) {
        if (!AddisAbabaGeo.isWithinBounds(latitude, longitude)) {
            _uiState.value = _uiState.value.copy(
                locationError = AddisAbabaGeo.OUT_OF_BOUNDS_MESSAGE
            )
            return
        }
        _uiState.value = _uiState.value.copy(
            latitude = latitude,
            longitude = longitude,
            locationPrecision = if (precision == LocationPrecision.EXACT) {
                LocationPrecision.EXACT
            } else {
                LocationPrecision.APPROXIMATE
            },
            locationError = null
        )
    }

    /** Drops the exact pin and falls back to a district centroid. Used by the picker button. */
    fun useDistrictCentre(): Boolean {
        val district = _uiState.value.district
        if (district.isBlank()) {
            _uiState.value = _uiState.value.copy(
                locationError = "Enter a district first, then use its centre."
            )
            return false
        }
        val centroid = AddisAbabaGeo.approximateLocation(district)
        _uiState.value = _uiState.value.copy(
            latitude = centroid.latitude,
            longitude = centroid.longitude,
            locationPrecision = LocationPrecision.APPROXIMATE,
            locationError = null
        )
        return true
    }

    fun reportLocationError(message: String) {
        _uiState.value = _uiState.value.copy(locationError = message)
    }

    fun clearLocationError() {
        if (_uiState.value.locationError != null) {
            _uiState.value = _uiState.value.copy(locationError = null)
        }
    }

    fun submitProperty(onSuccess: (String) -> Unit) {
        val user = authRepository.currentUser.value ?: return

        viewModelScope.launch {
            val state = _uiState.value
            val parsedPrice = state.price.toIntOrNull() ?: 0
            if (parsedPrice <= 0) {
                _uiState.value = state.copy(
                    error = "Enter a valid monthly listing price before submitting."
                )
                return@launch
            }
            _uiState.value = state.copy(isLoading = true, error = null)

            val location = resolveLocation(state)
            val property = Property(
                id = UUID.randomUUID().toString(),
                title = state.title,
                location = state.location,
                district = state.district,
                pricePerMonth = parsedPrice,
                isVerified = false,
                status = PropertyStatus.DRAFT,
                listingPaymentStatus = "UNPAID",
                listingFeePaidTotal = 0,
                images = state.images.ifEmpty { listOf("https://images.unsplash.com/photo-1560518883-ce09059eeffa?auto=format&fit=crop&q=80&w=800") },
                category = state.category,
                bedrooms = state.bedrooms,
                bathrooms = state.bathrooms,
                areaM2 = state.areaM2.toIntOrNull() ?: 0,
                description = state.description,
                ownerId = user.id,
                ownerName = user.fullName,
                ownerAvatarUrl = user.avatarUrl, // persist owner's profile photo with the listing
                // Ratings are server-maintained aggregates; a new listing starts unreviewed.
                ownerRating = 0f,
                averageRating = 0f,
                reviewCount = 0,
                createdAt = System.currentTimeMillis(),
                latitude = location?.coordinate?.latitude,
                longitude = location?.coordinate?.longitude,
                locationPrecision = location?.precision
            )

            val result = propertyRepository.addProperty(property)
            if (result.isSuccess) {
                _uiState.value = _uiState.value.copy(isLoading = false)
                onSuccess(property.id)
            } else {
                _uiState.value = _uiState.value.copy(
                    error = result.exceptionOrNull()?.message,
                    isLoading = false
                )
            }
        }
    }

    /** Creates the one-time 3% Chapa checkout session for a saved DRAFT listing. */
    fun startListingPayment(
        propertyId: String,
        onCheckoutReady: (txRef: String, checkoutUrl: String, feeAmount: Int) -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            val result = listingPaymentRepository.createInitialPaymentIntent(propertyId)
            result.onSuccess { dto ->
                val txRef = dto.txRef
                val url = dto.checkoutUrl
                if (txRef != null && url != null) {
                    onCheckoutReady(txRef, url, dto.amount ?: 0)
                } else {
                    onError("Invalid payment response from server.")
                }
            }.onFailure { err ->
                onError(err.message ?: "Unable to start listing payment.")
            }
        }
    }

    /**
     * A landlord-confirmed pin wins. Otherwise known district centroids keep old-style listings on
     * the map; unknown districts without a pin leave coordinates null rather than faking a centre.
     */
    private fun resolveLocation(state: AddPropertyUiState): ResolvedLocation? {
        val latitude = state.latitude
        val longitude = state.longitude
        if (latitude != null &&
            longitude != null &&
            AddisAbabaGeo.isWithinBounds(latitude, longitude)
        ) {
            val exact = state.locationPrecision == LocationPrecision.EXACT
            return ResolvedLocation(
                coordinate = GeoCoordinate(latitude, longitude),
                precision = if (exact) LocationPrecision.EXACT else LocationPrecision.APPROXIMATE,
                isApproximate = !exact
            )
        }

        val centroid = AddisAbabaGeo.districtCentroid(state.district) ?: return null
        return ResolvedLocation(
            coordinate = centroid,
            precision = LocationPrecision.APPROXIMATE,
            isApproximate = true
        )
    }

    companion object {
        const val MAX_IMAGES = 4
    }
}

data class AddPropertyUiState(
    val title: String = "",
    val description: String = "",
    val location: String = "",
    val district: String = "",
    val price: String = "",
    val category: PropertyCategory = PropertyCategory.HOUSE,
    val bedrooms: Int = 1,
    val bathrooms: Int = 1,
    val areaM2: String = "",
    val images: List<String> = emptyList(),
    val latitude: Double? = null,
    val longitude: Double? = null,
    val locationPrecision: String? = null,
    val locationError: String? = null,
    val isLoading: Boolean = false,
    val error: String? = null
) {
    /** Preview of the one-time 3% listing fee; Worker computes the authoritative amount. */
    val listingFeePreviewEtb: Int
        get() {
            val parsed = price.toIntOrNull() ?: return 0
            if (parsed <= 0) return 0
            return kotlin.math.ceil(parsed * WorkerListingPaymentRepository.LISTING_FEE_RATE)
                .toInt()
                .coerceAtLeast(1)
        }

    val canPayAndPublish: Boolean
        get() = (price.toIntOrNull() ?: 0) > 0 && !isLoading
}

package com.renteasy.app.ui.screens.map

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.renteasy.app.domain.model.AddisAbabaGeo
import com.renteasy.app.domain.model.GeoCoordinate
import com.renteasy.app.domain.model.Property
import com.renteasy.app.domain.model.PropertyStatus
import com.renteasy.app.domain.repository.PropertyRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

const val MAP_LOAD_ERROR = "We couldn't load the map. Check your connection and try again."

/** A listing rendered on the map, including the centroid fallback used for old documents. */
data class MapPin(
    val property: Property,
    val coordinate: GeoCoordinate,
    val precision: String,
    val isApproximate: Boolean
)

/** Last camera position; kept in the ViewModel so rotation/backgrounding preserves the view. */
data class MapCamera(
    val latitude: Double,
    val longitude: Double,
    val zoom: Float
)

@HiltViewModel
class MapViewModel @Inject constructor(
    private val propertyRepository: PropertyRepository
) : ViewModel() {

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _selectedPropertyId = MutableStateFlow<String?>(null)
    private val _camera = MutableStateFlow<MapCamera?>(null)
    val camera: StateFlow<MapCamera?> = _camera.asStateFlow()

    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val refresh = MutableStateFlow(0)

    init {
        viewModelScope.launch {
            propertyRepository.listenerError.collect { error ->
                if (error != null) {
                    _errorMessage.value = MAP_LOAD_ERROR
                    _isLoading.value = false
                } else if (_errorMessage.value == MAP_LOAD_ERROR) {
                    _errorMessage.value = null
                }
            }
        }
    }

    /**
     * MVP map search filters the already-loaded public listings client-side. If the feed grows,
     * this should move to a geohash/range query served by the backend.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val allPins: StateFlow<List<MapPin>> = refresh
        .flatMapLatest {
            propertyRepository.getProperties()
                .onStart {
                    _isLoading.value = true
                    _errorMessage.value = null
                }
                .catch { error ->
                    Log.e(TAG, "Unable to load properties for the map", error)
                    _errorMessage.value = MAP_LOAD_ERROR
                    _isLoading.value = false
                    emit(emptyList())
                }
                .map { properties -> properties.mapNotNull(::toMapPin) }
                .onEach { _isLoading.value = false }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val hasMapPins: StateFlow<Boolean> = allPins
        .map { it.isNotEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val pins: StateFlow<List<MapPin>> = combine(allPins, _query) { pins, query ->
        if (query.isBlank()) pins else pins.filter { it.matches(query) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val selectedProperty: StateFlow<MapPin?> = combine(pins, _selectedPropertyId) { pins, id ->
        pins.firstOrNull { it.property.id == id } ?: pins.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun updateQuery(value: String) {
        _query.value = value.take(MAX_QUERY_LENGTH)
    }

    fun selectProperty(propertyId: String) {
        _selectedPropertyId.value = propertyId
    }

    fun updateCamera(latitude: Double, longitude: Double, zoom: Float) {
        if (!latitude.isFinite() || !longitude.isFinite()) return
        _camera.value = MapCamera(
            latitude = latitude,
            longitude = longitude,
            zoom = zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
        )
    }

    fun retry() {
        _errorMessage.value = null
        _isLoading.value = true
        refresh.update { it + 1 }
    }

    private fun toMapPin(property: Property): MapPin? {
        if (property.status != PropertyStatus.APPROVED &&
            property.status != PropertyStatus.AVAILABLE
        ) {
            return null
        }
        val resolved = AddisAbabaGeo.resolve(
            latitude = property.latitude,
            longitude = property.longitude,
            district = property.district,
            precision = property.locationPrecision
        ) ?: return null
        return MapPin(
            property = property,
            coordinate = resolved.coordinate,
            precision = resolved.precision,
            isApproximate = resolved.isApproximate
        )
    }

    private fun MapPin.matches(query: String): Boolean {
        val needle = query.trim()
        if (needle.isEmpty()) return true
        val property = property
        return property.title.contains(needle, ignoreCase = true) ||
            property.district.contains(needle, ignoreCase = true) ||
            property.location.contains(needle, ignoreCase = true) ||
            property.category.label.contains(needle, ignoreCase = true)
    }

    private companion object {
        const val TAG = "MapViewModel"
        const val MAX_QUERY_LENGTH = 80
        const val MIN_ZOOM = 10f
        const val MAX_ZOOM = 20f
    }
}

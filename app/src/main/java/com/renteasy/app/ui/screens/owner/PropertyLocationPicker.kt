package com.renteasy.app.ui.screens.owner

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocationCity
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import com.renteasy.app.domain.model.AddisAbabaGeo
import com.renteasy.app.domain.model.GeoCoordinate
import com.renteasy.app.domain.model.LocationPrecision
import com.renteasy.app.ui.screens.map.BindOsmMapLifecycle
import com.renteasy.app.ui.screens.map.OsmAttribution
import com.renteasy.app.ui.screens.map.rememberOsmMapView
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.overlay.FolderOverlay
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import java.util.Locale

/**
 * Add-property location picker: tap to drop an exact pin, use the device location, or fall back
 * to a district centroid. All pins are validated against the Addis Ababa bounds.
 */
@Composable
fun PropertyLocationPicker(
    latitude: Double?,
    longitude: Double?,
    district: String,
    precision: String?,
    errorMessage: String?,
    onLocationSelected: (latitude: Double, longitude: Double, precision: String) -> Unit,
    onError: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val currentOnLocationSelected by rememberUpdatedState(onLocationSelected)
    val currentOnError by rememberUpdatedState(onError)
    val currentDistrict by rememberUpdatedState(district)

    var localError by remember { mutableStateOf<String?>(null) }
    var locating by remember { mutableStateOf(false) }
    val requester = remember { CurrentLocationRequester() }

    val initialCenter = remember {
        if (latitude != null && longitude != null && AddisAbabaGeo.isWithinBounds(latitude, longitude)) {
            GeoCoordinate(latitude, longitude)
        } else {
            AddisAbabaGeo.districtCentroid(district) ?: AddisAbabaGeo.CENTER
        }
    }
    val mapView = rememberOsmMapView(initialCenter = initialCenter, initialZoom = 15f)
    val markerFolder = remember { FolderOverlay() }

    BindOsmMapLifecycle(mapView)

    DisposableEffect(mapView, markerFolder) {
        mapView.overlays.add(markerFolder)
        val eventsOverlay = MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                val point = p ?: return false
                if (!AddisAbabaGeo.isWithinBounds(point.latitude, point.longitude)) {
                    localError = AddisAbabaGeo.OUT_OF_BOUNDS_MESSAGE
                    currentOnError(AddisAbabaGeo.OUT_OF_BOUNDS_MESSAGE)
                    return true
                }
                localError = null
                currentOnLocationSelected(
                    point.latitude,
                    point.longitude,
                    LocationPrecision.EXACT
                )
                return true
            }

            override fun longPressHelper(p: GeoPoint?): Boolean = false
        })
        mapView.overlays.add(eventsOverlay)
        onDispose {
            mapView.overlays.remove(eventsOverlay)
            mapView.overlays.remove(markerFolder)
            requester.cancel()
        }
    }

    LaunchedEffect(mapView, markerFolder, latitude, longitude) {
        markerFolder.items.clear()
        if (latitude != null && longitude != null) {
            val point = GeoPoint(latitude, longitude)
            markerFolder.add(
                Marker(mapView).apply {
                    position = point
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    setInfoWindow(null)
                    title = "Listing location"
                }
            )
            mapView.controller.animateTo(point)
            mapView.invalidate()
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            locating = true
            requester.request(
                context = context,
                onSuccess = { location ->
                    locating = false
                    handleDeviceLocation(
                        location = location,
                        hasFinePermission = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true,
                        onLocationSelected = currentOnLocationSelected,
                        onError = { message ->
                            localError = message
                            currentOnError(message)
                        }
                    )
                },
                onError = { message ->
                    locating = false
                    localError = message
                    currentOnError(message)
                }
            )
        } else {
            localError = "Location permission denied. Tap the map instead."
            currentOnError(localError!!)
        }
    }

    Column(modifier = modifier.testTag("property_location_picker")) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                AndroidView(
                    factory = { mapView },
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(16.dp))
                        .testTag("location_picker_map")
                )
                OsmAttribution(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = {
                    localError = null
                    if (hasLocationPermission(context)) {
                        locating = true
                        requester.request(
                            context = context,
                            onSuccess = { location ->
                                locating = false
                                handleDeviceLocation(
                                    location = location,
                                    hasFinePermission = hasFineLocationPermission(context),
                                    onLocationSelected = currentOnLocationSelected,
                                    onError = { message ->
                                        localError = message
                                        currentOnError(message)
                                    }
                                )
                            },
                            onError = { message ->
                                locating = false
                                localError = message
                                currentOnError(message)
                            }
                        )
                    } else {
                        permissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    }
                },
                enabled = !locating,
                modifier = Modifier
                    .weight(1f)
                    .testTag("use_current_location")
            ) {
                if (locating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        Icons.Rounded.MyLocation,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(Modifier.width(6.dp))
                Text(if (locating) "Locating..." else "Use current location", fontSize = 12.sp)
            }

            OutlinedButton(
                onClick = {
                    if (currentDistrict.isBlank()) {
                        localError = "Enter a district first, then use its centre."
                        currentOnError(localError!!)
                    } else {
                        val centroid = AddisAbabaGeo.districtCentroid(currentDistrict)
                        if (centroid == null) {
                            localError = "No saved centre for \"$currentDistrict\". Tap the map to place a pin."
                            currentOnError(localError!!)
                        } else {
                            localError = null
                            currentOnLocationSelected(
                                centroid.latitude,
                                centroid.longitude,
                                LocationPrecision.APPROXIMATE
                            )
                        }
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("use_district_centre")
            ) {
                Icon(
                    Icons.Rounded.LocationCity,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("District centre", fontSize = 12.sp)
            }
        }

        Spacer(Modifier.height(6.dp))

        Text(
            text = when {
                latitude == null || longitude == null ->
                    "No pin yet. Tap the map, use your location, or use the district centre."
                precision == LocationPrecision.EXACT -> "Exact pin selected"
                else -> "Approximate district pin"
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp,
            modifier = Modifier.testTag("location_precision")
        )

        if (latitude != null && longitude != null) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = String.format(Locale.US, "%.4f, %.4f", latitude, longitude),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 11.sp
            )
        }

        val displayedError = localError ?: errorMessage
        if (displayedError != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = displayedError,
                color = MaterialTheme.colorScheme.error,
                fontSize = 12.sp,
                modifier = Modifier.testTag("location_error")
            )
        }
    }
}

private fun hasLocationPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_FINE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

private const val EXACT_LOCATION_MAX_ACCURACY_METERS = 50f

private fun hasFineLocationPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_FINE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED

private fun handleDeviceLocation(
    location: Location,
    hasFinePermission: Boolean,
    onLocationSelected: (Double, Double, String) -> Unit,
    onError: (String) -> Unit
) {
    if (!AddisAbabaGeo.isWithinBounds(location.latitude, location.longitude)) {
        onError("Your current location is outside Addis Ababa. Tap the map to set the pin.")
        return
    }
    val isPrecise = hasFinePermission &&
        location.hasAccuracy() &&
        location.accuracy <= EXACT_LOCATION_MAX_ACCURACY_METERS
    val precision = if (isPrecise) LocationPrecision.EXACT else LocationPrecision.APPROXIMATE
    onLocationSelected(location.latitude, location.longitude, precision)
}

/**
 * Resolves a single device location without Play Services. Network is tried first because it is
 * faster indoors, then GPS; the request is cancelled when the picker leaves composition.
 */
private class CurrentLocationRequester {

    private var activeSignal: CancellationSignal? = null

    fun request(
        context: Context,
        onSuccess: (Location) -> Unit,
        onError: (String) -> Unit
    ) {
        cancel()
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (manager == null) {
            onError("Location is unavailable on this device. Tap the map instead.")
            return
        }
        val providers = listOf(
            LocationManager.NETWORK_PROVIDER,
            LocationManager.GPS_PROVIDER
        ).filter { provider ->
            runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false)
        }
        if (providers.isEmpty()) {
            onError("Location services are off. Turn them on or tap the map instead.")
            return
        }

        val signal = CancellationSignal()
        activeSignal = signal
        val executor = ContextCompat.getMainExecutor(context)
        fun fetch(index: Int) {
            if (signal.isCanceled) return
            if (index >= providers.size) {
                onError("We couldn't get your location. Tap the map instead.")
                return
            }
            try {
                LocationManagerCompat.getCurrentLocation(
                    manager,
                    providers[index],
                    signal,
                    executor
                ) { location ->
                    if (signal.isCanceled) return@getCurrentLocation
                    if (location != null) {
                        onSuccess(location)
                    } else {
                        fetch(index + 1)
                    }
                }
            } catch (e: SecurityException) {
                onError("Location permission is required. Tap the map instead.")
            }
        }
        fetch(0)
    }

    fun cancel() {
        activeSignal?.cancel()
        activeSignal = null
    }
}

cpackage com.renteasy.app.ui.screens.map

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import com.renteasy.app.domain.model.AddisAbabaGeo
import com.renteasy.app.domain.model.GeoCoordinate
import com.renteasy.app.ui.theme.VerifiedGreen
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.overlay.FolderOverlay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapScreen(
    onPropertyClick: (String) -> Unit,
    viewModel: MapViewModel = hiltViewModel()
) {
    val pins by viewModel.pins.collectAsState()
    val selectedPin by viewModel.selectedProperty.collectAsState()
    val hasMapPins by viewModel.hasMapPins.collectAsState()
    val query by viewModel.query.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val errorMessage by viewModel.errorMessage.collectAsState()

    val restoredCamera = remember { viewModel.camera.value }
    val initialCenter = remember {
        restoredCamera
            ?.let { GeoCoordinate(it.latitude, it.longitude) }
            ?: viewModel.selectedProperty.value?.coordinate
            ?: AddisAbabaGeo.CENTER
    }
    val mapView = rememberOsmMapView(
        initialCenter = initialCenter,
        initialZoom = restoredCamera?.zoom ?: DEFAULT_MAP_ZOOM
    )
    val markerFolder = remember { FolderOverlay() }

    BindOsmMapLifecycle(mapView) {
        viewModel.updateCamera(
            latitude = mapView.mapCenter.latitude,
            longitude = mapView.mapCenter.longitude,
            zoom = mapView.zoomLevelDouble.toFloat()
        )
    }

    DisposableEffect(mapView, markerFolder) {
        mapView.overlays.add(markerFolder)
        onDispose { mapView.overlays.remove(markerFolder) }
    }

    val markerColors = PriceMarkerColors(
        selectedBackground = MaterialTheme.colorScheme.primary.toArgb(),
        selectedText = MaterialTheme.colorScheme.onPrimary.toArgb(),
        background = Color.White.toArgb(),
        text = MaterialTheme.colorScheme.primary.toArgb(),
        border = MaterialTheme.colorScheme.outline.toArgb()
    )
    val selectedId = selectedPin?.property?.id

    LaunchedEffect(mapView, markerFolder, pins, selectedId, markerColors) {
        syncPriceMarkers(
            mapView = mapView,
            folder = markerFolder,
            pins = pins,
            selectedPropertyId = selectedId,
            colors = markerColors,
            onSelect = viewModel::selectProperty
        )
    }

    var didCenterOnFirstPin by remember { mutableStateOf(viewModel.camera.value != null) }
    LaunchedEffect(mapView, selectedId) {
        val pin = selectedPin ?: return@LaunchedEffect
        if (!didCenterOnFirstPin) {
            mapView.controller.setCenter(
                GeoPoint(pin.coordinate.latitude, pin.coordinate.longitude)
            )
            didCenterOnFirstPin = true
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        AndroidView(
            factory = { mapView },
            modifier = Modifier
                .fillMaxSize()
                .testTag("osm_map")
        )

        Column(modifier = Modifier.fillMaxSize()) {
            CenterAlignedTopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.LocationOn,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "RentEasy Map",
                            color = MaterialTheme.colorScheme.onBackground,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 20.sp
                        )
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background.copy(alpha = 0.92f)
                )
            )

            MapSearchField(
                query = query,
                onQueryChange = viewModel::updateQuery,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
            )

            if (query.isNotBlank() && !isLoading && errorMessage == null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "${pins.size} matching " +
                        if (pins.size == 1) "listing" else "listings",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 24.dp)
                )
            }
        }

        if (isLoading) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .align(Alignment.Center)
                    .testTag("map_loading")
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            when {
                errorMessage != null -> MapErrorCard(
                    message = errorMessage.orEmpty(),
                    onRetry = viewModel::retry
                )
                !isLoading && pins.isEmpty() -> MapEmptyCard(
                    hasMapPins = hasMapPins,
                    query = query
                )
                selectedPin != null -> {
                    val coincidentPins = pins.filter { it.coordinate == selectedPin!!.coordinate }
                    val coincidentIndex = coincidentPins.indexOfFirst { it.property.id == selectedPin!!.property.id }
                    SelectedPropertyCard(
                        pin = selectedPin!!,
                        coincidentCount = coincidentPins.size,
                        coincidentIndex = coincidentIndex.coerceAtLeast(0),
                        onCycleNext = {
                            if (coincidentPins.size > 1) {
                                val next = coincidentPins[(coincidentIndex + 1) % coincidentPins.size]
                                viewModel.selectProperty(next.property.id)
                            }
                        },
                        onView = { onPropertyClick(selectedPin!!.property.id) }
                    )
                }
                !isLoading -> MapHintCard()
            }

            Spacer(Modifier.height(6.dp))
            OsmAttribution(modifier = Modifier.align(Alignment.Start))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MapSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        shape = RoundedCornerShape(30.dp),
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        modifier = modifier
    ) {
        TextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = {
                Text(
                    text = "Search district, title or category",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp
                )
            },
            leadingIcon = {
                Icon(
                    Icons.Rounded.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(
                        onClick = { onQueryChange("") },
                        modifier = Modifier.testTag("map_search_clear")
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Clear map search",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            singleLine = true,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                disabledContainerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
                focusedTextColor = MaterialTheme.colorScheme.onSurface,
                unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                cursorColor = MaterialTheme.colorScheme.primary
            ),
            shape = RoundedCornerShape(30.dp),
            modifier = Modifier.testTag("map_search")
        )
    }
}

@Composable
private fun SelectedPropertyCard(
    pin: MapPin,
    coincidentCount: Int = 1,
    coincidentIndex: Int = 0,
    onCycleNext: () -> Unit = {},
    onView: () -> Unit
) {
    val property = pin.property
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(24.dp),
        shadowElevation = 10.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("map_selected_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(96.dp)
                    .clip(RoundedCornerShape(16.dp))
            ) {
                AsyncImage(
                    model = property.images.firstOrNull()
                        ?: "https://images.unsplash.com/photo-1560518883-ce09059eeffa?auto=format&fit=crop&q=80&w=300",
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                if (property.isVerified) {
                    Surface(
                        modifier = Modifier
                            .padding(6.dp)
                            .align(Alignment.TopStart),
                        color = VerifiedGreen,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(8.dp)
                            )
                            Spacer(Modifier.width(3.dp))
                            Text(
                                text = "VERIFIED",
                                color = Color.White,
                                fontSize = 7.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = property.title,
                    color = MaterialTheme.colorScheme.onBackground,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(Modifier.height(4.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.Bed,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = " ${property.bedrooms} Beds",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.sp
                    )
                    Spacer(Modifier.width(10.dp))
                    Icon(
                        Icons.Rounded.SquareFoot,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = " ${property.areaM2}m²",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.sp
                    )
                }

                if (pin.isApproximate) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Approximate ${property.district.ifBlank { "area" }} location",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 10.sp
                    )
                }

                Spacer(Modifier.height(8.dp))

                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = "%,d".format(property.pricePerMonth),
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Black,
                        fontSize = 17.sp
                    )
                    Text(
                        text = " ETB/mo",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 9.sp,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                }
            }

            Spacer(Modifier.width(8.dp))

            Column(horizontalAlignment = Alignment.End) {
                if (coincidentCount > 1) {
                    TextButton(
                        onClick = onCycleNext,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.testTag("map_next_coincident")
                    ) {
                        Text(
                            text = "${coincidentIndex + 1}/$coincidentCount · Next",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Button(
                    onClick = onView,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    ),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("map_view_listing")
                ) {
                    Text(
                        text = "View",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }
    }
}

@Composable
private fun MapEmptyCard(hasMapPins: Boolean, query: String) {
    val message = when {
        query.isNotBlank() -> "No listings match \"$query\"."
        !hasMapPins -> "No rentals with map locations yet."
        else -> "No approved rentals are available on the map."
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("map_empty"),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                Icons.Rounded.HomeWork,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = message,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun MapErrorCard(message: String, onRetry: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("map_error"),
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(16.dp),
        shadowElevation = 8.dp
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = message,
                color = MaterialTheme.colorScheme.onErrorContainer,
                fontSize = 13.sp,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = onRetry,
                modifier = Modifier.testTag("map_retry")
            ) {
                Icon(
                    Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text("Retry")
            }
        }
    }
}

@Composable
private fun MapHintCard() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
        shape = RoundedCornerShape(16.dp),
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                Icons.Rounded.TouchApp,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = "Tap a price marker to preview a listing",
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

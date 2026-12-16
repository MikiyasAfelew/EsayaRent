package com.renteasy.app.ui.screens.map

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.FolderOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import com.renteasy.app.domain.model.AddisAbabaGeo
import com.renteasy.app.domain.model.GeoCoordinate
import java.util.Locale
import kotlin.math.ceil

internal const val DEFAULT_MAP_ZOOM = 13f
internal const val MIN_MAP_ZOOM = 11.0
internal const val MAX_MAP_ZOOM = 20.0
private const val MAP_EDGE_MARGIN = 0.15

/** Formats a compact map badge, e.g. 45000 -> "45k ETB" and 12500 -> "12.5k ETB". */
internal fun formatMapPrice(pricePerMonth: Int): String {
    if (pricePerMonth <= 0) return "ETB"
    if (pricePerMonth < 1_000) return "$pricePerMonth ETB"
    val thousands = pricePerMonth / 1_000.0
    val value = if (pricePerMonth % 1_000 == 0) {
        "${pricePerMonth / 1_000}k"
    } else {
        String.format(Locale.US, "%.1fk", thousands)
    }
    return "$value ETB"
}

/**
 * Creates a map constrained to greater Addis Ababa. All map screens go through this helper so
 * the user agent, tile source, zoom limits and OSM attribution stay consistent.
 */
@Composable
fun rememberOsmMapView(
    initialCenter: GeoCoordinate = AddisAbabaGeo.CENTER,
    initialZoom: Float = DEFAULT_MAP_ZOOM
): MapView {
    val context = LocalContext.current
    return remember {
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            setTilesScaledToDpi(true)
            zoomController.setVisibility(
                org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER
            )
            setMinZoomLevel(MIN_MAP_ZOOM)
            setMaxZoomLevel(MAX_MAP_ZOOM)
            controller.setZoom(initialZoom.toDouble())
            controller.setCenter(GeoPoint(initialCenter.latitude, initialCenter.longitude))
            setScrollableAreaLimitDouble(
                BoundingBox(
                    AddisAbabaGeo.MAX_LATITUDE + MAP_EDGE_MARGIN,
                    AddisAbabaGeo.MAX_LONGITUDE + MAP_EDGE_MARGIN,
                    AddisAbabaGeo.MIN_LATITUDE - MAP_EDGE_MARGIN,
                    AddisAbabaGeo.MIN_LONGITUDE - MAP_EDGE_MARGIN
                )
            )
        }
    }
}

/** Binds OSMDroid's required lifecycle calls and detaches the map when it leaves composition. */
@Composable
fun BindOsmMapLifecycle(mapView: MapView, onPause: () -> Unit = {}) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnPause by rememberUpdatedState(onPause)

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> {
                    currentOnPause()
                    mapView.onPause()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            mapView.onResume()
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            currentOnPause()
            mapView.onDetach()
        }
    }
}

/** Always-visible OSM attribution. Never place this under a gradient or bottom card. */
@Composable
fun OsmAttribution(modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier.testTag("osm_attribution")
    ) {
        Text(
            text = "© OpenStreetMap contributors",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
        )
    }
}

/** Marker palette converted to Android colors for the canvas-drawn price badge. */
internal data class PriceMarkerColors(
    val selectedBackground: Int,
    val selectedText: Int,
    val background: Int,
    val text: Int,
    val border: Int
)

internal fun syncPriceMarkers(
    mapView: MapView,
    folder: FolderOverlay,
    pins: List<MapPin>,
    selectedPropertyId: String?,
    colors: PriceMarkerColors,
    onSelect: (String) -> Unit
) {
    folder.items.clear()
    pins.groupBy { it.coordinate }.forEach { (coordinate, group) ->
        val selectedIndex = group.indexOfFirst { it.property.id == selectedPropertyId }
        val selected = selectedIndex >= 0
        val activePin = if (selectedIndex >= 0) group[selectedIndex] else group.first()
        val label = if (group.size > 1) {
            if (selected) {
                val base = if (activePin.isApproximate) {
                    "~${formatMapPrice(activePin.property.pricePerMonth)}"
                } else {
                    formatMapPrice(activePin.property.pricePerMonth)
                }
                "$base (${selectedIndex + 1}/${group.size})"
            } else {
                "${group.size} homes"
            }
        } else if (activePin.isApproximate) {
            "~${formatMapPrice(activePin.property.pricePerMonth)}"
        } else {
            formatMapPrice(activePin.property.pricePerMonth)
        }
        val marker = Marker(mapView).apply {
            position = GeoPoint(coordinate.latitude, coordinate.longitude)
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            setInfoWindow(null)
            icon = PriceMarkerDrawable(mapView.context, label, selected, colors)
            title = if (group.size > 1) {
                "${group.size} listings · ${activePin.property.district}"
            } else {
                "${activePin.property.title} · ${activePin.property.district}"
            }
            setOnMarkerClickListener { clicked, map ->
                val nextIndex = if (selectedIndex >= 0) (selectedIndex + 1) % group.size else 0
                onSelect(group[nextIndex].property.id)
                map.controller.animateTo(clicked.position)
                true
            }
        }
        folder.add(marker)
    }
    mapView.invalidate()
}

/**
 * A rounded price badge drawn directly on the map. The app does not rely on a paid marker SDK;
 * the badge is a plain Drawable and OSMDroid handles projection and taps.
 */
internal class PriceMarkerDrawable(
    context: Context,
    private val label: String,
    private val selected: Boolean,
    private val colors: PriceMarkerColors
) : Drawable() {

    private val density = context.resources.displayMetrics.density
    private val horizontalPadding = 10f * density
    private val verticalPadding = 5f * density
    private val cornerRadius = 12f * density
    private val strokeWidth = 1f * density

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (selected) colors.selectedText else colors.text
        @Suppress("DEPRECATION")
        textSize = 12f * context.resources.displayMetrics.scaledDensity
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }

    private val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (selected) colors.selectedBackground else colors.background
        style = Paint.Style.FILL
    }

    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = colors.border
        style = Paint.Style.STROKE
        strokeWidth = this@PriceMarkerDrawable.strokeWidth
    }

    private val textHeight = textPaint.descent() - textPaint.ascent()

    override fun getIntrinsicWidth(): Int =
        ceil(textPaint.measureText(label) + horizontalPadding * 2).toInt()

    override fun getIntrinsicHeight(): Int =
        ceil(textHeight + verticalPadding * 2).toInt()

    override fun draw(canvas: Canvas) {
        val inset = strokeWidth / 2f
        val rect = RectF(
            bounds.left + inset,
            bounds.top + inset,
            bounds.right - inset,
            bounds.bottom - inset
        )
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, backgroundPaint)
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, borderPaint)

        val baseline = bounds.exactCenterY() - (textPaint.ascent() + textPaint.descent()) / 2f
        canvas.drawText(label, bounds.exactCenterX(), baseline, textPaint)
    }

    override fun setAlpha(alpha: Int) {
        textPaint.alpha = alpha
        backgroundPaint.alpha = alpha
        borderPaint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        textPaint.colorFilter = colorFilter
        backgroundPaint.colorFilter = colorFilter
        borderPaint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Android")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

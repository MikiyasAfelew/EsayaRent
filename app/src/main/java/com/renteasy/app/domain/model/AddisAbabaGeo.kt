package com.renteasy.app.domain.model

import java.util.Locale

/**
 * Precision values stored in [Property.locationPrecision].
 *
 * [EXACT] means the landlord placed a pin or the device supplied a location. [APPROXIMATE]
 * means the pin is a neighbourhood centroid used for older listings or when no pin was placed.
 */
object LocationPrecision {
    const val EXACT = "EXACT"
    const val APPROXIMATE = "APPROXIMATE"
}

/** A WGS84 point, independent of the map implementation. */
data class GeoCoordinate(
    val latitude: Double,
    val longitude: Double
)

/** A listing's map position with the precision that should be shown to the user. */
data class ResolvedLocation(
    val coordinate: GeoCoordinate,
    val precision: String,
    val isApproximate: Boolean
)

/**
 * Addis Ababa bounds and neighbourhood centroids shared by the map and the listing picker.
 *
 * The centroids are approximate starting points for backfill/fallback use, not confirmed
 * addresses. Keep in sync with `scripts/backfill-property-coordinates.mjs`.
 */
object AddisAbabaGeo {

    const val MIN_LATITUDE = 8.8
    const val MAX_LATITUDE = 9.2
    const val MIN_LONGITUDE = 38.6
    const val MAX_LONGITUDE = 39.0

    const val OUT_OF_BOUNDS_MESSAGE =
        "Place the pin inside Addis Ababa (8.8–9.2 N, 38.6–39.0 E)."

    /** Meskel Square area, used when a listing has no district we can resolve. */
    val CENTER = GeoCoordinate(latitude = 9.0192, longitude = 38.7525)

    val DISTRICT_CENTROIDS: Map<String, GeoCoordinate> = linkedMapOf(
        "bole" to GeoCoordinate(9.008, 38.789),
        "kazanchis" to GeoCoordinate(9.022, 38.763),
        "sarbet" to GeoCoordinate(8.995, 38.735),
        "piassa" to GeoCoordinate(9.035, 38.751)
    )

    fun isWithinBounds(latitude: Double, longitude: Double): Boolean =
        latitude.isFinite() &&
            longitude.isFinite() &&
            latitude in MIN_LATITUDE..MAX_LATITUDE &&
            longitude in MIN_LONGITUDE..MAX_LONGITUDE

    /**
     * Matches free-text districts such as "Bole" or "Bole, Addis Ababa" against the known
     * neighbourhood centroids. Returns null when no centroid can be inferred.
     */
    fun districtCentroid(district: String): GeoCoordinate? {
        val normalized = normalizeDistrict(district)
        if (normalized.isEmpty()) return null
        return DISTRICT_CENTROIDS.entries
            .firstOrNull { (name, _) -> normalized == name || normalized.contains(name) }
            ?.value
    }

    /** District centroid when known, otherwise the city-centre fallback. */
    fun approximateLocation(district: String): GeoCoordinate =
        districtCentroid(district) ?: CENTER

    /**
     * Resolves a stored listing to a pin. Valid coordinates win; old documents without
     * coordinates fall back to their district centroid. Unknown districts stay off the map
     * rather than being stacked on an unrelated location.
     */
    fun resolve(
        latitude: Double?,
        longitude: Double?,
        district: String,
        precision: String? = null
    ): ResolvedLocation? {
        if (latitude != null &&
            longitude != null &&
            isWithinBounds(latitude, longitude)
        ) {
            val storedPrecision = if (precision == LocationPrecision.EXACT) {
                LocationPrecision.EXACT
            } else {
                LocationPrecision.APPROXIMATE
            }
            return ResolvedLocation(
                coordinate = GeoCoordinate(latitude, longitude),
                precision = storedPrecision,
                isApproximate = storedPrecision == LocationPrecision.APPROXIMATE
            )
        }

        val centroid = districtCentroid(district) ?: return null
        return ResolvedLocation(
            coordinate = centroid,
            precision = LocationPrecision.APPROXIMATE,
            isApproximate = true
        )
    }

    private fun normalizeDistrict(district: String): String =
        district.trim().lowercase(Locale.US)
}

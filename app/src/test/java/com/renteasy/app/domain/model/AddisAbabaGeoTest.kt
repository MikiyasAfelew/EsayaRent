package com.renteasy.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AddisAbabaGeoTest {

    @Test
    fun `bounds include every edge of greater Addis Ababa`() {
        assertTrue(AddisAbabaGeo.isWithinBounds(8.8, 38.6))
        assertTrue(AddisAbabaGeo.isWithinBounds(8.8, 39.0))
        assertTrue(AddisAbabaGeo.isWithinBounds(9.2, 38.6))
        assertTrue(AddisAbabaGeo.isWithinBounds(9.2, 39.0))
        assertTrue(AddisAbabaGeo.isWithinBounds(9.008, 38.789))
    }

    @Test
    fun `bounds reject points outside Addis Ababa`() {
        assertFalse(AddisAbabaGeo.isWithinBounds(8.7999, 38.789))
        assertFalse(AddisAbabaGeo.isWithinBounds(9.2001, 38.789))
        assertFalse(AddisAbabaGeo.isWithinBounds(9.008, 38.5999))
        assertFalse(AddisAbabaGeo.isWithinBounds(9.008, 39.0001))
        assertFalse(AddisAbabaGeo.isWithinBounds(6.0, 38.789))
    }

    @Test
    fun `bounds reject non finite coordinates`() {
        assertFalse(AddisAbabaGeo.isWithinBounds(Double.NaN, 38.789))
        assertFalse(AddisAbabaGeo.isWithinBounds(9.008, Double.NaN))
        assertFalse(AddisAbabaGeo.isWithinBounds(Double.POSITIVE_INFINITY, 38.789))
        assertFalse(AddisAbabaGeo.isWithinBounds(9.008, Double.NEGATIVE_INFINITY))
    }

    @Test
    fun `district centroids match the reviewed backfill values`() {
        assertEquals(GeoCoordinate(9.008, 38.789), AddisAbabaGeo.districtCentroid("Bole"))
        assertEquals(GeoCoordinate(9.022, 38.763), AddisAbabaGeo.districtCentroid("Kazanchis"))
        assertEquals(GeoCoordinate(8.995, 38.735), AddisAbabaGeo.districtCentroid("Sarbet"))
        assertEquals(GeoCoordinate(9.035, 38.751), AddisAbabaGeo.districtCentroid("Piassa"))
    }

    @Test
    fun `district lookup handles free text and unknown districts`() {
        assertEquals(
            AddisAbabaGeo.DISTRICT_CENTROIDS.getValue("bole"),
            AddisAbabaGeo.districtCentroid("  BOLE, Addis Ababa ")
        )
        assertNull(AddisAbabaGeo.districtCentroid("Kirkos"))
        assertNull(AddisAbabaGeo.districtCentroid(""))
        assertEquals(AddisAbabaGeo.CENTER, AddisAbabaGeo.approximateLocation("Kirkos"))
    }

    @Test
    fun `valid stored coordinates remain exact only when explicitly marked exact`() {
        val exact = AddisAbabaGeo.resolve(
            latitude = 9.01,
            longitude = 38.75,
            district = "Bole",
            precision = LocationPrecision.EXACT
        )
        assertEquals(GeoCoordinate(9.01, 38.75), exact?.coordinate)
        assertEquals(LocationPrecision.EXACT, exact?.precision)
        assertEquals(false, exact?.isApproximate)

        val legacy = AddisAbabaGeo.resolve(9.01, 38.75, "Bole", precision = null)
        assertEquals(GeoCoordinate(9.01, 38.75), legacy?.coordinate)
        assertEquals(LocationPrecision.APPROXIMATE, legacy?.precision)
        assertEquals(true, legacy?.isApproximate)
    }

    @Test
    fun `legacy listing without coordinates uses an approximate district centroid`() {
        val resolved = AddisAbabaGeo.resolve(
            latitude = null,
            longitude = null,
            district = "Sarbet, Addis Ababa",
            precision = LocationPrecision.EXACT
        )

        assertEquals(AddisAbabaGeo.DISTRICT_CENTROIDS.getValue("sarbet"), resolved?.coordinate)
        assertEquals(LocationPrecision.APPROXIMATE, resolved?.precision)
        assertEquals(true, resolved?.isApproximate)
    }

    @Test
    fun `incomplete or invalid coordinates never become an exact pin`() {
        val incomplete = AddisAbabaGeo.resolve(9.01, null, "Piassa")
        assertEquals(AddisAbabaGeo.DISTRICT_CENTROIDS.getValue("piassa"), incomplete?.coordinate)
        assertEquals(true, incomplete?.isApproximate)

        val invalid = AddisAbabaGeo.resolve(40.0, 38.75, "Kazanchis", LocationPrecision.EXACT)
        assertEquals(AddisAbabaGeo.DISTRICT_CENTROIDS.getValue("kazanchis"), invalid?.coordinate)
        assertEquals(true, invalid?.isApproximate)
    }

    @Test
    fun `unknown district without stored coordinates stays off the map`() {
        assertNull(AddisAbabaGeo.resolve(null, null, "Kirkos"))
    }
}

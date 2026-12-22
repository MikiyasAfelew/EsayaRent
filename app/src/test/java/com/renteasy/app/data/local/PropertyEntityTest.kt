package com.renteasy.app.data.local

import com.renteasy.app.domain.model.Amenity
import com.renteasy.app.domain.model.AmenityIcon
import com.renteasy.app.domain.model.Property
import com.renteasy.app.domain.model.PropertyCategory
import com.renteasy.app.domain.model.PropertyStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PropertyEntityTest {

    @Test
    fun `round trip preserves scalars, json lists and coordinates`() {
        val property = Property(
            id = "p1",
            title = "Flat",
            location = "Bole, Addis Ababa",
            district = "Bole",
            pricePerMonth = 15000,
            currency = "ETB",
            isVerified = true,
            status = PropertyStatus.AVAILABLE,
            images = listOf("https://example.com/1.jpg", "https://example.com/2.jpg"),
            category = PropertyCategory.APARTMENT,
            bedrooms = 2,
            bathrooms = 1,
            areaM2 = 90,
            rooms = 3,
            floorNumber = 4,
            hasParkingSpace = true,
            description = "Nice flat",
            amenities = listOf(Amenity(AmenityIcon.WIFI, "WiFi"), Amenity(AmenityIcon.PARKING, "Parking")),
            ownerId = "owner-1",
            ownerName = "Owner",
            ownerRating = 4.5f,
            averageRating = 4.3f,
            reviewCount = 12,
            ownerAvatarUrl = "https://example.com/avatar.jpg",
            occupancyRate = 80,
            createdAt = 1234L,
            latitude = 9.0123,
            longitude = 38.7654,
            locationPrecision = "APPROXIMATE"
        )

        val restored = PropertyEntity.fromDomain(property, cachedAt = 999L).toDomain()

        assertEquals(property, restored)
        assertEquals(999L, PropertyEntity.fromDomain(property, cachedAt = 999L).cachedAt)
    }

    @Test
    fun `malformed json degrades to empty lists`() {
        val entity = PropertyEntity.fromDomain(
            Property(
                id = "p1",
                title = "Flat",
                location = "Bole",
                district = "Bole",
                pricePerMonth = 1000,
                images = emptyList(),
                category = PropertyCategory.HOUSE
            )
        ).copy(imagesJson = "not-json", amenitiesJson = "{broken")

        val property = entity.toDomain()

        assertTrue(property.images.isEmpty())
        assertTrue(property.amenities.isEmpty())
    }
}

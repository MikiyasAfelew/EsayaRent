package com.renteasy.app.data.local

import com.renteasy.app.domain.model.Property
import com.renteasy.app.domain.model.PropertyCategory
import com.renteasy.app.domain.model.PropertyStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class PropertyDaoTest {

    @Test
    fun propertyEntity_domainMapping_preservesFields() {
        val domainProp = Property(
            id = "test-101",
            title = "Modern Apartment Bole",
            location = "Bole Road, Addis Ababa",
            district = "Bole",
            pricePerMonth = 35000,
            currency = "ETB",
            isVerified = true,
            status = PropertyStatus.APPROVED,
            images = listOf("https://example.com/img1.jpg", "https://example.com/img2.jpg"),
            category = PropertyCategory.APARTMENT,
            bedrooms = 3,
            bathrooms = 2,
            areaM2 = 180,
            rooms = 4,
            floorNumber = 3,
            hasParkingSpace = true,
            description = "Spacious modern apartment located in Bole.",
            ownerId = "owner-99",
            ownerName = "Mulugeta Tesfaye",
            ownerRating = 4.9f,
            createdAt = 1718000000000L
        )

        val entity = PropertyEntity.fromDomain(domainProp)
        assertEquals("test-101", entity.id)
        assertEquals("Modern Apartment Bole", entity.title)
        assertEquals("Bole", entity.district)
        assertEquals(35000, entity.pricePerMonth)
        assertEquals("APPROVED", entity.status)
        assertEquals("APARTMENT", entity.category)

        val mappedBack = entity.toDomain()
        assertEquals(domainProp.id, mappedBack.id)
        assertEquals(domainProp.title, mappedBack.title)
        assertEquals(domainProp.district, mappedBack.district)
        assertEquals(domainProp.pricePerMonth, mappedBack.pricePerMonth)
        assertEquals(domainProp.status, mappedBack.status)
        assertEquals(domainProp.category, mappedBack.category)
        assertEquals(domainProp.images, mappedBack.images)
    }

    @Test
    fun favoriteEntity_creation_correctPrimaryKey() {
        val favorite = FavoriteEntity(propertyId = "prop-1", userId = "user-abc")
        assertEquals("prop-1", favorite.propertyId)
        assertEquals("user-abc", favorite.userId)
        assertNotNull(favorite.createdAt)
    }
}

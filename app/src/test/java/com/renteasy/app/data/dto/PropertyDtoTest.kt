package com.renteasy.app.data.dto

import com.renteasy.app.domain.model.LocationPrecision
import com.renteasy.app.domain.model.Property
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class PropertyDtoTest {

    @Test
    fun `guest-facing property models never carry an owner phone`() {
        val propertyFields = Property::class.java.declaredFields.map { it.name }
        val dtoFields = PropertyDto::class.java.declaredFields.map { it.name }

        assertFalse(propertyFields.contains("ownerPhone"))
        assertFalse(dtoFields.contains("ownerPhone"))
    }

    @Test
    fun `legacy firestore document defaults to approximate precision without coordinates`() {
        val property = PropertyDto(id = "legacy").toDomain()

        assertNull(property.latitude)
        assertNull(property.longitude)
        assertEquals(LocationPrecision.APPROXIMATE, property.locationPrecision)
    }

    @Test
    fun `explicit null precision from an old document is also approximate`() {
        val property = PropertyDto(id = "legacy", locationPrecision = null).toDomain()

        assertEquals(LocationPrecision.APPROXIMATE, property.locationPrecision)
    }
}

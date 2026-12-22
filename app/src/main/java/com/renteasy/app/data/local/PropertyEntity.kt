package com.renteasy.app.data.local

import androidx.room.Entity
import androidx.room.ColumnInfo
import androidx.room.PrimaryKey
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.renteasy.app.data.dto.AmenityDto
import com.renteasy.app.domain.model.LocationPrecision
import com.renteasy.app.domain.model.Property
import com.renteasy.app.domain.model.PropertyCategory
import com.renteasy.app.domain.model.PropertyStatus

/**
 * Room cache for public listing data only.
 *
 * Bookings, payments, verifications and identity documents must never be stored here.
 */
@Entity(tableName = "properties")
data class PropertyEntity(
    @PrimaryKey val id: String,
    val title: String,
    val location: String,
    val district: String,
    val pricePerMonth: Int,
    val currency: String,
    val isVerified: Boolean,
    val status: String,
    val imagesJson: String,
    val category: String,
    val bedrooms: Int,
    val bathrooms: Int,
    val areaM2: Int,
    val rooms: Int,
    val floorNumber: Int,
    val hasParkingSpace: Boolean,
    val description: String,
    val amenitiesJson: String,
    val ownerId: String,
    val ownerName: String,
    val ownerRating: Float,
    @ColumnInfo(defaultValue = "0")
    val averageRating: Float,
    @ColumnInfo(defaultValue = "0")
    val reviewCount: Int,
    val ownerAvatarUrl: String?,
    val occupancyRate: Int,
    val createdAt: Long,
    val cachedAt: Long,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val locationPrecision: String? = null
) {
    fun toDomain(): Property {
        val images = runCatching {
            gson.fromJson<List<String>>(imagesJson, imagesType)
        }.getOrNull() ?: emptyList()

        val amenities = runCatching {
            gson.fromJson<List<AmenityDto>>(amenitiesJson, amenitiesType)
        }.getOrNull() ?: emptyList()

        return Property(
            id = id,
            title = title,
            location = location,
            district = district,
            pricePerMonth = pricePerMonth,
            currency = currency,
            isVerified = isVerified,
            status = try { PropertyStatus.valueOf(status) } catch (e: Exception) { PropertyStatus.PENDING },
            images = images,
            category = try { PropertyCategory.valueOf(category) } catch (e: Exception) { PropertyCategory.HOUSE },
            bedrooms = bedrooms,
            bathrooms = bathrooms,
            areaM2 = areaM2,
            rooms = rooms,
            floorNumber = floorNumber,
            hasParkingSpace = hasParkingSpace,
            description = description,
            amenities = amenities.map { it.toDomain() },
            ownerId = ownerId,
            ownerName = ownerName,
            ownerRating = ownerRating,
            averageRating = averageRating,
            reviewCount = reviewCount,
            ownerAvatarUrl = ownerAvatarUrl,
            occupancyRate = occupancyRate,
            createdAt = createdAt,
            latitude = latitude,
            longitude = longitude,
            locationPrecision = locationPrecision ?: LocationPrecision.APPROXIMATE
        )
    }

    companion object {
        private val gson = Gson()
        private val imagesType = object : TypeToken<List<String>>() {}.type
        private val amenitiesType = object : TypeToken<List<AmenityDto>>() {}.type

        fun fromDomain(property: Property, cachedAt: Long = System.currentTimeMillis()) = PropertyEntity(
            id = property.id,
            title = property.title,
            location = property.location,
            district = property.district,
            pricePerMonth = property.pricePerMonth,
            currency = property.currency,
            isVerified = property.isVerified,
            status = property.status.name,
            imagesJson = gson.toJson(property.images),
            category = property.category.name,
            bedrooms = property.bedrooms,
            bathrooms = property.bathrooms,
            areaM2 = property.areaM2,
            rooms = property.rooms,
            floorNumber = property.floorNumber,
            hasParkingSpace = property.hasParkingSpace,
            description = property.description,
            amenitiesJson = gson.toJson(property.amenities.map { AmenityDto.fromDomain(it) }),
            ownerId = property.ownerId,
            ownerName = property.ownerName,
            ownerRating = property.ownerRating,
            averageRating = property.averageRating,
            reviewCount = property.reviewCount,
            ownerAvatarUrl = property.ownerAvatarUrl,
            occupancyRate = property.occupancyRate,
            createdAt = property.createdAt,
            cachedAt = cachedAt,
            latitude = property.latitude,
            longitude = property.longitude,
            locationPrecision = property.locationPrecision
        )
    }
}

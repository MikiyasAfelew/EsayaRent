package com.renteasy.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.renteasy.app.domain.model.Property
import com.renteasy.app.domain.model.PropertyCategory
import com.renteasy.app.domain.model.PropertyStatus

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
    val ownerAvatarUrl: String?,
    val occupancyRate: Int,
    val createdAt: Long,
    val cachedAt: Long = System.currentTimeMillis()
) {
    fun toDomain(): Property {
        val gson = Gson()
        val stringListType = object : TypeToken<List<String>>() {}.type
        val imagesList: List<String> = try {
            gson.fromJson(imagesJson, stringListType) ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }

        val amenityDtoType = object : TypeToken<List<com.renteasy.app.data.dto.AmenityDto>>() {}.type
        val amenitiesList: List<com.renteasy.app.data.dto.AmenityDto> = try {
            gson.fromJson(amenitiesJson, amenityDtoType) ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }

        return Property(
            id = id,
            title = title,
            location = location,
            district = district,
            pricePerMonth = pricePerMonth,
            currency = currency,
            isVerified = isVerified,
            status = try { PropertyStatus.valueOf(status) } catch (e: Exception) { PropertyStatus.PENDING },
            images = imagesList,
            category = try { PropertyCategory.valueOf(category) } catch (e: Exception) { PropertyCategory.HOUSE },
            bedrooms = bedrooms,
            bathrooms = bathrooms,
            areaM2 = areaM2,
            rooms = rooms,
            floorNumber = floorNumber,
            hasParkingSpace = hasParkingSpace,
            description = description,
            amenities = amenitiesList.map { it.toDomain() },
            ownerId = ownerId,
            ownerName = ownerName,
            ownerRating = ownerRating,
            ownerAvatarUrl = ownerAvatarUrl,
            occupancyRate = occupancyRate,
            createdAt = createdAt
        )
    }

    companion object {
        fun fromDomain(p: Property): PropertyEntity {
            val gson = Gson()
            val imagesJsonStr = gson.toJson(p.images)
            val amenityDtos = p.amenities.map { com.renteasy.app.data.dto.AmenityDto.fromDomain(it) }
            val amenitiesJsonStr = gson.toJson(amenityDtos)

            return PropertyEntity(
                id = p.id,
                title = p.title,
                location = p.location,
                district = p.district,
                pricePerMonth = p.pricePerMonth,
                currency = p.currency,
                isVerified = p.isVerified,
                status = p.status.name,
                imagesJson = imagesJsonStr,
                category = p.category.name,
                bedrooms = p.bedrooms,
                bathrooms = p.bathrooms,
                areaM2 = p.areaM2,
                rooms = p.rooms,
                floorNumber = p.floorNumber,
                hasParkingSpace = p.hasParkingSpace,
                description = p.description,
                amenitiesJson = amenitiesJsonStr,
                ownerId = p.ownerId,
                ownerName = p.ownerName,
                ownerRating = p.ownerRating,
                ownerAvatarUrl = p.ownerAvatarUrl,
                occupancyRate = p.occupancyRate,
                createdAt = p.createdAt,
                cachedAt = System.currentTimeMillis()
            )
        }
    }
}

package com.renteasy.app.data.local

import androidx.room.Entity
import androidx.room.Index

/**
 * Per-user favourite listing. [userId] scopes favourites so two accounts on the same
 * device never see each other's saved homes.
 */
@Entity(
    tableName = "favorites",
    primaryKeys = ["propertyId", "userId"],
    indices = [Index(value = ["userId"])]
)
data class FavoriteEntity(
    val propertyId: String,
    val userId: String,
    val createdAt: Long = System.currentTimeMillis()
)

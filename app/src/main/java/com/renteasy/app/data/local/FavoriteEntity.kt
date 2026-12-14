package com.renteasy.app.data.local

import androidx.room.Entity

@Entity(tableName = "favorites", primaryKeys = ["propertyId", "userId"])
data class FavoriteEntity(
    val propertyId: String,
    val userId: String,
    val createdAt: Long = System.currentTimeMillis()
)

package com.renteasy.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PropertyDao {

    @Query("SELECT * FROM properties ORDER BY createdAt DESC")
    fun observeAllProperties(): Flow<List<PropertyEntity>>

    @Query("SELECT * FROM properties WHERE id = :id")
    fun observePropertyById(id: String): Flow<PropertyEntity?>

    @Query("SELECT * FROM properties WHERE id = :id")
    suspend fun getPropertyById(id: String): PropertyEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProperties(properties: List<PropertyEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProperty(property: PropertyEntity)

    @Query("DELETE FROM properties WHERE id NOT IN (:ids)")
    suspend fun deleteMissingProperties(ids: List<String>)

    @Query("DELETE FROM properties")
    suspend fun clearProperties()

    @Query("SELECT COUNT(*) FROM properties")
    suspend fun getPropertyCount(): Int

    // User-scoped Favorites queries
    @Query("SELECT propertyId FROM favorites WHERE userId = :userId ORDER BY createdAt DESC")
    fun observeFavoriteIds(userId: String): Flow<List<String>>

    @Query("SELECT propertyId FROM favorites WHERE userId = :userId")
    suspend fun getFavoriteIds(userId: String): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFavorite(favorite: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE propertyId = :propertyId AND userId = :userId")
    suspend fun deleteFavorite(propertyId: String, userId: String)

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE propertyId = :propertyId AND userId = :userId)")
    suspend fun isFavorite(propertyId: String, userId: String): Boolean
}

package com.renteasy.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface FavoriteDao {

    @Query("SELECT propertyId FROM favorites WHERE userId = :userId ORDER BY createdAt DESC")
    fun observeIds(userId: String): Flow<List<String>>

    @Query("SELECT * FROM favorites WHERE userId = :userId ORDER BY createdAt DESC")
    suspend fun getAll(userId: String): List<FavoriteEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE propertyId = :propertyId AND userId = :userId)")
    suspend fun isFavorite(userId: String, propertyId: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(favorite: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE propertyId = :propertyId AND userId = :userId")
    suspend fun delete(userId: String, propertyId: String)

    @Query("DELETE FROM favorites WHERE userId = :userId")
    suspend fun clearForUser(userId: String)

    @Query("DELETE FROM favorites")
    suspend fun clearAll()

    @Query("SELECT COUNT(*) FROM favorites")
    suspend fun count(): Int
}

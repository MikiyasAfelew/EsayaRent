package com.renteasy.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface PropertyDao {

    @Query("SELECT * FROM properties ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<PropertyEntity>>

    @Query("SELECT * FROM properties WHERE id = :id")
    fun observeById(id: String): Flow<PropertyEntity?>

    @Query("SELECT * FROM properties WHERE id = :id")
    suspend fun getById(id: String): PropertyEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(property: PropertyEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(properties: List<PropertyEntity>)

    @Query("DELETE FROM properties WHERE id NOT IN (:ids)")
    suspend fun deleteMissing(ids: List<String>)

    @Query("DELETE FROM properties WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM properties")
    suspend fun clear()

    @Query("SELECT COUNT(*) FROM properties")
    suspend fun count(): Int

    @Query("SELECT MAX(cachedAt) FROM properties")
    suspend fun lastCachedAt(): Long?

    @Query("DELETE FROM properties WHERE cachedAt < :cutoff")
    suspend fun deleteOlderThan(cutoff: Long)

    /** Keeps only the [maxEntries] newest listings (by listing date). */
    @Query(
        "DELETE FROM properties WHERE id NOT IN " +
            "(SELECT id FROM properties ORDER BY createdAt DESC LIMIT :maxEntries)"
    )
    suspend fun trimTo(maxEntries: Int)

    /** Drops expired rows and keeps the cache bounded. */
    @Transaction
    suspend fun evict(cutoff: Long, maxEntries: Int) {
        deleteOlderThan(cutoff)
        trimTo(maxEntries)
    }

    /**
     * Replaces the public snapshot atomically: insert/update current listings, drop listings
     * that disappeared, then evict expired and surplus rows.
     */
    @Transaction
    suspend fun replacePublicSnapshot(
        properties: List<PropertyEntity>,
        cutoff: Long,
        maxEntries: Int
    ) {
        if (properties.isEmpty()) {
            clear()
            return
        }
        upsertAll(properties)
        deleteMissing(properties.map { it.id })
        deleteOlderThan(cutoff)
        trimTo(maxEntries)
    }
}

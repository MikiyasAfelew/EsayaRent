package com.renteasy.app.domain.repository

import com.renteasy.app.domain.model.Property
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface PropertyRepository {
    /** True when the last Firestore sync failed and cached data is being shown. */
    val isOffline: StateFlow<Boolean>

    /** Epoch millis of the last successful network sync, or the newest cache entry. */
    val lastSynced: StateFlow<Long?>
    /** Non-null when the latest Firestore properties listener failed. */
    val listenerError: StateFlow<String?>
        get() = kotlinx.coroutines.flow.MutableStateFlow(null)

    fun getProperties(): Flow<List<Property>>
    fun getPropertiesByStatus(status: com.renteasy.app.domain.model.PropertyStatus): Flow<List<Property>>
    fun getPropertyById(id: String): Flow<Property?>
    fun getPropertiesByOwner(ownerId: String): Flow<List<Property>>
    suspend fun addProperty(property: Property): Result<Unit>
    suspend fun updatePropertyStatus(id: String, status: com.renteasy.app.domain.model.PropertyStatus): Result<Unit>
    suspend fun deleteProperty(id: String): Result<Unit>
    suspend fun updateProperty(property: Property): Result<Unit>
}

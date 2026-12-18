package com.renteasy.app.data.repository

import com.google.firebase.firestore.FirebaseFirestore
import com.renteasy.app.data.local.PropertyDao
import com.renteasy.app.data.local.PropertyEntity
import com.renteasy.app.di.IoDispatcher
import com.renteasy.app.domain.model.*
import com.renteasy.app.domain.repository.PropertyRepository
import com.renteasy.app.data.dto.PropertyDto
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import dagger.hilt.android.qualifiers.ApplicationContext
import android.content.Context


@Singleton
class FirebasePropertyRepository @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val propertyDao: PropertyDao,
    private val mediaUploader: WorkerMediaUploader,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @ApplicationContext private val context: Context
) : PropertyRepository {

    private val _isOffline = MutableStateFlow(false)
    override val isOffline: StateFlow<Boolean> = _isOffline.asStateFlow()

    private val _lastSynced = MutableStateFlow<Long?>(null)
    override val lastSynced: StateFlow<Long?> = _lastSynced.asStateFlow()

    private val _listenerError = MutableStateFlow<String?>(null)
    override val listenerError: StateFlow<String?> = _listenerError.asStateFlow()

    private val cacheMutex = Mutex()

    init {
        CoroutineScope(SupervisorJob() + ioDispatcher).launch {
            try {
                val snapshot = firestore.collection("properties").limit(1).get().await()
                if (snapshot.isEmpty) {
                    val samples = listOf(
                        Property(
                            id = "1",
                            title = "Luxury Villa in Bole",
                            location = "Bole, Addis Ababa",
                            district = "Bole",
                            pricePerMonth = 45000,
                            status = PropertyStatus.APPROVED,
                            isVerified = true,
                            images = listOf("https://images.unsplash.com/photo-1613490493576-7fde63acd811?auto=format&fit=crop&q=80&w=800"),
                            category = PropertyCategory.HOUSE,
                            bedrooms = 4,
                            bathrooms = 3,
                            areaM2 = 350,
                            description = "A magnificent luxury villa located in the heart of Bole. Features modern architecture, a spacious garden, and high-end finishes.",
                            ownerId = "1",
                            ownerName = "Abebe Kebede",
                            ownerRating = 4.8f,
                            createdAt = System.currentTimeMillis() - 86400000
                        ),
                        Property(
                            id = "2",
                            title = "Modern Studio Kazanchis",
                            location = "Kazanchis, Addis Ababa",
                            district = "Kazanchis",
                            pricePerMonth = 12500,
                            status = PropertyStatus.APPROVED,
                            isVerified = false,
                            images = listOf("https://images.unsplash.com/photo-1522708323590-d24dbb6b0267?auto=format&fit=crop&q=80&w=800"),
                            category = PropertyCategory.APARTMENT,
                            bedrooms = 1,
                            bathrooms = 1,
                            areaM2 = 45,
                            description = "Cozy and modern studio apartment perfect for young professionals. Located within walking distance to major offices.",
                            ownerId = "2",
                            ownerName = "Sara Tekle",
                            ownerRating = 4.5f,
                            createdAt = System.currentTimeMillis() - 172800000
                        ),
                        Property(
                            id = "3",
                            title = "Spacious Office, Sarbet",
                            location = "Sarbet, Addis Ababa",
                            district = "Sarbet",
                            pricePerMonth = 18000,
                            status = PropertyStatus.APPROVED,
                            isVerified = true,
                            images = listOf("https://images.unsplash.com/photo-1497366216548-37526070297c?auto=format&fit=crop&q=80&w=800"),
                            category = PropertyCategory.OFFICE,
                            rooms = 3,
                            areaM2 = 120,
                            description = "Professional office space in a secure building. Ideal for startups or small firms.",
                            ownerId = "3",
                            ownerName = "Dawit Girma",
                            ownerRating = 4.2f,
                            createdAt = System.currentTimeMillis() - 43200000
                        )
                    )
                    for (p in samples) {
                        firestore.collection("properties").document(p.id).set(PropertyDto.fromDomain(p)).await()
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    override fun getProperties(): Flow<List<Property>> = callbackFlow {
        _listenerError.value = null
        // Cache first: Room immediately emits whatever was stored by the previous successful sync.
        val cacheJob = launch {
            propertyDao.observeAll()
                .map { entities -> entities.mapNotNull { it.toPublicDomainOrNull() } }
                .distinctUntilChanged()
                .collect { trySend(it) }
        }

        launch {
            propertyDao.lastCachedAt()?.let { _lastSynced.value = it }
        }

        // The Firestore rules only allow reading public listing statuses, and
        // security rules are not filters: an unfiltered collection listener is
        // rejected with PERMISSION_DENIED for guests/renters. Keep the query
        // constrained to the same statuses the rules allow.
        val publicStatuses = listOf(
            PropertyStatus.APPROVED.name,
            PropertyStatus.AVAILABLE.name,
            PropertyStatus.RESERVED.name,
            PropertyStatus.RENTED.name
        )
        val subscription = firestore.collection("properties")
            .whereIn("status", publicStatuses)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    android.util.Log.e("FirebasePropertyRepo", "getProperties error: ${error.message}", error)
                    _isOffline.value = true
                    _listenerError.value = error.localizedMessage ?: error.message ?: "Unable to load properties"
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    _listenerError.value = null
                    val properties = snapshot.documents.mapNotNull { document ->
                        try { document.toObject(PropertyDto::class.java)?.toDomain() } catch (e: Exception) { null }
                    }.filter { it.isPubliclyVisible() }
                        .sortedByDescending { it.createdAt }
                    launch {
                        // Firestore's own cache can be empty or stale before the first
                        // server response. Only an authoritative server snapshot may
                        // replace the Room cache; cache snapshots must never delete
                        // rows or refresh cachedAt (which would defeat eviction).
                        if (!snapshot.metadata.isFromCache) {
                            persistPublicSnapshot(properties)
                            _lastSynced.value = System.currentTimeMillis()
                            _isOffline.value = false
                        }
                    }
                }
            }
        awaitClose {
            subscription.remove()
            cacheJob.cancel()
        }
    }.flowOn(ioDispatcher)

    override fun getPropertiesByStatus(status: PropertyStatus): Flow<List<Property>> = callbackFlow {
        // NOTE: We intentionally avoid .orderBy() here because Firestore requires a composite
        // index for whereEqualTo+orderBy on different fields. Without the index deployed to the
        // Firestore console, the query silently returns an empty snapshot for authenticated users.
        // Sorting is done in-memory instead.
        val subscription = firestore.collection("properties")
            .whereEqualTo("status", status.name)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    android.util.Log.e("FirebasePropertyRepo", "getPropertiesByStatus error: ${error.message}", error)
                    _isOffline.value = true
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    recordNetworkSync(snapshot.metadata.isFromCache)
                    val properties = snapshot.toObjects(PropertyDto::class.java).mapNotNull { dto ->
                        try { dto.toDomain() } catch (e: Exception) { null }
                    }.sortedByDescending { it.createdAt }
                    trySend(properties)
                }
            }
        awaitClose { subscription.remove() }
    }.flowOn(ioDispatcher)

    override fun getPropertyById(id: String): Flow<Property?> = callbackFlow {
        val cacheJob = launch {
            propertyDao.observeById(id)
                .map { it?.toPublicDomainOrNull() }
                .distinctUntilChanged()
                .collect { trySend(it) }
        }

        val subscription = firestore.collection("properties").document(id)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    android.util.Log.e("FirebasePropertyRepo", "getPropertyById error: ${error.message}", error)
                    _isOffline.value = true
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val property = if (snapshot.exists()) {
                        try {
                            snapshot.toObject(PropertyDto::class.java)?.toDomain()
                        } catch (e: Exception) {
                            null
                        }
                    } else {
                        null
                    }
                    launch {
                        // A cache-sourced snapshot must neither wipe the Room copy nor
                        // refresh cachedAt; only an authoritative server response may
                        // update the offline cache.
                        if (!snapshot.metadata.isFromCache) {
                            cacheProperty(id, property)
                            _lastSynced.value = System.currentTimeMillis()
                            _isOffline.value = false
                        }
                        // A cache-sourced "missing document" must not hide a Room row.
                        if (property != null || !snapshot.metadata.isFromCache) {
                            trySend(property)
                        }
                    }
                }
            }
        awaitClose {
            subscription.remove()
            cacheJob.cancel()
        }
    }.flowOn(ioDispatcher)

    override suspend fun addProperty(property: Property): Result<Unit> {
        return try {
            val isLocalUri: (String) -> Boolean = { img ->
                img.startsWith("content://") || img.startsWith("file:/")
            }
            // Preserve existing HTTPS URLs and any legacy Base64 data URIs untouched.
            val existingRemoteImages = property.images.filterNot(isLocalUri)
            val localImages = property.images.filter(isLocalUri)

            // Worker /media/upload-url requires the Firestore property document to exist
            // and be owned by the caller before issuing a signed Supabase upload URL.
            val initialProperty = property.copy(images = existingRemoteImages)
            val dto = PropertyDto.fromDomain(initialProperty)
            firestore.collection("properties").document(property.id).set(dto).await()

            val uploadedUrls = mutableListOf<String>()
            for (localUri in localImages) {
                val publicUrl = mediaUploader.uploadPropertyPhoto(property.id, localUri)
                uploadedUrls.add(publicUrl)
            }

            val finalImages = existingRemoteImages + uploadedUrls
            val propertyWithUrls = property.copy(images = finalImages)
            cacheProperty(propertyWithUrls.id, propertyWithUrls)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun updatePropertyStatus(id: String, status: PropertyStatus): Result<Unit> {
        return try {
            firestore.collection("properties").document(id).update("status", status.name).await()
            refreshCachedProperty(id)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override fun getPropertiesByOwner(ownerId: String): Flow<List<Property>> = callbackFlow {
        val subscription = firestore.collection("properties")
            .whereEqualTo("ownerId", ownerId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    _isOffline.value = true
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    recordNetworkSync(snapshot.metadata.isFromCache)
                    val properties = snapshot.toObjects(PropertyDto::class.java).mapNotNull { dto ->
                        try { dto.toDomain() } catch (e: Exception) { null }
                    }.sortedByDescending { it.createdAt }
                    trySend(properties)
                }
            }
        awaitClose { subscription.remove() }
    }.flowOn(ioDispatcher)

    override suspend fun deleteProperty(id: String): Result<Unit> {
        return try {
            firestore.collection("properties").document(id).delete().await()
            withContext(ioDispatcher) { propertyDao.deleteById(id) }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun updateProperty(property: Property): Result<Unit> {
        return try {
            val updates = mutableMapOf<String, Any?>(
                "title" to property.title,
                "location" to property.location,
                "district" to property.district,
                "description" to property.description,
                "bedrooms" to property.bedrooms,
                "bathrooms" to property.bathrooms,
                "areaM2" to property.areaM2,
                "category" to property.category.name
            )
            // Paid listings must adjust pricePerMonth through the Worker so the 3%
            // upgrade fee or decrease refund is always computed server-side.
            if (property.listingPaymentStatus != "PAID") {
                updates["pricePerMonth"] = property.pricePerMonth
            }
            firestore.collection("properties").document(property.id).update(updates).await()
            cacheProperty(property.id, property)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Public listings are the only data allowed in the offline cache. */
    private fun Property.isPubliclyVisible(): Boolean =
        status == PropertyStatus.APPROVED ||
            status == PropertyStatus.AVAILABLE ||
            status == PropertyStatus.RESERVED ||
            status == PropertyStatus.RENTED

    private fun PropertyEntity.toPublicDomainOrNull(): Property? =
        toDomain().takeIf { it.isPubliclyVisible() }

    private fun recordNetworkSync(fromCache: Boolean) {
        if (!fromCache) {
            _lastSynced.value = System.currentTimeMillis()
            _isOffline.value = false
        }
    }

    private suspend fun persistPublicSnapshot(properties: List<Property>) {
        cacheMutex.withLock {
            val now = System.currentTimeMillis()
            val entities = properties
                .filter { it.isPubliclyVisible() }
                .map { PropertyEntity.fromDomain(it, now) }
            withContext(ioDispatcher) {
                propertyDao.replacePublicSnapshot(
                    properties = entities,
                    cutoff = now - CACHE_TTL_MS,
                    maxEntries = MAX_CACHED_PROPERTIES
                )
            }
        }
    }

    /** Writes Firestore-sourced data to Room; pending/rejected listings never enter the cache. */
    private suspend fun cacheProperty(id: String, property: Property?) {
        cacheMutex.withLock {
            withContext(ioDispatcher) {
                val now = System.currentTimeMillis()
                if (property != null && property.isPubliclyVisible()) {
                    propertyDao.upsert(PropertyEntity.fromDomain(property, now))
                    propertyDao.evict(now - CACHE_TTL_MS, MAX_CACHED_PROPERTIES)
                } else {
                    propertyDao.deleteById(id)
                }
            }
        }
    }

    /** Re-reads a property after an owner/admin mutation so the cache mirrors Firestore. */
    private suspend fun refreshCachedProperty(id: String) {
        val property = try {
            val snapshot = firestore.collection("properties").document(id).get().await()
            if (snapshot.exists()) {
                snapshot.toObject(PropertyDto::class.java)?.toDomain()
            } else {
                null
            }
        } catch (e: Exception) {
            android.util.Log.e("FirebasePropertyRepo", "Cache refresh failed for $id", e)
            return
        }
        cacheProperty(id, property)
    }

    private companion object {
        const val CACHE_TTL_MS = 7L * 24 * 60 * 60 * 1000
        const val MAX_CACHED_PROPERTIES = 200
    }
}


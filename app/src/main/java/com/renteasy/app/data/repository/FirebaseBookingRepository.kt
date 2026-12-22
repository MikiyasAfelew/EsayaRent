package com.renteasy.app.data.repository

import com.google.firebase.firestore.FirebaseFirestore
import com.renteasy.app.domain.model.Booking
import com.renteasy.app.domain.model.BookingStatus
import com.renteasy.app.domain.repository.BookingRepository
import com.renteasy.app.data.dto.BookingDto
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import javax.inject.Inject
import javax.inject.Singleton


@Singleton
class FirebaseBookingRepository @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val statusClient: WorkerBookingStatusClient
) : BookingRepository {

    override fun getBookingsByRenter(renterId: String): Flow<List<Booking>> = callbackFlow {
        val subscription = firestore.collection("bookings")
            .whereEqualTo("userId", renterId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val bookings = snapshot.documents.mapNotNull { doc ->
                        try {
                            doc.toObject(BookingDto::class.java)?.let { dto ->
                                dto.copy(id = dto.id.ifBlank { doc.id }).toDomain()
                            }
                        } catch (e: Exception) { null }
                    }.sortedByDescending { it.createdAt }
                    trySend(bookings)
                }
            }
        awaitClose { subscription.remove() }
    }

    override fun getBookingsByOwner(ownerId: String): Flow<List<Booking>> = callbackFlow {
        val subscription = firestore.collection("bookings")
            .whereEqualTo("ownerId", ownerId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val bookings = snapshot.documents.mapNotNull { doc ->
                        try {
                            doc.toObject(BookingDto::class.java)?.let { dto ->
                                dto.copy(id = dto.id.ifBlank { doc.id }).toDomain()
                            }
                        } catch (e: Exception) { null }
                    }.sortedByDescending { it.createdAt }
                    trySend(bookings)
                }
            }
        awaitClose { subscription.remove() }
    }

    override fun getBookingById(id: String): Flow<Booking?> = callbackFlow {
        val subscription = firestore.collection("bookings")
            .document(id)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    trySend(null)
                    return@addSnapshotListener
                }
                if (snapshot != null && snapshot.exists()) {
                    val booking = try {
                        snapshot.toObject(BookingDto::class.java)?.let { dto ->
                            dto.copy(id = dto.id.ifBlank { snapshot.id }).toDomain()
                        }
                    } catch (e: Exception) {
                        null
                    }
                    trySend(booking)
                } else {
                    trySend(null)
                }
            }
        awaitClose { subscription.remove() }
    }

    /**
     * Firestore rules deny all direct client writes to bookings. The Worker validates the
     * participant and the transition, then performs the trusted status update.
     */
    override suspend fun updateBookingStatus(id: String, status: BookingStatus): Result<Unit> {
        return statusClient.updateStatus(id, status)
    }
}


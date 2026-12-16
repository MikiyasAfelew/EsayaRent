package com.renteasy.app.data.repository

import com.google.firebase.firestore.FirebaseFirestore
import com.renteasy.app.domain.model.Booking
import com.renteasy.app.domain.model.BookingStatus
import com.renteasy.app.domain.repository.BookingRepository
import com.renteasy.app.data.dto.BookingDto
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton


@Singleton
class FirebaseBookingRepository @Inject constructor(
    private val firestore: FirebaseFirestore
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
                    val bookings = snapshot.toObjects(BookingDto::class.java).mapNotNull { dto ->
                        try { dto.toDomain() } catch (e: Exception) { null }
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
                    val bookings = snapshot.toObjects(BookingDto::class.java).mapNotNull { dto ->
                        try { dto.toDomain() } catch (e: Exception) { null }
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
                        snapshot.toObject(BookingDto::class.java)?.toDomain()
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
     * A4: the client only requests a booking status change. `paymentStatus`, commission and
     * property availability are trust fields owned by the Worker and denied by Firestore rules.
     */
    override suspend fun updateBookingStatus(id: String, status: BookingStatus): Result<Unit> {
        return try {
            firestore.collection("bookings").document(id)
                .update("status", status.name)
                .await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}


package com.renteasy.app.data.repository

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.renteasy.app.data.dto.mapReviewDocument
import com.renteasy.app.domain.model.Booking
import com.renteasy.app.domain.model.BookingStatus
import com.renteasy.app.domain.model.Review
import com.renteasy.app.domain.repository.RatingSummary
import com.renteasy.app.domain.repository.ReviewPage
import com.renteasy.app.domain.repository.ReviewRepository
import com.renteasy.app.domain.repository.ReviewResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Review reads come from the public Firestore review subcollection and the property aggregate.
 * Submission is delegated to [WorkerReviewClient]; no review or aggregate is written locally.
 */
@Singleton
class WorkerReviewRepository @Inject constructor(
    private val client: WorkerReviewClient,
    private val firestore: FirebaseFirestore
) : ReviewRepository {

    override suspend fun submitReview(
        propertyId: String,
        bookingId: String,
        rating: Int,
        comment: String
    ): ReviewResult<Review> = client.submitReview(propertyId, bookingId, rating, comment)

    override fun observeReviews(propertyId: String, limit: Int): Flow<ReviewPage> {
        val id = propertyId.trim()
        if (id.isEmpty()) return flowOf(ReviewPage(emptyList(), false))
        val pageSize = limit.coerceIn(1, MAX_REVIEW_LIMIT)

        return callbackFlow {
            val registration = firestore.collection("properties")
                .document(id)
                .collection("reviews")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                // Fetch one extra document so hasMore does not require a second query.
                .limit((pageSize + 1).toLong())
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        Log.e(TAG, "Review listener failed for property $id", error)
                        // A Firestore listener terminates after an error; surface it so the UI
                        // can show a retry action instead of an endless loading/empty state.
                        close(error)
                        return@addSnapshotListener
                    }
                    if (snapshot == null) return@addSnapshotListener

                    val reviews = snapshot.documents
                        .mapNotNull { document ->
                            document.data?.let { data ->
                                mapReviewDocument(document.id, id, data)
                            }
                        }
                        .sortedWith(
                            compareByDescending<Review> { it.createdAt }
                                .thenByDescending { it.id }
                        )
                    trySend(
                        ReviewPage(
                            reviews = reviews.take(pageSize),
                            hasMore = snapshot.documents.size > pageSize
                        )
                    )
                }
            awaitClose { registration.remove() }
        }
    }

    override fun observeRatingSummary(propertyId: String): Flow<RatingSummary?> {
        val id = propertyId.trim()
        if (id.isEmpty()) return flowOf(null)

        return callbackFlow {
            val registration = firestore.collection("properties")
                .document(id)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        Log.e(TAG, "Rating summary listener failed for property $id", error)
                        close(error)
                        return@addSnapshotListener
                    }
                    if (snapshot == null) return@addSnapshotListener
                    // Cache snapshots are only a fallback; the screen uses the cached property
                    // row until the authoritative server document arrives.
                    if (snapshot.metadata.isFromCache) return@addSnapshotListener

                    if (!snapshot.exists()) {
                        trySend(RatingSummary())
                        return@addSnapshotListener
                    }
                    trySend(
                        RatingSummary.fromServer(
                            average = snapshot.get("averageRating"),
                            count = snapshot.get("reviewCount")
                        )
                    )
                }
            awaitClose { registration.remove() }
        }
    }

    override suspend fun getAverageRating(propertyId: String): ReviewResult<RatingSummary> {
        val id = propertyId.trim()
        if (id.isEmpty()) {
            return ReviewResult.Failure(
                "INVALID_REQUEST",
                "A property is required to load its rating."
            )
        }
        return try {
            val snapshot = firestore.collection("properties").document(id).get().await()
            if (!snapshot.exists()) {
                return ReviewResult.Failure("NOT_FOUND", "We couldn't find this property.")
            }
            ReviewResult.Success(
                RatingSummary.fromServer(
                    average = snapshot.get("averageRating"),
                    count = snapshot.get("reviewCount")
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ReviewResult.Failure(
                code = "NETWORK",
                message = "We couldn't load the rating summary. Check your connection and try again.",
                retryable = true
            )
        }
    }

    override suspend fun getReviewedBookingIds(
        userId: String,
        bookings: List<Booking>
    ): Set<String> {
        val uid = userId.trim()
        if (uid.isEmpty()) return emptySet()
        val eligible = bookings.filter {
            it.status == BookingStatus.COMPLETED &&
                it.userId == uid &&
                it.propertyId.isNotBlank()
        }
        if (eligible.isEmpty()) return emptySet()

        return coroutineScope {
            eligible.map { booking ->
                async {
                    try {
                        val snapshot = firestore.collection("properties")
                            .document(booking.propertyId)
                            .collection("reviews")
                            // One review per booking, so a single equality filter is enough and
                            // avoids requiring a composite index.
                            .whereEqualTo("bookingId", booking.id)
                            .limit(1)
                            .get()
                            .await()
                        val reviewed = snapshot.documents.any { document ->
                            document.getString("userId") == uid
                        }
                        if (reviewed) booking.id else null
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // A failed lookup must not crash My Bookings or re-enable the action;
                        // the Worker still rejects duplicates on submit.
                        Log.e(TAG, "Unable to load reviewed state for booking ${booking.id}", e)
                        null
                    }
                }
            }.awaitAll().filterNotNull().toSet()
        }
    }

    private companion object {
        const val TAG = "WorkerReviewRepository"
        const val MAX_REVIEW_LIMIT = 100
    }
}

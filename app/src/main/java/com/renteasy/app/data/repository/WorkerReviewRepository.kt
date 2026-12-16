package com.renteasy.app.data.repository

import com.google.firebase.firestore.FirebaseFirestore
import com.renteasy.app.data.dto.mapReviewDocument
import com.renteasy.app.domain.model.Review
import com.renteasy.app.domain.repository.RatingSummary
import com.renteasy.app.domain.repository.ReviewRepository
import com.renteasy.app.domain.repository.ReviewResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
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

    override fun observeReviews(propertyId: String): Flow<List<Review>> {
        val id = propertyId.trim()
        if (id.isEmpty()) return flowOf(emptyList())

        return callbackFlow {
            val registration = firestore.collection("properties")
                .document(id)
                .collection("reviews")
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        // Keep the UI usable; a later snapshot can still populate the list.
                        trySend(emptyList())
                        return@addSnapshotListener
                    }
                    if (snapshot != null) {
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
                        trySend(reviews)
                    }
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
}

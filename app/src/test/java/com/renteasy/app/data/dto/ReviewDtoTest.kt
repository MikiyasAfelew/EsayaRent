package com.renteasy.app.data.dto

import com.google.firebase.Timestamp
import com.renteasy.app.domain.model.Review
import com.renteasy.app.domain.repository.RatingSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class ReviewDtoTest {

    private val request = SubmitReviewRequest(
        propertyId = "property-1",
        bookingId = "booking-1",
        rating = 4,
        comment = "Great stay"
    )

    @Test
    fun `nested worker response maps the created review`() {
        val response = ReviewDto(
            review = ReviewDto(
                id = "review-1",
                bookingId = "booking-1",
                propertyId = "property-1",
                userId = "user-1",
                userName = "Abebe",
                rating = 4,
                comment = "  Spotless  ",
                createdAt = 1_718_000_000_000L,
                verified = true
            ),
            averageRating = 4.8,
            reviewCount = 3
        )

        val review = response.toCreatedReview(request = request)

        assertNotNull(review)
        assertEquals("review-1", review!!.id)
        assertEquals("booking-1", review.bookingId)
        assertEquals("property-1", review.propertyId)
        assertEquals("user-1", review.userId)
        assertEquals("Abebe", review.userName)
        assertEquals(4, review.rating)
        assertEquals("Spotless", review.comment)
        assertEquals(1_718_000_000_000L, review.createdAt)
        assertTrue(review.isVerified)
    }

    @Test
    fun `direct response shape maps only when the created review is identifiable`() {
        val response = ReviewDto(
            id = "review-1",
            bookingId = "booking-1",
            propertyId = "property-1",
            rating = 4,
            comment = null,
            createdAt = "2026-12-15T10:30:00Z"
        )

        val review = response.toCreatedReview(request = request)

        assertNotNull(review)
        assertEquals("review-1", review!!.id)
        assertEquals("booking-1", review.bookingId)
        assertEquals("property-1", review.propertyId)
        assertEquals("Verified Renter", review.userName)
        assertEquals(4, review.rating)
        assertEquals("", review.comment)
        assertEquals(Instant.parse("2026-12-15T10:30:00Z").toEpochMilli(), review.createdAt)
    }

    @Test
    fun `aggregate only and empty responses never fabricate a created review`() {
        val aggregateOnly = ReviewDto(averageRating = 4.8, reviewCount = 3)
        assertNull(aggregateOnly.toCreatedReview(request = request))

        val emptyData = ReviewDto()
        assertNull(emptyData.toCreatedReview(request = request))

        val nestedAggregateOnly = ReviewDto(
            review = ReviewDto(
                bookingId = "booking-1",
                propertyId = "property-1",
                rating = 4
            )
        )
        assertNull(nestedAggregateOnly.toCreatedReview(request = request))
    }

    @Test
    fun `created review must match the requested booking property and rating`() {
        val mismatchedBooking = ReviewDto(
            id = "review-1",
            bookingId = "booking-2",
            propertyId = "property-1",
            rating = 4
        )
        assertNull(mismatchedBooking.toCreatedReview(request = request))

        val mismatchedProperty = ReviewDto(
            id = "review-1",
            bookingId = "booking-1",
            propertyId = "property-2",
            rating = 4
        )
        assertNull(mismatchedProperty.toCreatedReview(request = request))

        val mismatchedRating = ReviewDto(
            id = "review-1",
            bookingId = "booking-1",
            propertyId = "property-1",
            rating = 5
        )
        assertNull(mismatchedRating.toCreatedReview(request = request))
    }

    @Test
    fun `out of range response rating is rejected`() {
        val response = ReviewDto(
            id = "review-1",
            bookingId = "booking-1",
            propertyId = "property-1",
            rating = 6
        )

        assertNull(response.toCreatedReview(request = request))
    }

    @Test
    fun `timestamp parser supports firestore epoch map and iso values`() {
        assertEquals(1_718_000_000_000L, parseReviewTimestamp(1_718_000_000_000L))
        assertEquals(1_718_000_000_000L, parseReviewTimestamp("1718000000000"))
        assertEquals(
            Instant.parse("2026-12-15T10:30:00Z").toEpochMilli(),
            parseReviewTimestamp("2026-12-15T10:30:00Z")
        )
        assertEquals(
            1_718_000_000_500L,
            parseReviewTimestamp(Timestamp(1_718_000_000L, 500_000_000))
        )
        assertEquals(
            1_718_000_000_250L,
            parseReviewTimestamp(mapOf("seconds" to 1_718_000_000L, "nanoseconds" to 250_000_000L))
        )
        assertNull(parseReviewTimestamp("not-a-date"))
        assertNull(parseReviewTimestamp(null))
    }

    @Test
    fun `firestore document mapping uses document id and defensive defaults`() {
        val review = mapReviewDocument(
            documentId = "review-doc-1",
            propertyId = "property-1",
            data = mapOf(
                "bookingId" to "booking-1",
                "userId" to "user-1",
                "rating" to 4.0,
                "comment" to "  Nice flat  ",
                "createdAt" to 1_718_000_000_000L
            )
        )

        assertNotNull(review)
        assertEquals("review-doc-1", review!!.id)
        assertEquals("property-1", review.propertyId)
        assertEquals("booking-1", review.bookingId)
        assertEquals("Verified Renter", review.userName)
        assertEquals(4, review.rating)
        assertEquals("Nice flat", review.comment)
        assertTrue(review.isVerified)
    }

    @Test
    fun `firestore document mapping skips malformed reviews`() {
        assertNull(mapReviewDocument("review-1", "property-1", emptyMap()))
        assertNull(
            mapReviewDocument(
                "review-1",
                "property-1",
                mapOf("rating" to 9, "bookingId" to "booking-1")
            )
        )
    }

    @Test
    fun `rating summary clamps server values and can fall back to the review list`() {
        assertEquals(
            RatingSummary(0f, 0),
            RatingSummary.fromServer(average = "oops", count = -2)
        )
        assertEquals(
            RatingSummary(5f, 7),
            RatingSummary.fromServer(average = 9.5, count = 7.0)
        )

        val reviews = listOf(
            Review(
                id = "r1",
                bookingId = "b1",
                propertyId = "p1",
                userId = "u1",
                rating = 5,
                comment = "Great"
            ),
            Review(
                id = "r2",
                bookingId = "b2",
                propertyId = "p1",
                userId = "u2",
                rating = 4,
                comment = "Good"
            )
        )
        assertEquals(
            RatingSummary(4.5f, 2),
            RatingSummary.fromReviews(reviews)
        )
        assertEquals(RatingSummary(0f, 0), RatingSummary.fromReviews(emptyList()))
    }
}

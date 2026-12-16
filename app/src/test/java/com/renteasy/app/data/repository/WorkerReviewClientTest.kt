package com.renteasy.app.data.repository

import com.google.gson.Gson
import com.renteasy.app.data.api.ReviewApi
import com.renteasy.app.data.network.IdTokenProvider
import com.renteasy.app.domain.repository.DUPLICATE_REVIEW_MESSAGE
import com.renteasy.app.domain.repository.ReviewResult
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

class WorkerReviewClientTest {

    private lateinit var server: MockWebServer
    private lateinit var client: WorkerReviewClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = buildClient("id-token")
    }

    @After
    fun tearDown() {
        try {
            server.shutdown()
        } catch (_: Exception) {
            // Already shut down by a connection-failure test.
        }
    }

    private fun buildClient(token: String?): WorkerReviewClient {
        val api = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(ReviewApi::class.java)
        return WorkerReviewClient(
            api = api,
            tokenProvider = FakeTokenProvider(token),
            gson = Gson()
        )
    }

    private fun respond(status: Int, body: String) {
        server.enqueue(
            MockResponse()
                .setResponseCode(status)
                .setHeader("Content-Type", "application/json")
                .setBody(body)
        )
    }

    @Test
    fun `submit sends bearer token and maps the created review`() = runTest {
        respond(
            200,
            """
            {
              "ok": true,
              "data": {
                "review": {
                  "id": "review-1",
                  "bookingId": "booking-1",
                  "propertyId": "property-1",
                  "userId": "user-1",
                  "userName": "Abebe",
                  "rating": 5,
                  "comment": "Great stay",
                  "createdAt": 1718000000000,
                  "verified": true
                },
                "averageRating": 4.8,
                "reviewCount": 3
              }
            }
            """.trimIndent()
        )

        val result = client.submitReview(
            propertyId = "property-1",
            bookingId = "booking-1",
            rating = 5,
            comment = "  Great stay  "
        )

        assertTrue(result is ReviewResult.Success)
        val review = (result as ReviewResult.Success).value
        assertEquals("review-1", review.id)
        assertEquals("booking-1", review.bookingId)
        assertEquals("property-1", review.propertyId)
        assertEquals("Abebe", review.userName)
        assertEquals(5, review.rating)
        assertEquals("Great stay", review.comment)
        assertTrue(review.isVerified)

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/reviews", request.path)
        assertEquals("Bearer id-token", request.getHeader("Authorization"))
        val body = request.body.readUtf8()
        assertTrue(body.contains("\"propertyId\":\"property-1\""))
        assertTrue(body.contains("\"bookingId\":\"booking-1\""))
        assertTrue(body.contains("\"rating\":5"))
        assertTrue(body.contains("\"comment\":\"Great stay\""))
    }

    @Test
    fun `aggregate only success response is invalid and never fabricates a review`() = runTest {
        respond(
            200,
            """{"ok":true,"data":{"averageRating":4.8,"reviewCount":3}}"""
        )

        val result = client.submitReview("property-1", "booking-1", 5, "Great")

        val failure = result as ReviewResult.Failure
        assertEquals("INVALID_RESPONSE", failure.code)
        assertTrue(failure.retryable)
    }

    @Test
    fun `duplicate envelope code maps to a clear final failure`() = runTest {
        respond(
            200,
            """
            {
              "ok": false,
              "error": {
                "code": "REVIEW_EXISTS",
                "message": "A review already exists for this booking."
              }
            }
            """.trimIndent()
        )

        val result = client.submitReview("property-1", "booking-1", 5, "Great")

        val failure = result as ReviewResult.Failure
        assertEquals("ALREADY_REVIEWED", failure.code)
        assertEquals(DUPLICATE_REVIEW_MESSAGE, failure.message)
        assertFalse(failure.retryable)
        assertNull(failure.httpStatus)
    }

    @Test
    fun `http 409 is treated as a duplicate even without an error body`() = runTest {
        respond(409, "")

        val result = client.submitReview("property-1", "booking-1", 5, "Great")

        val failure = result as ReviewResult.Failure
        assertEquals("ALREADY_REVIEWED", failure.code)
        assertEquals(DUPLICATE_REVIEW_MESSAGE, failure.message)
        assertFalse(failure.retryable)
        assertEquals(409, failure.httpStatus)
    }

    @Test
    fun `ineligible booking maps to a non-retryable failure with the server message`() = runTest {
        respond(
            422,
            """
            {
              "ok": false,
              "error": {
                "code": "BOOKING_NOT_ELIGIBLE",
                "message": "Only completed bookings can be reviewed."
              }
            }
            """.trimIndent()
        )

        val result = client.submitReview("property-1", "booking-1", 5, "Great")

        val failure = result as ReviewResult.Failure
        assertEquals("BOOKING_NOT_ELIGIBLE", failure.code)
        assertEquals("Only completed bookings can be reviewed.", failure.message)
        assertFalse(failure.retryable)
        assertEquals(422, failure.httpStatus)
    }

    @Test
    fun `server errors are retryable`() = runTest {
        respond(
            503,
            """{"ok":false,"error":{"code":"WORKER_DOWN","message":"Review service is temporarily unavailable."}}"""
        )

        val result = client.submitReview("property-1", "booking-1", 5, "Great")

        val failure = result as ReviewResult.Failure
        assertEquals("WORKER_DOWN", failure.code)
        assertTrue(failure.retryable)
        assertEquals(503, failure.httpStatus)
    }

    @Test
    fun `network failures are retryable`() = runTest {
        server.shutdown()

        val result = client.submitReview("property-1", "booking-1", 5, "Great")

        val failure = result as ReviewResult.Failure
        assertEquals("NETWORK", failure.code)
        assertTrue(failure.retryable)
    }

    @Test
    fun `signed out users never call the network`() = runTest {
        val signedOut = buildClient(token = null)

        val result = signedOut.submitReview("property-1", "booking-1", 5, "Great")

        val failure = result as ReviewResult.Failure
        assertEquals("UNAUTHORIZED", failure.code)
        assertFalse(failure.retryable)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `invalid ratings and overlong comments are rejected locally`() = runTest {
        val invalidRating = client.submitReview("property-1", "booking-1", 0, "Great") as ReviewResult.Failure
        assertEquals("INVALID_RATING", invalidRating.code)

        val tooLong = "x".repeat(1_001)
        val invalidComment = client.submitReview("property-1", "booking-1", 5, tooLong) as ReviewResult.Failure
        assertEquals("INVALID_COMMENT", invalidComment.code)

        assertEquals(0, server.requestCount)
    }

    @Test
    fun `missing data and malformed JSON are retryable invalid responses`() = runTest {
        respond(200, """{"ok":true}""")
        val missingData = client.submitReview("property-1", "booking-1", 5, "Great") as ReviewResult.Failure
        assertEquals("INVALID_RESPONSE", missingData.code)
        assertTrue(missingData.retryable)

        respond(200, "not-json")
        val malformed = client.submitReview("property-1", "booking-1", 5, "Great") as ReviewResult.Failure
        assertEquals("INVALID_RESPONSE", malformed.code)
        assertTrue(malformed.retryable)
    }

    private class FakeTokenProvider(private val token: String?) : IdTokenProvider {
        override suspend fun idToken(forceRefresh: Boolean): String? = token
    }
}

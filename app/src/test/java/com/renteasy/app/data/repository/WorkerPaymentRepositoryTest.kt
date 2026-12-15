package com.renteasy.app.data.repository

import com.google.gson.Gson
import com.renteasy.app.data.api.PaymentApi
import com.renteasy.app.data.network.IdTokenProvider
import com.renteasy.app.domain.model.PaymentStatus
import com.renteasy.app.domain.repository.PaymentResult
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
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

class WorkerPaymentRepositoryTest {

    private lateinit var server: MockWebServer
    private lateinit var repository: WorkerPaymentRepository

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        repository = buildRepository("id-token")
    }

    @After
    fun tearDown() {
        try {
            server.shutdown()
        } catch (_: Exception) {
            // Already shut down by a connection-failure test.
        }
    }

    private fun buildRepository(token: String?): WorkerPaymentRepository {
        val api = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(PaymentApi::class.java)
        return WorkerPaymentRepository(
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
    fun `create intent sends bearer token and ISO dates and maps the envelope`() = runTest {
        respond(
            200,
            """
            {
              "ok": true,
              "data": {
                "txRef": "TX-1718000000",
                "checkoutUrl": "https://checkout.chapa.co/test/abc",
                "bookingId": "booking-1",
                "amount": 15000,
                "currency": "ETB"
              }
            }
            """.trimIndent()
        )

        val result = repository.createIntent(
            propertyId = "property-1",
            startDate = dateMillis("2026-01-10"),
            endDate = dateMillis("2026-02-09")
        )

        assertTrue(result is PaymentResult.Success)
        val intent = (result as PaymentResult.Success).value
        assertEquals("TX-1718000000", intent.txRef)
        assertEquals("https://checkout.chapa.co/test/abc", intent.checkoutUrl)
        assertEquals("booking-1", intent.bookingId)
        assertEquals(15000, intent.amount)
        assertEquals("ETB", intent.currency)

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/payments/intent", request.path)
        assertEquals("Bearer id-token", request.getHeader("Authorization"))
        val body = request.body.readUtf8()
        assertTrue(body.contains("\"propertyId\":\"property-1\""))
        assertTrue(body.contains("\"startDate\":\"2026-01-10\""))
        assertTrue(body.contains("\"endDate\":\"2026-02-09\""))
    }

    @Test
    fun `create intent error envelope maps to a non-retryable failure`() = runTest {
        respond(
            200,
            """
            {
              "ok": false,
              "error": {
                "code": "PROPERTY_UNAVAILABLE",
                "message": "This property is not available for those dates."
              }
            }
            """.trimIndent()
        )

        val result = repository.createIntent("property-1", dateMillis("2026-01-10"), dateMillis("2026-02-09"))

        val failure = result as PaymentResult.Failure
        assertEquals("PROPERTY_UNAVAILABLE", failure.code)
        assertEquals("This property is not available for those dates.", failure.message)
        assertFalse(failure.retryable)
        assertNull(failure.httpStatus)
    }

    @Test
    fun `create intent server error is retryable`() = runTest {
        respond(
            503,
            """{"ok":false,"error":{"code":"WORKER_DOWN","message":"Payment service is temporarily unavailable."}}"""
        )

        val result = repository.createIntent("property-1", dateMillis("2026-01-10"), dateMillis("2026-02-09"))

        val failure = result as PaymentResult.Failure
        assertEquals("WORKER_DOWN", failure.code)
        assertTrue(failure.retryable)
        assertEquals(503, failure.httpStatus)
    }

    @Test
    fun `create intent rejects an insecure checkout url`() = runTest {
        respond(
            200,
            """
            {
              "ok": true,
              "data": {
                "txRef": "TX-1",
                "checkoutUrl": "http://checkout.chapa.co/test",
                "bookingId": "booking-1"
              }
            }
            """.trimIndent()
        )

        val result = repository.createIntent("property-1", dateMillis("2026-01-10"), dateMillis("2026-02-09"))

        val failure = result as PaymentResult.Failure
        assertEquals("INVALID_CHECKOUT_URL", failure.code)
        assertFalse(failure.retryable)
    }

    @Test
    fun `create intent requires a signed-in user without calling the network`() = runTest {
        val signedOutRepository = buildRepository(token = null)

        val result = signedOutRepository.createIntent(
            "property-1",
            dateMillis("2026-01-10"),
            dateMillis("2026-02-09")
        )

        val failure = result as PaymentResult.Failure
        assertEquals("UNAUTHORIZED", failure.code)
        assertFalse(failure.retryable)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `create intent rejects invalid dates before calling the network`() = runTest {
        val sameDay = dateMillis("2026-01-10")

        val result = repository.createIntent("property-1", sameDay, sameDay)

        val failure = result as PaymentResult.Failure
        assertEquals("INVALID_DATES", failure.code)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `get payment maps server statuses and never treats unknown as paid`() = runTest {
        suspend fun fetch(status: String): PaymentResult<com.renteasy.app.domain.model.Payment> {
            respond(
                200,
                """
                {
                  "ok": true,
                  "data": {
                    "txRef": "TX-1",
                    "bookingId": "booking-1",
                    "amount": 15000,
                    "currency": "ETB",
                    "status": "$status",
                    "rawStatus": "$status",
                    "method": "CHAPA",
                    "verifiedAt": "1718000000000"
                  }
                }
                """.trimIndent()
            )
            return repository.getPayment("TX-1")
        }

        val success = (fetch("SUCCESS") as PaymentResult.Success).value
        assertEquals(PaymentStatus.SUCCESS, success.status)
        assertEquals(15000, success.amount)
        assertEquals("CHAPA", success.method)
        assertEquals(1718000000000L, success.verifiedAt)

        assertEquals(PaymentStatus.CANCELLED, (fetch("CANCELLED") as PaymentResult.Success).value.status)
        assertEquals(PaymentStatus.FAILED, (fetch("FAILED") as PaymentResult.Success).value.status)
        assertEquals(PaymentStatus.PENDING, (fetch("SOMETHING_NEW") as PaymentResult.Success).value.status)
        assertEquals(PaymentStatus.SUCCESS, (fetch("PAID") as PaymentResult.Success).value.status)

        assertEquals(5, server.requestCount)
        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/payments/TX-1", request.path)
        assertEquals("Bearer id-token", request.getHeader("Authorization"))
    }

    @Test
    fun `get payment rejects a response for another tx ref`() = runTest {
        respond(
            200,
            """
            {
              "ok": true,
              "data": {
                "txRef": "TX-OTHER",
                "bookingId": "booking-1",
                "amount": 15000,
                "currency": "ETB",
                "status": "SUCCESS"
              }
            }
            """.trimIndent()
        )

        val result = repository.getPayment("TX-1")

        val failure = result as PaymentResult.Failure
        assertEquals("TX_REF_MISMATCH", failure.code)
        assertFalse(failure.retryable)
    }

    @Test
    fun `get payment treats ok true without data as a retryable invalid response`() = runTest {
        respond(200, """{"ok":true}""")

        val result = repository.getPayment("TX-1")

        val failure = result as PaymentResult.Failure
        assertEquals("INVALID_RESPONSE", failure.code)
        assertTrue(failure.retryable)
    }

    @Test
    fun `get payment maps HTTP errors to retryable and non-retryable failures`() = runTest {
        respond(404, """{"ok":false,"error":{"code":"PAYMENT_NOT_FOUND","message":"No such payment."}}""")
        val notFound = repository.getPayment("TX-404") as PaymentResult.Failure
        assertEquals("PAYMENT_NOT_FOUND", notFound.code)
        assertFalse(notFound.retryable)
        assertEquals(404, notFound.httpStatus)

        respond(429, """{"ok":false,"error":{"code":"RATE_LIMITED","message":"Slow down."}}""")
        val limited = repository.getPayment("TX-1") as PaymentResult.Failure
        assertEquals("RATE_LIMITED", limited.code)
        assertTrue(limited.retryable)

        respond(401, "")
        val unauthorized = repository.getPayment("TX-1") as PaymentResult.Failure
        assertEquals("UNAUTHORIZED", unauthorized.code)
        assertFalse(unauthorized.retryable)
    }

    @Test
    fun `get payment maps malformed JSON to a retryable invalid response`() = runTest {
        respond(200, "not-json")

        val result = repository.getPayment("TX-1")

        val failure = result as PaymentResult.Failure
        assertEquals("INVALID_RESPONSE", failure.code)
        assertTrue(failure.retryable)
    }

    @Test
    fun `get payment maps connection failures to a retryable network error`() = runTest {
        server.shutdown()

        val result = repository.getPayment("TX-1")

        val failure = result as PaymentResult.Failure
        assertEquals("NETWORK", failure.code)
        assertTrue(failure.retryable)
    }

    @Test
    fun `formatPaymentDate stays on the UTC calendar day`() {
        assertEquals("2026-01-10", formatPaymentDate(dateMillis("2026-01-10")))
    }

    private fun dateMillis(isoDate: String): Long {
        val formatter = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        formatter.timeZone = TimeZone.getTimeZone("UTC")
        return formatter.parse(isoDate)!!.time
    }

    private class FakeTokenProvider(private val token: String?) : IdTokenProvider {
        override suspend fun idToken(forceRefresh: Boolean): String? = token
    }
}

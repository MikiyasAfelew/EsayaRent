package com.renteasy.app.data.repository

import com.renteasy.app.data.api.ListingPaymentApi
import com.renteasy.app.data.dto.CancelListingDto
import com.renteasy.app.data.dto.FreeBookingRequest
import com.renteasy.app.data.dto.FreeBookingResponseDto
import com.renteasy.app.data.dto.ListingPaymentIntentDto
import com.renteasy.app.data.dto.ListingPaymentIntentRequest
import com.renteasy.app.data.dto.ListingPaymentStatusDto
import com.renteasy.app.data.dto.PriceAdjustmentDto
import com.renteasy.app.data.dto.PriceAdjustmentRequest
import com.renteasy.app.data.dto.ResubmitListingDto
import com.renteasy.app.data.network.IdTokenProvider
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ceil

/**
 * Clean client wrapper around the Worker's owner listing-fee endpoints
 * and free renter viewing/booking requests.
 */
@Singleton
class WorkerListingPaymentRepository @Inject constructor(
    private val api: ListingPaymentApi,
    private val tokenProvider: IdTokenProvider
) {
    /** Preview only — the Worker is always the source of truth for fee calculation. */
    fun previewListingFee(pricePerMonth: Int): Int {
        if (pricePerMonth <= 0) return 0
        return ceil(pricePerMonth * LISTING_FEE_RATE).toInt().coerceAtLeast(1)
    }

    suspend fun createInitialPaymentIntent(propertyId: String): Result<ListingPaymentIntentDto> =
        runCatching {
            val env = api.createListingPaymentIntent(
                authorization = requireBearerToken(),
                request = ListingPaymentIntentRequest(propertyId = propertyId)
            )
            if (!env.ok || env.data == null) {
                throw Exception(env.error?.message ?: "Could not start listing fee payment.")
            }
            env.data
        }

    suspend fun verifyPayment(txRef: String): Result<ListingPaymentStatusDto> =
        runCatching {
            val env = api.getListingPaymentStatus(
                authorization = requireBearerToken(),
                txRef = txRef
            )
            if (!env.ok || env.data == null) {
                throw Exception(env.error?.message ?: "Could not verify listing fee payment.")
            }
            env.data
        }

    suspend fun adjustPrice(propertyId: String, newPrice: Int): Result<PriceAdjustmentDto> =
        runCatching {
            if (newPrice <= 0) throw IllegalArgumentException("Enter a valid positive price.")
            val env = api.adjustListingPrice(
                authorization = requireBearerToken(),
                propertyId = propertyId,
                request = PriceAdjustmentRequest(newPrice = newPrice)
            )
            if (!env.ok || env.data == null) {
                throw Exception(env.error?.message ?: "Could not update listing price.")
            }
            env.data
        }

    suspend fun cancelListing(propertyId: String): Result<CancelListingDto> =
        runCatching {
            val env = api.cancelListing(
                authorization = requireBearerToken(),
                propertyId = propertyId
            )
            if (!env.ok || env.data == null) {
                throw Exception(env.error?.message ?: "Could not cancel listing.")
            }
            env.data
        }

    suspend fun resubmitListing(propertyId: String): Result<ResubmitListingDto> =
        runCatching {
            val env = api.resubmitListing(
                authorization = requireBearerToken(),
                propertyId = propertyId
            )
            if (!env.ok || env.data == null) {
                throw Exception(env.error?.message ?: "Could not resubmit listing.")
            }
            env.data
        }

    suspend fun sendFreeBookingRequest(
        propertyId: String,
        startDate: Long? = null,
        endDate: Long? = null
    ): Result<FreeBookingResponseDto> = runCatching {
        val env = api.createFreeBookingRequest(
            authorization = requireBearerToken(),
            request = FreeBookingRequest(
                propertyId = propertyId,
                startDate = startDate,
                endDate = endDate
            )
        )
        if (!env.ok || env.data == null) {
            throw Exception(env.error?.message ?: "Could not send booking request.")
        }
        env.data
    }

    private suspend fun requireBearerToken(): String {
        val token = tokenProvider.idToken()?.takeIf { it.isNotBlank() }
            ?: throw Exception("Please sign in to continue.")
        return "Bearer $token"
    }

    companion object {
        const val LISTING_FEE_RATE = 0.03
    }
}

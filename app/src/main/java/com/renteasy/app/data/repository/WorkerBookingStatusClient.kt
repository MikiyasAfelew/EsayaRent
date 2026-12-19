package com.renteasy.app.data.repository

import com.renteasy.app.data.api.BookingStatusApi
import com.renteasy.app.data.dto.UpdateBookingStatusRequest
import com.renteasy.app.data.network.IdTokenProvider
import com.renteasy.app.domain.model.BookingStatus
import kotlinx.coroutines.CancellationException
import retrofit2.HttpException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Requests trusted booking status changes from the Worker. Firestore rules deny all direct
 * client writes to `bookings/{id}`, so this client never patches the document itself.
 */
@Singleton
class WorkerBookingStatusClient @Inject constructor(
    private val api: BookingStatusApi,
    private val tokenProvider: IdTokenProvider
) {

    suspend fun updateStatus(id: String, status: BookingStatus): Result<Unit> {
        val bookingId = id.trim()
        if (bookingId.isEmpty()) {
            return Result.failure(IllegalArgumentException("A booking is required."))
        }
        if (status == BookingStatus.PENDING) {
            return Result.failure(IllegalArgumentException("This status is managed by the service."))
        }

        val token = try {
            tokenProvider.idToken()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        if (token.isNullOrBlank()) {
            return Result.failure(IllegalStateException("Please sign in to update this booking."))
        }

        return try {
            val envelope = api.updateStatus(
                authorization = "Bearer $token",
                bookingId = bookingId,
                request = UpdateBookingStatusRequest(status = status.name)
            )
            if (envelope.ok) {
                Result.success(Unit)
            } else {
                Result.failure(
                    IllegalStateException(
                        envelope.error?.message?.takeIf { it.isNotBlank() }
                            ?: "The booking service could not update this request."
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            Result.failure(IllegalStateException(bookingStatusHttpMessage(e.code())))
        } catch (e: IOException) {
            Result.failure(IOException("We couldn't reach the booking service. Check your connection and try again.", e))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun bookingStatusHttpMessage(code: Int): String = when (code) {
        401, 403 -> "Your session expired. Please sign in again."
        404 -> "We couldn't find this booking."
        409 -> "This booking can no longer be changed."
        in 500..599 -> "The booking service is temporarily unavailable. Please try again."
        else -> "The booking service could not update this request."
    }
}

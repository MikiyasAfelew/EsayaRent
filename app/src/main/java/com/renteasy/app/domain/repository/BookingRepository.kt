package com.renteasy.app.domain.repository

import com.renteasy.app.domain.model.Booking
import com.renteasy.app.domain.model.BookingStatus
import com.renteasy.app.domain.repository.BookingRepository
import kotlinx.coroutines.flow.Flow

interface BookingRepository {
    fun getBookingsByRenter(renterId: String): Flow<List<Booking>>
    fun getBookingsByOwner(ownerId: String): Flow<List<Booking>>
    fun getBookingById(id: String): Flow<Booking?>

    /**
     * Updates only the booking state machine value. Payment status is owned by the Worker and
     * is never written from the client.
     */
    suspend fun updateBookingStatus(id: String, status: BookingStatus): Result<Unit>
}

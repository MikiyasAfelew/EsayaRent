package com.renteasy.app.ui.screens.checkout

import com.renteasy.app.domain.model.Booking
import com.renteasy.app.domain.model.BookingStatus
import com.renteasy.app.domain.model.PaymentStatus
import com.renteasy.app.domain.model.Property
import com.renteasy.app.domain.model.PropertyCategory
import com.renteasy.app.domain.model.User
import com.renteasy.app.data.network.NetworkMonitor
import com.renteasy.app.domain.model.UserVerificationLevel
import com.renteasy.app.domain.repository.AuthRepository
import com.renteasy.app.domain.repository.BookingRepository
import com.renteasy.app.domain.repository.PropertyRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** A1: simulated checkout must never produce a paid booking. */
@OptIn(ExperimentalCoroutinesApi::class)
class CheckoutViewModelTest {

    private val bookings = RecordingBookingRepository()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(demoEnabled: Boolean, online: Boolean = true) = CheckoutViewModel(
        propertyRepository = FakePropertyRepository(),
        bookingRepository = bookings,
        authRepository = FakeAuthRepository(),
        networkMonitor = FakeNetworkMonitor(online),
        paymentDemoEnabled = demoEnabled
    ).also { it.loadProperty(PROPERTY.id) }

    @Test
    fun `payment is blocked offline and writes nothing`() {
        val vm = viewModel(demoEnabled = true, online = false)

        vm.initiateChapaPayment()

        assertFalse(vm.uiState.value.showChapaGateway)
        assertEquals(OFFLINE_PAYMENT_MESSAGE, vm.uiState.value.error)
        assertNoBookingWrites()
    }

    @Test
    fun `demo flow completed successfully writes nothing and is not a payment`() {
        val vm = viewModel(demoEnabled = true)

        vm.initiateChapaPayment()
        assertTrue(vm.uiState.value.showChapaGateway)

        vm.finalizeBookingStatus(success = true)

        assertTrue(vm.uiState.value.demoCompleted)
        assertFalse(vm.uiState.value.showChapaGateway)
        assertNoBookingWrites()
    }

    @Test
    fun `demo flow cancelled writes nothing`() {
        val vm = viewModel(demoEnabled = true)

        vm.initiateChapaPayment()
        vm.finalizeBookingStatus(success = false)

        assertFalse(vm.uiState.value.demoCompleted)
        assertNoBookingWrites()
    }

    @Test
    fun `without demo checkout fails closed with an error and no gateway`() {
        val vm = viewModel(demoEnabled = false)

        vm.initiateChapaPayment()

        assertFalse(vm.uiState.value.showChapaGateway)
        assertEquals(PAYMENT_UNAVAILABLE_MESSAGE, vm.uiState.value.error)
        assertNoBookingWrites()
    }

    @Test
    fun `finalize without an open gateway writes nothing`() {
        val vm = viewModel(demoEnabled = false)

        vm.finalizeBookingStatus(success = true)

        assertFalse(vm.uiState.value.demoCompleted)
        assertNoBookingWrites()
    }

    private fun assertNoBookingWrites() {
        assertEquals("createBooking calls", emptyList<Booking>(), bookings.created)
        assertEquals("updateBookingStatus calls", emptyList<PaymentStatus>(), bookings.paymentStatusWrites)
    }

    private class RecordingBookingRepository : BookingRepository {
        val created = mutableListOf<Booking>()
        val paymentStatusWrites = mutableListOf<PaymentStatus>()

        override suspend fun createBooking(booking: Booking): Result<Unit> {
            created += booking
            return Result.success(Unit)
        }

        override suspend fun updateBookingStatus(id: String, status: BookingStatus, paymentStatus: PaymentStatus): Result<Unit> {
            paymentStatusWrites += paymentStatus
            return Result.success(Unit)
        }

        override fun getBookingsByRenter(renterId: String): Flow<List<Booking>> = flowOf(emptyList())
        override fun getBookingsByOwner(ownerId: String): Flow<List<Booking>> = flowOf(emptyList())
        override fun getBookingById(id: String): Flow<Booking?> = flowOf(null)
    }

    private class FakeNetworkMonitor(online: Boolean = true) : NetworkMonitor {
        override val isOnline: StateFlow<Boolean> = MutableStateFlow(online)
    }

    private class FakePropertyRepository : PropertyRepository {
        override val isOffline: StateFlow<Boolean> = MutableStateFlow(false)
        override val lastSynced: StateFlow<Long?> = MutableStateFlow(null)
        override fun getPropertyById(id: String): Flow<Property?> = flowOf(PROPERTY)
        override fun getProperties(): Flow<List<Property>> = flowOf(listOf(PROPERTY))
        override fun getPropertiesByStatus(status: com.renteasy.app.domain.model.PropertyStatus): Flow<List<Property>> = flowOf(emptyList())
        override fun getPropertiesByOwner(ownerId: String): Flow<List<Property>> = flowOf(emptyList())
        override suspend fun addProperty(property: Property): Result<Unit> = error("not used")
        override suspend fun updatePropertyStatus(id: String, status: com.renteasy.app.domain.model.PropertyStatus): Result<Unit> = error("not used")
        override suspend fun deleteProperty(id: String): Result<Unit> = error("not used")
        override suspend fun updateProperty(property: Property): Result<Unit> = error("not used")
    }

    private class FakeAuthRepository : AuthRepository {
        override val currentUser: StateFlow<User?> = MutableStateFlow(USER)
        override val hasUserSession: Boolean = true
        override suspend fun signIn(email: String, password: String): Result<Unit> = error("not used")
        override suspend fun signUp(fullName: String, email: String, phone: String, password: String, isOwner: Boolean): Result<Unit> = error("not used")
        override suspend fun sendPasswordResetEmail(email: String): Result<Unit> = error("not used")
        override suspend fun sendEmailVerification(): Result<Unit> = error("not used")
        override suspend fun isEmailVerified(): Boolean = true
        override suspend fun updateProfile(fullName: String, phone: String, location: String): Result<Unit> = error("not used")
        override suspend fun uploadAvatar(uri: String): Result<String> = error("not used")
        override suspend fun updateVerificationLevel(level: UserVerificationLevel): Result<Unit> = error("not used")
        override suspend fun signOut() = Unit
    }

    private companion object {
        val PROPERTY = Property(
            id = "property-1",
            title = "Test flat",
            location = "Bole",
            district = "Bole",
            pricePerMonth = 15000,
            images = emptyList(),
            category = PropertyCategory.APARTMENT,
            ownerId = "owner-1"
        )
        val USER = User(id = "renter-1", fullName = "Test Renter", phone = "0911000000", email = "renter@example.com")
    }
}

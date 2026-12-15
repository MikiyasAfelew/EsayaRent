package com.renteasy.app.ui.screens.checkout

import androidx.lifecycle.viewModelScope
import com.renteasy.app.data.network.NetworkMonitor
import com.renteasy.app.data.session.PendingPayment
import com.renteasy.app.data.session.PendingPaymentStore
import com.renteasy.app.domain.model.Payment
import com.renteasy.app.domain.model.PaymentIntent
import com.renteasy.app.domain.model.PaymentPollingConfig
import com.renteasy.app.domain.model.PaymentStatus
import com.renteasy.app.domain.model.Property
import com.renteasy.app.domain.model.PropertyCategory
import com.renteasy.app.domain.model.PropertyStatus
import com.renteasy.app.domain.model.User
import com.renteasy.app.domain.model.UserVerificationLevel
import com.renteasy.app.domain.repository.AuthRepository
import com.renteasy.app.domain.repository.PaymentRepository
import com.renteasy.app.domain.repository.PaymentResult
import com.renteasy.app.domain.repository.PropertyRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CheckoutViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val pendingStore = InMemoryPendingPaymentStore()
    private val paymentRepository = FakePaymentRepository()
    private val networkMonitor = FakeNetworkMonitor(initialOnline = true)
    private val createdViewModels = mutableListOf<CheckoutViewModel>()

    private val pollingConfig = PaymentPollingConfig(intervalMs = 100L, timeoutMs = 500L)

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        createdViewModels.forEach { it.viewModelScope.cancel() }
        Dispatchers.resetMain()
    }

    private fun createViewModel(): CheckoutViewModel {
        return CheckoutViewModel(
            propertyRepository = FakePropertyRepository(),
            paymentRepository = paymentRepository,
            authRepository = FakeAuthRepository(),
            networkMonitor = networkMonitor,
            pendingPaymentStore = pendingStore,
            pollingConfig = pollingConfig
        ).also { createdViewModels += it }
    }

    private fun TestScope.startLoadedCheckout(): CheckoutViewModel {
        val vm = createViewModel()
        vm.onScreenStarted(PROPERTY.id)
        advanceUntilIdle()
        return vm
    }

    @Test
    fun `intent success opens checkout and persists pending reference`() = runTest(dispatcher) {
        paymentRepository.enqueueIntent(PaymentResult.Success(intent()))
        val vm = startLoadedCheckout()

        vm.startCheckout()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(CheckoutPhase.OPENING_CHECKOUT, state.phase)
        assertEquals("TX-1", state.txRef)
        assertEquals("booking-1", state.bookingId)
        assertEquals("https://checkout.chapa.co/test", state.checkoutUrl)
        assertEquals(15000, state.totalAmount)
        assertNull(state.error)

        val call = paymentRepository.createCalls.single()
        assertEquals(PROPERTY.id, call.propertyId)
        assertEquals(state.startDate, call.startDate)
        assertEquals(state.endDate, call.endDate)

        val pending = pendingStore.pending
        assertNotNull(pending)
        assertEquals("TX-1", pending?.txRef)
        assertEquals(PROPERTY.id, pending?.propertyId)
        assertEquals(USER.id, pending?.userId)
        assertEquals(15000, pending?.expectedAmount)
    }

    @Test
    fun `returning from custom tabs polls until worker confirms success`() = runTest(dispatcher) {
        paymentRepository.enqueueIntent(PaymentResult.Success(intent()))
        paymentRepository.enqueuePayment(
            PaymentResult.Success(payment(PaymentStatus.INITIATED)),
            PaymentResult.Success(payment(PaymentStatus.PENDING)),
            PaymentResult.Success(payment(PaymentStatus.SUCCESS))
        )
        val vm = startLoadedCheckout()
        vm.startCheckout()
        advanceUntilIdle()

        vm.onCheckoutLaunched()
        assertEquals(CheckoutPhase.AWAITING_PAYMENT, vm.uiState.value.phase)
        assertNull(vm.uiState.value.checkoutUrl)

        vm.onAppResumed()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(CheckoutPhase.SUCCESS, state.phase)
        assertEquals(PaymentStatus.SUCCESS, state.payment?.status)
        assertEquals(3, paymentRepository.getCalls.size)
        assertTrue(paymentRepository.getCalls.all { it == "TX-1" })
        assertNull(pendingStore.pending)
        assertNull(state.error)
    }

    @Test
    fun `failed payment fails closed and clears pending`() = runTest(dispatcher) {
        paymentRepository.enqueueIntent(PaymentResult.Success(intent()))
        paymentRepository.enqueuePayment(PaymentResult.Success(payment(PaymentStatus.FAILED)))
        val vm = startLoadedCheckout()
        vm.startCheckout()
        advanceUntilIdle()
        vm.onCheckoutLaunched()

        vm.onAppResumed()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(CheckoutPhase.FAILED, state.phase)
        assertEquals(PAYMENT_FAILED_MESSAGE, state.error)
        assertFalse(state.retryable)
        assertEquals(PaymentStatus.FAILED, state.payment?.status)
        assertNull(pendingStore.pending)
    }

    @Test
    fun `cancelled payment shows cancelled state and clears pending`() = runTest(dispatcher) {
        paymentRepository.enqueueIntent(PaymentResult.Success(intent()))
        paymentRepository.enqueuePayment(PaymentResult.Success(payment(PaymentStatus.CANCELLED)))
        val vm = startLoadedCheckout()
        vm.startCheckout()
        advanceUntilIdle()
        vm.onCheckoutLaunched()

        vm.onAppResumed()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(CheckoutPhase.CANCELLED, state.phase)
        assertEquals(PaymentStatus.CANCELLED, state.payment?.status)
        assertNull(state.error)
        assertNull(pendingStore.pending)
        assertEquals("Payment cancelled", paymentStatusLabel(PaymentStatus.CANCELLED))
    }

    @Test
    fun `verification timeout shows reconciliation and keeps pending for resume`() = runTest(dispatcher) {
        paymentRepository.enqueueIntent(PaymentResult.Success(intent()))
        // Default fake response is INITIATED forever, so polling hits the 500ms timeout.
        val vm = startLoadedCheckout()
        vm.startCheckout()
        advanceUntilIdle()
        vm.onCheckoutLaunched()

        vm.onAppResumed()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(CheckoutPhase.TIMEOUT, state.phase)
        assertEquals(PAYMENT_RECONCILIATION_MESSAGE, state.reconciliationMessage)
        assertNull(state.error)
        assertTrue(state.retryable)
        assertNotNull(pendingStore.pending)

        paymentRepository.enqueuePayment(PaymentResult.Success(payment(PaymentStatus.SUCCESS)))
        vm.retry()
        advanceUntilIdle()
        assertEquals(CheckoutPhase.SUCCESS, vm.uiState.value.phase)
        assertNull(pendingStore.pending)
    }

    @Test
    fun `reopening checkout after app kill resumes pending verification`() = runTest(dispatcher) {
        pendingStore.save(
            PendingPayment(
                txRef = "TX-1",
                propertyId = PROPERTY.id,
                userId = USER.id,
                expectedAmount = 15000,
                currency = "ETB"
            )
        )
        paymentRepository.enqueuePayment(PaymentResult.Success(payment(PaymentStatus.SUCCESS)))

        // A fresh ViewModel simulates a cold start after the app was killed in the browser.
        val vm = createViewModel()
        vm.onScreenStarted(PROPERTY.id)
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(CheckoutPhase.SUCCESS, state.phase)
        assertEquals("TX-1", state.txRef)
        assertEquals(1, paymentRepository.getCalls.size)
        assertNull(pendingStore.pending)
    }

    @Test
    fun `deep link return verifies the tx ref without opening checkout`() = runTest(dispatcher) {
        paymentRepository.enqueuePayment(
            PaymentResult.Success(payment(PaymentStatus.SUCCESS, txRef = "TX-DEEPLINK"))
        )

        val vm = createViewModel()
        vm.onScreenStarted(propertyId = null, resumeTxRef = "TX-DEEPLINK")
        advanceUntilIdle()

        assertEquals(CheckoutPhase.SUCCESS, vm.uiState.value.phase)
        assertEquals(listOf("TX-DEEPLINK"), paymentRepository.getCalls)
        assertTrue(paymentRepository.createCalls.isEmpty())
    }

    @Test
    fun `retry after intent network error requests a new intent`() = runTest(dispatcher) {
        paymentRepository.enqueueIntent(
            PaymentResult.Failure("NETWORK", "Could not reach the payment service.", retryable = true),
            PaymentResult.Success(intent())
        )
        val vm = startLoadedCheckout()

        vm.startCheckout()
        advanceUntilIdle()

        assertEquals(CheckoutPhase.FAILED, vm.uiState.value.phase)
        assertTrue(vm.uiState.value.retryable)
        assertEquals(1, paymentRepository.createCalls.size)
        assertNull(pendingStore.pending)

        vm.retry()
        advanceUntilIdle()

        assertEquals(CheckoutPhase.OPENING_CHECKOUT, vm.uiState.value.phase)
        assertEquals(2, paymentRepository.createCalls.size)
        assertNotNull(pendingStore.pending)
    }

    @Test
    fun `non-retryable intent failure never opens checkout or simulates success`() = runTest(dispatcher) {
        paymentRepository.enqueueIntent(
            PaymentResult.Failure("PROPERTY_UNAVAILABLE", "Property is no longer available.", retryable = false)
        )
        val vm = startLoadedCheckout()

        vm.startCheckout()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(CheckoutPhase.FAILED, state.phase)
        assertFalse(state.retryable)
        assertEquals("Property is no longer available.", state.error)
        assertNull(state.checkoutUrl)
        assertNull(pendingStore.pending)
        assertTrue(paymentRepository.getCalls.isEmpty())
    }

    @Test
    fun `offline checkout is blocked before calling the worker`() = runTest(dispatcher) {
        networkMonitor.online.value = false
        val vm = startLoadedCheckout()

        vm.startCheckout()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(CheckoutPhase.IDLE, state.phase)
        assertEquals(OFFLINE_PAYMENT_MESSAGE, state.error)
        assertTrue(paymentRepository.createCalls.isEmpty())
    }

    @Test
    fun `invalid date range is rejected locally`() = runTest(dispatcher) {
        val vm = startLoadedCheckout()
        val start = vm.uiState.value.startDate
        vm.updateEndDate(start)

        vm.startCheckout()
        advanceUntilIdle()

        assertEquals(CheckoutPhase.IDLE, vm.uiState.value.phase)
        assertEquals(INVALID_DATES_MESSAGE, vm.uiState.value.error)
        assertTrue(paymentRepository.createCalls.isEmpty())
    }

    @Test
    fun `transient verification network errors keep polling until success`() = runTest(dispatcher) {
        paymentRepository.enqueueIntent(PaymentResult.Success(intent()))
        paymentRepository.enqueuePayment(
            PaymentResult.Failure("NETWORK", "offline", retryable = true),
            PaymentResult.Failure("SERVER_ERROR", "503", retryable = true, httpStatus = 503),
            PaymentResult.Success(payment(PaymentStatus.SUCCESS))
        )
        val vm = startLoadedCheckout()
        vm.startCheckout()
        advanceUntilIdle()
        vm.onCheckoutLaunched()

        vm.onAppResumed()
        advanceUntilIdle()

        assertEquals(CheckoutPhase.SUCCESS, vm.uiState.value.phase)
        assertEquals(3, paymentRepository.getCalls.size)
        assertNull(pendingStore.pending)
    }

    @Test
    fun `non-retryable verification failure stops polling and fails closed`() = runTest(dispatcher) {
        paymentRepository.enqueueIntent(PaymentResult.Success(intent()))
        paymentRepository.enqueuePayment(
            PaymentResult.Failure("UNAUTHORIZED", "Your session expired. Please sign in again.", retryable = false, httpStatus = 401)
        )
        val vm = startLoadedCheckout()
        vm.startCheckout()
        advanceUntilIdle()
        vm.onCheckoutLaunched()

        vm.onAppResumed()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(CheckoutPhase.FAILED, state.phase)
        assertEquals("Your session expired. Please sign in again.", state.error)
        assertFalse(state.retryable)
        assertFalse(state.phase == CheckoutPhase.SUCCESS)
    }

    @Test
    fun `amount mismatch never shows paid`() = runTest(dispatcher) {
        paymentRepository.enqueueIntent(PaymentResult.Success(intent(amount = 15000)))
        paymentRepository.enqueuePayment(
            PaymentResult.Success(payment(PaymentStatus.SUCCESS, amount = 1))
        )
        val vm = startLoadedCheckout()
        vm.startCheckout()
        advanceUntilIdle()
        vm.onCheckoutLaunched()

        vm.onAppResumed()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(CheckoutPhase.FAILED, state.phase)
        assertEquals(PAYMENT_MISMATCH_MESSAGE, state.error)
        assertNotNull(state.reconciliationMessage)
        assertFalse(state.phase == CheckoutPhase.SUCCESS)
    }

    @Test
    fun `missing amount on success never shows paid`() = runTest(dispatcher) {
        paymentRepository.enqueueIntent(PaymentResult.Success(intent(amount = 15000)))
        paymentRepository.enqueuePayment(
            PaymentResult.Success(payment(PaymentStatus.SUCCESS, amount = 0))
        )
        val vm = startLoadedCheckout()
        vm.startCheckout()
        advanceUntilIdle()
        vm.onCheckoutLaunched()

        vm.onAppResumed()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(CheckoutPhase.FAILED, state.phase)
        assertEquals(PAYMENT_MISMATCH_MESSAGE, state.error)
        assertNotNull(state.reconciliationMessage)
        assertFalse(state.phase == CheckoutPhase.SUCCESS)
    }

    @Test
    fun `booking mismatch never shows paid`() = runTest(dispatcher) {
        paymentRepository.enqueueIntent(PaymentResult.Success(intent()))
        paymentRepository.enqueuePayment(
            PaymentResult.Success(
                payment(PaymentStatus.SUCCESS).copy(bookingId = "another-booking")
            )
        )
        val vm = startLoadedCheckout()
        vm.startCheckout()
        advanceUntilIdle()
        vm.onCheckoutLaunched()

        vm.onAppResumed()
        advanceUntilIdle()

        assertEquals(CheckoutPhase.FAILED, vm.uiState.value.phase)
        assertEquals(PAYMENT_MISMATCH_MESSAGE, vm.uiState.value.error)
    }

    @Test
    fun `browser launch failure can retry the same checkout url`() = runTest(dispatcher) {
        paymentRepository.enqueueIntent(PaymentResult.Success(intent()))
        val vm = startLoadedCheckout()
        vm.startCheckout()
        advanceUntilIdle()

        vm.onCheckoutLaunchFailed()
        advanceUntilIdle()

        assertEquals(CheckoutPhase.FAILED, vm.uiState.value.phase)
        assertEquals(NO_BROWSER_MESSAGE, vm.uiState.value.error)
        assertTrue(vm.uiState.value.retryable)
        assertEquals("https://checkout.chapa.co/test", vm.uiState.value.checkoutUrl)

        vm.retry()
        assertEquals(CheckoutPhase.OPENING_CHECKOUT, vm.uiState.value.phase)
        assertEquals(1, paymentRepository.createCalls.size)
    }

    @Test
    fun `stop waiting keeps pending reference and shows reconciliation`() = runTest(dispatcher) {
        paymentRepository.enqueueIntent(PaymentResult.Success(intent()))
        val vm = startLoadedCheckout()
        vm.startCheckout()
        advanceUntilIdle()
        vm.onCheckoutLaunched()

        vm.onAppResumed()
        advanceTimeBy(150L)

        vm.stopWaiting()
        advanceUntilIdle()

        assertEquals(CheckoutPhase.TIMEOUT, vm.uiState.value.phase)
        assertEquals(PAYMENT_RECONCILIATION_MESSAGE, vm.uiState.value.reconciliationMessage)
        assertNotNull(pendingStore.pending)
    }

    @Test
    fun `payment status labels cover every status`() {
        PaymentStatus.values().forEach { status ->
            assertTrue(paymentStatusLabel(status).isNotBlank())
        }
        assertEquals("Paid", paymentStatusLabel(PaymentStatus.SUCCESS))
        assertEquals("Payment failed", paymentStatusLabel(PaymentStatus.FAILED))
        assertEquals("Unpaid", paymentStatusLabel(PaymentStatus.UNPAID))
        assertEquals("Unknown", paymentStatusLabel(null))
    }

    @Test
    fun `checkout total scales with selected rental months`() {
        val start = startOfTodayUtc(1_700_000_000_000L)
        val thirtyDays = 30L * 24L * 60L * 60L * 1000L
        assertEquals(15000, estimateCheckoutTotal(15000, start, start + thirtyDays))
        assertEquals(30000, estimateCheckoutTotal(15000, start, start + 2 * thirtyDays))
    }

    private fun intent(
        txRef: String = "TX-1",
        amount: Int = 15000
    ) = PaymentIntent(
        txRef = txRef,
        checkoutUrl = "https://checkout.chapa.co/test",
        bookingId = "booking-1",
        amount = amount,
        currency = "ETB"
    )

    private fun payment(
        status: PaymentStatus,
        amount: Int = 15000,
        txRef: String = "TX-1"
    ) = Payment(
        txRef = txRef,
        bookingId = "booking-1",
        status = status,
        amount = amount,
        currency = "ETB",
        method = "CHAPA",
        rawStatus = status.name
    )

    private class InMemoryPendingPaymentStore : PendingPaymentStore {
        var pending: PendingPayment? = null
        override fun get(): PendingPayment? = pending
        override fun save(pending: PendingPayment) { this.pending = pending }
        override fun clear() { pending = null }
    }

    private class FakePaymentRepository : PaymentRepository {
        data class CreateCall(val propertyId: String, val startDate: Long, val endDate: Long)

        val createCalls = mutableListOf<CreateCall>()
        val getCalls = mutableListOf<String>()
        private val intentResponses = ArrayDeque<PaymentResult<PaymentIntent>>()
        private val paymentResponses = ArrayDeque<PaymentResult<Payment>>()

        fun enqueueIntent(vararg results: PaymentResult<PaymentIntent>) {
            intentResponses.addAll(results)
        }

        fun enqueuePayment(vararg results: PaymentResult<Payment>) {
            paymentResponses.addAll(results)
        }

        override suspend fun createIntent(
            propertyId: String,
            startDate: Long,
            endDate: Long
        ): PaymentResult<PaymentIntent> {
            createCalls += CreateCall(propertyId, startDate, endDate)
            return intentResponses.removeFirstOrNull()
                ?: PaymentResult.Failure("NO_RESPONSE", "No queued intent response", retryable = false)
        }

        override suspend fun getPayment(txRef: String): PaymentResult<Payment> {
            getCalls += txRef
            return paymentResponses.removeFirstOrNull()
                ?: PaymentResult.Success(
                    Payment(
                        txRef = txRef,
                        bookingId = "booking-1",
                        status = PaymentStatus.INITIATED,
                        amount = 15000,
                        currency = "ETB"
                    )
                )
        }
    }

    private class FakeNetworkMonitor(initialOnline: Boolean) : NetworkMonitor {
        val online = MutableStateFlow(initialOnline)
        override val isOnline: StateFlow<Boolean> = online
    }

    private class FakePropertyRepository : PropertyRepository {
        override val isOffline: StateFlow<Boolean> = MutableStateFlow(false)
        override val lastSynced: StateFlow<Long?> = MutableStateFlow(null)
        override fun getPropertyById(id: String): Flow<Property?> = flowOf(PROPERTY)
        override fun getProperties(): Flow<List<Property>> = flowOf(listOf(PROPERTY))
        override fun getPropertiesByStatus(status: PropertyStatus): Flow<List<Property>> = flowOf(emptyList())
        override fun getPropertiesByOwner(ownerId: String): Flow<List<Property>> = flowOf(emptyList())
        override suspend fun addProperty(property: Property): Result<Unit> = error("not used")
        override suspend fun updatePropertyStatus(id: String, status: PropertyStatus): Result<Unit> = error("not used")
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
        val USER = User(
            id = "renter-1",
            fullName = "Test Renter",
            phone = "0911000000",
            email = "renter@example.com"
        )
    }
}

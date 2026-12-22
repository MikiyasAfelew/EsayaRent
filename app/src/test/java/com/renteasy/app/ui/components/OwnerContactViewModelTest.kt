package com.renteasy.app.ui.components

import com.renteasy.app.domain.repository.OwnerContactRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OwnerContactViewModelTest {

    private val repository = FakeOwnerContactRepository()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `guest never triggers a contact lookup`() {
        val viewModel = OwnerContactViewModel(repository)

        viewModel.load("owner-1", isAuthenticated = false)

        assertNull(viewModel.ownerPhone.value)
        assertEquals(0, repository.lookupCount)
    }

    @Test
    fun `blank owner id never triggers a contact lookup`() {
        val viewModel = OwnerContactViewModel(repository)

        viewModel.load("   ", isAuthenticated = true)

        assertNull(viewModel.ownerPhone.value)
        assertEquals(0, repository.lookupCount)
    }

    @Test
    fun `authenticated caller receives the owner phone`() {
        repository.phones["owner-1"] = "+251 911 234 567"
        val viewModel = OwnerContactViewModel(repository)

        viewModel.load("owner-1", isAuthenticated = true)

        assertEquals("+251 911 234 567", viewModel.ownerPhone.value)
        assertEquals(1, repository.lookupCount)
    }

    @Test
    fun `loading a different owner replaces the previous phone`() {
        repository.phones["owner-1"] = "+251 911 111 111"
        repository.phones["owner-2"] = "+251 922 222 222"
        val viewModel = OwnerContactViewModel(repository)

        viewModel.load("owner-1", isAuthenticated = true)
        viewModel.load("owner-2", isAuthenticated = true)

        assertEquals("+251 922 222 222", viewModel.ownerPhone.value)
    }

    @Test
    fun `failed lookup stays fail closed`() {
        repository.failure = true
        val viewModel = OwnerContactViewModel(repository)

        viewModel.load("owner-1", isAuthenticated = true)

        assertNull(viewModel.ownerPhone.value)
    }

    private class FakeOwnerContactRepository : OwnerContactRepository {
        val phones = mutableMapOf<String, String>()
        var failure = false
        var lookupCount = 0

        override suspend fun getOwnerPhone(ownerId: String): Result<String?> {
            lookupCount++
            if (failure) return Result.failure(IllegalStateException("permission denied"))
            return Result.success(phones[ownerId])
        }

        override suspend fun removeLegacyOwnerPhoneFields(): Result<Int> = Result.success(0)
    }
}

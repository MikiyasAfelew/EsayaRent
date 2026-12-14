package com.renteasy.app.data

import com.renteasy.app.data.local.FavoriteDao
import com.renteasy.app.data.local.FavoriteEntity
import com.renteasy.app.data.session.SessionProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FavoritesManagerTest {

    @Test
    fun `favourites are scoped per user and cleared on logout`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val dao = FakeFavoriteDao()
        val session = MutableStateFlow<String?>("alice")
        val manager = FavoritesManager(dao, FixedSessionProvider(session), dispatcher)

        manager.toggleFavorite("property-1")
        assertEquals(setOf("property-1"), manager.favoriteIds.value)

        session.value = "bob"
        runCurrent()
        assertEquals(emptySet<String>(), manager.favoriteIds.value)

        manager.toggleFavorite("property-2")
        assertEquals(setOf("property-2"), manager.favoriteIds.value)

        session.value = "alice"
        runCurrent()
        assertEquals(setOf("property-1"), manager.favoriteIds.value)

        session.value = null
        runCurrent()
        assertTrue(dao.favorites.value.isEmpty())
        assertEquals(emptySet<String>(), manager.favoriteIds.value)
    }

    @Test
    fun `a cold start with no resolved user does not wipe favourites`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val dao = FakeFavoriteDao()
        dao.favorites.value = listOf(
            FavoriteEntity(propertyId = "property-1", userId = "alice", createdAt = 1L)
        )
        val session = MutableStateFlow<String?>(null)
        val manager = FavoritesManager(dao, FixedSessionProvider(session), dispatcher)

        // FirebaseAuth briefly reports null while restoring a persisted session.
        session.value = "alice"
        runCurrent()

        assertEquals(setOf("property-1"), manager.favoriteIds.value)
        assertEquals(1, dao.favorites.value.size)
    }

    private class FixedSessionProvider(
        private val mutableUserId: MutableStateFlow<String?>
    ) : SessionProvider {
        override val userId: StateFlow<String?> = mutableUserId.asStateFlow()
    }

    private class FakeFavoriteDao : FavoriteDao {
        val favorites = MutableStateFlow<List<FavoriteEntity>>(emptyList())

        override fun observeIds(userId: String): Flow<List<String>> = favorites.map { list ->
            list.filter { it.userId == userId }
                .sortedByDescending { it.createdAt }
                .map { it.propertyId }
        }

        override suspend fun getAll(userId: String): List<FavoriteEntity> =
            favorites.value.filter { it.userId == userId }

        override suspend fun isFavorite(userId: String, propertyId: String): Boolean =
            favorites.value.any { it.userId == userId && it.propertyId == propertyId }

        override suspend fun insert(favorite: FavoriteEntity) {
            favorites.value = favorites.value
                .filterNot { it.userId == favorite.userId && it.propertyId == favorite.propertyId } +
                favorite
        }

        override suspend fun delete(userId: String, propertyId: String) {
            favorites.value = favorites.value
                .filterNot { it.userId == userId && it.propertyId == propertyId }
        }

        override suspend fun clearForUser(userId: String) {
            favorites.value = favorites.value.filterNot { it.userId == userId }
        }

        override suspend fun clearAll() {
            favorites.value = emptyList()
        }

        override suspend fun count(): Int = favorites.value.size
    }
}

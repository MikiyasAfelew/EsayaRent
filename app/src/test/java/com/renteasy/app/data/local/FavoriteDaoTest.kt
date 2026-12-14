package com.renteasy.app.data.local

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class FavoriteDaoTest {

    private lateinit var database: AppDatabase
    private lateinit var dao: FavoriteDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = database.favoriteDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `favourites are scoped to a single user`() = runBlocking {
        dao.insert(FavoriteEntity("property-1", "alice", createdAt = 1))
        dao.insert(FavoriteEntity("property-2", "alice", createdAt = 2))
        dao.insert(FavoriteEntity("property-3", "bob", createdAt = 3))

        assertEquals(listOf("property-2", "property-1"), dao.observeIds("alice").first())
        assertEquals(listOf("property-3"), dao.observeIds("bob").first())
        assertEquals(3, dao.count())
    }

    @Test
    fun `duplicate insert replaces rather than duplicates`() = runBlocking {
        dao.insert(FavoriteEntity("property-1", "alice", createdAt = 1))
        dao.insert(FavoriteEntity("property-1", "alice", createdAt = 5))

        assertEquals(1, dao.count())
        assertTrue(dao.isFavorite("alice", "property-1"))
    }

    @Test
    fun `delete and clear only affect the target user`() = runBlocking {
        dao.insert(FavoriteEntity("property-1", "alice"))
        dao.insert(FavoriteEntity("property-2", "bob"))

        dao.delete(userId = "alice", propertyId = "property-1")

        assertFalse(dao.isFavorite("alice", "property-1"))
        assertTrue(dao.isFavorite("bob", "property-2"))

        dao.clearAll()

        assertEquals(0, dao.count())
    }
}

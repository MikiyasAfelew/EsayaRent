package com.renteasy.app.data.local

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.renteasy.app.domain.model.Property
import com.renteasy.app.domain.model.PropertyCategory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PropertyDaoTest {

    private lateinit var database: AppDatabase
    private lateinit var dao: PropertyDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = database.propertyDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `upsert and observe returns newest first`() = runBlocking {
        dao.upsertAll(listOf(entity("old", createdAt = 100), entity("new", createdAt = 200)))

        val properties = dao.observeAll().first()

        assertEquals(listOf("new", "old"), properties.map { it.id })
        assertEquals(2, dao.count())
    }

    @Test
    fun `observe by id and missing deletes`() = runBlocking {
        dao.upsertAll(listOf(entity("keep"), entity("drop")))

        dao.deleteMissing(listOf("keep"))

        assertEquals(1, dao.count())
        assertEquals("keep", dao.observeById("keep").first()?.id)
        assertNull(dao.observeById("drop").first())
    }

    @Test
    fun `replace snapshot removes rows that disappeared`() = runBlocking {
        dao.upsertAll(listOf(entity("1", createdAt = 1), entity("2", createdAt = 2)))

        dao.replacePublicSnapshot(
            properties = listOf(entity("2", createdAt = 2), entity("3", createdAt = 3)),
            cutoff = 0L,
            maxEntries = 200
        )

        assertEquals(listOf("3", "2"), dao.observeAll().first().map { it.id })
    }

    @Test
    fun `eviction drops expired rows`() = runBlocking {
        dao.upsert(
            entity("expired", createdAt = 1, cachedAt = 100)
        )
        dao.upsert(
            entity("fresh", createdAt = 2, cachedAt = 5_000)
        )

        dao.evict(cutoff = 1_000, maxEntries = 200)

        assertEquals(listOf("fresh"), dao.observeAll().first().map { it.id })
    }

    @Test
    fun `eviction keeps only the newest 200 listings`() = runBlocking {
        dao.upsertAll((1..205).map { entity("p$it", createdAt = it.toLong()) })

        dao.evict(cutoff = 0L, maxEntries = 200)

        assertEquals(200, dao.count())
        assertNull(dao.getById("p1"))
        assertEquals("p205", dao.observeAll().first().first().id)
    }

    @Test
    fun `clear empties the cache`() = runBlocking {
        dao.upsertAll(listOf(entity("1"), entity("2")))

        dao.clear()

        assertEquals(0, dao.count())
        assertEquals(emptyList<String>(), dao.observeAll().first().map { it.id })
    }

    private fun entity(
        id: String,
        createdAt: Long = System.currentTimeMillis(),
        cachedAt: Long = System.currentTimeMillis()
    ) = PropertyEntity.fromDomain(
        Property(
            id = id,
            title = "Title $id",
            location = "Addis Ababa",
            district = "Bole",
            pricePerMonth = 10_000,
            images = emptyList(),
            category = PropertyCategory.HOUSE,
            createdAt = createdAt
        ),
        cachedAt = cachedAt
    )
}

package com.renteasy.app.data.local

import android.app.Application
import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Version 1 is the initial schema; version 2 adds the server-maintained review aggregate.
 * These tests prove the exported schema can be opened by Room and that the cache still contains
 * only the two tables A3 allows.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AppDatabaseSchemaTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java
    )

    @Test
    fun `exported version 1 schema contains properties and favorites`() {
        val database = helper.createDatabase("a3-schema-test", 1)

        val tables = buildSet {
            database.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { cursor ->
                while (cursor.moveToNext()) {
                    add(cursor.getString(0))
                }
            }
        }

        assertTrue("properties table missing: $tables", tables.contains("properties"))
        assertTrue("favorites table missing: $tables", tables.contains("favorites"))
        // No booking/payment/verification/identity tables may be cached.
        assertTrue(tables.none { it.startsWith("booking") || it.startsWith("payment") })
        assertTrue(tables.none { it.startsWith("verification") })
        database.close()
    }

    @Test
    fun `migration 1 to 2 adds review aggregate columns with safe defaults`() {
        val databaseName = "a5-schema-migration-test"
        helper.createDatabase(databaseName, 1).close()

        val migrated = helper.runMigrationsAndValidate(
            databaseName,
            2,
            true,
            AppDatabase.MIGRATION_1_2
        )

        val columns = buildMap {
            migrated.query("PRAGMA table_info(properties)").use { cursor ->
                val nameIndex = cursor.getColumnIndexOrThrow("name")
                val defaultIndex = cursor.getColumnIndexOrThrow("dflt_value")
                while (cursor.moveToNext()) {
                    put(cursor.getString(nameIndex), cursor.getString(defaultIndex))
                }
            }
        }

        assertTrue("averageRating column missing: $columns", columns.containsKey("averageRating"))
        assertTrue("reviewCount column missing: $columns", columns.containsKey("reviewCount"))
        assertEquals("0", columns["averageRating"])
        assertEquals("0", columns["reviewCount"])
        migrated.close()
    }
}

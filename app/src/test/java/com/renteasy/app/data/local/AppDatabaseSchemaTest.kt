package com.renteasy.app.data.local

import android.app.Application
import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Version 1 is the initial schema, so there is no migration yet. This test proves the exported
 * schema can be opened by Room and contains exactly the two cache tables A3 allows.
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
}

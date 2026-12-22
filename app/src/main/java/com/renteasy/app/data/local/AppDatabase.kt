package com.renteasy.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [PropertyEntity::class, FavoriteEntity::class],
    version = 2,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun propertyDao(): PropertyDao
    abstract fun favoriteDao(): FavoriteDao

    companion object {
        /** A5 adds the server-maintained review aggregate to cached public listings. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "ALTER TABLE properties ADD COLUMN averageRating REAL NOT NULL DEFAULT 0"
                )
                database.execSQL(
                    "ALTER TABLE properties ADD COLUMN reviewCount INTEGER NOT NULL DEFAULT 0"
                )
            }
        }
    }
}

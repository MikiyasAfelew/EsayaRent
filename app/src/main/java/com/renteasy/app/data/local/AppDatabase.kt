package com.renteasy.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [PropertyEntity::class, FavoriteEntity::class],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun propertyDao(): PropertyDao
}

package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [StationDraftEntity::class, SavedShiftEntity::class],
    version = 1,
    exportSchema = false
)
abstract class SolarDatabase : RoomDatabase() {
    abstract fun solarDao(): SolarDao

    companion object {
        @Volatile
        private var INSTANCE: SolarDatabase? = null

        fun getInstance(context: Context): SolarDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SolarDatabase::class.java,
                    "solar_production_db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}

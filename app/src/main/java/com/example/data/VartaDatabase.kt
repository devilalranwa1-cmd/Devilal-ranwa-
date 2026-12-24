package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [ContactEntity::class, CallLogEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class VartaDatabase : RoomDatabase() {
    abstract fun vartaDao(): VartaDao

    companion object {
        @Volatile
        private var INSTANCE: VartaDatabase? = null

        fun getInstance(context: Context): VartaDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    VartaDatabase::class.java,
                    "varta_local.db",
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

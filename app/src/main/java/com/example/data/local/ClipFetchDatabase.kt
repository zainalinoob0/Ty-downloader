package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [DownloadItemEntity::class, CustomProviderEntity::class],
    version = 4,
    exportSchema = false
)
abstract class ClipFetchDatabase : RoomDatabase() {
    abstract fun downloadItemDao(): DownloadItemDao
    abstract fun customProviderDao(): CustomProviderDao

    companion object {
        @Volatile
        private var instance: ClipFetchDatabase? = null

        fun getInstance(context: Context): ClipFetchDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    ClipFetchDatabase::class.java,
                    "clipfetch.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
        }
    }
}

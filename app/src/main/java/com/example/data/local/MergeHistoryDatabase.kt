package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [MergeHistoryEntity::class],
    version = 1,
    exportSchema = false
)
abstract class MergeHistoryDatabase : RoomDatabase() {
    abstract fun mergeHistoryDao(): MergeHistoryDao

    companion object {
        @Volatile
        private var INSTANCE: MergeHistoryDatabase? = null

        fun getInstance(context: Context): MergeHistoryDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MergeHistoryDatabase::class.java,
                    "video_merger_history.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}

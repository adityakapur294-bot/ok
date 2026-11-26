package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MergeHistoryDao {

    @Query("SELECT * FROM merge_history ORDER BY createdAtEpochMs DESC")
    fun observeAll(): Flow<List<MergeHistoryEntity>>

    @Query("SELECT * FROM merge_history ORDER BY createdAtEpochMs DESC")
    suspend fun getAllOnce(): List<MergeHistoryEntity>

    @Query("SELECT * FROM merge_history WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): MergeHistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: MergeHistoryEntity): Long

    @Query("DELETE FROM merge_history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM merge_history")
    suspend fun deleteAll()
}

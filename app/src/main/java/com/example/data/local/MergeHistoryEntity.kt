package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "merge_history")
data class MergeHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val outputFilename: String,
    val outputUriString: String,
    val outputFolderDisplay: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val fileSizeBytes: Long,
    val formatLabel: String,
    val mergeTierName: String,
    val clipCount: Int,
    val sourceNamesSummary: String,
    val thumbnailPath: String?,
    val createdAtEpochMs: Long = System.currentTimeMillis()
) {
    val resolutionLabel: String
        get() = if (width > 0 && height > 0) "${width}×${height}" else "Unknown"
}

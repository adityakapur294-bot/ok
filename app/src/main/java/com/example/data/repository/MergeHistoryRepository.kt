package com.example.data.repository

import android.net.Uri
import com.example.data.local.MergeHistoryDao
import com.example.data.local.MergeHistoryEntity
import com.example.data.media.VideoMetadataExtractor
import com.example.data.media.VideoStorageManager
import com.example.data.media.VideoThumbnailManager
import com.example.domain.model.MergeTier
import kotlinx.coroutines.flow.Flow

class MergeHistoryRepository(
    private val dao: MergeHistoryDao,
    private val storageManager: VideoStorageManager,
    private val metadataExtractor: VideoMetadataExtractor,
    private val thumbnailManager: VideoThumbnailManager
) {
    val historyFlow: Flow<List<MergeHistoryEntity>> = dao.observeAll()

    suspend fun insertHistory(entity: MergeHistoryEntity): Long = dao.insert(entity)

    suspend fun getById(id: Long): MergeHistoryEntity? = dao.getById(id)

    suspend fun deleteEntry(entry: MergeHistoryEntity, deleteUnderlyingFile: Boolean) {
        if (deleteUnderlyingFile) {
            storageManager.deleteOutputFile(entry.outputUriString)
        }
        thumbnailManager.deletePersistentThumbnail(entry.thumbnailPath)
        dao.deleteById(entry.id)
    }

    suspend fun clearHistoryOnly() {
        val current = dao.getAllOnce()
        current.forEach { thumbnailManager.deletePersistentThumbnail(it.thumbnailPath) }
        dao.deleteAll()
    }

    /**
     * Scans Movies/VideoMerger for valid completed MP4 files not currently tracked in Room
     * and restores them to merge history.
     */
    suspend fun recoverValidMergedFiles(): Int {
        val existing = dao.getAllOnce()
        val existingUris = existing.map { it.outputUriString }.toSet()
        val existingNames = existing.map { it.outputFilename }.toSet()

        val discovered = storageManager.discoverMergedFilesInMoviesFolder()
        var recoveredCount = 0

        for (item in discovered) {
            if (item.uriString in existingUris || item.displayName in existingNames) continue
            val clip = metadataExtractor.extractClipMetadata(Uri.parse(item.uriString))
            if (!clip.isSupported || clip.durationMs <= 0L) continue

            val thumbPath = thumbnailManager.persistHistoryThumbnail(
                uriString = item.uriString,
                nameHint = item.displayName
            )
            dao.insert(
                MergeHistoryEntity(
                    outputFilename = item.displayName,
                    outputUriString = item.uriString,
                    outputFolderDisplay = item.folderDisplay,
                    durationMs = clip.durationMs,
                    width = clip.effectiveWidth,
                    height = clip.effectiveHeight,
                    fileSizeBytes = item.sizeBytes,
                    formatLabel = clip.formatLabel,
                    mergeTierName = MergeTier.TIER_1_DIRECT_STREAM_COPY.title,
                    clipCount = 1,
                    sourceNamesSummary = "Recovered from ${item.folderDisplay}",
                    thumbnailPath = thumbPath,
                    createdAtEpochMs = if (item.dateAddedMs > 0L) item.dateAddedMs else System.currentTimeMillis()
                )
            )
            recoveredCount++
        }
        return recoveredCount
    }
}

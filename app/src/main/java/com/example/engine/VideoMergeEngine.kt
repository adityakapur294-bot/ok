package com.example.engine

import android.content.Context
import android.net.Uri
import com.example.data.local.MergeHistoryEntity
import com.example.data.media.VideoMetadataExtractor
import com.example.data.media.VideoStorageManager
import com.example.data.media.VideoThumbnailManager
import com.example.data.repository.MergeHistoryRepository
import com.example.domain.filename.OutputFilenameResolver
import com.example.domain.model.ExportSettings
import com.example.domain.model.FormatUtils
import com.example.domain.model.MergeCompletedInfo
import com.example.domain.model.MergeTier
import com.example.domain.model.VideoClip
import kotlinx.coroutines.CancellationException
import java.io.File

class MergePreconditionException(message: String) : Exception(message)

class VideoMergeEngine(
    private val context: Context,
    private val storageManager: VideoStorageManager,
    private val metadataExtractor: VideoMetadataExtractor,
    private val thumbnailManager: VideoThumbnailManager,
    private val historyRepository: MergeHistoryRepository
) {
    private val directMerger = DirectStreamCopyMerger(context)
    private val transformerMerger = Media3TransformerMerger(context)

    suspend fun executeMerge(
        clips: List<VideoClip>,
        settings: ExportSettings,
        onStatusUpdate: (
            progressPercent: Int,
            stage: String,
            tier: MergeTier,
            processedClips: Int,
            targetFilename: String
        ) -> Unit
    ): MergeCompletedInfo {
        if (clips.size < 2) {
            throw MergePreconditionException("Please select at least 2 videos to merge.")
        }

        val invalidClip = clips.firstOrNull { !it.isSupported }
        if (invalidClip != null) {
            throw MergePreconditionException(
                invalidClip.incompatibilityReason
                    ?: "Unsupported or corrupted file: ${invalidClip.originalFilename}"
            )
        }

        val estimatedSize = FormatUtils.estimateOutputSizeBytes(clips, settings)
        val storageStatus = storageManager.checkStorageSpace(estimatedSize)
        if (!storageStatus.hasEnoughSpace) {
            throw MergePreconditionException(
                "Insufficient storage space. Estimated output needs ${FormatUtils.formatFileSize(estimatedSize)}, " +
                    "but only ${FormatUtils.formatFileSize(storageStatus.availableBytes)} is available."
            )
        }

        // Enforce mandatory Output Filename rule from FIRST selected clip
        val firstClipName = clips.first().originalFilename
        val userOverride = if (settings.hasUserEditedFilename && settings.customFilenameInput.isNotBlank()) {
            settings.customFilenameInput
        } else {
            null
        }
        val resolvedName = OutputFilenameResolver.resolveUniqueOutputFilename(
            firstClipOriginalFilename = firstClipName,
            userEditedFilename = userOverride,
            outputExtension = "mp4",
            exists = { candidate ->
                storageManager.doesOutputFilenameExist(candidate, settings.outputFolderTreeUri)
            }
        )
        val finalFilename = resolvedName.finalOutputFilename

        var activeTier = MergeTierAnalyzer.analyzeRecommendedTier(clips, settings)
        val startTimeMs = System.currentTimeMillis()
        val tempOutFile: File = storageManager.createTempWorkFile("merge_work_", "mp4")

        try {
            onStatusUpdate(1, "Analyzing streams & preparing workspace...", activeTier, 0, finalFilename)

            when (activeTier) {
                MergeTier.TIER_1_DIRECT_STREAM_COPY -> {
                    try {
                        directMerger.merge(
                            clips = clips,
                            outputFile = tempOutFile,
                            onProgress = { pct, clipIdx, stage ->
                                onStatusUpdate(
                                    pct.coerceIn(1, 94),
                                    stage,
                                    MergeTier.TIER_1_DIRECT_STREAM_COPY,
                                    clipIdx,
                                    finalFilename
                                )
                            }
                        )
                    } catch (e: StreamCopyIncompatibleException) {
                        // Seamless fallback to Tier 3 Hardware Re-Encode
                        if (tempOutFile.exists()) tempOutFile.delete()
                        activeTier = MergeTier.TIER_3_HARDWARE_REENCODE
                        onStatusUpdate(
                            5,
                            "Switching to Tier 3 Hardware Re-Encode (${e.message})...",
                            activeTier,
                            0,
                            finalFilename
                        )
                        transformerMerger.merge(
                            clips = clips,
                            settings = settings,
                            tier = activeTier,
                            outputFile = tempOutFile,
                            onProgress = { pct, clipIdx, stage ->
                                onStatusUpdate(
                                    pct.coerceIn(5, 94),
                                    stage,
                                    activeTier,
                                    clipIdx,
                                    finalFilename
                                )
                            }
                        )
                    }
                }

                MergeTier.TIER_2_LOSSLESS_REMUX,
                MergeTier.TIER_3_HARDWARE_REENCODE -> {
                    transformerMerger.merge(
                        clips = clips,
                        settings = settings,
                        tier = activeTier,
                        outputFile = tempOutFile,
                        onProgress = { pct, clipIdx, stage ->
                            onStatusUpdate(
                                pct.coerceIn(2, 94),
                                stage,
                                activeTier,
                                clipIdx,
                                finalFilename
                            )
                        }
                    )
                }
            }

            if (!tempOutFile.exists() || tempOutFile.length() == 0L) {
                throw IllegalStateException("Merged output file was empty or not created.")
            }

            onStatusUpdate(
                96,
                "Saving $finalFilename to ${VideoStorageManager.RELATIVE_MOVIES_DIR}...",
                activeTier,
                clips.size,
                finalFilename
            )

            val savedFile = storageManager.saveMergedFileToDestination(
                tempSourceFile = tempOutFile,
                finalOutputFilename = finalFilename,
                customFolderTreeUri = settings.outputFolderTreeUri
            )

            onStatusUpdate(98, "Generating thumbnail & recording history...", activeTier, clips.size, finalFilename)

            val outputClipMeta = metadataExtractor.extractClipMetadata(Uri.parse(savedFile.uriString))
            val resolvedDurationMs = if (outputClipMeta.durationMs > 0L) {
                outputClipMeta.durationMs
            } else {
                clips.sumOf { it.durationMs }
            }
            val (fallbackW, fallbackH) = FormatUtils.resolveTargetDimensions(clips, settings)
            val finalW = if (outputClipMeta.effectiveWidth > 0) outputClipMeta.effectiveWidth else fallbackW
            val finalH = if (outputClipMeta.effectiveHeight > 0) outputClipMeta.effectiveHeight else fallbackH

            val thumbPath = thumbnailManager.persistHistoryThumbnail(
                uriString = savedFile.uriString,
                nameHint = savedFile.displayFilename
            )

            val historyId = historyRepository.insertHistory(
                MergeHistoryEntity(
                    outputFilename = savedFile.displayFilename,
                    outputUriString = savedFile.uriString,
                    outputFolderDisplay = savedFile.folderDisplay,
                    durationMs = resolvedDurationMs,
                    width = finalW,
                    height = finalH,
                    fileSizeBytes = savedFile.fileSizeBytes,
                    formatLabel = "MP4 • H.264",
                    mergeTierName = activeTier.title,
                    clipCount = clips.size,
                    sourceNamesSummary = clips.joinToString(" + ") { it.originalFilename },
                    thumbnailPath = thumbPath
                )
            )

            val elapsedMs = System.currentTimeMillis() - startTimeMs
            onStatusUpdate(100, "Completed", activeTier, clips.size, finalFilename)

            return MergeCompletedInfo(
                historyId = historyId,
                outputFilename = savedFile.displayFilename,
                outputUriString = savedFile.uriString,
                outputFolderDisplay = savedFile.folderDisplay,
                durationMs = resolvedDurationMs,
                width = finalW,
                height = finalH,
                fileSizeBytes = savedFile.fileSizeBytes,
                mergeTier = activeTier,
                processingTimeMs = elapsedMs,
                clipCount = clips.size,
                thumbnailPath = thumbPath
            )
        } catch (cancel: CancellationException) {
            throw cancel
        } finally {
            runCatching {
                if (tempOutFile.exists()) tempOutFile.delete()
            }
        }
    }
}

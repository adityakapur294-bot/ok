package com.example.domain.model

import java.util.UUID

enum class ThemePreference(val label: String) {
    DARK("Obsidian Dark"),
    LIGHT("Daylight Light"),
    SYSTEM("System Default")
}

enum class ResolutionPreset(
    val label: String,
    val shortLabel: String,
    val longSidePx: Int,
    val shortSidePx: Int
) {
    ORIGINAL("Original Quality", "Original", 0, 0),
    UHD_4K("4K Ultra HD (2160p)", "4K", 3840, 2160),
    FHD_1080P("Full HD (1080p)", "1080p", 1920, 1080),
    HD_720P("HD (720p)", "720p", 1280, 720),
    SD_480P("SD (480p)", "480p", 854, 480),
    CUSTOM("Custom Resolution", "Custom", 1920, 1080)
}

enum class FrameRatePreset(val label: String, val fps: Int?) {
    ORIGINAL("Original FPS", null),
    FPS_24("24 FPS (Cinema)", 24),
    FPS_30("30 FPS (Standard)", 30),
    FPS_60("60 FPS (Smooth)", 60)
}

enum class MergeTier(
    val badgeTitle: String,
    val title: String,
    val description: String
) {
    TIER_1_DIRECT_STREAM_COPY(
        badgeTitle = "TIER 1 • STREAM COPY",
        title = "Direct Stream Copy",
        description = "Compatible codecs, dimensions, and audio tracks detected. Merging frames directly without re-encoding for zero quality loss."
    ),
    TIER_2_LOSSLESS_REMUX(
        badgeTitle = "TIER 2 • LOSSLESS",
        title = "Lossless Smart Merge",
        description = "Preserves source video resolution and quality while harmonizing audio tracks or container metadata via Media3."
    ),
    TIER_3_HARDWARE_REENCODE(
        badgeTitle = "TIER 3 • HW CODEC",
        title = "Hardware-Accelerated Re-Encode",
        description = "Uses MediaCodec GPU/hardware pipeline to unify mixed resolutions, frame rates, HDR tone-mapping, or audio normalization."
    )
}

data class VideoClip(
    val id: String = UUID.randomUUID().toString(),
    val uriString: String,
    val originalFilename: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val rotationDegrees: Int,
    val frameRate: Float,
    val fileSizeBytes: Long,
    val formatLabel: String,
    val videoMimeType: String,
    val audioMimeType: String?,
    val audioSampleRate: Int,
    val audioChannelCount: Int,
    val hasAudio: Boolean,
    val bitrateBps: Long,
    val isSupported: Boolean = true,
    val incompatibilityReason: String? = null
) {
    val effectiveWidth: Int
        get() = if (rotationDegrees == 90 || rotationDegrees == 270) height else width

    val effectiveHeight: Int
        get() = if (rotationDegrees == 90 || rotationDegrees == 270) width else height

    val resolutionLabel: String
        get() = if (effectiveWidth > 0 && effectiveHeight > 0) {
            "${effectiveWidth}×${effectiveHeight}"
        } else {
            "Unknown"
        }

    val fpsLabel: String
        get() = if (frameRate > 0f) {
            val rounded = kotlin.math.round(frameRate).toInt()
            "$rounded FPS"
        } else {
            "— FPS"
        }
}

data class ExportSettings(
    val resolutionPreset: ResolutionPreset = ResolutionPreset.ORIGINAL,
    val customWidth: Int = 1920,
    val customHeight: Int = 1080,
    val frameRatePreset: FrameRatePreset = FrameRatePreset.ORIGINAL,
    val preserveAudio: Boolean = true,
    val normalizeAudio: Boolean = false,
    val customFilenameInput: String = "",
    val hasUserEditedFilename: Boolean = false,
    val outputFolderTreeUri: String? = null
)

data class StorageStatus(
    val availableBytes: Long,
    val totalBytes: Long,
    val hasEnoughSpace: Boolean
)

data class MergeCompletedInfo(
    val historyId: Long,
    val outputFilename: String,
    val outputUriString: String,
    val outputFolderDisplay: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val fileSizeBytes: Long,
    val mergeTier: MergeTier,
    val processingTimeMs: Long,
    val clipCount: Int,
    val thumbnailPath: String?
)

sealed interface MergeProgressState {
    data object Idle : MergeProgressState

    data class Running(
        val progressPercent: Int,
        val currentStage: String,
        val activeTier: MergeTier,
        val processedClips: Int,
        val totalClips: Int,
        val elapsedMs: Long,
        val estimatedRemainingMs: Long?,
        val targetFilename: String
    ) : MergeProgressState

    data class Completed(val info: MergeCompletedInfo) : MergeProgressState

    data class Failed(
        val message: String,
        val technicalDetail: String? = null,
        val targetFilename: String
    ) : MergeProgressState

    data class Cancelled(val targetFilename: String) : MergeProgressState
}

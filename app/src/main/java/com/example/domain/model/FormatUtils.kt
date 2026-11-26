package com.example.domain.model

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToLong

object FormatUtils {

    fun formatDuration(durationMs: Long): String {
        if (durationMs <= 0L) return "00:00"
        val totalSeconds = durationMs / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }

    fun formatDate(epochMs: Long): String {
        val formatter = SimpleDateFormat("MMM d, yyyy • HH:mm", Locale.getDefault())
        return formatter.format(Date(epochMs))
    }

    fun estimateOutputSizeBytes(
        clips: List<VideoClip>,
        settings: ExportSettings
    ): Long {
        if (clips.isEmpty()) return 0L
        val rawSum = clips.sumOf { max(0L, it.fileSizeBytes) }
        val totalDurationSec = clips.sumOf { max(1L, it.durationMs) } / 1000.0
        if (settings.resolutionPreset == ResolutionPreset.ORIGINAL &&
            settings.frameRatePreset == FrameRatePreset.ORIGINAL
        ) {
            return if (settings.preserveAudio) rawSum else (rawSum * 0.92).roundToLong()
        }

        val targetPixels = when (settings.resolutionPreset) {
            ResolutionPreset.ORIGINAL -> {
                val first = clips.first()
                max(1, first.effectiveWidth) * max(1, first.effectiveHeight)
            }
            ResolutionPreset.UHD_4K -> 3840 * 2160
            ResolutionPreset.FHD_1080P -> 1920 * 1080
            ResolutionPreset.HD_720P -> 1280 * 720
            ResolutionPreset.SD_480P -> 854 * 480
            ResolutionPreset.CUSTOM -> max(16, settings.customWidth) * max(16, settings.customHeight)
        }

        val fpsMultiplier = when (settings.frameRatePreset) {
            FrameRatePreset.ORIGINAL -> 1.0
            FrameRatePreset.FPS_24 -> 0.85
            FrameRatePreset.FPS_30 -> 1.0
            FrameRatePreset.FPS_60 -> 1.5
        }

        val baseBps = when {
            targetPixels >= 3840 * 2160 -> 28_000_000.0
            targetPixels >= 1920 * 1080 -> 10_000_000.0
            targetPixels >= 1280 * 720 -> 5_000_000.0
            targetPixels >= 854 * 480 -> 2_500_000.0
            else -> max(800_000.0, targetPixels * 4.5)
        }

        val audioBps = if (settings.preserveAudio) 192_000.0 else 0.0
        val estimated = ((baseBps * fpsMultiplier + audioBps) / 8.0) * totalDurationSec
        return estimated.roundToLong().coerceAtLeast(64_000L)
    }

    fun resolveTargetDimensions(
        clips: List<VideoClip>,
        settings: ExportSettings
    ): Pair<Int, Int> {
        val first = clips.firstOrNull() ?: return 1920 to 1080
        val srcW = first.effectiveWidth.coerceAtLeast(2)
        val srcH = first.effectiveHeight.coerceAtLeast(2)
        val isPortrait = srcH > srcW

        return when (settings.resolutionPreset) {
            ResolutionPreset.ORIGINAL -> makeEven(srcW) to makeEven(srcH)
            ResolutionPreset.UHD_4K -> {
                if (isPortrait) 2160 to 3840 else 3840 to 2160
            }
            ResolutionPreset.FHD_1080P -> {
                if (isPortrait) 1080 to 1920 else 1920 to 1080
            }
            ResolutionPreset.HD_720P -> {
                if (isPortrait) 720 to 1280 else 1280 to 720
            }
            ResolutionPreset.SD_480P -> {
                if (isPortrait) 480 to 854 else 854 to 480
            }
            ResolutionPreset.CUSTOM -> {
                val w = makeEven(settings.customWidth.coerceIn(128, 4096))
                val h = makeEven(settings.customHeight.coerceIn(128, 4096))
                w to h
            }
        }
    }

    private fun makeEven(value: Int): Int {
        val even = if (value % 2 == 0) value else value - 1
        return even.coerceAtLeast(2)
    }
}

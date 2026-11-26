package com.example.engine

import com.example.domain.model.ExportSettings
import com.example.domain.model.FrameRatePreset
import com.example.domain.model.MergeTier
import com.example.domain.model.ResolutionPreset
import com.example.domain.model.VideoClip
import kotlin.math.abs

object MergeTierAnalyzer {

    fun analyzeRecommendedTier(
        clips: List<VideoClip>,
        settings: ExportSettings
    ): MergeTier {
        if (clips.size < 2) return MergeTier.TIER_1_DIRECT_STREAM_COPY

        val anyUnsupported = clips.any { !it.isSupported }
        if (anyUnsupported) return MergeTier.TIER_3_HARDWARE_REENCODE

        // User requested resolution, FPS, or audio normalization -> Tier 3 Hardware Re-Encode
        if (settings.resolutionPreset != ResolutionPreset.ORIGINAL ||
            settings.frameRatePreset != FrameRatePreset.ORIGINAL ||
            settings.normalizeAudio
        ) {
            return MergeTier.TIER_3_HARDWARE_REENCODE
        }

        val first = clips.first()
        val sameDimensions = clips.all {
            it.effectiveWidth == first.effectiveWidth &&
                it.effectiveHeight == first.effectiveHeight &&
                it.rotationDegrees == first.rotationDegrees
        }
        val sameVideoMime = clips.all { it.videoMimeType == first.videoMimeType }
        val compatibleFps = clips.all {
            first.frameRate <= 0f || it.frameRate <= 0f || abs(it.frameRate - first.frameRate) <= 1.5f
        }
        val allHaveAudio = clips.all { it.hasAudio }
        val noneHaveAudio = clips.none { it.hasAudio }

        val compatibleAudio = if (!settings.preserveAudio) {
            false // Stripping audio uses Tier 2 Transformer remux/strip
        } else if (noneHaveAudio) {
            true
        } else if (allHaveAudio) {
            clips.all {
                it.audioMimeType == first.audioMimeType &&
                    it.audioSampleRate == first.audioSampleRate &&
                    it.audioChannelCount == first.audioChannelCount
            }
        } else {
            false
        }

        return when {
            sameDimensions && sameVideoMime && compatibleFps && compatibleAudio ->
                MergeTier.TIER_1_DIRECT_STREAM_COPY

            sameDimensions && sameVideoMime ->
                MergeTier.TIER_2_LOSSLESS_REMUX

            else ->
                MergeTier.TIER_3_HARDWARE_REENCODE
        }
    }
}

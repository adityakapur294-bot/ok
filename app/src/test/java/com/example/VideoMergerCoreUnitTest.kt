package com.example

import com.example.domain.filename.OutputFilenameResolver
import com.example.domain.model.ExportSettings
import com.example.domain.model.FrameRatePreset
import com.example.domain.model.MergeTier
import com.example.domain.model.ResolutionPreset
import com.example.domain.model.VideoClip
import com.example.engine.MergeTierAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoMergerCoreUnitTest {

    @Test
    fun `first selected video filename is preserved as output filename`() {
        val resolved = OutputFilenameResolver.resolveUniqueOutputFilename(
            firstClipOriginalFilename = "My_Vacation.mp4",
            exists = { false }
        )
        assertEquals("My_Vacation.mp4", resolved.finalOutputFilename)
        assertFalse(resolved.wasDeduplicated)
    }

    @Test
    fun `spaces underscores and numbers in first video name are preserved`() {
        val resolved = OutputFilenameResolver.resolveUniqueOutputFilename(
            firstClipOriginalFilename = "Summer Trip 2026_01.mov",
            exists = { false }
        )
        assertEquals("Summer Trip 2026_01.mp4", resolved.finalOutputFilename)
    }

    @Test
    fun `duplicate filenames append numeric suffix without overwriting`() {
        val existingFiles = setOf("My_Vacation.mp4", "My_Vacation(1).mp4")
        val resolved = OutputFilenameResolver.resolveUniqueOutputFilename(
            firstClipOriginalFilename = "My_Vacation.mp4",
            exists = { it in existingFiles }
        )
        assertEquals("My_Vacation(2).mp4", resolved.finalOutputFilename)
        assertTrue(resolved.wasDeduplicated)
    }

    @Test
    fun `manual user override preserves custom name and avoids overwrite`() {
        val existingFiles = setOf("Family Highlight 2026.mp4")
        val resolved = OutputFilenameResolver.resolveUniqueOutputFilename(
            firstClipOriginalFilename = "My_Vacation.mp4",
            userEditedFilename = "Family Highlight 2026",
            exists = { it in existingFiles }
        )
        assertEquals("Family Highlight 2026(1).mp4", resolved.finalOutputFilename)
        assertTrue(resolved.wasDeduplicated)
    }

    @Test
    fun `compatible clips with original settings select Tier 1 direct stream copy`() {
        val clip1 = sampleClip(name = "Clip_1.mp4", w = 1920, h = 1080, fps = 30f)
        val clip2 = sampleClip(name = "Clip_2.mp4", w = 1920, h = 1080, fps = 30f)
        val tier = MergeTierAnalyzer.analyzeRecommendedTier(
            clips = listOf(clip1, clip2),
            settings = ExportSettings()
        )
        assertEquals(MergeTier.TIER_1_DIRECT_STREAM_COPY, tier)
    }

    @Test
    fun `stripping audio on matching video streams selects Tier 2 lossless remux`() {
        val clip1 = sampleClip(name = "Clip_1.mp4", w = 1920, h = 1080, fps = 30f)
        val clip2 = sampleClip(name = "Clip_2.mp4", w = 1920, h = 1080, fps = 30f)
        val tier = MergeTierAnalyzer.analyzeRecommendedTier(
            clips = listOf(clip1, clip2),
            settings = ExportSettings(preserveAudio = false)
        )
        assertEquals(MergeTier.TIER_2_LOSSLESS_REMUX, tier)
    }

    @Test
    fun `mixed resolutions or normalization select Tier 3 hardware reencode`() {
        val clip1 = sampleClip(name = "Clip_1.mp4", w = 1920, h = 1080, fps = 30f)
        val clip2 = sampleClip(name = "Clip_2.mp4", w = 1280, h = 720, fps = 60f)
        assertEquals(
            MergeTier.TIER_3_HARDWARE_REENCODE,
            MergeTierAnalyzer.analyzeRecommendedTier(listOf(clip1, clip2), ExportSettings())
        )
        assertEquals(
            MergeTier.TIER_3_HARDWARE_REENCODE,
            MergeTierAnalyzer.analyzeRecommendedTier(
                listOf(clip1, clip1),
                ExportSettings(resolutionPreset = ResolutionPreset.FHD_1080P)
            )
        )
        assertEquals(
            MergeTier.TIER_3_HARDWARE_REENCODE,
            MergeTierAnalyzer.analyzeRecommendedTier(
                listOf(clip1, clip1),
                ExportSettings(frameRatePreset = FrameRatePreset.FPS_60)
            )
        )
        assertEquals(
            MergeTier.TIER_3_HARDWARE_REENCODE,
            MergeTierAnalyzer.analyzeRecommendedTier(
                listOf(clip1, clip1),
                ExportSettings(normalizeAudio = true)
            )
        )
    }

    @Test
    fun `selected videos store deduplicates uris and supports reordering`() {
        val store = com.example.data.repository.SelectedVideosStore()
        val clip1 = sampleClip(name = "First.mp4", w = 1920, h = 1080, fps = 30f, uri = "content://video/1")
        val clip2 = sampleClip(name = "Second.mp4", w = 1920, h = 1080, fps = 30f, uri = "content://video/2")
        val dup1 = sampleClip(name = "First.mp4", w = 1920, h = 1080, fps = 30f, uri = "content://video/1")

        val added = store.appendUniqueClips(listOf(clip1, clip2, dup1))
        assertEquals(2, added)
        assertEquals(listOf("First.mp4", "Second.mp4"), store.clips.value.map { it.originalFilename })

        store.reorder(0, 1)
        assertEquals(listOf("Second.mp4", "First.mp4"), store.clips.value.map { it.originalFilename })
    }

    @Test
    fun `video selection ui state tracks readiness and summary message`() {
        val clip1 = sampleClip(name = "A.mp4", w = 1920, h = 1080, fps = 30f, uri = "content://video/1")
        val clip2 = sampleClip(name = "B.mp4", w = 1920, h = 1080, fps = 30f, uri = "content://video/2")

        val singleState = com.example.ui.picker.VideoSelectionUiState(selectedVideos = listOf(clip1))
        assertFalse(singleState.canProceedToMerge)
        assertEquals(1, singleState.remainingRecommendedCount)

        val readyState = com.example.ui.picker.VideoSelectionUiState(
            selectedVideos = listOf(clip1, clip2),
            pickerStatus = com.example.ui.picker.PhotoPickerStatus.Idle
        )
        assertTrue(readyState.canProceedToMerge)
        assertEquals(0, readyState.remainingRecommendedCount)
        assertEquals(
            "Added 2 video(s) • 1 already in queue",
            com.example.ui.picker.VideoSelectionViewModel.buildSummaryMessage(2, 1, 0)
        )
    }

    private fun sampleClip(
        name: String,
        w: Int,
        h: Int,
        fps: Float,
        uri: String = "content://media/external/video/1"
    ) = VideoClip(
        uriString = uri,
        originalFilename = name,
        durationMs = 10_000L,
        width = w,
        height = h,
        rotationDegrees = 0,
        frameRate = fps,
        fileSizeBytes = 10_000_000L,
        formatLabel = "MP4 • H.264",
        videoMimeType = "video/avc",
        audioMimeType = "audio/mp4a-latm",
        audioSampleRate = 48000,
        audioChannelCount = 2,
        hasAudio = true,
        bitrateBps = 8_000_000L
    )
}

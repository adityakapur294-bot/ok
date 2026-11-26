package com.example.engine

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.example.domain.model.ExportSettings
import com.example.domain.model.FormatUtils
import com.example.domain.model.FrameRatePreset
import com.example.domain.model.MergeTier
import com.example.domain.model.ResolutionPreset
import com.example.domain.model.VideoClip
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Tier 2 (Lossless Smart Merge) & Tier 3 (Hardware-Accelerated MediaCodec Re-Encode)
 * powered by Jetpack Media3 Transformer + Composition API.
 */
@OptIn(UnstableApi::class)
class Media3TransformerMerger(private val context: Context) {

    suspend fun merge(
        clips: List<VideoClip>,
        settings: ExportSettings,
        tier: MergeTier,
        outputFile: File,
        onProgress: (percent: Int, processedClipIndex: Int, stageLabel: String) -> Unit
    ): ExportResult = withContext(Dispatchers.Main) {
        require(clips.size >= 2) { "At least 2 videos are required to merge." }

        val (targetW, targetH) = FormatUtils.resolveTargetDimensions(clips, settings)
        val targetFps = settings.frameRatePreset.fps

        val editedItems = clips.map { clip ->
            val videoEffects = mutableListOf<Effect>()

            if (tier == MergeTier.TIER_3_HARDWARE_REENCODE) {
                val shouldScale = settings.resolutionPreset != ResolutionPreset.ORIGINAL ||
                    clip.effectiveWidth != targetW ||
                    clip.effectiveHeight != targetH
                if (shouldScale) {
                    videoEffects.add(
                        Presentation.createForWidthAndHeight(
                            targetW,
                            targetH,
                            Presentation.LAYOUT_SCALE_TO_FIT
                        )
                    )
                }
                if (targetFps != null) {
                    videoEffects.add(FrameDropEffect.createDefaultFrameDropEffect(targetFps.toFloat()))
                }
            }

            val audioProcessors = mutableListOf<AudioProcessor>()
            if (settings.preserveAudio && settings.normalizeAudio) {
                audioProcessors.add(GainNormalizationAudioProcessor())
            }

            EditedMediaItem.Builder(MediaItem.fromUri(Uri.parse(clip.uriString)))
                .setRemoveAudio(!settings.preserveAudio)
                .setEffects(Effects(audioProcessors, videoEffects))
                .build()
        }

        val sequence = EditedMediaItemSequence(editedItems)
        val composition = Composition.Builder(listOf(sequence))
            .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_MEDIACODEC)
            .build()

        val targetBitrate = estimateTargetBitrate(targetW, targetH, targetFps)
        val encoderFactory = DefaultEncoderFactory.Builder(context)
            .setEnableFallback(true)
            .apply {
                if (tier == MergeTier.TIER_3_HARDWARE_REENCODE) {
                    setRequestedVideoEncoderSettings(
                        VideoEncoderSettings.Builder()
                            .setBitrate(targetBitrate)
                            .build()
                    )
                }
            }
            .build()

        val mainHandler = Handler(Looper.getMainLooper())

        suspendCancellableCoroutine { continuation: CancellableContinuation<ExportResult> ->
            var isFinished = false

            val listener = object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    if (!isFinished) {
                        isFinished = true
                        onProgress(100, clips.size, "Finalizing MP4 container...")
                        if (continuation.isActive) {
                            continuation.resume(exportResult)
                        }
                    }
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    if (!isFinished) {
                        isFinished = true
                        if (continuation.isActive) {
                            continuation.resumeWithException(exportException)
                        }
                    }
                }
            }

            val transformer = Transformer.Builder(context)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .setEncoderFactory(encoderFactory)
                .addListener(listener)
                .build()

            val progressHolder = ProgressHolder()
            val progressRunnable = object : Runnable {
                override fun run() {
                    if (isFinished || !continuation.isActive) return
                    val state = transformer.getProgress(progressHolder)
                    if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                        val pct = progressHolder.progress.coerceIn(0, 99)
                        val estClip = ((pct / 100f) * clips.size).toInt().coerceIn(0, clips.size - 1) + 1
                        val stage = if (tier == MergeTier.TIER_2_LOSSLESS_REMUX) {
                            "Tier 2 Lossless Smart Merge • Clip $estClip/${clips.size}"
                        } else {
                            "Tier 3 Hardware Re-Encode • Clip $estClip/${clips.size}"
                        }
                        onProgress(pct, estClip, stage)
                    }
                    if (state != Transformer.PROGRESS_STATE_NOT_STARTED && !isFinished) {
                        mainHandler.postDelayed(this, 250L)
                    }
                }
            }

            continuation.invokeOnCancellation {
                isFinished = true
                mainHandler.removeCallbacks(progressRunnable)
                mainHandler.post { runCatching { transformer.cancel() } }
            }

            try {
                transformer.start(composition, outputFile.absolutePath)
                mainHandler.post(progressRunnable)
            } catch (t: Throwable) {
                isFinished = true
                mainHandler.removeCallbacks(progressRunnable)
                if (continuation.isActive) {
                    continuation.resumeWithException(t)
                }
            }
        }
    }

    private fun estimateTargetBitrate(width: Int, height: Int, targetFps: Int?): Int {
        val pixels = width.toLong() * height.toLong()
        val fpsScale = when (targetFps) {
            60 -> 1.45
            24 -> 0.85
            else -> 1.0
        }
        val base = when {
            pixels >= 3840L * 2160L -> 28_000_000.0
            pixels >= 1920L * 1080L -> 10_000_000.0
            pixels >= 1280L * 720L -> 5_000_000.0
            else -> 2_500_000.0
        }
        return (base * fpsScale).toInt()
    }
}

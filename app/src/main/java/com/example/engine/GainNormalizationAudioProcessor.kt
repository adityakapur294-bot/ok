package com.example.engine

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Dynamic RMS/peak-aware AudioProcessor for Media3 Transformer that normalizes
 * uneven clip loudness toward a consistent target level with soft peak limiting.
 */
@UnstableApi
class GainNormalizationAudioProcessor(
    private val targetPeakLevel: Float = 0.78f,
    private val maxGain: Float = 3.5f,
    private val minGain: Float = 0.35f
) : BaseAudioProcessor() {

    private var currentGain = 1.0f

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val outputBuffer = replaceOutputBuffer(remaining)
        var peak = 0f

        val startPos = inputBuffer.position()
        var idx = startPos
        while (idx + 1 < startPos + remaining) {
            val lo = inputBuffer.get(idx).toInt() and 0xFF
            val hi = inputBuffer.get(idx + 1).toInt()
            val sample = ((hi shl 8) or lo).toShort()
            val absSample = abs(sample.toInt()) / 32768f
            if (absSample > peak) peak = absSample
            idx += 2
        }

        val desiredGain = if (peak > 0.01f) {
            (targetPeakLevel / peak).coerceIn(minGain, maxGain)
        } else {
            1.0f
        }

        // Fast attack if peak is loud, smooth release if quiet
        val smoothing = if (desiredGain < currentGain) 0.35f else 0.06f
        currentGain += (desiredGain - currentGain) * smoothing

        while (inputBuffer.remaining() >= 2) {
            val raw = inputBuffer.short.toFloat()
            val scaled = (raw * currentGain)
            val clamped = max(-32767f, min(32767f, scaled)).toInt().toShort()
            outputBuffer.putShort(clamped)
        }
        outputBuffer.flip()
    }

    override fun onFlush() {
        currentGain = 1.0f
    }

    override fun onReset() {
        currentGain = 1.0f
    }
}

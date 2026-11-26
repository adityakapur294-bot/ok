package com.example.engine

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import com.example.domain.model.VideoClip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import kotlin.coroutines.coroutineContext
import kotlin.math.max

class StreamCopyIncompatibleException(message: String) : Exception(message)

/**
 * Tier 1 Merging Engine: Direct Stream Copy using MediaExtractor + MediaMuxer.
 * Copies compressed H.264/HEVC/AAC frames directly without decoding or re-encoding,
 * preserving 100% original video and audio quality with synchronized timestamps.
 */
class DirectStreamCopyMerger(private val context: Context) {

    suspend fun merge(
        clips: List<VideoClip>,
        outputFile: File,
        onProgress: (percent: Int, processedClipIndex: Int, stageLabel: String) -> Unit
    ) = withContext(Dispatchers.IO) {
        require(clips.size >= 2) { "At least 2 videos are required to merge." }

        val totalDurationUs = clips.sumOf { max(1_000L, it.durationMs) * 1000L }
        var muxer: MediaMuxer? = null
        var muxerStarted = false

        var outVideoTrackIndex = -1
        var outAudioTrackIndex = -1
        var refVideoFormat: MediaFormat? = null
        var refAudioFormat: MediaFormat? = null

        var videoPtsOffsetUs = 0L
        var audioPtsOffsetUs = 0L

        val buffer = ByteBuffer.allocateDirect(2 * 1024 * 1024)
        val bufferInfo = MediaCodec.BufferInfo()

        try {
            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            for ((clipIndex, clip) in clips.withIndex()) {
                coroutineContext.ensureActive()
                onProgress(
                    ((videoPtsOffsetUs * 100L) / totalDurationUs).toInt().coerceIn(0, 99),
                    clipIndex + 1,
                    "Tier 1 Direct Stream Copy • Clip ${clipIndex + 1}/${clips.size}"
                )

                val extractor = MediaExtractor()
                try {
                    extractor.setDataSource(context, Uri.parse(clip.uriString), null)

                    var srcVideoTrack = -1
                    var srcAudioTrack = -1
                    var clipVideoFormat: MediaFormat? = null
                    var clipAudioFormat: MediaFormat? = null

                    for (trackIdx in 0 until extractor.trackCount) {
                        val format = extractor.getTrackFormat(trackIdx)
                        val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                        if (mime.startsWith("video/") && srcVideoTrack < 0) {
                            srcVideoTrack = trackIdx
                            clipVideoFormat = format
                        } else if (mime.startsWith("audio/") && srcAudioTrack < 0) {
                            srcAudioTrack = trackIdx
                            clipAudioFormat = format
                        }
                    }

                    if (srcVideoTrack < 0 || clipVideoFormat == null) {
                        throw StreamCopyIncompatibleException("Missing video track in ${clip.originalFilename}")
                    }

                    if (clipIndex == 0) {
                        refVideoFormat = clipVideoFormat
                        outVideoTrackIndex = muxer.addTrack(clipVideoFormat)

                        if (clipAudioFormat != null) {
                            refAudioFormat = clipAudioFormat
                            outAudioTrackIndex = muxer.addTrack(clipAudioFormat)
                        }

                        if (clip.rotationDegrees != 0) {
                            muxer.setOrientationHint(clip.rotationDegrees)
                        }
                        muxer.start()
                        muxerStarted = true
                    } else {
                        validateStreamCompatibility(
                            refVideo = refVideoFormat!!,
                            curVideo = clipVideoFormat,
                            refAudio = refAudioFormat,
                            curAudio = clipAudioFormat
                        )
                    }

                    // Select tracks present in reference muxer
                    extractor.selectTrack(srcVideoTrack)
                    if (srcAudioTrack >= 0 && outAudioTrackIndex >= 0) {
                        extractor.selectTrack(srcAudioTrack)
                    }

                    var firstVideoSamplePtsUs = -1L
                    var lastVideoSamplePtsUs = 0L
                    var firstAudioSamplePtsUs = -1L
                    var lastAudioSamplePtsUs = 0L

                    val estimatedFrameDurationUs = if (clip.frameRate > 0f) {
                        (1_000_000f / clip.frameRate).toLong().coerceIn(8_000L, 100_000L)
                    } else {
                        33_333L
                    }
                    val estimatedAudioFrameUs = if (clip.audioSampleRate > 0) {
                        (1024L * 1_000_000L) / clip.audioSampleRate
                    } else {
                        21_333L
                    }

                    while (true) {
                        coroutineContext.ensureActive()
                        val trackIdx = extractor.sampleTrackIndex
                        if (trackIdx < 0) break

                        buffer.clear()
                        val sampleSize = extractor.readSampleData(buffer, 0)
                        if (sampleSize < 0) break

                        val sampleTimeUs = extractor.sampleTime
                        val flags = extractor.sampleFlags

                        if (trackIdx == srcVideoTrack && outVideoTrackIndex >= 0) {
                            if (firstVideoSamplePtsUs < 0L) firstVideoSamplePtsUs = sampleTimeUs
                            val relativeUs = max(0L, sampleTimeUs - firstVideoSamplePtsUs)
                            val muxPtsUs = videoPtsOffsetUs + relativeUs
                            lastVideoSamplePtsUs = max(lastVideoSamplePtsUs, muxPtsUs)

                            bufferInfo.set(0, sampleSize, muxPtsUs, mapExtractorFlags(flags))
                            muxer.writeSampleData(outVideoTrackIndex, buffer, bufferInfo)

                            val overallPct = ((muxPtsUs * 100L) / totalDurationUs).toInt().coerceIn(1, 99)
                            onProgress(
                                overallPct,
                                clipIndex + 1,
                                "Tier 1 Direct Stream Copy • Clip ${clipIndex + 1}/${clips.size}"
                            )
                        } else if (trackIdx == srcAudioTrack && outAudioTrackIndex >= 0) {
                            if (firstAudioSamplePtsUs < 0L) firstAudioSamplePtsUs = sampleTimeUs
                            val relativeUs = max(0L, sampleTimeUs - firstAudioSamplePtsUs)
                            val muxPtsUs = audioPtsOffsetUs + relativeUs
                            lastAudioSamplePtsUs = max(lastAudioSamplePtsUs, muxPtsUs)

                            bufferInfo.set(0, sampleSize, muxPtsUs, mapExtractorFlags(flags))
                            muxer.writeSampleData(outAudioTrackIndex, buffer, bufferInfo)
                        }

                        if (!extractor.advance()) break
                    }

                    // Advance offsets monotonically for A/V sync across clips
                    val clipSpanUs = max(clip.durationMs * 1000L, estimatedFrameDurationUs)
                    val nextVideoOffset = max(
                        lastVideoSamplePtsUs + estimatedFrameDurationUs,
                        videoPtsOffsetUs + clipSpanUs
                    )
                    videoPtsOffsetUs = nextVideoOffset

                    if (outAudioTrackIndex >= 0) {
                        val nextAudioOffset = max(
                            lastAudioSamplePtsUs + estimatedAudioFrameUs,
                            videoPtsOffsetUs
                        )
                        audioPtsOffsetUs = nextAudioOffset
                    }
                } finally {
                    runCatching { extractor.release() }
                }
            }

            onProgress(100, clips.size, "Finalizing MP4 container...")
        } finally {
            if (muxerStarted) {
                runCatching { muxer?.stop() }
            }
            runCatching { muxer?.release() }
        }
    }

    private fun validateStreamCompatibility(
        refVideo: MediaFormat,
        curVideo: MediaFormat,
        refAudio: MediaFormat?,
        curAudio: MediaFormat?
    ) {
        val refMime = refVideo.getString(MediaFormat.KEY_MIME)
        val curMime = curVideo.getString(MediaFormat.KEY_MIME)
        if (refMime != curMime) {
            throw StreamCopyIncompatibleException("Video codec mismatch ($refMime vs $curMime)")
        }

        val refW = refVideo.getIntegerOrNull(MediaFormat.KEY_WIDTH)
        val curW = curVideo.getIntegerOrNull(MediaFormat.KEY_WIDTH)
        val refH = refVideo.getIntegerOrNull(MediaFormat.KEY_HEIGHT)
        val curH = curVideo.getIntegerOrNull(MediaFormat.KEY_HEIGHT)
        if (refW != curW || refH != curH) {
            throw StreamCopyIncompatibleException("Resolution mismatch (${refW}x$refH vs ${curW}x$curH)")
        }

        // Check codec-specific config (SPS/PPS/VPS) compatibility
        val refCsd0 = refVideo.getByteBuffer("csd-0")
        val curCsd0 = curVideo.getByteBuffer("csd-0")
        if (refCsd0 != null && curCsd0 != null && refCsd0 != curCsd0) {
            throw StreamCopyIncompatibleException("Codec parameter set (SPS/PPS) differs between clips")
        }

        if ((refAudio == null) != (curAudio == null)) {
            throw StreamCopyIncompatibleException("Mixed audio/silent clips require Tier 3 re-encoding")
        }

        if (refAudio != null && curAudio != null) {
            val rMime = refAudio.getString(MediaFormat.KEY_MIME)
            val cMime = curAudio.getString(MediaFormat.KEY_MIME)
            val rRate = refAudio.getIntegerOrNull(MediaFormat.KEY_SAMPLE_RATE)
            val cRate = curAudio.getIntegerOrNull(MediaFormat.KEY_SAMPLE_RATE)
            val rCh = refAudio.getIntegerOrNull(MediaFormat.KEY_CHANNEL_COUNT)
            val cCh = curAudio.getIntegerOrNull(MediaFormat.KEY_CHANNEL_COUNT)
            if (rMime != cMime || rRate != cRate || rCh != cCh) {
                throw StreamCopyIncompatibleException("Audio stream parameters differ")
            }
        }
    }

    private fun MediaFormat.getIntegerOrNull(key: String): Int? =
        if (containsKey(key)) getInteger(key) else null

    private fun mapExtractorFlags(extractorFlags: Int): Int {
        var codecFlags = 0
        if ((extractorFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
            codecFlags = codecFlags or MediaCodec.BUFFER_FLAG_KEY_FRAME
        }
        if ((extractorFlags and MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME) != 0) {
            codecFlags = codecFlags or MediaCodec.BUFFER_FLAG_PARTIAL_FRAME
        }
        return codecFlags
    }
}

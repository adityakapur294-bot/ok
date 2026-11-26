package com.example.data.media

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.example.domain.model.VideoClip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class VideoMetadataExtractor(private val context: Context) {

    suspend fun extractClipMetadata(uri: Uri): VideoClip = withContext(Dispatchers.IO) {
        val filename = resolveOriginalFilename(uri)
        val fileSize = resolveFileSize(uri)
        val extension = filename.substringAfterLast('.', "mp4").uppercase()

        var durationMs = 0L
        var width = 0
        var height = 0
        var rotation = 0
        var bitrate = 0L
        var videoMime = ""
        var frameRate = 0f
        var audioMime: String? = null
        var audioSampleRate = 0
        var audioChannelCount = 0
        var hasVideoTrack = false
        var hasAudioTrack = false
        var errorReason: String? = null

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 0
            height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 0
            rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
            bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                ?.toLongOrNull() ?: 0L
        } catch (t: Throwable) {
            errorReason = "Unable to inspect video metadata: ${t.localizedMessage ?: "corrupt file"}"
        } finally {
            runCatching { retriever.release() }
        }

        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/") && !hasVideoTrack) {
                    hasVideoTrack = true
                    videoMime = mime
                    if (width <= 0 && format.containsKey(MediaFormat.KEY_WIDTH)) {
                        width = format.getInteger(MediaFormat.KEY_WIDTH)
                    }
                    if (height <= 0 && format.containsKey(MediaFormat.KEY_HEIGHT)) {
                        height = format.getInteger(MediaFormat.KEY_HEIGHT)
                    }
                    if (format.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                        frameRate = runCatching {
                            format.getInteger(MediaFormat.KEY_FRAME_RATE).toFloat()
                        }.getOrElse {
                            runCatching { format.getFloat(MediaFormat.KEY_FRAME_RATE) }.getOrDefault(0f)
                        }
                    }
                    if (durationMs <= 0L && format.containsKey(MediaFormat.KEY_DURATION)) {
                        durationMs = format.getLong(MediaFormat.KEY_DURATION) / 1000L
                    }
                } else if (mime.startsWith("audio/") && !hasAudioTrack) {
                    hasAudioTrack = true
                    audioMime = mime
                    if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        audioSampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    }
                    if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        audioChannelCount = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    }
                }
            }
            if (frameRate <= 0f && hasVideoTrack) {
                frameRate = estimateFrameRateFromSamples(extractor)
            }
        } catch (t: Throwable) {
            if (errorReason == null) {
                errorReason = "Unsupported container or unreadable stream: ${t.localizedMessage ?: "error"}"
            }
        } finally {
            runCatching { extractor.release() }
        }

        if (!hasVideoTrack && errorReason == null) {
            errorReason = "No video track found in \"$filename\"."
        } else if (durationMs <= 0L && errorReason == null) {
            errorReason = "Video \"$filename\" has zero or invalid duration."
        }

        val formatBadge = buildFormatLabel(extension, videoMime)

        VideoClip(
            uriString = uri.toString(),
            originalFilename = filename,
            durationMs = durationMs,
            width = width,
            height = height,
            rotationDegrees = rotation,
            frameRate = frameRate,
            fileSizeBytes = fileSize,
            formatLabel = formatBadge,
            videoMimeType = videoMime.ifBlank { "video/avc" },
            audioMimeType = audioMime,
            audioSampleRate = audioSampleRate,
            audioChannelCount = audioChannelCount,
            hasAudio = hasAudioTrack,
            bitrateBps = bitrate,
            isSupported = errorReason == null,
            incompatibilityReason = errorReason
        )
    }

    private fun estimateFrameRateFromSamples(extractor: MediaExtractor): Float {
        var videoTrackIndex = -1
        for (i in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime.startsWith("video/")) {
                videoTrackIndex = i
                break
            }
        }
        if (videoTrackIndex < 0) return 30f
        extractor.selectTrack(videoTrackIndex)
        val timestamps = mutableListOf<Long>()
        var count = 0
        while (count < 20) {
            val sampleTime = extractor.sampleTime
            if (sampleTime < 0L) break
            timestamps.add(sampleTime)
            if (!extractor.advance()) break
            count++
        }
        if (timestamps.size < 4) return 30f
        val sorted = timestamps.sorted()
        val spanUs = sorted.last() - sorted.first()
        if (spanUs <= 0L) return 30f
        val fps = ((sorted.size - 1) * 1_000_000f) / spanUs.toFloat()
        return fps.coerceIn(10f, 120f)
    }

    private fun resolveOriginalFilename(uri: Uri): String {
        if (uri.scheme == "file") {
            uri.path?.let { return File(it).name }
        }
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) {
                    val name = cursor.getString(idx)
                    if (!name.isNullOrBlank()) return name
                }
            }
        }
        val segment = uri.lastPathSegment?.substringAfterLast('/')
        return if (!segment.isNullOrBlank()) segment else "Video.mp4"
    }

    private fun resolveFileSize(uri: Uri): Long {
        if (uri.scheme == "file") {
            uri.path?.let { return File(it).length() }
        }
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.SIZE),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (idx >= 0 && !cursor.isNull(idx)) {
                    return cursor.getLong(idx)
                }
            }
        }
        return runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L
        }.getOrDefault(0L)
    }

    private fun buildFormatLabel(extension: String, videoMime: String): String {
        val codec = when {
            videoMime.contains("hevc", ignoreCase = true) ||
                videoMime.contains("h265", ignoreCase = true) -> "HEVC"
            videoMime.contains("avc", ignoreCase = true) -> "H.264"
            videoMime.contains("av01", ignoreCase = true) -> "AV1"
            videoMime.contains("vp9", ignoreCase = true) -> "VP9"
            else -> ""
        }
        return if (codec.isNotBlank()) "$extension • $codec" else extension
    }
}

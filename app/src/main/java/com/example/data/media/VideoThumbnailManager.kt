package com.example.data.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class VideoThumbnailManager(private val context: Context) {

    private val memoryCache = object : LruCache<String, Bitmap>(48) {}

    private fun getPersistentThumbDir(): File {
        val dir = File(context.filesDir, "history_thumbs")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    suspend fun loadThumbnail(uriString: String, cachedPath: String? = null): Bitmap? =
        withContext(Dispatchers.IO) {
            memoryCache.get(uriString)?.let { return@withContext it }

            if (!cachedPath.isNullOrBlank()) {
                val file = File(cachedPath)
                if (file.exists()) {
                    BitmapFactory.decodeFile(file.absolutePath)?.let { bmp ->
                        memoryCache.put(uriString, bmp)
                        return@withContext bmp
                    }
                }
            }

            val bmp = extractFrameBitmap(Uri.parse(uriString))
            if (bmp != null) {
                memoryCache.put(uriString, bmp)
            }
            bmp
        }

    suspend fun persistHistoryThumbnail(uriString: String, nameHint: String): String? =
        withContext(Dispatchers.IO) {
            val bmp = extractFrameBitmap(Uri.parse(uriString)) ?: return@withContext null
            memoryCache.put(uriString, bmp)
            val safeFileName = "thumb_${System.currentTimeMillis()}_${nameHint.hashCode()}.jpg"
            val outFile = File(getPersistentThumbDir(), safeFileName)
            runCatching {
                FileOutputStream(outFile).use { out ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
                }
                outFile.absolutePath
            }.getOrNull()
        }

    fun deletePersistentThumbnail(path: String?) {
        if (!path.isNullOrBlank()) {
            runCatching { File(path).delete() }
        }
    }

    private fun extractFrameBitmap(uri: Uri): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && uri.scheme == "content") {
            val systemThumb = runCatching {
                context.contentResolver.loadThumbnail(uri, Size(360, 240), null)
            }.getOrNull()
            if (systemThumb != null) return systemThumb
        }

        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(
                    500_000L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    360,
                    240
                ) ?: retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            } else {
                retriever.getFrameAtTime(500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.getFrameAtTime(0L)
            }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }
}

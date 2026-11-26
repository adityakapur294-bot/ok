package com.example.data.media

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.domain.model.StorageStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

data class SavedOutputFile(
    val uriString: String,
    val displayFilename: String,
    val folderDisplay: String,
    val fileSizeBytes: Long
)

data class DiscoveredMediaFile(
    val uriString: String,
    val displayName: String,
    val sizeBytes: Long,
    val dateAddedMs: Long,
    val folderDisplay: String
)

class VideoStorageManager(private val context: Context) {

    companion object {
        const val RELATIVE_MOVIES_DIR = "Movies/VideoMerger"
        private const val TEMP_DIR_NAME = "merge_temp"
    }

    fun getTempWorkspaceDir(): File {
        val dir = File(context.cacheDir, TEMP_DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun createTempWorkFile(prefix: String, extension: String = "mp4"): File {
        val dir = getTempWorkspaceDir()
        return File.createTempFile(prefix, ".$extension", dir)
    }

    fun cleanupTempFiles(): Long {
        var deletedBytes = 0L
        val tempDir = File(context.cacheDir, TEMP_DIR_NAME)
        if (tempDir.exists()) {
            tempDir.walkBottomUp().forEach { file ->
                if (file.isFile) {
                    deletedBytes += file.length()
                    file.delete()
                }
            }
        }
        return deletedBytes
    }

    fun getTempCacheSizeBytes(): Long {
        val tempDir = File(context.cacheDir, TEMP_DIR_NAME)
        if (!tempDir.exists()) return 0L
        return tempDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun checkStorageSpace(requiredBytes: Long): StorageStatus {
        val targetPath = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            context.cacheDir
        } else {
            @Suppress("DEPRECATION")
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
        }
        val statFs = StatFs(targetPath.absolutePath)
        val available = statFs.availableBytes
        val total = statFs.totalBytes
        // Require 25% safety headroom plus minimum 32 MB buffer
        val neededWithHeadroom = (requiredBytes * 1.25).toLong() + 32L * 1024L * 1024L
        return StorageStatus(
            availableBytes = available,
            totalBytes = total,
            hasEnoughSpace = available >= neededWithHeadroom
        )
    }

    fun doesOutputFilenameExist(
        candidateFilename: String,
        customFolderTreeUri: String?
    ): Boolean {
        if (!customFolderTreeUri.isNullOrBlank()) {
            val treeUri = runCatching { Uri.parse(customFolderTreeUri) }.getOrNull()
            if (treeUri != null && findChildInTree(treeUri, candidateFilename) != null) {
                return true
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val projection = arrayOf(MediaStore.Video.Media._ID)
            val selection =
                "${MediaStore.Video.Media.DISPLAY_NAME} = ? AND ${MediaStore.Video.Media.RELATIVE_PATH} LIKE ?"
            val selectionArgs = arrayOf(candidateFilename, "%VideoMerger%")
            resolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) return true
            }
        }

        @Suppress("DEPRECATION")
        val legacyDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
            "VideoMerger"
        )
        val legacyFile = File(legacyDir, candidateFilename)
        return legacyFile.exists()
    }

    suspend fun saveMergedFileToDestination(
        tempSourceFile: File,
        finalOutputFilename: String,
        customFolderTreeUri: String?
    ): SavedOutputFile = withContext(Dispatchers.IO) {
        require(tempSourceFile.exists() && tempSourceFile.length() > 0L) {
            "Merged temporary output file is missing or empty."
        }

        // 1. Custom SAF folder selected in Settings
        if (!customFolderTreeUri.isNullOrBlank()) {
            val treeUri = Uri.parse(customFolderTreeUri)
            val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
            val createdUri = DocumentsContract.createDocument(
                context.contentResolver,
                parentDocUri,
                "video/mp4",
                finalOutputFilename
            ) ?: error("Unable to create output file in selected folder. Re-select folder in Settings.")

            context.contentResolver.openOutputStream(createdUri, "w")?.use { out ->
                FileInputStream(tempSourceFile).use { input ->
                    input.copyTo(out, bufferSize = 64 * 1024)
                }
            } ?: error("Failed to open output stream for SAF destination.")

            return@withContext SavedOutputFile(
                uriString = createdUri.toString(),
                displayFilename = finalOutputFilename,
                folderDisplay = resolveTreeDisplayName(treeUri),
                fileSizeBytes = tempSourceFile.length()
            )
        }

        // 2. Android 10+ Scoped Storage -> Movies/VideoMerger via MediaStore
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, finalOutputFilename)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(
                    MediaStore.Video.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_MOVIES}/VideoMerger"
                )
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }

            val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val itemUri = resolver.insert(collection, values)
                ?: error("Could not create MediaStore entry in Movies/VideoMerger.")

            try {
                resolver.openOutputStream(itemUri, "w")?.use { out ->
                    FileInputStream(tempSourceFile).use { input ->
                        input.copyTo(out, bufferSize = 64 * 1024)
                    }
                } ?: error("Failed to write output bytes to MediaStore URI.")

                val publishValues = ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }
                resolver.update(itemUri, publishValues, null, null)

                return@withContext SavedOutputFile(
                    uriString = itemUri.toString(),
                    displayFilename = finalOutputFilename,
                    folderDisplay = RELATIVE_MOVIES_DIR,
                    fileSizeBytes = tempSourceFile.length()
                )
            } catch (t: Throwable) {
                runCatching { resolver.delete(itemUri, null, null) }
                throw t
            }
        }

        // 3. Android 7-9 Legacy Public Movies/VideoMerger
        @Suppress("DEPRECATION")
        val moviesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
        val outDir = File(moviesDir, "VideoMerger").apply { mkdirs() }
        val destFile = File(outDir, finalOutputFilename)

        FileInputStream(tempSourceFile).use { input ->
            FileOutputStream(destFile).use { output ->
                input.copyTo(output, bufferSize = 64 * 1024)
            }
        }

        MediaScannerConnection.scanFile(
            context,
            arrayOf(destFile.absolutePath),
            arrayOf("video/mp4"),
            null
        )

        val fileProviderUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            destFile
        )

        SavedOutputFile(
            uriString = fileProviderUri.toString(),
            displayFilename = finalOutputFilename,
            folderDisplay = RELATIVE_MOVIES_DIR,
            fileSizeBytes = destFile.length()
        )
    }

    suspend fun discoverMergedFilesInMoviesFolder(): List<DiscoveredMediaFile> =
        withContext(Dispatchers.IO) {
            val discovered = mutableListOf<DiscoveredMediaFile>()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val projection = arrayOf(
                    MediaStore.Video.Media._ID,
                    MediaStore.Video.Media.DISPLAY_NAME,
                    MediaStore.Video.Media.SIZE,
                    MediaStore.Video.Media.DATE_ADDED,
                    MediaStore.Video.Media.RELATIVE_PATH
                )
                val selection = "${MediaStore.Video.Media.RELATIVE_PATH} LIKE ?"
                val args = arrayOf("%VideoMerger%")
                val sort = "${MediaStore.Video.Media.DATE_ADDED} DESC"
                resolver.query(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    selection,
                    args,
                    sort
                )?.use { cursor ->
                    val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                    val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                    val dateIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idIdx)
                        val name = cursor.getString(nameIdx) ?: continue
                        val size = cursor.getLong(sizeIdx)
                        val dateSec = cursor.getLong(dateIdx)
                        if (size <= 0L) continue
                        val uri = ContentUris.withAppendedId(
                            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                            id
                        )
                        discovered.add(
                            DiscoveredMediaFile(
                                uriString = uri.toString(),
                                displayName = name,
                                sizeBytes = size,
                                dateAddedMs = dateSec * 1000L,
                                folderDisplay = RELATIVE_MOVIES_DIR
                            )
                        )
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                    "VideoMerger"
                )
                if (dir.exists()) {
                    dir.listFiles()
                        ?.filter { it.isFile && it.length() > 0L && it.extension.equals("mp4", true) }
                        ?.sortedByDescending { it.lastModified() }
                        ?.forEach { file ->
                            val uri = FileProvider.getUriForFile(
                                context,
                                "${context.packageName}.fileprovider",
                                file
                            )
                            discovered.add(
                                DiscoveredMediaFile(
                                    uriString = uri.toString(),
                                    displayName = file.name,
                                    sizeBytes = file.length(),
                                    dateAddedMs = file.lastModified(),
                                    folderDisplay = RELATIVE_MOVIES_DIR
                                )
                            )
                        }
                }
            }
            discovered
        }

    fun isUriReadable(uriString: String): Boolean {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return false
        return runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
        }.getOrDefault(false)
    }

    fun deleteOutputFile(uriString: String): Boolean {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return false
        return runCatching {
            when (uri.scheme) {
                ContentResolver.SCHEME_CONTENT -> {
                    if (DocumentsContract.isDocumentUri(context, uri)) {
                        DocumentsContract.deleteDocument(context.contentResolver, uri)
                    } else {
                        context.contentResolver.delete(uri, null, null) > 0
                    }
                }
                ContentResolver.SCHEME_FILE -> {
                    uri.path?.let { File(it).delete() } ?: false
                }
                else -> false
            }
        }.getOrDefault(false)
    }

    fun buildShareIntent(uriString: String, filename: String): Intent {
        val uri = Uri.parse(uriString)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, filename)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(shareIntent, "Share $filename")
    }

    fun buildOpenFolderIntent(customFolderTreeUri: String?): Intent {
        if (!customFolderTreeUri.isNullOrBlank()) {
            val treeUri = Uri.parse(customFolderTreeUri)
            return Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(treeUri, DocumentsContract.Document.MIME_TYPE_DIR)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        val moviesUri = Uri.parse(
            "content://com.android.externalstorage.documents/document/primary%3AMovies%2FVideoMerger"
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(moviesUri, DocumentsContract.Document.MIME_TYPE_DIR)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun resolveTreeDisplayName(treeUri: Uri): String {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        return if (!docId.isNullOrBlank()) {
            docId.substringAfter(':', docId)
        } else {
            "Custom Folder"
        }
    }

    private fun findChildInTree(treeUri: Uri, targetName: String): Uri? {
        return runCatching {
            val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)
            context.contentResolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME
                ),
                null,
                null,
                null
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx =
                    cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                while (cursor.moveToNext()) {
                    val name = cursor.getString(nameIdx)
                    if (name == targetName) {
                        val childId = cursor.getString(idIdx)
                        return@use DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                    }
                }
                null
            }
        }.getOrNull()
    }
}

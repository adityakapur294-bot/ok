package com.example.ui.picker

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.VideoMergerApp
import com.example.domain.model.VideoClip
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class VideoSelectionViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as VideoMergerApp).container
    private val selectedVideosStore = container.selectedVideosStore
    private val metadataExtractor = container.metadataExtractor

    private val _pickerStatus = MutableStateFlow<PhotoPickerStatus>(PhotoPickerStatus.Idle)
    private val _statusBanner = MutableStateFlow<String?>(null)

    private val isPhotoPickerAvailable: Boolean =
        ActivityResultContracts.PickVisualMedia.isPhotoPickerAvailable(application)

    private val maxPickLimit: Int = resolveMaxPickLimit()

    val uiState: StateFlow<VideoSelectionUiState> = combine(
        selectedVideosStore.clips,
        _pickerStatus,
        _statusBanner
    ) { clips, status, banner ->
        VideoSelectionUiState(
            selectedVideos = clips,
            pickerStatus = status,
            isPhotoPickerAvailable = isPhotoPickerAvailable,
            maxPickLimit = maxPickLimit,
            lastStatusBanner = banner,
            totalDurationMs = clips.sumOf { it.durationMs },
            totalInputBytes = clips.sumOf { it.fileSizeBytes }
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = VideoSelectionUiState(
            isPhotoPickerAvailable = isPhotoPickerAvailable,
            maxPickLimit = maxPickLimit
        )
    )

    fun onPhotoPickerLaunched() {
        _statusBanner.value = null
        _pickerStatus.value = PhotoPickerStatus.PickerActive
    }

    /**
     * Handles the list of URIs returned by ActivityResultContracts.PickMultipleVisualMedia
     * (or OpenMultipleDocuments fallback).
     */
    fun onPhotoPickerResult(uris: List<Uri>) {
        if (uris.isEmpty()) {
            _pickerStatus.value = PhotoPickerStatus.Idle
            return
        }

        viewModelScope.launch {
            _pickerStatus.value = PhotoPickerStatus.Importing(
                processedCount = 0,
                totalCount = uris.size
            )
            try {
                val context = getApplication<Application>()
                val extracted = mutableListOf<VideoClip>()
                var invalidCount = 0

                uris.forEachIndexed { index, uri ->
                    runCatching {
                        context.contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    }
                    val clip = metadataExtractor.extractClipMetadata(uri)
                    if (!clip.isSupported) invalidCount++
                    extracted.add(clip)

                    _pickerStatus.value = PhotoPickerStatus.Importing(
                        processedCount = index + 1,
                        totalCount = uris.size,
                        currentItemName = clip.originalFilename
                    )
                }

                val addedCount = selectedVideosStore.appendUniqueClips(extracted)
                val duplicateCount = extracted.size - addedCount

                _pickerStatus.value = PhotoPickerStatus.Idle
                _statusBanner.value = buildSummaryMessage(
                    addedCount = addedCount,
                    duplicateCount = duplicateCount,
                    invalidCount = invalidCount
                )
            } catch (t: Throwable) {
                _pickerStatus.value = PhotoPickerStatus.Error(
                    t.localizedMessage ?: "Failed to read selected videos from device storage."
                )
            }
        }
    }

    fun onPhotoPickerLaunchFailed(reason: String) {
        _pickerStatus.value = PhotoPickerStatus.Error(reason)
    }

    fun dismissPickerError() {
        if (_pickerStatus.value is PhotoPickerStatus.Error) {
            _pickerStatus.value = PhotoPickerStatus.Idle
        }
    }

    fun clearStatusBanner() {
        _statusBanner.value = null
    }

    fun reorderClip(fromIndex: Int, toIndex: Int) {
        selectedVideosStore.reorder(fromIndex, toIndex)
    }

    fun removeClip(clipId: String) {
        selectedVideosStore.removeById(clipId)
    }

    fun clearSelection() {
        selectedVideosStore.clear()
        _statusBanner.value = null
    }

    private fun resolveMaxPickLimit(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { MediaStore.getPickImagesMaxLimit().coerceIn(2, 50) }.getOrDefault(25)
        } else {
            25
        }
    }

    companion object {
        fun buildSummaryMessage(
            addedCount: Int,
            duplicateCount: Int,
            invalidCount: Int
        ): String {
            val parts = mutableListOf<String>()
            if (addedCount > 0) parts.add("Added $addedCount video(s)")
            if (duplicateCount > 0) parts.add("$duplicateCount already in queue")
            if (invalidCount > 0) parts.add("$invalidCount unsupported")
            return if (parts.isEmpty()) "No new videos added." else parts.joinToString(" • ")
        }
    }
}

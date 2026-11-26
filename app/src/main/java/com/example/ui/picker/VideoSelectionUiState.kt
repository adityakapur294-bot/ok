package com.example.ui.picker

import com.example.domain.model.VideoClip

sealed interface PhotoPickerStatus {
    data object Idle : PhotoPickerStatus
    data object PickerActive : PhotoPickerStatus
    data class Importing(
        val processedCount: Int,
        val totalCount: Int,
        val currentItemName: String? = null
    ) : PhotoPickerStatus

    data class Error(val message: String) : PhotoPickerStatus
}

data class VideoSelectionUiState(
    val selectedVideos: List<VideoClip> = emptyList(),
    val pickerStatus: PhotoPickerStatus = PhotoPickerStatus.Idle,
    val isPhotoPickerAvailable: Boolean = true,
    val maxPickLimit: Int = 25,
    val lastStatusBanner: String? = null,
    val totalDurationMs: Long = 0L,
    val totalInputBytes: Long = 0L
) {
    val isImporting: Boolean
        get() = pickerStatus is PhotoPickerStatus.Importing

    val canProceedToMerge: Boolean
        get() = selectedVideos.size >= 2 && selectedVideos.all { it.isSupported }

    val remainingRecommendedCount: Int
        get() = (2 - selectedVideos.size).coerceAtLeast(0)
}

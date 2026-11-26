package com.example.ui

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.VideoMergerApp
import com.example.data.local.MergeHistoryEntity
import com.example.data.preferences.UserSettings
import com.example.domain.filename.OutputFilenameResolver
import com.example.domain.filename.ResolvedFilenameInfo
import com.example.domain.model.ExportSettings
import com.example.domain.model.FormatUtils
import com.example.domain.model.FrameRatePreset
import com.example.domain.model.MergeProgressState
import com.example.domain.model.MergeTier
import com.example.domain.model.ResolutionPreset
import com.example.domain.model.StorageStatus
import com.example.domain.model.ThemePreference
import com.example.domain.model.VideoClip
import com.example.engine.MergeTierAnalyzer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class WorkspaceOverview(
    val clips: List<VideoClip> = emptyList(),
    val exportSettings: ExportSettings = ExportSettings(),
    val totalDurationMs: Long = 0L,
    val estimatedSizeBytes: Long = 0L,
    val recommendedTier: MergeTier = MergeTier.TIER_1_DIRECT_STREAM_COPY,
    val resolvedFilename: ResolvedFilenameInfo? = null,
    val storageStatus: StorageStatus = StorageStatus(0L, 0L, true),
    val canMerge: Boolean = false
)

class VideoMergerViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as VideoMergerApp).container
    private val storageManager = container.storageManager
    private val metadataExtractor = container.metadataExtractor
    private val thumbnailManager = container.thumbnailManager
    private val historyRepository = container.historyRepository
    private val prefsRepository = container.preferencesRepository
    private val mergeCoordinator = container.mergeCoordinator
    private val selectedVideosStore = container.selectedVideosStore

    val userSettings: StateFlow<UserSettings> = prefsRepository.userSettings
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = UserSettings()
        )

    val historyEntries: StateFlow<List<MergeHistoryEntity>> = historyRepository.historyFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val mergeProgressState: StateFlow<MergeProgressState> = mergeCoordinator.progressState

    val selectedClips: StateFlow<List<VideoClip>> = selectedVideosStore.clips

    private val _exportSettings = MutableStateFlow(ExportSettings())
    val exportSettings: StateFlow<ExportSettings> = _exportSettings.asStateFlow()

    private val _tempCacheSizeBytes = MutableStateFlow(0L)
    val tempCacheSizeBytes: StateFlow<Long> = _tempCacheSizeBytes.asStateFlow()

    private val _uiMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val uiMessages: SharedFlow<String> = _uiMessages.asSharedFlow()

    private val _filenameCheckTick = MutableStateFlow(0)

    val workspaceOverview: StateFlow<WorkspaceOverview> = combine(
        selectedClips,
        _exportSettings,
        userSettings,
        _filenameCheckTick
    ) { clips, settings, prefs, _ ->
        val syncedSettings = settings.copy(
            outputFolderTreeUri = prefs.customOutputFolderUri
        )
        val totalDuration = clips.sumOf { it.durationMs }
        val estimatedSize = FormatUtils.estimateOutputSizeBytes(clips, syncedSettings)
        val tier = MergeTierAnalyzer.analyzeRecommendedTier(clips, syncedSettings)

        val resolvedFilename = clips.firstOrNull()?.let { firstClip ->
            val override = if (syncedSettings.hasUserEditedFilename &&
                syncedSettings.customFilenameInput.isNotBlank()
            ) {
                syncedSettings.customFilenameInput
            } else {
                null
            }
            withContext(Dispatchers.IO) {
                OutputFilenameResolver.resolveUniqueOutputFilename(
                    firstClipOriginalFilename = firstClip.originalFilename,
                    userEditedFilename = override,
                    outputExtension = "mp4",
                    exists = { candidate ->
                        storageManager.doesOutputFilenameExist(
                            candidate,
                            syncedSettings.outputFolderTreeUri
                        )
                    }
                )
            }
        }

        val storageStatus = withContext(Dispatchers.IO) {
            storageManager.checkStorageSpace(estimatedSize)
        }

        val allClipsValid = clips.size >= 2 && clips.all { it.isSupported }

        WorkspaceOverview(
            clips = clips,
            exportSettings = syncedSettings,
            totalDurationMs = totalDuration,
            estimatedSizeBytes = estimatedSize,
            recommendedTier = tier,
            resolvedFilename = resolvedFilename,
            storageStatus = storageStatus,
            canMerge = allClipsValid && storageStatus.hasEnoughSpace
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = WorkspaceOverview()
    )

    init {
        viewModelScope.launch {
            val initialPrefs = prefsRepository.userSettings.first()
            _exportSettings.value = _exportSettings.value.copy(
                resolutionPreset = initialPrefs.defaultResolution,
                frameRatePreset = initialPrefs.defaultFrameRate,
                preserveAudio = initialPrefs.defaultPreserveAudio,
                normalizeAudio = initialPrefs.defaultNormalizeAudio,
                outputFolderTreeUri = initialPrefs.customOutputFolderUri
            )
            refreshCacheSize()
        }
        viewModelScope.launch {
            selectedClips.collect { clips ->
                syncSuggestedFilenameIfNotEdited(clips)
            }
        }
    }

    fun reorderClip(fromIndex: Int, toIndex: Int) {
        selectedVideosStore.reorder(fromIndex, toIndex)
    }

    fun removeClip(clipId: String) {
        selectedVideosStore.removeById(clipId)
    }

    fun clearSelectedClips() {
        selectedVideosStore.clear()
        _exportSettings.value = _exportSettings.value.copy(
            customFilenameInput = "",
            hasUserEditedFilename = false
        )
    }

    private fun syncSuggestedFilenameIfNotEdited(clips: List<VideoClip>) {
        val first = clips.firstOrNull()
        if (first == null) {
            _exportSettings.value = _exportSettings.value.copy(
                customFilenameInput = "",
                hasUserEditedFilename = false
            )
            return
        }
        if (!_exportSettings.value.hasUserEditedFilename) {
            val defaultName = OutputFilenameResolver.buildDefaultOutputFilename(first.originalFilename)
            _exportSettings.value = _exportSettings.value.copy(customFilenameInput = defaultName)
        }
        _filenameCheckTick.value++
    }

    fun updateCustomFilename(newText: String) {
        _exportSettings.value = _exportSettings.value.copy(
            customFilenameInput = newText,
            hasUserEditedFilename = newText.isNotBlank()
        )
        _filenameCheckTick.value++
    }

    fun resetFilenameToFirstClip() {
        val first = selectedClips.value.firstOrNull() ?: return
        val defaultName = OutputFilenameResolver.buildDefaultOutputFilename(first.originalFilename)
        _exportSettings.value = _exportSettings.value.copy(
            customFilenameInput = defaultName,
            hasUserEditedFilename = false
        )
        _filenameCheckTick.value++
    }

    fun updateResolutionPreset(preset: ResolutionPreset) {
        _exportSettings.value = _exportSettings.value.copy(resolutionPreset = preset)
    }

    fun updateCustomDimensions(width: Int, height: Int) {
        _exportSettings.value = _exportSettings.value.copy(
            customWidth = width.coerceIn(128, 4096),
            customHeight = height.coerceIn(128, 4096)
        )
    }

    fun updateFrameRatePreset(preset: FrameRatePreset) {
        _exportSettings.value = _exportSettings.value.copy(frameRatePreset = preset)
    }

    fun updatePreserveAudio(preserve: Boolean) {
        _exportSettings.value = _exportSettings.value.copy(
            preserveAudio = preserve,
            normalizeAudio = if (preserve) _exportSettings.value.normalizeAudio else false
        )
    }

    fun updateNormalizeAudio(normalize: Boolean) {
        _exportSettings.value = _exportSettings.value.copy(normalizeAudio = normalize)
    }

    fun startMerge(): Boolean {
        val overview = workspaceOverview.value
        if (overview.clips.size < 2) {
            _uiMessages.tryEmit("Select at least 2 videos before merging.")
            return false
        }
        val badClip = overview.clips.firstOrNull { !it.isSupported }
        if (badClip != null) {
            _uiMessages.tryEmit(badClip.incompatibilityReason ?: "Remove incompatible video first.")
            return false
        }
        if (!overview.storageStatus.hasEnoughSpace) {
            _uiMessages.tryEmit("Not enough free storage space for output.")
            return false
        }
        val targetFilename = overview.resolvedFilename?.finalOutputFilename
            ?: OutputFilenameResolver.buildDefaultOutputFilename(overview.clips.first().originalFilename)

        mergeCoordinator.startMerge(
            clips = overview.clips,
            settings = overview.exportSettings,
            initialTargetFilename = targetFilename
        )
        return true
    }

    fun cancelMerge() {
        mergeCoordinator.cancelMerge()
    }

    fun resetMergeState() {
        mergeCoordinator.resetToIdle()
        _filenameCheckTick.value++
    }

    suspend fun loadThumbnail(uriString: String, cachedPath: String? = null): Bitmap? =
        thumbnailManager.loadThumbnail(uriString, cachedPath)

    fun deleteHistoryEntry(entry: MergeHistoryEntity, deleteUnderlyingFile: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            historyRepository.deleteEntry(entry, deleteUnderlyingFile)
            _filenameCheckTick.value++
            _uiMessages.tryEmit(
                if (deleteUnderlyingFile) "Removed entry and deleted file."
                else "Removed from merge history."
            )
        }
    }

    fun clearHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            historyRepository.clearHistoryOnly()
            _uiMessages.tryEmit("Merge history cleared.")
        }
    }

    fun recoverValidMergedFiles() {
        viewModelScope.launch {
            val count = historyRepository.recoverValidMergedFiles()
            if (count > 0) {
                _uiMessages.tryEmit("Recovered $count merged video(s) from Movies/VideoMerger.")
            } else {
                _uiMessages.tryEmit("All valid files in Movies/VideoMerger are already in history.")
            }
        }
    }

    fun buildShareIntent(uriString: String, filename: String): Intent =
        storageManager.buildShareIntent(uriString, filename)

    fun buildOpenFolderIntent(): Intent =
        storageManager.buildOpenFolderIntent(userSettings.value.customOutputFolderUri)

    fun getOutputFolderDisplayName(): String {
        val tree = userSettings.value.customOutputFolderUri
        return if (tree.isNullOrBlank()) {
            com.example.data.media.VideoStorageManager.RELATIVE_MOVIES_DIR
        } else {
            storageManager.resolveTreeDisplayName(Uri.parse(tree))
        }
    }

    fun isUriReadable(uriString: String): Boolean = storageManager.isUriReadable(uriString)

    // Preferences & Settings
    fun setThemePreference(theme: ThemePreference) {
        viewModelScope.launch { prefsRepository.setThemePreference(theme) }
    }

    fun setDefaultResolution(preset: ResolutionPreset) {
        viewModelScope.launch {
            prefsRepository.setDefaultResolution(preset)
            _exportSettings.value = _exportSettings.value.copy(resolutionPreset = preset)
        }
    }

    fun setDefaultFrameRate(preset: FrameRatePreset) {
        viewModelScope.launch {
            prefsRepository.setDefaultFrameRate(preset)
            _exportSettings.value = _exportSettings.value.copy(frameRatePreset = preset)
        }
    }

    fun setDefaultPreserveAudio(preserve: Boolean) {
        viewModelScope.launch {
            prefsRepository.setDefaultPreserveAudio(preserve)
            _exportSettings.value = _exportSettings.value.copy(preserveAudio = preserve)
        }
    }

    fun setDefaultNormalizeAudio(normalize: Boolean) {
        viewModelScope.launch {
            prefsRepository.setDefaultNormalizeAudio(normalize)
            _exportSettings.value = _exportSettings.value.copy(normalizeAudio = normalize)
        }
    }

    fun setCustomOutputFolderUri(uri: Uri?) {
        viewModelScope.launch {
            if (uri != null) {
                runCatching {
                    val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    getApplication<Application>().contentResolver.takePersistableUriPermission(uri, flags)
                }
            }
            prefsRepository.setCustomOutputFolderUri(uri?.toString())
            _filenameCheckTick.value++
        }
    }

    fun refreshCacheSize() {
        viewModelScope.launch(Dispatchers.IO) {
            _tempCacheSizeBytes.value = storageManager.getTempCacheSizeBytes()
        }
    }

    fun clearTemporaryFiles() {
        viewModelScope.launch(Dispatchers.IO) {
            val freed = storageManager.cleanupTempFiles()
            _tempCacheSizeBytes.value = storageManager.getTempCacheSizeBytes()
            _uiMessages.tryEmit("Cleared ${FormatUtils.formatFileSize(freed)} of temporary files.")
        }
    }
}

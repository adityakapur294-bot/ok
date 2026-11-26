package com.example.engine

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.example.domain.model.ExportSettings
import com.example.domain.model.MergeProgressState
import com.example.domain.model.MergeTier
import com.example.domain.model.VideoClip
import com.example.service.MergeForegroundService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class MergeCoordinator(
    private val context: Context,
    private val mergeEngine: VideoMergeEngine
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _progressState = MutableStateFlow<MergeProgressState>(MergeProgressState.Idle)
    val progressState: StateFlow<MergeProgressState> = _progressState.asStateFlow()

    private var activeJob: Job? = null
    private var activeTargetFilename: String = ""

    fun startMerge(clips: List<VideoClip>, settings: ExportSettings, initialTargetFilename: String) {
        if (activeJob?.isActive == true) return

        activeTargetFilename = initialTargetFilename
        val initialTier = MergeTierAnalyzer.analyzeRecommendedTier(clips, settings)
        _progressState.value = MergeProgressState.Running(
            progressPercent = 0,
            currentStage = "Initializing background merge service...",
            activeTier = initialTier,
            processedClips = 0,
            totalClips = clips.size,
            elapsedMs = 0L,
            estimatedRemainingMs = null,
            targetFilename = initialTargetFilename
        )

        val serviceIntent = Intent(context, MergeForegroundService::class.java).apply {
            action = MergeForegroundService.ACTION_START_MERGE
        }
        ContextCompat.startForegroundService(context, serviceIntent)

        val startedAtMs = System.currentTimeMillis()
        activeJob = scope.launch {
            try {
                val result = mergeEngine.executeMerge(
                    clips = clips,
                    settings = settings,
                    onStatusUpdate = { pct, stage, tier, processedClips, resolvedName ->
                        activeTargetFilename = resolvedName
                        val elapsed = System.currentTimeMillis() - startedAtMs
                        val eta = if (pct in 3..99) {
                            ((elapsed * (100 - pct)) / pct.toDouble()).toLong()
                        } else {
                            null
                        }
                        _progressState.value = MergeProgressState.Running(
                            progressPercent = pct,
                            currentStage = stage,
                            activeTier = tier,
                            processedClips = processedClips,
                            totalClips = clips.size,
                            elapsedMs = elapsed,
                            estimatedRemainingMs = eta,
                            targetFilename = resolvedName
                        )
                    }
                )
                _progressState.value = MergeProgressState.Completed(result)
            } catch (_: CancellationException) {
                _progressState.value = MergeProgressState.Cancelled(activeTargetFilename)
            } catch (t: Throwable) {
                _progressState.value = MergeProgressState.Failed(
                    message = t.localizedMessage ?: "An unexpected error occurred during video merging.",
                    technicalDetail = t::class.java.simpleName,
                    targetFilename = activeTargetFilename
                )
            }
        }
    }

    fun cancelMerge() {
        activeJob?.cancel()
        activeJob = null
        if (_progressState.value is MergeProgressState.Running) {
            _progressState.value = MergeProgressState.Cancelled(activeTargetFilename)
        }
    }

    fun resetToIdle() {
        if (_progressState.value !is MergeProgressState.Running) {
            _progressState.value = MergeProgressState.Idle
        }
    }
}

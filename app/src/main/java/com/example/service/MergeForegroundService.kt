package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.VideoMergerApp
import com.example.domain.model.FormatUtils
import com.example.domain.model.MergeProgressState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class MergeForegroundService : Service() {

    companion object {
        const val ACTION_START_MERGE = "com.example.action.START_MERGE"
        const val ACTION_CANCEL_MERGE = "com.example.action.CANCEL_MERGE"
        private const val CHANNEL_ID = "video_merge_progress_channel"
        private const val PROGRESS_NOTIFICATION_ID = 4101
        private const val RESULT_NOTIFICATION_ID = 4102
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observerJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private lateinit var notificationManager: NotificationManager

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as VideoMergerApp
        val coordinator = app.container.mergeCoordinator

        if (intent?.action == ACTION_CANCEL_MERGE) {
            coordinator.cancelMerge()
            stopSelfSafely()
            return START_NOT_STICKY
        }

        acquireWakeLock()
        val initialNotification = buildProgressNotification(
            filename = "Preparing merge...",
            stage = "Starting video merge engine",
            percent = 0,
            etaMs = null
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                PROGRESS_NOTIFICATION_ID,
                initialNotification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(PROGRESS_NOTIFICATION_ID, initialNotification)
        }

        observerJob?.cancel()
        observerJob = serviceScope.launch {
            var lastUpdateMs = 0L
            coordinator.progressState.collectLatest { state ->
                when (state) {
                    is MergeProgressState.Running -> {
                        val now = System.currentTimeMillis()
                        if (now - lastUpdateMs >= 450L || state.progressPercent >= 99) {
                            lastUpdateMs = now
                            notificationManager.notify(
                                PROGRESS_NOTIFICATION_ID,
                                buildProgressNotification(
                                    filename = state.targetFilename,
                                    stage = state.currentStage,
                                    percent = state.progressPercent,
                                    etaMs = state.estimatedRemainingMs
                                )
                            )
                        }
                    }

                    is MergeProgressState.Completed -> {
                        postCompletionNotification(
                            title = "Merge Complete",
                            body = "${state.info.outputFilename} saved to ${state.info.outputFolderDisplay}"
                        )
                        stopSelfSafely()
                    }

                    is MergeProgressState.Failed -> {
                        postCompletionNotification(
                            title = "Merge Failed",
                            body = state.message
                        )
                        stopSelfSafely()
                    }

                    is MergeProgressState.Cancelled -> {
                        stopSelfSafely()
                    }

                    MergeProgressState.Idle -> Unit
                }
            }
        }

        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        observerJob?.cancel()
        serviceScope.cancel()
        releaseWakeLock()
        super.onDestroy()
    }

    private fun stopSelfSafely() {
        releaseWakeLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_merge_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_merge_desc)
                setShowBadge(false)
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun buildProgressNotification(
        filename: String,
        stage: String,
        percent: Int,
        etaMs: Long?
    ): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, MergeForegroundService::class.java).apply {
                action = ACTION_CANCEL_MERGE
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val etaText = etaMs?.let { " • ~${FormatUtils.formatDuration(it)} left" }.orEmpty()
        val contentText = "$percent%$etaText — $stage"

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Merging $filename")
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, percent.coerceIn(0, 100), percent == 0)
            .setContentIntent(openAppIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", cancelIntent)
            .build()
    }

    private fun postCompletionNotification(title: String, body: String) {
        val openAppIntent = PendingIntent.getActivity(
            this,
            2,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent)
            .build()
        notificationManager.notify(RESULT_NOTIFICATION_ID, notification)
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "VideoMerger::MergeWakeLock"
        ).apply {
            acquire(30 * 60 * 1000L) // 30-minute safety timeout
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
        wakeLock = null
    }
}

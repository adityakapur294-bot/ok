package com.example

import android.app.Application
import com.example.data.local.MergeHistoryDatabase
import com.example.data.media.VideoMetadataExtractor
import com.example.data.media.VideoStorageManager
import com.example.data.media.VideoThumbnailManager
import com.example.data.preferences.UserPreferencesRepository
import com.example.data.repository.MergeHistoryRepository
import com.example.data.repository.SelectedVideosStore
import com.example.engine.MergeCoordinator
import com.example.engine.VideoMergeEngine

class AppContainer(application: Application) {
    val storageManager = VideoStorageManager(application)
    val metadataExtractor = VideoMetadataExtractor(application)
    val thumbnailManager = VideoThumbnailManager(application)
    val preferencesRepository = UserPreferencesRepository(application)
    val selectedVideosStore = SelectedVideosStore()

    private val database = MergeHistoryDatabase.getInstance(application)
    val historyRepository = MergeHistoryRepository(
        dao = database.mergeHistoryDao(),
        storageManager = storageManager,
        metadataExtractor = metadataExtractor,
        thumbnailManager = thumbnailManager
    )

    val mergeEngine = VideoMergeEngine(
        context = application,
        storageManager = storageManager,
        metadataExtractor = metadataExtractor,
        thumbnailManager = thumbnailManager,
        historyRepository = historyRepository
    )

    val mergeCoordinator = MergeCoordinator(
        context = application,
        mergeEngine = mergeEngine
    )
}

class VideoMergerApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

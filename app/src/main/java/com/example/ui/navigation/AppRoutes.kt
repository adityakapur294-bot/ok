package com.example.ui.navigation

import kotlinx.serialization.Serializable

@Serializable
object HomeRoute

@Serializable
object SelectVideosRoute

@Serializable
data class VideoPreviewRoute(
    val uriString: String,
    val title: String,
    val subtitle: String,
    val allowShare: Boolean = false
)

@Serializable
object ExportSettingsRoute

@Serializable
object MergeProgressRoute

@Serializable
object MergeCompletedRoute

@Serializable
object MergeHistoryRoute

@Serializable
object SettingsRoute

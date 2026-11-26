package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.domain.model.FormatUtils
import com.example.domain.model.MergeProgressState
import com.example.ui.VideoMergerViewModel
import com.example.ui.navigation.ExportSettingsRoute
import com.example.ui.navigation.HomeRoute
import com.example.ui.navigation.MergeCompletedRoute
import com.example.ui.navigation.MergeHistoryRoute
import com.example.ui.navigation.MergeProgressRoute
import com.example.ui.navigation.SelectVideosRoute
import com.example.ui.navigation.SettingsRoute
import com.example.ui.navigation.VideoPreviewRoute
import com.example.ui.picker.VideoSelectionViewModel
import com.example.ui.screens.ExportSettingsScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MergeCompletedScreen
import com.example.ui.screens.MergeHistoryScreen
import com.example.ui.screens.MergeProgressScreen
import com.example.ui.screens.SelectVideosScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VideoPreviewScreen
import com.example.ui.theme.VideoMergerTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: VideoMergerViewModel = viewModel()
            val userSettings by viewModel.userSettings.collectAsStateWithLifecycle()

            VideoMergerTheme(themePreference = userSettings.themePreference) {
                VideoMergerRoot(viewModel = viewModel)
            }
        }
    }
}

private data class TopLevelTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val route: Any,
    val testTag: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoMergerRoot(
    viewModel: VideoMergerViewModel,
    selectionViewModel: VideoSelectionViewModel = viewModel()
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination

    val overview by viewModel.workspaceOverview.collectAsStateWithLifecycle()
    val selectionUiState by selectionViewModel.uiState.collectAsStateWithLifecycle()
    val userSettings by viewModel.userSettings.collectAsStateWithLifecycle()
    val historyEntries by viewModel.historyEntries.collectAsStateWithLifecycle()
    val mergeProgress by viewModel.mergeProgressState.collectAsStateWithLifecycle()
    val tempCacheSize by viewModel.tempCacheSizeBytes.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        viewModel.uiMessages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val topLevelTabs = remember {
        listOf(
            TopLevelTab("Studio", Icons.Rounded.Home, Icons.Outlined.Home, HomeRoute, "nav_home"),
            TopLevelTab("Queue", Icons.Rounded.VideoLibrary, Icons.Outlined.VideoLibrary, SelectVideosRoute, "nav_queue"),
            TopLevelTab("History", Icons.Rounded.History, Icons.Outlined.History, MergeHistoryRoute, "nav_history"),
            TopLevelTab("Settings", Icons.Rounded.Settings, Icons.Outlined.Settings, SettingsRoute, "nav_settings")
        )
    }

    val isTopLevelScreen = currentDestination != null && (
        currentDestination.hasRoute<HomeRoute>() ||
            currentDestination.hasRoute<SelectVideosRoute>() ||
            currentDestination.hasRoute<MergeHistoryRoute>() ||
            currentDestination.hasRoute<SettingsRoute>()
        )

    fun navigateToTab(route: Any) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun isTabSelected(route: Any): Boolean = when (route) {
        is HomeRoute -> currentDestination?.hasRoute<HomeRoute>() == true
        is SelectVideosRoute -> currentDestination?.hasRoute<SelectVideosRoute>() == true
        is MergeHistoryRoute -> currentDestination?.hasRoute<MergeHistoryRoute>() == true
        is SettingsRoute -> currentDestination?.hasRoute<SettingsRoute>() == true
        else -> false
    }

    val topBarTitle = when {
        currentDestination?.hasRoute<SelectVideosRoute>() == true -> "Merge Queue"
        currentDestination?.hasRoute<MergeHistoryRoute>() == true -> "Merge History"
        currentDestination?.hasRoute<SettingsRoute>() == true -> "Settings"
        else -> "Video Merger"
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 680.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                if (isTopLevelScreen && currentDestination?.hasRoute<HomeRoute>() != true) {
                    TopAppBar(
                        title = {
                            Text(
                                text = topBarTitle,
                                style = MaterialTheme.typography.titleLarge
                            )
                        }
                    )
                }
            },
            bottomBar = {
                if (isTopLevelScreen && !useNavRail) {
                    NavigationBar {
                        topLevelTabs.forEach { tab ->
                            val selected = isTabSelected(tab.route)
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTab(tab.route) },
                                icon = {
                                    if (tab.route is SelectVideosRoute && overview.clips.isNotEmpty()) {
                                        BadgedBox(
                                            badge = {
                                                Badge { Text("${overview.clips.size}") }
                                            }
                                        ) {
                                            Icon(
                                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = tab.label
                                            )
                                        }
                                    } else {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label
                                        )
                                    }
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isTopLevelScreen && useNavRail) {
                    NavigationRail(modifier = Modifier.fillMaxHeight()) {
                        topLevelTabs.forEach { tab ->
                            val selected = isTabSelected(tab.route)
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTab(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = HomeRoute,
                    modifier = Modifier.weight(1f)
                ) {
                    composable<HomeRoute> {
                        HomeScreen(
                            overview = overview,
                            selectionUiState = selectionUiState,
                            recentHistory = historyEntries,
                            outputFolderDisplay = viewModel.getOutputFolderDisplayName(),
                            loadThumbnail = viewModel::loadThumbnail,
                            onPhotoPickerLaunched = selectionViewModel::onPhotoPickerLaunched,
                            onPhotoPickerResult = selectionViewModel::onPhotoPickerResult,
                            onPhotoPickerLaunchFailed = selectionViewModel::onPhotoPickerLaunchFailed,
                            onOpenSelectVideos = { navigateToTab(SelectVideosRoute) },
                            onOpenExportSettings = { navController.navigate(ExportSettingsRoute) },
                            onOpenHistory = { navigateToTab(MergeHistoryRoute) },
                            onPreviewHistoryItem = { entry ->
                                if (viewModel.isUriReadable(entry.outputUriString)) {
                                    navController.navigate(
                                        VideoPreviewRoute(
                                            uriString = entry.outputUriString,
                                            title = entry.outputFilename,
                                            subtitle = "${entry.resolutionLabel} • ${FormatUtils.formatDuration(entry.durationMs)} • ${FormatUtils.formatFileSize(entry.fileSizeBytes)}",
                                            allowShare = true
                                        )
                                    )
                                } else {
                                    coroutineScope.launch {
                                        snackbarHostState.showSnackbar("Video file is no longer accessible on storage.")
                                    }
                                }
                            }
                        )
                    }

                    composable<SelectVideosRoute> {
                        SelectVideosScreen(
                            overview = overview,
                            selectionUiState = selectionUiState,
                            outputFolderDisplay = viewModel.getOutputFolderDisplayName(),
                            loadThumbnail = viewModel::loadThumbnail,
                            onPhotoPickerLaunched = selectionViewModel::onPhotoPickerLaunched,
                            onPhotoPickerResult = selectionViewModel::onPhotoPickerResult,
                            onPhotoPickerLaunchFailed = selectionViewModel::onPhotoPickerLaunchFailed,
                            onDismissPickerError = selectionViewModel::dismissPickerError,
                            onClearStatusBanner = selectionViewModel::clearStatusBanner,
                            onReorderClip = selectionViewModel::reorderClip,
                            onRemoveClip = selectionViewModel::removeClip,
                            onClearAll = {
                                selectionViewModel.clearSelection()
                                viewModel.clearSelectedClips()
                            },
                            onPreviewClip = { clip ->
                                navController.navigate(
                                    VideoPreviewRoute(
                                        uriString = clip.uriString,
                                        title = clip.originalFilename,
                                        subtitle = "${clip.resolutionLabel} • ${clip.fpsLabel} • ${clip.formatLabel} • ${FormatUtils.formatFileSize(clip.fileSizeBytes)}",
                                        allowShare = false
                                    )
                                )
                            },
                            onProceedToMerge = {
                                navController.navigate(ExportSettingsRoute)
                            }
                        )
                    }

                    composable<VideoPreviewRoute> { entry ->
                        val route = entry.toRoute<VideoPreviewRoute>()
                        VideoPreviewScreen(
                            uriString = route.uriString,
                            title = route.title,
                            subtitle = route.subtitle,
                            allowShare = route.allowShare,
                            onBuildShareIntent = viewModel::buildShareIntent,
                            onNavigateBack = { navController.popBackStack() }
                        )
                    }

                    composable<ExportSettingsRoute> {
                        ExportSettingsScreen(
                            overview = overview,
                            outputFolderDisplay = viewModel.getOutputFolderDisplayName(),
                            onFilenameChanged = viewModel::updateCustomFilename,
                            onResetFilename = viewModel::resetFilenameToFirstClip,
                            onResolutionSelected = viewModel::updateResolutionPreset,
                            onCustomDimensionsChanged = viewModel::updateCustomDimensions,
                            onFrameRateSelected = viewModel::updateFrameRatePreset,
                            onPreserveAudioChanged = viewModel::updatePreserveAudio,
                            onNormalizeAudioChanged = viewModel::updateNormalizeAudio,
                            onStartMerge = {
                                if (viewModel.startMerge()) {
                                    navController.navigate(MergeProgressRoute) {
                                        launchSingleTop = true
                                    }
                                }
                            },
                            onNavigateBack = { navController.popBackStack() }
                        )
                    }

                    composable<MergeProgressRoute> {
                        MergeProgressScreen(
                            progressState = mergeProgress,
                            onCancelMerge = viewModel::cancelMerge,
                            onRetryMerge = {
                                viewModel.resetMergeState()
                                viewModel.startMerge()
                            },
                            onMergeCompleted = {
                                navController.navigate(MergeCompletedRoute) {
                                    popUpTo(MergeProgressRoute) { inclusive = true }
                                    launchSingleTop = true
                                }
                            },
                            onBackToQueue = {
                                viewModel.resetMergeState()
                                navController.popBackStack()
                            }
                        )
                    }

                    composable<MergeCompletedRoute> {
                        val completedState = mergeProgress as? MergeProgressState.Completed
                        if (completedState != null) {
                            MergeCompletedScreen(
                                completedInfo = completedState.info,
                                loadThumbnail = viewModel::loadThumbnail,
                                onPlayVideo = { info ->
                                    navController.navigate(
                                        VideoPreviewRoute(
                                            uriString = info.outputUriString,
                                            title = info.outputFilename,
                                            subtitle = "${info.width}×${info.height} • ${FormatUtils.formatDuration(info.durationMs)} • ${FormatUtils.formatFileSize(info.fileSizeBytes)}",
                                            allowShare = true
                                        )
                                    )
                                },
                                onBuildShareIntent = viewModel::buildShareIntent,
                                onBuildOpenFolderIntent = viewModel::buildOpenFolderIntent,
                                onDoneHome = {
                                    viewModel.resetMergeState()
                                    viewModel.clearSelectedClips()
                                    navController.navigate(HomeRoute) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            inclusive = true
                                        }
                                        launchSingleTop = true
                                    }
                                },
                                onNotifyMessage = { msg ->
                                    coroutineScope.launch { snackbarHostState.showSnackbar(msg) }
                                }
                            )
                        } else {
                            LaunchedEffect(Unit) {
                                navController.popBackStack()
                            }
                        }
                    }

                    composable<MergeHistoryRoute> {
                        MergeHistoryScreen(
                            entries = historyEntries,
                            loadThumbnail = viewModel::loadThumbnail,
                            onPlayEntry = { entry ->
                                if (viewModel.isUriReadable(entry.outputUriString)) {
                                    navController.navigate(
                                        VideoPreviewRoute(
                                            uriString = entry.outputUriString,
                                            title = entry.outputFilename,
                                            subtitle = "${entry.resolutionLabel} • ${FormatUtils.formatDuration(entry.durationMs)} • ${FormatUtils.formatFileSize(entry.fileSizeBytes)}",
                                            allowShare = true
                                        )
                                    )
                                } else {
                                    coroutineScope.launch {
                                        snackbarHostState.showSnackbar("File missing on device. Use Recover Files or delete entry.")
                                    }
                                }
                            },
                            onBuildShareIntent = viewModel::buildShareIntent,
                            onBuildOpenFolderIntent = viewModel::buildOpenFolderIntent,
                            onDeleteEntry = viewModel::deleteHistoryEntry,
                            onClearHistory = viewModel::clearHistory,
                            onRecoverFiles = viewModel::recoverValidMergedFiles,
                            onNotifyMessage = { msg ->
                                coroutineScope.launch { snackbarHostState.showSnackbar(msg) }
                            }
                        )
                    }

                    composable<SettingsRoute> {
                        LaunchedEffect(Unit) {
                            viewModel.refreshCacheSize()
                        }
                        SettingsScreen(
                            userSettings = userSettings,
                            outputFolderDisplay = viewModel.getOutputFolderDisplayName(),
                            tempCacheSizeBytes = tempCacheSize,
                            onThemeSelected = viewModel::setThemePreference,
                            onDefaultResolutionSelected = viewModel::setDefaultResolution,
                            onDefaultFrameRateSelected = viewModel::setDefaultFrameRate,
                            onDefaultPreserveAudioChanged = viewModel::setDefaultPreserveAudio,
                            onDefaultNormalizeAudioChanged = viewModel::setDefaultNormalizeAudio,
                            onCustomFolderSelected = viewModel::setCustomOutputFolderUri,
                            onClearTempFiles = viewModel::clearTemporaryFiles
                        )
                    }
                }
            }
        }
    }
}

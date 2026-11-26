package com.example.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MergeType
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.R
import com.example.domain.model.FormatUtils
import com.example.domain.model.VideoClip
import com.example.ui.WorkspaceOverview
import com.example.ui.components.OutputFilenamePreviewCard
import com.example.ui.components.StudioMetricChip
import com.example.ui.components.TierBadge
import com.example.ui.components.VideoThumbnailBox
import com.example.ui.picker.PhotoPickerStatus
import com.example.ui.picker.VideoSelectionUiState
import com.example.ui.theme.StudioError

@Composable
fun SelectVideosScreen(
    overview: WorkspaceOverview,
    selectionUiState: VideoSelectionUiState,
    outputFolderDisplay: String,
    loadThumbnail: suspend (String, String?) -> Bitmap?,
    onPhotoPickerLaunched: () -> Unit,
    onPhotoPickerResult: (List<Uri>) -> Unit,
    onPhotoPickerLaunchFailed: (String) -> Unit,
    onDismissPickerError: () -> Unit,
    onClearStatusBanner: () -> Unit,
    onReorderClip: (Int, Int) -> Unit,
    onRemoveClip: (String) -> Unit,
    onClearAll: () -> Unit,
    onPreviewClip: (VideoClip) -> Unit,
    onProceedToMerge: () -> Unit,
    modifier: Modifier = Modifier
) {
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(selectionUiState.maxPickLimit)
    ) { uris ->
        onPhotoPickerResult(uris)
    }

    val safDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        onPhotoPickerResult(uris)
    }

    val haptic = LocalHapticFeedback.current
    var draggedClipId by remember { mutableStateOf<String?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var itemHeightPx by remember { mutableFloatStateOf(240f) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize()
        ) {
            // Top Action Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = {
                        onPhotoPickerLaunched()
                        runCatching {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                            )
                        }.onFailure { err ->
                            onPhotoPickerLaunchFailed(
                                err.localizedMessage ?: "Unable to launch system Photo Picker."
                            )
                        }
                    },
                    enabled = !selectionUiState.isImporting,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("add_gallery_videos_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Videos", maxLines = 1)
                }

                FilledTonalButton(
                    onClick = {
                        onPhotoPickerLaunched()
                        runCatching {
                            safDocumentLauncher.launch(arrayOf("video/*"))
                        }.onFailure { err ->
                            onPhotoPickerLaunchFailed(
                                err.localizedMessage ?: "Unable to open file browser."
                            )
                        }
                    },
                    enabled = !selectionUiState.isImporting,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("add_saf_videos_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Files", maxLines = 1)
                }

                if (overview.clips.isNotEmpty()) {
                    IconButton(
                        onClick = onClearAll,
                        modifier = Modifier.testTag("clear_queue_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = "Clear all selected videos",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // PhotoPicker Import / Error / Summary UI States
            when (val status = selectionUiState.pickerStatus) {
                is PhotoPickerStatus.Importing -> {
                    val progress = if (status.totalCount > 0) {
                        status.processedCount.toFloat() / status.totalCount.toFloat()
                    } else {
                        0f
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .testTag("picker_importing_banner")
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Importing videos (${status.processedCount}/${status.totalCount})" +
                                    (status.currentItemName?.let { ": $it" } ?: "..."),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                is PhotoPickerStatus.Error -> {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .testTag("picker_error_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = status.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onDismissPickerError) {
                                Text("Dismiss")
                            }
                        }
                    }
                }

                PhotoPickerStatus.PickerActive,
                PhotoPickerStatus.Idle -> Unit
            }

            selectionUiState.lastStatusBanner?.let { bannerText ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag("picker_status_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = bannerText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = onClearStatusBanner,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Dismiss status",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            if (overview.clips.isEmpty()) {
                // Empty State
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_empty_timeline),
                            contentDescription = "Empty video merge timeline",
                            modifier = Modifier
                                .fillMaxWidth(0.82f)
                                .height(180.dp)
                                .clip(RoundedCornerShape(20.dp)),
                            contentScale = ContentScale.Crop
                        )
                        Text(
                            text = "Select at least 2 videos",
                            style = MaterialTheme.typography.headlineSmall,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Drag and drop clips into your preferred order. The 1st clip automatically sets your output filename.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (overview.clips.size == 1) {
                        item {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Select at least 1 more video (minimum 2 required) to enable merging.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }

                    itemsIndexed(
                        items = overview.clips,
                        key = { _, clip -> clip.id }
                    ) { index, clip ->
                        val isDragging = draggedClipId == clip.id
                        ClipQueueCard(
                            clip = clip,
                            index = index,
                            totalCount = overview.clips.size,
                            isDragging = isDragging,
                            dragOffsetY = if (isDragging) dragOffsetY else 0f,
                            loadThumbnail = loadThumbnail,
                            onMeasuredHeight = { heightPx ->
                                if (heightPx > 0) itemHeightPx = heightPx.toFloat()
                            },
                            onDragStart = {
                                draggedClipId = clip.id
                                dragOffsetY = 0f
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            },
                            onDragDelta = { deltaY ->
                                dragOffsetY += deltaY
                                val currentIdx = overview.clips.indexOfFirst { it.id == clip.id }
                                if (currentIdx >= 0) {
                                    val threshold = itemHeightPx * 0.55f
                                    if (dragOffsetY > threshold && currentIdx < overview.clips.lastIndex) {
                                        onReorderClip(currentIdx, currentIdx + 1)
                                        dragOffsetY -= itemHeightPx
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    } else if (dragOffsetY < -threshold && currentIdx > 0) {
                                        onReorderClip(currentIdx, currentIdx - 1)
                                        dragOffsetY += itemHeightPx
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }
                            },
                            onDragEnd = {
                                draggedClipId = null
                                dragOffsetY = 0f
                            },
                            onMoveUp = {
                                if (index > 0) onReorderClip(index, index - 1)
                            },
                            onMoveDown = {
                                if (index < overview.clips.lastIndex) onReorderClip(index, index + 1)
                            },
                            onPreview = { onPreviewClip(clip) },
                            onRemove = { onRemoveClip(clip.id) }
                        )
                    }

                    item { Spacer(modifier = Modifier.height(8.dp)) }
                }
            }

            // Bottom Summary & Prominent Merge CTA
            if (overview.clips.isNotEmpty()) {
                Surface(
                    tonalElevation = 6.dp,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                StudioMetricChip(text = "${overview.clips.size} clips")
                                StudioMetricChip(text = FormatUtils.formatDuration(overview.totalDurationMs))
                                StudioMetricChip(text = "~${FormatUtils.formatFileSize(overview.estimatedSizeBytes)}")
                            }
                            TierBadge(tier = overview.recommendedTier)
                        }

                        overview.resolvedFilename?.let { resolved ->
                            OutputFilenamePreviewCard(
                                resolvedFilename = resolved.finalOutputFilename,
                                wasDeduplicated = resolved.wasDeduplicated,
                                folderDisplay = outputFolderDisplay
                            )
                        }

                        Button(
                            onClick = onProceedToMerge,
                            enabled = overview.clips.size >= 2 && overview.clips.all { it.isSupported },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("merge_videos_primary_button"),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary
                            )
                        ) {
                            Icon(Icons.Rounded.MergeType, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (overview.clips.size < 2) {
                                    "Select at least 2 Videos"
                                } else {
                                    "Merge Videos (${overview.clips.size})"
                                },
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClipQueueCard(
    clip: VideoClip,
    index: Int,
    totalCount: Int,
    isDragging: Boolean,
    dragOffsetY: Float,
    loadThumbnail: suspend (String, String?) -> Bitmap?,
    onMeasuredHeight: (Int) -> Unit,
    onDragStart: () -> Unit,
    onDragDelta: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onPreview: () -> Unit,
    onRemove: () -> Unit
) {
    val borderColor = when {
        !clip.isSupported -> StudioError
        isDragging -> MaterialTheme.colorScheme.primary
        index == 0 -> MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
        else -> MaterialTheme.colorScheme.outlineVariant
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .zIndex(if (isDragging) 10f else 0f)
            .graphicsLayer {
                translationY = dragOffsetY
                scaleX = if (isDragging) 1.02f else 1f
                scaleY = if (isDragging) 1.02f else 1f
            }
            .onSizeChanged { onMeasuredHeight(it.height) }
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .testTag("clip_item_card_$index"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isDragging) {
                MaterialTheme.colorScheme.surfaceContainerHighest
            } else {
                MaterialTheme.colorScheme.surfaceContainer
            }
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Drag Handle
                Box(
                    modifier = Modifier
                        .size(width = 36.dp, height = 64.dp)
                        .pointerInput(clip.id) {
                            detectDragGestures(
                                onDragStart = { onDragStart() },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    onDragDelta(dragAmount.y)
                                },
                                onDragEnd = { onDragEnd() },
                                onDragCancel = { onDragEnd() }
                            )
                        }
                        .testTag("clip_drag_handle_$index"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DragIndicator,
                        contentDescription = "Drag to reorder clip ${index + 1}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Thumbnail (tappable to preview)
                Box(
                    modifier = Modifier
                        .size(width = 92.dp, height = 64.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onPreview() }
                        .testTag("clip_preview_button_$index")
                ) {
                    VideoThumbnailBox(
                        uriString = clip.uriString,
                        durationMs = clip.durationMs,
                        loadThumbnail = loadThumbnail,
                        modifier = Modifier.fillMaxSize()
                    )
                    Icon(
                        imageVector = Icons.Rounded.PlayCircleOutline,
                        contentDescription = "Preview clip",
                        tint = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.88f),
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(26.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            color = if (index == 0) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            },
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = if (index == 0) "#1 • OUTPUT NAME" else "#${index + 1}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (index == 0) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Text(
                        text = clip.originalFilename,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        StudioMetricChip(text = clip.resolutionLabel)
                        StudioMetricChip(text = clip.fpsLabel)
                        StudioMetricChip(text = FormatUtils.formatFileSize(clip.fileSizeBytes))
                        StudioMetricChip(text = clip.formatLabel)
                    }
                }

                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.testTag("clip_remove_button_$index")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Remove ${clip.originalFilename}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (!clip.isSupported && clip.incompatibilityReason != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = clip.incompatibilityReason,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            // Accessible reorder row
            if (totalCount > 1) {
                HorizontalDivider(
                    modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Hold drag handle or use arrows to reorder",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row {
                        TextButton(
                            onClick = onMoveUp,
                            enabled = index > 0,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            modifier = Modifier.testTag("clip_move_up_$index")
                        ) {
                            Icon(
                                Icons.Rounded.ArrowUpward,
                                contentDescription = "Move clip up",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        TextButton(
                            onClick = onMoveDown,
                            enabled = index < totalCount - 1,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            modifier = Modifier.testTag("clip_move_down_$index")
                        ) {
                            Icon(
                                Icons.Rounded.ArrowDownward,
                                contentDescription = "Move clip down",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

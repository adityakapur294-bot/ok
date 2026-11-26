package com.example.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.domain.model.FormatUtils
import com.example.domain.model.MergeCompletedInfo
import com.example.ui.components.StudioMetricChip
import com.example.ui.components.TierBadge
import com.example.ui.components.VideoThumbnailBox
import com.example.ui.theme.StudioEmerald

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MergeCompletedScreen(
    completedInfo: MergeCompletedInfo,
    loadThumbnail: suspend (String, String?) -> Bitmap?,
    onPlayVideo: (MergeCompletedInfo) -> Unit,
    onBuildShareIntent: (String, String) -> Intent,
    onBuildOpenFolderIntent: () -> Intent,
    onDoneHome: () -> Unit,
    onNotifyMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    Scaffold(modifier = modifier.fillMaxSize()) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Spacer(modifier = Modifier.height(8.dp))

                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Merge completed",
                    tint = StudioEmerald,
                    modifier = Modifier.size(60.dp)
                )

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Merge Complete",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = "Saved to ${completedInfo.outputFolderDisplay}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        VideoThumbnailBox(
                            uriString = completedInfo.outputUriString,
                            durationMs = completedInfo.durationMs,
                            loadThumbnail = loadThumbnail,
                            cachedThumbPath = completedInfo.thumbnailPath,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(190.dp)
                        )

                        Text(
                            text = completedInfo.outputFilename,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            modifier = Modifier.testTag("completed_output_filename")
                        )

                        TierBadge(tier = completedInfo.mergeTier)

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            StudioMetricChip(text = "${completedInfo.width}×${completedInfo.height}")
                            StudioMetricChip(text = FormatUtils.formatDuration(completedInfo.durationMs))
                            StudioMetricChip(text = FormatUtils.formatFileSize(completedInfo.fileSizeBytes))
                            StudioMetricChip(text = "${completedInfo.clipCount} clips merged")
                            StudioMetricChip(
                                text = "Rendered in ${FormatUtils.formatDuration(completedInfo.processingTimeMs)}"
                            )
                        }
                    }
                }

                Button(
                    onClick = { onPlayVideo(completedInfo) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("completed_play_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Play Merged Video")
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            context.startActivity(
                                onBuildShareIntent(
                                    completedInfo.outputUriString,
                                    completedInfo.outputFilename
                                )
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("completed_share_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share")
                    }

                    FilledTonalButton(
                        onClick = {
                            val opened = runCatching {
                                context.startActivity(onBuildOpenFolderIntent())
                                true
                            }.getOrDefault(false)
                            if (!opened) {
                                onNotifyMessage("Saved in ${completedInfo.outputFolderDisplay}")
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("completed_open_folder_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Open Folder")
                    }
                }

                OutlinedButton(
                    onClick = onDoneHome,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("completed_done_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Home, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Back to Studio")
                }
            }
        }
    }
}

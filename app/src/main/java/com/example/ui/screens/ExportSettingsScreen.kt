package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MergeType
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.domain.model.FormatUtils
import com.example.domain.model.FrameRatePreset
import com.example.domain.model.ResolutionPreset
import com.example.ui.WorkspaceOverview
import com.example.ui.components.StudioMetricChip
import com.example.ui.components.TierBadge
import com.example.ui.components.tierAccentColor
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioError

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ExportSettingsScreen(
    overview: WorkspaceOverview,
    outputFolderDisplay: String,
    onFilenameChanged: (String) -> Unit,
    onResetFilename: () -> Unit,
    onResolutionSelected: (ResolutionPreset) -> Unit,
    onCustomDimensionsChanged: (Int, Int) -> Unit,
    onFrameRateSelected: (FrameRatePreset) -> Unit,
    onPreserveAudioChanged: (Boolean) -> Unit,
    onNormalizeAudioChanged: (Boolean) -> Unit,
    onStartMerge: () -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val settings = overview.exportSettings
    val firstClipName = overview.clips.firstOrNull()?.originalFilename ?: "Video.mp4"
    val resolvedInfo = overview.resolvedFilename

    var widthText by remember(settings.customWidth) { mutableStateOf(settings.customWidth.toString()) }
    var heightText by remember(settings.customHeight) { mutableStateOf(settings.customHeight.toString()) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        // Proceed with merge regardless of notification permission so merge never blocks
        onStartMerge()
    }

    fun triggerMergeWithNotificationCheck() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        onStartMerge()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("Export Settings") },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("export_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // 1. Output Filename Card (Mandatory first-clip rule)
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
                                RoundedCornerShape(18.dp)
                            ),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Output Filename",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                if (settings.hasUserEditedFilename) {
                                    TextButton(
                                        onClick = onResetFilename,
                                        modifier = Modifier.testTag("reset_filename_button")
                                    ) {
                                        Icon(
                                            Icons.Rounded.RestartAlt,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Use 1st Clip Name")
                                    }
                                }
                            }

                            Text(
                                text = "Derived automatically from 1st selected video: \"$firstClipName\"",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            OutlinedTextField(
                                value = settings.customFilenameInput,
                                onValueChange = onFilenameChanged,
                                label = { Text("Filename (saved as .mp4)") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("output_filename_input"),
                                shape = RoundedCornerShape(12.dp)
                            )

                            if (resolvedInfo != null) {
                                Surface(
                                    color = if (resolvedInfo.wasDeduplicated) {
                                        StudioAmber.copy(alpha = 0.14f)
                                    } else {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (resolvedInfo.wasDeduplicated) {
                                                Icons.Rounded.WarningAmber
                                            } else {
                                                Icons.Rounded.Folder
                                            },
                                            contentDescription = null,
                                            tint = if (resolvedInfo.wasDeduplicated) {
                                                StudioAmber
                                            } else {
                                                MaterialTheme.colorScheme.primary
                                            },
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Column {
                                            Text(
                                                text = "Final Export Name: ${resolvedInfo.finalOutputFilename}",
                                                style = MaterialTheme.typography.labelLarge.copy(
                                                    fontWeight = FontWeight.Bold
                                                ),
                                                modifier = Modifier.testTag("final_resolved_filename_text")
                                            )
                                            Text(
                                                text = if (resolvedInfo.wasDeduplicated) {
                                                    "File already exists in $outputFolderDisplay — suffix added to prevent overwrite."
                                                } else {
                                                    "Folder: $outputFolderDisplay"
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 2. Resolution Quality Card
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("Resolution & Quality", style = MaterialTheme.typography.titleMedium)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                ResolutionPreset.entries.forEach { preset ->
                                    FilterChip(
                                        selected = settings.resolutionPreset == preset,
                                        onClick = { onResolutionSelected(preset) },
                                        label = { Text(preset.shortLabel) },
                                        modifier = Modifier.testTag("res_chip_${preset.name}")
                                    )
                                }
                            }

                            if (settings.resolutionPreset == ResolutionPreset.CUSTOM) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    OutlinedTextField(
                                        value = widthText,
                                        onValueChange = { raw ->
                                            widthText = raw.filter { it.isDigit() }
                                            widthText.toIntOrNull()?.let { w ->
                                                onCustomDimensionsChanged(w, settings.customHeight)
                                            }
                                        },
                                        label = { Text("Width (px)") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        singleLine = true,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("custom_width_input")
                                    )
                                    OutlinedTextField(
                                        value = heightText,
                                        onValueChange = { raw ->
                                            heightText = raw.filter { it.isDigit() }
                                            heightText.toIntOrNull()?.let { h ->
                                                onCustomDimensionsChanged(settings.customWidth, h)
                                            }
                                        },
                                        label = { Text("Height (px)") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        singleLine = true,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("custom_height_input")
                                    )
                                }
                            }
                        }
                    }
                }

                // 3. Frame Rate Card
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("Frame Rate", style = MaterialTheme.typography.titleMedium)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FrameRatePreset.entries.forEach { preset ->
                                    FilterChip(
                                        selected = settings.frameRatePreset == preset,
                                        onClick = { onFrameRateSelected(preset) },
                                        label = { Text(preset.label) },
                                        modifier = Modifier.testTag("fps_chip_${preset.name}")
                                    )
                                }
                            }
                        }
                    }
                }

                // 4. Audio Processing Card
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.AudioFile,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text("Audio Options", style = MaterialTheme.typography.titleMedium)
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Preserve Audio Tracks", style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        "Keep original synchronized soundtracks across clips",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = settings.preserveAudio,
                                    onCheckedChange = onPreserveAudioChanged,
                                    modifier = Modifier.testTag("preserve_audio_switch")
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Audio Normalization", style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        "Balance quiet & loud clips smoothly (uses Tier 3 processing)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = settings.normalizeAudio,
                                    enabled = settings.preserveAudio,
                                    onCheckedChange = onNormalizeAudioChanged,
                                    modifier = Modifier.testTag("normalize_audio_switch")
                                )
                            }
                        }
                    }
                }

                // 5. Merge Tier & Storage Summary Card
                item {
                    val tier = overview.recommendedTier
                    val tierAccent = tierAccentColor(tier)
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                1.dp,
                                tierAccent.copy(alpha = 0.45f),
                                RoundedCornerShape(18.dp)
                            ),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Merge Engine Mode", style = MaterialTheme.typography.titleMedium)
                                TierBadge(tier = tier)
                            }
                            Text(
                                text = tier.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                StudioMetricChip(
                                    text = "Est. Output: ${FormatUtils.formatFileSize(overview.estimatedSizeBytes)}"
                                )
                                StudioMetricChip(
                                    text = "Free: ${FormatUtils.formatFileSize(overview.storageStatus.availableBytes)}",
                                    accentColor = if (overview.storageStatus.hasEnoughSpace) null else StudioError
                                )
                            }
                            if (!overview.storageStatus.hasEnoughSpace) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.SdStorage,
                                        contentDescription = null,
                                        tint = StudioError,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Low device storage! Free up space before merging.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = StudioError
                                    )
                                }
                            }
                        }
                    }
                }

                // 6. Start Merge Button
                item {
                    Button(
                        onClick = { triggerMergeWithNotificationCheck() },
                        enabled = overview.canMerge,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("start_merge_button"),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary
                        )
                    ) {
                        Icon(Icons.Rounded.MergeType, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Start Merge",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }
}

package com.coowatch.push.mobile.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.coowatch.push.core.model.AiPushJob
import com.coowatch.push.core.model.AiPushJobStatus
import com.coowatch.push.core.model.AiThemePreset
import com.coowatch.push.mobile.ui.MainUiState
import com.coowatch.push.mobile.ui.PushPhase
import com.coowatch.push.mobile.ui.components.LivePushPhaseBanner
import com.coowatch.push.mobile.ui.components.PrimaryActionButton
import com.coowatch.push.mobile.ui.components.PulsingDot
import com.coowatch.push.mobile.ui.components.SectionHeader
import com.coowatch.push.mobile.ui.components.WatchFacePreviewFrame
import com.coowatch.push.mobile.ui.theme.CoowatchThemeTokens
import com.coowatch.push.mobile.ui.theme.dialThemeSwatchFor

private val AiStudioSteps = listOf(
    "Generating",
    "Compiling WFF",
    "Validating",
    "Ready",
    "Pushing",
)

@Composable
fun AiStudioScreen(
    uiState: MainUiState,
    onPromptChange: (String) -> Unit,
    onThemeSelect: (AiThemePreset) -> Unit,
    onToggleComplications: (Boolean) -> Unit,
    onGenerate: () -> Unit,
    onCancelJob: () -> Unit,
    onRetryPoll: () -> Unit,
    onRefreshJobs: () -> Unit,
    onPushJobToWatch: (AiPushJob) -> Unit,
    onSaveJobToFavorites: (AiPushJob) -> Unit,
    modifier: Modifier = Modifier,
) {
    val extended = CoowatchThemeTokens.extendedColors
    val quota = uiState.aiQuota
    val currentJob = uiState.aiCurrentJob
    val hasQuotaLimit = quota.limit > 0
    val quotaExhausted = hasQuotaLimit && quota.remaining <= 0

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Header + Quota badge
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "AI Studio",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = "Prompt to Wear OS 6 WFF dial in ~10s",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (quotaExhausted) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    },
                    border = BorderStroke(
                        0.5.dp,
                        if (quotaExhausted) {
                            MaterialTheme.colorScheme.error.copy(alpha = 0.4f)
                        } else {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                        },
                    ),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = if (quotaExhausted) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = if (hasQuotaLimit) {
                                "${quota.remaining} / ${quota.limit} left"
                            } else {
                                "Quota unavailable"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (quotaExhausted) {
                                MaterialTheme.colorScheme.onErrorContainer
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            },
                        )
                    }
                }
            }
        }

        // Prompt & Theme Composer Card
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, extended.hairline),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    OutlinedTextField(
                        value = uiState.aiPrompt,
                        onValueChange = onPromptChange,
                        label = { Text("Describe your watch face") },
                        placeholder = {
                            Text("e.g., Minimal brushed titanium dial with subtle ocean contour lines")
                        },
                        minLines = 3,
                        maxLines = 4,
                        enabled = !uiState.aiGenerating,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    // Theme presets (tide, dusk, jade, ember, ink)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Theme Palette",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(AiThemePreset.entries) { preset ->
                                val swatch = dialThemeSwatchFor(preset.apiValue)
                                val selected = preset == uiState.aiTheme
                                Surface(
                                    modifier = Modifier.clickable(enabled = !uiState.aiGenerating) {
                                        onThemeSelect(preset)
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                    border = BorderStroke(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) swatch.primary else extended.hairline,
                                    ),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(16.dp)
                                                .clip(CircleShape)
                                                .background(swatch.primary),
                                        )
                                        Text(
                                            text = preset.displayName,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Complications toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Include health & battery arcs",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Adds WFF v2 metric slots around the outer bezel",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = uiState.aiIncludeComplications,
                            onCheckedChange = onToggleComplications,
                            enabled = !uiState.aiGenerating,
                        )
                    }

                    if (!uiState.aiError.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ErrorOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = uiState.aiError,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        PrimaryActionButton(
                            text = if (uiState.aiGenerating) "Building Watch Face..." else "Generate Watch Face",
                            onClick = onGenerate,
                            enabled = !uiState.aiGenerating && !quotaExhausted,
                            loading = uiState.aiGenerating,
                            leadingIcon = Icons.Rounded.AutoAwesome,
                            modifier = Modifier.weight(1f),
                        )
                        if (uiState.aiGenerating) {
                            OutlinedButton(
                                onClick = onCancelJob,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.height(50.dp),
                            ) {
                                Text("Cancel")
                            }
                        }
                    }
                }
            }
        }

        // Active / Latest Job Stepped Progress & Preview Card
        if (currentJob != null) {
            item {
                AiJobProgressCard(
                    job = currentJob,
                    pushPhase = uiState.pushPhase,
                    isPushBusy = uiState.isPushBusy,
                    isSaved = uiState.isFavoriteAiJob(currentJob.id),
                    onRetryPoll = onRetryPoll,
                    onPushToWatch = { onPushJobToWatch(currentJob) },
                    onSaveToFavorites = { onSaveJobToFavorites(currentJob) },
                )
            }
        }

        // Live Push Phase Banner
        if (uiState.pushPhase != PushPhase.IDLE) {
            item {
                LivePushPhaseBanner(
                    phase = uiState.pushPhase,
                    targetName = uiState.pushTargetName,
                    errorMessage = uiState.pushError,
                )
            }
        }

        // Recent AI Generations
        if (uiState.aiRecentJobs.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Recent Creations",
                    subtitle = "${uiState.aiRecentJobs.size} job${if (uiState.aiRecentJobs.size == 1) "" else "s"}",
                    trailing = {
                        IconButton(onClick = onRefreshJobs) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Refresh AI jobs",
                            )
                        }
                    },
                )
            }
            items(uiState.aiRecentJobs, key = { it.id }) { job ->
                RecentAiJobRow(
                    job = job,
                    isSaved = uiState.isFavoriteAiJob(job.id),
                    isPushBusy = uiState.isPushBusy,
                    onPush = { onPushJobToWatch(job) },
                    onSave = { onSaveJobToFavorites(job) },
                )
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

@Composable
private fun AiJobProgressCard(
    job: AiPushJob,
    pushPhase: PushPhase,
    isPushBusy: Boolean,
    isSaved: Boolean,
    onRetryPoll: () -> Unit,
    onPushToWatch: () -> Unit,
    onSaveToFavorites: () -> Unit,
) {
    val extended = CoowatchThemeTokens.extendedColors
    val status = job.parsedStatus()
    val activeStepIndex = when {
        pushPhase.isBusy || pushPhase == PushPhase.INSTALLED -> 4
        status == AiPushJobStatus.READY -> 3
        status == AiPushJobStatus.VALIDATING -> 2
        status == AiPushJobStatus.COMPILING -> 1
        else -> 0
    }
    val overallProgress = when {
        pushPhase == PushPhase.INSTALLED -> 1f
        pushPhase.isBusy -> 0.92f
        status == AiPushJobStatus.READY -> 0.8f
        status == AiPushJobStatus.FAILED -> 0f
        else -> (job.progress.takeIf { it > 0 } ?: status.progressHint).coerceIn(0, 100) / 100f
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            1.dp,
            when {
                status == AiPushJobStatus.FAILED -> MaterialTheme.colorScheme.error.copy(alpha = 0.4f)
                status == AiPushJobStatus.READY -> extended.watchConnected.copy(alpha = 0.45f)
                else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
            },
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (!status.isTerminal || pushPhase.isBusy) {
                        PulsingDot(color = MaterialTheme.colorScheme.primary)
                    } else if (status == AiPushJobStatus.READY) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = extended.watchConnected,
                            modifier = Modifier.size(18.dp),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Text(
                        text = when {
                            pushPhase == PushPhase.INSTALLED -> "Pushed to Watch"
                            pushPhase.isBusy -> "Pushing to Watch..."
                            status == AiPushJobStatus.READY -> "Ready to Push"
                            status == AiPushJobStatus.FAILED -> "Generation Failed"
                            else -> AiStudioSteps[activeStepIndex] + "..."
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(
                    text = "${(overallProgress * 100).toInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            // Stepped progress bar
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LinearProgressIndicator(
                    progress = { overallProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = if (status == AiPushJobStatus.FAILED) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    AiStudioSteps.forEachIndexed { idx, step ->
                        val reached = status != AiPushJobStatus.FAILED && idx <= activeStepIndex
                        Text(
                            text = step.replace(" WFF", ""),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (reached) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                            },
                            maxLines = 1,
                        )
                    }
                }
            }

            // Preview Frame
            WatchFacePreviewFrame(
                title = job.prompt.ifBlank { job.theme },
                previewUrl = job.previewUrl,
                ambientPreviewUrl = job.ambientPreviewUrl,
                themeId = job.theme,
                style = job.style ?: "digital",
                showCrown = true,
                bezelWidth = 6.dp,
                modifier = Modifier.size(180.dp),
            )

            if (job.prompt.isNotBlank()) {
                Text(
                    text = "\"${job.prompt}\"",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (status == AiPushJobStatus.FAILED) {
                Text(
                    text = job.error ?: "The cloud compiler couldn't finish this watch face.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                TextButton(onClick = onRetryPoll) {
                    Text("Check status again")
                }
            } else if (status == AiPushJobStatus.READY) {
                HorizontalDivider(color = extended.hairline)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PrimaryActionButton(
                        text = if (isPushBusy) "Pushing..." else "Push to Watch",
                        onClick = onPushToWatch,
                        enabled = !isPushBusy,
                        loading = isPushBusy,
                        leadingIcon = Icons.Rounded.Watch,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedButton(
                        onClick = onSaveToFavorites,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.height(50.dp),
                    ) {
                        Icon(
                            imageVector = if (isSaved) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = "Save to Favorites",
                            tint = if (isSaved) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentAiJobRow(
    job: AiPushJob,
    isSaved: Boolean,
    isPushBusy: Boolean,
    onPush: () -> Unit,
    onSave: () -> Unit,
) {
    val extended = CoowatchThemeTokens.extendedColors
    val isReady = job.isReady()

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, extended.hairline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            WatchFacePreviewFrame(
                title = job.theme,
                previewUrl = job.previewUrl,
                themeId = job.theme,
                style = job.style ?: "digital",
                showCrown = false,
                bezelWidth = 3.dp,
                modifier = Modifier.size(52.dp),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = job.prompt.ifBlank { "AI Custom (${job.theme})" },
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${job.theme.replaceFirstChar { it.uppercase() }} • ${job.parsedStatus().apiValue.replaceFirstChar { it.uppercase() }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isReady) extended.watchConnected else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (isReady) {
                IconButton(onClick = onSave) {
                    Icon(
                        imageVector = if (isSaved) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = "Save to Favorites",
                        tint = if (isSaved) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(
                    onClick = onPush,
                    enabled = !isPushBusy,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Watch,
                        contentDescription = "Push to Watch",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

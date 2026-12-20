package com.coowatch.push.wear.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.CircularProgressIndicator
import androidx.wear.compose.material.CompactChip
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import androidx.wear.compose.material.Vignette
import androidx.wear.compose.material.VignettePosition
import com.coowatch.push.core.protocol.PushStatusState
import com.coowatch.push.wear.R
import com.coowatch.push.wear.push.WearPushUiState

@Composable
fun WearPushScreen(
    state: WearPushUiState,
    onRefresh: () -> Unit,
    onSetActive: (String) -> Unit,
    onRemoveSlot: (String) -> Unit,
    onRequestPushPermission: () -> Unit,
    onRequestSetActivePermission: () -> Unit,
) {
    val listState = rememberScalingLazyListState()

    Scaffold(
        timeText = { TimeText() },
        vignette = { Vignette(vignettePosition = VignettePosition.TopAndBottom) },
        positionIndicator = { PositionIndicator(scalingLazyListState = listState) },
        modifier = Modifier
            .fillMaxSize()
            .background(CoowatchWearColors.Background),
    ) {
        ScalingLazyColumn(
            state = listState,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                SlotUsagePill(
                    used = state.slotUsed,
                    limit = state.slotLimit,
                    isActive = state.isActiveWatchFace,
                )
            }

            if (!state.isSupported) {
                item {
                    InfoBanner(
                        title = stringResource(R.string.status_unsupported),
                        body = state.errorMessage ?: "Requires Wear OS 6 (API 36).",
                        accent = CoowatchWearColors.Error,
                    )
                }
            } else if (!state.hasPushPermission) {
                item {
                    InfoBanner(
                        title = "Permission needed",
                        body = stringResource(R.string.permission_required_note),
                        accent = CoowatchWearColors.Warning,
                    )
                }
                item {
                    Chip(
                        onClick = onRequestPushPermission,
                        label = {
                            Text(
                                text = stringResource(R.string.action_grant_permission),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        colors = ChipDefaults.primaryChipColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else {
                item {
                    ActiveSlotCard(state = state)
                }

                if (state.isBusy || state.pushStatus.isInProgress) {
                    item {
                        PushProgressBanner(
                            status = state.pushStatus,
                            message = state.statusMessage,
                        )
                    }
                } else if (!state.errorMessage.isNullOrBlank()) {
                    item {
                        InfoBanner(
                            title = state.errorCode ?: "Push Error",
                            body = state.errorMessage,
                            accent = CoowatchWearColors.Error,
                        )
                    }
                } else if (!state.statusMessage.isNullOrBlank()) {
                    item {
                        Text(
                            text = state.statusMessage,
                            color = CoowatchWearColors.Secondary,
                            style = MaterialTheme.typography.caption2,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp),
                        )
                    }
                }

                val slotId = state.activeSlotId
                if (slotId != null && !state.isActiveWatchFace) {
                    item {
                        if (state.hasSetActivePermission) {
                            Chip(
                                onClick = { onSetActive(slotId) },
                                enabled = !state.isBusy,
                                label = {
                                    Text(
                                        text = stringResource(R.string.action_set_active),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                colors = ChipDefaults.primaryChipColors(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            Chip(
                                onClick = onRequestSetActivePermission,
                                enabled = !state.isBusy,
                                label = {
                                    Text(
                                        text = stringResource(R.string.action_grant_active_permission),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                colors = ChipDefaults.secondaryChipColors(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                item {
                    CompactChip(
                        onClick = onRefresh,
                        enabled = !state.isBusy,
                        label = { Text(text = stringResource(R.string.action_refresh)) },
                        colors = ChipDefaults.secondaryChipColors(),
                    )
                }

                if (slotId != null) {
                    item {
                        CompactChip(
                            onClick = { onRemoveSlot(slotId) },
                            enabled = !state.isBusy,
                            label = {
                                Text(
                                    text = stringResource(R.string.action_remove),
                                    color = CoowatchWearColors.Error,
                                )
                            },
                            colors = ChipDefaults.secondaryChipColors(
                                backgroundColor = CoowatchWearColors.SurfaceElevated,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SlotUsagePill(
    used: Int,
    limit: Int,
    isActive: Boolean,
) {
    val dotColor = when {
        used == 0 -> CoowatchWearColors.OnSurfaceMuted
        isActive -> CoowatchWearColors.Secondary
        else -> CoowatchWearColors.Primary
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(CoowatchWearColors.SurfaceElevated)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = stringResource(R.string.slot_usage_format, used, limit),
            color = CoowatchWearColors.OnSurface,
            style = MaterialTheme.typography.caption2.copy(fontWeight = FontWeight.Medium),
        )
    }
}

@Composable
private fun ActiveSlotCard(state: WearPushUiState) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(CoowatchWearColors.Surface)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        if (state.slotUsed == 0 || state.activeSlotId == null) {
            Text(
                text = stringResource(R.string.slot_empty_title),
                color = CoowatchWearColors.OnBackground,
                style = MaterialTheme.typography.title3.copy(fontSize = 14.sp),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.slot_empty_subtitle),
                color = CoowatchWearColors.OnSurfaceMuted,
                style = MaterialTheme.typography.caption2,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            val statusLabel = if (state.isActiveWatchFace) {
                stringResource(R.string.status_active)
            } else {
                stringResource(R.string.status_inactive)
            }
            val statusColor = if (state.isActiveWatchFace) {
                CoowatchWearColors.Secondary
            } else {
                CoowatchWearColors.Primary
            }
            Text(
                text = statusLabel.uppercase(),
                color = statusColor,
                style = MaterialTheme.typography.caption3.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                ),
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = state.activeDisplayName
                    ?: state.activePackageName
                    ?: stringResource(R.string.app_name),
                color = CoowatchWearColors.OnBackground,
                style = MaterialTheme.typography.title3.copy(fontSize = 15.sp),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (state.activeVersionCode != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "v${state.activeVersionCode}",
                    color = CoowatchWearColors.OnSurfaceMuted,
                    style = MaterialTheme.typography.caption2,
                    maxLines = 1,
                )
            }
            if (!state.activePackageName.isNullOrBlank()) {
                Text(
                    text = state.activePackageName.substringAfterLast('.'),
                    color = CoowatchWearColors.OnSurfaceMuted,
                    style = MaterialTheme.typography.caption3,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PushProgressBanner(
    status: PushStatusState,
    message: String?,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CoowatchWearColors.SurfaceElevated)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        CircularProgressIndicator(
            indicatorColor = CoowatchWearColors.Primary,
            trackColor = CoowatchWearColors.Surface,
            strokeWidth = 2.dp,
            modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = message ?: status.name.lowercase().replaceFirstChar { it.uppercase() },
            color = CoowatchWearColors.OnSurface,
            style = MaterialTheme.typography.caption2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun InfoBanner(
    title: String,
    body: String,
    accent: Color,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CoowatchWearColors.Surface)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(
            text = title,
            color = accent,
            style = MaterialTheme.typography.caption2.copy(fontWeight = FontWeight.Bold),
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = body,
            color = CoowatchWearColors.OnSurfaceMuted,
            style = MaterialTheme.typography.caption3,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

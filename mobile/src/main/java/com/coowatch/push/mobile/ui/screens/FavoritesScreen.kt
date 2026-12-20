package com.coowatch.push.mobile.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.coowatch.push.mobile.data.FavoriteSource
import com.coowatch.push.mobile.data.FavoriteWatchFace
import com.coowatch.push.mobile.ui.MainUiState
import com.coowatch.push.mobile.ui.PushPhase
import com.coowatch.push.mobile.ui.components.EmptyStateView
import com.coowatch.push.mobile.ui.components.LivePushPhaseBanner
import com.coowatch.push.mobile.ui.components.SectionHeader
import com.coowatch.push.mobile.ui.components.WatchConnectionPill
import com.coowatch.push.mobile.ui.components.WatchFacePreviewFrame
import com.coowatch.push.mobile.ui.theme.CoowatchThemeTokens

@Composable
fun FavoritesScreen(
    uiState: MainUiState,
    onSwitchAndOverwrite: (FavoriteWatchFace) -> Unit,
    onRemoveFavorite: (String) -> Unit,
    onReorderFavorite: (Int, Int) -> Unit,
    onRefreshWatch: () -> Unit,
    onBrowseCatalog: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extended = CoowatchThemeTokens.extendedColors
    val slots = uiState.slotsState
    val slotUsed = slots.slotUsed.coerceAtLeast(if (uiState.activeFavorite != null) 1 else 0)
    val slotLimit = slots.slotLimit.coerceAtLeast(1)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "My Watch Faces",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = "1-Slot quick switch collection",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                WatchConnectionPill(
                    connected = uiState.connectedWatch.isConnected,
                    watchName = uiState.connectedWatch.displayName,
                    onClick = onRefreshWatch,
                )
            }
        }

        // Active Slot Hero Card
        item {
            ActiveSlotCard(
                watchName = uiState.connectedWatch.displayName ?: "Wear OS 6 Watch",
                isConnected = uiState.connectedWatch.isConnected,
                slotUsed = slotUsed,
                slotLimit = slotLimit,
                activeDisplayName = slots.activeDisplayName ?: uiState.activeFavorite?.displayName,
                activePackageName = slots.activePackageName ?: uiState.activeFavorite?.packageName,
                activeVersionCode = slots.activeVersionCode ?: uiState.activeFavorite?.versionCode,
                activePreviewUrl = uiState.activeFavorite?.previewUrl,
                isActiveOnWatch = slots.isActiveWatchFace || uiState.activeFavorite != null,
            )
        }

        // Live push status banner
        if (uiState.pushPhase != PushPhase.IDLE) {
            item {
                LivePushPhaseBanner(
                    phase = uiState.pushPhase,
                    targetName = uiState.pushTargetName,
                    errorMessage = uiState.pushError,
                )
            }
        }

        // 1-Slot Limit Explanation Banner
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = extended.warningContainer.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, extended.warning.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = extended.warning,
                        modifier = Modifier
                            .size(19.dp)
                            .padding(top = 1.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "About the 1-Slot Watch Face Push limit",
                            style = MaterialTheme.typography.titleSmall,
                            color = extended.warning,
                        )
                        Text(
                            text = "Wear OS 6 permits 1 pushed watch face slot per companion app ($slotUsed/$slotLimit used). Save unlimited favorites here and tap \"Switch & Overwrite\" to swap anytime.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
                        )
                    }
                }
            }
        }

        // Saved Collection Section Header
        item {
            SectionHeader(
                title = "Saved Collection",
                subtitle = "${uiState.favorites.size} saved watch face${if (uiState.favorites.size == 1) "" else "s"}",
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        if (uiState.favorites.isEmpty()) {
            item {
                EmptyStateView(
                    title = "No favorites saved yet",
                    description = "Tap the heart icon on any catalog watch face or save an AI Studio creation to switch in one tap.",
                    icon = Icons.Outlined.FavoriteBorder,
                    actionLabel = "Browse Catalog",
                    onAction = onBrowseCatalog,
                )
            }
        } else {
            itemsIndexed(
                items = uiState.favorites,
                key = { _, fav -> fav.id },
            ) { index, favorite ->
                FavoriteWatchFaceRow(
                    favorite = favorite,
                    isActive = favorite.isActiveOnWatch ||
                        (!favorite.packageName.isNullOrBlank() && favorite.packageName == slots.activePackageName),
                    isPushBusy = uiState.isPushBusy,
                    canMoveUp = index > 0,
                    canMoveDown = index < uiState.favorites.lastIndex,
                    onMoveUp = { onReorderFavorite(index, index - 1) },
                    onMoveDown = { onReorderFavorite(index, index + 1) },
                    onSwitchAndOverwrite = { onSwitchAndOverwrite(favorite) },
                    onRemove = { onRemoveFavorite(favorite.id) },
                )
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

@Composable
private fun ActiveSlotCard(
    watchName: String,
    isConnected: Boolean,
    slotUsed: Int,
    slotLimit: Int,
    activeDisplayName: String?,
    activePackageName: String?,
    activeVersionCode: Int?,
    activePreviewUrl: String?,
    isActiveOnWatch: Boolean,
) {
    val extended = CoowatchThemeTokens.extendedColors
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            width = 1.dp,
            color = if (isActiveOnWatch) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            } else {
                extended.hairline
            },
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            WatchFacePreviewFrame(
                title = activeDisplayName ?: "Empty",
                previewUrl = activePreviewUrl,
                themeId = if (activeDisplayName != null) "ink" else "tide",
                style = if (activeDisplayName != null) "analog" else "minimal",
                showCrown = true,
                bezelWidth = 4.dp,
                modifier = Modifier.size(84.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            text = "SLOT $slotUsed / $slotLimit",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                    if (isActiveOnWatch) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = extended.watchConnected,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = "Installed",
                                style = MaterialTheme.typography.labelSmall,
                                color = extended.watchConnected,
                            )
                        }
                    }
                }

                Text(
                    text = activeDisplayName ?: "No watch face pushed yet",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                Text(
                    text = buildString {
                        append(if (isConnected) watchName else "Watch offline")
                        if (activeVersionCode != null) append(" • v$activeVersionCode")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                if (!activePackageName.isNullOrBlank()) {
                    Text(
                        text = activePackageName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun FavoriteWatchFaceRow(
    favorite: FavoriteWatchFace,
    isActive: Boolean,
    isPushBusy: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onSwitchAndOverwrite: () -> Unit,
    onRemove: () -> Unit,
) {
    val extended = CoowatchThemeTokens.extendedColors
    val isAi = favorite.source == FavoriteSource.AI_CUSTOM

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = 1.dp,
            color = if (isActive) extended.watchConnected.copy(alpha = 0.45f) else extended.hairline,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                WatchFacePreviewFrame(
                    title = favorite.displayName,
                    previewUrl = favorite.previewUrl,
                    themeId = if (isAi) "dusk" else "tide",
                    style = if (isAi) "digital" else "analog",
                    showCrown = false,
                    bezelWidth = 3.dp,
                    modifier = Modifier.size(60.dp),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = favorite.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isAi) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = "AI Custom",
                                tint = extended.badgePro,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                    Text(
                        text = favorite.designer.ifBlank {
                            if (isAi) "Coowatch AI Studio" else "Coowatch Catalog"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (isActive) {
                        Text(
                            text = "Currently in active slot",
                            style = MaterialTheme.typography.labelSmall,
                            color = extended.watchConnected,
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(
                        onClick = onMoveUp,
                        enabled = canMoveUp,
                        modifier = Modifier.size(28.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowUp,
                            contentDescription = "Move up",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(
                        onClick = onMoveDown,
                        enabled = canMoveDown,
                        modifier = Modifier.size(28.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Move down",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onSwitchAndOverwrite,
                    enabled = !isPushBusy,
                    shape = RoundedCornerShape(12.dp),
                    colors = if (isActive) {
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        )
                    } else {
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        )
                    },
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp),
                ) {
                    Icon(
                        imageVector = if (isActive) Icons.Rounded.Watch else Icons.Rounded.SwapHoriz,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isActive) "Re-push Active" else "Switch & Overwrite",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = onRemove,
                    enabled = !isPushBusy,
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "Remove favorite",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

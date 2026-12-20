package com.coowatch.push.mobile.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.coowatch.push.core.model.CatalogItem
import com.coowatch.push.mobile.ui.MainUiState
import com.coowatch.push.mobile.ui.PushPhase
import com.coowatch.push.mobile.ui.PushStateMachine
import com.coowatch.push.mobile.ui.components.EntitlementBadge
import com.coowatch.push.mobile.ui.components.ErrorStateView
import com.coowatch.push.mobile.ui.components.LivePushPhaseBanner
import com.coowatch.push.mobile.ui.components.LoadingStateView
import com.coowatch.push.mobile.ui.components.PrimaryActionButton
import com.coowatch.push.mobile.ui.components.WatchConnectionPill
import com.coowatch.push.mobile.ui.components.WatchFacePreviewFrame
import com.coowatch.push.mobile.ui.theme.CoowatchThemeTokens

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(
    uiState: MainUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onToggleAmbient: (Boolean) -> Unit,
    onToggleFavorite: (CatalogItem) -> Unit,
    onPushToWatch: (CatalogItem) -> Unit,
    onBuySingle: (CatalogItem) -> Unit,
    onOpenSubscription: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extended = CoowatchThemeTokens.extendedColors
    val detail = uiState.selectedDetail

    Column(modifier = modifier.fillMaxSize()) {
        // Top app bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }
            WatchConnectionPill(
                connected = uiState.connectedWatch.isConnected,
                watchName = uiState.connectedWatch.displayName,
            )
            val currentItem = detail?.item
            if (currentItem != null) {
                val isFav = uiState.isFavoriteListing(currentItem.id)
                IconButton(onClick = { onToggleFavorite(currentItem) }) {
                    Icon(
                        imageVector = if (isFav) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = if (isFav) "Remove from Favorites" else "Add to Favorites",
                        tint = if (isFav) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onBackground,
                    )
                }
            } else {
                Spacer(modifier = Modifier.width(48.dp))
            }
        }

        when {
            uiState.detailLoading && detail == null -> {
                LoadingStateView(label = "Loading watch face details...")
            }

            uiState.detailError != null && detail == null -> {
                ErrorStateView(
                    title = "Couldn't load details",
                    message = uiState.detailError,
                    onRetry = onRetry,
                )
            }

            detail == null -> {
                ErrorStateView(
                    title = "Watch face unavailable",
                    message = "Select a watch face from the catalog to preview it.",
                    retryLabel = "Back to Catalog",
                    onRetry = onBack,
                )
            }

            else -> {
                val item = detail.item
                val canAccess = uiState.canAccessCatalogItem(item)
                val badgeKind = resolveEntitlementBadge(item, uiState.entitlements)
                val isFavorite = uiState.isFavoriteListing(item.id)
                val willOverwrite = PushStateMachine.isSlotOverwrite(uiState.slotsState, detail.packageName)
                val scrollState = rememberScrollState()

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Large Circular Watch Preview
                    WatchFacePreviewFrame(
                        title = item.title,
                        previewUrl = item.previewUrl,
                        ambientPreviewUrl = item.ambientPreviewUrl,
                        themeId = deriveThemeIdForItem(item),
                        style = item.category,
                        isAmbient = uiState.ambientPreviewEnabled,
                        showCrown = true,
                        bezelWidth = 7.dp,
                        modifier = Modifier.size(236.dp),
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    // Active vs Ambient/AOD toggle
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier.width(240.dp),
                    ) {
                        SegmentedButton(
                            selected = !uiState.ambientPreviewEnabled,
                            onClick = { onToggleAmbient(false) },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.LightMode,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                        ) {
                            Text(text = "Active", style = MaterialTheme.typography.labelLarge)
                        }
                        SegmentedButton(
                            selected = uiState.ambientPreviewEnabled,
                            onClick = { onToggleAmbient(true) },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.DarkMode,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                        ) {
                            Text(text = "AOD", style = MaterialTheme.typography.labelLarge)
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    // Title + Designer + Entitlement Badge
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            EntitlementBadge(kind = badgeKind)
                        }
                        Text(
                            text = "Designed by ${item.designerName}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        if (item.subtitle.isNotBlank()) {
                            Text(
                                text = item.subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    if (uiState.pushPhase != PushPhase.IDLE) {
                        Spacer(modifier = Modifier.height(14.dp))
                        LivePushPhaseBanner(
                            phase = uiState.pushPhase,
                            targetName = uiState.pushTargetName,
                            errorMessage = uiState.pushError,
                        )
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    // Primary CTAs
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (canAccess) {
                            PrimaryActionButton(
                                text = when {
                                    uiState.isPushBusy -> "Pushing to watch..."
                                    willOverwrite -> "Overwrite Active Slot"
                                    else -> "Push to Watch"
                                },
                                onClick = { onPushToWatch(item) },
                                enabled = !uiState.isPushBusy,
                                loading = uiState.isPushBusy,
                                leadingIcon = if (willOverwrite) Icons.Rounded.SwapHoriz else Icons.Rounded.Watch,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (willOverwrite) {
                                Text(
                                    text = "Wear OS allows 1 pushed watch face slot. Pushing will replace ${uiState.slotsState.activeDisplayName ?: "your current slot"}.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extended.warning,
                                )
                            }
                        } else {
                            PrimaryActionButton(
                                text = "Unlock with Subscription",
                                onClick = onOpenSubscription,
                                leadingIcon = Icons.Rounded.WorkspacePremium,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (!item.productId.isNullOrBlank()) {
                                OutlinedButton(
                                    onClick = { onBuySingle(item) },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ShoppingBag,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = item.priceLabel?.let { "Buy Single ($it)" } ?: "Buy Single",
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = { onToggleFavorite(item) },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                        ) {
                            Icon(
                                imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                                contentDescription = null,
                                tint = if (isFavorite) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isFavorite) "Saved in Favorites" else "Add to Favorites",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    // Technical & WFF Metadata Card
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, extended.hairline),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "Specifications",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.SemiBold,
                            )
                            MetadataRow("Designer", item.designerName)
                            HorizontalDivider(color = extended.hairline)
                            MetadataRow("Version", "${item.versionName} (build ${item.versionCode})")
                            HorizontalDivider(color = extended.hairline)
                            MetadataRow("Format", "Watch Face Format v${item.wffVersion}")
                            HorizontalDivider(color = extended.hairline)
                            MetadataRow("Compatibility", "Wear OS 6 (API ${detail.minSdk}+)")
                            if (!detail.packageName.isNullOrBlank()) {
                                HorizontalDivider(color = extended.hairline)
                                MetadataRow("Package", detail.packageName!!)
                            }
                            HorizontalDivider(color = extended.hairline)
                            MetadataRow(
                                label = "Access",
                                value = if (canAccess) "Unlocked" else "Subscription or Single Purchase",
                            )
                        }
                    }

                    if (detail.description.isNotBlank()) {
                        Spacer(modifier = Modifier.height(16.dp))
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, extended.hairline),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = "About this watch face",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = detail.description,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    if (detail.supportedComplications.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(16.dp))
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Supported Complications",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                detail.supportedComplications.forEach { comp ->
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        border = BorderStroke(0.5.dp, extended.hairline),
                                    ) {
                                        Text(
                                            text = comp,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (!detail.releaseNotes.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(16.dp))
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, extended.hairline),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Lock,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = "Release Notes",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                Text(
                                    text = detail.releaseNotes!!,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(28.dp))
                }
            }
        }
    }
}

@Composable
private fun MetadataRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

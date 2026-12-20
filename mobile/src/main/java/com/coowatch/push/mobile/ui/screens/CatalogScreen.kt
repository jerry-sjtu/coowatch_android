package com.coowatch.push.mobile.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.coowatch.push.core.model.CatalogItem
import com.coowatch.push.core.model.Entitlements
import com.coowatch.push.core.model.WatchFaceCategory
import com.coowatch.push.mobile.data.ConnectedWatchInfo
import com.coowatch.push.mobile.ui.MainUiState
import com.coowatch.push.mobile.ui.components.EmptyStateView
import com.coowatch.push.mobile.ui.components.EntitlementBadge
import com.coowatch.push.mobile.ui.components.EntitlementBadgeKind
import com.coowatch.push.mobile.ui.components.ErrorStateView
import com.coowatch.push.mobile.ui.components.LivePushPhaseBanner
import com.coowatch.push.mobile.ui.components.LoadingStateView
import com.coowatch.push.mobile.ui.components.WatchConnectionPill
import com.coowatch.push.mobile.ui.components.WatchFacePreviewFrame
import com.coowatch.push.mobile.ui.theme.CoowatchThemeTokens

@Composable
fun CatalogScreen(
    uiState: MainUiState,
    onQueryChange: (String) -> Unit,
    onSearchSubmit: () -> Unit,
    onCategorySelected: (WatchFaceCategory) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onItemClick: (CatalogItem) -> Unit,
    onToggleFavorite: (CatalogItem) -> Unit,
    onWatchPillClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        CatalogHeader(
            connectedWatch = uiState.connectedWatch,
            onRefreshWatch = onWatchPillClick,
            onRefreshCatalog = onRefresh,
        )

        if (uiState.pushPhase != com.coowatch.push.mobile.ui.PushPhase.IDLE) {
            LivePushPhaseBanner(
                phase = uiState.pushPhase,
                targetName = uiState.pushTargetName,
                errorMessage = uiState.pushError,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }

        // Search bar
        OutlinedTextField(
            value = uiState.catalogQuery,
            onValueChange = onQueryChange,
            placeholder = {
                Text(
                    text = "Search watch faces, designers...",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = "Search",
                    modifier = Modifier.size(20.dp),
                )
            },
            trailingIcon = {
                if (uiState.catalogQuery.isNotBlank()) {
                    IconButton(onClick = {
                        onQueryChange("")
                        onSearchSubmit()
                    }) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Clear search",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearchSubmit() }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
        )

        // Category chips
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(WatchFaceCategory.entries) { category ->
                val selected = category == uiState.selectedCategory
                FilterChip(
                    selected = selected,
                    onClick = { onCategorySelected(category) },
                    label = {
                        Text(
                            text = category.displayName,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    },
                    shape = RoundedCornerShape(999.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selected,
                        borderColor = MaterialTheme.colorScheme.outlineVariant,
                        selectedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                    ),
                )
            }
        }

        // Main content grid / states
        when {
            uiState.catalogLoading && uiState.catalogItems.isEmpty() -> {
                LoadingStateView(label = "Loading watch face catalog...")
            }

            uiState.catalogError != null && uiState.catalogItems.isEmpty() -> {
                ErrorStateView(
                    title = "Couldn't load catalog",
                    message = uiState.catalogError,
                    onRetry = onRefresh,
                )
            }

            uiState.catalogItems.isEmpty() -> {
                EmptyStateView(
                    title = "No watch faces found",
                    description = if (uiState.catalogQuery.isNotBlank()) {
                        "Try clearing your search or choosing a different category."
                    } else {
                        "New WFF watch faces will appear here once published."
                    },
                    icon = Icons.Outlined.Watch,
                    actionLabel = "Refresh",
                    onAction = onRefresh,
                )
            }

            else -> {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(uiState.catalogItems, key = { it.id }) { item ->
                        CatalogWatchFaceCard(
                            item = item,
                            entitlements = uiState.entitlements,
                            isFavorite = uiState.isFavoriteListing(item.id),
                            onClick = { onItemClick(item) },
                            onToggleFavorite = { onToggleFavorite(item) },
                        )
                    }

                    if (uiState.catalogNextCursor != null) {
                        item(span = { GridItemSpan(2) }) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (uiState.catalogLoadingMore) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(26.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                } else {
                                    OutlinedButton(
                                        onClick = onLoadMore,
                                        shape = RoundedCornerShape(12.dp),
                                    ) {
                                        Text(text = "Load more watch faces")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CatalogHeader(
    connectedWatch: ConnectedWatchInfo,
    onRefreshWatch: () -> Unit,
    onRefreshCatalog: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Discover",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = "Curated Wear OS 6 WFF dials",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        WatchConnectionPill(
            connected = connectedWatch.isConnected,
            watchName = connectedWatch.displayName,
            onClick = onRefreshWatch,
        )
        Spacer(modifier = Modifier.width(4.dp))
        IconButton(onClick = onRefreshCatalog) {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = "Refresh catalog",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CatalogWatchFaceCard(
    item: CatalogItem,
    entitlements: Entitlements,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    val extended = CoowatchThemeTokens.extendedColors
    val badgeKind = resolveEntitlementBadge(item, entitlements)
    val badgeLabel = if (badgeKind == EntitlementBadgeKind.PRO && !item.priceLabel.isNullOrBlank()) {
        item.priceLabel!!
    } else {
        badgeKind.defaultLabel
    }
    val derivedTheme = deriveThemeIdForItem(item)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, extended.hairline),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                WatchFacePreviewFrame(
                    title = item.title,
                    previewUrl = item.previewUrl,
                    ambientPreviewUrl = item.ambientPreviewUrl,
                    themeId = derivedTheme,
                    style = item.category,
                    showCrown = true,
                    bezelWidth = 4.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                )
                Surface(
                    onClick = onToggleFavorite,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                    border = BorderStroke(0.5.dp, extended.hairline),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(32.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = if (isFavorite) "Remove from Favorites" else "Save to Favorites",
                            tint = if (isFavorite) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.designerName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EntitlementBadge(kind = badgeKind, label = badgeLabel)
                Text(
                    text = "WFF ${item.wffVersion}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

internal fun resolveEntitlementBadge(
    item: CatalogItem,
    entitlements: Entitlements,
): EntitlementBadgeKind {
    return when {
        item.isFree -> EntitlementBadgeKind.FREE
        entitlements.purchasedListings.contains(item.id) ||
            (!item.productId.isNullOrBlank() && entitlements.purchasedProducts.contains(item.productId)) -> {
            EntitlementBadgeKind.OWNED
        }
        entitlements.hasActiveSubscription() || item.entitled -> EntitlementBadgeKind.SUBSCRIBED
        else -> EntitlementBadgeKind.PRO
    }
}

internal fun deriveThemeIdForItem(item: CatalogItem): String {
    val haystack = (item.tags.joinToString(" ") + " " + item.category + " " + item.slug).lowercase()
    return when {
        "tide" in haystack || "ocean" in haystack || "blue" in haystack -> "tide"
        "dusk" in haystack || "violet" in haystack || "night" in haystack -> "dusk"
        "jade" in haystack || "green" in haystack || "health" in haystack -> "jade"
        "ember" in haystack || "sport" in haystack || "orange" in haystack -> "ember"
        else -> "ink"
    }
}

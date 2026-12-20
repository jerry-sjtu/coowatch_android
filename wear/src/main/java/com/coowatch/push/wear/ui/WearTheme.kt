package com.coowatch.push.wear.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material.Colors
import androidx.wear.compose.material.MaterialTheme

object CoowatchWearColors {
    val Background = Color(0xFF06090D)
    val Surface = Color(0xFF131A23)
    val SurfaceElevated = Color(0xFF1C2633)
    val Primary = Color(0xFF56CCF2)
    val PrimaryVariant = Color(0xFF2F9EC9)
    val Secondary = Color(0xFF69F0AE)
    val Error = Color(0xFFFF6E6E)
    val Warning = Color(0xFFFFC857)
    val OnBackground = Color(0xFFF4F8FB)
    val OnSurface = Color(0xFFE6EEF4)
    val OnSurfaceMuted = Color(0xFF9FB0C1)
    val OnPrimary = Color(0xFF051821)
}

private val CoowatchWearColorPalette = Colors(
    primary = CoowatchWearColors.Primary,
    primaryVariant = CoowatchWearColors.PrimaryVariant,
    secondary = CoowatchWearColors.Secondary,
    secondaryVariant = CoowatchWearColors.Secondary,
    background = CoowatchWearColors.Background,
    surface = CoowatchWearColors.Surface,
    error = CoowatchWearColors.Error,
    onPrimary = CoowatchWearColors.OnPrimary,
    onSecondary = CoowatchWearColors.OnPrimary,
    onBackground = CoowatchWearColors.OnBackground,
    onSurface = CoowatchWearColors.OnSurface,
    onSurfaceVariant = CoowatchWearColors.OnSurfaceMuted,
    onError = Color(0xFF1E0505),
)

@Composable
fun CoowatchWearTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colors = CoowatchWearColorPalette,
        content = content,
    )
}

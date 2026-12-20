package com.coowatch.push.mobile.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

// Horology-inspired Dark Palette
val Obsidian = Color(0xFF0A0D12)
val SlateDeep = Color(0xFF111620)
val SlateSurface = Color(0xFF171E2B)
val SlateElevated = Color(0xFF1F2838)
val HairlineDark = Color(0xFF2B3548)

val ChampagneGold = Color(0xFFD9B66D)
val ChampagneGoldDim = Color(0xFF9F7E39)
val ChampagneContainer = Color(0xFF352B17)
val TitaniumTeal = Color(0xFF63B8CC)
val TitaniumContainer = Color(0xFF15313A)
val HorologyJade = Color(0xFF5FB892)
val JadeContainer = Color(0xFF153227)
val DialEmber = Color(0xFFE07A5F)
val DuskViolet = Color(0xFF8B7EC8)

val InkWhite = Color(0xFFF3F5F8)
val InkMuted = Color(0xFFA0AAB8)
val InkSubtle = Color(0xFF6E7A8C)
val CrimsonError = Color(0xFFE86A6A)
val CrimsonContainer = Color(0xFF3C1C1F)

// Refined Light Palette
val IvoryBackground = Color(0xFFF5F6F9)
val PureWhite = Color(0xFFFFFFFF)
val MistSurface = Color(0xFFEDEFF4)
val MistElevated = Color(0xFFE3E7F0)
val HairlineLight = Color(0xFFD2D8E3)

val BronzeGold = Color(0xFF8B651C)
val BronzeContainer = Color(0xFFF4E8CE)
val DeepTeal = Color(0xFF1E6E80)
val DeepTealContainer = Color(0xFFD8EFF4)
val ForestJade = Color(0xFF216E50)
val ForestJadeContainer = Color(0xFFD6EFE4)

val CharcoalInk = Color(0xFF131822)
val CharcoalMuted = Color(0xFF556072)
val LightError = Color(0xFFB4232A)
val LightErrorContainer = Color(0xFFFCE8E8)

private val DarkColorScheme = darkColorScheme(
    primary = ChampagneGold,
    onPrimary = Color(0xFF1F1604),
    primaryContainer = ChampagneContainer,
    onPrimaryContainer = Color(0xFFF5E1B2),
    secondary = TitaniumTeal,
    onSecondary = Color(0xFF04222A),
    secondaryContainer = TitaniumContainer,
    onSecondaryContainer = Color(0xFFBBE8F2),
    tertiary = HorologyJade,
    onTertiary = Color(0xFF042419),
    tertiaryContainer = JadeContainer,
    onTertiaryContainer = Color(0xFFB7EBD4),
    background = Obsidian,
    onBackground = InkWhite,
    surface = SlateDeep,
    onSurface = InkWhite,
    surfaceVariant = SlateSurface,
    onSurfaceVariant = InkMuted,
    surfaceContainerLowest = Obsidian,
    surfaceContainerLow = SlateDeep,
    surfaceContainer = SlateSurface,
    surfaceContainerHigh = SlateElevated,
    surfaceContainerHighest = Color(0xFF263144),
    outline = HairlineDark,
    outlineVariant = Color(0xFF202836),
    error = CrimsonError,
    onError = Color(0xFF2B0709),
    errorContainer = CrimsonContainer,
    onErrorContainer = Color(0xFFF9CACA),
)

private val LightColorScheme = lightColorScheme(
    primary = BronzeGold,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = BronzeContainer,
    onPrimaryContainer = Color(0xFF332302),
    secondary = DeepTeal,
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = DeepTealContainer,
    onSecondaryContainer = Color(0xFF06303A),
    tertiary = ForestJade,
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = ForestJadeContainer,
    onTertiaryContainer = Color(0xFF062C1E),
    background = IvoryBackground,
    onBackground = CharcoalInk,
    surface = PureWhite,
    onSurface = CharcoalInk,
    surfaceVariant = MistSurface,
    onSurfaceVariant = CharcoalMuted,
    surfaceContainerLowest = PureWhite,
    surfaceContainerLow = IvoryBackground,
    surfaceContainer = MistSurface,
    surfaceContainerHigh = MistElevated,
    surfaceContainerHighest = Color(0xFFD9DEE8),
    outline = HairlineLight,
    outlineVariant = Color(0xFFE1E6EF),
    error = LightError,
    onError = Color(0xFFFFFFFF),
    errorContainer = LightErrorContainer,
    onErrorContainer = Color(0xFF410A0E),
)

@Immutable
data class CoowatchExtendedColors(
    val watchConnected: Color,
    val watchConnectedContainer: Color,
    val watchOffline: Color,
    val watchOfflineContainer: Color,
    val badgeSubscribed: Color,
    val badgeSubscribedContainer: Color,
    val badgeOwned: Color,
    val badgeOwnedContainer: Color,
    val badgeFree: Color,
    val badgeFreeContainer: Color,
    val badgePro: Color,
    val badgeProContainer: Color,
    val bezelOuter: Color,
    val bezelInner: Color,
    val aodBackground: Color,
    val warning: Color,
    val warningContainer: Color,
    val hairline: Color,
    val isDark: Boolean,
)

private val DarkExtendedColors = CoowatchExtendedColors(
    watchConnected = Color(0xFF56C995),
    watchConnectedContainer = Color(0xFF132D22),
    watchOffline = Color(0xFF9EA8B8),
    watchOfflineContainer = Color(0xFF202736),
    badgeSubscribed = Color(0xFFE8C67A),
    badgeSubscribedContainer = Color(0xFF352A14),
    badgeOwned = Color(0xFF72C6D8),
    badgeOwnedContainer = Color(0xFF142E36),
    badgeFree = Color(0xFF6EC99E),
    badgeFreeContainer = Color(0xFF132E22),
    badgePro = Color(0xFFB3A3EB),
    badgeProContainer = Color(0xFF26203E),
    bezelOuter = Color(0xFF2E3748),
    bezelInner = Color(0xFF06080C),
    aodBackground = Color(0xFF000000),
    warning = Color(0xFFE8B05C),
    warningContainer = Color(0xFF342611),
    hairline = HairlineDark,
    isDark = true,
)

private val LightExtendedColors = CoowatchExtendedColors(
    watchConnected = Color(0xFF1A7852),
    watchConnectedContainer = Color(0xFFD5F0E3),
    watchOffline = Color(0xFF5F6B7E),
    watchOfflineContainer = Color(0xFFE5E9F0),
    badgeSubscribed = Color(0xFF8A6216),
    badgeSubscribedContainer = Color(0xFFF6E9CA),
    badgeOwned = Color(0xFF196678),
    badgeOwnedContainer = Color(0xFFD7EDF2),
    badgeFree = Color(0xFF1A7852),
    badgeFreeContainer = Color(0xFFD6EFE4),
    badgePro = Color(0xFF574699),
    badgeProContainer = Color(0xFFE8E3F8),
    bezelOuter = Color(0xFF394150),
    bezelInner = Color(0xFF0B0E14),
    aodBackground = Color(0xFF000000),
    warning = Color(0xFF9A6008),
    warningContainer = Color(0xFFF9EAD2),
    hairline = HairlineLight,
    isDark = false,
)

val LocalCoowatchColors = staticCompositionLocalOf { DarkExtendedColors }

/**
 * Curated visual palettes aligned with Coowatch AI watch face theme presets.
 */
data class DialThemeSwatch(
    val id: String,
    val label: String,
    val primary: Color,
    val secondary: Color,
    val background: Color,
)

val WatchFaceThemePresets: List<DialThemeSwatch> = listOf(
    DialThemeSwatch(
        id = "tide",
        label = "Tide",
        primary = Color(0xFF5EC4D6),
        secondary = Color(0xFF1C5D73),
        background = Color(0xFF0A1B24),
    ),
    DialThemeSwatch(
        id = "dusk",
        label = "Dusk",
        primary = Color(0xFFB59CF0),
        secondary = Color(0xFF5E478C),
        background = Color(0xFF171226),
    ),
    DialThemeSwatch(
        id = "jade",
        label = "Jade",
        primary = Color(0xFF66C99E),
        secondary = Color(0xFF256B50),
        background = Color(0xFF0C1F18),
    ),
    DialThemeSwatch(
        id = "ember",
        label = "Ember",
        primary = Color(0xFFE88D67),
        secondary = Color(0xFF8C3F28),
        background = Color(0xFF21120E),
    ),
    DialThemeSwatch(
        id = "ink",
        label = "Ink",
        primary = Color(0xFFD9B66D),
        secondary = Color(0xFF475061),
        background = Color(0xFF0B0E14),
    ),
)

fun dialThemeSwatchFor(themeId: String?): DialThemeSwatch {
    val normalized = themeId?.trim()?.lowercase()
    return WatchFaceThemePresets.firstOrNull { it.id == normalized }
        ?: WatchFaceThemePresets.last()
}

val CoowatchTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.5).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.25).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 21.sp,
        letterSpacing = 0.1.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.1.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.1.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.4.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 10.sp,
        lineHeight = 12.sp,
        letterSpacing = 0.5.sp,
    ),
)

@Composable
fun CoowatchTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme: ColorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }
    val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    CompositionLocalProvider(LocalCoowatchColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = CoowatchTypography,
            content = content,
        )
    }
}

object CoowatchThemeTokens {
    val extendedColors: CoowatchExtendedColors
        @Composable
        @ReadOnlyComposable
        get() = LocalCoowatchColors.current
}

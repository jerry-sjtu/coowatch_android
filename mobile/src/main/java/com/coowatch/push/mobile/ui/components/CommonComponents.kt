package com.coowatch.push.mobile.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.coowatch.push.mobile.ui.PushPhase
import com.coowatch.push.mobile.ui.theme.CoowatchThemeTokens
import com.coowatch.push.mobile.ui.theme.DialThemeSwatch
import com.coowatch.push.mobile.ui.theme.dialThemeSwatchFor
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class EntitlementBadgeKind(val defaultLabel: String) {
    SUBSCRIBED("Subscribed"),
    OWNED("Owned"),
    FREE("Free"),
    PRO("Pro"),
}

@Composable
fun EntitlementBadge(
    kind: EntitlementBadgeKind,
    modifier: Modifier = Modifier,
    label: String = kind.defaultLabel,
) {
    val extended = CoowatchThemeTokens.extendedColors
    val (fg, bg) = when (kind) {
        EntitlementBadgeKind.SUBSCRIBED -> extended.badgeSubscribed to extended.badgeSubscribedContainer
        EntitlementBadgeKind.OWNED -> extended.badgeOwned to extended.badgeOwnedContainer
        EntitlementBadgeKind.FREE -> extended.badgeFree to extended.badgeFreeContainer
        EntitlementBadgeKind.PRO -> extended.badgePro to extended.badgeProContainer
    }
    Surface(
        modifier = modifier,
        color = bg,
        contentColor = fg,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(0.5.dp, fg.copy(alpha = 0.28f)),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
fun WatchConnectionPill(
    connected: Boolean,
    watchName: String?,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val extended = CoowatchThemeTokens.extendedColors
    val fg = if (connected) extended.watchConnected else extended.watchOffline
    val bg = if (connected) extended.watchConnectedContainer else extended.watchOfflineContainer
    val label = when {
        connected && !watchName.isNullOrBlank() -> watchName
        connected -> "Watch Connected"
        else -> "No Watch"
    }

    val pillContent: @Composable () -> Unit = {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(fg),
            )
            Icon(
                imageVector = if (connected) Icons.Rounded.Watch else Icons.Outlined.Watch,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

    if (onClick != null) {
        Surface(
            modifier = modifier,
            onClick = onClick,
            shape = RoundedCornerShape(999.dp),
            color = bg,
            border = BorderStroke(0.5.dp, fg.copy(alpha = 0.28f)),
            content = pillContent,
        )
    } else {
        Surface(
            modifier = modifier,
            shape = RoundedCornerShape(999.dp),
            color = bg,
            border = BorderStroke(0.5.dp, fg.copy(alpha = 0.28f)),
            content = pillContent,
        )
    }
}

/**
 * Circular luxury watch bezel frame that renders a live procedural dial preview
 * (supporting both Active and Ambient/AOD modes), optional remote preview artwork
 * loaded via Coil, and optional overlaid content.
 */
@Composable
fun WatchFacePreviewFrame(
    title: String,
    modifier: Modifier = Modifier,
    previewUrl: String? = null,
    ambientPreviewUrl: String? = null,
    themeId: String? = null,
    style: String? = null,
    isAmbient: Boolean = false,
    showCrown: Boolean = true,
    bezelWidth: Dp = 5.dp,
    overlayContent: (@Composable BoxScope.() -> Unit)? = null,
) {
    val extended = CoowatchThemeTokens.extendedColors
    val swatch: DialThemeSwatch = dialThemeSwatchFor(themeId)
    val isDigital = style?.lowercase()?.contains("digital") == true ||
        style?.lowercase()?.contains("health") == true ||
        style?.lowercase()?.contains("sport") == true
    val effectiveImageUrl = if (isAmbient) {
        ambientPreviewUrl?.takeIf { it.isNotBlank() } ?: previewUrl?.takeIf { it.isNotBlank() }
    } else {
        previewUrl?.takeIf { it.isNotBlank() }
    }
    val useAmbientDimFilter = isAmbient && ambientPreviewUrl.isNullOrBlank() && !effectiveImageUrl.isNullOrBlank()

    Box(
        modifier = modifier.aspectRatio(1f),
        contentAlignment = Alignment.Center,
    ) {
        if (showCrown) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 0.dp)
                    .size(width = 6.dp, height = 22.dp)
                    .clip(RoundedCornerShape(topEnd = 3.dp, bottomEnd = 3.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                extended.bezelOuter.copy(alpha = 0.85f),
                                extended.bezelOuter,
                                extended.bezelInner,
                            ),
                        ),
                    ),
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(end = if (showCrown) 3.dp else 0.dp)
                .clip(CircleShape)
                .background(
                    Brush.sweepGradient(
                        colors = listOf(
                            extended.bezelOuter,
                            extended.bezelOuter.copy(alpha = 0.65f),
                            extended.bezelInner.copy(alpha = 0.9f),
                            extended.bezelOuter,
                        ),
                    ),
                )
                .padding(bezelWidth)
                .clip(CircleShape)
                .background(if (isAmbient) extended.aodBackground else swatch.background)
                .border(
                    width = 1.dp,
                    color = if (isAmbient) Color.White.copy(alpha = 0.12f) else swatch.primary.copy(alpha = 0.28f),
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            ProceduralWatchDial(
                swatch = swatch,
                isAmbient = isAmbient,
                isDigital = isDigital,
                title = title,
                modifier = Modifier.fillMaxSize(),
            )
            if (effectiveImageUrl != null) {
                val colorFilter = if (useAmbientDimFilter) {
                    val saturationMatrix = ColorMatrix().apply { setToSaturation(0.18f) }
                    val scaleMatrix = ColorMatrix().apply { setToScale(0.45f, 0.45f, 0.45f, 1f) }
                    scaleMatrix.timesAssign(saturationMatrix)
                    ColorFilter.colorMatrix(scaleMatrix)
                } else {
                    null
                }
                AsyncImage(
                    model = effectiveImageUrl,
                    contentDescription = "$title watch face preview",
                    contentScale = ContentScale.Crop,
                    colorFilter = colorFilter,
                    modifier = Modifier.fillMaxSize(),
                )
                if (useAmbientDimFilter) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.45f)),
                    )
                }
            }
            if (overlayContent != null) {
                overlayContent()
            }
        }
    }
}

@Composable
private fun ProceduralWatchDial(
    swatch: DialThemeSwatch,
    isAmbient: Boolean,
    isDigital: Boolean,
    title: String,
    modifier: Modifier = Modifier,
) {
    val accent = if (isAmbient) Color.White.copy(alpha = 0.55f) else swatch.primary
    val secondary = if (isAmbient) Color.White.copy(alpha = 0.18f) else swatch.secondary
    val dimTick = if (isAmbient) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.42f)

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = size.minDimension / 2f
            val center = Offset(size.width / 2f, size.height / 2f)

            if (!isAmbient) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            swatch.secondary.copy(alpha = 0.42f),
                            swatch.background,
                        ),
                        center = Offset(center.x, center.y * 0.85f),
                        radius = radius * 1.1f,
                    ),
                    radius = radius,
                )
            }

            // Outer progress arc (step / battery complication feel)
            val arcInset = radius * 0.12f
            val arcSize = (radius - arcInset) * 2f
            drawArc(
                color = secondary.copy(alpha = if (isAmbient) 0.2f else 0.45f),
                startAngle = 140f,
                sweepAngle = 260f,
                useCenter = false,
                topLeft = Offset(center.x - arcSize / 2f, center.y - arcSize / 2f),
                size = Size(arcSize, arcSize),
                style = Stroke(width = radius * 0.045f, cap = StrokeCap.Round),
            )
            drawArc(
                color = accent,
                startAngle = 140f,
                sweepAngle = 185f,
                useCenter = false,
                topLeft = Offset(center.x - arcSize / 2f, center.y - arcSize / 2f),
                size = Size(arcSize, arcSize),
                style = Stroke(width = radius * 0.045f, cap = StrokeCap.Round),
            )

            // Minute/hour indices
            for (i in 0 until 12) {
                val angleRad = ((i * 30.0) - 90.0) * PI / 180.0
                val isMajor = i % 3 == 0
                val outerR = radius * 0.80f
                val innerR = radius * (if (isMajor) 0.67f else 0.73f)
                drawLine(
                    color = if (isMajor) accent else dimTick,
                    start = Offset(
                        center.x + (innerR * cos(angleRad)).toFloat(),
                        center.y + (innerR * sin(angleRad)).toFloat(),
                    ),
                    end = Offset(
                        center.x + (outerR * cos(angleRad)).toFloat(),
                        center.y + (outerR * sin(angleRad)).toFloat(),
                    ),
                    strokeWidth = if (isMajor) radius * 0.032f else radius * 0.016f,
                    cap = StrokeCap.Round,
                )
            }

            if (!isDigital) {
                // Classic 10:10 horology hands
                val hourAngle = (-148.0) * PI / 180.0
                val minAngle = (-32.0) * PI / 180.0
                drawLine(
                    color = if (isAmbient) Color.White.copy(alpha = 0.65f) else Color.White,
                    start = center,
                    end = Offset(
                        center.x + (radius * 0.42f * cos(hourAngle)).toFloat(),
                        center.y + (radius * 0.42f * sin(hourAngle)).toFloat(),
                    ),
                    strokeWidth = radius * 0.048f,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = if (isAmbient) Color.White.copy(alpha = 0.65f) else Color.White,
                    start = center,
                    end = Offset(
                        center.x + (radius * 0.62f * cos(minAngle)).toFloat(),
                        center.y + (radius * 0.62f * sin(minAngle)).toFloat(),
                    ),
                    strokeWidth = radius * 0.032f,
                    cap = StrokeCap.Round,
                )
                if (!isAmbient) {
                    val secAngle = (150.0) * PI / 180.0
                    drawLine(
                        color = accent,
                        start = center,
                        end = Offset(
                            center.x + (radius * 0.66f * cos(secAngle)).toFloat(),
                            center.y + (radius * 0.66f * sin(secAngle)).toFloat(),
                        ),
                        strokeWidth = radius * 0.014f,
                        cap = StrokeCap.Round,
                    )
                }
                drawCircle(
                    color = accent,
                    radius = radius * 0.045f,
                    center = center,
                )
                drawCircle(
                    color = if (isAmbient) Color.Black else swatch.background,
                    radius = radius * 0.018f,
                    center = center,
                )
            }
        }

        if (isDigital) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = "10:10",
                    color = if (isAmbient) Color.White.copy(alpha = 0.65f) else Color.White,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 20.sp,
                    letterSpacing = 1.sp,
                )
                Text(
                    text = "WED 14",
                    color = accent,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                )
            }
        } else {
            val initials = title
                .trim()
                .split(" ")
                .filter { it.isNotBlank() }
                .take(2)
                .joinToString("") { it.first().uppercaseChar().toString() }
                .ifBlank { "CW" }
            Text(
                text = initials,
                color = if (isAmbient) Color.White.copy(alpha = 0.3f) else accent.copy(alpha = 0.85f),
                style = MaterialTheme.typography.labelSmall,
                letterSpacing = 1.2.sp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 26.dp),
            )
        }
    }
}

@Composable
fun PushStatusBanner(
    statusLabel: String,
    detail: String?,
    progress: Float?,
    isError: Boolean = false,
    isSuccess: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val extended = CoowatchThemeTokens.extendedColors
    val containerColor = when {
        isError -> MaterialTheme.colorScheme.errorContainer
        isSuccess -> extended.watchConnectedContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = when {
        isError -> MaterialTheme.colorScheme.onErrorContainer
        isSuccess -> extended.watchConnected
        else -> MaterialTheme.colorScheme.onSurface
    }
    val borderColor = when {
        isError -> MaterialTheme.colorScheme.error.copy(alpha = 0.35f)
        isSuccess -> extended.watchConnected.copy(alpha = 0.35f)
        else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when {
                    isError -> Icon(
                        imageVector = Icons.Outlined.ErrorOutline,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(20.dp),
                    )
                    isSuccess -> Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(20.dp),
                    )
                    else -> CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.titleSmall,
                        color = contentColor,
                    )
                    if (!detail.isNullOrBlank()) {
                        Text(
                            text = detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = contentColor.copy(alpha = 0.85f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (progress != null && !isError && !isSuccess) {
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                )
            } else if (!isError && !isSuccess) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                )
            }
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (trailing != null) {
            Spacer(modifier = Modifier.width(12.dp))
            trailing()
        }
    }
}

@Composable
fun EmptyStateView(
    title: String,
    description: String,
    icon: ImageVector = Icons.Outlined.CloudOff,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(
            modifier = Modifier.size(60.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(18.dp))
            OutlinedButton(
                onClick = onAction,
                shape = RoundedCornerShape(12.dp),
            ) {
                Text(text = actionLabel)
            }
        }
    }
}

@Composable
fun ErrorStateView(
    message: String,
    modifier: Modifier = Modifier,
    title: String = "Something went wrong",
    retryLabel: String = "Try again",
    onRetry: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(
            modifier = Modifier.size(60.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.errorContainer,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Outlined.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(28.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (onRetry != null) {
            Spacer(modifier = Modifier.height(18.dp))
            Button(
                onClick = onRetry,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp),
            ) {
                Text(text = retryLabel)
            }
        }
    }
}

@Composable
fun LoadingStateView(
    label: String = "Loading...",
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(
            color = MaterialTheme.colorScheme.primary,
            strokeWidth = 2.5.dp,
            modifier = Modifier.size(36.dp),
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun PrimaryActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    leadingIcon: ImageVector? = null,
) {
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        modifier = modifier.height(50.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary,
            )
            Spacer(modifier = Modifier.width(10.dp))
        } else if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun LivePushPhaseBanner(
    phase: PushPhase,
    targetName: String?,
    errorMessage: String?,
    modifier: Modifier = Modifier,
) {
    if (phase == PushPhase.IDLE) return
    val (label, detail, progress) = when (phase) {
        PushPhase.IDLE -> return
        PushPhase.DOWNLOADING -> Triple(
            "Downloading package...",
            targetName ?: "Fetching signed WFF APK",
            0.22f,
        )
        PushPhase.VERIFYING -> Triple(
            "Verifying signature & SHA-256...",
            targetName ?: "Validating watch face integrity",
            0.46f,
        )
        PushPhase.TRANSFERRING -> Triple(
            "Transferring to watch...",
            targetName ?: "Sending over Wear Data Layer",
            0.70f,
        )
        PushPhase.PUSHING_ON_WATCH -> Triple(
            "Installing on Wear OS 6...",
            targetName ?: "Applying to active push slot",
            0.90f,
        )
        PushPhase.INSTALLED -> Triple(
            "Installed on watch",
            targetName?.let { "$it is now in your active slot." } ?: "Watch face pushed successfully.",
            1f,
        )
        PushPhase.FAILED -> Triple(
            "Push failed",
            errorMessage ?: "Could not push watch face to watch.",
            null,
        )
    }

    PushStatusBanner(
        statusLabel = label,
        detail = detail,
        progress = progress,
        isError = phase == PushPhase.FAILED,
        isSuccess = phase == PushPhase.INSTALLED,
        modifier = modifier,
    )
}

@Composable
fun PulsingDot(
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 8.dp,
) {
    val transition = rememberInfiniteTransition(label = "pulse")
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulseAlpha",
    )
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(color.copy(alpha = alpha)),
    )
}

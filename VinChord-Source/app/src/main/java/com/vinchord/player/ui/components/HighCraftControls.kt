package com.vinchord.player.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vinchord.player.ui.motion.LocalMotionPrefs
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

/**
 * #1 Toggle Squash Switch — physics-driven custom toggle where the thumb elongates
 * horizontally as it glides across the track and lands crisply round.
 *
 * Designed with explicit high-contrast track, border, and thumb colors so it never
 * blends invisibly into warm ivory light surfaces or deep dark/AMOLED cards.
 */
@Composable
fun ToggleSquashSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    checkedTrackColor: Color = Color.Unspecified,
    uncheckedTrackColor: Color = Color.Unspecified,
    checkedThumbColor: Color = Color.Unspecified,
    uncheckedThumbColor: Color = Color.Unspecified,
    uncheckedBorderColor: Color = Color.Unspecified
) {
    val accent = LocalVinylDynamicAccent.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val reducedMotion = LocalMotionPrefs.current.reduced
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val resolvedCheckedTrack = if (checkedTrackColor != Color.Unspecified) checkedTrackColor else accent
    val resolvedUncheckedTrack = if (uncheckedTrackColor != Color.Unspecified) {
        uncheckedTrackColor
    } else if (isDark) {
        Color.White.copy(alpha = 0.16f)
    } else {
        Color(0xFFD5CFC4)
    }
    val resolvedUncheckedBorder = if (uncheckedBorderColor != Color.Unspecified) {
        uncheckedBorderColor
    } else if (isDark) {
        Color.White.copy(alpha = 0.34f)
    } else {
        Color(0xFF968F83)
    }
    val resolvedCheckedThumb = if (checkedThumbColor != Color.Unspecified) {
        checkedThumbColor
    } else if (resolvedCheckedTrack.luminance() > 0.65f) {
        Color(0xFF141414)
    } else {
        Color.White
    }
    val resolvedUncheckedThumb = if (uncheckedThumbColor != Color.Unspecified) {
        uncheckedThumbColor
    } else if (isDark) {
        Color.White.copy(alpha = 0.88f)
    } else {
        Color(0xFF47423B)
    }

    // Primary slide position (0f = off, 1f = on) driven in Draw phase for 120Hz fluidity
    val position = remember { Animatable(if (checked) 1f else 0f) }
    val pressStretch = remember { Animatable(0f) }

    LaunchedEffect(checked, reducedMotion) {
        val target = if (checked) 1f else 0f
        if (reducedMotion) {
            position.snapTo(target)
        } else {
            position.animateTo(
                targetValue = target,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 540f)
            )
        }
    }

    LaunchedEffect(isPressed, reducedMotion) {
        val target = if (isPressed && enabled) 1f else 0f
        if (reducedMotion) {
            pressStretch.snapTo(target)
        } else {
            pressStretch.animateTo(
                targetValue = target,
                animationSpec = spring(dampingRatio = 0.75f, stiffness = 700f)
            )
        }
    }

    val toggleModifier = if (onCheckedChange != null) {
        modifier.clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            role = Role.Switch,
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCheckedChange(!checked)
            }
        )
    } else {
        modifier
    }

    val disabledAlpha = if (enabled) 1f else 0.42f

    Canvas(
        modifier = toggleModifier
            .size(width = 50.dp, height = 30.dp)
            .graphicsLayer { alpha = disabledAlpha }
    ) {
        val t = position.value.coerceIn(0f, 1f)
        val pStretch = pressStretch.value.coerceIn(0f, 1f)
        val corner = CornerRadius(size.height / 2f, size.height / 2f)

        // Track background color
        val trackColor = lerp(resolvedUncheckedTrack, resolvedCheckedTrack, t)
        drawRoundRect(
            color = trackColor,
            topLeft = Offset.Zero,
            size = size,
            cornerRadius = corner
        )

        // Crisp visible track border (strong when off so it never flushes into ivory/dark cards)
        val borderStrokePx = 1.25.dp.toPx()
        val offBorderAlpha = (1f - t).coerceIn(0f, 1f)
        if (offBorderAlpha > 0.02f) {
            drawRoundRect(
                color = resolvedUncheckedBorder.copy(alpha = resolvedUncheckedBorder.alpha * offBorderAlpha),
                topLeft = Offset(borderStrokePx / 2f, borderStrokePx / 2f),
                size = Size(size.width - borderStrokePx, size.height - borderStrokePx),
                cornerRadius = corner,
                style = Stroke(width = borderStrokePx)
            )
        } else {
            drawRoundRect(
                color = Color.White.copy(alpha = 0.16f),
                topLeft = Offset(borderStrokePx / 2f, borderStrokePx / 2f),
                size = Size(size.width - borderStrokePx, size.height - borderStrokePx),
                cornerRadius = corner,
                style = Stroke(width = 0.75.dp.toPx())
            )
        }

        // Squash-and-stretch thumb geometry
        // Mid-flight sine curve stretches width up to +44% and subtly compresses height by -9%
        val flightBell = sin(t * PI).toFloat().coerceAtLeast(0f)
        val stretchFactor = (flightBell * 0.44f + pStretch * 0.22f).coerceAtMost(0.54f)
        val squashYFactor = (flightBell * 0.09f + pStretch * 0.05f).coerceAtMost(0.12f)

        val paddingPx = 3.5.dp.toPx()
        val baseDiameter = size.height - paddingPx * 2f
        val thumbHeight = baseDiameter * (1f - squashYFactor)
        val thumbWidth = baseDiameter * (1f + stretchFactor)

        val minX = paddingPx
        val maxX = (size.width - paddingPx - thumbWidth).coerceAtLeast(minX)
        // Anchor towards travel side during press-in so it feels responsive under the finger
        val thumbLeft = minX + (maxX - minX) * t
        val thumbTop = (size.height - thumbHeight) / 2f
        val thumbCorner = CornerRadius(thumbHeight / 2f, thumbHeight / 2f)

        // Subtle soft shadow under thumb for depth
        drawRoundRect(
            color = Color.Black.copy(alpha = if (isDark) 0.30f else 0.16f),
            topLeft = Offset(thumbLeft, thumbTop + 1.dp.toPx()),
            size = Size(thumbWidth, thumbHeight),
            cornerRadius = thumbCorner
        )

        val thumbColor = lerp(resolvedUncheckedThumb, resolvedCheckedThumb, t)
        drawRoundRect(
            color = thumbColor,
            topLeft = Offset(thumbLeft, thumbTop),
            size = Size(thumbWidth, thumbHeight),
            cornerRadius = thumbCorner
        )
    }
}

/**
 * #2 Hold-to-Confirm Destructive Pill — prevents accidental permanent deletes.
 * Pressing and holding fills the pill smoothly left-to-right; releasing early drains
 * smoothly back to 0%; holding to 100% triggers haptic confirmation and fires [onConfirmed].
 */
@Composable
fun HoldToConfirmButton(
    idleLabel: String,
    onConfirmed: () -> Unit,
    modifier: Modifier = Modifier,
    holdingLabel: String = "Keep holding…",
    confirmedLabel: String = "Confirmed",
    holdDurationMs: Int = 1100,
    fillColor: Color = Color(0xFFDC2626),
    icon: ImageVector = Icons.Default.DeleteForever
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val latestOnConfirmed by rememberUpdatedState(onConfirmed)

    val progress = remember { Animatable(0f) }
    var isHolding by remember { mutableStateOf(false) }
    var isConfirmed by remember { mutableStateOf(false) }
    var fillJob by remember { mutableStateOf<Job?>(null) }

    val scale by animateFloatAsState(
        targetValue = if (isHolding && !isConfirmed) 0.972f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 520f),
        label = "holdConfirmScale"
    )

    val trackBg = if (isDark) {
        fillColor.copy(alpha = 0.18f)
    } else {
        fillColor.copy(alpha = 0.11f)
    }
    val borderCol = fillColor.copy(alpha = if (isHolding) 0.65f else 0.34f)
    val baseContentColor = if (isDark) Color(0xFFFF8A80) else Color(0xFFB91C1C)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(50.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(14.dp))
            .background(trackBg)
            .border(1.dp, borderCol, RoundedCornerShape(14.dp))
            .semantics { contentDescription = idleLabel }
            .pointerInput(holdDurationMs) {
                detectTapGestures(
                    onPress = {
                        if (isConfirmed) return@detectTapGestures
                        isHolding = true
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        fillJob?.cancel()
                        val remainingFraction = (1f - progress.value).coerceIn(0.05f, 1f)
                        val remainingMs = (holdDurationMs * remainingFraction).toInt().coerceAtLeast(120)
                        var firedMidHaptic = progress.value >= 0.5f

                        val job = scope.launch {
                            try {
                                progress.animateTo(
                                    targetValue = 1f,
                                    animationSpec = tween(durationMillis = remainingMs, easing = LinearEasing)
                                ) {
                                    if (!firedMidHaptic && value >= 0.55f) {
                                        firedMidHaptic = true
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }
                                if (progress.value >= 0.995f && !isConfirmed) {
                                    isConfirmed = true
                                    isHolding = false
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    latestOnConfirmed()
                                }
                            } catch (_: CancellationException) {
                                // Released early — drain handled below
                            }
                        }
                        fillJob = job

                        tryAwaitRelease()
                        if (!isConfirmed) {
                            isHolding = false
                            job.cancel()
                            scope.launch {
                                progress.animateTo(
                                    targetValue = 0f,
                                    animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f)
                                )
                            }
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        val p = progress.value.coerceIn(0f, 1f)
        val pct = (p * 100).toInt()
        val labelText = when {
            isConfirmed -> confirmedLabel
            isHolding -> "$holdingLabel $pct%"
            else -> idleLabel
        }

        // Animated left-to-right fill layer
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    val fillW = size.width * p
                    if (fillW > 0f) {
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    fillColor.copy(alpha = 0.92f),
                                    fillColor
                                ),
                                startX = 0f,
                                endX = fillW.coerceAtLeast(1f)
                            ),
                            size = Size(fillW, size.height)
                        )
                    }
                }
        )

        // Base (unfilled) label
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 16.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = baseContentColor,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = labelText,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = baseContentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Clipped white label overlay over the filled portion for razor-sharp contrast
        if (p > 0.005f) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        clipRect(right = size.width * p) {
                            this@drawWithContent.drawContent()
                        }
                    }
                    .padding(horizontal = 16.dp)
            ) {
                Icon(
                    imageVector = if (isConfirmed) Icons.Default.Check else icon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = labelText,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

enum class DownloadMorphPhase {
    IDLE,
    DOWNLOADING,
    DONE
}

/**
 * #6 Button-to-Progress Morph — a Download button that smoothly morphs into a sleek
 * live progress bar with percentage readout during download, then morphs cleanly
 * to a Done pill or back to Idle.
 */
@Composable
fun DownloadProgressMorphButton(
    phase: DownloadMorphPhase,
    idleLabel: String,
    progress: Float?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onCancel: (() -> Unit)? = null,
    doneLabel: String = "Downloaded",
    subtitle: String? = null,
    accentColor: Color = LocalVinylDynamicAccent.current,
    compact: Boolean = false
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val haptics = LocalHapticFeedback.current
    val smoothProgress by animateFloatAsState(
        targetValue = (progress ?: 0f).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
        label = "downloadMorphProgress"
    )

    val infinite = rememberInfiniteTransition(label = "downloadIndeterminate")
    val shimmerSweep by infinite.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1150, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "downloadIndeterminateSweep"
    )

    val doneGreen = Color(0xFF16A34A)
    val morphHeight: Dp by animateDpAsState(
        targetValue = when {
            compact -> 34.dp
            phase == DownloadMorphPhase.DOWNLOADING -> 38.dp
            else -> 46.dp
        },
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
        label = "downloadMorphHeight"
    )
    val morphCorner: Dp by animateDpAsState(
        targetValue = if (phase == DownloadMorphPhase.DOWNLOADING) 999.dp else if (compact) 12.dp else 14.dp,
        animationSpec = spring(dampingRatio = 0.80f, stiffness = 420f),
        label = "downloadMorphCorner"
    )
    val containerColor by animateColorAsState(
        targetValue = when (phase) {
            DownloadMorphPhase.IDLE -> accentColor
            DownloadMorphPhase.DOWNLOADING -> accentColor.copy(alpha = if (isDark) 0.20f else 0.14f)
            DownloadMorphPhase.DONE -> doneGreen.copy(alpha = if (isDark) 0.24f else 0.14f)
        },
        animationSpec = tween(220),
        label = "downloadMorphBg"
    )

    val idleFg = if (accentColor.luminance() > 0.65f) Color(0xFF141414) else Color.White
    val shape = RoundedCornerShape(morphCorner)

    if (compact) {
        val compactWidth by animateDpAsState(
            targetValue = when (phase) {
                DownloadMorphPhase.IDLE -> 36.dp
                DownloadMorphPhase.DOWNLOADING -> 92.dp
                DownloadMorphPhase.DONE -> 36.dp
            },
            animationSpec = spring(dampingRatio = 0.76f, stiffness = 440f),
            label = "compactDownloadWidth"
        )
        Box(
            modifier = modifier
                .width(compactWidth)
                .height(morphHeight)
                .clip(shape)
                .background(
                    when (phase) {
                        DownloadMorphPhase.IDLE -> accentColor.copy(alpha = if (isDark) 0.18f else 0.12f)
                        DownloadMorphPhase.DOWNLOADING -> accentColor.copy(alpha = if (isDark) 0.20f else 0.14f)
                        DownloadMorphPhase.DONE -> doneGreen.copy(alpha = if (isDark) 0.22f else 0.13f)
                    }
                )
                .border(
                    width = 1.dp,
                    color = when (phase) {
                        DownloadMorphPhase.IDLE -> accentColor.copy(alpha = 0.28f)
                        DownloadMorphPhase.DOWNLOADING -> accentColor.copy(alpha = 0.40f)
                        DownloadMorphPhase.DONE -> doneGreen.copy(alpha = 0.35f)
                    },
                    shape = shape
                )
                .clickable(enabled = phase == DownloadMorphPhase.IDLE) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            contentAlignment = Alignment.Center
        ) {
            if (phase == DownloadMorphPhase.DOWNLOADING) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (progress == null) {
                        val barW = size.width * 0.42f
                        val startX = shimmerSweep * size.width - barW / 2f
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(Color.Transparent, accentColor.copy(alpha = 0.72f), Color.Transparent),
                                startX = startX,
                                endX = startX + barW
                            ),
                            size = size
                        )
                    } else {
                        drawRect(
                            color = accentColor.copy(alpha = 0.85f),
                            size = Size(size.width * smoothProgress, size.height)
                        )
                    }
                }
            }
            AnimatedContent(
                targetState = phase,
                transitionSpec = {
                    (fadeIn(tween(180)) + scaleIn(initialScale = 0.88f, animationSpec = tween(180)))
                        .togetherWith(fadeOut(tween(120)) + scaleOut(targetScale = 0.88f, animationSpec = tween(120)))
                },
                label = "compactDownloadContent"
            ) { currentPhase ->
                when (currentPhase) {
                    DownloadMorphPhase.IDLE -> {
                        Icon(
                            imageVector = Icons.Default.Download,
                            contentDescription = idleLabel,
                            tint = accentColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    DownloadMorphPhase.DOWNLOADING -> {
                        Text(
                            text = if (progress == null) "Downloading" else "${(smoothProgress * 100).toInt()}%",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isDark) Color.White else Color(0xFF141414),
                            maxLines = 1
                        )
                    }
                    DownloadMorphPhase.DONE -> {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = doneLabel,
                            tint = doneGreen,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
        return
    }

    // Full-width morphing Download button -> slim progress bar + live % + optional cancel
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (phase == DownloadMorphPhase.DOWNLOADING && subtitle != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (progress == null) "Connecting…" else "Downloading… ${(smoothProgress * 100).toInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(morphHeight)
                .clip(shape)
                .background(containerColor)
                .border(
                    width = if (phase == DownloadMorphPhase.DOWNLOADING) 1.dp else 0.dp,
                    color = if (phase == DownloadMorphPhase.DOWNLOADING) accentColor.copy(alpha = 0.36f) else Color.Transparent,
                    shape = shape
                )
                .clickable(enabled = phase == DownloadMorphPhase.IDLE) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            contentAlignment = Alignment.Center
        ) {
            if (phase == DownloadMorphPhase.DOWNLOADING) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (progress == null) {
                        val barW = size.width * 0.38f
                        val startX = shimmerSweep * size.width - barW / 2f
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(Color.Transparent, accentColor.copy(alpha = 0.78f), Color.Transparent),
                                startX = startX,
                                endX = startX + barW
                            ),
                            size = size
                        )
                    } else {
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(accentColor.copy(alpha = 0.88f), accentColor),
                                startX = 0f,
                                endX = (size.width * smoothProgress).coerceAtLeast(1f)
                            ),
                            size = Size(size.width * smoothProgress, size.height)
                        )
                    }
                }
            }

            AnimatedContent(
                targetState = phase,
                transitionSpec = {
                    (fadeIn(tween(180)) + scaleIn(initialScale = 0.92f, animationSpec = tween(180)))
                        .togetherWith(fadeOut(tween(120)) + scaleOut(targetScale = 0.92f, animationSpec = tween(120)))
                },
                label = "fullDownloadMorphContent"
            ) { currentPhase ->
                when (currentPhase) {
                    DownloadMorphPhase.IDLE -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 16.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Download,
                                contentDescription = null,
                                tint = idleFg,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = idleLabel,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = idleFg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    DownloadMorphPhase.DOWNLOADING -> {
                        val pctText = if (progress == null) "Connecting…" else "${(smoothProgress * 100).toInt()}%"
                        val textTint = if (smoothProgress > 0.48f) idleFg else MaterialTheme.colorScheme.onSurface
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Spacer(modifier = Modifier.width(24.dp))
                            Text(
                                text = pctText,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = textTint
                            )
                            if (onCancel != null) {
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(Color.Black.copy(alpha = if (isDark) 0.28f else 0.14f))
                                        .clickable { onCancel() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Cancel download",
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            } else {
                                Spacer(modifier = Modifier.width(24.dp))
                            }
                        }
                    }

                    DownloadMorphPhase.DONE -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = doneGreen,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = doneLabel,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = doneGreen
                            )
                        }
                    }
                }
            }
        }
    }
}

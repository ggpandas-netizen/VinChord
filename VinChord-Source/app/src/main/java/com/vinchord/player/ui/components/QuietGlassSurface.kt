package com.vinchord.player.ui.components

import android.os.Build
import com.vinchord.player.ui.components.backdrop.backdrops.LayerBackdrop
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.Brush
import com.vinchord.player.data.local.GlassSurfaceStyle
import com.vinchord.player.ui.theme.LocalMotionPrefs
import com.vinchord.player.ui.theme.LocalPowerRenderPolicy
import com.vinchord.player.ui.theme.Motion
import com.vinchord.player.ui.theme.rememberSmoothContrastColor
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.hazeGlass
import kotlin.math.roundToInt
import androidx.compose.runtime.compositionLocalOf

/**
 * Shared backdrop source state provided by [com.vinchord.player.ui.VinChordApp]
 * so floating sibling surfaces (navbar, orbs, miniplayer, in-window overlays)
 * sample one single backdrop capture with zero nested blur passes.
 */
val LocalQuietGlassHazeState = staticCompositionLocalOf<HazeState?> { null }

/**
 * User-selected surface treatment for floating glass elements ONLY (navbar, mini-player,
 * menus, floating dialogs). Leaves the main app theme untouched.
 */
val LocalGlassSurfaceStyle = staticCompositionLocalOf { GlassSurfaceStyle.FROSTED }

/**
 * True while a full-screen interactive gesture/transition (Mini-Player ↔ Player drag,
 * song bridge flight, or lyrics sheet drag) is actively in motion. Switches Haze 2.2.0
 * to [HazePerformanceMode.Performance] (downsampled fewer-pass blur, zero visual pop).
 */
val LocalQuietGlassInteractiveMotion = compositionLocalOf { false }

/**
 * In-window overlay host rendered as a true sibling of `Modifier.hazeSource(...)`.
 * Keeps the entire background UI 100% sharp while frosting ONLY the floating card
 * or dropdown menu bounds.
 */
@Stable
class FrostedOverlayHost {
    internal class OverlayEntry(
        val id: Any,
        content: @Composable () -> Unit
    ) {
        var content by mutableStateOf(content)
    }

    internal val entries = mutableStateListOf<OverlayEntry>()

    fun upsert(id: Any, content: @Composable () -> Unit) {
        val existing = entries.firstOrNull { it.id == id }
        if (existing != null) {
            existing.content = content
        } else {
            entries.add(OverlayEntry(id, content))
        }
    }

    fun remove(id: Any) {
        entries.removeAll { it.id == id }
    }
}

val LocalFrostedOverlayHost = staticCompositionLocalOf<FrostedOverlayHost?> { null }

@Composable
fun FrostedOverlayHostLayer(
    host: FrostedOverlayHost,
    hazeState: HazeState,
    modifier: Modifier = Modifier
) {
    if (host.entries.isNotEmpty()) {
        CompositionLocalProvider(LocalQuietGlassHazeState provides hazeState) {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .zIndex(900f)
            ) {
                host.entries.forEach { entry ->
                    key(entry.id) {
                        entry.content()
                    }
                }
            }
        }
    }
}

enum class QuietGlassMode {
    /** Calm frosted backdrop blur (dialogs, sheets, menus, panels). */
    FROSTED_BLUR,
    /** Haze 2.2.0 refraction-driven Liquid Glass (floating nav pills, Mini-Player, orbs). */
    LIQUID_GLASS
}

@Immutable
data class QuietGlassTokens(
    val blurRadius: Dp,
    val tintColor: Color,
    val liquidTintColor: Color,
    val fallbackColor: Color,
    val borderColor: Color,
    val ambientShadowColor: Color,
    val spotShadowColor: Color,
    val noiseFactor: Float = 0.03f
)

object QuietGlassDefaults {
    // 2026 Haze 2.2.0 frosted + Liquid Glass tokens with subtle OLED anti-banding micro-grain
    val Light = QuietGlassTokens(
        blurRadius = 22.dp,
        tintColor = Color(0xFFF3EFE6).copy(alpha = 0.60f),
        liquidTintColor = Color.White.copy(alpha = 0.16f),
        fallbackColor = Color(0xFFEBE7DE).copy(alpha = 0.92f),
        borderColor = Color(0xFF161513).copy(alpha = 0.09f),
        ambientShadowColor = Color(0xFF161513).copy(alpha = 0.09f),
        spotShadowColor = Color(0xFF161513).copy(alpha = 0.12f),
        noiseFactor = 0.025f
    )

    val Dark = QuietGlassTokens(
        blurRadius = 22.dp,
        tintColor = Color(0xFF181A20).copy(alpha = 0.58f),
        liquidTintColor = Color(0xFF0C0E14).copy(alpha = 0.14f),
        fallbackColor = Color(0xFF1C1E24).copy(alpha = 0.93f),
        borderColor = Color.White.copy(alpha = 0.11f),
        ambientShadowColor = Color.Black.copy(alpha = 0.30f),
        spotShadowColor = Color.Black.copy(alpha = 0.36f),
        noiseFactor = 0.028f
    )

    val Amoled = QuietGlassTokens(
        blurRadius = 22.dp,
        tintColor = Color(0xFF0A0C10).copy(alpha = 0.64f),
        liquidTintColor = Color(0xFF06070B).copy(alpha = 0.15f),
        fallbackColor = Color(0xFF0E1015).copy(alpha = 0.95f),
        borderColor = Color.White.copy(alpha = 0.12f),
        ambientShadowColor = Color.Black.copy(alpha = 0.50f),
        spotShadowColor = Color.Black.copy(alpha = 0.58f),
        noiseFactor = 0.028f
    )

    @Composable
    fun resolveTokens(): QuietGlassTokens {
        val bgLuminance = MaterialTheme.colorScheme.background.luminance()
        return when {
            bgLuminance < 0.015f -> Amoled
            bgLuminance < 0.5f -> Dark
            else -> Light
        }
    }
}

/**
 * Subtle flat frosted floating surface (zero parallax tilt, zero glossy bevel sheen).
 * Parallax is reserved exclusively for the Player screen's vinyl & sleeve.
 */
@Composable
fun QuietGlassSurface(
    shape: Shape,
    modifier: Modifier = Modifier,
    hazeState: HazeState? = LocalQuietGlassHazeState.current,
    liquidBackdrop: LayerBackdrop? = LocalLiquidGlassBackdrop.current,
    blurRadius: Dp = Dp.Unspecified,
    tintColor: Color = Color.Unspecified,
    fallbackColor: Color = Color.Unspecified,
    borderWidth: Dp = 0.75.dp,
    borderColor: Color = Color.Unspecified,
    showBorder: Boolean = true,
    shadowElevation: Dp = 6.dp,
    blurEnabled: Boolean = true,
    glassMode: QuietGlassMode = QuietGlassMode.FROSTED_BLUR,
    progressive: HazeProgressive? = null,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    contentAlignment: Alignment = Alignment.TopStart,
    darkSurfaceOverride: Boolean? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val tokens = QuietGlassDefaults.resolveTokens()
    val surfaceStyle = LocalGlassSurfaceStyle.current
    val themeBg = MaterialTheme.colorScheme.background
    val isAppDark = themeBg.luminance() < 0.5f
    val isDarkSurface = darkSurfaceOverride
        ?: if (tintColor != Color.Unspecified) tintColor.luminance() < 0.45f else isAppDark
    val effectivePageBg = when {
        isDarkSurface && !isAppDark -> Color(0xFF0A0B0F)
        !isDarkSurface && isAppDark -> Color(0xFFF6F4EE)
        else -> themeBg
    }
    val materialTonalBg = when {
        isDarkSurface && !isAppDark -> Color(0xFF1A1C24)
        !isDarkSurface && isAppDark -> Color(0xFFF2EFE8)
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val materialOutline = if (isDarkSurface && !isAppDark) {
        Color.White.copy(alpha = 0.14f)
    } else if (!isDarkSurface && isAppDark) {
        Color.Black.copy(alpha = 0.10f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isDarkSurface) 0.45f else 0.60f)
    }
    val lowPower = LocalPowerRenderPolicy.current.isLowBatteryMode
    val interactiveMotion = LocalQuietGlassInteractiveMotion.current
    val resolvedPerformanceMode = if (interactiveMotion) {
        HazePerformanceMode.Performance
    } else {
        HazePerformanceMode.Default
    }

    val resolvedBlur = if (blurRadius == Dp.Unspecified) tokens.blurRadius else blurRadius
    val resolvedTint = if (tintColor == Color.Unspecified) tokens.tintColor else tintColor
    val resolvedLiquidTint = if (tintColor == Color.Unspecified) tokens.liquidTintColor else tintColor
    val resolvedFallback = if (fallbackColor == Color.Unspecified) tokens.fallbackColor else fallbackColor
    val resolvedBorder = if (borderColor == Color.Unspecified) tokens.borderColor else borderColor
    val cappedShadow = shadowElevation.coerceAtMost(8.dp)

    val effectiveGlassMode = when (surfaceStyle) {
        GlassSurfaceStyle.GLASSMORPHISM -> QuietGlassMode.LIQUID_GLASS
        GlassSurfaceStyle.FROSTED -> QuietGlassMode.FROSTED_BLUR
        GlassSurfaceStyle.MATERIAL -> QuietGlassMode.FROSTED_BLUR
    }

    val glassRefSurface = if (isDarkSurface) Color(0xFF1E2028) else Color(0xFFECEAE3)
    val smoothGlassOnSurface = rememberSmoothContrastColor(
        target = if (isDarkSurface) Color(0xFFF6F7FB) else MaterialTheme.colorScheme.onSurface,
        surface = glassRefSurface,
        minContrast = 6.5f
    )
    val smoothGlassOnVariant = rememberSmoothContrastColor(
        target = if (isDarkSurface) Color(0xFFD0D5E2) else MaterialTheme.colorScheme.onSurfaceVariant,
        surface = glassRefSurface,
        minContrast = 4.5f
    )
    val smoothContentColor = rememberSmoothContrastColor(
        target = if (contentColor == MaterialTheme.colorScheme.onSurface) smoothGlassOnSurface else contentColor,
        surface = glassRefSurface,
        minContrast = 4.6f
    )

    // In Glassmorphism mode, ALWAYS render authentic kyant0 liquid glass texture on buttons,
    // windows, menus, and searchbars (even when legacy Haze blurEnabled=false was passed).
    val useKyantLiquidGlass = surfaceStyle == GlassSurfaceStyle.GLASSMORPHISM &&
        !lowPower &&
        liquidBackdrop != null &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    if (useKyantLiquidGlass && liquidBackdrop != null) {
        val glassColorScheme = MaterialTheme.colorScheme.copy(
            onSurface = smoothGlassOnSurface,
            onSurfaceVariant = smoothGlassOnVariant,
            onBackground = smoothGlassOnSurface
        )
        Box(
            modifier = modifier.vinChordLiquidGlass(
                shape = shape,
                page = liquidBackdrop,
                isDarkSurface = isDarkSurface,
                pageBgColor = effectivePageBg,
                lens = true,
                rim = showBorder
            ),
            contentAlignment = contentAlignment
        ) {
            MaterialTheme(colorScheme = glassColorScheme) {
                CompositionLocalProvider(LocalContentColor provides smoothContentColor) {
                    content()
                }
            }
        }
        return
    }

    val useHardwareBlur = surfaceStyle != GlassSurfaceStyle.MATERIAL &&
        blurEnabled &&
        !lowPower &&
        hazeState != null &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        resolvedBlur > 0.dp

    val effectiveBlurRadius = when (surfaceStyle) {
        GlassSurfaceStyle.GLASSMORPHISM -> 3.5.dp
        else -> resolvedBlur
    }
    val effectiveBackdropTint = when (surfaceStyle) {
        GlassSurfaceStyle.GLASSMORPHISM -> resolvedLiquidTint
        else -> resolvedTint
    }

    val blurStyle = remember(effectiveBlurRadius, effectivePageBg, effectiveBackdropTint, resolvedFallback, tokens.noiseFactor, progressive) {
        HazeBlurStyle {
            blurEnabled(true)
            blurRadius(effectiveBlurRadius)
            backgroundColor(effectivePageBg)
            colorEffects(listOf(HazeColorEffect.tint(effectiveBackdropTint)))
            fallbackColorEffect(HazeColorEffect.tint(resolvedFallback))
            noiseFactor(tokens.noiseFactor)
            progressive(progressive)
        }
    }

    val glassmorphismBorderBrush = remember(isDarkSurface) {
        if (isDarkSurface) {
            Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.28f),
                    Color.White.copy(alpha = 0.08f),
                    Color.White.copy(alpha = 0.16f)
                )
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.85f),
                    Color.White.copy(alpha = 0.30f),
                    Color.Black.copy(alpha = 0.10f)
                )
            )
        }
    }

    val surfaceModifier = modifier
        .then(
            if (cappedShadow > 0.dp) {
                Modifier.shadow(
                    elevation = cappedShadow,
                    shape = shape,
                    ambientColor = tokens.ambientShadowColor,
                    spotColor = tokens.spotShadowColor,
                    clip = false
                )
            } else {
                Modifier
            }
        )
        .clip(shape)
        .then(
            when {
                surfaceStyle == GlassSurfaceStyle.MATERIAL -> {
                    Modifier.background(color = materialTonalBg, shape = shape)
                }
                useHardwareBlur && hazeState != null -> {
                    // Both FROSTED and GLASSMORPHISM run blur + AGSL edge refraction on the dedicated
                    // sibling backdrop Box below so foreground icons and text stay 100% razor-sharp.
                    Modifier
                }
                surfaceStyle == GlassSurfaceStyle.GLASSMORPHISM -> {
                    Modifier.background(
                        color = if (isDarkSurface) Color(0xFF10131B).copy(alpha = 0.72f) else Color.White.copy(alpha = 0.56f),
                        shape = shape
                    )
                }
                else -> {
                    Modifier.background(color = resolvedFallback, shape = shape)
                }
            }
        )
        .then(
            if (showBorder && borderWidth > 0.dp) {
                when (surfaceStyle) {
                    GlassSurfaceStyle.GLASSMORPHISM -> {
                        Modifier.liquidGlassRimOverlay(
                            shape = shape,
                            isDarkSurface = isDarkSurface,
                            rimWidth = (borderWidth + 0.25.dp),
                            rainbowIntensity = 0.0f,
                            enableSpecular = true
                        )
                    }
                    GlassSurfaceStyle.MATERIAL -> {
                        Modifier.border(width = borderWidth, color = materialOutline, shape = shape)
                    }
                    GlassSurfaceStyle.FROSTED -> {
                        Modifier.border(width = borderWidth, color = resolvedBorder, shape = shape)
                    }
                }
            } else {
                Modifier
            }
        )

    val glassColorScheme = if (isDarkSurface && surfaceStyle != GlassSurfaceStyle.MATERIAL) {
        MaterialTheme.colorScheme.copy(
            onSurface = Color(0xFFF6F7FB),
            onSurfaceVariant = Color(0xFFCED3DF)
        )
    } else {
        MaterialTheme.colorScheme
    }
    val resolvedContentColor = if (isDarkSurface && surfaceStyle != GlassSurfaceStyle.MATERIAL && contentColor == MaterialTheme.colorScheme.onSurface) {
        Color(0xFFF6F7FB)
    } else {
        contentColor
    }

    Box(modifier = surfaceModifier, contentAlignment = contentAlignment) {
        if (useHardwareBlur && hazeState != null) {
            val isCrystalGlass = surfaceStyle == GlassSurfaceStyle.GLASSMORPHISM
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .hazeBlur(
                        input = HazeInput.Sources(hazeState),
                        style = blurStyle,
                        performanceMode = resolvedPerformanceMode
                    )
                    .then(
                        if (isCrystalGlass) {
                            Modifier.liquidGlassRefractionEffect(
                                shape = shape,
                                refractionDp = 22.dp,
                                rimWidthDp = 22.dp,
                                dispersion = 1.30f,
                                vibrancy = 1.18f,
                                fresnelStrength = 0.68f,
                                tintColor = Color.Transparent,
                                tintAlpha = 0.0f,
                                enabled = !lowPower
                            )
                        } else {
                            Modifier
                        }
                    )
            )
        }
        MaterialTheme(colorScheme = glassColorScheme) {
            CompositionLocalProvider(LocalContentColor provides resolvedContentColor) {
                content()
            }
        }
    }
}

/**
 * Anchored in-window frosted dropdown panel with crisp bidirectional spring animation
 * (smooth spring open AND smooth spring retract on close, zero parallax).
 */
@Composable
fun QuietGlassDropdownPanel(
    expanded: Boolean,
    anchorBounds: Rect?,
    onDismissRequest: () -> Unit,
    menuWidth: Dp = 216.dp,
    alignEnd: Boolean = false,
    centerToAnchor: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val host = LocalFrostedOverlayHost.current
    val callerHazeState = LocalQuietGlassHazeState.current
    val callerLiquidBackdrop = LocalLiquidGlassBackdrop.current
    val motionPrefs = LocalMotionPrefs.current
    val lowPower = motionPrefs.reduced || motionPrefs.lowPower || LocalPowerRenderPolicy.current.isLowBatteryMode
    val overlayId = remember { Any() }
    val animProgress = remember { Animatable(0f) }
    var keepMounted by remember { mutableStateOf(expanded) }

    val latestExpanded by rememberUpdatedState(expanded)
    val latestAnchorBounds by rememberUpdatedState(anchorBounds)
    val latestOnDismiss by rememberUpdatedState(onDismissRequest)
    val latestMenuWidth by rememberUpdatedState(menuWidth)
    val latestAlignEnd by rememberUpdatedState(alignEnd)
    val latestCenterToAnchor by rememberUpdatedState(centerToAnchor)
    val latestContent by rememberUpdatedState(content)
    val latestCallerHaze by rememberUpdatedState(callerHazeState)
    val latestCallerLiquidBackdrop by rememberUpdatedState(callerLiquidBackdrop)

    LaunchedEffect(expanded, lowPower) {
        if (expanded) {
            keepMounted = true
            if (lowPower) {
                animProgress.snapTo(1f)
            } else {
                animProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.76f, stiffness = 460f)
                )
            }
        } else if (keepMounted) {
            if (lowPower) {
                animProgress.snapTo(0f)
            } else {
                animProgress.animateTo(
                    targetValue = 0f,
                    animationSpec = Motion.interactive()
                )
            }
            keepMounted = false
            host?.remove(overlayId)
        }
    }

    if (expanded) {
        BackHandler(enabled = true) { latestOnDismiss() }
    }

    if (host != null) {
        LaunchedEffect(keepMounted) {
            if (keepMounted) {
                host.upsert(overlayId) {
                    val effectiveHaze = latestCallerHaze ?: LocalQuietGlassHazeState.current
                    val effectiveLiquidBackdrop = latestCallerLiquidBackdrop ?: LocalLiquidGlassBackdrop.current
                    CompositionLocalProvider(
                        LocalQuietGlassHazeState provides effectiveHaze,
                        LocalLiquidGlassBackdrop provides effectiveLiquidBackdrop
                    ) {
                        val density = LocalDensity.current
                        val scrimModifier = if (latestExpanded) {
                            Modifier
                                .fillMaxSize()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { latestOnDismiss() }
                                )
                        } else {
                            Modifier.fillMaxSize()
                        }
                        BoxWithConstraints(modifier = scrimModifier) {
                            val maxW = constraints.maxWidth
                            val maxH = constraints.maxHeight
                            val curWidth = latestMenuWidth
                            val curAlignEnd = latestAlignEnd
                            val curCenterToAnchor = latestCenterToAnchor
                            val curAnchor = latestAnchorBounds
                            val menuWidthPx = with(density) { curWidth.roundToPx() }
                            val marginPx = with(density) { 12.dp.roundToPx() }
                            val gapPx = with(density) { 8.dp.roundToPx() }
                            var measuredHeightPx by remember(overlayId) { mutableIntStateOf(0) }
                            val effectiveMenuHeightPx = if (measuredHeightPx > 0) measuredHeightPx else with(density) { 156.dp.roundToPx() }

                            val rawX = if (curAnchor != null) {
                                when {
                                    curCenterToAnchor -> (curAnchor.center.x - menuWidthPx / 2f).roundToInt()
                                    curAlignEnd -> curAnchor.right.roundToInt() - menuWidthPx
                                    else -> curAnchor.left.roundToInt()
                                }
                            } else {
                                when {
                                    curCenterToAnchor -> (maxW - menuWidthPx) / 2
                                    curAlignEnd -> maxW - menuWidthPx - marginPx
                                    else -> marginPx
                                }
                            }
                            val clampedX = rawX.coerceIn(marginPx, (maxW - menuWidthPx - marginPx).coerceAtLeast(marginPx))

                            val opensUpward = curAnchor != null &&
                                (curAnchor.bottom.roundToInt() + gapPx + effectiveMenuHeightPx > maxH - marginPx) &&
                                (curAnchor.top.roundToInt() > effectiveMenuHeightPx + marginPx)

                            val rawY = if (curAnchor != null) {
                                if (opensUpward) {
                                    (curAnchor.top.roundToInt() - effectiveMenuHeightPx - gapPx).coerceAtLeast(marginPx)
                                } else {
                                    curAnchor.bottom.roundToInt() + gapPx
                                }
                            } else {
                                with(density) { 96.dp.roundToPx() }
                            }
                            val clampedY = rawY.coerceIn(marginPx, (maxH - effectiveMenuHeightPx - marginPx).coerceAtLeast(marginPx))

                            val originPivotX = if (curAnchor != null && menuWidthPx > 0) {
                                ((curAnchor.center.x - clampedX) / menuWidthPx.toFloat()).coerceIn(0.06f, 0.94f)
                            } else {
                                if (curAlignEnd) 0.92f else 0.08f
                            }
                            val originPivotY = if (opensUpward) 1.0f else 0.0f

                            Box(
                                modifier = Modifier
                                    .offset { IntOffset(clampedX, clampedY) }
                                    .graphicsLayer {
                                        val p = animProgress.value.coerceIn(0f, 1.08f)
                                        val sc = 0.78f + 0.22f * p
                                        scaleX = sc
                                        scaleY = sc
                                        val travelPx = 10.dp.toPx()
                                        translationY = (1f - p) * (if (opensUpward) travelPx else -travelPx)
                                        // Hide until first measure pass completes so upward menus never jump on Frame 0
                                        alpha = if (measuredHeightPx > 0) p.coerceIn(0f, 1f) else 0f
                                        transformOrigin = TransformOrigin(
                                            pivotFractionX = originPivotX,
                                            pivotFractionY = originPivotY
                                        )
                                    }
                            ) {
                                QuietGlassSurface(
                                    shape = RoundedCornerShape(18.dp),
                                    shadowElevation = 8.dp,
                                    modifier = Modifier
                                        .width(curWidth)
                                        .heightIn(max = 380.dp)
                                        .onSizeChanged { sz ->
                                            if (sz.height > 0 && sz.height != measuredHeightPx) {
                                                measuredHeightPx = sz.height
                                            }
                                        }
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = {}
                                        )
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .verticalScroll(rememberScrollState())
                                            .padding(vertical = 6.dp),
                                        content = latestContent
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                host.remove(overlayId)
            }
        }
        DisposableEffect(overlayId) {
            onDispose { host.remove(overlayId) }
        }
    }
}

@Composable
fun QuietGlassMenuRow(
    label: String,
    selected: Boolean = false,
    icon: ImageVector? = null,
    trailingText: String? = null,
    textColor: Color = Color.Unspecified,
    onClick: () -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val resolvedTextColor = when {
        textColor != Color.Unspecified -> textColor
        selected -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (selected) {
                    if (isDark) Color.White.copy(alpha = 0.09f) else Color.Black.copy(alpha = 0.065f)
                } else {
                    Color.Transparent
                }
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (textColor != Color.Unspecified) textColor else if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = resolvedTextColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (!trailingText.isNullOrBlank()) {
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = trailingText,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = resolvedTextColor
            )
        }
    }
}

package com.vinchord.player.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import coil3.compose.AsyncImage
import com.vinchord.player.ui.components.LocalParallaxTilt
import com.vinchord.player.ui.components.VinylArtBucket
import com.vinchord.player.ui.components.liquidGlassRefractionEffect
import com.vinchord.player.ui.components.liquidGlassRimOverlay
import com.vinchord.player.ui.components.rememberVinylArtRequest
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import com.vinchord.player.ui.theme.Motion
import com.vinchord.player.ui.theme.VinylSleeveShape
import kotlin.math.abs

/**
 * Simple minimalist Liquid Glass Player Stage:
 * - Clean full-bleed album artwork framed in VinChord's signature 18.dp sleeve corners.
 * - Floating GPU-blurred ambient shadow with gentle breathing lift on playback.
 * - Physics-real AGSL convex glass edge refraction + prismatic RGB rainbow rim reacting
 *   to device tilt in the Draw phase (zero per-frame Compose recomposition, locked 120Hz).
 * - Pixel-locked anchors & swipe-to-dismiss parity with [SongToPlayerBridge].
 */
@Composable
fun LiquidGlassStage(
    trackId: Long?,
    sleeveArtworkUri: String,
    playWhenReady: Boolean,
    hasActiveTrack: Boolean,
    reducedMotion: Boolean,
    anchors: DiscAnchors,
    sleeveVisible: () -> Boolean = { true },
    onPauseRequested: () -> Unit,
    onPlayRequested: () -> Unit,
    onVerticalDragDelta: (Float) -> Unit = {},
    onVerticalDragStopped: (Float) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val dynamicAccent = LocalVinylDynamicAccent.current
    val parallax = LocalParallaxTilt.current

    val liftProgress by animateFloatAsState(
        targetValue = if (playWhenReady && hasActiveTrack) 1f else 0f,
        animationSpec = if (reducedMotion) Motion.reduced() else Motion.sheet(),
        label = "liquidGlassLift"
    )

    val stageAccent by animateColorAsState(
        targetValue = dynamicAccent,
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 420, easing = FastOutSlowInEasing),
        label = "liquidGlassAccent"
    )

    val sleeveReq = rememberVinylArtRequest(sleeveArtworkUri, VinylArtBucket.HERO_720, VinylArtBucket.GRID_320)
    val shadowTextures = remember { StageShadowTextures.obtain() }
    val stageSizeDp = (configuration.screenWidthDp * 0.78f).coerceIn(248f, 332f).dp

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(stageSizeDp + 24.dp),
        contentAlignment = Alignment.Center
    ) {
        // 1. GPU-cached floating ambient + contact drop shadow (zero BlurMaskFilter per frame)
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = if (sleeveVisible()) 1f else 0f
                }
        ) {
            val shadowCol = computeTintedShadowColor(stageAccent, isDark)
            val liveSidePx = stageSizeDp.toPx() * stageSleeveScale(liftProgress)
            val pxShift = if (!reducedMotion && parallax != null) -parallax.tiltX * 4.5f.dp.toPx() else 0f
            val pyShift = if (!reducedMotion && parallax != null) -parallax.tiltY * 3.5f.dp.toPx() else 0f
            drawCachedSleeveShadow(
                shadows = shadowTextures,
                centerX = size.width * 0.5f,
                centerY = size.height * 0.5f + stageSleeveOffsetYDp(liftProgress).dp.toPx(),
                sleeveSidePx = liveSidePx,
                lift = liftProgress,
                strength = 1f,
                tintedShadow = shadowCol,
                isDark = isDark,
                parallaxOffsetX = pxShift,
                parallaxOffsetY = pyShift
            )
        }

        // 2. Floating Optical Glass Album Sleeve (18.dp corners matching VinChord signature)
        Box(
            modifier = Modifier
                .size(stageSizeDp)
                .aspectRatio(1f)
                .onGloballyPositioned { coords ->
                    if (coords.isAttached) anchors.stageCoords = coords
                }
                .graphicsLayer {
                    alpha = if (sleeveVisible()) 1f else 0f
                    val s = stageSleeveScale(liftProgress)
                    scaleX = s
                    scaleY = s
                    translationY = stageSleeveOffsetYDp(liftProgress).dp.toPx()
                    if (!reducedMotion && parallax != null) {
                        cameraDistance = 20f * density.density
                        translationX = parallax.tiltX * 4.0f.dp.toPx()
                        rotationY = parallax.tiltX * 2.4f
                        rotationX = -parallax.tiltY * 2.0f
                    }
                }
                .pointerInput(trackId, playWhenReady, hasActiveTrack) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var totalDy = 0f
                        var totalDx = 0f
                        var draggingDown = false
                        val touchSlop = viewConfiguration.touchSlop
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                if (draggingDown) {
                                    onVerticalDragStopped(totalDy)
                                } else if (abs(totalDx) < touchSlop && abs(totalDy) < touchSlop && hasActiveTrack) {
                                    if (playWhenReady) onPauseRequested() else onPlayRequested()
                                }
                                break
                            }
                            val dx = change.position.x - change.previousPosition.x
                            val dy = change.position.y - change.previousPosition.y
                            totalDx += dx
                            totalDy += dy
                            if (!draggingDown && totalDy > touchSlop && abs(totalDy) > abs(totalDx) * 1.15f) {
                                draggingDown = true
                            }
                            if (draggingDown) {
                                change.consume()
                                onVerticalDragDelta(dy)
                            }
                        }
                    }
                }
                .clip(VinylSleeveShape)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                // Physics-real AGSL convex glass edge refraction & RGB dispersion on the artwork bezel
                .liquidGlassRefractionEffect(
                    shape = VinylSleeveShape,
                    refractionDp = 6.5.dp,
                    rimWidthDp = 16.dp,
                    dispersion = 1.25f,
                    vibrancy = 1.08f,
                    fresnelStrength = 0.72f,
                    tintColor = Color.White,
                    tintAlpha = 0.015f,
                    enabled = !reducedMotion
                )
                // Universal API 29+ diagonal Fresnel specular + subtle prismatic rim
                .liquidGlassRimOverlay(
                    shape = VinylSleeveShape,
                    isDarkSurface = isDark,
                    rimWidth = 1.25.dp,
                    rainbowIntensity = 0.30f,
                    enableSpecular = true
                ),
            contentAlignment = Alignment.Center
        ) {
            if (sleeveArtworkUri.isNotBlank()) {
                AsyncImage(
                    model = sleeveReq,
                    contentDescription = "Album artwork",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Default.MusicNote,
                    contentDescription = null,
                    tint = stageAccent,
                    modifier = Modifier.size(64.dp)
                )
            }

            // Ultra-subtle optical top-edge glass sheen gliding with tilt (zero milky wash)
            Canvas(modifier = Modifier.fillMaxSize()) {
                val tx = if (!reducedMotion && parallax != null) parallax.tiltX else 0f
                val ty = if (!reducedMotion && parallax != null) parallax.tiltY else 0f
                val cornerPx = 18.dp.toPx()
                val sheenBrush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = lerp(0.11f, 0.17f, liftProgress)),
                        Color.White.copy(alpha = 0.02f),
                        Color.Transparent,
                        Color.White.copy(alpha = 0.04f)
                    ),
                    start = Offset(size.width * (0.08f + tx * 0.14f), size.height * (0.04f + ty * 0.10f)),
                    end = Offset(size.width * (0.85f + tx * 0.10f), size.height * (0.92f + ty * 0.10f))
                )
                drawRoundRect(
                    brush = sheenBrush,
                    topLeft = Offset.Zero,
                    size = Size(size.width, size.height),
                    cornerRadius = CornerRadius(cornerPx, cornerPx)
                )
            }
        }
    }
}

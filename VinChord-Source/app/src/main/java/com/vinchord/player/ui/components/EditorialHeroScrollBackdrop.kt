package com.vinchord.player.ui.components

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.vinchord.player.data.local.GlassSurfaceStyle
import com.vinchord.player.ui.theme.LocalPowerRenderPolicy
import com.vinchord.player.ui.components.backdrop.backdrops.layerBackdrop
import com.vinchord.player.ui.components.backdrop.backdrops.rememberLayerBackdrop
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource

/**
 * Shared seamless Editorial Hero Scroll-Blur container for Albums, Artists, and Playlists.
 *
 * - Keeps the hero artwork full-bleed behind the entire viewport with zero hard bottom border.
 * - As the user scrolls, the title, metadata, action buttons, and tracks scroll upward together
 *   while the artwork behind them smoothly blurs (hardware RenderEffect on Android 12+) and dims.
 * - Provides a dedicated Hero-only backdrop (Kyant0 Liquid Glass / Haze Frosted Glass) to the
 *   scrolling content layer so action buttons (Play, Shuffle, Bio, Smart, +) render live glass
 *   without self-sampling, while the outer [RevampGlassBackdropHost] provides live glass to the
 *   floating top chrome pills.
 */
@Composable
fun EditorialHeroScrollContainer(
    listState: LazyListState,
    heroArtworkUri: String,
    heroContentDescription: String,
    modifier: Modifier = Modifier,
    heroAlignment: Alignment = Alignment.Center,
    blurDistanceDp: Dp = 260.dp,
    maxBlurDp: Dp = 28.dp,
    heroFallbackContent: (@Composable BoxScope.() -> Unit)? = null,
    overlayTopChrome: @Composable BoxScope.() -> Unit,
    scrollingContent: @Composable BoxScope.() -> Unit
) {
    val surfaceBg = MaterialTheme.colorScheme.background
    val density = LocalDensity.current
    val blurDistancePx = with(density) { blurDistanceDp.toPx().coerceAtLeast(1f) }
    val maxBlurPx = with(density) { maxBlurDp.toPx() }
    val lowPower = LocalPowerRenderPolicy.current.isLowBatteryMode

    val scrollProgress by remember(listState, blurDistancePx) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) {
                1f
            } else {
                (listState.firstVisibleItemScrollOffset.toFloat() / blurDistancePx).coerceIn(0f, 1f)
            }
        }
    }

    val activeGlassStyle = LocalGlassSurfaceStyle.current
    val isFrosted = activeGlassStyle == GlassSurfaceStyle.FROSTED && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val isGlassmorphism = activeGlassStyle == GlassSurfaceStyle.GLASSMORPHISM && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val heroHazeState = remember { HazeState() }
    val heroLiquidBackdrop = rememberLayerBackdrop()

    RevampGlassBackdropHost(
        modifier = modifier.fillMaxSize(),
        showAmbientGradient = false,
        backdropContent = {
            Box(modifier = Modifier.fillMaxSize()) {
                // Layer 1: Full-bleed Hero Artwork that smoothly blurs & dims as content scrolls up
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(surfaceBg)
                        .clipToBounds()
                        .then(if (isFrosted) Modifier.hazeSource(state = heroHazeState) else Modifier)
                        .then(if (isGlassmorphism) Modifier.layerBackdrop(heroLiquidBackdrop) else Modifier)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val p = scrollProgress
                                val scale = 1f + (p * 0.08f)
                                scaleX = scale
                                scaleY = scale
                                if (!lowPower && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    val r = p * maxBlurPx
                                    renderEffect = if (r > 0.5f) {
                                        AndroidRenderEffect
                                            .createBlurEffect(r, r, Shader.TileMode.CLAMP)
                                            .asComposeRenderEffect()
                                    } else {
                                        null
                                    }
                                }
                            }
                    ) {
                        if (heroArtworkUri.isNotBlank()) {
                            AsyncImage(
                                model = rememberVinylArtRequest(heroArtworkUri, VinylArtBucket.HERO_720, VinylArtBucket.GRID_320),
                                contentDescription = heroContentDescription,
                                contentScale = ContentScale.Crop,
                                alignment = heroAlignment,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else if (heroFallbackContent != null) {
                            heroFallbackContent()
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(surfaceBg)
                            )
                        }
                    }

                    // Top readability scrim behind status bar & floating header pills
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(132.dp)
                            .align(Alignment.TopCenter)
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color.Black.copy(alpha = 0.52f),
                                    0.52f to Color.Black.copy(alpha = 0.22f),
                                    1.0f to Color.Transparent
                                )
                            )
                    )

                    // Seamless editorial bottom melt — zero hard border anywhere
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.00f to Color.Transparent,
                                    0.34f to Color.Transparent,
                                    0.54f to surfaceBg.copy(alpha = 0.52f),
                                    0.72f to surfaceBg.copy(alpha = 0.88f),
                                    0.88f to surfaceBg.copy(alpha = 0.97f),
                                    1.00f to surfaceBg
                                )
                            )
                    )

                    // Smooth scroll-driven atmospheric veil so scrolled tracks stay crisp & legible
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = scrollProgress * 0.72f }
                            .background(surfaceBg)
                    )
                }

                // Layer 2: Scrolling title, glass action buttons & songs sampling the Hero Artwork
                CompositionLocalProvider(
                    LocalQuietGlassHazeState provides if (isFrosted) heroHazeState else null,
                    LocalLiquidGlassBackdrop provides if (isGlassmorphism) heroLiquidBackdrop else null
                ) {
                    scrollingContent()
                }
            }
        },
        overlayContent = overlayTopChrome
    )
}

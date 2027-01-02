package com.vinchord.player.ui.components

import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vinchord.player.data.local.GlassSurfaceStyle
import com.vinchord.player.ui.components.backdrop.Backdrop
import com.vinchord.player.ui.components.backdrop.BackdropEffectScope
import com.vinchord.player.ui.components.backdrop.backdrops.LayerBackdrop
import com.vinchord.player.ui.components.backdrop.drawBackdrop
import com.vinchord.player.ui.components.backdrop.effects.blur
import com.vinchord.player.ui.components.backdrop.effects.colorControls
import com.vinchord.player.ui.components.backdrop.effects.lens
import com.vinchord.player.ui.components.backdrop.highlight.Highlight
import com.vinchord.player.ui.components.backdrop.shadow.Shadow
import com.vinchord.player.ui.theme.LocalMotionPrefs
import com.vinchord.player.ui.theme.LocalPowerRenderPolicy
import com.vinchord.player.ui.theme.Motion
import com.vinchord.player.ui.theme.vinylBouncyTouch

/**
 * Shared recorded page [LayerBackdrop] for Kyant0/backdrop Liquid Glass refraction.
 * Provided by VinChordApp (and PlayerScreen / HomeScreen hero) so floating bars, pills,
 * dialogs, and Glassmorphism buttons can sample unclipped surrounding pixels at 0.33x scale.
 */
val LocalLiquidGlassBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }

private const val GLASS_RESOLUTION_SCALE = 0.25f
private const val THIN_DP = 56f
private const val LARGE_DP = 200f
private const val PRESS_BULGE = 0.35f

private val DarkGlassThinTint = Color(0xFF1C1C22).copy(alpha = 0.42f)
private val LightGlassThinTint = Color(0xFFF6F4EE).copy(alpha = 0.30f)
private val GlassShadowSpec = Shadow(radius = 18.dp, color = Color.Black.copy(alpha = 0.22f))
private val DarkGlassHighlight = Highlight(width = 0.75.dp, alpha = 0.90f)
private val LightGlassHighlight = Highlight(width = 0.85.dp, alpha = 0.78f)

private fun mixFloat(a: Float, b: Float, t: Float): Float = a + (b - a) * t

/**
 * Physics-accurate Kyant0/backdrop Liquid Glass modifier:
 * - Samples unclipped recorded page pixels at 0.33x resolution (9x fewer GPU pixels, 120Hz).
 * - Pre-blur vibrancy boost (`saturation = 1.6f`) so album art glows richly through the glass.
 * - Size-adaptive blur (`3.5dp` on thin bars/buttons → `14dp` on large sheets/dialogs).
 * - Android 13+ 3D convex Snell `lens` refraction with 7-band corner-weighted chromatic dispersion
 *   and interactive press-bulge.
 * - Additive (`BlendMode.Plus`) AGSL specular rim highlight.
 */
@Composable
fun Modifier.vinChordLiquidGlass(
    shape: Shape,
    page: LayerBackdrop,
    isDarkSurface: Boolean,
    pageBgColor: Color,
    lens: Boolean = true,
    rim: Boolean = true,
    chromaticAberration: Boolean = false,
    press: (() -> Float)? = null
): Modifier {
    val motionPrefs = LocalMotionPrefs.current
    val lowPower = motionPrefs.reduced || motionPrefs.lowPower || LocalPowerRenderPolicy.current.isLowBatteryMode
    val backdrop = remember(page, pageBgColor, isDarkSurface) {
        VinChordPageBackdrop(page = page, pageBgColor = pageBgColor, isDarkSurface = isDarkSurface)
    }
    val bend = lens && !lowPower && shape is CornerBasedShape && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val tint = if (isDarkSurface) DarkGlassThinTint else LightGlassThinTint
    val largeTintAlpha = if (isDarkSurface) 0.60f else 0.56f
    val highlightSpec = if (isDarkSurface) DarkGlassHighlight else LightGlassHighlight

    val effects = remember(bend, chromaticAberration, press, isDarkSurface) {
        val block: BackdropEffectScope.() -> Unit = {
            val k = GLASS_RESOLUTION_SCALE
            val minDp = size.minDimension / k / density
            val depth = ((minDp - THIN_DP) / (LARGE_DP - THIN_DP)).coerceIn(0f, 1f)
            colorControls(
                brightness = if (isDarkSurface) -0.03f else 0.02f,
                saturation = 1.6f
            )
            blur(mixFloat(3.5f, 14f, depth) * density * k)
            if (bend) {
                val bulge = 1f + PRESS_BULGE * (press?.invoke() ?: 0f)
                val height = mixFloat((minDp * 0.42f).coerceAtMost(22f), 30f, depth)
                val amount = height * mixFloat(1.7f, 1.2f, depth) * bulge
                lens(
                    refractionHeight = height * density * k,
                    refractionAmount = amount * density * k,
                    depthEffect = true,
                    chromaticAberration = chromaticAberration
                )
            }
        }
        block
    }

    val surface = remember(tint, largeTintAlpha) {
        val block: DrawScope.() -> Unit = {
            val depth = ((size.minDimension / density - THIN_DP) / (LARGE_DP - THIN_DP)).coerceIn(0f, 1f)
            drawRect(
                color = tint.copy(alpha = mixFloat(tint.alpha, largeTintAlpha, depth)),
                size = size
            )
        }
        block
    }

    val layerBlock = remember(press) {
        press?.let { p ->
            val block: GraphicsLayerScope.() -> Unit = {
                val s = 1f - 0.04f * p()
                scaleX = s
                scaleY = s
            }
            block
        }
    }

    return drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = effects,
        highlight = if (rim) ({ highlightSpec }) else null,
        shadow = if (rim) ({ GlassShadowSpec }) else null,
        layerBlock = layerBlock,
        onDrawSurface = surface,
        backdropScale = GLASS_RESOLUTION_SCALE
    )
}

@Composable
fun rememberLiquidGlassPress(source: InteractionSource?): (() -> Float)? {
    val reduced = LocalMotionPrefs.current.reduced
    if (source == null || reduced) return null
    val pressed by source.collectIsPressedAsState()
    val progress = animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = if (pressed) Motion.interactive() else Motion.pressRelease(),
        label = "vinChordGlassPress"
    )
    return remember(progress) { { progress.value } }
}

/**
 * Unified sleek circular chevron back button used consistently across every screen in VinChord.
 * - In [GlassSurfaceStyle.GLASSMORPHISM]: renders as a live environment-reactive Liquid Glass
 *   circular button with press-bulge refraction.
 * - In [GlassSurfaceStyle.FROSTED] & [GlassSurfaceStyle.MATERIAL]: renders as the classic
 *   circular `surfaceVariant` chevron button.
 */
@Composable
fun VinylBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    contentDescription: String = "Back",
    tint: Color = MaterialTheme.colorScheme.onBackground
) {
    val surfaceStyle = LocalGlassSurfaceStyle.current
    val isDarkSurface = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val interactionSource = remember { MutableInteractionSource() }
    val press = rememberLiquidGlassPress(interactionSource)
    val liquidBackdrop = LocalLiquidGlassBackdrop.current

    if (surfaceStyle == GlassSurfaceStyle.GLASSMORPHISM) {
        val iconTint = if (isDarkSurface) Color(0xFFF6F7FB) else Color(0xFF141312)
        if (liquidBackdrop != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Box(
                modifier = modifier
                    .size(size)
                    .vinylBouncyTouch(pressedScale = 0.89f)
                    .vinChordLiquidGlass(
                        shape = CircleShape,
                        page = liquidBackdrop,
                        isDarkSurface = isDarkSurface,
                        pageBgColor = MaterialTheme.colorScheme.background,
                        lens = true,
                        rim = true,
                        press = press
                    )
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onClick
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = contentDescription,
                    tint = iconTint,
                    modifier = Modifier.size(22.dp)
                )
            }
        } else {
            QuietGlassSurface(
                shape = CircleShape,
                shadowElevation = 3.dp,
                borderWidth = 0.8.dp,
                contentColor = iconTint,
                contentAlignment = Alignment.Center,
                modifier = modifier
                    .size(size)
                    .vinylBouncyTouch(pressedScale = 0.89f)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onClick
                    )
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = contentDescription,
                    tint = iconTint,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    } else {
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = modifier
                .size(size)
                .vinylBouncyTouch(pressedScale = 0.89f)
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = contentDescription,
                    tint = tint,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

private class VinChordPageBackdrop(
    private val page: LayerBackdrop,
    private val pageBgColor: Color,
    private val isDarkSurface: Boolean
) : Backdrop {
    override val isCoordinatesDependent: Boolean = true

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?
    ) {
        val source = page.layerCoordinates
        page.moves
        val attached = coordinates != null && source != null && source.isAttached && coordinates.isAttached &&
            !page.isInsideSource(coordinates)
        val sameWindow = attached && source!!.findRoot() === coordinates!!.findRoot()
        val usable = attached && (sameWindow || Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
        val fallbackFill = if (isDarkSurface) Color(0xFF14161D) else Color(0xFFEBE7DE)
        drawRect(if (usable) pageBgColor else fallbackFill, topLeft = FAR_TOP_LEFT, size = FAR_SIZE)
        if (!usable) return
        if (sameWindow) {
            with(page) { drawBackdrop(density, coordinates, layerBlock) }
        } else {
            val surface = coordinates!!.positionOnScreen()
            with(page) { drawSources { src -> surface - src.positionOnScreen() } }
        }
    }

    private companion object {
        val FAR_TOP_LEFT = Offset(-20_000f, -20_000f)
        val FAR_SIZE = Size(40_000f, 40_000f)
    }
}

private fun LayoutCoordinates.findRoot(): LayoutCoordinates {
    var c = this
    while (true) c = c.parentCoordinates ?: return c
}

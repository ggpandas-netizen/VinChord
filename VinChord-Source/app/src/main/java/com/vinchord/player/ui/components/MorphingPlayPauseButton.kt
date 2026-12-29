package com.vinchord.player.ui.components

import android.content.Context
import com.vinchord.player.ui.theme.LocalGlassSurfaceStyle
import com.vinchord.player.ui.theme.GlassSurfaceStyle
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clip
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.border
import android.util.LruCache
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.palette.graphics.Palette
import com.vinchord.player.ui.theme.LocalMotionPrefs
import com.vinchord.player.ui.theme.LocalPowerRenderPolicy
import com.vinchord.player.ui.theme.Motion
import com.vinchord.player.ui.theme.VinylAccent
import coil3.SingletonImageLoader
import coil3.toBitmap
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val TrackAccentColorCache = LruCache<String, Color>(192)

fun evictTrackAccentColor(artworkUri: String) {
    if (artworkUri.isNotBlank()) TrackAccentColorCache.remove(artworkUri)
}

suspend fun extractTrackAccentColor(
    context: Context,
    artworkUri: String,
    fallback: Color = VinylAccent
): Color {
    if (artworkUri.isBlank()) return fallback
    TrackAccentColorCache.get(artworkUri)?.let { return it }
    val extracted = withContext(Dispatchers.IO) {
        runCatching {
            val req = ImageRequest.Builder(context)
                .data(artworkUri)
                .size(64)
                .allowHardware(false)
                .build()
            val res = SingletonImageLoader.get(context).execute(req)
            val bmp = (res as? SuccessResult)?.image?.toBitmap()
                ?: return@runCatching fallback
            val palette = Palette.from(bmp).maximumColorCount(8).generate()
            val rgb = palette.vibrantSwatch?.rgb
                ?: palette.darkVibrantSwatch?.rgb
                ?: palette.mutedSwatch?.rgb
                ?: palette.dominantSwatch?.rgb
            if (rgb != null) Color(rgb) else fallback
        }.getOrDefault(fallback)
    }
    TrackAccentColorCache.put(artworkUri, extracted)
    return extracted
}

@Composable
fun rememberTrackAccentColor(
    artworkUri: String,
    fallback: Color = VinylAccent
): Color {
    val context = LocalContext.current
    var accent by remember {
        mutableStateOf(TrackAccentColorCache.get(artworkUri) ?: fallback)
    }
    LaunchedEffect(artworkUri) {
        if (artworkUri.isNotBlank()) {
            accent = extractTrackAccentColor(context, artworkUri, fallback)
        } else {
            accent = fallback
        }
    }
    return accent
}

/**
 * Shared VinChord song-tinted morphing Play/Pause button used consistently across
 * Player Screen, Mini-Player, and Lyrics Screen:
 * - Paused (Play icon): tinted to the playing song's extracted album accent color.
 * - Playing (Pause icon): transitions smoothly to matte ink (or warm ivory on dark surfaces).
 * - Smooth draw-phase geometric path morph between Play triangle and two rounded Pause bars
 *   with tactile spring press scale (zero recomposition per animation frame).
 */
@Composable
fun MorphingPlayPauseButton(
    isPlaying: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    buttonSize: Dp = 76.dp,
    iconSize: Dp = 30.dp,
    forceDarkSurface: Boolean = false,
    reducedMotion: Boolean = false
) {
    val motionPrefs = LocalMotionPrefs.current
    val effectiveReduced = reducedMotion || motionPrefs.reduced || motionPrefs.lowPower || LocalPowerRenderPolicy.current.isLowBatteryMode
    val surfaceStyle = LocalGlassSurfaceStyle.current
    val isDarkSurface = forceDarkSurface || MaterialTheme.colorScheme.background.luminance() < 0.5f

    val activeBg = when (surfaceStyle) {
        GlassSurfaceStyle.GLASSMORPHISM -> {
            val base = if (isDarkSurface) Color(0xFF121620) else Color.White
            val mixAlpha = if (isPlaying) 0.30f else 0.22f
            Color(
                red = base.red * (1f - mixAlpha) + accentColor.red * mixAlpha,
                green = base.green * (1f - mixAlpha) + accentColor.green * mixAlpha,
                blue = base.blue * (1f - mixAlpha) + accentColor.blue * mixAlpha,
                alpha = if (isDarkSurface) 0.56f else 0.62f
            )
        }
        GlassSurfaceStyle.FROSTED -> {
            val base = if (isDarkSurface) Color(0xFF181C26) else Color(0xFFF3EFE6)
            val mixAlpha = if (isPlaying) 0.24f else 0.16f
            Color(
                red = base.red * (1f - mixAlpha) + accentColor.red * mixAlpha,
                green = base.green * (1f - mixAlpha) + accentColor.green * mixAlpha,
                blue = base.blue * (1f - mixAlpha) + accentColor.blue * mixAlpha,
                alpha = if (isDarkSurface) 0.72f else 0.78f
            )
        }
        GlassSurfaceStyle.MATERIAL -> if (isPlaying) accentColor else accentColor.copy(alpha = 0.86f)
    }

    val autoFg = when (surfaceStyle) {
        GlassSurfaceStyle.GLASSMORPHISM, GlassSurfaceStyle.FROSTED -> {
            if (isDarkSurface) Color(0xFFFDFBF7) else Color(0xFF141312)
        }
        GlassSurfaceStyle.MATERIAL -> if (accentColor.luminance() > 0.56f) Color(0xFF141312) else Color.White
    }

    val bgColorState = animateColorAsState(
        targetValue = activeBg,
        animationSpec = tween(durationMillis = if (effectiveReduced) 0 else 320, easing = FastOutSlowInEasing),
        label = "morphPlayBg"
    )
    val fgColorState = animateColorAsState(
        targetValue = autoFg,
        animationSpec = tween(durationMillis = if (effectiveReduced) 0 else 240, easing = FastOutSlowInEasing),
        label = "morphPlayFg"
    )
    val morphProgressState = animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = if (effectiveReduced) {
            tween(0)
        } else {
            Motion.snappy()
        },
        label = "morphPlayPath"
    )

    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScaleState = animateFloatAsState(
        targetValue = if (pressed && !effectiveReduced) 0.92f else 1.0f,
        animationSpec = if (effectiveReduced) Motion.reduced() else Motion.pressRelease(),
        label = "morphPlayScale"
    )

    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = Color.Transparent,
        interactionSource = interactionSource,
        modifier = modifier
            .size(buttonSize)
            .graphicsLayer {
                val s = pressScaleState.value
                scaleX = s
                scaleY = s
            }
            .clip(CircleShape)
            .then(
                when (surfaceStyle) {
                    GlassSurfaceStyle.GLASSMORPHISM -> Modifier.liquidGlassRimOverlay(
                        shape = CircleShape,
                        isDarkSurface = isDarkSurface,
                        rimWidth = 1.25.dp,
                        rainbowIntensity = 0.30f,
                        enableSpecular = true
                    )
                    GlassSurfaceStyle.FROSTED -> Modifier.liquidGlassRimOverlay(
                        shape = CircleShape,
                        isDarkSurface = isDarkSurface,
                        rimWidth = 1.0.dp,
                        rainbowIntensity = 0.08f,
                        enableSpecular = true
                    )
                    GlassSurfaceStyle.MATERIAL -> Modifier
                }
            )
    ) {
        Box(contentAlignment = Alignment.Center) {
            val leftPath = remember { Path() }
            val rightPath = remember { Path() }

            Canvas(modifier = Modifier.size(buttonSize)) {
                // Draw circular button fill in GPU draw phase (zero Surface recomposition per frame)
                drawCircle(color = bgColorState.value)
                if (surfaceStyle != GlassSurfaceStyle.MATERIAL) {
                    // Subtle optical dome highlight for glass depth
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (surfaceStyle == GlassSurfaceStyle.GLASSMORPHISM) (if (isDarkSurface) 0.22f else 0.45f) else (if (isDarkSurface) 0.12f else 0.28f)),
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.32f, size.height * 0.26f),
                            radius = size.minDimension * 0.65f
                        )
                    )
                }
            }

            Canvas(modifier = Modifier.size(iconSize)) {
                val fgColor = fgColorState.value
                val t = morphProgressState.value.coerceIn(0f, 1f)
                val u = size.minDimension / 24f
                fun lx(a: Float, b: Float) = (a + (b - a) * t) * u
                fun ly(a: Float, b: Float) = (a + (b - a) * t) * u

                // Left half of Play triangle -> Left Pause bar
                leftPath.reset()
                leftPath.moveTo(lx(8.2f, 6.6f), ly(5.2f, 5.2f))
                leftPath.lineTo(lx(13.6f, 10.2f), ly(8.6f, 5.2f))
                leftPath.lineTo(lx(13.6f, 10.2f), ly(15.4f, 18.8f))
                leftPath.lineTo(lx(8.2f, 6.6f), ly(18.8f, 18.8f))
                leftPath.close()

                // Right tip of Play triangle -> Right Pause bar
                rightPath.reset()
                rightPath.moveTo(lx(13.4f, 13.8f), ly(8.5f, 5.2f))
                rightPath.lineTo(lx(19.2f, 17.4f), ly(12.0f, 5.2f))
                rightPath.lineTo(lx(19.2f, 17.4f), ly(12.0f, 18.8f))
                rightPath.lineTo(lx(13.4f, 13.8f), ly(15.5f, 18.8f))
                rightPath.close()

                val stroke = Stroke(width = 1.3f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
                drawPath(leftPath, color = fgColor, style = Fill)
                drawPath(leftPath, color = fgColor, style = stroke)
                drawPath(rightPath, color = fgColor, style = Fill)
                drawPath(rightPath, color = fgColor, style = stroke)
            }
        }
    }
}

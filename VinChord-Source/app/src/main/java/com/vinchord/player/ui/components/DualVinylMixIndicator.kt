package com.vinchord.player.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Real-time floating DJ / Crossfade activity indicator showing two tiny vinyl record
 * silhouettes rhythmically bouncing and smoothly gliding/blending into each other in a loop.
 * All animation reads occur strictly inside Canvas draw phase (zero layout recomposition).
 */
@Composable
fun DualVinylMixIndicator(
    visible: Boolean,
    label: String,
    accentColor: Color,
    reducedMotion: Boolean = false,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(240)) +
            scaleIn(initialScale = 0.88f, animationSpec = tween(260)) +
            slideInVertically(initialOffsetY = { -it / 2 }, animationSpec = tween(260)),
        exit = fadeOut(tween(220)) +
            scaleOut(targetScale = 0.90f, animationSpec = tween(200)) +
            slideOutVertically(targetOffsetY = { -it / 2 }, animationSpec = tween(200)),
        modifier = modifier
    ) {
        val surfaceTint = MaterialTheme.colorScheme.surface.copy(alpha = 0.84f)
        val onSurface = MaterialTheme.colorScheme.onSurface
        val borderTint = accentColor.copy(alpha = 0.38f)

        Surface(
            shape = RoundedCornerShape(50),
            color = surfaceTint,
            border = BorderStroke(1.dp, borderTint),
            shadowElevation = 6.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BouncingTwinVinylCanvas(
                    accentColor = accentColor,
                    discOutlineColor = onSurface,
                    reducedMotion = reducedMotion,
                    modifier = Modifier
                        .width(34.dp)
                        .height(18.dp)
                )
                Text(
                    text = label.ifBlank { "AutoMix DJ" },
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = onSurface
                )
            }
        }
    }
}

@Composable
private fun BouncingTwinVinylCanvas(
    accentColor: Color,
    discOutlineColor: Color,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val phaseState = if (reducedMotion) {
        null
    } else {
        val transition = rememberInfiniteTransition(label = "dualVinylMixLoop")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1500, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "dualVinylPhase"
        )
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cy = h * 0.5f
        val radius = (h * 0.40f).coerceAtMost(w * 0.24f)

        // Smooth continuous loop: discs breathe closer (blending/overlapping) and bounce on alternating beats
        val phase = phaseState?.value ?: 0.5f
        val angle = phase * 2.0 * PI
        val blendPulse = (0.5 - 0.5 * cos(angle)).toFloat() // 0 -> 1 -> 0 smooth glide together
        val bounceA = if (reducedMotion) 0f else (sin(angle * 2.0) * (h * 0.11)).toFloat()
        val bounceB = -bounceA

        val spreadMax = radius * 1.18f
        val spreadMin = radius * 0.44f
        val halfSpread = spreadMax + (spreadMin - spreadMax) * blendPulse

        val centerA = Offset(w * 0.5f - halfSpread, cy + bounceA)
        val centerB = Offset(w * 0.5f + halfSpread, cy + bounceB)

        // Subtle accent glow right where the two vinyls blend together
        if (blendPulse > 0.2f) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accentColor.copy(alpha = 0.36f * blendPulse),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.5f, cy),
                    radius = radius * 1.45f
                ),
                radius = radius * 1.45f,
                center = Offset(w * 0.5f, cy)
            )
        }

        // Outgoing Vinyl A silhouette (neutral cool silver label)
        drawTinyVinylSilhouette(
            center = centerA,
            radius = radius,
            bodyColor = discOutlineColor.copy(alpha = 0.82f),
            grooveColor = discOutlineColor.copy(alpha = 0.22f),
            labelColor = discOutlineColor.copy(alpha = 0.55f),
            spindleColor = Color.Black.copy(alpha = 0.85f)
        )

        // Incoming Vinyl B silhouette (glowing dynamic accent label)
        drawTinyVinylSilhouette(
            center = centerB,
            radius = radius,
            bodyColor = discOutlineColor.copy(alpha = 0.94f),
            grooveColor = accentColor.copy(alpha = 0.32f),
            labelColor = accentColor,
            spindleColor = Color.Black.copy(alpha = 0.85f)
        )
    }
}

private fun DrawScope.drawTinyVinylSilhouette(
    center: Offset,
    radius: Float,
    bodyColor: Color,
    grooveColor: Color,
    labelColor: Color,
    spindleColor: Color
) {
    // Outer vinyl disc body
    drawCircle(color = bodyColor, radius = radius, center = center)
    // Delicate concentric groove ring
    drawCircle(
        color = grooveColor,
        radius = radius * 0.72f,
        center = center,
        style = Stroke(width = 0.9f)
    )
    // Center vinyl label
    drawCircle(color = labelColor, radius = radius * 0.38f, center = center)
    // Crisp spindle hole
    drawCircle(color = spindleColor, radius = radius * 0.14f, center = center)
}

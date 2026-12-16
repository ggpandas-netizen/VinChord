package com.vinchord.player.ui.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Signature VinChord slow-fast organic turntable vinyl loading spinner.
 * Replaces generic Material CircularProgressIndicator everywhere in the app.
 */
@Composable
fun VinylSpinLoader(
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    accentColor: Color = LocalVinylDynamicAccent.current,
    discColor: Color = Color(0xFF151518),
    grooveColor: Color = Color.White.copy(alpha = 0.22f)
) {
    val infinite = rememberInfiniteTransition(label = "vinylSpinLoader")
    // Slow-fast-settle organic turntable rotation:
    // Glides gently from 0° -> 90°, then whips cleanly 90° -> 360° with silky inertia.
    val rotationDegState = infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 1650
                0f at 0 using CubicBezierEasing(0.45f, 0.05f, 0.55f, 0.95f)
                92f at 660 using CubicBezierEasing(0.16f, 0.86f, 0.24f, 1.0f)
                360f at 1650
            },
            repeatMode = RepeatMode.Restart
        ),
        label = "vinylSpinAngle"
    )

    Canvas(modifier = modifier.size(size)) {
        val radius = this.size.minDimension * 0.48f
        val center = Offset(this.size.width * 0.5f, this.size.height * 0.5f)
        val strokeThin = (radius * 0.065f).coerceIn(0.6f, 1.8f)

        rotate(degrees = rotationDegState.value, pivot = center) {
            // Outer vinyl disc body
            drawCircle(
                color = discColor,
                radius = radius,
                center = center
            )

            // Outer rim subtle bevel
            drawCircle(
                color = grooveColor.copy(alpha = 0.35f),
                radius = radius - strokeThin * 0.5f,
                center = center,
                style = Stroke(width = strokeThin)
            )

            // Concentric vinyl micro-grooves
            drawCircle(
                color = grooveColor.copy(alpha = 0.32f),
                radius = radius * 0.80f,
                center = center,
                style = Stroke(width = strokeThin * 0.85f)
            )
            drawCircle(
                color = grooveColor.copy(alpha = 0.24f),
                radius = radius * 0.62f,
                center = center,
                style = Stroke(width = strokeThin * 0.85f)
            )

            // Specular turntable light sheen arcs (makes slow-fast rotation clearly legible at all sizes)
            val sheenRadius = radius * 0.72f
            val sheenWidth = (radius * 0.20f).coerceAtLeast(1.4f)
            drawArc(
                brush = Brush.sweepGradient(
                    0.00f to Color.Transparent,
                    0.08f to Color.White.copy(alpha = 0.52f),
                    0.20f to Color.Transparent,
                    0.50f to Color.Transparent,
                    0.58f to Color.White.copy(alpha = 0.36f),
                    0.70f to Color.Transparent,
                    1.00f to Color.Transparent
                ),
                startAngle = -35f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(center.x - sheenRadius, center.y - sheenRadius),
                size = Size(sheenRadius * 2f, sheenRadius * 2f),
                style = Stroke(width = sheenWidth, cap = StrokeCap.Round)
            )

            // Dynamic accent center record label
            drawCircle(
                color = accentColor,
                radius = radius * 0.36f,
                center = center
            )

            // Tiny label notch so the spin rhythm is unmistakable even at 14.dp
            val notchDist = radius * 0.24f
            drawCircle(
                color = Color.White.copy(alpha = 0.72f),
                radius = (radius * 0.065f).coerceAtLeast(0.9f),
                center = Offset(center.x + notchDist, center.y)
            )

            // Center spindle pinhole
            drawCircle(
                color = discColor,
                radius = (radius * 0.11f).coerceAtLeast(1.2f),
                center = center
            )
        }
    }
}

/**
 * Bespoke audiophile cracked/broken vinyl emblem for empty search or missing lyrics states.
 */
@Composable
fun BrokenVinylEmptyIcon(
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    accentColor: Color = LocalVinylDynamicAccent.current,
    discColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f),
    strokeColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f)
) {
    Canvas(modifier = modifier.size(size)) {
        val r = this.size.minDimension * 0.42f
        val cx = this.size.width * 0.5f
        val cy = this.size.height * 0.5f
        val strokeW = (this.size.minDimension * 0.036f).coerceIn(1.4f, 3.0f)
        val grooveW = (strokeW * 0.58f).coerceAtLeast(0.9f)
        val splitOffset = r * 0.095f

        // Helper to draw one split half of the vinyl record
        fun drawHalf(dx: Float, dy: Float, tiltDeg: Float, startAngle: Float) {
            withTransform({
                translate(left = dx, top = dy)
                rotate(degrees = tiltDeg, pivot = Offset(cx, cy))
            }) {
                // Disc half fill
                drawArc(
                    color = discColor,
                    startAngle = startAngle,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = Offset(cx - r, cy - r),
                    size = Size(r * 2f, r * 2f)
                )
                // Outer rim
                drawArc(
                    color = strokeColor,
                    startAngle = startAngle,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(cx - r, cy - r),
                    size = Size(r * 2f, r * 2f),
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )
                // Concentric grooves
                for (factor in listOf(0.76f, 0.56f)) {
                    val gr = r * factor
                    drawArc(
                        color = strokeColor.copy(alpha = 0.42f),
                        startAngle = startAngle + 8f,
                        sweepAngle = 164f,
                        useCenter = false,
                        topLeft = Offset(cx - gr, cy - gr),
                        size = Size(gr * 2f, gr * 2f),
                        style = Stroke(width = grooveW, cap = StrokeCap.Round)
                    )
                }
                // Accent center label half
                val lr = r * 0.32f
                drawArc(
                    color = accentColor.copy(alpha = 0.72f),
                    startAngle = startAngle,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = Offset(cx - lr, cy - lr),
                    size = Size(lr * 2f, lr * 2f)
                )
            }
        }

        // Left-upper half slightly shifted up-left, right-lower half shifted down-right
        drawHalf(dx = -splitOffset * 0.85f, dy = -splitOffset * 0.45f, tiltDeg = -5f, startAngle = 122f)
        drawHalf(dx = splitOffset * 0.85f, dy = splitOffset * 0.45f, tiltDeg = 5f, startAngle = -58f)

        // Crisp jagged crack line running diagonally through the split
        val rad = (-58.0 * PI / 180.0)
        val topX = cx + (r * 0.96f * cos(rad)).toFloat()
        val topY = cy + (r * 0.96f * sin(rad)).toFloat()
        val botX = cx - (r * 0.96f * cos(rad)).toFloat()
        val botY = cy - (r * 0.96f * sin(rad)).toFloat()
        val crackPath = Path().apply {
            moveTo(topX, topY)
            lineTo(cx + r * 0.14f, cy - r * 0.24f)
            lineTo(cx - r * 0.12f, cy + r * 0.04f)
            lineTo(cx + r * 0.10f, cy + r * 0.28f)
            lineTo(botX, botY)
        }
        drawPath(
            path = crackPath,
            color = strokeColor.copy(alpha = 0.88f),
            style = Stroke(width = strokeW * 0.95f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

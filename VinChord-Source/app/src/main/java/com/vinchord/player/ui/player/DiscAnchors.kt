package com.vinchord.player.ui.player

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot

const val STAGE_DISC_DP = 206f
const val STAGE_SLEEVE_DP = 220f
const val STAGE_SEPARATION_DP = 164f

/**
 * Disc extraction multiplier during player open/close handoff when playing.
 */
const val EXTRACT_FULL = 0.78f

fun symmetricSleeveShiftPx(
    expose: Float,
    separationPx: Float,
    sleevePx: Float,
    discPx: Float
): Float {
    val clamped = expose.coerceIn(0f, 1.18f)
    val sep = clamped * separationPx
    val balance = ((sleevePx - discPx) * 0.5f) * clamped.coerceIn(0f, 1f)
    return -sep * 0.5f + balance
}

fun symmetricDiscShiftPx(
    expose: Float,
    separationPx: Float,
    sleevePx: Float,
    discPx: Float
): Float {
    val clamped = expose.coerceIn(0f, 1.18f)
    val sep = clamped * separationPx
    val balance = ((sleevePx - discPx) * 0.5f) * clamped.coerceIn(0f, 1f)
    return sep * 0.5f + balance
}

fun extractedDiscCenter(
    stage: Rect,
    separationPx: Float,
    sleevePx: Float,
    discPx: Float,
    exposeFraction: Float = EXTRACT_FULL
) = Offset(
    stage.center.x + symmetricDiscShiftPx(exposeFraction, separationPx, sleevePx, discPx),
    stage.center.y
)

@Stable
class DiscAnchors {
    var miniCoords: LayoutCoordinates? = null
    var stageCoords: LayoutCoordinates? = null
    var mini by mutableStateOf<Rect?>(null)
    var stage by mutableStateOf<Rect?>(null)

    fun captureMini() {
        miniCoords?.takeIf { it.isAttached }?.let { mini = it.boundsInRoot() }
    }

    fun captureStage() {
        stageCoords?.takeIf { it.isAttached }?.let { stage = it.boundsInRoot() }
    }
}

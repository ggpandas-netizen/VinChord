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

    /** Synchronously updates both live coords and cached Rect whenever MiniPlayer expands, minimizes, or shifts. */
    fun updateMini(coords: LayoutCoordinates) {
        miniCoords = coords
        if (coords.isAttached) {
            val b = runCatching { coords.boundsInRoot() }.getOrNull()
            if (b != null && b.width >= 8f && b.height >= 8f) {
                mini = b
            }
        }
    }

    fun updateStage(coords: LayoutCoordinates) {
        stageCoords = coords
        if (coords.isAttached) {
            val b = runCatching { coords.boundsInRoot() }.getOrNull()
            if (b != null && b.width >= 8f && b.height >= 8f) {
                stage = b
            }
        }
    }

    /** Always resolves the live attached MiniPlayer bounds first (handles expanded vs. minimized dock positions). */
    fun resolveMiniRect(): Rect? {
        val live = miniCoords?.takeIf { it.isAttached }
            ?.let { coords -> runCatching { coords.boundsInRoot() }.getOrNull() }
            ?.takeIf { it.width >= 8f && it.height >= 8f }
        if (live != null) {
            mini = live
            return live
        }
        return mini?.takeIf { it.width >= 8f && it.height >= 8f }
    }

    fun resolveStageRect(): Rect? {
        val live = stageCoords?.takeIf { it.isAttached }
            ?.let { coords -> runCatching { coords.boundsInRoot() }.getOrNull() }
            ?.takeIf { it.width >= 8f && it.height >= 8f }
        if (live != null) {
            stage = live
            return live
        }
        return stage?.takeIf { it.width >= 8f && it.height >= 8f }
    }

    fun captureMini() {
        resolveMiniRect()
    }

    fun captureStage() {
        resolveStageRect()
    }
}

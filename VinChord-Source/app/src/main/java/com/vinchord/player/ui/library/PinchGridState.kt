package com.vinchord.player.ui.library

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import com.vinchord.player.data.local.LibraryViewMode
import com.vinchord.player.ui.theme.Motion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Local, zero-latency continuous pinch-to-zoom & view-mode controller for [LibraryScreen].
 *
 * - Eliminates DataStore round-trip lag during pinch gestures (persists once on settle).
 * - Maps all 5 view modes onto a continuous column axis (`colsF`):
 *   `CARDS (1.2) <-> GRID (2.0) <-> GRID_3 (3.0) <-> GRID_4 (4.0) <-> LIST (5.0)`.
 * - Provides scale compensation (`colsFor(mode) / colsF`) inside the grid family so tile sizes
 *   stay visually continuous across column-count boundaries with zero pop.
 * - Fires [onAnchor] synchronously in the same frame as a mode flip so `requestScrollToItem`
 *   locks the focal item under the user's fingers on the very next measure pass.
 */
@Stable
class PinchGridState(
    initialMode: LibraryViewMode,
    private val scope: CoroutineScope,
    private val onAnchor: (from: LibraryViewMode, to: LibraryViewMode, focal: Offset) -> Unit,
    private val onStep: () -> Unit,
    private val onCommit: (LibraryViewMode) -> Unit
) {
    var colsF by mutableFloatStateOf(colsFor(initialMode))
        private set

    var focal by mutableStateOf(Offset.Unspecified)
        private set

    var isPinching by mutableStateOf(false)
        private set

    private var engaged = false
    private var slopAccum = 0f
    private var settleJob: Job? = null

    val mode: LibraryViewMode
        get() = modeFor(colsF)

    /**
     * Visual scale that keeps tile sizes continuous as [colsF] glides across column boundaries.
     * Inside the grid family (2/3/4 cols), `colsFor(m) / colsF` matches exact fractional columns;
     * outside (List / 3D Crate), applies a restrained tactile breath.
     */
    val previewScale: Float
        get() {
            val m = mode
            val base = colsFor(m)
            return when (m) {
                LibraryViewMode.GRID_4,
                LibraryViewMode.GRID_3,
                LibraryViewMode.GRID -> (base / colsF).coerceIn(0.80f, 1.25f)
                LibraryViewMode.LIST -> (1f + (base - colsF) * 0.08f).coerceIn(0.94f, 1.06f)
                LibraryViewMode.CARDS -> (1f + (base - colsF) * 0.10f).coerceIn(0.94f, 1.06f)
            }
        }

    fun begin() {
        settleJob?.cancel()
        settleJob = null
        isPinching = true
        engaged = false
        slopAccum = 0f
    }

    fun onPinch(zoom: Float, centroid: Offset) {
        if (!engaged) {
            slopAccum += abs(zoom - 1f)
            if (slopAccum < 0.04f) return
            engaged = true
        }
        val before = mode
        if (centroid.isSpecified) {
            focal = centroid
        }
        // Pinch out (zoom > 1) -> fewer, larger columns; pinch in (zoom < 1) -> more, denser columns
        val next = (colsF / zoom).coerceIn(1.10f, 5.35f)
        val after = modeFor(next)
        if (after != before) {
            onAnchor(before, after, focal)
            onStep()
        }
        colsF = next
    }

    fun end(reducedMotion: Boolean = false) {
        isPinching = false
        val targetMode = mode
        val targetCols = colsFor(targetMode)
        settleJob?.cancel()
        settleJob = scope.launch {
            if (reducedMotion || abs(colsF - targetCols) < 0.002f) {
                colsF = targetCols
            } else {
                Animatable(colsF).animateTo(
                    targetValue = targetCols,
                    animationSpec = Motion.snappy()
                ) {
                    colsF = value
                }
            }
            onCommit(targetMode)
        }
    }

    /** Programmatic view-mode switch from the overflow menu (uses the same anchor + spring). */
    fun jumpTo(targetMode: LibraryViewMode, reducedMotion: Boolean = false) {
        val current = mode
        val targetCols = colsFor(targetMode)
        if (current == targetMode && abs(colsF - targetCols) < 0.002f) return
        settleJob?.cancel()
        focal = Offset.Unspecified
        if (current != targetMode) {
            onAnchor(current, targetMode, Offset.Unspecified)
        }
        settleJob = scope.launch {
            if (reducedMotion || abs(targetCols - colsF) > 1.1f) {
                // Direct single-hop settle when jumping across non-adjacent modes (e.g. LIST <-> GRID)
                // avoids mounting/tearing down intermediate GRID_4/GRID_3 lazy layouts mid-spring!
                val startOffset = if (targetCols > colsF) targetCols - 0.18f else targetCols + 0.18f
                colsF = if (reducedMotion) targetCols else startOffset
                if (!reducedMotion) {
                    Animatable(startOffset).animateTo(
                        targetValue = targetCols,
                        animationSpec = Motion.snappy()
                    ) {
                        colsF = value
                    }
                }
            } else {
                Animatable(colsF).animateTo(
                    targetValue = targetCols,
                    animationSpec = Motion.snappy()
                ) {
                    colsF = value
                }
            }
            onCommit(targetMode)
        }
    }

    /** Syncs external DataStore updates when no gesture is active without re-committing. */
    fun syncFromExternal(externalMode: LibraryViewMode) {
        if (isPinching || externalMode == mode) return
        settleJob?.cancel()
        colsF = colsFor(externalMode)
    }

    companion object {
        fun colsFor(mode: LibraryViewMode): Float = when (mode) {
            LibraryViewMode.LIST -> 5.0f
            LibraryViewMode.GRID_4 -> 4.0f
            LibraryViewMode.GRID_3 -> 3.0f
            LibraryViewMode.GRID -> 2.0f
            LibraryViewMode.CARDS -> 1.2f
        }

        fun modeFor(cols: Float): LibraryViewMode = when {
            cols >= 4.5f -> LibraryViewMode.LIST
            cols >= 3.5f -> LibraryViewMode.GRID_4
            cols >= 2.5f -> LibraryViewMode.GRID_3
            cols >= 1.6f -> LibraryViewMode.GRID
            else -> LibraryViewMode.CARDS
        }

        fun isGridFamily(mode: LibraryViewMode): Boolean =
            mode == LibraryViewMode.GRID || mode == LibraryViewMode.GRID_3 || mode == LibraryViewMode.GRID_4
    }
}

/**
 * Continuous two-finger pinch gesture modifier wired directly to [PinchGridState].
 * Consumes all events while 2+ fingers are down (plus trailing single-finger lift) so
 * lists and grids never scroll or fling accidentally during a pinch.
 */
fun Modifier.pinchLayout(
    state: PinchGridState,
    reducedMotion: Boolean = false
): Modifier = pointerInput(state, reducedMotion) {
    awaitEachGesture {
        var locked = false
        try {
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val pressed = event.changes.count { it.pressed }
                if (pressed >= 2) {
                    if (!locked) {
                        locked = true
                        state.begin()
                    }
                    val zoom = event.calculateZoom()
                    if (zoom.isFinite() && zoom > 0f && abs(zoom - 1f) > 0.0005f) {
                        state.onPinch(zoom, event.calculateCentroid(useCurrent = true))
                    }
                    event.changes.forEach { it.consume() }
                } else if (locked) {
                    event.changes.forEach { it.consume() }
                }
            } while (event.changes.any { it.pressed })
        } finally {
            if (locked) {
                state.end(reducedMotion = reducedMotion)
            }
        }
    }
}

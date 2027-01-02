/*
 * Vendored from Kyant0/backdrop v2.0.0 (io.github.kyant0:backdrop)
 * https://github.com/Kyant0/backdrop — Copyright 2025 Kyant0, Apache License 2.0
 *
 * Vendored so the library ships as source with this app (binary AARs compiled
 * against older Compose broke at runtime) and to add a backdrop resolution
 * scale for cheaper effect rendering. KMP expect/actual declarations were
 * merged into this single Android source set. Package renamed accordingly.
 * Myspoti copy taken from BitChord's vendored tree (github.com/kushagrasinghx/BitChord,
 * app/src/main/java/com/music/bitchord/ui/components/backdrop at edc1e6f), which adds
 * backdropScale and exportedBackdrop to drawBackdrop. Package renamed again for Myspoti.
 */
package com.vinchord.player.ui.components.backdrop.backdrops

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.InspectorInfo
import com.vinchord.player.ui.components.backdrop.internal.recordLayer
import kotlinx.coroutines.launch

fun Modifier.layerBackdrop(backdrop: LayerBackdrop): Modifier =
    this then LayerBackdropElement(backdrop)

private class LayerBackdropElement(
    val backdrop: LayerBackdrop
) : ModifierNodeElement<LayerBackdropNode>() {

    override fun create(): LayerBackdropNode {
        return LayerBackdropNode(backdrop)
    }

    override fun update(node: LayerBackdropNode) {
        if (node.backdrop != backdrop) {
            node.backdrop.layerCoordinates = null
            node.backdrop = backdrop
        }
        node.invalidateDraw()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "layerBackdrop"
        properties["backdrop"] = backdrop
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is LayerBackdropElement) return false

        if (backdrop != other.backdrop) return false

        return true
    }

    override fun hashCode(): Int {
        return backdrop.hashCode()
    }
}

private class LayerBackdropNode(
    var backdrop: LayerBackdrop
) : DrawModifierNode, GlobalPositionAwareModifierNode, LayoutAwareModifierNode, androidx.compose.ui.node.CompositionLocalConsumerModifierNode,
    androidx.compose.ui.node.PointerInputModifierNode, Modifier.Node() {

    /** Until when the page counts as being used (a touch on it, see [onPointerEvent]): the glass follows it closely. */
    private var activeUntil = 0L
    private var isPointerDown = false
    private var refreshJob: kotlinx.coroutines.Job? = null

    private fun ensureRefreshLoop() {
        if (refreshJob?.isActive == true || !isAttached) return
        refreshJob = coroutineScope.launch {
            while (android.os.SystemClock.uptimeMillis() < activeUntil) {
                kotlinx.coroutines.delay(REFRESH_MS)
                if (!isPointerDown) {
                    androidx.compose.runtime.withFrameNanos { }
                    (registeredIn ?: backdrop).moves++
                }
            }
        }
    }

    // Seen first and never consumed: track touch-down so timed refreshes pause during active drags,
    // and wake a short post-interaction settle window without burning idle frames forever.
    override fun onPointerEvent(
        pointerEvent: androidx.compose.ui.input.pointer.PointerEvent,
        pass: androidx.compose.ui.input.pointer.PointerEventPass,
        bounds: androidx.compose.ui.unit.IntSize,
    ) {
        if (pass == androidx.compose.ui.input.pointer.PointerEventPass.Initial) {
            isPointerDown = pointerEvent.changes.any { it.pressed }
            activeUntil = android.os.SystemClock.uptimeMillis() + ACTIVE_MS
            ensureRefreshLoop()
        }
    }

    override fun onCancelPointerInput() = Unit

    override fun ContentDrawScope.draw() {
        // Vendored change: record once and composite, rather than upstream's
        // draw-then-record.
        //
        // Upstream draws the content to the screen and then draws all of it a
        // second time into the layer, which puts the entire app through the draw
        // pass twice on every frame the glass is switched on — and this node
        // wraps the whole page, so "the entire app" is what that is. Recording
        // first and then blitting the finished layer to the screen produces the
        // same pixels off one pass.
        //
        // The layer is the node's own size, so this does clip anything a child
        // paints outside its bounds. Nothing here does — the pages are lists
        // inside a full-screen container — but a child that grew a shadow past
        // the edge would lose it, which upstream would not.
        // A degenerate size would record an empty layer, and unlike upstream there
        // is no direct draw left to fall back on — the page would simply vanish.
        if (size.width < 1f || size.height < 1f) {
            drawContent()
            return
        }
        // One recording per source, read in the draw phase so every frame of a transition redraws it.
        if (source.coordinates == null && isAttached) {
            val coords = requireLayoutCoordinates()
            if (coords.isAttached) {
                source.coordinates = coords
                backdrop.publish(source)
            }
        }
        val layer = source.layer
        if (layer == null || layer.isReleased) {
            if (layer != null) android.util.Log.w("VinChordGlass", "backdrop source drawn after release, drawing the page directly")
            return drawContent()
        }
        recordLayer(this@LayerBackdropNode, layer) { backdrop.onDraw(this@draw) }
        drawLayer(layer)
    }

    private val source = LayerBackdrop.Source()
    private var registeredIn: LayerBackdrop? = null

    override fun onAttach() {
        registeredIn = backdrop
        source.layer = requireGraphicsContext().createGraphicsLayer()
        source.alpha = currentValueOf(LocalBackdropSourceAlpha)
        backdrop.sources.add(source)
        backdrop.moves++
        // Reported: after a tab change the glass kept what it showed until the page was scrolled.
        // The glass draws this page's recording inside its own blurred layer, which the renderer
        // does not redraw when only the page (or a row of it) changes: the recording is drawn in
        // two places and its damage counts in one. A page that just arrived fills in over its first
        // moments (its data, its covers), so the glass is redrawn on every frame while it settles.
        // Only then: a page animating on its own (a playing row) does not keep the blur running.
        // Past that, the same holds for anything that changes without the page itself redrawing (a
        // cover that loads late, a row of cards scrolled sideways, an animated header): the glass
        // is redrawn a few times a second while the page is being used, once a second at rest.
        // Driven by frames, so nothing runs while the app is in the background.
        coroutineScope.launch {
            val end = android.os.SystemClock.uptimeMillis() + SETTLE_MS
            while (android.os.SystemClock.uptimeMillis() < end) {
                androidx.compose.runtime.withFrameNanos { }
                if (!isPointerDown) {
                    (registeredIn ?: backdrop).moves++
                }
            }
            activeUntil = android.os.SystemClock.uptimeMillis() + ACTIVE_MS
            ensureRefreshLoop()
        }
    }

    override fun onPlaced(coordinates: LayoutCoordinates) {
        onGloballyPositioned(coordinates)
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (coordinates.isAttached) {
            source.coordinates = coordinates
            // The backdrop may have been swapped by update(): follow it.
            if (registeredIn !== backdrop) {
                registeredIn?.retire(source)
                registeredIn = backdrop
                backdrop.sources.add(source)
            }
            backdrop.publish(source)
        }
    }

    override fun onDetach() {
        refreshJob?.cancel()
        refreshJob = null
        isPointerDown = false
        registeredIn?.retire(source)
        registeredIn = null
        source.coordinates = null
        source.layer?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
        source.layer = null
    }
}

/** How long a page that just arrived keeps redrawing the glass as it fills in. */
private const val SETTLE_MS = 350L

/** How often, once settled, the glass is redrawn while a touch/fling recently occurred. */
private const val REFRESH_MS = 400L

/** How long after arriving, or after a touch, the post-interaction refresh window stays active. */
private const val ACTIVE_MS = 3_500L

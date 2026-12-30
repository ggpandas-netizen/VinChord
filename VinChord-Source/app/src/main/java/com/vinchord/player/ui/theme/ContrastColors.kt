package com.vinchord.player.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import kotlin.math.max
import kotlin.math.min

/**
 * WCAG 2.1 relative-luminance contrast ratio between two opaque colors (1.0f..21.0f).
 */
fun Color.contrastRatioAgainst(other: Color): Float {
    val l1 = this.luminance()
    val l2 = other.luminance()
    val lighter = max(l1, l2)
    val darker = min(l1, l2)
    return (lighter + 0.05f) / (darker + 0.05f)
}

/**
 * Picks whichever foreground ink ([darkInk] or [lightInk]) yields the higher WCAG contrast
 * ratio against this filled container color. Guarantees readable text/icons on bright accents
 * such as yellow, lime, cyan, or pastel pinks as well as deep dark accents.
 */
fun Color.contrastInkOnFill(
    darkInk: Color = Color(0xFF141312),
    lightInk: Color = Color(0xFFFDFBF7)
): Color {
    val darkContrast = darkInk.contrastRatioAgainst(this)
    val lightContrast = lightInk.contrastRatioAgainst(this)
    return if (darkContrast >= lightContrast) darkInk else lightInk
}

/**
 * Returns a contrast-safe version of this accent color for rendering text, icons, or borders
 * directly on top of [surface].
 *
 * - If this color already meets [minContrast] against [surface], it is returned unchanged.
 * - On light surfaces, it progressively deepens toward charcoal while preserving hue warmth
 *   (e.g. bright yellow becomes legible rich gold-ochre instead of disappearing on cream).
 * - On dark surfaces, it progressively lifts toward warm ivory so dark accents remain crisp.
 */
fun Color.readableAccentOn(
    surface: Color,
    minContrast: Float = 4.5f
): Color {
    val opaqueAccent = this.copy(alpha = 1f)
    val opaqueSurface = surface.copy(alpha = 1f)
    if (opaqueAccent.contrastRatioAgainst(opaqueSurface) >= minContrast) {
        return this
    }
    val targetAnchor = if (opaqueSurface.luminance() >= 0.45f) {
        Color(0xFF161513)
    } else {
        Color(0xFFFDFBF7)
    }
    var low = 0f
    var high = 1f
    var best = targetAnchor
    repeat(10) {
        val mid = (low + high) * 0.5f
        val candidate = lerp(opaqueAccent, targetAnchor, mid)
        if (candidate.contrastRatioAgainst(opaqueSurface) >= minContrast) {
            best = candidate
            high = mid
        } else {
            low = mid
        }
    }
    return best.copy(alpha = this.alpha)
}

/**
 * Returns a contrast-safe version of this accent color tuned specifically for translucent
 * Frosted and Liquid Glass surfaces, where backdrop brightness can vary behind the glass.
 */
fun Color.readableAccentOnGlass(
    isDarkSurface: Boolean,
    minContrast: Float = 4.6f
): Color {
    val glassReference = if (isDarkSurface) Color(0xFF28282E) else Color(0xFFE7E4DC)
    return readableAccentOn(surface = glassReference, minContrast = minContrast)
}

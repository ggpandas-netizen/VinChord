package com.vinchord.player.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Adaptive form-factor classification strictly isolating Phone Portrait, Phone Landscape,
 * Tablet Portrait (8.8" -> 14.6" Ultra), Vertical Flip Cover, Horizontal Book Foldables,
 * and Tablet Landscape — while keeping one unified VinChord theme across all Androids.
 */
enum class VinylWindowClass {
    COMPACT_PORTRAIT,
    PHONE_LANDSCAPE,
    TABLET_PORTRAIT,
    FOLDABLE_FLIP_COVER,
    FOLDABLE_MEDIUM,
    TABLET_EXPANDED
}

/**
 * Live physical hinge posture reported by Jetpack WindowManager FoldingFeature.
 */
enum class VinylFoldPosture {
    FLAT,
    TABLETOP_HORIZONTAL,
    BOOK_VERTICAL
}

@Immutable
data class VinylAdaptiveLayout(
    val windowClass: VinylWindowClass = VinylWindowClass.COMPACT_PORTRAIT,
    val widthDp: Int = 390,
    val heightDp: Int = 844,
    val foldPosture: VinylFoldPosture = VinylFoldPosture.FLAT,
    val hingeGapDp: Dp = 0.dp
) {
    val isPhonePortrait: Boolean get() = windowClass == VinylWindowClass.COMPACT_PORTRAIT
    val isSmallPhone: Boolean get() = isPhonePortrait && (widthDp < 360 || heightDp < 680)
    val isShortLandscape: Boolean get() = windowClass == VinylWindowClass.PHONE_LANDSCAPE
    val isCompactHeight: Boolean get() = heightDp < 440
    val screenHorizontalPaddingDp: Dp
        get() = when {
            isFlipCover || isSmallPhone -> 12.dp
            isShortLandscape -> 18.dp
            isTabletExpanded || isLargeTabletPortrait -> 28.dp
            isTabletPortrait || isFoldableMedium -> 22.dp
            else -> 16.dp
        }
    val isTabletPortrait: Boolean get() = windowClass == VinylWindowClass.TABLET_PORTRAIT
    val isLargeTabletPortrait: Boolean get() = isTabletPortrait && widthDp >= 720
    val isFlipCover: Boolean get() = windowClass == VinylWindowClass.FOLDABLE_FLIP_COVER
    val isFoldableMedium: Boolean get() = windowClass == VinylWindowClass.FOLDABLE_MEDIUM
    val isTabletExpanded: Boolean get() = windowClass == VinylWindowClass.TABLET_EXPANDED
    val isUltraTabletLandscape: Boolean get() = isTabletExpanded && widthDp >= 1040

    val isTabletopPosture: Boolean get() = foldPosture == VinylFoldPosture.TABLETOP_HORIZONTAL && !isFlipCover
    val isBookFoldPosture: Boolean get() = foldPosture == VinylFoldPosture.BOOK_VERTICAL && !isFlipCover
    val isHorizontalFoldable: Boolean get() = isFoldableMedium || isBookFoldPosture

    /** Hinge-safe center gutter so zero text, sleeves, or controls sit on a physical fold crease. */
    val effectiveHingeGapDp: Dp
        get() = when {
            isTabletopPosture -> hingeGapDp.coerceAtLeast(28.dp)
            isBookFoldPosture -> hingeGapDp.coerceAtLeast(28.dp)
            isFoldableMedium -> 24.dp
            else -> 0.dp
        }

    /** Left Navigation Rail is used ONLY on wide/landscape/book-unfolded layouts (NEVER on Phone Portrait, Tablet Portrait, Flip Cover, or Tabletop). */
    val useNavRail: Boolean get() = !isTabletopPosture && !isFlipCover && (isShortLandscape || isFoldableMedium || isTabletExpanded || isBookFoldPosture)
    val isCompactRail: Boolean get() = isShortLandscape || isFoldableMedium || isBookFoldPosture

    /** Side-by-side Dual-Pane Player/Lyrics/Playlists apply to wide/landscape/book-fold screens. */
    val useDualPanePlayer: Boolean get() = !isTabletopPosture && !isFlipCover && (isShortLandscape || isFoldableMedium || isTabletExpanded || isBookFoldPosture)
    val useDualPaneLyrics: Boolean get() = !isTabletopPosture && !isFlipCover && (isShortLandscape || isFoldableMedium || isTabletExpanded || isBookFoldPosture)
    val useDualPanePlaylists: Boolean get() = !isTabletopPosture && !isFlipCover && (isShortLandscape || isFoldableMedium || isTabletExpanded || isBookFoldPosture)
    val useMasterDetailSettings: Boolean get() = widthDp >= 720 || isBookFoldPosture
    val useWideHeroCarousel: Boolean get() = widthDp >= 660

    val railReservedStartDp: Dp
        get() = when {
            !useNavRail -> 0.dp
            isCompactRail -> 78.dp
            else -> 92.dp
        }

    val contentBottomPaddingDp: Dp
        get() = when {
            isFlipCover -> 68.dp
            useNavRail -> 124.dp
            else -> 156.dp
        }
}

val LocalVinylAdaptiveLayout = compositionLocalOf { VinylAdaptiveLayout() }
val LocalVinylRailStartInset = compositionLocalOf { 0.dp }

@Composable
fun rememberVinylAdaptiveLayout(
    widthDp: Int,
    heightDp: Int,
    foldPosture: VinylFoldPosture = VinylFoldPosture.FLAT,
    hingeGapDp: Dp = 0.dp
): VinylAdaptiveLayout {
    return remember(widthDp, heightDp, foldPosture, hingeGapDp) {
        val wClass = when {
            widthDp < 480 && heightDp < 480 -> VinylWindowClass.FOLDABLE_FLIP_COVER
            heightDp < 480 && widthDp >= 560 -> VinylWindowClass.PHONE_LANDSCAPE
            widthDp >= 600 && heightDp > (widthDp * 1.15f) -> VinylWindowClass.TABLET_PORTRAIT
            widthDp >= 840 -> VinylWindowClass.TABLET_EXPANDED
            widthDp >= 600 -> VinylWindowClass.FOLDABLE_MEDIUM
            else -> VinylWindowClass.COMPACT_PORTRAIT
        }
        VinylAdaptiveLayout(
            windowClass = wClass,
            widthDp = widthDp,
            heightDp = heightDp,
            foldPosture = foldPosture,
            hingeGapDp = hingeGapDp
        )
    }
}

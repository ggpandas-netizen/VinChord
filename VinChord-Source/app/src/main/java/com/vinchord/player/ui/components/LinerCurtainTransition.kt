package com.vinchord.player.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.IntOffset
import com.vinchord.player.ui.theme.LocalMotionPrefs
import com.vinchord.player.ui.theme.Motion

/**
 * Bidirectional Push/Pop page & tab transition matching [PushPopOverlayLayer]:
 * - Incoming screen slides in full-width with [Motion.sheet] spring from right (dir >= 0) or left (dir < 0).
 * - Outgoing screen recedes with a -30% parallax push and subtle ambient scrim on both sides
 *   (Home <-> Library and all peer/hierarchical switches).
 * - Falls back to a crisp 110ms crossfade when [reducedMotion] or low-power mode is active.
 */
@OptIn(ExperimentalAnimationApi::class)
@Composable
fun <T> LinerCurtainHost(
    targetState: T,
    directionProvider: (initial: T, target: T) -> Int,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    isHierarchical: Boolean = false,
    contentKey: (T) -> Any = { it as Any },
    label: String = "pushPopTabHost",
    content: @Composable (T) -> Unit
) {
    val bgColor = MaterialTheme.colorScheme.background
    val isDark = bgColor.luminance() < 0.5f
    val motionPrefs = LocalMotionPrefs.current
    val effectiveReduced = reducedMotion || motionPrefs.reduced

    AnimatedContent(
        targetState = targetState,
        contentKey = contentKey,
        modifier = modifier,
        label = label,
        transitionSpec = {
            if (effectiveReduced) {
                fadeIn(tween(110)) togetherWith fadeOut(tween(110))
            } else {
                val dir = directionProvider(initialState, targetState)
                val sign = if (dir >= 0) 1 else -1
                val sheetIntSpec = Motion.sheet<IntOffset>()

                if (!isHierarchical || dir >= 0) {
                    // Forward push OR bidirectional peer tab switch (Home <-> Library):
                    // Incoming screen slides full-width from sign edge atop outgoing screen (-30% parallax)
                    val enter = slideInHorizontally(animationSpec = sheetIntSpec) { fullWidth ->
                        fullWidth * sign
                    }
                    val exit = slideOutHorizontally(animationSpec = sheetIntSpec) { fullWidth ->
                        -(fullWidth * 0.30f * sign).toInt()
                    }
                    ContentTransform(
                        targetContentEnter = enter,
                        initialContentExit = exit,
                        targetContentZIndex = 2f,
                        sizeTransform = SizeTransform(clip = false)
                    )
                } else {
                    // Hierarchical Pop / Back: outgoing child slides off to the right while parent returns from -30%
                    val enter = slideInHorizontally(animationSpec = sheetIntSpec) { fullWidth ->
                        -(fullWidth * 0.30f).toInt()
                    }
                    val exit = slideOutHorizontally(animationSpec = sheetIntSpec) { fullWidth ->
                        fullWidth
                    }
                    ContentTransform(
                        targetContentEnter = enter,
                        initialContentExit = exit,
                        targetContentZIndex = 0f,
                        sizeTransform = SizeTransform(clip = false)
                    )
                }
            }
        }
    ) { state ->
        val scrimProgress by transition.animateFloat(
            transitionSpec = {
                if (effectiveReduced) tween(110) else Motion.sheet()
            },
            label = "pushPopScrim"
        ) { enterExit ->
            when (enterExit) {
                EnterExitState.Visible -> 0f
                else -> 1f
            }
        }
        val isExiting = transition.targetState == EnterExitState.PostExit
        val scrimAlpha = if (!effectiveReduced && isExiting) {
            (scrimProgress.coerceIn(0f, 1f) * if (isDark) 0.28f else 0.14f)
        } else {
            0f
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(bgColor)
                .drawWithContent {
                    drawContent()
                    if (scrimAlpha > 0.004f) {
                        drawRect(color = Color.Black.copy(alpha = scrimAlpha))
                    }
                }
        ) {
            content(state)
        }
    }
}

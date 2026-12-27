package com.vinchord.player.ui.components

import androidx.compose.ui.unit.IntOffset

import androidx.compose.animation.core.spring

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.vinchord.player.ui.theme.LocalMotionPrefs

/**
 * VinChord signature Liner Curtain transition with a traveling floating-depth hairline edge:
 * - GPU draw-phase clipRect reveal + feathered ambient drop-shadow + 0.85dp specular hairline.
 * - Underlying screen gently recesses into depth (0.984x scale + soft opacity dim) without shifting layout.
 * - Supports instant interruption & retargeting on rapid user taps/back gestures via AnimatedContent.
 * - Falls back to a crisp 110ms crossfade when [reducedMotion] is enabled.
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
    label: String = "linerCurtain",
    content: @Composable (T) -> Unit
) {
    val bgColor = MaterialTheme.colorScheme.background
    val isDark = bgColor.luminance() < 0.5f
    var lastDir by remember { mutableIntStateOf(1) }

    AnimatedContent(
        targetState = targetState,
        contentKey = contentKey,
        modifier = modifier,
        label = label,
        transitionSpec = {
            if (reducedMotion) {
                fadeIn(tween(110)) togetherWith fadeOut(tween(110))
            } else {
                val dir = directionProvider(initialState, targetState)
                lastDir = dir
                // Predictable decelerating bezier curves so rapid tab/page taps never stall or skip mid-flight
                val smoothEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
                val enterMs = if (isHierarchical) 290 else 255
                val exitMs = if (isHierarchical) 235 else 205
                val slideEnterSpec = tween<IntOffset>(durationMillis = enterMs, easing = smoothEase)
                val slideExitSpec = tween<IntOffset>(durationMillis = exitMs, easing = smoothEase)
                val scaleEnterSpec = tween<Float>(durationMillis = enterMs, easing = smoothEase)
                val scaleExitSpec = tween<Float>(durationMillis = exitMs, easing = smoothEase)
                val fadeEnterSpec = tween<Float>(durationMillis = enterMs, easing = smoothEase)
                val fadeExitSpec = tween<Float>(durationMillis = exitMs, easing = smoothEase)
                if (!isHierarchical) {
                    // Peer Tab Switch: consistent directional horizontal glide + crossfade
                    val sign = if (dir >= 0) 1 else -1
                    val enter = slideInHorizontally(animationSpec = slideEnterSpec) { fullWidth ->
                        (fullWidth * 0.12f * sign).toInt()
                    } + fadeIn(animationSpec = fadeEnterSpec, initialAlpha = 0f)
                    val exit = slideOutHorizontally(animationSpec = slideExitSpec) { fullWidth ->
                        -(fullWidth * 0.06f * sign).toInt()
                    } + fadeOut(animationSpec = fadeExitSpec, targetAlpha = 0f)
                    ContentTransform(
                        targetContentEnter = enter,
                        initialContentExit = exit,
                        targetContentZIndex = 2f,
                        sizeTransform = SizeTransform(clip = false)
                    )
                } else if (dir >= 0) {
                    // Hierarchical Forward / Push: smooth Right -> Left sweep with recessed background
                    val enter = slideInHorizontally(animationSpec = slideEnterSpec) { fullWidth ->
                        (fullWidth * 0.14f).toInt()
                    } + fadeIn(animationSpec = fadeEnterSpec, initialAlpha = 0.78f)
                    val exit = scaleOut(
                        animationSpec = scaleExitSpec,
                        targetScale = 0.968f
                    ) + fadeOut(
                        animationSpec = fadeExitSpec,
                        targetAlpha = 0.65f
                    )
                    ContentTransform(
                        targetContentEnter = enter,
                        initialContentExit = exit,
                        targetContentZIndex = 2f,
                        sizeTransform = SizeTransform(clip = false)
                    )
                } else {
                    // Hierarchical Pop / Back: outgoing child peels away Left -> Right
                    val enter = scaleIn(
                        animationSpec = scaleEnterSpec,
                        initialScale = 0.968f
                    ) + fadeIn(
                        animationSpec = fadeEnterSpec,
                        initialAlpha = 0.65f
                    )
                    val exit = slideOutHorizontally(animationSpec = slideExitSpec) { fullWidth ->
                        (fullWidth * 0.14f).toInt()
                    } + fadeOut(animationSpec = fadeExitSpec, targetAlpha = 0f)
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
        val lowPower = LocalMotionPrefs.current.lowPower
        val revealEase = remember { CubicBezierEasing(0.22f, 1f, 0.36f, 1f) }
        val reveal by transition.animateFloat(
            transitionSpec = {
                val dur = if (reducedMotion || lowPower) 110 else if (isHierarchical) 290 else 255
                tween(durationMillis = dur, easing = revealEase)
            },
            label = "linerCurtainReveal"
        ) { enterExit ->
            when (enterExit) {
                EnterExitState.PreEnter -> 0f
                EnterExitState.Visible -> 1f
                EnterExitState.PostExit -> 0f
            }
        }

        val isSettled = transition.currentState == EnterExitState.Visible &&
            transition.targetState == EnterExitState.Visible
        val isEntering = transition.targetState == EnterExitState.Visible &&
            transition.currentState == EnterExitState.PreEnter
        val isExiting = transition.targetState == EnterExitState.PostExit

        // Restrict the physical curtain clipRect strictly to hierarchical push/pop transitions.
        // Peer tab switches use full-width spring glide + crossfade with zero mid-screen clip seam.
        val drawCurtainOnThisLayer = isHierarchical && !reducedMotion && !lowPower && !isSettled && (
            (lastDir >= 0 && isEntering) || (lastDir < 0 && isExiting)
            )
        val wipeFromRight = lastDir >= 0

        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    if (!drawCurtainOnThisLayer || reveal >= 0.999f) {
                        drawContent()
                        return@drawWithContent
                    }
                    val p = reveal.coerceIn(0f, 1f)
                    if (p <= 0.001f) return@drawWithContent

                    val w = size.width
                    val h = size.height
                    val edgeWidthPx = 28.dp.toPx()
                    val hairlinePx = 0.85.dp.toPx().coerceAtLeast(1f)
                    val edgeAlpha = when {
                        p < 0.15f -> (p / 0.15f).coerceIn(0f, 1f)
                        p > 0.88f -> ((1f - p) / 0.12f).coerceIn(0f, 1f)
                        else -> 1f
                    }
                    val shadowPeak = if (isDark) 0.44f else 0.16f
                    val shadowMid = if (isDark) 0.16f else 0.05f
                    val hairlineColor = if (isDark) {
                        Color.White.copy(alpha = 0.22f * edgeAlpha)
                    } else {
                        Color.White.copy(alpha = 0.88f * edgeAlpha)
                    }

                    if (wipeFromRight) {
                        val edgeX = w * (1f - p)
                        // 1. Clip revealed content on [edgeX .. w]
                        clipRect(left = edgeX, top = 0f, right = w, bottom = h) {
                            this@drawWithContent.drawContent()
                        }
                        // 2. Feathered floating drop shadow cast onto underlying screen to the left of edgeX
                        val shadowStart = (edgeX - edgeWidthPx).coerceAtLeast(0f)
                        val shadowW = edgeX - shadowStart
                        if (shadowW > 0.5f && edgeAlpha > 0.01f) {
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colorStops = arrayOf(
                                        0.0f to Color.Transparent,
                                        0.45f to Color.Black.copy(alpha = shadowMid * edgeAlpha),
                                        1.0f to Color.Black.copy(alpha = shadowPeak * edgeAlpha)
                                    ),
                                    startX = shadowStart,
                                    endX = edgeX
                                ),
                                topLeft = Offset(shadowStart, 0f),
                                size = Size(shadowW, h)
                            )
                        }
                        // 3. Crisp 0.85dp specular hairline rim right along edgeX
                        if (edgeAlpha > 0.01f) {
                            drawRect(
                                color = hairlineColor,
                                topLeft = Offset(edgeX, 0f),
                                size = Size(hairlinePx, h)
                            )
                        }
                    } else {
                        val edgeX = w * p
                        // 1. Clip revealed content on [0 .. edgeX]
                        clipRect(left = 0f, top = 0f, right = edgeX, bottom = h) {
                            this@drawWithContent.drawContent()
                        }
                        // 2. Feathered floating drop shadow cast onto underlying screen to the right of edgeX
                        val shadowEnd = (edgeX + edgeWidthPx).coerceAtMost(w)
                        val shadowW = shadowEnd - edgeX
                        if (shadowW > 0.5f && edgeAlpha > 0.01f) {
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colorStops = arrayOf(
                                        0.0f to Color.Black.copy(alpha = shadowPeak * edgeAlpha),
                                        0.55f to Color.Black.copy(alpha = shadowMid * edgeAlpha),
                                        1.0f to Color.Transparent
                                    ),
                                    startX = edgeX,
                                    endX = shadowEnd
                                ),
                                topLeft = Offset(edgeX, 0f),
                                size = Size(shadowW, h)
                            )
                        }
                        // 3. Crisp 0.85dp specular hairline rim right along edgeX
                        if (edgeAlpha > 0.01f) {
                            drawRect(
                                color = hairlineColor,
                                topLeft = Offset((edgeX - hairlinePx).coerceAtLeast(0f), 0f),
                                size = Size(hairlinePx, h)
                            )
                        }
                    }
                }
                .background(bgColor)
        ) {
            content(state)
        }
    }
}

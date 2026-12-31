package com.vinchord.player.ui.lyrics

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
import android.graphics.Rect as AndroidRect
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vinchord.player.data.local.LyricsDisplayMode
import com.vinchord.player.lyrics.LyricsPlaybackClock
import com.vinchord.player.lyrics.LyricsTimeline
import com.vinchord.player.lyrics.TimedLyricLine
import com.vinchord.player.ui.theme.RefreshRateManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Dispatcher for VinChord's 4 kinetic lyrics display modes:
 * - [LyricsDisplayMode.NEON_WIREFRAME]
 * - [LyricsDisplayMode.ECHO_STACK]
 * - [LyricsDisplayMode.MATRIX_SWARM]
 * - [LyricsDisplayMode.STARDUST_PARTICLES]
 */
@Composable
fun KineticLyricsStage(
    displayMode: LyricsDisplayMode,
    timeline: LyricsTimeline,
    playbackClock: LyricsPlaybackClock,
    activeIndex: Int,
    isPlaying: Boolean,
    primaryInk: Color,
    accentColor: Color,
    secondaryAccent: Color,
    fontFamily: FontFamily,
    translatedMap: Map<Int, String> = emptyMap(),
    romanizedMap: Map<Int, String> = emptyMap(),
    showTranslation: Boolean = false,
    showRomanization: Boolean = false,
    reducedMotion: Boolean = false,
    onSeekTo: (Long) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val hostView = LocalView.current
    DisposableEffect(hostView, isPlaying, displayMode) {
        if (isPlaying && !reducedMotion) {
            RefreshRateManager.voteInteractiveFrameRate(hostView, true)
        }
        onDispose {
            RefreshRateManager.voteInteractiveFrameRate(hostView, false)
        }
    }

    when (displayMode) {
        LyricsDisplayMode.NEON_WIREFRAME -> NeonWireframeLyricsView(
            timeline = timeline,
            playbackClock = playbackClock,
            activeIndex = activeIndex,
            primaryInk = primaryInk,
            accentColor = accentColor,
            translatedMap = translatedMap,
            romanizedMap = romanizedMap,
            showTranslation = showTranslation,
            showRomanization = showRomanization,
            reducedMotion = reducedMotion,
            onSeekTo = onSeekTo,
            modifier = modifier
        )

        LyricsDisplayMode.ECHO_STACK -> EchoPosterStackLyricsView(
            timeline = timeline,
            playbackClock = playbackClock,
            activeIndex = activeIndex,
            primaryInk = primaryInk,
            accentColor = accentColor,
            fontFamily = fontFamily,
            translatedMap = translatedMap,
            romanizedMap = romanizedMap,
            showTranslation = showTranslation,
            showRomanization = showRomanization,
            reducedMotion = reducedMotion,
            onSeekTo = onSeekTo,
            modifier = modifier
        )

        LyricsDisplayMode.MATRIX_SWARM -> ParticleSwarmLyricsView(
            isMatrixLetters = true,
            timeline = timeline,
            playbackClock = playbackClock,
            activeIndex = activeIndex,
            isPlaying = isPlaying,
            primaryInk = primaryInk,
            accentColor = accentColor,
            secondaryAccent = secondaryAccent,
            translatedMap = translatedMap,
            showTranslation = showTranslation,
            reducedMotion = reducedMotion,
            modifier = modifier
        )

        LyricsDisplayMode.STARDUST_PARTICLES -> ParticleSwarmLyricsView(
            isMatrixLetters = false,
            timeline = timeline,
            playbackClock = playbackClock,
            activeIndex = activeIndex,
            isPlaying = isPlaying,
            primaryInk = primaryInk,
            accentColor = accentColor,
            secondaryAccent = secondaryAccent,
            translatedMap = translatedMap,
            showTranslation = showTranslation,
            reducedMotion = reducedMotion,
            modifier = modifier
        )

        LyricsDisplayMode.CLASSIC -> Unit
    }
}

// =================================================================================================
// 1. NEON WIREFRAME FILL (Hollow Stroke -> Glowing Solid Fill, Duration-Locked Smooth Sweep)
// =================================================================================================

@Composable
private fun NeonWireframeLyricsView(
    timeline: LyricsTimeline,
    playbackClock: LyricsPlaybackClock,
    activeIndex: Int,
    primaryInk: Color,
    accentColor: Color,
    translatedMap: Map<Int, String>,
    romanizedMap: Map<Int, String>,
    showTranslation: Boolean,
    showRomanization: Boolean,
    reducedMotion: Boolean,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val safeIdx = activeIndex.coerceIn(0, (timeline.lines.size - 1).coerceAtLeast(0))
    val activeLine = timeline.lines.getOrNull(safeIdx) ?: return
    val prevLine = timeline.lines.getOrNull(safeIdx - 1)
    val nextLine = timeline.lines.getOrNull(safeIdx + 1)

    val density = LocalDensity.current
    var smoothProgress by remember(safeIdx, activeLine.startMs) { mutableStateOf(0f) }

    LaunchedEffect(safeIdx, activeLine.startMs, activeLine.endMs, timeline.syncOffsetMs, reducedMotion) {
        if (reducedMotion) {
            smoothProgress = 1f
            return@LaunchedEffect
        }
        var prevNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                val dtMs = if (prevNanos == 0L) 16.667f else ((frameNanos - prevNanos) / 1_000_000f).coerceIn(1f, 48f)
                prevNanos = frameNanos
                val nowMs = playbackClock.positionMs + timeline.syncOffsetMs
                val raw = computeLineWordProgress(activeLine, nowMs)
                // Critically damped exponential smoothing (no jagged jumps)
                val alpha = 1f - exp(-dtMs / 62f)
                smoothProgress += (raw - smoothProgress) * alpha
                if (abs(raw - smoothProgress) < 0.002f) smoothProgress = raw
            }
        }
    }

    val subText = remember(safeIdx, showTranslation, showRomanization, translatedMap, romanizedMap) {
        when {
            showTranslation && !translatedMap[safeIdx].isNullOrBlank() -> translatedMap[safeIdx]
            showRomanization && !romanizedMap[safeIdx].isNullOrBlank() -> romanizedMap[safeIdx]
            else -> null
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 48.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Previous line softly receding
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clickable(
                    enabled = prevLine != null,
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() }
                ) { prevLine?.let { onSeekTo(it.startMs) } },
            contentAlignment = Alignment.Center
        ) {
            if (prevLine != null) {
                Text(
                    text = prevLine.text.uppercase(),
                    color = primaryInk.copy(alpha = 0.24f),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.2.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 2
                )
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Active Neon Wireframe -> Solid Fill Canvas
        val activeText = activeLine.text.uppercase()
        val fontSizePx = with(density) {
            when {
                activeText.length <= 16 -> 34.sp.toPx()
                activeText.length <= 32 -> 28.sp.toPx()
                else -> 23.sp.toPx()
            }
        }
        val strokeWidthPx = with(density) { 1.6.dp.toPx() }
        val strokePaint = remember(fontSizePx, strokeWidthPx, accentColor) {
            TextPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                textSize = fontSizePx
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                style = AndroidPaint.Style.STROKE
                strokeWidth = strokeWidthPx
                strokeJoin = AndroidPaint.Join.ROUND
                color = accentColor.copy(alpha = 0.82f).toArgb()
            }
        }
        val fillPaint = remember(fontSizePx, primaryInk, accentColor) {
            TextPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                textSize = fontSizePx
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                style = AndroidPaint.Style.FILL
                color = primaryInk.toArgb()
                setShadowLayer(18f, 0f, 0f, accentColor.copy(alpha = 0.72f).toArgb())
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(176.dp)
        ) {
            val availWidth = size.width.toInt().coerceAtLeast(64)
            val strokeLayout = StaticLayout.Builder
                .obtain(activeText, 0, activeText.length, strokePaint, availWidth)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setLineSpacing(6f, 1.08f)
                .setIncludePad(false)
                .build()
            val fillLayout = StaticLayout.Builder
                .obtain(activeText, 0, activeText.length, fillPaint, availWidth)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setLineSpacing(6f, 1.08f)
                .setIncludePad(false)
                .build()

            val topOffset = ((size.height - strokeLayout.height) * 0.5f).coerceAtLeast(0f)

            drawIntoCanvas { canvas ->
                val nc = canvas.nativeCanvas
                nc.save()
                nc.translate(0f, topOffset)
                // 1. Hollow wireframe stroke across full text
                strokeLayout.draw(nc)

                // 2. Smooth progressive solid neon fill across wrapped lines
                var totalLinePx = 0f
                for (i in 0 until fillLayout.lineCount) {
                    totalLinePx += (fillLayout.getLineRight(i) - fillLayout.getLineLeft(i)).coerceAtLeast(0f)
                }
                var remaining = totalLinePx * smoothProgress.coerceIn(0f, 1f)
                for (i in 0 until fillLayout.lineCount) {
                    val lLeft = fillLayout.getLineLeft(i)
                    val lRight = fillLayout.getLineRight(i)
                    val lTop = fillLayout.getLineTop(i).toFloat()
                    val lBottom = fillLayout.getLineBottom(i).toFloat()
                    val lW = (lRight - lLeft).coerceAtLeast(0f)
                    if (remaining <= 0f) break
                    val clipRight = if (remaining >= lW) lRight + 16f else (lLeft + remaining)
                    nc.save()
                    nc.clipRect(lLeft - 16f, lTop - 16f, clipRight, lBottom + 16f)
                    fillLayout.draw(nc)
                    nc.restore()
                    remaining -= lW
                }
                nc.restore()
            }
        }

        if (!subText.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = subText,
                color = accentColor.copy(alpha = 0.85f),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 12.dp)
            )
        }

        Spacer(modifier = Modifier.height(22.dp))

        // Next line preview
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clickable(
                    enabled = nextLine != null,
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() }
                ) { nextLine?.let { onSeekTo(it.startMs) } },
            contentAlignment = Alignment.Center
        ) {
            if (nextLine != null) {
                Text(
                    text = nextLine.text.uppercase(),
                    color = primaryInk.copy(alpha = 0.34f),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 1.0.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 2
                )
            }
        }
    }
}

// =================================================================================================
// 2. ECHO POSTER STACK (Escalating 3-4 Line Poster Blocks + Smooth Stanza Cuts)
// =================================================================================================

@Composable
private fun EchoPosterStackLyricsView(
    timeline: LyricsTimeline,
    playbackClock: LyricsPlaybackClock,
    activeIndex: Int,
    primaryInk: Color,
    accentColor: Color,
    fontFamily: FontFamily,
    translatedMap: Map<Int, String>,
    romanizedMap: Map<Int, String>,
    showTranslation: Boolean,
    showRomanization: Boolean,
    reducedMotion: Boolean,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    // Pre-group lines into 3-4 line poster blocks (splitting on >1.8s instrumental pauses or every 4 lines)
    val blocks = remember(timeline.lines) {
        val result = mutableListOf<List<TimedLyricLine>>()
        val current = mutableListOf<TimedLyricLine>()
        timeline.lines.forEachIndexed { idx, line ->
            val prev = timeline.lines.getOrNull(idx - 1)
            val gapMs = if (prev != null) (line.startMs - prev.endMs) else 0L
            if (current.isNotEmpty() && (current.size >= 4 || gapMs > 1800L)) {
                result.add(current.toList())
                current.clear()
            }
            current.add(line)
        }
        if (current.isNotEmpty()) result.add(current.toList())
        result
    }

    val safeIdx = activeIndex.coerceIn(0, (timeline.lines.size - 1).coerceAtLeast(0))
    val activeBlockIdx = remember(blocks, safeIdx) {
        blocks.indexOfFirst { block -> block.any { it.index == safeIdx } }.coerceAtLeast(0)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 48.dp),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = activeBlockIdx,
            transitionSpec = {
                if (reducedMotion) {
                    fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                } else {
                    (fadeIn(tween(340, easing = FastOutSlowInEasing)) +
                        slideInVertically(tween(340, easing = FastOutSlowInEasing)) { it / 10 })
                        .togetherWith(fadeOut(tween(240, easing = FastOutSlowInEasing)))
                }
            },
            label = "echoPosterBlock"
        ) { blockIdx ->
            val block = blocks.getOrNull(blockIdx).orEmpty()
            val visibleLines = block.filter { it.index <= safeIdx }.ifEmpty { block.take(1) }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "STANZA ${(blockIdx + 1).toString().padStart(2, '0')}",
                    color = primaryInk.copy(alpha = 0.36f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 2.2.sp
                )
                Spacer(modifier = Modifier.height(6.dp))

                visibleLines.forEachIndexed { posInBlock, line ->
                    val isCurrent = line.index == safeIdx
                    val targetAlpha = if (isCurrent) 1f else 0.64f
                    val animAlpha by animateFloatAsState(
                        targetValue = targetAlpha,
                        animationSpec = tween(if (reducedMotion) 0 else 280, easing = FastOutSlowInEasing),
                        label = "echoLineAlpha"
                    )
                    val targetScale = when {
                        isCurrent -> 1.03f
                        else -> 0.96f
                    }
                    val animScale by animateFloatAsState(
                        targetValue = targetScale,
                        animationSpec = tween(if (reducedMotion) 0 else 320, easing = FastOutSlowInEasing),
                        label = "echoLineScale"
                    )

                    // Escalating typographic energy across lines 0 -> 1 -> 2 -> 3
                    val baseSize = when (posInBlock) {
                        0 -> 20.sp
                        1 -> 25.sp
                        2 -> 28.sp
                        else -> 30.sp
                    }
                    val styleItalic = if (posInBlock == 2) FontStyle.Italic else FontStyle.Normal
                    val lineColor = if (posInBlock == visibleLines.lastIndex && isCurrent && posInBlock >= 2) {
                        accentColor
                    } else {
                        primaryInk
                    }

                    Text(
                        text = line.text.uppercase(),
                        fontFamily = fontFamily,
                        fontSize = baseSize,
                        fontWeight = if (posInBlock >= 1) FontWeight.ExtraBold else FontWeight.Bold,
                        fontStyle = styleItalic,
                        color = lineColor,
                        lineHeight = (baseSize.value * 1.08f).sp,
                        letterSpacing = (-0.4).sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                alpha = animAlpha
                                scaleX = animScale
                                scaleY = animScale
                            }
                            .clickable(
                                indication = null,
                                interactionSource = remember { MutableInteractionSource() }
                            ) { onSeekTo(line.startMs) }
                    )
                }

                val activeSub = when {
                    showTranslation && !translatedMap[safeIdx].isNullOrBlank() -> translatedMap[safeIdx]
                    showRomanization && !romanizedMap[safeIdx].isNullOrBlank() -> romanizedMap[safeIdx]
                    else -> null
                }
                if (!activeSub.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = activeSub,
                        color = accentColor.copy(alpha = 0.82f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.alpha(0.92f)
                    )
                }
            }
        }
    }
}

// =================================================================================================
// 3 & 4. MATRIX GLYPH SWARM & STARDUST PARTICLES (Continuous Critically Damped Spring Morphing)
// =================================================================================================

private data class LyricChunk(
    val lines: List<String>,
    val startMs: Long,
    val endMs: Long,
    val rawLetters: String
)

private class SwarmParticle(
    var x: Float,
    var y: Float,
    var vx: Float = 0f,
    var vy: Float = 0f,
    var tx: Float = x,
    var ty: Float = y,
    var anchored: Boolean = false,
    var charIndex: Int = 0,
    var driftAngle: Float = 0f,
    var driftSpeed: Float = 0.35f,
    var colorMix: Float = 0.5f
)

private const val ATLAS_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
private const val ATLAS_CELL_PX = 24
private const val SWARM_POOL_SIZE = 520

private fun buildGlyphSpriteAtlas(colorArgb: Int): Bitmap {
    val bmp = Bitmap.createBitmap(ATLAS_CHARS.length * ATLAS_CELL_PX, ATLAS_CELL_PX, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bmp)
    val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = colorArgb
        textSize = ATLAS_CELL_PX * 0.70f
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textAlign = AndroidPaint.Align.CENTER
    }
    val fm = paint.fontMetrics
    val baseline = ATLAS_CELL_PX * 0.5f - (fm.ascent + fm.descent) * 0.5f
    for (i in ATLAS_CHARS.indices) {
        canvas.drawText(
            ATLAS_CHARS[i].toString(),
            i * ATLAS_CELL_PX + ATLAS_CELL_PX * 0.5f,
            baseline,
            paint
        )
    }
    return bmp
}

private fun chunkLyricLine(line: TimedLyricLine): List<LyricChunk> {
    val rawWords = line.text.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    if (rawWords.isEmpty()) return emptyList()

    val dur = (line.endMs - line.startMs).coerceAtLeast(450L)
    if (rawWords.size <= 3 && line.text.length <= 16) {
        val displayLines = if (rawWords.size >= 2 && line.text.length > 9) {
            val mid = (rawWords.size + 1) / 2
            listOf(rawWords.subList(0, mid).joinToString(" "), rawWords.subList(mid, rawWords.size).joinToString(" "))
        } else {
            listOf(rawWords.joinToString(" "))
        }
        return listOf(
            LyricChunk(
                lines = displayLines.map { it.uppercase() },
                startMs = line.startMs,
                endMs = line.endMs,
                rawLetters = extractLetters(line.text)
            )
        )
    }

    // Group into crisp 2-3 word chunks so every glyph is bold and legible on mobile
    val groups = mutableListOf<List<String>>()
    var cursor = 0
    while (cursor < rawWords.size) {
        val rem = rawWords.size - cursor
        val take = when {
            rem <= 3 -> rem
            rem == 4 -> 2
            else -> 3
        }
        groups.add(rawWords.subList(cursor, cursor + take))
        cursor += take
    }

    val totalChars = groups.sumOf { g -> g.sumOf { it.length } }.coerceAtLeast(1)
    var accMs = line.startMs
    return groups.mapIndexed { idx, group ->
        val gChars = group.sumOf { it.length }.coerceAtLeast(1)
        val segDur = if (idx == groups.lastIndex) {
            (line.endMs - accMs).coerceAtLeast(320L)
        } else {
            (dur * gChars / totalChars).coerceAtLeast(380L)
        }
        val chunkStart = accMs
        val chunkEnd = (chunkStart + segDur).coerceAtMost(line.endMs.coerceAtLeast(chunkStart + 320L))
        accMs = chunkEnd

        val joined = group.joinToString(" ").uppercase()
        val displayLines = if (group.size >= 2 && joined.length > 9) {
            val mid = (group.size + 1) / 2
            listOf(
                group.subList(0, mid).joinToString(" ").uppercase(),
                group.subList(mid, group.size).joinToString(" ").uppercase()
            )
        } else {
            listOf(joined)
        }
        LyricChunk(
            lines = displayLines,
            startMs = chunkStart,
            endMs = chunkEnd,
            rawLetters = extractLetters(joined)
        )
    }
}

private fun extractLetters(text: String): String {
    val filtered = text.uppercase().filter { it in ATLAS_CHARS }
    return filtered.ifEmpty { "VINCHORD" }
}

private fun sampleChunkTargets(
    lines: List<String>,
    viewportW: Float,
    viewportH: Float,
    seed: Int
): List<Offset> {
    if (lines.isEmpty() || viewportW < 60f || viewportH < 60f) return emptyList()
    val sampleW = 240
    val sampleH = 140
    val bmp = Bitmap.createBitmap(sampleW, sampleH, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bmp)

    val longest = lines.maxOf { it.length }.coerceAtLeast(1)
    val rawSize = if (lines.size == 1) {
        if (longest <= 3) sampleW * 0.44f else min(sampleW * 0.25f, (sampleW * 0.86f) / (longest * 0.60f))
    } else {
        min(sampleW * 0.21f, (sampleW * 0.86f) / (longest * 0.60f))
    }
    val fontSize = rawSize.coerceIn(22f, 76f)

    val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        textSize = fontSize
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        textAlign = AndroidPaint.Align.CENTER
    }
    val fm = paint.fontMetrics
    val lineStep = fontSize * 1.08f
    val totalH = lineStep * lines.size
    val startY = sampleH * 0.5f - totalH * 0.5f + lineStep * 0.5f - (fm.ascent + fm.descent) * 0.5f

    lines.forEachIndexed { idx, line ->
        canvas.drawText(line, sampleW * 0.5f, startY + idx * lineStep, paint)
    }

    val pixels = IntArray(sampleW * sampleH)
    bmp.getPixels(pixels, 0, sampleW, 0, 0, sampleW, sampleH)
    bmp.recycle()

    val step = 3
    val rawPoints = ArrayList<Offset>(600)
    val drawBoxW = viewportW * 0.90f
    val drawBoxH = drawBoxW * (sampleH.toFloat() / sampleW.toFloat())
    val originX = (viewportW - drawBoxW) * 0.5f
    val originY = (viewportH - drawBoxH) * 0.5f

    var y = 0
    while (y < sampleH) {
        var x = 0
        while (x < sampleW) {
            val alpha = (pixels[y * sampleW + x] ushr 24) and 0xFF
            if (alpha > 110) {
                rawPoints.add(
                    Offset(
                        x = originX + (x.toFloat() / sampleW) * drawBoxW,
                        y = originY + (y.toFloat() / sampleH) * drawBoxH
                    )
                )
            }
            x += step
        }
        y += step
    }

    if (rawPoints.isEmpty()) return emptyList()
    // Deterministic shuffle so morphing looks smooth and evenly distributed
    rawPoints.shuffle(Random(seed))
    return rawPoints
}

@Composable
private fun ParticleSwarmLyricsView(
    isMatrixLetters: Boolean,
    timeline: LyricsTimeline,
    playbackClock: LyricsPlaybackClock,
    activeIndex: Int,
    isPlaying: Boolean,
    primaryInk: Color,
    accentColor: Color,
    secondaryAccent: Color,
    translatedMap: Map<Int, String>,
    showTranslation: Boolean,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    val safeIdx = activeIndex.coerceIn(0, (timeline.lines.size - 1).coerceAtLeast(0))
    val activeLine = timeline.lines.getOrNull(safeIdx)
    val chunks = remember(activeLine?.index, activeLine?.text, activeLine?.startMs, activeLine?.endMs) {
        activeLine?.let { chunkLyricLine(it) }.orEmpty()
    }

    var activeChunkIdx by remember(safeIdx, chunks) { mutableIntStateOf(0) }
    var isInstrumentalGap by remember { mutableStateOf(false) }
    var currentTargets by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var currentLetters by remember { mutableStateOf("VINCHORD") }
    var currentChunkDurationMs by remember { mutableStateOf(2400L) }

    // Pre-baked glyph sprite atlas (rebuilt only if ink color changes)
    val glyphAtlas = remember(isMatrixLetters, primaryInk) {
        if (isMatrixLetters) buildGlyphSpriteAtlas(primaryInk.toArgb()) else null
    }
    DisposableEffect(glyphAtlas) {
        onDispose { glyphAtlas?.recycle() }
    }

    // Reusable fixed particle pool (never re-allocated per line -> zero sudden resets)
    val particles = remember {
        val rng = Random(42)
        List(SWARM_POOL_SIZE) {
            SwarmParticle(
                x = rng.nextFloat() * 800f,
                y = rng.nextFloat() * 1400f,
                driftAngle = rng.nextFloat() * (2f * PI.toFloat()),
                driftSpeed = 0.22f + rng.nextFloat() * 0.42f,
                colorMix = rng.nextFloat()
            )
        }
    }
    var poolInitialized by remember { mutableStateOf(false) }

    // Track active chunk & instrumental gaps continuously
    LaunchedEffect(chunks, safeIdx, timeline.syncOffsetMs) {
        while (true) {
            withFrameNanos {
                val nowMs = playbackClock.positionMs + timeline.syncOffsetMs
                if (chunks.isEmpty() || activeLine == null) {
                    isInstrumentalGap = true
                } else {
                    val gapAfterLine = nowMs > activeLine.endMs + 1500L
                    val gapBeforeLine = nowMs < activeLine.startMs - 1500L
                    isInstrumentalGap = gapAfterLine || gapBeforeLine
                    val nextChunk = chunks.indexOfLast { nowMs >= it.startMs }.coerceIn(0, chunks.lastIndex)
                    if (nextChunk != activeChunkIdx) {
                        activeChunkIdx = nextChunk
                    }
                }
            }
        }
    }

    // Off-screen bitmap glyph sampling on Dispatchers.Default whenever chunk or viewport changes
    LaunchedEffect(chunks, activeChunkIdx, viewportSize, isInstrumentalGap) {
        if (viewportSize.width < 60 || viewportSize.height < 60) return@LaunchedEffect
        if (!poolInitialized) {
            val rng = Random(99)
            particles.forEach { p ->
                p.x = rng.nextFloat() * viewportSize.width
                p.y = rng.nextFloat() * viewportSize.height
                p.tx = p.x
                p.ty = p.y
            }
            poolInitialized = true
        }
        val chunk = chunks.getOrNull(activeChunkIdx)
        if (isInstrumentalGap || chunk == null) {
            currentTargets = emptyList()
            return@LaunchedEffect
        }
        currentLetters = chunk.rawLetters
        currentChunkDurationMs = (chunk.endMs - chunk.startMs).coerceAtLeast(450L)
        val sampled = withContext(Dispatchers.Default) {
            sampleChunkTargets(
                lines = chunk.lines,
                viewportW = viewportSize.width.toFloat(),
                viewportH = viewportSize.height.toFloat(),
                seed = safeIdx * 31 + activeChunkIdx
            )
        }
        currentTargets = sampled
    }

    // Smoothly retarget particles directly from their live positions (no abrupt jumps!)
    LaunchedEffect(currentTargets, currentLetters, viewportSize) {
        if (viewportSize.width < 60 || viewportSize.height < 60) return@LaunchedEffect
        val maxAnchored = (particles.size * 0.82f).toInt()
        val count = min(currentTargets.size, maxAnchored)
        val letters = currentLetters.ifEmpty { "VINCHORD" }

        for (i in particles.indices) {
            val p = particles[i]
            val ch = letters[i % letters.length]
            p.charIndex = ATLAS_CHARS.indexOf(ch).coerceAtLeast(0)
            if (i < count) {
                p.anchored = true
                p.tx = currentTargets[i].x
                p.ty = currentTargets[i].y
                if (reducedMotion) {
                    p.x = p.tx
                    p.y = p.ty
                    p.vx = 0f
                    p.vy = 0f
                }
            } else {
                p.anchored = false
            }
        }
    }

    // Critically damped continuous spring simulation (frame-rate independent, duration-adaptive)
    var frameTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(isPlaying, reducedMotion) {
        var prevNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                val dtMs = if (prevNanos == 0L) 16.667f else ((frameNanos - prevNanos) / 1_000_000f).coerceIn(1f, 40f)
                prevNanos = frameNanos
                val dtSec = dtMs / 1000f
                val w = viewportSize.width.toFloat().coerceAtLeast(1f)
                val h = viewportSize.height.toFloat().coerceAtLeast(1f)

                // Adaptive omega: snappy on fast lines (~900ms), silky dreamy on slow ballads (~3500ms)
                val durFactor = (currentChunkDurationMs.toFloat() / 2200f).coerceIn(0.45f, 1.55f)
                val omega = (8.8f / durFactor).coerceIn(5.6f, 16.5f)
                // Critically damped spring: damping = 2 * omega (zero overshoot jitter)
                val damping = 2.0f * omega

                for (i in particles.indices) {
                    val p = particles[i]
                    if (p.anchored && !reducedMotion) {
                        val ax = (p.tx - p.x) * (omega * omega) - p.vx * damping
                        val ay = (p.ty - p.y) * (omega * omega) - p.vy * damping
                        p.vx += ax * dtSec
                        p.vy += ay * dtSec
                        p.x += p.vx * dtSec
                        p.y += p.vy * dtSec
                    } else if (!p.anchored && !reducedMotion) {
                        p.driftAngle += 0.55f * dtSec
                        val speedScale = if (isPlaying) 24f else 9f
                        p.vx = p.vx * 0.94f + cos(p.driftAngle) * p.driftSpeed * speedScale * 0.06f
                        p.vy = p.vy * 0.94f + sin(p.driftAngle) * p.driftSpeed * speedScale * 0.06f
                        p.x += p.vx * dtSec * 3.5f
                        p.y += p.vy * dtSec * 3.5f
                        if (p.x < -12f) p.x = w + 12f
                        if (p.x > w + 12f) p.x = -12f
                        if (p.y < -12f) p.y = h + 12f
                        if (p.y > h + 12f) p.y = -12f
                    }
                }
                frameTick++
            }
        }
    }

    val dotRadiusPx = with(density) { 2.05.dp.toPx() }
    val glyphDrawSizePx = with(density) { 8.4.dp.toPx() }
    val atlasSrcRect = remember { AndroidRect() }
    val atlasDstRect = remember { AndroidRect() }
    val atlasPaint = remember { AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG or AndroidPaint.FILTER_BITMAP_FLAG) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { viewportSize = it }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Read frameTick so Canvas invalidates at 60/120Hz
            @Suppress("UNUSED_VARIABLE")
            val tick = frameTick

            if (isMatrixLetters && glyphAtlas != null) {
                drawIntoCanvas { canvas ->
                    val nc = canvas.nativeCanvas
                    val half = glyphDrawSizePx * 0.5f
                    for (i in particles.indices) {
                        val p = particles[i]
                        val srcLeft = p.charIndex * ATLAS_CELL_PX
                        atlasSrcRect.set(srcLeft, 0, srcLeft + ATLAS_CELL_PX, ATLAS_CELL_PX)
                        val drawHalf = if (p.anchored) half else half * 0.82f
                        atlasDstRect.set(
                            (p.x - drawHalf).toInt(),
                            (p.y - drawHalf).toInt(),
                            (p.x + drawHalf).toInt(),
                            (p.y + drawHalf).toInt()
                        )
                        atlasPaint.alpha = if (p.anchored) 242 else 82
                        nc.drawBitmap(glyphAtlas, atlasSrcRect, atlasDstRect, atlasPaint)
                    }
                }
            } else {
                // Stardust luminous dot-matrix particles
                for (i in particles.indices) {
                    val p = particles[i]
                    val dotColor = if (p.colorMix > 0.35f) primaryInk else accentColor
                    if (p.anchored) {
                        drawCircle(
                            color = secondaryAccent.copy(alpha = 0.22f),
                            radius = dotRadiusPx * 2.1f,
                            center = Offset(p.x, p.y)
                        )
                        drawCircle(
                            color = dotColor.copy(alpha = 0.95f),
                            radius = dotRadiusPx,
                            center = Offset(p.x, p.y)
                        )
                    } else {
                        drawCircle(
                            color = dotColor.copy(alpha = 0.32f),
                            radius = dotRadiusPx * 0.72f,
                            center = Offset(p.x, p.y)
                        )
                    }
                }
            }
        }

        // Optional translation subtitle quietly anchored below the particle stage
        val trans = if (showTranslation) translatedMap[safeIdx] else null
        if (!trans.isNullOrBlank()) {
            Text(
                text = trans,
                color = primaryInk.copy(alpha = 0.68f),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 28.dp, vertical = 48.dp)
            )
        }
    }
}

private fun computeLineWordProgress(line: TimedLyricLine, nowMs: Long): Float {
    if (line.words.isNotEmpty()) {
        val firstStart = line.words.first().startMs
        val lastEnd = line.words.last().endMs.coerceAtLeast(firstStart + 200L)
        if (nowMs <= firstStart) return 0f
        if (nowMs >= lastEnd) return 1f
        val totalChars = line.text.length.coerceAtLeast(1).toFloat()
        var charFloat = 0f
        for (w in line.words) {
            if (nowMs < w.startMs) {
                charFloat = w.startCharIndex.toFloat()
                break
            } else if (nowMs <= w.endMs) {
                val wDur = (w.endMs - w.startMs).coerceAtLeast(60L).toFloat()
                val frac = ((nowMs - w.startMs).toFloat() / wDur).coerceIn(0f, 1f)
                charFloat = w.startCharIndex + (w.endCharIndex - w.startCharIndex).coerceAtLeast(1) * frac
                break
            } else {
                charFloat = w.endCharIndex.toFloat()
            }
        }
        return (charFloat / totalChars).coerceIn(0f, 1f)
    }
    val dur = (line.endMs - line.startMs).coerceAtLeast(320L).toFloat()
    return ((nowMs - line.startMs).toFloat() / dur).coerceIn(0f, 1f)
}

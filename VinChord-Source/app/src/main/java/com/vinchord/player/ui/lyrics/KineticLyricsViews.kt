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
import androidx.compose.runtime.mutableFloatStateOf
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
import com.vinchord.player.lyrics.LyricsSyncType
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
import kotlin.math.floor
import kotlin.math.roundToInt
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
    songTitle: String = "",
    artistName: String = "",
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
            songTitle = songTitle,
            artistName = artistName,
            translatedMap = translatedMap,
            romanizedMap = romanizedMap,
            showTranslation = showTranslation,
            showRomanization = showRomanization,
            reducedMotion = reducedMotion,
            modifier = modifier
        )

        LyricsDisplayMode.STARDUST_PARTICLES -> AlienDustParticlesLyricsView(
            timeline = timeline,
            playbackClock = playbackClock,
            activeIndex = activeIndex,
            isPlaying = isPlaying,
            primaryInk = primaryInk,
            translatedMap = translatedMap,
            romanizedMap = romanizedMap,
            showTranslation = showTranslation,
            showRomanization = showRomanization,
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
// 3 & 4. MATRIX GLYPH SWARM & STARDUST PARTICLES (Multilingual Contour + Hex Fill + Word Sequence)
// =================================================================================================

private data class LyricChunk(
    val wordRows: List<List<String>>,
    val startMs: Long,
    val endMs: Long,
    val rawText: String
)

private data class SwarmTargetPoint(
    val x: Float,
    val y: Float,
    val isEdge: Boolean,
    val wordIdx: Int
)

private data class PlacedSwarmWord(
    val text: String,
    val cx: Float,
    val cy: Float,
    val wordIdx: Int
)

private data class SampledChunkResult(
    val points: List<SwarmTargetPoint>,
    val totalWords: Int,
    val placedWords: List<PlacedSwarmWord>,
    val haloFontSizePx: Float
)

private class SwarmParticle(
    var x: Float,
    var y: Float,
    var vx: Float = 0f,
    var vy: Float = 0f,
    var tx: Float = x,
    var ty: Float = y,
    var anchored: Boolean = false,
    var isEdge: Boolean = false,
    var wordIdx: Int = 0,
    var charIndex: Int = 0,
    var driftAngle: Float = 0f,
    var driftSpeed: Float = 0.35f,
    var colorMix: Float = 0.5f
)

private const val ATLAS_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
private const val ATLAS_CELL_PX = 24
private const val MATRIX_POOL_SIZE = 920
private const val SAND_POOL_SIZE = 1680

private fun buildGlyphSpriteAtlas(colorArgb: Int): Bitmap {
    val bmp = Bitmap.createBitmap(ATLAS_CHARS.length * ATLAS_CELL_PX, ATLAS_CELL_PX, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bmp)
    val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = colorArgb
        textSize = ATLAS_CELL_PX * 0.68f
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

private fun buildTrackGlyphPool(songTitle: String, artistName: String, fallbackText: String): String {
    val seen = LinkedHashSet<Char>()
    for (ch in (songTitle + artistName)) {
        if (ch in ATLAS_CHARS) seen.add(ch)
    }
    if (seen.size < 4) {
        for (ch in fallbackText) {
            if (ch in ATLAS_CHARS) seen.add(ch)
        }
    }
    return if (seen.isEmpty()) "VinChord" else seen.joinToString("")
}

private fun containsRtlScript(text: String): Boolean {
    for (ch in text) {
        val dir = Character.getDirectionality(ch)
        if (dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT ||
            dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC
        ) {
            return true
        }
    }
    return false
}

private fun containsComplexTallScript(text: String): Boolean {
    for (ch in text) {
        val code = ch.code
        // Devanagari (0900..097F), Bengali/Gurmukhi/Gujarati/Tamil/Telugu/etc. (0980..0D7F), Arabic (0600..06FF)
        if (code in 0x0600..0x06FF || code in 0x0900..0x0D7F) return true
    }
    return false
}

private fun splitCompactRows(words: List<String>, maxCharsPerRow: Int): List<List<String>> {
    if (words.size <= 1) return listOf(words)
    val joinedLen = words.sumOf { it.length } + (words.size - 1)
    if (joinedLen <= maxCharsPerRow) return listOf(words)
    val mid = (words.size + 1) / 2
    return listOf(words.subList(0, mid), words.subList(mid, words.size))
}

private fun chunkLyricLine(
    line: TimedLyricLine,
    overrideText: String? = null
): List<LyricChunk> {
    val sourceText = (overrideText?.takeIf { it.isNotBlank() } ?: line.text).trim()
    val rawWords = sourceText.split(Regex("\\s+")).filter { it.isNotBlank() }
    if (rawWords.isEmpty()) return emptyList()

    val maxCharsCompact = if (containsComplexTallScript(sourceText)) 10 else 12
    val dur = (line.endMs - line.startMs).coerceAtLeast(450L)

    if (rawWords.size <= 4 && sourceText.length <= 22) {
        return listOf(
            LyricChunk(
                wordRows = splitCompactRows(rawWords, maxCharsCompact),
                startMs = line.startMs,
                endMs = line.endMs,
                rawText = sourceText
            )
        )
    }

    // Group longer lines into compact 2–3 word chunks so every script stays crisp on mobile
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

        val joined = group.joinToString(" ")
        LyricChunk(
            wordRows = splitCompactRows(group, maxCharsCompact),
            startMs = chunkStart,
            endMs = chunkEnd,
            rawText = joined
        )
    }
}

private data class WordBox(
    val wordIdx: Int,
    val x0: Float,
    val x1: Float,
    val y0: Float,
    val y1: Float
)

private fun sampleChunkTargets(
    wordRows: List<List<String>>,
    rawText: String,
    viewportW: Float,
    viewportH: Float,
    seed: Int,
    isFineSand: Boolean = false
): SampledChunkResult {
    if (wordRows.isEmpty() || viewportW < 60f || viewportH < 60f) {
        return SampledChunkResult(emptyList(), 1, emptyList(), 36f)
    }

    val sampleW = 320
    val sampleH = 200
    val bmp = Bitmap.createBitmap(sampleW, sampleH, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bmp)

    val isRtl = containsRtlScript(rawText)
    val isTallScript = containsComplexTallScript(rawText)
    val lineMult = if (isTallScript) 1.44f else 1.26f
    val wordGap = 15f
    val safeW = sampleW * 0.88f
    val safeH = sampleH * 0.80f

    val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        textAlign = AndroidPaint.Align.CENTER
    }

    var fontSize = 68f
    val minFont = 26f
    while (fontSize > minFont) {
        paint.textSize = fontSize
        var maxRowW = 0f
        for (row in wordRows) {
            var rw = 0f
            for (i in row.indices) {
                rw += paint.measureText(row[i])
                if (i < row.lastIndex) rw += wordGap
            }
            if (rw > maxRowW) maxRowW = rw
        }
        val totalH = wordRows.size * fontSize * lineMult
        if (maxRowW <= safeW && totalH <= safeH) break
        fontSize -= 2f
    }
    paint.textSize = fontSize

    val fm = paint.fontMetrics
    val lineStep = fontSize * lineMult
    val totalH = lineStep * wordRows.size
    val startCenterY = sampleH * 0.5f - totalH * 0.5f + lineStep * 0.5f
    val baselineOffset = -(fm.ascent + fm.descent) * 0.5f

    val drawBoxW = viewportW * 0.90f
    val drawBoxH = drawBoxW * (sampleH.toFloat() / sampleW.toFloat())
    val originX = (viewportW - drawBoxW) * 0.5f
    val originY = (viewportH - drawBoxH) * 0.5f
    val scaleX = drawBoxW / sampleW.toFloat()
    val scaleY = drawBoxH / sampleH.toFloat()

    val wordBoxes = ArrayList<WordBox>()
    val placedWords = ArrayList<PlacedSwarmWord>()
    var globalWordIdx = 0

    wordRows.forEachIndexed { rIdx, row ->
        val cy = startCenterY + rIdx * lineStep
        val widths = row.map { paint.measureText(it) }
        val totalRowW = widths.sum() + max(0, row.size - 1) * wordGap
        var cursorX = if (isRtl) (sampleW * 0.5f + totalRowW * 0.5f) else (sampleW * 0.5f - totalRowW * 0.5f)

        row.forEachIndexed { wi, word ->
            val wW = widths[wi]
            val cx = if (isRtl) (cursorX - wW * 0.5f) else (cursorX + wW * 0.5f)
            canvas.drawText(word, cx, cy + baselineOffset, paint)

            wordBoxes.add(
                WordBox(
                    wordIdx = globalWordIdx,
                    x0 = cx - wW * 0.5f - wordGap * 0.45f,
                    x1 = cx + wW * 0.5f + wordGap * 0.45f,
                    y0 = cy - lineStep * 0.52f,
                    y1 = cy + lineStep * 0.52f
                )
            )
            placedWords.add(
                PlacedSwarmWord(
                    text = word,
                    cx = originX + cx * scaleX,
                    cy = originY + (cy + baselineOffset) * scaleY,
                    wordIdx = globalWordIdx
                )
            )

            cursorX = if (isRtl) (cursorX - wW - wordGap) else (cursorX + wW + wordGap)
            globalWordIdx++
        }
    }

    val pixels = IntArray(sampleW * sampleH)
    bmp.getPixels(pixels, 0, sampleW, 0, 0, sampleW, sampleH)
    bmp.recycle()

    fun isOpaque(x: Int, y: Int): Boolean {
        if (x < 0 || y < 0 || x >= sampleW || y >= sampleH) return false
        return ((pixels[y * sampleW + x] ushr 24) and 0xFF) > 92
    }

    fun findWordIndex(x: Float, y: Float): Int {
        for (b in wordBoxes) {
            if (y in b.y0..b.y1 && x in b.x0..b.x1) return b.wordIdx
        }
        return 0
    }

    val totalWords = globalWordIdx.coerceAtLeast(1)
    val edgeByWord = List(totalWords) { ArrayList<SwarmTargetPoint>() }
    val fillByWord = List(totalWords) { ArrayList<SwarmTargetPoint>() }

    // Pass 1: Tight 2px contour sampling preserves Devanagari matras, Arabic diacritic dots & Kanji strokes
    var y = 1
    while (y < sampleH - 1) {
        var x = 1
        while (x < sampleW - 1) {
            if (isOpaque(x, y)) {
                val onContour = !isOpaque(x - 2, y) || !isOpaque(x + 2, y) || !isOpaque(x, y - 2) || !isOpaque(x, y + 2)
                if (onContour) {
                    val wi = findWordIndex(x.toFloat(), y.toFloat())
                    edgeByWord[wi].add(
                        SwarmTargetPoint(
                            x = originX + x * scaleX,
                            y = originY + y * scaleY,
                            isEdge = true,
                            wordIdx = wi
                        )
                    )
                }
            }
            x += 2
        }
        y += 2
    }

    // Pass 2: Hexagonal staggered interior fill (finer grain grid for live-sand powder mode)
    val hexStepX = if (isFineSand) 3 else 4
    val hexStepY = if (isFineSand) 2 else 3
    var rowCounter = 0
    var hy = 2
    while (hy < sampleH - 2) {
        val offsetX = if (rowCounter++ % 2 == 1) hexStepX / 2 else 0
        var hx = 2 + offsetX
        while (hx < sampleW - 2) {
            if (isOpaque(hx, hy)) {
                val wi = findWordIndex(hx.toFloat(), hy.toFloat())
                fillByWord[wi].add(
                    SwarmTargetPoint(
                        x = originX + hx * scaleX,
                        y = originY + hy * scaleY,
                        isEdge = false,
                        wordIdx = wi
                    )
                )
            }
            hx += hexStepX
        }
        hy += hexStepY
    }

    val rng = Random(seed)
    fun selectFair(buckets: List<ArrayList<SwarmTargetPoint>>, budget: Int): List<SwarmTargetPoint> {
        val totalAvail = buckets.sumOf { it.size }
        if (totalAvail == 0) return emptyList()
        val out = ArrayList<SwarmTargetPoint>(min(totalAvail, budget))
        val scale = min(1f, budget.toFloat() / totalAvail.toFloat())
        for (b in buckets) {
            if (b.isEmpty()) continue
            b.shuffle(rng)
            val take = min(b.size, max(1, (b.size * scale).roundToInt()))
            for (k in 0 until take) out.add(b[k])
        }
        return out
    }

    // Contour priority + staggered hex fill with fair per-word quotas
    val edgeBudget = if (isFineSand) 920 else 520
    val fillBudget = if (isFineSand) 560 else 280
    val combined = ArrayList<SwarmTargetPoint>(edgeBudget + fillBudget).apply {
        addAll(selectFair(edgeByWord, edgeBudget))
        addAll(selectFair(fillByWord, fillBudget))
    }

    return SampledChunkResult(
        points = combined,
        totalWords = totalWords,
        placedWords = placedWords,
        haloFontSizePx = fontSize * scaleX
    )
}

private fun buildFullLineChunk(line: TimedLyricLine, romanizedOverride: String?): LyricChunk? {
    val sourceText = (romanizedOverride?.takeIf { it.isNotBlank() } ?: line.text).trim()
    val rawWords = sourceText.split(Regex("\\s+")).filter { it.isNotBlank() }
    if (rawWords.isEmpty()) return null
    val maxChars = if (containsComplexTallScript(sourceText)) 12 else 16
    return LyricChunk(
        wordRows = splitCompactRows(rawWords, maxChars),
        startMs = line.startMs,
        endMs = line.endMs,
        rawText = sourceText
    )
}

private fun findLookaheadLineIndex(
    timeline: LyricsTimeline,
    nowMs: Long,
    preRollMs: Long,
    fallbackIndex: Int
): Int {
    if (timeline.lines.isEmpty()) return -1
    if (timeline.syncType == LyricsSyncType.PLAIN) {
        return fallbackIndex.coerceIn(0, timeline.lines.lastIndex)
    }
    val probeMs = nowMs + preRollMs
    val idx = timeline.lines.indexOfLast { it.startMs <= probeMs }
    return idx.coerceIn(-1, timeline.lines.lastIndex)
}

/**
 * MATRIX GLYPH SWARM (Current visual setup preserved verbatim; word-by-word sync removed,
 * timed lyrics only, pre-sampled lookahead + 220ms anticipatory pre-roll for dead-on vocal lock).
 */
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
    songTitle: String = "",
    artistName: String = "",
    translatedMap: Map<Int, String>,
    romanizedMap: Map<Int, String> = emptyMap(),
    showTranslation: Boolean,
    showRomanization: Boolean = false,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    val isTimedLyrics = timeline.syncType != LyricsSyncType.PLAIN

    // Lookahead line & chunk index driven directly by the native frame clock (~220ms pre-roll)
    var lookaheadLineIdx by remember(timeline) {
        mutableIntStateOf(if (isTimedLyrics) -1 else activeIndex.coerceIn(0, (timeline.lines.size - 1).coerceAtLeast(0)))
    }
    var activeChunkIdx by remember(timeline) { mutableIntStateOf(0) }
    var isInstrumentalGap by remember { mutableStateOf(false) }
    var currentSampled by remember { mutableStateOf(SampledChunkResult(emptyList(), 1, emptyList(), 36f)) }
    var currentChunkDurationMs by remember { mutableStateOf(2000L) }
    var lineSettledProgress by remember { mutableFloatStateOf(1f) }

    val safeIdx = lookaheadLineIdx.coerceIn(0, (timeline.lines.size - 1).coerceAtLeast(0))
    val activeLine = if (lookaheadLineIdx in timeline.lines.indices) timeline.lines[lookaheadLineIdx] else null
    val romanizedOverride = if (showRomanization && lookaheadLineIdx in timeline.lines.indices) romanizedMap[lookaheadLineIdx] else null
    val chunks = remember(activeLine?.index, activeLine?.text, activeLine?.startMs, activeLine?.endMs, romanizedOverride) {
        activeLine?.let { chunkLyricLine(it, romanizedOverride) }.orEmpty()
    }

    val trackGlyphPool = remember(songTitle, artistName, activeLine?.text) {
        buildTrackGlyphPool(songTitle, artistName, activeLine?.text.orEmpty())
    }

    // In-memory pre-sample cache keyed by (lineIdx, chunkIdx) for 0ms transition latency
    val sampleCache = remember(timeline, viewportSize, showRomanization) {
        HashMap<Long, SampledChunkResult>(16)
    }

    // Pure monochrome glyph sprite atlas (unchanged Matrix look)
    val primaryGlyphAtlas = remember(isMatrixLetters, primaryInk) {
        if (isMatrixLetters) buildGlyphSpriteAtlas(primaryInk.toArgb()) else null
    }
    DisposableEffect(primaryGlyphAtlas) {
        onDispose {
            primaryGlyphAtlas?.recycle()
        }
    }

    val poolSize = if (isMatrixLetters) MATRIX_POOL_SIZE else SAND_POOL_SIZE
    val particles = remember(isMatrixLetters) {
        val rng = Random(42)
        List(poolSize) {
            SwarmParticle(
                x = rng.nextFloat() * 800f,
                y = rng.nextFloat() * 1400f,
                driftAngle = rng.nextFloat() * (2f * PI.toFloat()),
                driftSpeed = if (isMatrixLetters) (0.20f + rng.nextFloat() * 0.36f) else (0.28f + rng.nextFloat() * 0.55f),
                colorMix = rng.nextFloat()
            )
        }
    }
    var poolInitialized by remember { mutableStateOf(false) }

    // Frame-locked timed lyrics lookahead (~220ms anticipatory pre-roll, NO word-by-word sync)
    LaunchedEffect(timeline, isTimedLyrics, activeIndex) {
        while (true) {
            withFrameNanos {
                if (!isTimedLyrics || timeline.lines.isEmpty()) {
                    isInstrumentalGap = true
                    lineSettledProgress = 0f
                } else {
                    val nowMs = playbackClock.positionMs + timeline.syncOffsetMs
                    val preRollMs = 220L
                    val nextLine = findLookaheadLineIndex(timeline, nowMs, preRollMs, activeIndex)
                    if (nextLine != lookaheadLineIdx) {
                        lookaheadLineIdx = nextLine
                        activeChunkIdx = 0
                    }
                    val line = timeline.lines.getOrNull(nextLine)
                    if (line == null) {
                        isInstrumentalGap = true
                        lineSettledProgress = 0f
                    } else {
                        val gapBefore = nowMs < line.startMs - preRollMs - 80L
                        val gapAfter = nowMs > line.endMs + 1100L
                        isInstrumentalGap = gapBefore || gapAfter
                        val lineChunks = chunkLyricLine(
                            line,
                            if (showRomanization) romanizedMap[nextLine] else null
                        )
                        if (lineChunks.isNotEmpty()) {
                            val probeChunkMs = nowMs + 180L
                            val cIdx = lineChunks.indexOfLast { probeChunkMs >= it.startMs }.coerceIn(0, lineChunks.lastIndex)
                            if (cIdx != activeChunkIdx) activeChunkIdx = cIdx
                            val ch = lineChunks[cIdx]
                            val dur = (ch.endMs - ch.startMs).coerceAtLeast(420L)
                            currentChunkDurationMs = dur
                            lineSettledProgress = ((nowMs - (ch.startMs - preRollMs)).toFloat() / 360f).coerceIn(0f, 1f)
                        }
                    }
                }
            }
        }
    }

    // Load current chunk (cache hit = 0ms) + pre-sample upcoming chunk/line in background
    LaunchedEffect(lookaheadLineIdx, chunks, activeChunkIdx, viewportSize, isInstrumentalGap, isTimedLyrics) {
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
        if (!isTimedLyrics || isInstrumentalGap || chunk == null) {
            currentSampled = SampledChunkResult(emptyList(), 1, emptyList(), 36f)
            return@LaunchedEffect
        }
        val cacheKey = (lookaheadLineIdx.toLong() shl 16) or activeChunkIdx.toLong()
        val cached = sampleCache[cacheKey]
        if (cached != null) {
            currentSampled = cached
        } else {
            val sampled = withContext(Dispatchers.Default) {
                sampleChunkTargets(
                    wordRows = chunk.wordRows,
                    rawText = chunk.rawText,
                    viewportW = viewportSize.width.toFloat(),
                    viewportH = viewportSize.height.toFloat(),
                    seed = safeIdx * 31 + activeChunkIdx,
                    isFineSand = !isMatrixLetters
                )
            }
            sampleCache[cacheKey] = sampled
            currentSampled = sampled
        }

        // Pre-sample next chunk or next line's first chunk so next transition has 0ms bitmap latency
        val nextChunkInLine = chunks.getOrNull(activeChunkIdx + 1)
        if (nextChunkInLine != null) {
            val nextKey = (lookaheadLineIdx.toLong() shl 16) or (activeChunkIdx + 1).toLong()
            if (!sampleCache.containsKey(nextKey)) {
                val pre = withContext(Dispatchers.Default) {
                    sampleChunkTargets(
                        wordRows = nextChunkInLine.wordRows,
                        rawText = nextChunkInLine.rawText,
                        viewportW = viewportSize.width.toFloat(),
                        viewportH = viewportSize.height.toFloat(),
                        seed = safeIdx * 31 + (activeChunkIdx + 1),
                        isFineSand = !isMatrixLetters
                    )
                }
                sampleCache[nextKey] = pre
            }
        } else {
            val nextLineIdx = lookaheadLineIdx + 1
            val nextLineObj = timeline.lines.getOrNull(nextLineIdx)
            val nextFirstChunk = nextLineObj?.let {
                chunkLyricLine(it, if (showRomanization) romanizedMap[nextLineIdx] else null).firstOrNull()
            }
            if (nextFirstChunk != null) {
                val nextKey = (nextLineIdx.toLong() shl 16)
                if (!sampleCache.containsKey(nextKey)) {
                    val pre = withContext(Dispatchers.Default) {
                        sampleChunkTargets(
                            wordRows = nextFirstChunk.wordRows,
                            rawText = nextFirstChunk.rawText,
                            viewportW = viewportSize.width.toFloat(),
                            viewportH = viewportSize.height.toFloat(),
                            seed = nextLineIdx * 31,
                            isFineSand = !isMatrixLetters
                        )
                    }
                    sampleCache[nextKey] = pre
                }
            }
        }
    }

    // Retarget all anchored Matrix particles together (full line, zero word-by-word gating)
    LaunchedEffect(currentSampled, trackGlyphPool, viewportSize) {
        if (viewportSize.width < 60 || viewportSize.height < 60) return@LaunchedEffect
        val maxAnchored = (particles.size * 0.87f).toInt()
        val pts = currentSampled.points
        val count = min(pts.size, maxAnchored)
        val letters = trackGlyphPool.ifEmpty { "VinChord" }

        for (i in particles.indices) {
            val p = particles[i]
            val ch = letters[i % letters.length]
            p.charIndex = ATLAS_CHARS.indexOf(ch).coerceAtLeast(0)
            if (i < count) {
                val pt = pts[i]
                p.anchored = true
                p.tx = pt.x
                p.ty = pt.y
                p.isEdge = pt.isEdge
                p.wordIdx = pt.wordIdx
                if (reducedMotion) {
                    p.x = p.tx
                    p.y = p.ty
                    p.vx = 0f
                    p.vy = 0f
                }
            } else {
                p.anchored = false
                p.isEdge = false
                p.wordIdx = 0
            }
        }
    }

    // Snappy critically damped spring tuned to finish right at vocal onset (zero word-by-word lag)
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

                val durFactor = (currentChunkDurationMs.toFloat() / 2000f).coerceIn(0.65f, 1.30f)
                val omega = (17.8f / durFactor).coerceIn(14.0f, 22.0f)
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
                        val speedScale = if (isPlaying) 22f else 8f
                        p.vx = p.vx * 0.94f + cos(p.driftAngle) * p.driftSpeed * speedScale * 0.06f
                        p.vy = p.vy * 0.94f + sin(p.driftAngle) * p.driftSpeed * speedScale * 0.06f
                        p.x += p.vx * dtSec * 3.2f
                        p.y += p.vy * dtSec * 3.2f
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

    val edgeGlyphDrawSizePx = with(density) { 7.4.dp.toPx() }
    val fillGlyphDrawSizePx = with(density) { 6.4.dp.toPx() }
    val atlasSrcRect = remember { AndroidRect() }
    val atlasDstRect = remember { AndroidRect() }
    val atlasPaint = remember { AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG or AndroidPaint.FILTER_BITMAP_FLAG) }
    val haloPaint = remember {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = AndroidPaint.Align.CENTER
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { viewportSize = it }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            @Suppress("UNUSED_VARIABLE")
            val tick = frameTick
            val sampled = currentSampled

            // Whisper-soft 8% monochrome backing halo for full line readability
            if (sampled.placedWords.isNotEmpty() && lineSettledProgress > 0.25f) {
                val haloAlpha = min(0.082f, ((lineSettledProgress - 0.25f) / 0.35f) * 0.082f)
                drawIntoCanvas { canvas ->
                    haloPaint.color = primaryInk.copy(alpha = haloAlpha).toArgb()
                    haloPaint.textSize = sampled.haloFontSizePx
                    for (pw in sampled.placedWords) {
                        canvas.nativeCanvas.drawText(pw.text, pw.cx, pw.cy, haloPaint)
                    }
                }
            }

            if (primaryGlyphAtlas != null) {
                drawIntoCanvas { canvas ->
                    val nc = canvas.nativeCanvas
                    for (i in particles.indices) {
                        val p = particles[i]
                        val srcLeft = p.charIndex * ATLAS_CELL_PX
                        atlasSrcRect.set(srcLeft, 0, srcLeft + ATLAS_CELL_PX, ATLAS_CELL_PX)

                        val drawHalf = when {
                            !p.anchored -> fillGlyphDrawSizePx * 0.40f
                            p.isEdge -> edgeGlyphDrawSizePx * 0.5f
                            else -> fillGlyphDrawSizePx * 0.5f
                        }
                        atlasDstRect.set(
                            (p.x - drawHalf).toInt(),
                            (p.y - drawHalf).toInt(),
                            (p.x + drawHalf).toInt(),
                            (p.y + drawHalf).toInt()
                        )
                        atlasPaint.alpha = when {
                            !p.anchored -> 52
                            p.isEdge -> 248
                            else -> 206
                        }
                        nc.drawBitmap(primaryGlyphAtlas, atlasSrcRect, atlasDstRect, atlasPaint)
                    }
                }
            }
        }

        val trans = if (showTranslation && lookaheadLineIdx in timeline.lines.indices) translatedMap[lookaheadLineIdx] else null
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

private class AmbientDustMote(
    var xFrac: Float,
    var yFrac: Float,
    var vx: Float,
    var vy: Float,
    val radiusScale: Float,
    val alphaScale: Float,
    val phase: Float
)

private class AlienDustGrain(
    val tx: Float,
    val ty: Float,
    val airX: Float,
    val airY: Float,
    val disX: Float,
    val disY: Float,
    val normX: Float,
    val seed: Float
)

private data class PreparedDustLine(
    val lineIndex: Int,
    val startMs: Long,
    val endMs: Long,
    val placedWords: List<PlacedSwarmWord>,
    val fontSizePx: Float,
    val grains: List<AlienDustGrain>
)

private fun easeOutCubicFast(t: Float): Float {
    val inv = 1f - t.coerceIn(0f, 1f)
    return 1f - inv * inv * inv
}

private fun easeInCubicFast(t: Float): Float {
    val c = t.coerceIn(0f, 1f)
    return c * c * c
}

/**
 * ALIEN DUST PARTICLES (Suspended zero-gravity fine powdered dust -> integrates into a
 * SOLID, 100% fully clear lyric line right at vocal onset -> disintegrates quickly back into
 * fine powdered dust while the next line simultaneously integrates). Timed lyrics only, no word-by-word.
 */
@Composable
private fun AlienDustParticlesLyricsView(
    timeline: LyricsTimeline,
    playbackClock: LyricsPlaybackClock,
    activeIndex: Int,
    isPlaying: Boolean,
    primaryInk: Color,
    translatedMap: Map<Int, String>,
    romanizedMap: Map<Int, String> = emptyMap(),
    showTranslation: Boolean,
    showRomanization: Boolean = false,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    val isTimedLyrics = timeline.syncType != LyricsSyncType.PLAIN

    // Pre-sampled cache of PreparedDustLine keyed by line index (0ms latency on line transitions)
    val preparedCache = remember(timeline, viewportSize, showRomanization) {
        HashMap<Int, PreparedDustLine>(12)
    }

    var liveNowMs by remember { mutableStateOf(0L) }
    var currentLineIdx by remember(timeline) { mutableIntStateOf(-1) }
    var currentPrepared by remember(timeline, viewportSize) { mutableStateOf<PreparedDustLine?>(null) }
    var outgoingPrepared by remember(timeline, viewportSize) { mutableStateOf<PreparedDustLine?>(null) }
    var nextPrepared by remember(timeline, viewportSize) { mutableStateOf<PreparedDustLine?>(null) }

    // 220 suspended alien fine dust motes floating weightlessly across the stage
    val ambientMotes = remember {
        val rng = Random(7331)
        List(220) {
            AmbientDustMote(
                xFrac = rng.nextFloat(),
                yFrac = rng.nextFloat(),
                vx = (rng.nextFloat() - 0.5f) * 0.016f,
                vy = (rng.nextFloat() - 0.5f) * 0.014f,
                radiusScale = 0.55f + rng.nextFloat() * 0.75f,
                alphaScale = 0.14f + rng.nextFloat() * 0.34f,
                phase = rng.nextFloat() * (2f * PI.toFloat())
            )
        }
    }

    suspend fun getOrSampleDustLine(idx: Int): PreparedDustLine? {
        if (idx !in timeline.lines.indices || viewportSize.width < 60 || viewportSize.height < 60) return null
        preparedCache[idx]?.let { return it }
        val line = timeline.lines[idx]
        val rom = if (showRomanization) romanizedMap[idx] else null
        val chunk = buildFullLineChunk(line, rom) ?: return null
        val w = viewportSize.width.toFloat()
        val h = viewportSize.height.toFloat()
        val prepared = withContext(Dispatchers.Default) {
            val sampled = sampleChunkTargets(
                wordRows = chunk.wordRows,
                rawText = chunk.rawText,
                viewportW = w,
                viewportH = h,
                seed = idx * 97 + 13,
                isFineSand = true
            )
            val rng = Random(idx * 131 + 7)
            val minX = w * 0.08f
            val spanX = (w * 0.84f).coerceAtLeast(1f)
            val grains = sampled.points.map { pt ->
                val ang = rng.nextFloat() * (2f * PI.toFloat())
                val rad = (48f + rng.nextFloat() * 140f) * (w / 420f).coerceIn(0.75f, 1.45f)
                val disAng = rng.nextFloat() * (2f * PI.toFloat())
                val disRad = (55f + rng.nextFloat() * 165f) * (w / 420f).coerceIn(0.75f, 1.45f)
                AlienDustGrain(
                    tx = pt.x,
                    ty = pt.y,
                    airX = pt.x + cos(ang) * rad,
                    airY = pt.y + sin(ang) * rad * 0.72f,
                    disX = pt.x + cos(disAng) * disRad + (rng.nextFloat() - 0.35f) * 60f,
                    disY = pt.y + sin(disAng) * disRad * 0.65f - 28f,
                    normX = ((pt.x - minX) / spanX).coerceIn(0f, 1f),
                    seed = rng.nextFloat()
                )
            }
            PreparedDustLine(
                lineIndex = idx,
                startMs = line.startMs,
                endMs = line.endMs,
                placedWords = sampled.placedWords,
                fontSizePx = sampled.haloFontSizePx,
                grains = grains
            )
        }
        preparedCache[idx] = prepared
        return prepared
    }

    // 60/120Hz frame clock: drives suspended alien dust drift + exact vocal-locked lookahead
    var frameTick by remember { mutableIntStateOf(0) }
    var elapsedSec by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(timeline, isPlaying, isTimedLyrics, reducedMotion) {
        var prevNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                val dtSec = if (prevNanos == 0L) 0.016f else ((frameNanos - prevNanos) / 1_000_000_000f).coerceIn(0.001f, 0.04f)
                prevNanos = frameNanos
                elapsedSec += dtSec

                if (!reducedMotion) {
                    val driftMult = if (isPlaying) 1.0f else 0.38f
                    for (m in ambientMotes) {
                        m.xFrac = (m.xFrac + m.vx * dtSec * driftMult + 1f) % 1f
                        m.yFrac = (m.yFrac + m.vy * dtSec * driftMult + 1f) % 1f
                    }
                }

                if (isTimedLyrics && timeline.lines.isNotEmpty()) {
                    val nowMs = playbackClock.positionMs + timeline.syncOffsetMs
                    liveNowMs = nowMs
                    val nextIdx = findLookaheadLineIndex(timeline, nowMs, 240L, activeIndex)
                    if (nextIdx != currentLineIdx) {
                        if (currentPrepared != null && currentPrepared?.lineIndex != nextIdx) {
                            outgoingPrepared = currentPrepared
                        }
                        currentLineIdx = nextIdx
                        // Instant 0ms swap from pre-sampled cache if already ready
                        preparedCache[nextIdx]?.let { currentPrepared = it }
                    }
                } else {
                    liveNowMs = 0L
                    currentLineIdx = -1
                }
                frameTick++
            }
        }
    }

    // Background sampler: keeps current + next line pre-sampled in RAM (0ms transition lag)
    LaunchedEffect(currentLineIdx, viewportSize, isTimedLyrics, showRomanization) {
        if (!isTimedLyrics || viewportSize.width < 60 || viewportSize.height < 60) return@LaunchedEffect
        if (currentLineIdx in timeline.lines.indices) {
            currentPrepared = getOrSampleDustLine(currentLineIdx)
            nextPrepared = getOrSampleDustLine(currentLineIdx + 1)
        } else {
            currentPrepared = null
            // Pre-warm line 0 while waiting during song intro
            nextPrepared = getOrSampleDustLine(0)
        }
    }

    val dustGrainMinPx = with(density) { 0.56.dp.toPx() }
    val dustGrainMaxPx = with(density) { 1.02.dp.toPx() }
    val solidTextPaint = remember {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG or AndroidPaint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = AndroidPaint.Align.CENTER
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { viewportSize = it }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            @Suppress("UNUSED_VARIABLE")
            val tick = frameTick
            val w = size.width
            val h = size.height
            val nowMs = liveNowMs
            val tSec = elapsedSec

            // 1. Always-present suspended alien fine dust motes floating in zero-gravity air
            for (m in ambientMotes) {
                val pulse = 0.72f + 0.28f * sin(tSec * 1.8f + m.phase)
                val rad = dustGrainMinPx + (dustGrainMaxPx - dustGrainMinPx) * m.radiusScale
                drawCircle(
                    color = primaryInk.copy(alpha = (m.alphaScale * pulse).coerceIn(0.05f, 0.55f)),
                    radius = rad,
                    center = Offset(m.xFrac * w, m.yFrac * h)
                )
            }

            if (!isTimedLyrics) return@Canvas

            // Helper: draws disintegrating fine powdered dust cloud for a line
            fun drawDisintegratingDust(line: PreparedDustLine, disT: Float) {
                val cT = disT.coerceIn(0f, 1f)
                // Solid text dissolves quickly during first 38% of disintegration
                val solidAlpha = (1f - (cT / 0.38f)).coerceIn(0f, 1f)
                if (solidAlpha > 0.01f && line.placedWords.isNotEmpty()) {
                    drawIntoCanvas { canvas ->
                        solidTextPaint.color = primaryInk.copy(alpha = solidAlpha).toArgb()
                        solidTextPaint.textSize = line.fontSizePx
                        for (pw in line.placedWords) {
                            canvas.nativeCanvas.drawText(pw.text, pw.cx, pw.cy, solidTextPaint)
                        }
                    }
                }
                // Fine powdered dust erupts directly from the solid letter strokes and scatters back into air
                val dustPresence = sin((cT * 0.92f + 0.08f).coerceIn(0f, 1f) * PI.toFloat()).coerceIn(0f, 1f)
                if (dustPresence > 0.02f) {
                    for (g in line.grains) {
                        val staggered = ((cT * 1.38f) - g.normX * 0.22f - g.seed * 0.14f).coerceIn(0f, 1f)
                        val e = easeInCubicFast(staggered)
                        val curl = sin(g.seed * 16f + tSec * 4.5f) * 18f * e
                        val px = g.tx + (g.disX - g.tx) * e + curl * 0.5f
                        val py = g.ty + (g.disY - g.ty) * e
                        val a = (1f - e) * 0.92f
                        if (a > 0.02f) {
                            val r = dustGrainMinPx + (dustGrainMaxPx - dustGrainMinPx) * g.seed
                            drawCircle(
                                color = primaryInk.copy(alpha = a),
                                radius = r,
                                center = Offset(px, py)
                            )
                        }
                    }
                }
            }

            // Helper: draws integrating fine dust -> SOLID, 100% fully clear word (zero particle gaps!)
            fun drawIntegratingOrSolidLine(line: PreparedDustLine) {
                val dur = (line.endMs - line.startMs).coerceAtLeast(450L)
                val preRollMs = (dur * 0.14f).toLong().coerceIn(160L, 250L)
                val exitMs = (dur * 0.16f).toLong().coerceIn(150L, 230L)
                val enterStartMs = line.startMs - preRollMs
                val exitStartMs = (line.endMs - exitMs).coerceAtLeast(line.startMs + 220L)

                if (nowMs < enterStartMs - 60L || nowMs > line.endMs + 260L) return

                if (reducedMotion) {
                    val alpha = if (nowMs in line.startMs..line.endMs) 1f else 0f
                    if (alpha > 0.01f) {
                        drawIntoCanvas { canvas ->
                            solidTextPaint.color = primaryInk.copy(alpha = alpha).toArgb()
                            solidTextPaint.textSize = line.fontSizePx
                            for (pw in line.placedWords) {
                                canvas.nativeCanvas.drawText(pw.text, pw.cx, pw.cy, solidTextPaint)
                            }
                        }
                    }
                    return
                }

                when {
                    // PHASE 1: PRE-ROLL INTEGRATE (fine suspended dust accumulates tightly into solid clear word right at startMs!)
                    nowMs < line.startMs -> {
                        val integrateT = ((nowMs - enterStartMs).toFloat() / preRollMs.toFloat()).coerceIn(0f, 1f)
                        // Solid clear word materializes smoothly in the final 42% of pre-roll -> 100% SOLID at startMs!
                        val solidAlpha = ((integrateT - 0.56f) / 0.44f).coerceIn(0f, 1f)
                        // Dust grains fade cleanly into the solid word as it locks so zero dotted gaps remain
                        val dustFade = (1f - ((integrateT - 0.72f) / 0.28f).coerceIn(0f, 1f))
                        if (dustFade > 0.02f) {
                            for (g in line.grains) {
                                val staggered = ((integrateT * 1.28f) - g.seed * 0.26f).coerceIn(0f, 1f)
                                val e = easeOutCubicFast(staggered)
                                val inv = 1f - e
                                val swirlX = cos(g.seed * 14f + tSec * 2.6f) * 20f * inv
                                val swirlY = sin(g.seed * 11f + tSec * 2.2f) * 16f * inv
                                val px = g.tx + (g.airX - g.tx) * inv + swirlX
                                val py = g.ty + (g.airY - g.ty) * inv + swirlY
                                val a = (0.22f + 0.74f * e) * dustFade
                                if (a > 0.02f) {
                                    val r = dustGrainMinPx + (dustGrainMaxPx - dustGrainMinPx) * g.seed
                                    drawCircle(
                                        color = primaryInk.copy(alpha = a),
                                        radius = r,
                                        center = Offset(px, py)
                                    )
                                }
                            }
                        }
                        if (solidAlpha > 0.01f && line.placedWords.isNotEmpty()) {
                            drawIntoCanvas { canvas ->
                                solidTextPaint.color = primaryInk.copy(alpha = solidAlpha).toArgb()
                                solidTextPaint.textSize = line.fontSizePx
                                for (pw in line.placedWords) {
                                    canvas.nativeCanvas.drawText(pw.text, pw.cx, pw.cy, solidTextPaint)
                                }
                            }
                        }
                    }

                    // PHASE 2: VOCAL HOLD (100% SOLID, FULLY CLEAR WORD — zero gaps between particles!)
                    nowMs < exitStartMs -> {
                        if (line.placedWords.isNotEmpty()) {
                            drawIntoCanvas { canvas ->
                                solidTextPaint.color = primaryInk.toArgb()
                                solidTextPaint.textSize = line.fontSizePx
                                for (pw in line.placedWords) {
                                    canvas.nativeCanvas.drawText(pw.text, pw.cx, pw.cy, solidTextPaint)
                                }
                            }
                        }
                    }

                    // PHASE 3: QUICK DISINTEGRATE INTO FINE POWDERED DUST
                    else -> {
                        val disDur = (exitMs + 160L).toFloat().coerceAtLeast(220f)
                        val disT = ((nowMs - exitStartMs).toFloat() / disDur).coerceIn(0f, 1f)
                        drawDisintegratingDust(line, disT)
                    }
                }
            }

            // 2. Render outgoing line's tail disintegration if it's still dispersing into air while the new line integrates
            val out = outgoingPrepared
            if (out != null && out.lineIndex != currentPrepared?.lineIndex && !reducedMotion) {
                val outDur = (out.endMs - out.startMs).coerceAtLeast(450L)
                val outExitMs = (outDur * 0.16f).toLong().coerceIn(150L, 230L)
                val outExitStart = (out.endMs - outExitMs).coerceAtLeast(out.startMs + 220L)
                val disDur = (outExitMs + 160L).toFloat().coerceAtLeast(220f)
                val outDisT = ((nowMs - outExitStart).toFloat() / disDur)
                if (outDisT in 0f..1f) {
                    drawDisintegratingDust(out, outDisT)
                }
            }

            // 3. Render current active line (integrate -> solid clear hold -> disintegrate)
            currentPrepared?.let { drawIntegratingOrSolidLine(it) }

            // 4. Simultaneous next-line integration if next line's pre-roll overlaps current line's disintegration
            val nxt = nextPrepared
            if (nxt != null && nxt.lineIndex != currentPrepared?.lineIndex) {
                val nxtDur = (nxt.endMs - nxt.startMs).coerceAtLeast(450L)
                val nxtPreRoll = (nxtDur * 0.14f).toLong().coerceIn(160L, 250L)
                if (nowMs >= nxt.startMs - nxtPreRoll && nowMs < nxt.startMs) {
                    drawIntegratingOrSolidLine(nxt)
                }
            }
        }

        val trans = if (showTranslation && currentLineIdx in timeline.lines.indices) translatedMap[currentLineIdx] else null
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

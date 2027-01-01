package com.vinchord.player.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import com.vinchord.player.lyrics.LyricsPlaybackClock
import com.vinchord.player.lyrics.TimedWordSpan
import com.vinchord.player.ui.theme.RefreshRateManager
import kotlin.math.abs
import kotlin.math.exp

/**
 * Shared physics constants for VinChord's Silky Fluid Caret:
 * - Exponential time constant [FLUID_CURSOR_TAU_MS] = 76 ms (~135 ms silky settle, frame-rate independent).
 * - Idle blink uses a Hold + Soft Fade envelope after [FLUID_CURSOR_IDLE_HOLD_MS] of rest.
 */
internal const val FLUID_CURSOR_TAU_MS = 76f
internal const val FLUID_CURSOR_IDLE_HOLD_MS = 380f
internal const val FLUID_CURSOR_BLINK_PERIOD_MS = 1050f

internal fun evaluateHoldSoftFadeAlpha(idleMs: Float): Float {
    if (idleMs < FLUID_CURSOR_IDLE_HOLD_MS) return 1f
    val cycle = ((idleMs - FLUID_CURSOR_IDLE_HOLD_MS) % FLUID_CURSOR_BLINK_PERIOD_MS) / FLUID_CURSOR_BLINK_PERIOD_MS
    val raw = when {
        cycle < 0.36f -> 1f
        cycle < 0.54f -> 1f - (cycle - 0.36f) / 0.18f
        cycle < 0.72f -> 0f
        cycle < 0.90f -> (cycle - 0.72f) / 0.18f
        else -> 1f
    }
    return raw * raw * (3f - 2f * raw)
}

/**
 * Drop-in replacement for [BasicTextField] featuring VinChord's Silky Fluid Caret:
 * - Continuous exponential horizontal/vertical glide with inertia on typing & rapid backspace.
 * - Hold + Soft Fade breathing blink when idle (solid 100% while moving).
 * - High refresh rate (LTPO 120 Hz) vote while focused.
 */
@Composable
fun FluidCursorBasicTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = TextStyle.Default,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    onTextLayout: (TextLayoutResult) -> Unit = {},
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    cursorBrush: Brush = SolidColor(MaterialTheme.colorScheme.primary),
    decorationBox: @Composable (innerTextField: @Composable () -> Unit) -> Unit = { it() }
) {
    val hostView = LocalView.current
    val density = LocalDensity.current
    val caretWidthPx = with(density) { 2.dp.toPx() }

    var tfvState by remember {
        mutableStateOf(TextFieldValue(text = value, selection = TextRange(value.length)))
    }
    if (tfvState.text != value) {
        val clampedEnd = tfvState.selection.end.coerceIn(0, value.length)
        val nextSel = if (value.length > tfvState.text.length && tfvState.selection.end == tfvState.text.length) {
            TextRange(value.length)
        } else {
            TextRange(clampedEnd)
        }
        tfvState = tfvState.copy(text = value, selection = nextSel)
    }

    var isFocused by remember { mutableStateOf(false) }
    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }

    var targetX by remember { mutableFloatStateOf(0f) }
    var targetTop by remember { mutableFloatStateOf(0f) }
    var targetBottom by remember { mutableFloatStateOf(0f) }
    var hasRect by remember { mutableStateOf(false) }

    var smoothX by remember { mutableFloatStateOf(0f) }
    var smoothTop by remember { mutableFloatStateOf(0f) }
    var smoothBottom by remember { mutableFloatStateOf(0f) }
    var caretAlpha by remember { mutableFloatStateOf(1f) }
    var lastMoveNanos by remember { mutableLongStateOf(0L) }

    fun updateTargetFromLayout(layout: TextLayoutResult?, selectionEnd: Int) {
        if (layout == null) return
        val safeOffset = selectionEnd.coerceIn(0, layout.layoutInput.text.length)
        val rect: Rect = runCatching { layout.getCursorRect(safeOffset) }.getOrNull() ?: return
        val moved = !hasRect || abs(rect.left - targetX) > 0.4f || abs(rect.top - targetTop) > 0.4f
        if (!hasRect) {
            smoothX = rect.left
            smoothTop = rect.top
            smoothBottom = rect.bottom
            hasRect = true
        }
        targetX = rect.left
        targetTop = rect.top
        targetBottom = rect.bottom
        if (moved) {
            lastMoveNanos = System.nanoTime()
        }
    }

    LaunchedEffect(tfvState.text, tfvState.selection, textLayoutResult) {
        updateTargetFromLayout(textLayoutResult, tfvState.selection.end)
    }

    // Vote for LTPO 120 Hz while focused so cursor glide & soft fade stay ultra-smooth.
    DisposableEffect(hostView, isFocused, enabled, readOnly) {
        val active = isFocused && enabled && !readOnly
        if (active) {
            RefreshRateManager.voteInteractiveFrameRate(hostView, true)
        }
        onDispose {
            if (active) {
                RefreshRateManager.voteInteractiveFrameRate(hostView, false)
            }
        }
    }

    // Frame-rate independent Silky glide + Hold & Soft Fade loop
    LaunchedEffect(isFocused, enabled, readOnly) {
        if (!isFocused || !enabled || readOnly) {
            caretAlpha = 0f
            return@LaunchedEffect
        }
        lastMoveNanos = System.nanoTime()
        var prevNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                val dtMs = if (prevNanos == 0L) 16.667f else ((frameNanos - prevNanos) / 1_000_000f).coerceIn(1f, 48f)
                prevNanos = frameNanos

                val factor = 1f - exp(-dtMs / FLUID_CURSOR_TAU_MS)
                smoothX += (targetX - smoothX) * factor
                smoothTop += (targetTop - smoothTop) * factor
                smoothBottom += (targetBottom - smoothBottom) * factor
                if (abs(targetX - smoothX) < 0.08f) smoothX = targetX
                if (abs(targetTop - smoothTop) < 0.08f) smoothTop = targetTop
                if (abs(targetBottom - smoothBottom) < 0.08f) smoothBottom = targetBottom

                val idleMs = ((System.nanoTime() - lastMoveNanos) / 1_000_000f).coerceAtLeast(0f)
                caretAlpha = evaluateHoldSoftFadeAlpha(idleMs)
            }
        }
    }

    BasicTextField(
        value = tfvState,
        onValueChange = { updated ->
            val oldText = tfvState.text
            tfvState = updated
            if (updated.text != oldText) {
                onValueChange(updated.text)
            }
        },
        modifier = modifier
            .onFocusChanged { focusState ->
                isFocused = focusState.isFocused
                if (focusState.isFocused) {
                    lastMoveNanos = System.nanoTime()
                }
            },
        enabled = enabled,
        readOnly = readOnly,
        textStyle = textStyle,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        singleLine = singleLine,
        maxLines = maxLines,
        minLines = minLines,
        visualTransformation = visualTransformation,
        onTextLayout = { layout ->
            textLayoutResult = layout
            updateTargetFromLayout(layout, tfvState.selection.end)
            onTextLayout(layout)
        },
        interactionSource = interactionSource,
        cursorBrush = SolidColor(Color.Transparent),
        decorationBox = { inner ->
            decorationBox {
                Box(
                    modifier = Modifier.drawWithContent {
                        drawContent()
                        if (isFocused && enabled && !readOnly && caretAlpha > 0.01f && tfvState.selection.collapsed) {
                            val drawX = (if (hasRect) smoothX else 0f).coerceIn(caretWidthPx * 0.5f, (size.width - caretWidthPx * 0.5f).coerceAtLeast(caretWidthPx * 0.5f))
                            val topY = if (hasRect && smoothBottom > smoothTop) smoothTop + 1f else size.height * 0.14f
                            val botY = if (hasRect && smoothBottom > smoothTop) smoothBottom - 1f else size.height * 0.86f
                            drawLine(
                                brush = cursorBrush,
                                start = Offset(drawX, topY),
                                end = Offset(drawX, botY),
                                strokeWidth = caretWidthPx,
                                cap = StrokeCap.Round,
                                alpha = caretAlpha
                            )
                        }
                    }
                ) {
                    inner()
                }
            }
        }
    )
}

/**
 * Drop-in Material 3 [OutlinedTextField] replacement powered by [FluidCursorBasicTextField]
 * + [OutlinedTextFieldDefaults.DecorationBox], ensuring every text field in VinChord shares
 * the exact same Silky Fluid Caret, Hold + Soft Fade blink, and 120 Hz frame-rate voting.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FluidCursorOutlinedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = LocalTextStyle.current,
    label: @Composable (() -> Unit)? = null,
    placeholder: @Composable (() -> Unit)? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    prefix: @Composable (() -> Unit)? = null,
    suffix: @Composable (() -> Unit)? = null,
    supportingText: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    shape: Shape = OutlinedTextFieldDefaults.shape,
    colors: TextFieldColors = OutlinedTextFieldDefaults.colors()
) {
    val mergedTextStyle = textStyle.merge(
        TextStyle(
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        )
    )
    val caretColor = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary

    FluidCursorBasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        readOnly = readOnly,
        textStyle = mergedTextStyle,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        singleLine = singleLine,
        maxLines = maxLines,
        minLines = minLines,
        visualTransformation = visualTransformation,
        interactionSource = interactionSource,
        cursorBrush = SolidColor(caretColor),
        decorationBox = { innerTextField ->
            OutlinedTextFieldDefaults.DecorationBox(
                value = value,
                visualTransformation = visualTransformation,
                innerTextField = innerTextField,
                placeholder = placeholder,
                label = label,
                leadingIcon = leadingIcon,
                trailingIcon = trailingIcon,
                prefix = prefix,
                suffix = suffix,
                supportingText = supportingText,
                singleLine = singleLine,
                enabled = enabled,
                isError = isError,
                interactionSource = interactionSource,
                colors = colors,
                contentPadding = if (label == null) {
                    PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                } else {
                    OutlinedTextFieldDefaults.contentPadding()
                },
                container = {
                    OutlinedTextFieldDefaults.Container(
                        enabled = enabled,
                        isError = isError,
                        interactionSource = interactionSource,
                        colors = colors,
                        shape = shape
                    )
                }
            )
        }
    )
}

/**
 * Refined Typewriter lyrics renderer with VinChord's Silky Fluid Caret:
 * - Continuously reveals wrapped text lines along exact pixel coordinates (no character jitter or string reflow).
 * - Syncs to word timestamps when available, or glides smoothly across the line duration on line-synced LRC.
 * - Uses the exact same Silky exponential glide + Hold & Soft Fade breathing during vocal rests + 120 Hz vote.
 */
@Composable
fun FluidTypewriterLyricsText(
    text: String,
    lineStartMs: Long,
    lineEndMs: Long,
    words: List<TimedWordSpan>,
    playbackClock: LyricsPlaybackClock,
    syncOffsetMs: Long,
    fontFamily: FontFamily,
    fontSizeSp: Float,
    lineHeightSp: Float,
    litColor: Color,
    caretColor: Color,
    mutedColor: Color,
    fontWeight: FontWeight,
    textAlign: TextAlign,
    modifier: Modifier = Modifier
) {
    val hostView = LocalView.current
    val density = LocalDensity.current
    val caretWidthPx = with(density) { 2.6.dp.toPx() }

    var textLayout by remember(text, fontSizeSp) { mutableStateOf<TextLayoutResult?>(null) }
    var smoothSweepPx by remember(text, lineStartMs) { mutableFloatStateOf(0f) }
    var caretAlpha by remember(text, lineStartMs) { mutableFloatStateOf(1f) }
    var lastAdvanceNanos by remember(text, lineStartMs) { mutableLongStateOf(System.nanoTime()) }

    DisposableEffect(hostView) {
        RefreshRateManager.voteInteractiveFrameRate(hostView, true)
        onDispose {
            RefreshRateManager.voteInteractiveFrameRate(hostView, false)
        }
    }

    LaunchedEffect(text, lineStartMs, lineEndMs, words, syncOffsetMs) {
        var prevNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                val dtMs = if (prevNanos == 0L) 16.667f else ((frameNanos - prevNanos) / 1_000_000f).coerceIn(1f, 48f)
                prevNanos = frameNanos

                val layout = textLayout ?: return@withFrameNanos
                val lineCount = layout.lineCount.coerceAtLeast(1)
                var totalWidthPx = 0f
                for (i in 0 until lineCount) {
                    totalWidthPx += (layout.getLineRight(i) - layout.getLineLeft(i)).coerceAtLeast(0f)
                }
                if (totalWidthPx <= 0.5f) return@withFrameNanos

                val nowMs = playbackClock.positionMs + syncOffsetMs
                val rawProgress = if (words.isNotEmpty()) {
                    // Word-synced continuous character fraction
                    val firstStart = words.first().startMs
                    val lastEnd = words.last().endMs.coerceAtLeast(firstStart + 200L)
                    when {
                        nowMs <= firstStart -> 0f
                        nowMs >= lastEnd -> 1f
                        else -> {
                            var charFloat = 0f
                            val totalChars = text.length.coerceAtLeast(1).toFloat()
                            var matched = false
                            for (w in words) {
                                if (nowMs < w.startMs) {
                                    charFloat = w.startCharIndex.toFloat()
                                    matched = true
                                    break
                                } else if (nowMs <= w.endMs) {
                                    val wDur = (w.endMs - w.startMs).coerceAtLeast(60L).toFloat()
                                    val wFrac = ((nowMs - w.startMs).toFloat() / wDur).coerceIn(0f, 1f)
                                    val spanChars = (w.endCharIndex - w.startCharIndex).coerceAtLeast(1).toFloat()
                                    charFloat = w.startCharIndex + spanChars * wFrac
                                    matched = true
                                    break
                                } else {
                                    charFloat = w.endCharIndex.toFloat()
                                }
                            }
                            if (!matched) charFloat = totalChars
                            (charFloat / totalChars).coerceIn(0f, 1f)
                        }
                    }
                } else {
                    val dur = (lineEndMs - lineStartMs).coerceAtLeast(320L).toFloat()
                    ((nowMs - lineStartMs).toFloat() / dur).coerceIn(0f, 1f)
                }

                val targetPx = totalWidthPx * rawProgress
                val factor = 1f - exp(-dtMs / FLUID_CURSOR_TAU_MS)
                val prevPx = smoothSweepPx
                smoothSweepPx += (targetPx - smoothSweepPx) * factor
                if (abs(targetPx - smoothSweepPx) < 0.2f) smoothSweepPx = targetPx

                if (abs(smoothSweepPx - prevPx) > 0.15f && rawProgress < 0.995f) {
                    lastAdvanceNanos = System.nanoTime()
                }
                val idleMs = ((System.nanoTime() - lastAdvanceNanos) / 1_000_000f).coerceAtLeast(0f)
                caretAlpha = evaluateHoldSoftFadeAlpha(idleMs)
            }
        }
    }

    Box(modifier = modifier.fillMaxWidth()) {
        // Base dim ghost preview (never shifts layout)
        Text(
            text = text,
            fontFamily = fontFamily,
            color = mutedColor.copy(alpha = 0.24f),
            fontSize = fontSizeSp.sp,
            fontWeight = fontWeight,
            letterSpacing = (-0.5).sp,
            lineHeight = lineHeightSp.sp,
            textAlign = textAlign,
            onTextLayout = { textLayout = it },
            modifier = Modifier.fillMaxWidth()
        )

        // Smoothly clipped lit ink layer + Silky gliding rounded caret
        Text(
            text = text,
            fontFamily = fontFamily,
            color = litColor,
            fontSize = fontSizeSp.sp,
            fontWeight = fontWeight,
            letterSpacing = (-0.5).sp,
            lineHeight = lineHeightSp.sp,
            textAlign = textAlign,
            modifier = Modifier
                .fillMaxWidth()
                .drawWithContent {
                    val layout = textLayout ?: return@drawWithContent
                    val lineCount = layout.lineCount
                    var remaining = smoothSweepPx
                    var caretX = 0f
                    var caretTop = 0f
                    var caretBottom = 0f
                    var placedCaret = false

                    for (i in 0 until lineCount) {
                        val lLeft = layout.getLineLeft(i)
                        val lRight = layout.getLineRight(i)
                        val lTop = layout.getLineTop(i)
                        val lBottom = layout.getLineBottom(i)
                        val lWidth = (lRight - lLeft).coerceAtLeast(0f)

                        if (remaining >= lWidth) {
                            clipRect(left = lLeft - 2f, top = lTop - 2f, right = lRight + 2f, bottom = lBottom + 2f) {
                                this@drawWithContent.drawContent()
                            }
                            remaining -= lWidth
                            caretX = lRight + caretWidthPx * 0.8f
                            caretTop = lTop + (lBottom - lTop) * 0.12f
                            caretBottom = lBottom - (lBottom - lTop) * 0.12f
                            placedCaret = true
                        } else if (remaining > 0f || !placedCaret) {
                            val clipRight = (lLeft + remaining).coerceIn(lLeft, lRight)
                            if (remaining > 0f) {
                                clipRect(left = lLeft - 2f, top = lTop - 2f, right = clipRight, bottom = lBottom + 2f) {
                                    this@drawWithContent.drawContent()
                                }
                            }
                            caretX = clipRight + caretWidthPx * 0.5f
                            caretTop = lTop + (lBottom - lTop) * 0.12f
                            caretBottom = lBottom - (lBottom - lTop) * 0.12f
                            placedCaret = true
                            break
                        }
                    }

                    if (placedCaret && caretAlpha > 0.01f && caretBottom > caretTop) {
                        val clampedX = caretX.coerceIn(caretWidthPx, (size.width - caretWidthPx).coerceAtLeast(caretWidthPx))
                        // Soft subtle glow behind caret
                        drawLine(
                            color = caretColor.copy(alpha = 0.28f * caretAlpha),
                            start = Offset(clampedX, caretTop),
                            end = Offset(clampedX, caretBottom),
                            strokeWidth = caretWidthPx * 2.6f,
                            cap = StrokeCap.Round
                        )
                        drawLine(
                            color = caretColor.copy(alpha = caretAlpha),
                            start = Offset(clampedX, caretTop),
                            end = Offset(clampedX, caretBottom),
                            strokeWidth = caretWidthPx,
                            cap = StrokeCap.Round
                        )
                    }
                }
        )
    }
}

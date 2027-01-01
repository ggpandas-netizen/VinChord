package com.vinchord.player.lyrics

import android.icu.text.BreakIterator
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextLayoutResult
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/**
 * Timestamp-driven, deterministic letter-flow and wave animation engine for VinChord.
 *
 * Implements:
 * - Unicode grapheme cluster segmentation (ICU BreakIterator) with ligature merging & whitespace exclusion
 * - Width-proportional glyph progress mapping with smoothstep S(x) = 3x^2 - 2x^3
 * - Moving wave-centre knots with monotonic velocity & quintic Hermite interpolation
 * - Smooth-motion cubic taper spatial envelope (radius = 1.5 - 0.25 * strength, taper^3)
 * - Standard cos^2(d * pi / 3) spatial envelope
 * - Critically damped timestamp-derived amplitude response (lambda = 1/55 ms^-1, 140ms gap grouping)
 * - Connected-script protection for cursive / complex-shaping scripts
 */
object LyricsLetterWaveEngine {

    const val CRITICALLY_DAMPED_LAMBDA: Double = 1.0 / 55.0
    const val GAP_GROUPING_TOLERANCE_MS: Long = 140L
    const val STANDARD_ATTACK_MS: Float = 80f
    const val STANDARD_RELEASE_MS: Float = 140f
    const val MAX_SCALE_BOOST: Float = 0.035f

    fun smoothstep(x: Float): Float {
        val t = x.coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /**
     * Standard letter-wave spatial envelope:
     * E(d) = cos^2(d * pi / 3) for |d| < 1.5, else 0.
     * Affects at most 3 neighboring glyphs.
     */
    fun standardWaveEnvelope(distance: Float): Float {
        if (abs(distance) >= 1.5f) return 0f
        val c = cos(distance.toDouble() * PI / 3.0)
        return (c * c).toFloat()
    }

    /**
     * Smooth-motion spatial envelope (WaveLyricsTiming):
     * radius = 1.5 - 0.25 * strength
     * taper = 1 - (distance / radius)^2
     * envelope = strength * taper^3
     */
    fun smoothWaveEnvelope(distance: Float, amplitude: Float): Float {
        val strength = amplitude.coerceIn(0f, 1f)
        if (strength <= 0f) return 0f
        val radius = 1.5f - 0.25f * strength
        if (abs(distance) >= radius) return 0f
        val normalized = distance / radius
        val taper = 1f - normalized * normalized
        return (strength * taper * taper * taper).coerceIn(0f, 1f)
    }

    /**
     * Cohesive overlapping multi-letter wave envelope:
     * Leads 2.2 glyphs ahead and trails 3.8 glyphs behind the moving wave centre so that as the
     * next letter rises, previous letters are still riding the crest together as one fluid ribbon.
     */
    fun cohesiveWaveEnvelope(distance: Float, amplitude: Float): Float {
        val strength = amplitude.coerceIn(0f, 1f)
        if (strength <= 0f) return 0f
        val radius = if (distance <= 0f) 3.8f else 2.2f
        if (abs(distance) >= radius) return 0f
        val normalized = distance / radius
        val taper = 1f - normalized * normalized
        return (strength * taper * taper).coerceIn(0f, 1f)
    }

    /**
     * Emphasis buoyancy factor [0, 1] for sustained / longer-sung words (>= 420ms).
     * Smoothly lifts during the hold and relaxes onto the lifted sung plateau after word end.
     */
    fun evaluateSustainedHold(positionMs: Long, wordStartMs: Long, wordEndMs: Long): Float {
        val durMs = (wordEndMs - wordStartMs).coerceAtLeast(1L).toFloat()
        val sustain = ((durMs - 420f) / 650f).coerceIn(0f, 1f)
        if (sustain <= 0.01f) return 0f
        val p = (positionMs - wordStartMs).toFloat() / durMs
        val factor = when {
            p < 0f -> 0f
            p < 1f -> {
                val attack = smoothstep(p / 0.25f)
                val breath = 0.92f + 0.08f * kotlin.math.sin(p.toDouble() * PI).toFloat().coerceAtLeast(0f)
                attack * breath
            }
            else -> {
                val afterMs = (positionMs - wordEndMs).toFloat()
                (1f - smoothstep(afterMs / 420f)).coerceIn(0f, 1f)
            }
        }
        return (sustain * factor).coerceIn(0f, 1f)
    }

    /**
     * Standard attack/release amplitude for grouped vocal runs (80ms attack, 140ms release).
     */
    fun runAttackReleaseAmplitude(positionMs: Long, runStartMs: Long, runEndMs: Long): Float {
        if (runEndMs <= runStartMs) return 0f
        val attack = smoothstep((positionMs - runStartMs).toFloat() / STANDARD_ATTACK_MS)
        val release = 1f - smoothstep((positionMs - runEndMs).toFloat() / STANDARD_RELEASE_MS)
        return (attack * release).coerceIn(0f, 1f)
    }

    /**
     * Evaluates a single glyph's fill [0, 1] within its timed unit using smoothstep.
     */
    fun evaluateGlyphFill(
        unitProgress: Float,
        progressStart: Float,
        progressEnd: Float
    ): Float {
        val span = max(progressEnd - progressStart, 0.0001f)
        val glyphProgress = ((unitProgress - progressStart) / span).coerceIn(0f, 1f)
        return smoothstep(glyphProgress)
    }

    /**
     * Conservative connected-script guard (Part 6):
     * Returns true if [text] contains scripts whose glyphs are contextually joined/ligated
     * (Arabic, Syriac, Mandaic, N'Ko, Mongolian, Devanagari, Bengali, Gurmukhi).
     * For these scripts, independent per-glyph translation/scaling is skipped to avoid
     * tearing shaped glyphs, while progressive highlight & traveling glow remain active.
     */
    fun hasConnectedScript(text: String): Boolean {
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val charCount = Character.charCount(cp)
            val isConnected =
                (cp in 0x0600..0x06FF) || // Arabic
                    (cp in 0x0750..0x077F) || // Arabic Supplement
                    (cp in 0x08A0..0x08FF) || // Arabic Extended-A
                    (cp in 0xFB50..0xFDFF) || // Arabic Presentation Forms-A
                    (cp in 0xFE70..0xFEFF) || // Arabic Presentation Forms-B
                    (cp in 0x0700..0x074F) || // Syriac
                    (cp in 0x0840..0x085F) || // Mandaic
                    (cp in 0x07C0..0x07FF) || // N'Ko
                    (cp in 0x1800..0x18AF) || // Mongolian
                    (cp in 0x0900..0x097F) || // Devanagari
                    (cp in 0xA8E0..0xA8FF) || // Devanagari Extended
                    (cp in 0x0980..0x09FF) || // Bengali
                    (cp in 0x0A00..0x0A7F)    // Gurmukhi
            if (isConnected) return true
            i += charCount
        }
        return false
    }

    /**
     * Segments [text] into Unicode grapheme cluster [IntRange]s using ICU BreakIterator.
     */
    fun segmentGraphemes(text: String): List<IntRange> {
        if (text.isEmpty()) return emptyList()
        val iterator = BreakIterator.getCharacterInstance()
        iterator.setText(text)
        val ranges = ArrayList<IntRange>(text.length)
        var start = iterator.first()
        var end = iterator.next()
        while (end != BreakIterator.DONE) {
            if (end > start) {
                ranges.add(start until end)
            }
            start = end
            end = iterator.next()
        }
        return ranges
    }

    /**
     * Pure-math compiler: builds a deterministic [LetterWaveTimeline] from timed units and
     * pre-measured visible glyph widths. Callable directly in JVM unit tests without Compose UI.
     */
    fun compileTimeline(
        units: List<LetterWaveUnitInput>,
        lineEndMs: Long
    ): LetterWaveTimeline {
        if (units.isEmpty()) {
            return LetterWaveTimeline(
                units = emptyList(),
                visibleGlyphCount = 0,
                knots = emptyList(),
                amplitudeEvents = emptyList(),
                vocalRuns = emptyList()
            )
        }

        // Normalize unit boundaries (handle overlapping/zero-duration/missing-end cases)
        val normalizedUnits = ArrayList<LetterWaveUnit>(units.size)
        var globalGlyphIndex = 0

        for (uIdx in units.indices) {
            val raw = units[uIdx]
            val startMs = raw.startMs
            val nextStart = units.getOrNull(uIdx + 1)?.startMs?.takeIf { it > startMs }
            val safeEnd = when {
                raw.endMs > startMs -> raw.endMs
                nextStart != null -> nextStart
                lineEndMs > startMs -> lineEndMs
                else -> startMs + 320L
            }.coerceAtLeast(startMs + 1L)

            val glyphs = raw.glyphs
            val visibleWidthsSum = glyphs.filter { !it.isWhitespace }.sumOf { max(it.widthPx.toDouble(), 0.0) }.toFloat()
            val safeUnitWidth = max(visibleWidthsSum, 0.0001f)

            val compiledGlyphs = ArrayList<LetterWaveGlyph>(glyphs.size)
            var accumWidth = 0f
            for (g in glyphs) {
                if (g.isWhitespace) {
                    compiledGlyphs.add(
                        LetterWaveGlyph(
                            glyphIndex = -1,
                            charStart = g.charStart,
                            charEnd = g.charEnd,
                            isWhitespace = true,
                            widthPx = 0f,
                            progressStart = 0f,
                            progressEnd = 0f,
                            leftPx = g.leftPx,
                            topPx = g.topPx,
                            rightPx = g.rightPx,
                            bottomPx = g.bottomPx,
                            baselinePx = g.baselinePx,
                            lineIndex = g.lineIndex,
                            clusterText = g.clusterText
                        )
                    )
                } else {
                    val w = max(g.widthPx, 0.0001f)
                    val pStart = (accumWidth / safeUnitWidth).coerceIn(0f, 1f)
                    accumWidth += w
                    val pEnd = (accumWidth / safeUnitWidth).coerceIn(pStart, 1f)
                    compiledGlyphs.add(
                        LetterWaveGlyph(
                            glyphIndex = globalGlyphIndex++,
                            charStart = g.charStart,
                            charEnd = g.charEnd,
                            isWhitespace = false,
                            widthPx = w,
                            progressStart = pStart,
                            progressEnd = pEnd,
                            leftPx = g.leftPx,
                            topPx = g.topPx,
                            rightPx = g.rightPx,
                            bottomPx = g.bottomPx,
                            baselinePx = g.baselinePx,
                            lineIndex = g.lineIndex,
                            clusterText = g.clusterText
                        )
                    )
                }
            }

            normalizedUnits.add(
                LetterWaveUnit(
                    unitIndex = uIdx,
                    startMs = startMs,
                    endMs = safeEnd,
                    glyphs = compiledGlyphs
                )
            )
        }

        if (globalGlyphIndex == 0) {
            return LetterWaveTimeline(
                units = normalizedUnits,
                visibleGlyphCount = 0,
                knots = emptyList(),
                amplitudeEvents = emptyList(),
                vocalRuns = emptyList()
            )
        }

        val knots = buildWaveKnots(normalizedUnits, globalGlyphIndex)
        val amplitudeEvents = buildAmplitudeEvents(normalizedUnits)
        val vocalRuns = buildVocalRuns(normalizedUnits)

        return LetterWaveTimeline(
            units = normalizedUnits,
            visibleGlyphCount = globalGlyphIndex,
            knots = knots,
            amplitudeEvents = amplitudeEvents,
            vocalRuns = vocalRuns
        )
    }

    private fun buildVocalRuns(units: List<LetterWaveUnit>): List<VocalRun> {
        val runs = ArrayList<VocalRun>()
        var runStart = -1L
        var runEnd = -1L
        for (u in units) {
            val hasVisible = u.glyphs.any { !it.isWhitespace }
            if (!hasVisible) continue
            if (runStart < 0L) {
                runStart = u.startMs
                runEnd = u.endMs
            } else if (u.startMs - runEnd <= GAP_GROUPING_TOLERANCE_MS) {
                runEnd = max(runEnd, u.endMs)
            } else {
                runs.add(VocalRun(runStart, runEnd))
                runStart = u.startMs
                runEnd = u.endMs
            }
        }
        if (runStart >= 0L) {
            runs.add(VocalRun(runStart, runEnd))
        }
        return runs
    }

    /**
     * Builds monotonic-velocity quintic Hermite knots for the moving wave centre.
     */
    private fun buildWaveKnots(
        units: List<LetterWaveUnit>,
        visibleGlyphCount: Int
    ): List<WaveKnot> {
        val rawPoints = ArrayList<Pair<Double, Double>>(visibleGlyphCount + 4)

        var firstStartMs: Double? = null
        var lastEndMs = 0.0

        for (u in units) {
            val dur = (u.endMs - u.startMs).coerceAtLeast(1L).toDouble()
            val uStart = u.startMs.toDouble()
            if (firstStartMs == null && u.glyphs.any { !it.isWhitespace }) {
                firstStartMs = uStart
            }
            if (u.glyphs.any { !it.isWhitespace }) {
                lastEndMs = max(lastEndMs, u.endMs.toDouble())
            }
            for (g in u.glyphs) {
                if (g.isWhitespace) continue
                val middleProgress = ((g.progressStart + g.progressEnd) * 0.5f).toDouble()
                val knotTime = uStart + dur * middleProgress
                rawPoints.add(knotTime to g.glyphIndex.toDouble())
            }
        }

        if (rawPoints.isEmpty()) return emptyList()

        val allPoints = ArrayList<Pair<Double, Double>>(rawPoints.size + 2)
        val startT = firstStartMs ?: rawPoints.first().first
        allPoints.add(startT to -0.5)
        allPoints.addAll(rawPoints)
        val endT = max(lastEndMs, rawPoints.last().first)
        allPoints.add(endT to (visibleGlyphCount - 0.5))

        // Sort by time and merge duplicate timestamps into a single destination
        val sorted = allPoints.sortedWith(compareBy<Pair<Double, Double>> { it.first }.thenBy { it.second })
        val merged = ArrayList<Pair<Double, Double>>(sorted.size)
        for (pt in sorted) {
            if (merged.isEmpty()) {
                merged.add(pt)
            } else {
                val prev = merged.last()
                if (abs(pt.first - prev.first) < 1e-4) {
                    // Merge duplicate timestamp into the furthest forward position
                    merged[merged.lastIndex] = prev.first to max(prev.second, pt.second)
                } else if (pt.second >= prev.second) {
                    merged.add(pt)
                } else {
                    // Enforce non-decreasing wave centre even if overlapping words exist
                    merged.add(pt.first to prev.second)
                }
            }
        }

        if (merged.size == 1) {
            return listOf(WaveKnot(merged[0].first, merged[0].second, 0.0))
        }

        // Compute monotonic interior velocities: velocity[i] = max(0, min(before, after))
        val velocities = DoubleArray(merged.size)
        velocities[0] = 0.0
        velocities[merged.lastIndex] = 0.0
        for (i in 1 until merged.lastIndex) {
            val dtBefore = (merged[i].first - merged[i - 1].first).coerceAtLeast(1e-4)
            val dtAfter = (merged[i + 1].first - merged[i].first).coerceAtLeast(1e-4)
            val before = (merged[i].second - merged[i - 1].second) / dtBefore
            val after = (merged[i + 1].second - merged[i].second) / dtAfter
            velocities[i] = max(0.0, min(before, after))
        }

        return merged.mapIndexed { idx, (t, p) ->
            WaveKnot(timeMs = t, position = p, velocity = velocities[idx])
        }
    }

    /**
     * Precomputes critically damped amplitude events so any playback timestamp can be
     * evaluated in O(log N) without frame-to-frame state dependency.
     */
    private fun buildAmplitudeEvents(units: List<LetterWaveUnit>): List<AmplitudeEvent> {
        val rawTargets = ArrayList<Pair<Long, Double>>(units.size * 2)

        for (i in units.indices) {
            val u = units[i]
            val visibleCount = u.glyphs.count { !it.isWhitespace }
            if (visibleCount <= 0) continue

            val durMs = (u.endMs - u.startMs).coerceAtLeast(1L).toFloat()
            val dwell = durMs / visibleCount.toFloat()
            val slow = ((dwell - 40f) / 180f).coerceIn(0f, 1f)
            val target = (0.5f + 0.5f * smoothstep(slow)).toDouble()
            rawTargets.add(u.startMs to target)

            val nextVisibleStart = (i + 1 until units.size)
                .firstOrNull { units[it].glyphs.any { g -> !g.isWhitespace } }
                ?.let { units[it].startMs }

            if (nextVisibleStart == null || nextVisibleStart - u.endMs > GAP_GROUPING_TOLERANCE_MS) {
                rawTargets.add(u.endMs to 0.0)
            }
        }

        if (rawTargets.isEmpty()) return emptyList()

        // Sort & coalesce duplicate timestamps (keep latest target for that timestamp)
        val sorted = rawTargets.sortedBy { it.first }
        val coalesced = ArrayList<Pair<Long, Double>>(sorted.size)
        for (item in sorted) {
            if (coalesced.isNotEmpty() && coalesced.last().first == item.first) {
                coalesced[coalesced.lastIndex] = item
            } else {
                coalesced.add(item)
            }
        }

        // Propagate critically damped state sequentially across events
        val events = ArrayList<AmplitudeEvent>(coalesced.size)
        var currentVal = 0.0
        var currentVel = 0.0
        var prevTime = coalesced[0].first
        var prevTarget = 0.0

        for ((timeMs, newTarget) in coalesced) {
            val dt = (timeMs - prevTime).coerceAtLeast(0L).toDouble()
            if (dt > 0.0) {
                val d = currentVal - prevTarget
                val b = currentVel + CRITICALLY_DAMPED_LAMBDA * d
                val expTerm = exp(-CRITICALLY_DAMPED_LAMBDA * dt)
                currentVal = prevTarget + (d + b * dt) * expTerm
                currentVel = (currentVel - CRITICALLY_DAMPED_LAMBDA * b * dt) * expTerm
            }
            events.add(
                AmplitudeEvent(
                    timeMs = timeMs,
                    targetValue = newTarget,
                    valueAtEvent = currentVal.coerceIn(0.0, 1.0),
                    velocityAtEvent = currentVel
                )
            )
            prevTime = timeMs
            prevTarget = newTarget
        }

        return events
    }

    /**
     * Evaluates the moving wave centre and critically damped amplitude at [positionMs].
     */
    fun evaluateFrame(timeline: LetterWaveTimeline, positionMs: Long): LetterWaveFrame {
        if (timeline.visibleGlyphCount == 0 || timeline.knots.isEmpty()) {
            return LetterWaveFrame()
        }
        val waveCenter = evaluateWaveCenter(timeline.knots, positionMs.toDouble())
        val amplitude = evaluateAmplitude(timeline.amplitudeEvents, positionMs)
        return LetterWaveFrame(
            waveCenter = waveCenter,
            amplitude = amplitude
        )
    }

    fun evaluateWaveCenter(knots: List<WaveKnot>, timeMs: Double): Float {
        if (knots.isEmpty()) return -1f
        if (timeMs <= knots.first().timeMs) return knots.first().position.toFloat()
        if (timeMs >= knots.last().timeMs) return knots.last().position.toFloat()

        // Binary search last knot with timeMs <= query
        var lo = 0
        var hi = knots.lastIndex - 1
        var idx = 0
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (knots[mid].timeMs <= timeMs) {
                idx = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }

        val k0 = knots[idx]
        val k1 = knots[idx + 1]
        val duration = k1.timeMs - k0.timeMs
        if (duration <= 1e-6) return k1.position.toFloat()

        val u = ((timeMs - k0.timeMs) / duration).coerceIn(0.0, 1.0)
        val d = k1.position - k0.position
        val v0 = k0.velocity * duration
        val v1 = k1.velocity * duration
        val a = 10.0 * d - 6.0 * v0 - 4.0 * v1
        val b = -15.0 * d + 8.0 * v0 + 7.0 * v1
        val c = 6.0 * d - 3.0 * v0 - 3.0 * v1
        val offset = v0 * u + u * u * u * (a + u * (b + u * c))
        val pos = k0.position + offset
        return pos.coerceIn(min(k0.position, k1.position), max(k0.position, k1.position)).toFloat()
    }

    fun evaluateAmplitude(events: List<AmplitudeEvent>, positionMs: Long): Float {
        if (events.isEmpty()) return 0f
        if (positionMs < events.first().timeMs) return 0f

        var lo = 0
        var hi = events.lastIndex
        var idx = 0
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (events[mid].timeMs <= positionMs) {
                idx = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }

        val ev = events[idx]
        val dt = (positionMs - ev.timeMs).coerceAtLeast(0L).toDouble()
        val d = ev.valueAtEvent - ev.targetValue
        val b = ev.velocityAtEvent + CRITICALLY_DAMPED_LAMBDA * d
        val value = ev.targetValue + (d + b * dt) * exp(-CRITICALLY_DAMPED_LAMBDA * dt)
        return value.toFloat().coerceIn(0f, 1f)
    }

    /**
     * Compose TextLayoutResult adapter:
     * Segments each [TimedWordSpan] into Unicode graphemes via ICU BreakIterator,
     * reads actual rendered glyph bounding boxes + baselines from [layoutResult],
     * merges ligatures/clusters sharing identical bounding boxes, excludes whitespace,
     * and compiles the deterministic [LetterWaveTimeline].
     */
    fun buildFromTextLayout(
        text: String,
        words: List<TimedWordSpan>,
        lineEndMs: Long,
        layoutResult: TextLayoutResult
    ): LetterWaveLayoutData {
        val isConnectedScript = hasConnectedScript(text)
        if (words.isEmpty() || text.isEmpty()) {
            return LetterWaveLayoutData(
                timeline = LetterWaveTimeline(emptyList(), 0, emptyList(), emptyList(), emptyList()),
                isConnectedScript = isConnectedScript,
                lineBounds = emptyList()
            )
        }

        val lineCount = layoutResult.lineCount
        val lineBounds = ArrayList<LineBox>(lineCount)
        for (l in 0 until lineCount) {
            lineBounds.add(
                LineBox(
                    lineIndex = l,
                    left = layoutResult.getLineLeft(l),
                    top = layoutResult.getLineTop(l),
                    right = layoutResult.getLineRight(l),
                    bottom = layoutResult.getLineBottom(l),
                    baseline = layoutResult.getLineBaseline(l)
                )
            )
        }

        val unitInputs = ArrayList<LetterWaveUnitInput>(words.size)

        for (span in words) {
            val safeStart = span.startCharIndex.coerceIn(0, text.length)
            val safeEnd = span.endCharIndex.coerceIn(safeStart, text.length)
            if (safeEnd <= safeStart) continue

            val wordText = text.substring(safeStart, safeEnd)
            val graphemes = segmentGraphemes(wordText)
            val measuredGlyphs = ArrayList<GlyphInput>(graphemes.size)

            for (gRange in graphemes) {
                val absStart = safeStart + gRange.first
                val absEnd = safeStart + gRange.last + 1
                val cluster = text.substring(absStart, absEnd)
                val isWs = cluster.all { it.isWhitespace() || Character.isISOControl(it) }

                if (isWs) {
                    measuredGlyphs.add(
                        GlyphInput(
                            charStart = absStart,
                            charEnd = absEnd,
                            isWhitespace = true,
                            widthPx = 0f,
                            leftPx = 0f,
                            topPx = 0f,
                            rightPx = 0f,
                            bottomPx = 0f,
                            baselinePx = 0f,
                            lineIndex = 0
                        )
                    )
                    continue
                }

                // Compute union bounding box across all code units in this grapheme cluster
                var minLeft = Float.POSITIVE_INFINITY
                var minTop = Float.POSITIVE_INFINITY
                var maxRight = Float.NEGATIVE_INFINITY
                var maxBottom = Float.NEGATIVE_INFINITY
                var lineIdx = 0

                for (cIdx in absStart until absEnd) {
                    if (cIdx < layoutResult.layoutInput.text.length) {
                        val box = layoutResult.getBoundingBox(cIdx)
                        if (box.width > 0f || box.height > 0f) {
                            minLeft = min(minLeft, box.left)
                            minTop = min(minTop, box.top)
                            maxRight = max(maxRight, box.right)
                            maxBottom = max(maxBottom, box.bottom)
                        }
                        lineIdx = layoutResult.getLineForOffset(cIdx)
                    }
                }

                if (!minLeft.isFinite() || maxRight <= minLeft) {
                    val fallbackBox = runCatching {
                        layoutResult.getBoundingBox(absStart.coerceAtMost(layoutResult.layoutInput.text.length - 1))
                    }.getOrNull()
                    if (fallbackBox != null && fallbackBox.width > 0f) {
                        minLeft = fallbackBox.left
                        minTop = fallbackBox.top
                        maxRight = fallbackBox.right
                        maxBottom = fallbackBox.bottom
                    } else {
                        minLeft = 0f
                        minTop = 0f
                        maxRight = 0f
                        maxBottom = 0f
                    }
                }

                val safeLineIdx = lineIdx.coerceIn(0, (lineCount - 1).coerceAtLeast(0))
                val baseline = if (safeLineIdx in lineBounds.indices) lineBounds[safeLineIdx].baseline else maxBottom
                val lineTop = if (safeLineIdx in lineBounds.indices) lineBounds[safeLineIdx].top else minTop
                val lineBottom = if (safeLineIdx in lineBounds.indices) lineBounds[safeLineIdx].bottom else maxBottom

                // Merge adjacent clusters sharing the same rendered glyph geometry / ligature
                val prev = measuredGlyphs.lastOrNull()
                val sharesLigatureBox = prev != null &&
                    !prev.isWhitespace &&
                    prev.lineIndex == safeLineIdx &&
                    abs(prev.leftPx - minLeft) < 0.75f &&
                    abs(prev.rightPx - maxRight) < 0.75f &&
                    maxRight > minLeft

                if (sharesLigatureBox && prev != null) {
                    measuredGlyphs[measuredGlyphs.lastIndex] = prev.copy(
                        charEnd = absEnd,
                        clusterText = text.substring(prev.charStart, absEnd),
                        leftPx = min(prev.leftPx, minLeft),
                        rightPx = max(prev.rightPx, maxRight),
                        widthPx = max(prev.rightPx, maxRight) - min(prev.leftPx, minLeft)
                    )
                } else {
                    measuredGlyphs.add(
                        GlyphInput(
                            charStart = absStart,
                            charEnd = absEnd,
                            isWhitespace = false,
                            widthPx = (maxRight - minLeft).coerceAtLeast(0f),
                            leftPx = minLeft,
                            topPx = lineTop,
                            rightPx = maxRight,
                            bottomPx = lineBottom,
                            baselinePx = baseline,
                            lineIndex = safeLineIdx,
                            clusterText = cluster
                        )
                    )
                }
            }

            unitInputs.add(
                LetterWaveUnitInput(
                    startMs = span.startMs,
                    endMs = span.endMs,
                    glyphs = measuredGlyphs
                )
            )
        }

        val timeline = compileTimeline(unitInputs, lineEndMs)
        return LetterWaveLayoutData(
            timeline = timeline,
            isConnectedScript = isConnectedScript,
            lineBounds = lineBounds
        )
    }

    /**
     * Zero-allocation per-visual-row sweep solver for 120Hz Canvas rendering.
     * Strictly isolates wrapped visual rows so Row 2 stays completely untouched until
     * playback reaches Row 2's first word timestamp (eliminating premature Row 2 glow/bleed).
     */
    fun fillRowSweepStates(
        timeline: LetterWaveTimeline,
        lineBounds: List<LineBox>,
        positionMsExact: Double,
        featherPx: Float,
        outStarted: BooleanArray,
        outCompleted: BooleanArray,
        outSweepX: FloatArray
    ) {
        val lineCount = lineBounds.size.coerceAtLeast(1)
        val rowFirstStart = LongArray(lineCount) { Long.MAX_VALUE }
        val rowLastEnd = LongArray(lineCount) { Long.MIN_VALUE }

        for (u in timeline.units) {
            for (g in u.glyphs) {
                if (g.isWhitespace || g.rightPx <= g.leftPx) continue
                val r = g.lineIndex.coerceIn(0, lineCount - 1)
                if (u.startMs < rowFirstStart[r]) rowFirstStart[r] = u.startMs
                if (u.endMs > rowLastEnd[r]) rowLastEnd[r] = u.endMs
            }
        }

        for (r in 0 until lineCount) {
            val lb = lineBounds.getOrNull(r)
            val left = lb?.left ?: 0f
            val right = lb?.right ?: 0f
            val firstStart = rowFirstStart[r]
            val lastEnd = rowLastEnd[r]
            if (firstStart == Long.MAX_VALUE || positionMsExact < firstStart.toDouble()) {
                outStarted[r] = false
                outCompleted[r] = false
                outSweepX[r] = left - featherPx * 2.5f
            } else if (lastEnd != Long.MIN_VALUE && positionMsExact >= lastEnd.toDouble()) {
                outStarted[r] = true
                outCompleted[r] = true
                outSweepX[r] = right + featherPx * 2.5f
            } else {
                outStarted[r] = true
                outCompleted[r] = false
                outSweepX[r] = left - featherPx
            }
        }

        for (u in timeline.units) {
            val uDur = (u.endMs - u.startMs).coerceAtLeast(1L).toDouble()
            // Apple-style subtle 6% lead-in for natural vocal anticipation
            val leadMs = (uDur * 0.06).coerceAtMost(28.0)
            val leadStart = u.startMs.toDouble() - leadMs
            val uProg = ((positionMsExact - leadStart) / (uDur + leadMs))
                .toFloat().coerceIn(0f, 1f)
            // Snappy vocal-onset curve (immediate linear attack + gentle ease-out) so fast syllables stay locked
            val smoothU = (uProg * (1.28f - 0.28f * uProg)).coerceIn(0f, 1f)

            var idx = 0
            val glyphs = u.glyphs
            while (idx < glyphs.size) {
                val g = glyphs[idx]
                if (g.isWhitespace || g.rightPx <= g.leftPx) {
                    idx++
                    continue
                }
                val r = g.lineIndex.coerceIn(0, lineCount - 1)
                var minL = g.leftPx
                var maxR = g.rightPx
                var j = idx + 1
                while (j < glyphs.size) {
                    val gj = glyphs[j]
                    if (!gj.isWhitespace && gj.rightPx > gj.leftPx && gj.lineIndex == r) {
                        if (gj.leftPx < minL) minL = gj.leftPx
                        if (gj.rightPx > maxR) maxR = gj.rightPx
                        j++
                    } else if (gj.isWhitespace) {
                        j++
                    } else {
                        break
                    }
                }
                if (outStarted[r] && !outCompleted[r]) {
                    val targetX = when {
                        positionMsExact >= u.endMs.toDouble() -> maxR + featherPx * 0.5f
                        positionMsExact > leadStart -> minL + (maxR - minL) * smoothU
                        else -> minL - featherPx * 2.0f
                    }
                    if (targetX > outSweepX[r]) {
                        outSweepX[r] = targetX
                    }
                }
                idx = j
            }
        }
    }

    /** Convenience allocation wrapper for unit tests and inspection. */
    fun computeRowSweepStates(
        timeline: LetterWaveTimeline,
        lineBounds: List<LineBox>,
        positionMs: Long,
        featherPx: Float
    ): List<RowSweepState> {
        val count = lineBounds.size.coerceAtLeast(1)
        val started = BooleanArray(count)
        val completed = BooleanArray(count)
        val sweepX = FloatArray(count)
        fillRowSweepStates(timeline, lineBounds, positionMs.toDouble(), featherPx, started, completed, sweepX)
        return List(count) { r ->
            RowSweepState(started = started[r], completed = completed[r], sweepX = sweepX[r])
        }
    }

    /**
     * Evaluates top-to-bottom downward waterfall glowing fill progress [0f..1f] for a specific
     * wrapped visual row in a regular line-synced (.lrc) lyric line.
     */
    fun evaluateWaterfallRowFill(
        positionMsExact: Double,
        lineStartMs: Long,
        lineEndMs: Long,
        rowIndex: Int,
        rowCount: Int
    ): Float {
        if (rowCount <= 0 || positionMsExact <= lineStartMs.toDouble()) return 0f
        val rawDur = (lineEndMs - lineStartMs).coerceAtLeast(450L)
        // Cap visual waterfall travel to 2200ms so long chorus lines finish illuminating smoothly
        val fillDur = rawDur.coerceIn(450L, 2200L).toDouble()
        val lineProg = ((positionMsExact - lineStartMs.toDouble()) / fillDur).toFloat().coerceIn(0f, 1f)
        val rowStart = rowIndex.toFloat() / rowCount.toFloat()
        val rowEnd = (rowIndex + 1).toFloat() / rowCount.toFloat()
        val span = (rowEnd - rowStart).coerceAtLeast(0.001f)
        return smoothstep(((lineProg - rowStart) / span).coerceIn(0f, 1f))
    }

    /** Threshold (ms) distinguishing normal cohesive whole-word lift from held-note melisma ripple. */
    const val MELISMA_THRESHOLD_MS: Long = 950L
    const val MELISMA_MID_LINE_MIN_MS: Long = 1_100L
    const val MELISMA_LINE_END_MIN_MS: Long = 1_450L
    const val MELISMA_MID_LINE_MIN_MS_PER_CHAR: Float = 190f
    const val MELISMA_LINE_END_MIN_MS_PER_CHAR: Float = 240f

    /** Returns true when a timed word/syllable is sustained long enough for Apple Sing melisma ripple. */
    fun isMelismaWord(startMs: Long, endMs: Long): Boolean = (endMs - startMs) >= MELISMA_THRESHOLD_MS

    /**
     * Computes a continuous, selective held-note emphasis intensity in `[0f..1f]`.
     * Prevents ordinary multisyllabic words (low ms/char) and breath-padded line endings from
     * triggering the same dramatic melisma animation as a genuinely sustained vocal hold.
     */
    fun evaluateMelismaIntensity(
        startMs: Long,
        endMs: Long,
        visibleCharCount: Int,
        isLineEnding: Boolean = false
    ): Float {
        val durMs = (endMs - startMs).coerceAtLeast(0L)
        val chars = visibleCharCount.coerceAtLeast(1)
        val minDur = if (isLineEnding) MELISMA_LINE_END_MIN_MS else MELISMA_MID_LINE_MIN_MS
        val minMsPerChar = if (isLineEnding) MELISMA_LINE_END_MIN_MS_PER_CHAR else MELISMA_MID_LINE_MIN_MS_PER_CHAR
        val msPerChar = durMs.toFloat() / chars.toFloat()
        if (durMs < minDur || msPerChar < minMsPerChar) return 0f

        val durFactor = smoothstep(((durMs - minDur).toFloat() / 900f).coerceIn(0f, 1f))
        val dwellFactor = smoothstep(((msPerChar - minMsPerChar) / 180f).coerceIn(0f, 1f))
        return (0.28f + 0.72f * (durFactor * 0.6f + dwellFactor * 0.4f)).coerceIn(0f, 1f)
    }

    /**
     * Computes an exact, per-word isolated horizontal sweep edge `X` so each word fills strictly
     * inside `[wordLeftPx, wordRightPx]` with a centered soft feather and zero bleed into adjacent
     * unsung words. Uses linear timestamp progress so short and held words stay locked to vocals.
     */
    fun evaluateWordSweepX(
        positionMsExact: Double,
        wordStartMs: Long,
        wordEndMs: Long,
        wordLeftPx: Float,
        wordRightPx: Float,
        featherPx: Float
    ): Float {
        if (positionMsExact <= wordStartMs.toDouble()) return wordLeftPx - featherPx
        if (positionMsExact >= wordEndMs.toDouble()) return wordRightPx + featherPx
        val dur = (wordEndMs - wordStartMs).coerceAtLeast(1L).toDouble()
        val p = ((positionMsExact - wordStartMs.toDouble()) / dur).toFloat().coerceIn(0f, 1f)
        val span = (wordRightPx - wordLeftPx).coerceAtLeast(1f)
        return (wordLeftPx - featherPx) + (span + 2f * featherPx) * p
    }

    /**
     * Evaluates Apple Music Sing cohesive whole-word motion for normal-duration words.
     * Writes `[liftPx, scale, glowAlpha]` into [outResult] (size >= 3) with zero per-frame allocations.
     */
    fun evaluateNormalWordMotion(
        positionMsExact: Double,
        wordStartMs: Long,
        wordEndMs: Long,
        fontSizePx: Float,
        outResult: FloatArray
    ) {
        if (positionMsExact < wordStartMs.toDouble()) {
            outResult[0] = 0f
            outResult[1] = 1f
            outResult[2] = 0f
            return
        }
        val dur = (wordEndMs - wordStartMs).coerceAtLeast(240L).toDouble()
        val age = ((positionMsExact - wordStartMs.toDouble()) / dur).toFloat()
        val liftFactor = smoothstep((age * 1.5f).coerceIn(0f, 1f))
        val pulse = if (age < 1f) kotlin.math.sin(PI * smoothstep(age.coerceIn(0f, 1f)).toDouble()).toFloat().coerceAtLeast(0f) else 0f
        outResult[0] = fontSizePx * 0.055f * liftFactor
        outResult[1] = 1f + 0.012f * pulse
        outResult[2] = 0.24f * pulse
    }

    /**
     * Evaluates proportional held-note melisma per-letter motion.
     * Settles flush with lifted normal words (0.055 * fontSize) and scales crest/spread/glow
     * smoothly by [intensity] (`0f..1f`) so emphasis matches how strongly the note is actually held.
     * Writes `[liftPx, scale, spreadXPx, glowAlpha]` into [outResult] (size >= 4) with zero allocations.
     */
    fun evaluateMelismaGlyphMotion(
        positionMsExact: Double,
        wordStartMs: Long,
        wordEndMs: Long,
        glyphStartFrac: Float,
        glyphIndexInWord: Int,
        wordGlyphCount: Int,
        fontSizePx: Float,
        outResult: FloatArray,
        intensity: Float = 1f
    ) {
        if (positionMsExact < wordStartMs.toDouble() || wordGlyphCount <= 0) {
            outResult[0] = 0f
            outResult[1] = 1f
            outResult[2] = 0f
            outResult[3] = 0f
            return
        }
        val k = intensity.coerceIn(0f, 1f)
        val dur = (wordEndMs - wordStartMs).coerceAtLeast(1L).toDouble()
        val gStart = wordStartMs.toDouble() + glyphStartFrac.coerceIn(0f, 1f).toDouble() * dur * 0.68
        val crestDur = (dur * 0.62).coerceIn(520.0, 960.0)
        val age = ((positionMsExact - gStart) / crestDur).toFloat()
        if (age <= 0f) {
            outResult[0] = 0f
            outResult[1] = 1f
            outResult[2] = 0f
            outResult[3] = 0f
            return
        }
        val crest = if (age < 1f) kotlin.math.sin(PI * smoothstep(age.coerceIn(0f, 1f)).toDouble()).toFloat().coerceAtLeast(0f) else 0f
        val settle = smoothstep((age * 1.8f).coerceIn(0f, 1f))
        val mid = (wordGlyphCount - 1) * 0.5f
        outResult[0] = fontSizePx * (0.055f * settle + 0.026f * k * crest)
        outResult[1] = 1f + 0.032f * k * crest
        outResult[2] = (glyphIndexInWord - mid) * (fontSizePx * 0.015f * k) * crest
        outResult[3] = (0.52f * k * crest + 0.16f * k * settle).coerceIn(0f, 1f)
    }

    /**
     * Evaluates Apple Music 3-dot instrumental interlude sequential fill [0f..1f] for dot 0, 1, or 2.
     */
    fun evaluateInterludeDotFill(progress: Float, dotIndex: Int): Float {
        val p = progress.coerceIn(0f, 1f)
        return smoothstep((3f * p - dotIndex.toFloat()).coerceIn(0f, 1f))
    }
}


@Immutable
data class GlyphInput(
    val charStart: Int,
    val charEnd: Int,
    val isWhitespace: Boolean,
    val widthPx: Float,
    val leftPx: Float = 0f,
    val topPx: Float = 0f,
    val rightPx: Float = 0f,
    val bottomPx: Float = 0f,
    val baselinePx: Float = 0f,
    val lineIndex: Int = 0,
    val clusterText: String = ""
)

@Immutable
data class LetterWaveUnitInput(
    val startMs: Long,
    val endMs: Long,
    val glyphs: List<GlyphInput>
)

@Immutable
data class LetterWaveGlyph(
    val glyphIndex: Int,
    val charStart: Int,
    val charEnd: Int,
    val isWhitespace: Boolean,
    val widthPx: Float,
    val progressStart: Float,
    val progressEnd: Float,
    val leftPx: Float,
    val topPx: Float,
    val rightPx: Float,
    val bottomPx: Float,
    val baselinePx: Float,
    val lineIndex: Int,
    val clusterText: String = ""
) {
    val centerXPx: Float get() = (leftPx + rightPx) * 0.5f
}

@Immutable
data class LetterWaveUnit(
    val unitIndex: Int,
    val startMs: Long,
    val endMs: Long,
    val glyphs: List<LetterWaveGlyph>
)

@Immutable
data class VocalRun(
    val startMs: Long,
    val endMs: Long
)

@Immutable
data class WaveKnot(
    val timeMs: Double,
    val position: Double,
    val velocity: Double
)

@Immutable
data class AmplitudeEvent(
    val timeMs: Long,
    val targetValue: Double,
    val valueAtEvent: Double,
    val velocityAtEvent: Double
)

@Immutable
data class LetterWaveTimeline(
    val units: List<LetterWaveUnit>,
    val visibleGlyphCount: Int,
    val knots: List<WaveKnot>,
    val amplitudeEvents: List<AmplitudeEvent>,
    val vocalRuns: List<VocalRun>
)

@Immutable
data class LetterWaveFrame(
    val waveCenter: Float = -1f,
    val amplitude: Float = 0f
)

@Immutable
data class LineBox(
    val lineIndex: Int,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val baseline: Float
)

@Immutable
data class LetterWaveLayoutData(
    val timeline: LetterWaveTimeline,
    val isConnectedScript: Boolean,
    val lineBounds: List<LineBox>
)

@Immutable
data class RowSweepState(
    val started: Boolean,
    val completed: Boolean,
    val sweepX: Float
)

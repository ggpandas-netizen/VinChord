package com.vinchord.player.lyrics

import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory

enum class LyricsSyncType {
    WORD_SYNCED,
    LINE_SYNCED,
    PLAIN,
    NONE
}

data class LyricWord(
    val timeMs: Long,
    val endTimeMs: Long = -1L,
    val text: String
)

enum class LyricAgentRole {
    PRIMARY,
    SECONDARY,
    GROUP_CHORUS,
    BACKING_VOCAL
}

data class LyricLine(
    val timeMs: Long,
    val endTimeMs: Long = -1L,
    val text: String,
    val words: List<LyricWord> = emptyList(),
    val agentId: String? = null,
    val agentRole: LyricAgentRole = LyricAgentRole.PRIMARY,
    val isBackgroundVocal: Boolean = false
)

data class ParsedLyrics(
    val syncType: LyricsSyncType,
    val lines: List<LyricLine>,
    val source: String = "",
    val attribution: String = "",
    val syncOffsetMs: Long = 0L,
    val sourceType: LyricsSourceType = LyricsSourceType.NONE,
    val providerId: String = "",
    val matchConfidence: Int = 0
)

/**
 * Multi-format lyrics parser supporting:
 * - Standard line-synced LRC (`[mm:ss.xx]`)
 * - Enhanced word-synced LRC (`<mm:ss.xx>word`)
 * - Secure, namespace-aware TTML XML (W3C TTML1 / Apple Music & AMLL subset: `<div>`, `<p>`,
 *   nested timed `<span>` word/syllable elements, `<br/>`, timing inheritance, XML entities)
 * - Plain unsynced lyrics (never fabricates word timestamps)
 */
object LrcParser {
    private const val MAX_TTML_CHARS = 1_500_000
    private const val MAX_TTML_LINES = 2_000
    private const val MAX_TTML_DEPTH = 32

    private val lineTimestampRegex = Regex("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?]")
    private val wordTimestampRegex = Regex("<(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?>([^<]+)")

    fun parse(
        syncedContent: String?,
        plainLyrics: String?,
        source: String = "",
        attribution: String = "",
        syncOffsetMs: Long = 0L,
        sourceType: LyricsSourceType = LyricsSourceType.NONE,
        providerId: String = "",
        matchConfidence: Int = 0
    ): ParsedLyrics {
        val raw = syncedContent.orEmpty().trim()
        if (raw.isNotBlank()) {
            // Detect TTML XML (from lrc.red / AMLL / local sidecar)
            if (raw.contains("<tt", ignoreCase = true) || raw.contains("<p ", ignoreCase = true) || raw.contains("<p>", ignoreCase = true)) {
                val ttml = parseTtmlSecureXml(raw, source, attribution, syncOffsetMs)
                if (ttml.lines.isNotEmpty()) {
                    return ttml.copy(
                        sourceType = sourceType,
                        providerId = providerId,
                        matchConfidence = matchConfidence
                    )
                }
            }

            // Standard LRC & Enhanced Word-Synced LRC
            val parsedLines = mutableListOf<LyricLine>()
            var hasWordTimestamps = false

            for (rawLine in raw.lines()) {
                val matches = lineTimestampRegex.findAll(rawLine).toList()
                if (matches.isEmpty()) continue
                val content = rawLine.substring(matches.last().range.last + 1).trim()
                val wordMatches = wordTimestampRegex.findAll(content).toList()
                val words = if (wordMatches.isNotEmpty()) {
                    hasWordTimestamps = true
                    wordMatches.map { wm ->
                        LyricWord(
                            timeMs = parseTimestampMs(wm.groupValues[1], wm.groupValues[2], wm.groupValues[3]),
                            text = wm.groupValues[4]
                        )
                    }
                } else {
                    emptyList()
                }
                val cleanText = if (words.isNotEmpty()) {
                    words.joinToString("") { it.text }.trim()
                } else {
                    content
                }

                for (m in matches) {
                    val timeMs = parseTimestampMs(m.groupValues[1], m.groupValues[2], m.groupValues[3])
                    parsedLines.add(LyricLine(timeMs = timeMs, text = cleanText, words = words))
                }
            }

            if (parsedLines.isNotEmpty()) {
                val sorted = parsedLines.sortedBy { it.timeMs }
                return ParsedLyrics(
                    syncType = if (hasWordTimestamps) LyricsSyncType.WORD_SYNCED else LyricsSyncType.LINE_SYNCED,
                    lines = sorted,
                    source = source,
                    attribution = attribution,
                    syncOffsetMs = syncOffsetMs,
                    sourceType = sourceType,
                    providerId = providerId,
                    matchConfidence = matchConfidence
                )
            }
        }

        val rawPlain = plainLyrics.orEmpty().trim()
        if (rawPlain.isNotBlank()) {
            val plainLines = rawPlain.lines().map { LyricLine(timeMs = -1L, text = it.trim()) }
            return ParsedLyrics(
                syncType = LyricsSyncType.PLAIN,
                lines = plainLines,
                source = source,
                attribution = attribution,
                syncOffsetMs = 0L,
                sourceType = sourceType,
                providerId = providerId,
                matchConfidence = matchConfidence
            )
        }

        return ParsedLyrics(syncType = LyricsSyncType.NONE, lines = emptyList(), source = source)
    }

    /**
     * Secure, namespace-aware XML TTML parser (P3.3):
     * - Disables external DTDs, external entities, and XInclude (XXE/billion-laughs safe).
     * - Enforces bounded input size and line/depth limits.
     * - Handles nested `<span>` word/syllable timings, `<br/>` line breaks, timing inheritance,
     *   and XML entity decoding.
     */
    internal fun parseTtmlSecureXml(
        xml: String,
        source: String,
        attribution: String,
        syncOffsetMs: Long
    ): ParsedLyrics {
        val trimmed = xml.trim().removePrefix("\uFEFF")
        if (trimmed.isBlank() || trimmed.length > MAX_TTML_CHARS) {
            return ParsedLyrics(LyricsSyncType.NONE, emptyList(), source, attribution)
        }
        // Reject DOCTYPE / ENTITY declarations up front for strict XXE protection across all XML parsers
        if (trimmed.contains("<!DOCTYPE", ignoreCase = true) || trimmed.contains("<!ENTITY", ignoreCase = true)) {
            return ParsedLyrics(LyricsSyncType.NONE, emptyList(), source, attribution)
        }

        val doc = runCatching {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                runCatching { isExpandEntityReferences = false }
                runCatching { isXIncludeAware = false }
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
                runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
            }
            val builder = factory.newDocumentBuilder()
            // Wrap bare <p> fragments in a synthetic <tt> root if a provider omits the envelope
            val xmlToParse = if (trimmed.startsWith("<tt", ignoreCase = true) || trimmed.startsWith("<?xml", ignoreCase = true)) {
                trimmed
            } else {
                "<tt>$trimmed</tt>"
            }
            builder.parse(InputSource(StringReader(xmlToParse)))
        }.getOrNull() ?: return ParsedLyrics(LyricsSyncType.NONE, emptyList(), source, attribution)

        val lines = mutableListOf<LyricLine>()
        var hasWords = false

        // Pre-scan <head><metadata> for Apple Music / W3C TTML <ttm:agent xml:id="..." type="person|group">
        val agentTypes = linkedMapOf<String, String>()
        val personOrder = mutableListOf<String>()
        fun scanAgents(node: Node, depth: Int) {
            if (depth > MAX_TTML_DEPTH) return
            if (node.nodeType == Node.ELEMENT_NODE) {
                val el = node as Element
                val local = (el.localName ?: el.tagName).substringAfter(':').lowercase()
                if (local == "agent") {
                    val rawId = el.getAttributeNS("http://www.w3.org/XML/1998/namespace", "id")
                        .ifBlank { el.getAttribute("xml:id") }
                        .ifBlank { el.getAttribute("id") }
                        .trim()
                        .lowercase()
                    val rawType = el.getAttribute("type").trim().lowercase()
                    if (rawId.isNotBlank()) {
                        agentTypes[rawId] = rawType
                        if (rawType != "group" && rawId !in personOrder) {
                            personOrder.add(rawId)
                        }
                    }
                }
            }
            val children = node.childNodes
            for (i in 0 until children.length) scanAgents(children.item(i), depth + 1)
        }
        scanAgents(doc.documentElement, 0)

        fun readAgentAttr(el: Element): String? {
            val raw = el.getAttributeNS("http://www.w3.org/ns/ttml#metadata", "agent")
                .ifBlank { el.getAttribute("ttm:agent") }
                .ifBlank { el.getAttribute("agent") }
                .trim()
            return raw.ifBlank { null }
        }

        fun resolveAgentRole(agentId: String?): LyricAgentRole {
            if (agentId.isNullOrBlank()) return LyricAgentRole.PRIMARY
            val norm = agentId.trim().lowercase()
            val declaredType = agentTypes[norm]
            if (declaredType == "group" ||
                norm == "v1000" ||
                norm.contains("chorus") ||
                norm.contains("group") ||
                norm == "all" ||
                norm == "both"
            ) {
                return LyricAgentRole.GROUP_CHORUS
            }
            if (norm == "v2" || norm == "v4" || norm == "b" || norm == "duet") {
                return LyricAgentRole.SECONDARY
            }
            val personIdx = personOrder.indexOf(norm)
            if (personIdx >= 0 && personOrder.size >= 2 && personIdx % 2 == 1) {
                return LyricAgentRole.SECONDARY
            }
            return LyricAgentRole.PRIMARY
        }

        fun walk(node: Node, inheritedOffsetMs: Long, inheritedAgent: String?, depth: Int) {
            if (depth > MAX_TTML_DEPTH || lines.size >= MAX_TTML_LINES) return
            if (node.nodeType != Node.ELEMENT_NODE) {
                val children = node.childNodes
                for (i in 0 until children.length) walk(children.item(i), inheritedOffsetMs, inheritedAgent, depth + 1)
                return
            }

            val el = node as Element
            val local = (el.localName ?: el.tagName).substringAfter(':').lowercase()

            when (local) {
                "p" -> {
                    val pAgent = readAgentAttr(el) ?: inheritedAgent
                    val pAgentRole = resolveAgentRole(pAgent)
                    val pRoleAttr = el.getAttribute("role").ifBlank {
                        el.getAttributeNS("http://www.w3.org/ns/ttml#metadata", "role")
                    }.ifBlank { el.getAttribute("ttm:role") }
                    val pIsBg = pRoleAttr.equals("x-bg", ignoreCase = true)

                    val rawBegin = parseAttrClockMs(el, "begin")
                    val rawEnd = parseAttrClockMs(el, "end")
                    val pDur = parseAttrClockMs(el, "dur")
                    val pBegin = if (rawBegin >= 0L) rawBegin + inheritedOffsetMs else inheritedOffsetMs.takeIf { it > 0L } ?: -1L
                    val pEnd = when {
                        rawEnd >= 0L -> rawEnd + inheritedOffsetMs
                        pBegin >= 0L && pDur > 0L -> pBegin + pDur
                        else -> -1L
                    }

                    val collectedWords = mutableListOf<LyricWord>()
                    val plainBuilder = StringBuilder()

                    val bgWords = mutableListOf<LyricWord>()
                    val bgPlainBuilder = StringBuilder()
                    var bgBeginMs = -1L
                    var bgEndMs = -1L

                    fun collectInline(
                        child: Node,
                        spanBeginFallback: Long,
                        spanEndFallback: Long,
                        inBgSpan: Boolean,
                        innerDepth: Int
                    ) {
                        if (innerDepth > MAX_TTML_DEPTH) return
                        val targetWords = if (inBgSpan) bgWords else collectedWords
                        val targetPlain = if (inBgSpan) bgPlainBuilder else plainBuilder

                        when (child.nodeType) {
                            Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> {
                                val txt = child.nodeValue.orEmpty()
                                if (txt.isNotEmpty()) {
                                    targetPlain.append(txt)
                                    if (spanBeginFallback >= 0L && txt.isNotBlank()) {
                                        targetWords.add(
                                            LyricWord(
                                                timeMs = spanBeginFallback,
                                                endTimeMs = spanEndFallback,
                                                text = txt
                                            )
                                        )
                                    } else if (
                                        txt.isBlank() &&
                                        !txt.contains('\n') &&
                                        !txt.contains('\r') &&
                                        targetWords.isNotEmpty()
                                    ) {
                                        val lastIdx = targetWords.lastIndex
                                        val prev = targetWords[lastIdx]
                                        if (!prev.text.endsWith(' ') && !prev.text.endsWith('\u00A0')) {
                                            targetWords[lastIdx] = prev.copy(text = prev.text + " ")
                                        }
                                    }
                                }
                            }
                            Node.ELEMENT_NODE -> {
                                val cel = child as Element
                                val cLocal = (cel.localName ?: cel.tagName).substringAfter(':').lowercase()
                                val role = cel.getAttribute("role").ifBlank {
                                    cel.getAttributeNS("http://www.w3.org/ns/ttml#metadata", "role")
                                }.ifBlank { cel.getAttribute("ttm:role") }

                                if (role.equals("x-translation", ignoreCase = true) ||
                                    role.equals("x-roman", ignoreCase = true)
                                ) {
                                    return
                                }

                                if (cLocal == "br") {
                                    targetPlain.append('\n')
                                    return
                                }

                                val nextBg = inBgSpan || role.equals("x-bg", ignoreCase = true)
                                if (cLocal == "span") {
                                    val sRawBegin = parseAttrClockMs(cel, "begin")
                                    val sRawEnd = parseAttrClockMs(cel, "end")
                                    val sDur = parseAttrClockMs(cel, "dur")
                                    val sBegin = if (sRawBegin >= 0L) sRawBegin + inheritedOffsetMs else spanBeginFallback
                                    val sEnd = when {
                                        sRawEnd >= 0L -> sRawEnd + inheritedOffsetMs
                                        sBegin >= 0L && sDur > 0L -> sBegin + sDur
                                        else -> spanEndFallback
                                    }
                                    if (nextBg && !inBgSpan) {
                                        if (sBegin >= 0L && (bgBeginMs < 0L || sBegin < bgBeginMs)) bgBeginMs = sBegin
                                        if (sEnd > bgEndMs) bgEndMs = sEnd
                                    }
                                    val grandKids = cel.childNodes
                                    val hasNestedTimedSpan = (0 until grandKids.length).any { idx ->
                                        val g = grandKids.item(idx)
                                        g.nodeType == Node.ELEMENT_NODE &&
                                            ((g as Element).localName ?: g.tagName).substringAfter(':').equals("span", ignoreCase = true) &&
                                            parseAttrClockMs(g, "begin") >= 0L
                                    }
                                    if (hasNestedTimedSpan) {
                                        for (i in 0 until grandKids.length) {
                                            collectInline(grandKids.item(i), sBegin, sEnd, nextBg, innerDepth + 1)
                                        }
                                    } else {
                                        val spanText = extractElementTextWithBr(cel)
                                        val destPlain = if (nextBg) bgPlainBuilder else plainBuilder
                                        val destWords = if (nextBg) bgWords else collectedWords
                                        destPlain.append(spanText)
                                        if (sBegin >= 0L && spanText.isNotEmpty()) {
                                            hasWords = true
                                            destWords.add(
                                                LyricWord(
                                                    timeMs = sBegin,
                                                    endTimeMs = if (sEnd > sBegin) sEnd else -1L,
                                                    text = spanText
                                                )
                                            )
                                        }
                                    }
                                } else {
                                    val grandKids = cel.childNodes
                                    for (i in 0 until grandKids.length) {
                                        collectInline(grandKids.item(i), spanBeginFallback, spanEndFallback, nextBg, innerDepth + 1)
                                    }
                                }
                            }
                        }
                    }

                    val pChildren = el.childNodes
                    for (i in 0 until pChildren.length) {
                        collectInline(pChildren.item(i), -1L, -1L, pIsBg, depth + 1)
                    }

                    val sortedWords = collectedWords.sortedBy { it.timeMs }
                    if (sortedWords.isNotEmpty()) hasWords = true
                    val lineText = if (sortedWords.isNotEmpty()) {
                        sortedWords.joinToString("") { it.text }.trim()
                    } else {
                        plainBuilder.toString().replace(Regex("[ \t]+"), " ").trim()
                    }
                    val startMs = if (pBegin >= 0L) pBegin else sortedWords.firstOrNull()?.timeMs ?: -1L
                    val resolvedEnd = if (pEnd > startMs) pEnd else sortedWords.lastOrNull()?.endTimeMs?.takeIf { it > startMs } ?: -1L
                    if (startMs >= 0L && lineText.isNotBlank()) {
                        lines.add(
                            LyricLine(
                                timeMs = startMs,
                                endTimeMs = resolvedEnd,
                                text = lineText,
                                words = sortedWords,
                                agentId = pAgent,
                                agentRole = pAgentRole,
                                isBackgroundVocal = pIsBg
                            )
                        )
                    }

                    // Emit Apple Music <span ttm:role="x-bg"> backing vocals as a dedicated tucked line
                    val sortedBgWords = bgWords.sortedBy { it.timeMs }
                    if (sortedBgWords.isNotEmpty()) hasWords = true
                    val bgText = if (sortedBgWords.isNotEmpty()) {
                        sortedBgWords.joinToString("") { it.text }.trim()
                    } else {
                        bgPlainBuilder.toString().replace(Regex("[ \t]+"), " ").trim()
                    }
                    if (bgText.isNotBlank() && lines.size < MAX_TTML_LINES) {
                        val bgStart = when {
                            bgBeginMs >= 0L -> bgBeginMs
                            sortedBgWords.isNotEmpty() -> sortedBgWords.first().timeMs
                            else -> startMs
                        }
                        val bgResolvedEnd = when {
                            bgEndMs > bgStart -> bgEndMs
                            sortedBgWords.lastOrNull()?.endTimeMs?.let { it > bgStart } == true -> sortedBgWords.last().endTimeMs
                            else -> resolvedEnd
                        }
                        if (bgStart >= 0L) {
                            lines.add(
                                LyricLine(
                                    timeMs = bgStart,
                                    endTimeMs = bgResolvedEnd,
                                    text = bgText,
                                    words = sortedBgWords,
                                    agentId = pAgent,
                                    agentRole = pAgentRole,
                                    isBackgroundVocal = true
                                )
                            )
                        }
                    }
                }
                "head", "metadata", "styling", "layout" -> return
                else -> {
                    val isSeqContainer = el.getAttribute("timeContainer").equals("seq", ignoreCase = true)
                    val divBegin = if ((local == "div" || local == "body") && isSeqContainer) {
                        parseAttrClockMs(el, "begin").takeIf { it > 0L } ?: 0L
                    } else 0L
                    val nextOffset = inheritedOffsetMs + divBegin
                    val nextAgent = readAgentAttr(el) ?: inheritedAgent
                    val children = el.childNodes
                    for (i in 0 until children.length) {
                        walk(children.item(i), nextOffset, nextAgent, depth + 1)
                    }
                }
            }
        }

        walk(doc.documentElement, 0L, null, 0)

        if (lines.isEmpty()) return ParsedLyrics(LyricsSyncType.NONE, emptyList(), source, attribution)
        return ParsedLyrics(
            syncType = if (hasWords) LyricsSyncType.WORD_SYNCED else LyricsSyncType.LINE_SYNCED,
            lines = lines.sortedBy { it.timeMs },
            source = source,
            attribution = attribution,
            syncOffsetMs = syncOffsetMs
        )
    }

    private fun extractElementTextWithBr(el: Element): String {
        val sb = StringBuilder()
        val children = el.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            when (child.nodeType) {
                Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> sb.append(child.nodeValue.orEmpty())
                Node.ELEMENT_NODE -> {
                    val cel = child as Element
                    val cLocal = (cel.localName ?: cel.tagName).substringAfter(':').lowercase()
                    if (cLocal == "br") sb.append('\n')
                    else sb.append(extractElementTextWithBr(cel))
                }
            }
        }
        return sb.toString()
    }

    private fun parseAttrClockMs(el: Element, attrName: String): Long {
        val raw = el.getAttribute(attrName)
        if (raw.isNullOrBlank()) return -1L
        return parseTtmlClockMs(raw)
    }

    /**
     * O(log N) binary search for active lyric line index against Media3 playback position.
     */
    fun activeLineIndex(parsed: ParsedLyrics, positionMs: Long): Int {
        if (parsed.syncType != LyricsSyncType.LINE_SYNCED && parsed.syncType != LyricsSyncType.WORD_SYNCED) {
            return -1
        }
        val list = parsed.lines
        if (list.isEmpty()) return -1
        val target = positionMs + parsed.syncOffsetMs
        if (target < list[0].timeMs) return -1

        var low = 0
        var high = list.lastIndex
        var ans = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (list[mid].timeMs <= target) {
                ans = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return ans
    }

    private fun parseTtmlClockMs(clock: String): Long {
        val trimmed = clock.trim()
        if (trimmed.endsWith("ms")) {
            return trimmed.removeSuffix("ms").toDoubleOrNull()?.toLong() ?: -1L
        }
        if (trimmed.endsWith("s")) {
            return ((trimmed.removeSuffix("s").toDoubleOrNull() ?: return -1L) * 1000.0).toLong()
        }
        if (trimmed.endsWith("m")) {
            return ((trimmed.removeSuffix("m").toDoubleOrNull() ?: return -1L) * 60_000.0).toLong()
        }
        if (trimmed.endsWith("h")) {
            return ((trimmed.removeSuffix("h").toDoubleOrNull() ?: return -1L) * 3_600_000.0).toLong()
        }
        val parts = trimmed.split(":")
        return when (parts.size) {
            3 -> {
                val h = parts[0].toLongOrNull() ?: return -1L
                val m = parts[1].toLongOrNull() ?: return -1L
                val s = parts[2].toDoubleOrNull() ?: return -1L
                (h * 3_600_000L) + (m * 60_000L) + (s * 1000.0).toLong()
            }
            2 -> {
                val m = parts[0].toLongOrNull() ?: return -1L
                val s = parts[1].toDoubleOrNull() ?: return -1L
                (m * 60_000L) + (s * 1000.0).toLong()
            }
            1 -> ((parts[0].toDoubleOrNull() ?: return -1L) * 1000.0).toLong()
            else -> -1L
        }
    }

    private fun parseTimestampMs(minStr: String, secStr: String, fracStr: String): Long {
        val minutes = minStr.toLongOrNull() ?: 0L
        val seconds = secStr.toLongOrNull() ?: 0L
        val millis = when (fracStr.length) {
            0 -> 0L
            1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
            2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
            else -> fracStr.take(3).toLongOrNull() ?: 0L
        }
        return minutes * 60_000L + seconds * 1_000L + millis
    }
}

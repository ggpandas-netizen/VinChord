package com.vinchord.player.audio.eq

import com.vinchord.player.audio.dsp.BiquadFilterType
import com.vinchord.player.audio.dsp.EqBandConfig
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin EQ Studio codec & conversion engine (zero Compose UI dependencies, zero audio-thread I/O).
 * Supports:
 *  - Native VinChord .vineq (JSON v1) import & export
 *  - AutoEQ GraphicEQ (.txt) import (logarithmic frequency interpolation) & export
 *  - Equalizer APO ParametricEQ (.txt) native import & export (PK, PEQ, LS/LSC, HS/HSC, LP/LPQ, HP/HPQ)
 *  - Poweramp Equalizer verified .json import (and clean rejection of undocumented binary .peq-settings)
 */
object EqPresetCodec {

    /**
     * Converts any EqPreset (+ live Bass/Treble tone shelves) directly into 64-bit DspEngine EqBandConfig list.
     * Never forces native Parametric presets into a lossy Graphic EQ approximation.
     */
    fun toDspBands(preset: EqPreset): List<EqBandConfig> {
        val out = mutableListOf<EqBandConfig>()

        // Always reserve slots 0 & 1 for Bass/Treble shelves when tone controls are engaged or in SIMPLE_TONE mode
        val hasTone = abs(preset.bassDb) > 0.05 || abs(preset.trebleDb) > 0.05 || preset.mode == EqMode.SIMPLE_TONE
        if (hasTone) {
            out.add(
                EqBandConfig(
                    frequencyHz = EqStudioConstants.BASS_SHELF_HZ,
                    gainDb = preset.bassDb.coerceIn(EqStudioConstants.MIN_GAIN_DB, EqStudioConstants.MAX_GAIN_DB),
                    q = EqStudioConstants.TONE_SHELF_Q,
                    type = BiquadFilterType.LOW_SHELF,
                    enabled = true
                )
            )
            out.add(
                EqBandConfig(
                    frequencyHz = EqStudioConstants.TREBLE_SHELF_HZ,
                    gainDb = preset.trebleDb.coerceIn(EqStudioConstants.MIN_GAIN_DB, EqStudioConstants.MAX_GAIN_DB),
                    q = EqStudioConstants.TONE_SHELF_Q,
                    type = BiquadFilterType.HIGH_SHELF,
                    enabled = true
                )
            )
        }

        when (preset.mode) {
            EqMode.SIMPLE_TONE -> Unit
            EqMode.GRAPHIC_10 -> {
                EqStudioConstants.ISO_10_FREQS.forEachIndexed { i, freq ->
                    val g = preset.bands31.getOrElse(EqStudioConstants.ISO_10_INDICES_IN_31[i]) { 0.0 }
                    if (abs(g) > 0.05) {
                        out.add(EqBandConfig(freq, g.coerceIn(EqStudioConstants.MIN_GAIN_DB, EqStudioConstants.MAX_GAIN_DB), 1.41, BiquadFilterType.PEAKING, true))
                    }
                }
            }
            EqMode.GRAPHIC_15 -> {
                EqStudioConstants.ISO_15_FREQS.forEachIndexed { i, freq ->
                    val g = preset.bands31.getOrElse(EqStudioConstants.ISO_15_INDICES_IN_31[i]) { 0.0 }
                    if (abs(g) > 0.05) {
                        out.add(EqBandConfig(freq, g.coerceIn(EqStudioConstants.MIN_GAIN_DB, EqStudioConstants.MAX_GAIN_DB), 2.14, BiquadFilterType.PEAKING, true))
                    }
                }
            }
            EqMode.GRAPHIC_31 -> {
                EqStudioConstants.ISO_31_FREQS.forEachIndexed { i, freq ->
                    val g = preset.bands31.getOrElse(i) { 0.0 }
                    if (abs(g) > 0.05) {
                        out.add(EqBandConfig(freq, g.coerceIn(EqStudioConstants.MIN_GAIN_DB, EqStudioConstants.MAX_GAIN_DB), 4.32, BiquadFilterType.PEAKING, true))
                    }
                }
            }
            EqMode.PARAMETRIC -> {
                preset.parametricFilters.forEach { f ->
                    if (f.enabled) {
                        val freq = EqStudioConstants.sanitizeFreq(f.frequencyHz) ?: return@forEach
                        val gain = EqStudioConstants.sanitizeGain(f.gainDb) ?: return@forEach
                        val q = EqStudioConstants.sanitizeQ(f.q) ?: return@forEach
                        out.add(EqBandConfig(freq, gain, q, f.type, true))
                    }
                }
            }
        }
        return out
    }

    /**
     * Maps arbitrary (frequencyHz, gainDb) pairs onto VinChord's 31 ISO 1/3-octave bands
     * using logarithmic frequency-domain linear interpolation.
     * Out-of-range frequencies below min or above max clamp cleanly to endpoint gains.
     */
    fun interpolateTo31Bands(points: List<Pair<Double, Double>>): List<Double> {
        val sorted = points
            .filter { it.first.isFinite() && it.first > 0.0 && it.second.isFinite() }
            .sortedBy { it.first }
        if (sorted.isEmpty()) return List(31) { 0.0 }
        if (sorted.size == 1) {
            val g = sorted[0].second.coerceIn(EqStudioConstants.MIN_GAIN_DB, EqStudioConstants.MAX_GAIN_DB)
            return List(31) { g }
        }
        val logPts = sorted.map { log10(it.first) to it.second }
        return EqStudioConstants.ISO_31_FREQS.map { targetHz ->
            val targetLog = log10(targetHz)
            val interpolated = when {
                targetLog <= logPts.first().first -> logPts.first().second
                targetLog >= logPts.last().first -> logPts.last().second
                else -> {
                    var idx = 0
                    while (idx < logPts.lastIndex - 1 && logPts[idx + 1].first < targetLog) {
                        idx++
                    }
                    val (x0, y0) = logPts[idx]
                    val (x1, y1) = logPts[idx + 1]
                    val span = (x1 - x0).takeIf { it > 1e-9 } ?: 1.0
                    val t = ((targetLog - x0) / span).coerceIn(0.0, 1.0)
                    y0 + (y1 - y0) * t
                }
            }
            (Math.round(interpolated * 10.0) / 10.0).coerceIn(EqStudioConstants.MIN_GAIN_DB, EqStudioConstants.MAX_GAIN_DB)
        }
    }

    /**
     * Auto-detects format and safely parses any supported EQ preset file.
     * Never throws on malformed, empty, binary, or oversized files.
     */
    fun importAuto(rawBytes: ByteArray, fileName: String = "Imported Preset"): EqImportOutcome {
        if (rawBytes.isEmpty()) {
            return EqImportOutcome.Failure("File is empty.")
        }
        if (rawBytes.size > EqStudioConstants.MAX_IMPORT_BYTES) {
            return EqImportOutcome.Failure("File exceeds the 512 KB safety limit for EQ presets.")
        }
        val lowerName = fileName.lowercase(Locale.US)
        if (lowerName.endsWith(".peq-settings") || lowerName.endsWith(".poweramp-settings")) {
            return EqImportOutcome.Failure(
                reason = "Binary Poweramp .peq-settings files use an undocumented proprietary format. Export from Poweramp as JSON (.json) or Equalizer APO (.txt) instead.",
                detectedFormat = "Poweramp Binary (Unsupported)"
            )
        }
        // Reject raw binary payloads containing NUL bytes
        if (rawBytes.take(512).any { it == 0.toByte() }) {
            return EqImportOutcome.Failure("Unsupported binary file. VinChord imports .vineq, AutoEQ GraphicEQ (.txt), Equalizer APO (.txt), and Poweramp JSON (.json).")
        }

        val text = rawBytes.toString(Charsets.UTF_8).trim()
        if (text.isEmpty()) {
            return EqImportOutcome.Failure("File contains no readable preset data.")
        }

        val defaultName = fileName
            .substringAfterLast('/')
            .substringBeforeLast('.')
            .replace('_', ' ')
            .trim()
            .ifBlank { "Imported Preset" }

        return when {
            text.startsWith("{") -> parseVineqJson(text, defaultName)
            text.startsWith("[") -> parsePowerampJson(text, defaultName)
            text.contains("GraphicEQ:", ignoreCase = true) -> parseAutoEqGraphicTxt(text, defaultName)
            text.lines().any { it.trim().startsWith("Filter", ignoreCase = true) } -> parseEqualizerApoTxt(text, defaultName)
            else -> EqImportOutcome.Failure("Unrecognized EQ format. Supported: .vineq, AutoEQ GraphicEQ (.txt), Equalizer APO ParametricEQ (.txt), and Poweramp JSON (.json).")
        }
    }

    fun parseVineqJson(jsonText: String, fallbackName: String = "Imported Preset"): EqImportOutcome {
        return runCatching {
            val root = JSONObject(jsonText)
            val fmt = root.optString("format", "")
            if (!fmt.equals("vineq", ignoreCase = true)) {
                return EqImportOutcome.Failure("JSON file is not a valid VinChord .vineq preset (missing \"format\": \"vineq\").", "JSON")
            }
            val version = root.optInt("version", -1)
            if (version != EqStudioConstants.VINEQ_SCHEMA_VERSION) {
                return EqImportOutcome.Failure("Unsupported .vineq schema version ($version). This build supports version ${EqStudioConstants.VINEQ_SCHEMA_VERSION}.", "VinChord .vineq")
            }
            val meta = root.optJSONObject("metadata") ?: JSONObject()
            val eq = root.optJSONObject("equalizer")
                ?: return EqImportOutcome.Failure("Missing \"equalizer\" configuration block in .vineq file.", "VinChord .vineq")

            val mode = EqMode.fromWire(eq.optString("type", "graphic_31"))
            val preamp = EqStudioConstants.sanitizeGain(eq.optDouble("preampDb", 0.0))
                ?: return EqImportOutcome.Failure("Invalid preampDb value in .vineq file.", "VinChord .vineq")
            val bass = EqStudioConstants.sanitizeGain(eq.optDouble("bassDb", 0.0)) ?: 0.0
            val treble = EqStudioConstants.sanitizeGain(eq.optDouble("trebleDb", 0.0)) ?: 0.0

            val warnings = mutableListOf<String>()
            val bands31 = MutableList(31) { 0.0 }
            val bandsArr = eq.optJSONArray("bands")
            if (bandsArr != null && bandsArr.length() > 0) {
                val pairs = mutableListOf<Pair<Double, Double>>()
                for (i in 0 until bandsArr.length()) {
                    val obj = bandsArr.optJSONObject(i) ?: continue
                    val f = EqStudioConstants.sanitizeFreq(obj.optDouble("frequencyHz", Double.NaN))
                        ?: return EqImportOutcome.Failure("Invalid band frequency at index $i.", "VinChord .vineq")
                    val g = EqStudioConstants.sanitizeGain(obj.optDouble("gainDb", Double.NaN))
                        ?: return EqImportOutcome.Failure("Invalid band gain at index $i.", "VinChord .vineq")
                    pairs.add(f to g)
                }
                val mapped = interpolateTo31Bands(pairs)
                for (i in 0 until 31) bands31[i] = mapped[i]
            }

            val filters = mutableListOf<EqPresetFilter>()
            val filtArr = eq.optJSONArray("filters")
            if (filtArr != null) {
                for (i in 0 until filtArr.length()) {
                    val obj = filtArr.optJSONObject(i) ?: continue
                    val f = EqStudioConstants.sanitizeFreq(obj.optDouble("frequencyHz", Double.NaN))
                        ?: return EqImportOutcome.Failure("Invalid filter frequency at index $i.", "VinChord .vineq")
                    val g = EqStudioConstants.sanitizeGain(obj.optDouble("gainDb", 0.0))
                        ?: return EqImportOutcome.Failure("Invalid filter gain at index $i.", "VinChord .vineq")
                    val q = EqStudioConstants.sanitizeQ(obj.optDouble("q", 1.0))
                        ?: return EqImportOutcome.Failure("Invalid filter Q at index $i.", "VinChord .vineq")
                    val type = parseFilterType(obj.optString("type", "PEAKING"))
                    if (type == null) {
                        warnings.add("Skipped unsupported filter type '${obj.optString("type")}'.")
                        continue
                    }
                    val ch = EqChannel.fromWire(obj.optString("channel", "both"))
                    if (ch != EqChannel.BOTH) {
                        warnings.add("Channel-specific filter (${ch.wireName}) is currently applied stereo-linked in 64-bit DSP.")
                    }
                    filters.add(EqPresetFilter(f, g, q, type, obj.optBoolean("enabled", true), ch))
                }
            }

            val preset = EqPreset(
                id = meta.optString("id").ifBlank { "imp_${UUID.randomUUID().toString().take(8)}" },
                name = meta.optString("name").ifBlank { fallbackName },
                author = meta.optString("author").ifBlank { "Imported" },
                description = meta.optString("description", ""),
                createdAtIso = meta.optString("createdAt", "2026-12-05"),
                category = EqPresetCategory.IMPORTED,
                mode = mode,
                preampDb = preamp,
                bassDb = bass,
                trebleDb = treble,
                bands31 = bands31,
                parametricFilters = filters,
                headphoneManufacturer = meta.optString("headphoneManufacturer", ""),
                headphoneModel = meta.optString("headphoneModel", ""),
                targetCurve = meta.optString("targetCurve", ""),
                sourceFormat = "vineq",
                sourceUrl = meta.optString("sourceUrl", ""),
                attribution = meta.optString("attribution", "")
            )
            EqImportOutcome.Success(
                preset = preset,
                detectedFormat = "VinChord Native (.vineq v1)",
                warnings = warnings,
                conversionApplied = false,
                recommendedPreampDb = preamp
            )
        }.getOrElse {
            EqImportOutcome.Failure("Malformed .vineq JSON file: ${it.message ?: "parse error"}", "VinChord .vineq")
        }
    }

    fun parseAutoEqGraphicTxt(text: String, fallbackName: String = "AutoEQ Profile"): EqImportOutcome {
        val line = text.lines().firstOrNull { it.trim().startsWith("GraphicEQ:", ignoreCase = true) }
            ?: return EqImportOutcome.Failure("Missing 'GraphicEQ:' header line.", "AutoEQ GraphicEQ")
        val payload = line.substringAfter(":").trim()
        val pairs = mutableListOf<Pair<Double, Double>>()
        payload.split(";").forEach { token ->
            val parts = token.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
            if (parts.size >= 2) {
                val freq = parts[0].toDoubleOrNull()?.let { EqStudioConstants.sanitizeFreq(it) }
                val gain = parts[1].toDoubleOrNull()?.let { EqStudioConstants.sanitizeGain(it) }
                if (freq != null && gain != null) {
                    pairs.add(freq to gain)
                }
            }
        }
        if (pairs.isEmpty()) {
            return EqImportOutcome.Failure("No valid frequency/gain pairs found in GraphicEQ file.", "AutoEQ GraphicEQ")
        }
        val bands31 = interpolateTo31Bands(pairs)
        val recPreamp = EqStudioConstants.computeRecommendedPreampDb(bands31)
        val warnings = mutableListOf<String>()
        if (pairs.size != 31) {
            warnings.add("Mapped ${pairs.size} AutoEQ points to 31 ISO bands via logarithmic frequency interpolation.")
        }
        val preset = EqPreset(
            id = "autoeq_${UUID.randomUUID().toString().take(8)}",
            name = fallbackName,
            author = "AutoEq Import",
            description = "Imported from AutoEQ GraphicEQ (${pairs.size} points)",
            category = EqPresetCategory.IMPORTED,
            mode = EqMode.GRAPHIC_31,
            preampDb = recPreamp,
            bands31 = bands31,
            sourceFormat = "autoeq_graphic"
        )
        return EqImportOutcome.Success(
            preset = preset,
            detectedFormat = "AutoEQ GraphicEQ (.txt)",
            warnings = warnings,
            conversionApplied = pairs.size != 31,
            recommendedPreampDb = recPreamp
        )
    }

    fun parseEqualizerApoTxt(text: String, fallbackName: String = "Equalizer APO Preset"): EqImportOutcome {
        var preampDb = 0.0
        var hasExplicitPreamp = false
        val filters = mutableListOf<EqPresetFilter>()
        val warnings = mutableListOf<String>()
        var activeChannel = EqChannel.BOTH

        text.lines().forEach { rawLine ->
            val line = rawLine.substringBefore("#").trim()
            if (line.isEmpty()) return@forEach

            if (line.startsWith("Preamp:", ignoreCase = true)) {
                val num = Regex("[-+]?\\d+(?:\\.\\d+)?").find(line.substringAfter(":"))?.value?.toDoubleOrNull()
                val safe = num?.let { EqStudioConstants.sanitizeGain(it) }
                if (safe != null) {
                    preampDb = safe
                    hasExplicitPreamp = true
                }
                return@forEach
            }

            if (line.startsWith("Channel:", ignoreCase = true)) {
                val chToken = line.substringAfter(":").trim().uppercase(Locale.US)
                activeChannel = when {
                    chToken == "L" || chToken == "LEFT" -> EqChannel.LEFT
                    chToken == "R" || chToken == "RIGHT" -> EqChannel.RIGHT
                    else -> EqChannel.BOTH
                }
                if (activeChannel != EqChannel.BOTH) {
                    warnings.add("Per-channel directive '$line' is preserved in metadata; 64-bit DSP currently applies filters stereo-linked.")
                }
                return@forEach
            }

            if (line.startsWith("Filter", ignoreCase = true) && line.contains(":")) {
                val tokens = line.substringAfter(":").trim().split(Regex("\\s+")).filter { it.isNotBlank() }
                if (tokens.size < 4) return@forEach
                val enabled = when (tokens[0].uppercase(Locale.US)) {
                    "ON" -> true
                    "OFF" -> false
                    else -> return@forEach
                }
                val rawType = tokens[1].uppercase(Locale.US)
                val fType = parseFilterType(rawType)
                if (fType == null) {
                    warnings.add("Skipped unsupported Equalizer APO filter type '$rawType'.")
                    return@forEach
                }

                var fc: Double? = null
                var gain = 0.0
                var q = 1.0
                var idx = 2
                while (idx < tokens.size) {
                    when (tokens[idx].uppercase(Locale.US)) {
                        "FC" -> {
                            fc = tokens.getOrNull(idx + 1)?.toDoubleOrNull()?.let { EqStudioConstants.sanitizeFreq(it) }
                            idx += 2
                        }
                        "GAIN" -> {
                            gain = tokens.getOrNull(idx + 1)?.toDoubleOrNull()?.let { EqStudioConstants.sanitizeGain(it) } ?: 0.0
                            idx += 2
                        }
                        "Q" -> {
                            q = tokens.getOrNull(idx + 1)?.toDoubleOrNull()?.let { EqStudioConstants.sanitizeQ(it) } ?: 1.0
                            idx += 2
                        }
                        else -> idx++
                    }
                }
                val validFc = fc
                if (validFc != null) {
                    filters.add(EqPresetFilter(validFc, gain, q, fType, enabled, activeChannel))
                } else {
                    warnings.add("Skipped filter line with missing or out-of-range frequency: '$line'.")
                }
            }
        }

        if (filters.isEmpty()) {
            return EqImportOutcome.Failure("No valid parametric filters found in Equalizer APO file.", "Equalizer APO ParametricEQ")
        }

        val recPreamp = if (hasExplicitPreamp) {
            preampDb
        } else {
            EqStudioConstants.computeRecommendedPreampDb(filters.filter { it.enabled }.map { it.gainDb })
        }

        val preset = EqPreset(
            id = "apo_${UUID.randomUUID().toString().take(8)}",
            name = fallbackName,
            author = "Equalizer APO Import",
            description = "Native 64-bit Parametric EQ (${filters.size} filters)",
            category = EqPresetCategory.IMPORTED,
            mode = EqMode.PARAMETRIC,
            preampDb = recPreamp,
            parametricFilters = filters,
            sourceFormat = "equalizer_apo"
        )
        return EqImportOutcome.Success(
            preset = preset,
            detectedFormat = "Equalizer APO ParametricEQ (.txt)",
            warnings = warnings,
            conversionApplied = false,
            recommendedPreampDb = recPreamp
        )
    }

    /**
     * Parses verified Poweramp Equalizer JSON export format:
     * [{"name": "...", "preamp": -5.0, "parametric": true, "bands": [{"type": 3, "channels": 0, "frequency": 100, "q": 1.0, "gain": 2.5}]}]
     */
    fun parsePowerampJson(jsonText: String, fallbackName: String = "Poweramp Preset"): EqImportOutcome {
        return runCatching {
            val arr = JSONArray(jsonText)
            if (arr.length() == 0) {
                return EqImportOutcome.Failure("Poweramp JSON array is empty.", "Poweramp JSON")
            }
            val obj = arr.getJSONObject(0)
            val name = obj.optString("name").ifBlank { fallbackName }
            val preamp = EqStudioConstants.sanitizeGain(obj.optDouble("preamp", 0.0)) ?: 0.0
            val isParametric = obj.optBoolean("parametric", true)
            val bandsArr = obj.optJSONArray("bands")
                ?: return EqImportOutcome.Failure("Missing 'bands' array in Poweramp JSON preset.", "Poweramp JSON")

            val filters = mutableListOf<EqPresetFilter>()
            val graphicPairs = mutableListOf<Pair<Double, Double>>()
            val warnings = mutableListOf<String>()

            for (i in 0 until bandsArr.length()) {
                val b = bandsArr.optJSONObject(i) ?: continue
                val f = EqStudioConstants.sanitizeFreq(b.optDouble("frequency", Double.NaN)) ?: continue
                val g = EqStudioConstants.sanitizeGain(b.optDouble("gain", 0.0)) ?: continue
                val q = EqStudioConstants.sanitizeQ(b.optDouble("q", 1.0)) ?: 1.0
                // Poweramp band type codes: 0=LP, 1=HP, 2=BP, 3=PK, 4=LS, 5=HS
                val typeCode = b.optInt("type", 3)
                val fType = when (typeCode) {
                    0 -> BiquadFilterType.LOW_PASS
                    1 -> BiquadFilterType.HIGH_PASS
                    3 -> BiquadFilterType.PEAKING
                    4 -> BiquadFilterType.LOW_SHELF
                    5 -> BiquadFilterType.HIGH_SHELF
                    else -> {
                        warnings.add("Mapped unsupported Poweramp filter type code ($typeCode) to Peaking.")
                        BiquadFilterType.PEAKING
                    }
                }
                if (isParametric) {
                    filters.add(EqPresetFilter(f, g, q, fType, true, EqChannel.BOTH))
                } else {
                    graphicPairs.add(f to g)
                }
            }

            if (isParametric && filters.isEmpty() || !isParametric && graphicPairs.isEmpty()) {
                return EqImportOutcome.Failure("No valid EQ bands found in Poweramp JSON preset.", "Poweramp JSON")
            }

            val preset = if (isParametric) {
                EqPreset(
                    id = "pamp_${UUID.randomUUID().toString().take(8)}",
                    name = name,
                    author = "Poweramp Import",
                    description = "Imported Poweramp JSON Parametric EQ (${filters.size} bands)",
                    category = EqPresetCategory.IMPORTED,
                    mode = EqMode.PARAMETRIC,
                    preampDb = preamp,
                    parametricFilters = filters,
                    sourceFormat = "poweramp_json"
                )
            } else {
                EqPreset(
                    id = "pamp_${UUID.randomUUID().toString().take(8)}",
                    name = name,
                    author = "Poweramp Import",
                    description = "Imported Poweramp JSON Graphic EQ",
                    category = EqPresetCategory.IMPORTED,
                    mode = EqMode.GRAPHIC_31,
                    preampDb = preamp,
                    bands31 = interpolateTo31Bands(graphicPairs),
                    sourceFormat = "poweramp_json"
                )
            }
            EqImportOutcome.Success(
                preset = preset,
                detectedFormat = "Poweramp Equalizer JSON (.json)",
                warnings = warnings,
                conversionApplied = !isParametric,
                recommendedPreampDb = preamp
            )
        }.getOrElse {
            EqImportOutcome.Failure("Malformed Poweramp JSON preset: ${it.message ?: "parse error"}", "Poweramp JSON")
        }
    }

    fun exportVineqJson(preset: EqPreset): String {
        val meta = JSONObject().apply {
            put("id", preset.id)
            put("name", preset.name)
            put("author", preset.author)
            put("description", preset.description)
            put("createdAt", preset.createdAtIso)
            if (preset.headphoneManufacturer.isNotBlank()) put("headphoneManufacturer", preset.headphoneManufacturer)
            if (preset.headphoneModel.isNotBlank()) put("headphoneModel", preset.headphoneModel)
            if (preset.targetCurve.isNotBlank()) put("targetCurve", preset.targetCurve)
            if (preset.attribution.isNotBlank()) put("attribution", preset.attribution)
            if (preset.sourceUrl.isNotBlank()) put("sourceUrl", preset.sourceUrl)
        }
        val bandsArr = JSONArray()
        EqStudioConstants.ISO_31_FREQS.forEachIndexed { idx, freq ->
            bandsArr.put(
                JSONObject().apply {
                    put("frequencyHz", freq)
                    put("gainDb", preset.bands31.getOrElse(idx) { 0.0 })
                }
            )
        }
        val filtersArr = JSONArray()
        preset.parametricFilters.forEach { f ->
            filtersArr.put(
                JSONObject().apply {
                    put("frequencyHz", f.frequencyHz)
                    put("gainDb", f.gainDb)
                    put("q", f.q)
                    put("type", f.type.name)
                    put("enabled", f.enabled)
                    put("channel", f.channel.wireName)
                }
            )
        }
        val eq = JSONObject().apply {
            put("type", preset.mode.wireName)
            put("enabled", true)
            put("preampDb", preset.preampDb)
            put("bassDb", preset.bassDb)
            put("trebleDb", preset.trebleDb)
            put("bands", bandsArr)
            put("filters", filtersArr)
        }
        return JSONObject().apply {
            put("format", "vineq")
            put("version", EqStudioConstants.VINEQ_SCHEMA_VERSION)
            put("metadata", meta)
            put("equalizer", eq)
        }.toString(2)
    }

    fun exportAutoEqGraphicTxt(preset: EqPreset): String {
        val pairs = EqStudioConstants.ISO_31_FREQS.mapIndexed { idx, freq ->
            val g = preset.bands31.getOrElse(idx) { 0.0 }
            val fStr = if (freq == freq.toLong().toDouble()) freq.toLong().toString() else String.format(Locale.US, "%.1f", freq)
            "$fStr ${String.format(Locale.US, "%.1f", g)}"
        }
        return "GraphicEQ: ${pairs.joinToString("; ")}\n"
    }

    fun exportEqualizerApoTxt(preset: EqPreset): String {
        val sb = StringBuilder()
        sb.append("# Exported from VinChord EQ Studio (${preset.name})\n")
        sb.append(String.format(Locale.US, "Preamp: %.1f dB\n", preset.preampDb))
        val filtersToExport = if (preset.mode == EqMode.PARAMETRIC && preset.parametricFilters.isNotEmpty()) {
            preset.parametricFilters
        } else {
            toDspBands(preset).map {
                EqPresetFilter(it.frequencyHz, it.gainDb, it.q, it.type, it.enabled)
            }
        }
        filtersToExport.forEachIndexed { idx, f ->
            val state = if (f.enabled) "ON" else "OFF"
            val code = when (f.type) {
                BiquadFilterType.PEAKING -> "PK"
                BiquadFilterType.LOW_SHELF -> "LSC"
                BiquadFilterType.HIGH_SHELF -> "HSC"
                BiquadFilterType.LOW_PASS -> "LPQ"
                BiquadFilterType.HIGH_PASS -> "HPQ"
            }
            sb.append(
                String.format(
                    Locale.US,
                    "Filter %d: %s %s Fc %.1f Hz Gain %.1f dB Q %.2f\n",
                    idx + 1, state, code, f.frequencyHz, f.gainDb, f.q
                )
            )
        }
        return sb.toString()
    }

    /**
     * Exact complex digital RBJ biquad transfer-function magnitude |H(e^jw)| in dB,
     * mathematically identical to DspEngine's 64-bit ParametricEqProcessor.
     */
    fun evaluateMagnitudeDb(
        bands: List<EqBandConfig>,
        freqHz: Double,
        sampleRateHz: Double = 48_000.0
    ): Double {
        if (bands.isEmpty() || freqHz <= 0.0 || sampleRateHz <= 0.0) return 0.0
        val w = 2.0 * PI * (freqHz / sampleRateHz)
        val cosW = cos(w)
        val cos2W = cos(2.0 * w)
        val sinW = sin(w)
        val sin2W = sin(2.0 * w)
        var totalDb = 0.0

        for (band in bands) {
            if (!band.enabled || band.frequencyHz <= 10.0 || band.frequencyHz >= sampleRateHz * 0.48) continue
            val w0 = 2.0 * PI * (band.frequencyHz / sampleRateHz)
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)
            val q = band.q.coerceIn(0.1, 18.0)
            val aAmp = 10.0.pow(band.gainDb.coerceIn(-24.0, 24.0) / 40.0)
            val alpha = sinW0 / (2.0 * q)

            var b0 = 1.0; var b1 = 0.0; var b2 = 0.0
            var a0 = 1.0; var a1 = 0.0; var a2 = 0.0
            when (band.type) {
                BiquadFilterType.PEAKING -> {
                    b0 = 1.0 + alpha * aAmp; b1 = -2.0 * cosW0; b2 = 1.0 - alpha * aAmp
                    a0 = 1.0 + alpha / aAmp; a1 = -2.0 * cosW0; a2 = 1.0 - alpha / aAmp
                }
                BiquadFilterType.LOW_SHELF -> {
                    val sq = 2.0 * sqrt(aAmp) * alpha
                    b0 = aAmp * ((aAmp + 1.0) - (aAmp - 1.0) * cosW0 + sq)
                    b1 = 2.0 * aAmp * ((aAmp - 1.0) - (aAmp + 1.0) * cosW0)
                    b2 = aAmp * ((aAmp + 1.0) - (aAmp - 1.0) * cosW0 - sq)
                    a0 = (aAmp + 1.0) + (aAmp - 1.0) * cosW0 + sq
                    a1 = -2.0 * ((aAmp - 1.0) + (aAmp + 1.0) * cosW0)
                    a2 = (aAmp + 1.0) + (aAmp - 1.0) * cosW0 - sq
                }
                BiquadFilterType.HIGH_SHELF -> {
                    val sq = 2.0 * sqrt(aAmp) * alpha
                    b0 = aAmp * ((aAmp + 1.0) + (aAmp - 1.0) * cosW0 + sq)
                    b1 = -2.0 * aAmp * ((aAmp - 1.0) + (aAmp + 1.0) * cosW0)
                    b2 = aAmp * ((aAmp + 1.0) + (aAmp - 1.0) * cosW0 - sq)
                    a0 = (aAmp + 1.0) - (aAmp - 1.0) * cosW0 + sq
                    a1 = 2.0 * ((aAmp - 1.0) - (aAmp + 1.0) * cosW0)
                    a2 = (aAmp + 1.0) - (aAmp - 1.0) * cosW0 - sq
                }
                BiquadFilterType.LOW_PASS -> {
                    b0 = (1.0 - cosW0) * 0.5; b1 = 1.0 - cosW0; b2 = (1.0 - cosW0) * 0.5
                    a0 = 1.0 + alpha; a1 = -2.0 * cosW0; a2 = 1.0 - alpha
                }
                BiquadFilterType.HIGH_PASS -> {
                    b0 = (1.0 + cosW0) * 0.5; b1 = -(1.0 + cosW0); b2 = (1.0 + cosW0) * 0.5
                    a0 = 1.0 + alpha; a1 = -2.0 * cosW0; a2 = 1.0 - alpha
                }
            }
            val nb0 = b0 / a0; val nb1 = b1 / a0; val nb2 = b2 / a0
            val na1 = a1 / a0; val na2 = a2 / a0

            val numRe = nb0 + nb1 * cosW + nb2 * cos2W
            val numIm = -(nb1 * sinW + nb2 * sin2W)
            val denRe = 1.0 + na1 * cosW + na2 * cos2W
            val denIm = -(na1 * sinW + na2 * sin2W)
            val magSq = (numRe * numRe + numIm * numIm) / (denRe * denRe + denIm * denIm).coerceAtLeast(1e-18)
            totalDb += 10.0 * log10(magSq.coerceAtLeast(1e-12))
        }
        return totalDb
    }

    private fun parseFilterType(raw: String): BiquadFilterType? = when (raw.uppercase(Locale.US)) {
        "PK", "PEQ", "PEAKING" -> BiquadFilterType.PEAKING
        "LS", "LSC", "LOW_SHELF", "LOWSHELF" -> BiquadFilterType.LOW_SHELF
        "HS", "HSC", "HIGH_SHELF", "HIGHSHELF" -> BiquadFilterType.HIGH_SHELF
        "LP", "LPQ", "LOW_PASS", "LOWPASS" -> BiquadFilterType.LOW_PASS
        "HP", "HPQ", "HIGH_PASS", "HIGHPASS" -> BiquadFilterType.HIGH_PASS
        else -> null
    }
}

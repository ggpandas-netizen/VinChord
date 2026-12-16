package com.vinchord.player.lyrics

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.vinchord.player.data.local.AiTranslationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.GZIPInputStream

data class TranslationLanguageOption(
    val code: String,
    val displayName: String,
    val nativeName: String
)

data class AiTranslationConfig(
    val provider: AiTranslationProvider = AiTranslationProvider.NONE,
    val apiKey: String = "",
    val model: String = "",
    val customBaseUrl: String = "",
    val style: LyricsTranslationStyle = LyricsTranslationStyle.FAITHFUL_POETIC
) {
    fun isConfigured(): Boolean = when (provider) {
        AiTranslationProvider.NONE -> false
        AiTranslationProvider.CUSTOM_OPENAI -> customBaseUrl.trim().isNotBlank()
        else -> apiKey.trim().isNotBlank()
    }

    fun resolvedModel(): String = model.trim().ifBlank { provider.defaultModel }

    fun resolvedBaseUrl(): String = customBaseUrl.trim().trimEnd('/').ifBlank { provider.defaultBaseUrl }
}

data class LyricsTranslationResult(
    val translatedByIndex: Map<Int, String>,
    val detectedSourceLanguages: Set<String>,
    val statusNote: String? = null,
    val fromCache: Boolean = false
)

data class LyricsRomanizationResult(
    val romanizedByIndex: Map<Int, String>,
    val detectedScripts: Set<String>,
    val statusNote: String? = null,
    val fromCache: Boolean = false,
    val usedAiFallback: Boolean = false
)

/**
 * 3-Tier Context-Aware Lyrics Translation & Script-Accurate Language Recognition Engine:
 *  - Tier 1 (Online Small AI — Free BYOK Gemini / Groq / OpenRouter / Custom Ollama):
 *      Reads the entire song in context, accurately translating dialects (Moroccan Darija,
 *      Punjabi, Malayalam, Tamil, etc.), Romanized Hinglish/Romaji, and poetic metaphors.
 *  - Tier 2 (Deterministic Unicode Script Detector):
 *      Instantly identifies Malayalam, Punjabi, Arabic, Devanagari, Tamil, Telugu, Kannada,
 *      Bengali, Gujarati, Hangul, Kana/Kanji, Cyrillic, Thai, Greek, and Hebrew with 100% precision.
 *  - Tier 3 (100% Offline ML Kit Fallback):
 *      Translates offline using downloaded on-device ML Kit language packs.
 */
class LyricsTranslationManager(context: Context) {
    private val appContext = context.applicationContext
    private val cacheDir = File(appContext.filesDir, "lyrics_translations").apply { mkdirs() }
    private val ramCache = ConcurrentHashMap<String, Pair<Map<Int, String>, String?>>()
    private val modelManager: RemoteModelManager by lazy { RemoteModelManager.getInstance() }
    private val languageIdentifier by lazy {
        LanguageIdentification.getClient(
            LanguageIdentificationOptions.Builder()
                .setConfidenceThreshold(0.45f)
                .build()
        )
    }

    private val _downloadedLanguages = MutableStateFlow<Set<String>>(emptySet())
    val downloadedLanguages: StateFlow<Set<String>> = _downloadedLanguages.asStateFlow()

    private val _downloadingLanguages = MutableStateFlow<Set<String>>(emptySet())
    val downloadingLanguages: StateFlow<Set<String>> = _downloadingLanguages.asStateFlow()

    val supportedLanguages: List<TranslationLanguageOption> = listOf(
        TranslationLanguageOption(TranslateLanguage.ENGLISH, "English", "English"),
        TranslationLanguageOption(TranslateLanguage.HINDI, "Hindi", "हिन्दी"),
        TranslationLanguageOption(TranslateLanguage.SPANISH, "Spanish", "Español"),
        TranslationLanguageOption(TranslateLanguage.FRENCH, "French", "Français"),
        TranslationLanguageOption(TranslateLanguage.GERMAN, "German", "Deutsch"),
        TranslationLanguageOption(TranslateLanguage.JAPANESE, "Japanese", "日本語"),
        TranslationLanguageOption(TranslateLanguage.KOREAN, "Korean", "한국어"),
        TranslationLanguageOption(TranslateLanguage.CHINESE, "Chinese", "中文"),
        TranslationLanguageOption(TranslateLanguage.ARABIC, "Arabic", "العربية"),
        TranslationLanguageOption(TranslateLanguage.RUSSIAN, "Russian", "Русский"),
        TranslationLanguageOption(TranslateLanguage.PORTUGUESE, "Portuguese", "Português"),
        TranslationLanguageOption(TranslateLanguage.ITALIAN, "Italian", "Italiano"),
        TranslationLanguageOption(TranslateLanguage.TURKISH, "Turkish", "Türkçe"),
        TranslationLanguageOption(TranslateLanguage.BENGALI, "Bengali", "বাংলা"),
        TranslationLanguageOption(TranslateLanguage.TAMIL, "Tamil", "தமிழ்"),
        TranslationLanguageOption(TranslateLanguage.TELUGU, "Telugu", "తెలుగు"),
        TranslationLanguageOption(TranslateLanguage.MARATHI, "Marathi", "मराठी"),
        TranslationLanguageOption(TranslateLanguage.GUJARATI, "Gujarati", "ગુજરાતી"),
        TranslationLanguageOption(TranslateLanguage.URDU, "Urdu", "اردو"),
        TranslationLanguageOption(TranslateLanguage.KANNADA, "Kannada", "ಕನ್ನಡ"),
        TranslationLanguageOption(TranslateLanguage.INDONESIAN, "Indonesian", "Bahasa Indonesia"),
        TranslationLanguageOption(TranslateLanguage.THAI, "Thai", "ไทย"),
        TranslationLanguageOption(TranslateLanguage.VIETNAMESE, "Vietnamese", "Tiếng Việt"),
        TranslationLanguageOption(TranslateLanguage.DUTCH, "Dutch", "Nederlands"),
        TranslationLanguageOption(TranslateLanguage.POLISH, "Polish", "Polski"),
        TranslationLanguageOption(TranslateLanguage.SWEDISH, "Swedish", "Svenska"),
        TranslationLanguageOption(TranslateLanguage.UKRAINIAN, "Ukrainian", "Українська"),
        TranslationLanguageOption(TranslateLanguage.GREEK, "Greek", "Ελληνικά"),
        TranslationLanguageOption(TranslateLanguage.HEBREW, "Hebrew", "עברית"),
        TranslationLanguageOption(TranslateLanguage.PERSIAN, "Persian", "فارسی")
    )

    private val extraScriptNames = mapOf(
        "ml" to "Malayalam",
        "pa" to "Punjabi",
        "or" to "Odia",
        "si" to "Sinhala"
    )

    fun displayNameFor(code: String): String {
        val base = code.substringBefore('-').lowercase(Locale.US)
        extraScriptNames[base]?.let { return it }
        return supportedLanguages.firstOrNull { it.code == base }?.displayName
            ?: Locale(base).getDisplayLanguage(Locale.ENGLISH).replaceFirstChar { it.uppercase() }
    }

    private fun isNetworkOnline(): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /**
     * Deterministic Unicode script detector: eliminates misclassifications like Malayalam -> Arabic.
     */
    fun detectUnicodeScriptLanguage(text: String): String? {
        val counts = HashMap<String, Int>()
        for (ch in text) {
            val cp = ch.code
            val lang = when (cp) {
                in 0x0D00..0x0D7F -> "ml" // Malayalam
                in 0x0A00..0x0A7F -> "pa" // Punjabi (Gurmukhi)
                in 0x0900..0x097F -> "hi" // Devanagari (Hindi/Marathi)
                in 0x0600..0x06FF, in 0x0750..0x077F -> "ar" // Arabic / Urdu / Persian
                in 0x0B80..0x0BFF -> "ta" // Tamil
                in 0x0C00..0x0C7F -> "te" // Telugu
                in 0x0C80..0x0CFF -> "kn" // Kannada
                in 0x0980..0x09FF -> "bn" // Bengali
                in 0x0A80..0x0AFF -> "gu" // Gujarati
                in 0x3040..0x30FF -> "ja" // Hiragana / Katakana
                in 0xAC00..0xD7AF -> "ko" // Hangul
                in 0x4E00..0x9FFF -> "zh" // CJK
                in 0x0400..0x04FF -> "ru" // Cyrillic
                in 0x0E00..0x0E7F -> "th" // Thai
                in 0x0370..0x03FF -> "el" // Greek
                in 0x0590..0x05FF -> "he" // Hebrew
                else -> null
            }
            if (lang != null) {
                counts[lang] = (counts[lang] ?: 0) + 1
            }
        }
        return counts.maxByOrNull { it.value }?.takeIf { it.value >= 2 }?.key
    }

    private fun normalizeMlKitCode(rawTag: String): String? {
        if (rawTag.isBlank() || rawTag == "und") return null
        val base = rawTag.substringBefore('-').lowercase(Locale.US)
        return TranslateLanguage.fromLanguageTag(base)
    }

    suspend fun refreshDownloadedModels(): Set<String> = withContext(Dispatchers.IO) {
        val codes = runCatching {
            val models = modelManager.getDownloadedModels(TranslateRemoteModel::class.java).await()
            models.map { it.language }.toSet()
        }.getOrDefault(_downloadedLanguages.value)
        _downloadedLanguages.value = codes
        codes
    }

    suspend fun downloadLanguagePack(langCode: String): Result<Unit> = withContext(Dispatchers.IO) {
        val validCode = normalizeMlKitCode(langCode)
            ?: return@withContext Result.failure(IllegalArgumentException("Unsupported offline pack: $langCode"))
        _downloadingLanguages.update { it + validCode }
        try {
            val model = TranslateRemoteModel.Builder(validCode).build()
            val conditions = DownloadConditions.Builder().build()
            modelManager.download(model, conditions).await()
            refreshDownloadedModels()
            Result.success(Unit)
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            _downloadingLanguages.update { it - validCode }
        }
    }

    suspend fun deleteLanguagePack(langCode: String): Result<Unit> = withContext(Dispatchers.IO) {
        val validCode = normalizeMlKitCode(langCode)
            ?: return@withContext Result.failure(IllegalArgumentException("Unsupported offline pack: $langCode"))
        runCatching {
            val model = TranslateRemoteModel.Builder(validCode).build()
            modelManager.deleteDownloadedModel(model).await()
            refreshDownloadedModels()
            Unit
        }
    }

    fun clearTranslationCache() {
        ramCache.clear()
        runCatching {
            cacheDir.listFiles()?.forEach { it.delete() }
        }
    }

    private fun cacheFileForKey(cacheKey: String): File =
        File(cacheDir, "$cacheKey.json")

    private fun loadCachedMap(cacheKey: String, lineCount: Int): Pair<Map<Int, String>, String?>? {
        ramCache["$cacheKey:$lineCount"]?.let { return it }
        val file = cacheFileForKey(cacheKey)
        if (!file.exists() || file.length() <= 0L) return null
        return runCatching {
            val obj = JSONObject(file.readText())
            if (obj.optInt("lineCount", -1) != lineCount) return null
            val linesObj = obj.optJSONObject("lines") ?: return null
            val out = LinkedHashMap<Int, String>()
            val keys = linesObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val idx = k.toIntOrNull() ?: continue
                val txt = linesObj.optString(k)
                if (txt.isNotBlank()) out[idx] = txt
            }
            val res = out to obj.optString("note").ifBlank { null }
            if (ramCache.size > 48) ramCache.clear()
            ramCache["$cacheKey:$lineCount"] = res
            res
        }.getOrNull()
    }

    private fun saveCachedMap(cacheKey: String, lineCount: Int, map: Map<Int, String>, note: String?) {
        if (ramCache.size > 48) ramCache.clear()
        ramCache["$cacheKey:$lineCount"] = map to note
        runCatching {
            val linesObj = JSONObject()
            for ((idx, txt) in map) {
                linesObj.put(idx.toString(), txt)
            }
            val root = JSONObject().apply {
                put("lineCount", lineCount)
                put("note", note.orEmpty())
                put("lines", linesObj)
            }
            cacheFileForKey(cacheKey).writeText(root.toString())
        }
    }

    suspend fun testAiConnection(aiConfig: AiTranslationConfig): Result<String> = withContext(Dispatchers.IO) {
        if (!aiConfig.isConfigured()) {
            return@withContext Result.failure(IllegalArgumentException("Enter an API key first"))
        }
        val testLines = listOf("Zinda hai gar tu", "عياني الشوق")
        translateViaOnlineAi(testLines, "en", aiConfig)
            .map { res ->
                val sample = res.values.firstOrNull().orEmpty()
                "Connected (${aiConfig.resolvedModel()}): \"$sample\""
            }
    }

    /**
     * Translates a full song's lyric lines using:
     *  1) Online Context-Aware AI (when online & BYOK configured) for studio-grade dialect/Malayalam/Hinglish accuracy,
     *  2) Deterministic Unicode script detection + ML Kit On-Device Translation fallback for offline/zero-key mode.
     */
    suspend fun translateLines(
        trackId: Long,
        lines: List<String>,
        targetLanguageCode: String,
        aiConfig: AiTranslationConfig = AiTranslationConfig(),
        trackTitle: String = "",
        trackArtist: String = "",
        forceRefresh: Boolean = false
    ): Result<LyricsTranslationResult> = withContext(Dispatchers.IO) {
        if (lines.isEmpty()) {
            return@withContext Result.success(LyricsTranslationResult(emptyMap(), emptySet(), "No lyric lines to translate"))
        }
        val targetCode = normalizeMlKitCode(targetLanguageCode) ?: TranslateLanguage.ENGLISH
        val targetName = displayNameFor(targetCode)
        val online = isNetworkOnline()
        val useAi = aiConfig.isConfigured()

        val aiCacheKey = LyricsRomanizer.buildCacheKey(
            prefix = "tr_v4",
            trackId = trackId,
            lines = lines,
            targetLang = targetCode,
            providerName = aiConfig.provider.name,
            modelName = aiConfig.resolvedModel(),
            endpointUrl = aiConfig.resolvedBaseUrl(),
            promptVersion = "${LyricsTranslationPolicy.TRANSLATION_PROMPT_VERSION}_${aiConfig.style.id}"
        )
        val mlCacheKey = LyricsRomanizer.buildCacheKey(
            prefix = "tr_v4",
            trackId = trackId,
            lines = lines,
            targetLang = targetCode,
            providerName = "MLKIT",
            modelName = "ondevice",
            endpointUrl = "local",
            promptVersion = "ml_p4"
        )

        // 1. Check AI cache first (cached AI translations work offline forever!)
        if (useAi && !forceRefresh) {
            loadCachedMap(aiCacheKey, lines.size)?.let { (map, note) ->
                return@withContext Result.success(
                    LyricsTranslationResult(map, emptySet(), note ?: "AI Cached -> $targetName", fromCache = true)
                )
            }
        }

        // 2. If online and AI is configured, run whole-song deduplicated context-aware AI translation
        if (useAi && online) {
            val aiRes = translateViaOnlineAi(lines, targetCode, aiConfig, trackTitle, trackArtist)
            if (aiRes.isSuccess) {
                val map = aiRes.getOrThrow()
                val scripts = lines.mapNotNull { detectUnicodeScriptLanguage(it) }.toSet()
                val srcSummary = if (scripts.isNotEmpty()) {
                    scripts.joinToString(" · ") { displayNameFor(it) }
                } else {
                    "Auto"
                }
                val providerShort = aiConfig.provider.label.substringBefore(' ')
                val note = if (map.isEmpty()) {
                    "Already in $targetName"
                } else {
                    "$providerShort AI · $srcSummary -> $targetName"
                }
                saveCachedMap(aiCacheKey, lines.size, map, note)
                return@withContext Result.success(
                    LyricsTranslationResult(
                        translatedByIndex = map,
                        detectedSourceLanguages = scripts,
                        statusNote = note,
                        fromCache = false
                    )
                )
            }
        }

        // 3. Offline / ML Kit Cache hit
        if (!forceRefresh) {
            loadCachedMap(mlCacheKey, lines.size)?.let { (map, note) ->
                return@withContext Result.success(
                    LyricsTranslationResult(map, emptySet(), note ?: "Offline -> $targetName", fromCache = true)
                )
            }
        }

        // 4. Deterministic Unicode Script + ML Kit Language ID per line
        val sourceGroups = LinkedHashMap<String, MutableList<Pair<Int, String>>>()
        val unsupportedScripts = LinkedHashSet<String>()

        for ((idx, rawLine) in lines.withIndex()) {
            val trimmed = rawLine.trim()
            if (trimmed.length < 2) continue

            // First check deterministic Unicode script (100% accurate for Malayalam, Punjabi, Arabic, Hindi, Tamil, etc.)
            val scriptLang = detectUnicodeScriptLanguage(trimmed)
            val detectedLang = if (scriptLang != null) {
                scriptLang
            } else {
                // Latin/other script -> use ML Kit Language ID with high confidence threshold (0.45f)
                val rawTag = runCatching { languageIdentifier.identifyLanguage(trimmed).await() }.getOrNull().orEmpty()
                if (rawTag.isBlank() || rawTag == "und") null
                else rawTag.substringBefore('-').lowercase(Locale.US)
            }

            if (detectedLang == null || detectedLang == targetCode) continue

            val mlKitCode = TranslateLanguage.fromLanguageTag(detectedLang)
            if (mlKitCode == null) {
                unsupportedScripts.add(detectedLang)
                continue
            }
            sourceGroups.getOrPut(mlKitCode) { mutableListOf() }.add(idx to trimmed)
        }

        if (sourceGroups.isEmpty() && unsupportedScripts.isNotEmpty()) {
            val names = unsupportedScripts.joinToString(", ") { displayNameFor(it) }
            return@withContext Result.failure(
                IllegalStateException("$names needs AI translation — add a free Gemini/Groq/OpenRouter key in Settings -> Translation & Languages")
            )
        }

        if (sourceGroups.isEmpty()) {
            saveCachedMap(mlCacheKey, lines.size, emptyMap(), "Already in $targetName")
            return@withContext Result.success(
                LyricsTranslationResult(emptyMap(), emptySet(), "Already in $targetName")
            )
        }

        val downloaded = refreshDownloadedModels()
        val missingPacks = (sourceGroups.keys + targetCode).filter { it !in downloaded }
        if (missingPacks.isNotEmpty() && !online) {
            val names = missingPacks.joinToString(", ") { displayNameFor(it) }
            return@withContext Result.failure(
                IllegalStateException("Offline: download $names pack in Settings -> Translation & Languages")
            )
        }

        val translatedMap = LinkedHashMap<Int, String>()
        val conditions = DownloadConditions.Builder().build()

        for ((srcLang, entries) in sourceGroups) {
            val options = TranslatorOptions.Builder()
                .setSourceLanguage(srcLang)
                .setTargetLanguage(targetCode)
                .build()
            val translator = Translation.getClient(options)
            try {
                translator.downloadModelIfNeeded(conditions).await()
                for ((idx, text) in entries) {
                    val out = runCatching { translator.translate(text).await() }.getOrNull()?.trim()
                    if (!out.isNullOrBlank() && !out.equals(text, ignoreCase = true)) {
                        translatedMap[idx] = out
                    }
                }
            } finally {
                translator.close()
            }
        }

        refreshDownloadedModels()
        val srcNames = sourceGroups.keys.joinToString(" · ") { displayNameFor(it) }
        val extraHint = if (unsupportedScripts.isNotEmpty()) {
            " (${unsupportedScripts.joinToString("/") { displayNameFor(it) }} needs AI key)"
        } else ""
        val note = if (translatedMap.isEmpty()) "Already in $targetName" else "Offline ML Kit (line-by-line) · $srcNames -> $targetName$extraHint"
        saveCachedMap(mlCacheKey, lines.size, translatedMap, note)

        Result.success(
            LyricsTranslationResult(
                translatedByIndex = translatedMap,
                detectedSourceLanguages = sourceGroups.keys,
                statusNote = note
            )
        )
    }

    /**
     * Hybrid offline-first romanization independent of translation:
     * 1) Runs local deterministic romanizer first (Korean Revised Romanization, Japanese Kana Hepburn,
     *    Hindi Devanagari, Punjabi Gurmukhi, Cyrillic) — 100% offline.
     * 2) For context-dependent scripts (Japanese Kanji, Mandarin Hanzi/Pinyin, Arabic/Urdu, Malayalam,
     *    Tamil, etc.), uses cached or live AI-assisted romanization-only fallback when configured.
     */
    suspend fun romanizeLines(
        trackId: Long,
        lines: List<String>,
        aiConfig: AiTranslationConfig = AiTranslationConfig(),
        trackTitle: String = "",
        trackArtist: String = "",
        forceRefresh: Boolean = false
    ): Result<LyricsRomanizationResult> = withContext(Dispatchers.IO) {
        if (lines.isEmpty()) {
            return@withContext Result.success(LyricsRomanizationResult(emptyMap(), emptySet(), "No lyric lines"))
        }

        val romCacheKey = LyricsRomanizer.buildCacheKey(
            prefix = "rom_v1",
            trackId = trackId,
            lines = lines,
            targetLang = "rom",
            providerName = if (aiConfig.isConfigured()) aiConfig.provider.name else "LOCAL",
            modelName = if (aiConfig.isConfigured()) aiConfig.resolvedModel() else "offline",
            endpointUrl = if (aiConfig.isConfigured()) aiConfig.resolvedBaseUrl() else "local",
            promptVersion = "r1"
        )

        if (!forceRefresh) {
            loadCachedMap(romCacheKey, lines.size)?.let { (map, note) ->
                return@withContext Result.success(
                    LyricsRomanizationResult(map, emptySet(), note ?: "Romanization cached", fromCache = true)
                )
            }
        }

        val romanized = LinkedHashMap<Int, String>()
        val scripts = LinkedHashSet<String>()
        val aiNeededIndices = mutableListOf<Int>()

        for ((idx, raw) in lines.withIndex()) {
            val local = LyricsRomanizer.romanizeLineOffline(raw)
            when (local.scriptClass) {
                RomanizationScriptClass.LOCAL_SUPPORTED -> {
                    if (!local.text.isNullOrBlank()) {
                        romanized[idx] = local.text
                        scripts.add(local.scriptTag)
                    }
                }
                RomanizationScriptClass.NEEDS_AI_CONTEXT -> {
                    aiNeededIndices.add(idx)
                    scripts.add(local.scriptTag)
                }
                RomanizationScriptClass.ALREADY_LATIN -> Unit
            }
        }

        var usedAi = false
        if (aiNeededIndices.isNotEmpty() && aiConfig.isConfigured() && isNetworkOnline()) {
            val aiRes = romanizeViaOnlineAi(lines, aiNeededIndices, scripts, aiConfig, trackTitle, trackArtist)
            if (aiRes.isSuccess) {
                romanized.putAll(aiRes.getOrThrow())
                usedAi = true
            }
        }

        if (romanized.isEmpty() && aiNeededIndices.isNotEmpty() && !aiConfig.isConfigured()) {
            val scriptNames = scripts.joinToString(", ") { displayNameFor(it) }
            return@withContext Result.failure(
                IllegalStateException("$scriptNames romanization needs an AI key in Settings -> Translation & Languages")
            )
        }

        val note = when {
            romanized.isEmpty() -> "Lyrics already in Latin script"
            usedAi -> "Romanized (Offline + ${aiConfig.provider.label.substringBefore(' ')} AI)"
            aiNeededIndices.isNotEmpty() -> "Offline romanization (some context scripts need AI)"
            else -> "Offline romanization · ${scripts.joinToString(" · ") { displayNameFor(it) }}"
        }

        saveCachedMap(romCacheKey, lines.size, romanized, note)
        Result.success(
            LyricsRomanizationResult(
                romanizedByIndex = romanized,
                detectedScripts = scripts,
                statusNote = note,
                fromCache = false,
                usedAiFallback = usedAi
            )
        )
    }

    private fun romanizeViaOnlineAi(
        allLines: List<String>,
        targetIndices: List<Int>,
        scripts: Set<String>,
        aiConfig: AiTranslationConfig,
        trackTitle: String,
        trackArtist: String
    ): Result<Map<Int, String>> {
        val batch = LyricsRomanizer.deduplicateLines(allLines, targetIndices)
        if (batch.canonicalLines.isEmpty()) return Result.success(emptyMap())
        val inputJson = JSONObject()
        for ((idx, text) in batch.canonicalLines) {
            inputJson.put(idx.toString(), text)
        }
        val songContext = listOfNotNull(
            trackTitle.takeIf { it.isNotBlank() }?.let { "Title: $it" },
            trackArtist.takeIf { it.isNotBlank() }?.let { "Artist: $it" }
        ).joinToString(" | ")
        val scriptHint = scripts.joinToString(", ") { displayNameFor(it) }.ifBlank { "non-Latin" }

        val systemInstruction = """
            Lyrics romanizer. Output natural Latin phonetic pronunciation ONLY (never translate meaning).
            Conventions: Japanese Hepburn, Mandarin Pinyin, Korean Revised, Indic/Arabic natural phonetic.
            Return ONLY flat JSON {exact_index: romanized_text}. No markdown or extra text.
        """.trimIndent()

        val userPrompt = buildString {
            if (songContext.isNotBlank()) append("Song context ($songContext)\n")
            append("Detected script(s): $scriptHint\n")
            append("Romanize ONLY (do not translate) these indexed lyric lines:\n")
            append(inputJson.toString())
        }

        return runCatching {
            val maxOutTokens = (batch.canonicalLines.size * 34 + 220).coerceIn(320, 2560)
            val rawResponse = dispatchAiRequest(aiConfig, systemInstruction, userPrompt, maxOutTokens)
            val parsedCanonical = parseJsonTranslationMap(rawResponse, allLines)
            LyricsRomanizer.expandDeduplicatedResult(parsedCanonical, batch)
        }
    }

    private fun translateViaOnlineAi(
        lines: List<String>,
        targetCode: String,
        aiConfig: AiTranslationConfig,
        trackTitle: String = "",
        trackArtist: String = ""
    ): Result<Map<Int, String>> {
        val targetName = displayNameFor(targetCode)
        val payload = LyricsTranslationPolicy.buildStructuralDeduplicationPayload(lines)
        if (payload.canonicalLines.isEmpty()) return Result.success(emptyMap())

        val systemInstruction = LyricsTranslationPolicy.buildTranslationSystemPrompt(targetName, aiConfig.style)
        val userPrompt = LyricsTranslationPolicy.buildTranslationUserPrompt(payload, targetName, trackTitle, trackArtist)
        val allowedIds = payload.canonicalLines.keys

        val maxOutTokens = (payload.canonicalLines.size * 38 + 256).coerceIn(384, 3072)
        return runCatching {
            val rawResponse = dispatchAiRequest(aiConfig, systemInstruction, userPrompt, maxOutTokens)
            var validation = LyricsTranslationPolicy.parseAndValidateStructuredResponse(rawResponse, allowedIds, lines)
            if (validation.needsRepairRetry) {
                val repairPrompt = LyricsTranslationPolicy.buildRepairPrompt(rawResponse, allowedIds, targetName)
                val repairedRaw = dispatchAiRequest(aiConfig, systemInstruction, "$userPrompt\n\n$repairPrompt", maxOutTokens)
                validation = LyricsTranslationPolicy.parseAndValidateStructuredResponse(repairedRaw, allowedIds, lines)
            }
            if (validation.isMalformedJson) {
                throw IllegalStateException("AI returned invalid structured translation output")
            }
            LyricsTranslationPolicy.expandToOriginalIndices(validation.validMap, payload)
        }
    }

    private fun readHttpText(conn: HttpURLConnection, isSuccess: Boolean): String {
        val rawStream: InputStream = (if (isSuccess) conn.inputStream else conn.errorStream) ?: return ""
        val decoded = if (conn.contentEncoding.equals("gzip", ignoreCase = true)) {
            GZIPInputStream(rawStream)
        } else {
            rawStream
        }
        return decoded.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    private fun dispatchAiRequest(
        aiConfig: AiTranslationConfig,
        systemInstruction: String,
        userPrompt: String,
        maxOutputTokens: Int = 2048
    ): String = when (aiConfig.provider) {
        AiTranslationProvider.GEMINI -> callGeminiRest(aiConfig, systemInstruction, userPrompt, maxOutputTokens)
        AiTranslationProvider.ANTHROPIC -> callAnthropicRest(aiConfig, systemInstruction, userPrompt, maxOutputTokens)
        else -> callOpenAiCompatibleRest(aiConfig, systemInstruction, userPrompt, maxOutputTokens)
    }

    private fun callAnthropicRest(
        aiConfig: AiTranslationConfig,
        systemInstruction: String,
        userPrompt: String,
        maxOutputTokens: Int
    ): String {
        val base = aiConfig.resolvedBaseUrl()
        val url = URL("$base/messages")
        val body = JSONObject().apply {
            put("model", aiConfig.resolvedModel())
            put("max_tokens", maxOutputTokens)
            put("temperature", 0.15)
            // Structured system block with ephemeral prompt caching (up to 90% cheaper repeat calls)
            put(
                "system",
                JSONArray().put(
                    JSONObject().apply {
                        put("type", "text")
                        put("text", systemInstruction)
                        put("cache_control", JSONObject().put("type", "ephemeral"))
                    }
                )
            )
            put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", userPrompt)))
        }
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 12_000
            readTimeout = 30_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept-Encoding", "gzip")
            setRequestProperty("x-api-key", aiConfig.apiKey.trim())
            setRequestProperty("anthropic-version", "2023-06-01")
        }
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val respText = readHttpText(conn, code in 200..299)
            if (code !in 200..299) throw IllegalStateException("Anthropic HTTP $code")
            val root = JSONObject(respText)
            val content = root.optJSONArray("content")?.takeIf { it.length() > 0 }
                ?: throw IllegalStateException("Empty Anthropic response")
            return content.getJSONObject(0).getString("text")
        } finally {
            conn.disconnect()
        }
    }

    private fun callGeminiRest(
        aiConfig: AiTranslationConfig,
        systemInstruction: String,
        userPrompt: String,
        maxOutputTokens: Int
    ): String {
        val base = aiConfig.resolvedBaseUrl()
        val model = aiConfig.resolvedModel()
        val url = URL("$base/models/$model:generateContent?key=${aiConfig.apiKey.trim()}")
        val lowerModel = model.lowercase(Locale.US)
        val genConfig = JSONObject().apply {
            // Gemini 3.5 Flash-Lite ignores custom temperature; keep temperature for other models
            if (!lowerModel.startsWith("gemini-3.5-flash-lite")) {
                put("temperature", 0.15)
            }
            put("maxOutputTokens", maxOutputTokens)
            put("responseMimeType", "application/json")
            // 2026 Gemini thinking controls:
            // - Gemini 3.5 Flash-Lite / 3.1 Flash-Lite / 3.6 Flash / 3 Flash support MINIMAL
            // - Gemini 3.8 Flash / 3.7 Flash / 3.1 Pro / Gemini 4.x require LOW (MINIMAL returns HTTP 400)
            // - Legacy Gemini 2.5 Flash-Lite uses thinkingBudget: 0
            when {
                lowerModel.contains("3.5-flash-lite") ||
                    lowerModel.contains("3.1-flash-lite") ||
                    lowerModel.contains("3.6-flash") ||
                    lowerModel.contains("3-flash") -> {
                    put("thinkingConfig", JSONObject().put("thinkingLevel", "MINIMAL"))
                }
                lowerModel.contains("3.8-flash") ||
                    lowerModel.contains("3.7-flash") ||
                    lowerModel.contains("3.1-pro") ||
                    lowerModel.startsWith("gemini-4") -> {
                    put("thinkingConfig", JSONObject().put("thinkingLevel", "LOW"))
                }
                lowerModel.contains("2.5-flash-lite") -> {
                    put("thinkingConfig", JSONObject().put("thinkingBudget", 0))
                }
            }
        }
        val body = JSONObject().apply {
            put("systemInstruction", JSONObject().apply {
                put("parts", JSONArray().put(JSONObject().put("text", systemInstruction)))
            })
            put("contents", JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", userPrompt)))
            }))
            put("generationConfig", genConfig)
        }
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 12_000
            readTimeout = 30_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept-Encoding", "gzip")
        }
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val respText = readHttpText(conn, code in 200..299)
            if (code !in 200..299) throw IllegalStateException("Gemini HTTP $code: ${respText.take(180)}")
            val root = JSONObject(respText)
            val candidates = root.optJSONArray("candidates")?.takeIf { it.length() > 0 } ?: throw IllegalStateException("Empty Gemini response")
            val parts = candidates.getJSONObject(0).getJSONObject("content").getJSONArray("parts")
            return parts.getJSONObject(0).getString("text")
        } finally {
            conn.disconnect()
        }
    }

    private fun callOpenAiCompatibleRest(
        aiConfig: AiTranslationConfig,
        systemInstruction: String,
        userPrompt: String,
        maxOutputTokens: Int
    ): String {
        val base = aiConfig.resolvedBaseUrl()
        val url = URL("$base/chat/completions")
        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", systemInstruction))
            .put(JSONObject().put("role", "user").put("content", userPrompt))
        val resolvedModel = aiConfig.resolvedModel()
        val lowerModel = resolvedModel.lowercase(Locale.US)
        val body = JSONObject().apply {
            put("model", resolvedModel)
            put("temperature", 0.15)
            // Groq deprecated max_tokens in favor of max_completion_tokens
            if (aiConfig.provider == AiTranslationProvider.GROQ) {
                put("max_completion_tokens", maxOutputTokens)
                // Cap reasoning tokens on Groq reasoning models without sending unsupported params to Llama
                when {
                    lowerModel.contains("gpt-oss") -> {
                        put("reasoning_effort", "low")
                        put("reasoning_format", "hidden")
                    }
                    lowerModel.contains("qwen3") -> {
                        put("reasoning_effort", "none")
                        put("reasoning_format", "hidden")
                    }
                }
            } else {
                put("max_tokens", maxOutputTokens)
            }
            put("messages", messages)
            if (aiConfig.provider != AiTranslationProvider.CUSTOM_OPENAI) {
                put("response_format", JSONObject().put("type", "json_object"))
            }
        }
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 12_000
            readTimeout = 30_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept-Encoding", "gzip")
            if (aiConfig.apiKey.trim().isNotBlank()) {
                setRequestProperty("Authorization", "Bearer ${aiConfig.apiKey.trim()}")
            }
            if (aiConfig.provider == AiTranslationProvider.OPENROUTER) {
                setRequestProperty("HTTP-Referer", "https://vinchord.app")
                setRequestProperty("X-Title", "VinChord")
            }
        }
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val respText = readHttpText(conn, code in 200..299)
            if (code !in 200..299) throw IllegalStateException("AI HTTP $code: ${respText.take(180)}")
            val root = JSONObject(respText)
            val choices = root.optJSONArray("choices")?.takeIf { it.length() > 0 } ?: throw IllegalStateException("Empty AI response")
            return choices.getJSONObject(0).getJSONObject("message").getString("content")
        } finally {
            conn.disconnect()
        }
    }

    private fun parseJsonTranslationMap(raw: String, originalLines: List<String>): Map<Int, String> {
        var cleaned = raw.trim()
        if (cleaned.startsWith("```")) {
            cleaned = cleaned.substringAfter('\n').substringBeforeLast("```").trim()
        }
        val firstBrace = cleaned.indexOf('{')
        val lastBrace = cleaned.lastIndexOf('}')
        if (firstBrace >= 0 && lastBrace > firstBrace) {
            cleaned = cleaned.substring(firstBrace, lastBrace + 1)
        }
        val obj = JSONObject(cleaned)
        val out = LinkedHashMap<Int, String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val idx = k.toIntOrNull() ?: continue
            if (idx !in originalLines.indices) continue
            val tr = obj.optString(k).trim()
            if (tr.isNotBlank() && !tr.equals(originalLines[idx].trim(), ignoreCase = true)) {
                out[idx] = tr
            }
        }
        return out
    }
}

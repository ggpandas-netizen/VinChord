package com.vinchord.player.ui.settings

import com.vinchord.player.ui.theme.vinylBouncyTouch
import android.app.LocaleManager
import com.vinchord.player.ui.components.DownloadProgressMorphButton
import com.vinchord.player.ui.components.DownloadMorphPhase
import com.vinchord.player.ui.components.ToggleSquashSwitch
import android.os.Build
import android.os.LocaleList
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Button
import com.vinchord.player.ui.components.VinylSpinLoader
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.vinchord.player.ui.components.FluidCursorOutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.vinchord.player.data.local.AiTranslationProvider
import com.vinchord.player.lyrics.AiTranslationConfig
import com.vinchord.player.lyrics.LyricsTranslationManager
import com.vinchord.player.lyrics.LyricsTranslationStyle
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LanguageSettingsPage(
    preferredLanguageCode: String,
    autoTranslateLyrics: Boolean,
    autoRomanizeLyrics: Boolean = false,
    aiConfig: AiTranslationConfig,
    translationManager: LyricsTranslationManager,
    onSelectPreferredLanguage: (String) -> Unit,
    onToggleAutoTranslate: (Boolean) -> Unit,
    onToggleAutoRomanize: (Boolean) -> Unit = {},
    onSaveAiConfig: (AiTranslationConfig) -> Unit,
    onOpenOfflinePacks: (() -> Unit)? = null
) {
    val accent = LocalVinylDynamicAccent.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val downloaded by translationManager.downloadedLanguages.collectAsStateWithLifecycle()
    val downloading by translationManager.downloadingLanguages.collectAsStateWithLifecycle()

    var filterQuery by remember { mutableStateOf("") }
    var statusText by remember { mutableStateOf<String?>(null) }
    var showClearCacheConfirm by remember { mutableStateOf(false) }

    // Online AI BYOK editor state
    var selectedProvider by remember(aiConfig.provider) { mutableStateOf(aiConfig.provider) }
    var selectedStyle by remember(aiConfig.style) { mutableStateOf(aiConfig.style) }
    var apiKeyInput by remember(aiConfig.apiKey) { mutableStateOf(aiConfig.apiKey) }
    var modelInput by remember(aiConfig.model, aiConfig.provider) {
        mutableStateOf(aiConfig.model.ifBlank { aiConfig.provider.defaultModel })
    }
    var customUrlInput by remember(aiConfig.customBaseUrl) {
        mutableStateOf(aiConfig.customBaseUrl.ifBlank { AiTranslationProvider.CUSTOM_OPENAI.defaultBaseUrl })
    }
    var testingAi by remember { mutableStateOf(false) }
    var aiStatus by remember { mutableStateOf<String?>(null) }
    var aiStatusIsError by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        translationManager.refreshDownloadedModels()
    }

    val filteredLanguages = remember(filterQuery, translationManager.supportedLanguages) {
        val q = filterQuery.trim().lowercase()
        if (q.isEmpty()) translationManager.supportedLanguages
        else translationManager.supportedLanguages.filter {
            it.displayName.lowercase().contains(q) ||
                it.nativeName.lowercase().contains(q) ||
                it.code.lowercase().contains(q)
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Online Small AI Lyrics Translation (Free BYOK: Gemini / Groq / OpenRouter / Ollama)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                    Text(
                        text = "Online AI Translation (Free BYOK)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(
                    text = "Reads the entire song in context for accurate translation of dialects (Moroccan Darija, Malayalam, Punjabi, Romanized Hinglish) and poetry. Falls back to Offline ML Kit automatically when offline.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AiTranslationProvider.entries.forEach { p ->
                        FilterChip(
                            selected = selectedProvider == p,
                            onClick = {
                                selectedProvider = p
                                modelInput = p.defaultModel
                                if (p == AiTranslationProvider.NONE) {
                                    onSaveAiConfig(AiTranslationConfig(provider = AiTranslationProvider.NONE))
                                    aiStatus = "Switched to Offline ML Kit Only"
                                    aiStatusIsError = false
                                }
                            },
                            label = { Text(p.label) }
                        )
                    }
                }

                if (selectedProvider != AiTranslationProvider.NONE) {
                    if (selectedProvider == AiTranslationProvider.CUSTOM_OPENAI) {
                        FluidCursorOutlinedTextField(
                            value = customUrlInput,
                            onValueChange = { customUrlInput = it },
                            label = { Text("OpenAI-Compatible Base URL (e.g. http://192.168.1.10:11434/v1)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    FluidCursorOutlinedTextField(
                        value = apiKeyInput,
                        onValueChange = { apiKeyInput = it },
                        label = {
                            Text(
                                when (selectedProvider) {
                                    AiTranslationProvider.GEMINI -> "Google AI Studio API Key (Free)"
                                    AiTranslationProvider.GROQ -> "Groq API Key (Free)"
                                    AiTranslationProvider.OPENROUTER -> "OpenRouter API Key (Free)"
                                    AiTranslationProvider.ANTHROPIC -> "Anthropic API Key"
                                    else -> "API Key (optional for local Ollama)"
                                }
                            )
                        },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    FluidCursorOutlinedTextField(
                        value = modelInput,
                        onValueChange = { modelInput = it },
                        label = { Text("Model ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (selectedProvider.recommendedModels.size > 1) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            selectedProvider.recommendedModels.forEach { presetModel ->
                                FilterChip(
                                    selected = modelInput.trim() == presetModel,
                                    onClick = { modelInput = presetModel },
                                    label = { Text(presetModel, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                    }

                    Text(
                        text = "Translation Style",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        LyricsTranslationStyle.entries.forEach { st ->
                            FilterChip(
                                selected = selectedStyle == st,
                                onClick = {
                                    selectedStyle = st
                                    onSaveAiConfig(
                                        aiConfig.copy(
                                            provider = selectedProvider,
                                            apiKey = apiKeyInput.trim(),
                                            model = modelInput.trim().ifBlank { selectedProvider.defaultModel },
                                            customBaseUrl = if (selectedProvider == AiTranslationProvider.CUSTOM_OPENAI) customUrlInput.trim() else "",
                                            style = st
                                        )
                                    )
                                },
                                label = { Text(st.label) }
                            )
                        }
                    }
                    Text(
                        text = selectedStyle.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Privacy: Lyric lines are sent to your chosen AI provider only when online translation is requested. Your API key is never written to logs or cache keys.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.76f)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            enabled = !testingAi,
                            onClick = {
                                val nextCfg = AiTranslationConfig(
                                    provider = selectedProvider,
                                    apiKey = apiKeyInput.trim(),
                                    model = modelInput.trim().ifBlank { selectedProvider.defaultModel },
                                    customBaseUrl = if (selectedProvider == AiTranslationProvider.CUSTOM_OPENAI) customUrlInput.trim() else "",
                                    style = selectedStyle
                                )
                                onSaveAiConfig(nextCfg)
                                scope.launch {
                                    testingAi = true
                                    aiStatus = "Testing AI translation..."
                                    aiStatusIsError = false
                                    translationManager.testAiConnection(nextCfg)
                                        .onSuccess { msg ->
                                            aiStatus = msg
                                            aiStatusIsError = false
                                        }
                                        .onFailure { err ->
                                            aiStatus = "Saved key, test failed: ${err.message ?: "network error"}"
                                            aiStatusIsError = true
                                        }
                                    testingAi = false
                                }
                            }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                        ) {
                            if (testingAi) {
                                VinylSpinLoader(size = 16.dp, accentColor = MaterialTheme.colorScheme.onPrimary)
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            Text(if (testingAi) "Testing..." else "Save & Test AI")
                        }
                    }
                }

                if (aiStatus != null) {
                    Text(
                        text = aiStatus.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = if (aiStatusIsError) MaterialTheme.colorScheme.error else accent
                    )
                }
            }
        }

        // 2. Preferred App & Translation Language Card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Translate, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                    Text(
                        text = "Preferred Language",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(
                    text = "Lyrics in other languages will translate into this language. Lines already in your chosen language are skipped automatically.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    translationManager.supportedLanguages.take(12).forEach { lang ->
                        val selected = preferredLanguageCode.equals(lang.code, ignoreCase = true)
                        FilterChip(
                            selected = selected,
                            onClick = {
                                onSelectPreferredLanguage(lang.code)
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    runCatching {
                                        val lm = context.getSystemService(LocaleManager::class.java)
                                        lm?.applicationLocales = LocaleList.forLanguageTags(lang.code)
                                    }
                                }
                                statusText = "Preferred language set to ${lang.displayName}"
                            },
                            label = { Text("${lang.displayName} (${lang.code.uppercase()})") }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Auto-Translate Foreign Lyrics",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Automatically show subtle translations when opening Lyrics",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    ToggleSquashSwitch(
                        checked = autoTranslateLyrics,
                        onCheckedChange = onToggleAutoTranslate
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Auto-Romanize Non-Latin Lyrics",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Offline-first romanization (Korean, Japanese Kana, Hindi, Punjabi, Cyrillic) + AI fallback",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    ToggleSquashSwitch(
                        checked = autoRomanizeLyrics,
                        onCheckedChange = onToggleAutoRomanize
                    )
                }
            }
        }

        // 3. Offline Language Packs (5.3)
        if (onOpenOfflinePacks != null) {
            Surface(
                onClick = onOpenOfflinePacks,
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Offline Language Packs",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${downloaded.size} downloaded · ~30 MB each · Manage offline ML Kit packs",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = Icons.Default.Download,
                        contentDescription = "Open Offline Language Packs",
                        tint = accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun OfflineLanguagePacksPage(
    preferredLanguageCode: String,
    translationManager: LyricsTranslationManager,
    onSelectPreferredLanguage: (String) -> Unit
) {
    val accent = LocalVinylDynamicAccent.current
    val scope = rememberCoroutineScope()
    val downloaded by translationManager.downloadedLanguages.collectAsStateWithLifecycle()
    val downloading by translationManager.downloadingLanguages.collectAsStateWithLifecycle()
    var filterQuery by remember { mutableStateOf("") }
    var statusText by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        translationManager.refreshDownloadedModels()
    }

    val filteredLanguages = remember(filterQuery) {
        val q = filterQuery.trim().lowercase()
        if (q.isEmpty()) translationManager.supportedLanguages
        else translationManager.supportedLanguages.filter {
            it.displayName.lowercase().contains(q) ||
                it.nativeName.lowercase().contains(q) ||
                it.code.lowercase().contains(q)
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Offline Language Packs",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${downloaded.size} downloaded · ~30 MB each · 100% offline fallback (clear caches in Accounts & Data → Cache & Storage)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                FluidCursorOutlinedTextField(
                    value = filterQuery,
                    onValueChange = { filterQuery = it },
                    placeholder = { Text("Search languages (Hindi, Japanese, Spanish...)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (statusText != null) {
                    Text(
                        text = statusText.orEmpty(),
                        style = MaterialTheme.typography.labelMedium,
                        color = accent,
                        fontWeight = FontWeight.Medium
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    filteredLanguages.forEach { lang ->
                        val isDl = lang.code in downloaded
                        val isBusy = lang.code in downloading
                        val isPreferred = preferredLanguageCode.equals(lang.code, ignoreCase = true)
                        Surface(
                            onClick = {
                                onSelectPreferredLanguage(lang.code)
                                statusText = "Preferred language set to ${lang.displayName}"
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = if (isPreferred) accent.copy(alpha = 0.14f)
                            else MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isPreferred) "${lang.displayName} · Default" else lang.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = if (isPreferred) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (isPreferred) accent else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "${lang.nativeName} · ${lang.code.uppercase()}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                DownloadProgressMorphButton(
                                    phase = when {
                                        isBusy -> DownloadMorphPhase.DOWNLOADING
                                        isDl -> DownloadMorphPhase.DONE
                                        else -> DownloadMorphPhase.IDLE
                                    },
                                    idleLabel = "Download ${lang.displayName} pack",
                                    doneLabel = "Downloaded",
                                    progress = null,
                                    accentColor = accent,
                                    compact = true,
                                    onClick = {
                                        scope.launch {
                                            statusText = "Downloading ${lang.displayName} pack..."
                                            translationManager.downloadLanguagePack(lang.code)
                                                .onSuccess { statusText = "Downloaded ${lang.displayName} for offline use" }
                                                .onFailure { err ->
                                                    statusText = "Download failed: ${err.message ?: "check internet"}"
                                                }
                                        }
                                    }
                                )
                                if (isDl && !isBusy) {
                                    IconButton(
                                        onClick = {
                                            scope.launch {
                                                translationManager.deleteLanguagePack(lang.code)
                                                    .onSuccess { statusText = "Removed ${lang.displayName} offline pack" }
                                                    .onFailure { statusText = "Failed to remove ${lang.displayName}" }
                                            }
                                        },
                                        modifier = Modifier.size(34.dp).vinylBouncyTouch(pressedScale = 0.88f)
                                    ) {
                                        Icon(Icons.Default.Delete, contentDescription = "Remove pack", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

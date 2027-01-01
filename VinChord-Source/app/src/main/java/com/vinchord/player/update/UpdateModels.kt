package com.vinchord.player.update

import android.os.Build
import org.json.JSONObject
import java.net.URI

data class UpdateApkVariant(
    val abi: String,
    val apkUrl: String,
    val sha256: String,
    val sizeBytes: Long
)

data class UpdateSourceArchive(
    val url: String,
    val sha256: String
)

enum class UpdateChannel(
    val id: String,
    val label: String,
    val subtitle: String
) {
    STABLE(
        id = "stable",
        label = "Stable",
        subtitle = "Verified public releases only"
    ),
    BETA(
        id = "beta",
        label = "Beta",
        subtitle = "Early pre-releases plus newer Stable builds"
    );

    companion object {
        fun fromId(raw: String?): UpdateChannel = when (raw?.trim()?.lowercase()) {
            "beta" -> BETA
            else -> STABLE
        }
    }
}

data class UpdateManifest(
    val schemaVersion: Int = 1,
    val applicationId: String,
    val channel: UpdateChannel,
    val versionName: String,
    val versionCode: Int,
    val minSupportedVersionCode: Int,
    val apkFileName: String,
    val apkUrl: String,
    val apkSha256: String,
    val apkSizeBytes: Long,
    val releaseNotes: String,
    val mandatory: Boolean,
    val releaseTag: String,
    val publishedAt: String,
    val releaseUrl: String,
    val selectedAbi: String = "",
    val variants: Map<String, UpdateApkVariant> = emptyMap(),
    val sourceArchive: UpdateSourceArchive? = null
) {
    fun toJson(): String = JSONObject().apply {
        put("schemaVersion", schemaVersion)
        put("appId", applicationId)
        put("channel", channel.id)
        put("versionName", versionName)
        put("versionCode", versionCode)
        put("minSupportedVersionCode", minSupportedVersionCode)
        put("apkFileName", apkFileName)
        put("apkUrl", apkUrl)
        put("sha256", apkSha256)
        put("size", apkSizeBytes)
        put("releaseNotes", releaseNotes)
        put("mandatory", mandatory)
        put("releaseTag", releaseTag)
        put("publishedAt", publishedAt)
        put("releaseUrl", releaseUrl)
        if (selectedAbi.isNotBlank()) {
            put("selectedAbi", selectedAbi)
        }
        if (sourceArchive != null) {
            put(
                "source",
                JSONObject().apply {
                    put("url", sourceArchive.url)
                    put("sha256", sourceArchive.sha256)
                }
            )
        }
        if (variants.isNotEmpty()) {
            val variantsObj = JSONObject()
            for ((abi, variant) in variants) {
                variantsObj.put(
                    abi,
                    JSONObject().apply {
                        put("apkUrl", variant.apkUrl)
                        put("sha256", variant.sha256)
                        put("size", variant.sizeBytes)
                    }
                )
            }
            put("variants", variantsObj)
        }
    }.toString()

    companion object {
        private val sha256Regex = Regex("^[0-9a-f]{64}$")

        internal fun isValidHttpsUrl(raw: String): Boolean {
            if (raw.isBlank() || raw.any { it.isWhitespace() }) return false
            val uri = runCatching { URI(raw) }.getOrNull() ?: return false
            return uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
        }

        private fun inferApkFileName(apkUrl: String, versionName: String, versionCode: Int): String {
            val fromPath = runCatching {
                URI(apkUrl).path
                    ?.substringAfterLast('/')
                    ?.trim()
                    ?.takeIf { it.endsWith(".apk", ignoreCase = true) && it.length > 4 }
            }.getOrNull()
            return fromPath ?: "VinChord-v$versionName-code$versionCode-release.apk"
        }

        internal const val UNSUPPORTED_ABI_REASON_PREFIX = "unsupported device ABI"

        fun defaultSupportedAbis(): List<String> {
            val abis = runCatching { Build.SUPPORTED_ABIS?.toList() }.getOrNull()
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
            return if (!abis.isNullOrEmpty()) abis else listOf("arm64-v8a", "armeabi-v7a")
        }

        /**
         * Selects the highest-priority compatible ABI variant according to Android's Build.SUPPORTED_ABIS order.
         */
        fun selectCompatibleVariant(
            variants: Map<String, UpdateApkVariant>,
            supportedAbis: List<String> = defaultSupportedAbis()
        ): UpdateApkVariant? {
            if (variants.isEmpty() || supportedAbis.isEmpty()) return null
            for (abi in supportedAbis) {
                val normalized = abi.trim()
                if (normalized.isEmpty()) continue
                val exact = variants[normalized]
                if (exact != null) return exact
            }
            return null
        }

        fun fromJson(
            raw: String,
            expectedApplicationId: String = UpdateVersionLogic.PRODUCTION_APPLICATION_ID,
            supportedAbis: List<String> = defaultSupportedAbis()
        ): UpdateManifest? = parseWithReason(raw, expectedApplicationId, supportedAbis).first

        fun parseWithReason(
            raw: String,
            expectedApplicationId: String = UpdateVersionLogic.PRODUCTION_APPLICATION_ID,
            supportedAbis: List<String> = defaultSupportedAbis()
        ): Pair<UpdateManifest?, String?> {
            if (raw.isBlank()) return null to "empty response"
            val obj = runCatching { JSONObject(raw) }.getOrNull()
                ?: return null to "malformed JSON"

            val appId = obj.optString("appId").trim()
                .ifEmpty { obj.optString("applicationId").trim() }
            if (appId.isEmpty() || appId != expectedApplicationId) return null to "appId mismatch"

            val channelRaw = obj.optString("channel").trim().lowercase()
            if (channelRaw != "stable" && channelRaw != "beta") return null to "invalid channel"

            val versionName = obj.optString("versionName").trim()
            if (versionName.isEmpty()) return null to "missing versionName"

            val versionCode = obj.optInt("versionCode", -1)
            if (versionCode <= 0) return null to "invalid versionCode"

            val minSupported = if (obj.has("minSupportedVersionCode") && !obj.isNull("minSupportedVersionCode")) {
                val parsedMin = obj.optInt("minSupportedVersionCode", -1)
                if (parsedMin < 0) return null to "invalid minSupportedVersionCode"
                parsedMin
            } else {
                1
            }

            val releaseTag = obj.optString("releaseTag").trim()
            if (releaseTag.isEmpty()) return null to "missing releaseTag"

            val releaseUrl = obj.optString("releaseUrl").trim()
            if (!isValidHttpsUrl(releaseUrl)) return null to "invalid releaseUrl"

            // Optional source archive metadata (schema v2+)
            val sourceArchive = obj.optJSONObject("source")?.let { srcObj ->
                val srcUrl = srcObj.optString("url").trim()
                val srcSha = srcObj.optString("sha256").trim().lowercase()
                if (!isValidHttpsUrl(srcUrl)) return null to "invalid source.url"
                if (!sha256Regex.matches(srcSha)) return null to "invalid source.sha256"
                UpdateSourceArchive(url = srcUrl, sha256 = srcSha)
            }

            // Architecture-aware variants map (schema v2+) with legacy v1 top-level fallback
            val parsedVariants = linkedMapOf<String, UpdateApkVariant>()
            val hasVariantsField = obj.has("variants") && !obj.isNull("variants")
            if (hasVariantsField) {
                val variantsObj = obj.optJSONObject("variants")
                    ?: return null to "invalid variants object"
                val keys = variantsObj.keys()
                while (keys.hasNext()) {
                    val abiKey = keys.next().trim()
                    if (abiKey.isEmpty()) continue
                    val vObj = variantsObj.optJSONObject(abiKey)
                        ?: return null to "invalid variant entry for $abiKey"
                    val vUrl = vObj.optString("apkUrl").trim()
                    if (!isValidHttpsUrl(vUrl)) return null to "invalid apkUrl for $abiKey"
                    val vSha = vObj.optString("sha256").trim()
                        .ifEmpty { vObj.optString("apkSha256").trim() }
                        .lowercase()
                    if (!sha256Regex.matches(vSha)) return null to "invalid sha256 for $abiKey"
                    val vSize = if (vObj.has("size") && !vObj.isNull("size")) {
                        vObj.optLong("size", -1L)
                    } else {
                        vObj.optLong("apkSizeBytes", -1L)
                    }
                    if (vSize <= 0L) return null to "invalid size for $abiKey"
                    parsedVariants[abiKey] = UpdateApkVariant(
                        abi = abiKey,
                        apkUrl = vUrl,
                        sha256 = vSha,
                        sizeBytes = vSize
                    )
                }
                if (parsedVariants.isEmpty()) return null to "empty variants map"
            }

            val selectedAbi: String
            val apkUrl: String
            val apkSha256: String
            val apkSizeBytes: Long
            if (parsedVariants.isNotEmpty()) {
                val matched = selectCompatibleVariant(parsedVariants, supportedAbis)
                    ?: return null to "$UNSUPPORTED_ABI_REASON_PREFIX (${supportedAbis.joinToString(", ")})"
                selectedAbi = matched.abi
                apkUrl = matched.apkUrl
                apkSha256 = matched.sha256
                apkSizeBytes = matched.sizeBytes
            } else {
                selectedAbi = obj.optString("selectedAbi").trim()
                apkUrl = obj.optString("apkUrl").trim()
                if (!isValidHttpsUrl(apkUrl)) return null to "invalid apkUrl"

                apkSha256 = obj.optString("sha256").trim()
                    .ifEmpty { obj.optString("apkSha256").trim() }
                    .lowercase()
                if (!sha256Regex.matches(apkSha256)) return null to "invalid sha256"

                apkSizeBytes = if (obj.has("size") && !obj.isNull("size")) {
                    obj.optLong("size", -1L)
                } else {
                    obj.optLong("apkSizeBytes", -1L)
                }
                if (apkSizeBytes <= 0L) return null to "invalid size"
            }

            val releaseNotes = obj.optString("releaseNotes").trim()
            val mandatory = obj.optBoolean("mandatory", false)
            val publishedAt = obj.optString("publishedAt").trim()
            val apkFileName = if (parsedVariants.isNotEmpty()) {
                inferApkFileName(apkUrl, versionName, versionCode)
            } else {
                obj.optString("apkFileName").trim()
                    .ifEmpty { inferApkFileName(apkUrl, versionName, versionCode) }
            }

            return UpdateManifest(
                schemaVersion = obj.optInt("schemaVersion", if (parsedVariants.isNotEmpty()) 2 else 1),
                applicationId = appId,
                channel = UpdateChannel.fromId(channelRaw),
                versionName = versionName,
                versionCode = versionCode,
                minSupportedVersionCode = minSupported,
                apkFileName = apkFileName,
                apkUrl = apkUrl,
                apkSha256 = apkSha256,
                apkSizeBytes = apkSizeBytes,
                releaseNotes = releaseNotes,
                mandatory = mandatory,
                releaseTag = releaseTag,
                publishedAt = publishedAt,
                releaseUrl = releaseUrl,
                selectedAbi = selectedAbi,
                variants = parsedVariants,
                sourceArchive = sourceArchive
            ) to null
        }
    }
}

sealed interface UpdateCheckResult {
    data object Idle : UpdateCheckResult
    data object Checking : UpdateCheckResult
    data class UpToDate(val checkedAtMs: Long, val currentManifest: UpdateManifest? = null) : UpdateCheckResult
    data class UpdateAvailable(
        val manifest: UpdateManifest,
        val fromCache: Boolean = false
    ) : UpdateCheckResult
    data class IncompatibleNewerInstalled(
        val installedVersionCode: Int,
        val latestChannelVersionCode: Int,
        val channel: UpdateChannel
    ) : UpdateCheckResult
    data class UnsupportedMinVersion(
        val installedVersionCode: Int,
        val minSupportedVersionCode: Int,
        val releaseUrl: String
    ) : UpdateCheckResult
    data object DebugBuildBlocked : UpdateCheckResult
    data class Error(
        val title: String,
        val message: String,
        val retryable: Boolean = true
    ) : UpdateCheckResult
}

data class ApkVerificationResult(
    val valid: Boolean,
    val sizeMatched: Boolean = false,
    val sha256Matched: Boolean,
    val packageIdMatched: Boolean,
    val versionNewer: Boolean,
    val signatureMatched: Boolean,
    val structurallyValid: Boolean,
    val failureReason: String? = null
)

sealed interface UpdateDownloadState {
    data object Idle : UpdateDownloadState
    data class Downloading(
        val bytesDownloaded: Long,
        val totalBytes: Long,
        val fileName: String
    ) : UpdateDownloadState {
        val progress: Float
            get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
    }
    data class Verifying(val fileName: String) : UpdateDownloadState
    data class ReadyToInstall(
        val filePath: String,
        val manifest: UpdateManifest,
        val verification: ApkVerificationResult
    ) : UpdateDownloadState
    data class Error(
        val message: String,
        val canRetry: Boolean = true
    ) : UpdateDownloadState
}

sealed interface UpdateInstallState {
    data object Idle : UpdateInstallState
    data object NeedsUnknownSourcesPermission : UpdateInstallState
    data object LaunchingInstaller : UpdateInstallState
    data object Cancelled : UpdateInstallState
    data class Error(val message: String) : UpdateInstallState
}

data class UpdateUiState(
    val installedVersionName: String,
    val installedVersionCode: Int,
    val isDebugBuild: Boolean,
    val selectedChannel: UpdateChannel = UpdateChannel.STABLE,
    val lastSuccessfulCheckMs: Long = 0L,
    val checkResult: UpdateCheckResult = UpdateCheckResult.Idle,
    val downloadState: UpdateDownloadState = UpdateDownloadState.Idle,
    val installState: UpdateInstallState = UpdateInstallState.Idle,
    val changelogEntries: List<ChangelogEntry> = emptyList()
)

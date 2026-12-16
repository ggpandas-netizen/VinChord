package com.vinchord.player.update

import org.json.JSONObject
import java.net.URI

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
    val releaseUrl: String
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

        fun fromJson(
            raw: String,
            expectedApplicationId: String = UpdateVersionLogic.PRODUCTION_APPLICATION_ID
        ): UpdateManifest? = parseWithReason(raw, expectedApplicationId).first

        fun parseWithReason(
            raw: String,
            expectedApplicationId: String = UpdateVersionLogic.PRODUCTION_APPLICATION_ID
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

            val apkUrl = obj.optString("apkUrl").trim()
            if (!isValidHttpsUrl(apkUrl)) return null to "invalid apkUrl"

            val apkSha256 = obj.optString("sha256").trim()
                .ifEmpty { obj.optString("apkSha256").trim() }
                .lowercase()
            if (!sha256Regex.matches(apkSha256)) return null to "invalid sha256"

            val apkSizeBytes = if (obj.has("size") && !obj.isNull("size")) {
                obj.optLong("size", -1L)
            } else {
                obj.optLong("apkSizeBytes", -1L)
            }
            if (apkSizeBytes <= 0L) return null to "invalid size"

            val releaseTag = obj.optString("releaseTag").trim()
            if (releaseTag.isEmpty()) return null to "missing releaseTag"

            val releaseUrl = obj.optString("releaseUrl").trim()
            if (!isValidHttpsUrl(releaseUrl)) return null to "invalid releaseUrl"

            val releaseNotes = obj.optString("releaseNotes").trim()
            val mandatory = obj.optBoolean("mandatory", false)
            val publishedAt = obj.optString("publishedAt").trim()
            val apkFileName = obj.optString("apkFileName").trim()
                .ifEmpty { inferApkFileName(apkUrl, versionName, versionCode) }

            return UpdateManifest(
                schemaVersion = obj.optInt("schemaVersion", 1),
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
                releaseUrl = releaseUrl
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

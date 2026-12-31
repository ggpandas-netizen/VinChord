package com.vinchord.player.update

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import com.vinchord.player.network.VinChordHttpClient
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Pure, unit-testable release selection, channel filtering, downgrade protection,
 * and cooldown rules shared by app-launch checks, manual checks, and WorkManager.
 */
object UpdateVersionLogic {
    const val PRODUCTION_APPLICATION_ID = "com.vinchord.player"
    const val LAUNCH_COOLDOWN_MS = 30L * 60L * 1000L // 30 minutes

    fun isWithinCooldown(lastSuccessfulCheckMs: Long, nowMs: Long, cooldownMs: Long = LAUNCH_COOLDOWN_MS): Boolean {
        if (lastSuccessfulCheckMs <= 0L) return false
        val elapsed = nowMs - lastSuccessfulCheckMs
        return elapsed in 0 until cooldownMs
    }

    fun isEligibleChannel(selectedChannel: UpdateChannel, manifestChannel: UpdateChannel): Boolean = when (selectedChannel) {
        UpdateChannel.STABLE -> manifestChannel == UpdateChannel.STABLE
        UpdateChannel.BETA -> manifestChannel == UpdateChannel.BETA || manifestChannel == UpdateChannel.STABLE
    }

    fun evaluateCandidates(
        candidates: List<UpdateManifest>,
        selectedChannel: UpdateChannel,
        installedVersionCode: Int,
        installedPackageName: String,
        isDebugBuild: Boolean,
        checkedAtMs: Long
    ): UpdateCheckResult {
        if (isDebugBuild || installedPackageName != PRODUCTION_APPLICATION_ID) {
            return UpdateCheckResult.DebugBuildBlocked
        }

        val matchingChannel = candidates.filter { manifest ->
            manifest.applicationId == PRODUCTION_APPLICATION_ID &&
                isEligibleChannel(selectedChannel, manifest.channel)
        }

        val latest = matchingChannel.maxByOrNull { it.versionCode }
            ?: return UpdateCheckResult.UpToDate(checkedAtMs)

        return when {
            latest.versionCode < installedVersionCode -> {
                UpdateCheckResult.IncompatibleNewerInstalled(
                    installedVersionCode = installedVersionCode,
                    latestChannelVersionCode = latest.versionCode,
                    channel = selectedChannel
                )
            }
            latest.versionCode == installedVersionCode -> {
                UpdateCheckResult.UpToDate(checkedAtMs, currentManifest = latest)
            }
            installedVersionCode < latest.minSupportedVersionCode -> {
                UpdateCheckResult.UnsupportedMinVersion(
                    installedVersionCode = installedVersionCode,
                    minSupportedVersionCode = latest.minSupportedVersionCode,
                    releaseUrl = latest.releaseUrl
                )
            }
            else -> {
                UpdateCheckResult.UpdateAvailable(manifest = latest, fromCache = false)
            }
        }
    }
}

/**
 * Fetches signed release manifests directly from the public GitHub distribution repository
 * (ggpandas-netizen/VinChordOTAUpdate). Requires no GitHub authentication or tokens.
 */
class GitHubUpdateRepository(
    private val stableManifestUrl: String = STABLE_MANIFEST_URL,
    private val betaManifestUrl: String = BETA_MANIFEST_URL,
    private val userAgent: String = "VinChord-Android",
    private val supportedAbisProvider: () -> List<String> = { UpdateManifest.defaultSupportedAbis() },
    private val httpFetcher: ((String) -> HttpResult)? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    companion object {
        const val DISTRIBUTION_OWNER = "ggpandas-netizen"
        const val DISTRIBUTION_REPO = "VinChordOTAUpdate"
        const val STABLE_MANIFEST_URL =
            "https://github.com/ggpandas-netizen/VinChordOTAUpdate/releases/download/ota-stable/stable.json"
        const val BETA_MANIFEST_URL =
            "https://github.com/ggpandas-netizen/VinChordOTAUpdate/releases/download/ota-beta/beta.json"
        private const val CONNECT_TIMEOUT_MS = 12_000
        private const val READ_TIMEOUT_MS = 15_000
    }

    sealed interface HttpResult {
        data class Success(val body: String) : HttpResult
        data object NotFound : HttpResult
        data class RateLimited(val message: String) : HttpResult
        data class NetworkError(val title: String, val message: String) : HttpResult
    }

    suspend fun fetchLatestForChannel(
        selectedChannel: UpdateChannel,
        installedVersionCode: Int,
        installedPackageName: String,
        isDebugBuild: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ): UpdateCheckResult = withContext(ioDispatcher) {
        if (isDebugBuild || installedPackageName != UpdateVersionLogic.PRODUCTION_APPLICATION_ID) {
            return@withContext UpdateCheckResult.DebugBuildBlocked
        }

        // Stable users only query the Stable manifest; Beta users query Beta + Stable
        // so they receive newer Beta releases as well as newer Stable releases.
        val targets: List<Pair<String, UpdateChannel>> = when (selectedChannel) {
            UpdateChannel.STABLE -> listOf(stableManifestUrl to UpdateChannel.STABLE)
            UpdateChannel.BETA -> listOf(
                betaManifestUrl to UpdateChannel.BETA,
                stableManifestUrl to UpdateChannel.STABLE
            )
        }

        val manifests = mutableListOf<UpdateManifest>()
        var firstError: UpdateCheckResult.Error? = null
        val notFoundChannels = mutableListOf<UpdateChannel>()

        for ((url, expectedChannel) in targets) {
            when (val response = fetchUrl(url)) {
                is HttpResult.Success -> {
                    val (parsed, parseReason) = UpdateManifest.parseWithReason(
                        raw = response.body,
                        supportedAbis = supportedAbisProvider()
                    )
                    if (parsed == null) {
                        if (firstError == null) {
                            val isUnsupportedAbi = parseReason?.startsWith(UpdateManifest.UNSUPPORTED_ABI_REASON_PREFIX) == true
                            val detail = parseReason?.let { " ($it)" }.orEmpty()
                            firstError = if (isUnsupportedAbi) {
                                UpdateCheckResult.Error(
                                    title = "Unsupported device architecture",
                                    message = "No compatible APK variant is published for this device$detail.",
                                    retryable = false
                                )
                            } else {
                                UpdateCheckResult.Error(
                                    title = "Invalid update manifest",
                                    message = "The ${expectedChannel.label} update manifest could not be validated$detail.",
                                    retryable = true
                                )
                            }
                        }
                    } else if (parsed.channel != expectedChannel) {
                        if (firstError == null) {
                            firstError = UpdateCheckResult.Error(
                                title = "Channel mismatch",
                                message = "The ${expectedChannel.label} manifest reported an unexpected channel (${parsed.channel.id}).",
                                retryable = false
                            )
                        }
                    } else {
                        manifests += parsed
                    }
                }
                is HttpResult.NotFound -> {
                    notFoundChannels += expectedChannel
                }
                is HttpResult.RateLimited -> {
                    if (firstError == null) {
                        firstError = UpdateCheckResult.Error(
                            title = "Update server rate limit reached",
                            message = response.message,
                            retryable = true
                        )
                    }
                }
                is HttpResult.NetworkError -> {
                    if (firstError == null) {
                        firstError = UpdateCheckResult.Error(
                            title = response.title,
                            message = response.message,
                            retryable = true
                        )
                    }
                }
            }
        }

        if (manifests.isEmpty()) {
            if (firstError != null) return@withContext firstError
            if (notFoundChannels.isNotEmpty()) {
                val missingLabel = notFoundChannels.joinToString(" and ") { it.label }
                return@withContext UpdateCheckResult.Error(
                    title = "Update manifest unavailable",
                    message = "The $missingLabel update manifest could not be found on GitHub Releases (HTTP 404). Try again shortly.",
                    retryable = true
                )
            }
            return@withContext UpdateCheckResult.Error(
                title = "Update check failed",
                message = "No valid update manifest could be retrieved. Try again shortly.",
                retryable = true
            )
        }

        UpdateVersionLogic.evaluateCandidates(
            candidates = manifests,
            selectedChannel = selectedChannel,
            installedVersionCode = installedVersionCode,
            installedPackageName = installedPackageName,
            isDebugBuild = isDebugBuild,
            checkedAtMs = nowMs
        )
    }

    private fun fetchUrl(urlStr: String): HttpResult {
        httpFetcher?.let { return it(urlStr) }
        return httpGet(urlStr)
    }

    private fun httpGet(urlStr: String): HttpResult {
        if (!UpdateManifest.isValidHttpsUrl(urlStr)) {
            return HttpResult.NetworkError(
                title = "Invalid update endpoint",
                message = "Update manifest URL must use HTTPS."
            )
        }

        return try {
            val client = VinChordHttpClient.withTimeouts(
                connectSeconds = (CONNECT_TIMEOUT_MS / 1000L),
                readSeconds = (READ_TIMEOUT_MS / 1000L)
            )
            val response = VinChordHttpClient.getText(
                url = urlStr,
                headers = mapOf(
                    "Accept" to "application/json",
                    "User-Agent" to userAgent,
                    "Cache-Control" to "no-cache"
                ),
                client = client
            )
            val code = response.code
            when {
                response.isSuccessful -> HttpResult.Success(response.body)
                code == 404 -> HttpResult.NotFound
                code == 403 || code == 429 -> {
                    val msg = if (code == 429) {
                        "GitHub Releases rate limit reached. Try again later."
                    } else {
                        "GitHub Releases access was temporarily declined (HTTP $code)."
                    }
                    HttpResult.RateLimited(msg)
                }
                else -> HttpResult.NetworkError(
                    title = "Update server unavailable",
                    message = "GitHub Releases returned HTTP $code. Try again shortly."
                )
            }
        } catch (_: UnknownHostException) {
            HttpResult.NetworkError(
                title = "No internet connection",
                message = "Connect to the internet to check for VinChord updates."
            )
        } catch (_: SocketTimeoutException) {
            HttpResult.NetworkError(
                title = "Connection timed out",
                message = "GitHub took too long to respond. Try again."
            )
        } catch (e: IOException) {
            HttpResult.NetworkError(
                title = "Network error",
                message = e.localizedMessage?.take(120) ?: "Unable to reach GitHub Releases."
            )
        }
    }
}

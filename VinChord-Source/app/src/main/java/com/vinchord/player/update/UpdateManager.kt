package com.vinchord.player.update

import android.content.Context
import com.vinchord.player.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Single coordinator for all VinChord OTA update operations:
 *  - App-launch checks (non-blocking, synchronized with disk hydration, once per session)
 *  - Foreground-resume checks (debounced, retries errors/cached state, 30-minute cooldown)
 *  - Background WorkManager checks (shared logic, deduplicated notifications)
 *  - Manual checks and Stable/Beta channel switching
 *  - App-private resumable APK download, 5-point security verification, and installer handoff
 */
class UpdateManager private constructor(
    private val appContext: Context?,
    private val prefsStore: UpdatePreferencesGateway,
    private val repository: GitHubUpdateRepository,
    private val verifier: ApkSecurityVerifier?,
    private val downloader: UpdateDownloader?,
    private val changelogStore: UpdateChangelogStore?,
    private val installedVersionCode: Int,
    private val installedVersionName: String,
    private val installedPackageName: String,
    private val isDebugBuild: Boolean,
    private val scope: CoroutineScope,
    private val clockMs: () -> Long,
    private val launchRetryDelayMs: Long
) {
    companion object {
        private const val LAUNCH_RETRY_DELAY_MS = 8_000L
        private const val FOREGROUND_RESUME_DEBOUNCE_MS = 15_000L
    }

    constructor(
        context: Context,
        prefsStore: UpdatePreferencesStore = UpdatePreferencesStore(context),
        repository: GitHubUpdateRepository = GitHubUpdateRepository(
            userAgent = "VinChord-Android/${BuildConfig.VERSION_NAME}"
        ),
        verifier: ApkSecurityVerifier = ApkSecurityVerifier(context),
        downloader: UpdateDownloader = UpdateDownloader(context, verifier),
        changelogStore: UpdateChangelogStore = UpdateChangelogStore(context)
    ) : this(
        appContext = context.applicationContext,
        prefsStore = prefsStore,
        repository = repository,
        verifier = verifier,
        downloader = downloader,
        changelogStore = changelogStore,
        installedVersionCode = BuildConfig.VERSION_CODE,
        installedVersionName = BuildConfig.VERSION_NAME,
        installedPackageName = context.applicationContext.packageName,
        isDebugBuild = BuildConfig.DEBUG,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        clockMs = { System.currentTimeMillis() },
        launchRetryDelayMs = LAUNCH_RETRY_DELAY_MS
    )

    internal constructor(
        prefsStore: UpdatePreferencesGateway,
        repository: GitHubUpdateRepository,
        installedVersionCode: Int,
        installedVersionName: String = "1.0.0-test",
        installedPackageName: String = UpdateVersionLogic.PRODUCTION_APPLICATION_ID,
        isDebugBuild: Boolean = false,
        scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        clockMs: () -> Long = { System.currentTimeMillis() },
        launchRetryDelayMs: Long = 0L
    ) : this(
        appContext = null,
        prefsStore = prefsStore,
        repository = repository,
        verifier = null,
        downloader = null,
        changelogStore = null,
        installedVersionCode = installedVersionCode,
        installedVersionName = installedVersionName,
        installedPackageName = installedPackageName,
        isDebugBuild = isDebugBuild,
        scope = scope,
        clockMs = clockMs,
        launchRetryDelayMs = launchRetryDelayMs
    )

    private val checkMutex = Mutex()
    private val inFlightMutex = Mutex()
    private var inFlightCheck: Deferred<UpdateCheckResult>? = null
    private var inFlightChannel: UpdateChannel? = null
    private var inFlightForce: Boolean = false
    private val hydrationCompleted = CompletableDeferred<Unit>()
    private val checkedThisSession = AtomicBoolean(false)
    private val lastAutoAttemptMs = AtomicLong(0L)
    @Volatile
    private var downloadJob: Job? = null

    private val _uiState = MutableStateFlow(
        UpdateUiState(
            installedVersionName = installedVersionName,
            installedVersionCode = installedVersionCode,
            isDebugBuild = isDebugBuild
        )
    )
    val uiState: StateFlow<UpdateUiState> = _uiState.asStateFlow()

    init {
        scope.launch {
            try {
                hydrateFromDisk()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // Best-effort hydration: never block subsequent update checks
                // if DataStore or local disk state fails to load.
            } finally {
                hydrationCompleted.complete(Unit)
            }
        }
    }

    private suspend fun hydrateFromDisk() {
        val prefs = prefsStore.read()
        val cachedManifest = prefs.cachedManifestJson.takeIf { it.isNotBlank() }
            ?.let { UpdateManifest.fromJson(it) }

        val hydratedCheck = when {
            isDebugBuild || installedPackageName != UpdateVersionLogic.PRODUCTION_APPLICATION_ID ->
                UpdateCheckResult.DebugBuildBlocked
            cachedManifest != null && UpdateVersionLogic.isEligibleChannel(prefs.channel, cachedManifest.channel) ->
                UpdateVersionLogic.evaluateCandidates(
                    candidates = listOf(cachedManifest),
                    selectedChannel = prefs.channel,
                    installedVersionCode = installedVersionCode,
                    installedPackageName = installedPackageName,
                    isDebugBuild = isDebugBuild,
                    checkedAtMs = prefs.lastSuccessfulCheckMs
                ).let { res ->
                    if (res is UpdateCheckResult.UpdateAvailable) res.copy(fromCache = true) else res
                }
            cachedManifest != null -> UpdateCheckResult.Idle
            prefs.lastSuccessfulCheckMs > 0L -> UpdateCheckResult.UpToDate(prefs.lastSuccessfulCheckMs)
            else -> UpdateCheckResult.Idle
        }

        // Restore verified downloaded APK state if still present and valid on disk
        var restoredDownload: UpdateDownloadState = UpdateDownloadState.Idle
        if (verifier != null && downloader != null &&
            prefs.downloadedApkPath.isNotBlank() && cachedManifest != null &&
            prefs.downloadedApkVersionCode == cachedManifest.versionCode
        ) {
            val file = File(prefs.downloadedApkPath)
            if (file.exists() && file.length() == cachedManifest.apkSizeBytes) {
                val verification = verifier.verify(file, cachedManifest, installedVersionCode)
                if (verification.valid) {
                    restoredDownload = UpdateDownloadState.ReadyToInstall(
                        filePath = file.absolutePath,
                        manifest = cachedManifest,
                        verification = verification
                    )
                } else {
                    downloader.deleteApkFile(prefs.downloadedApkPath)
                    prefsStore.clearDownloadedApk()
                }
            } else {
                prefsStore.clearDownloadedApk()
            }
        }

        val mergedChangelog = changelogStore?.loadMergedHistory(installedVersionCode).orEmpty()
        _uiState.update {
            it.copy(
                selectedChannel = prefs.channel,
                lastSuccessfulCheckMs = prefs.lastSuccessfulCheckMs,
                checkResult = hydratedCheck,
                downloadState = restoredDownload,
                changelogEntries = mergedChangelog
            )
        }
    }

    /**
     * Non-blocking update check executed quietly on app launch.
     * Automatically retries once after 8 seconds if cold-start hits a transient network error.
     */
    fun checkOnAppLaunch() {
        if (!checkedThisSession.compareAndSet(false, true)) return
        lastAutoAttemptMs.set(clockMs())
        scope.launch {
            val outcome = checkForUpdates(force = true, fromBackground = false)
            if (outcome is UpdateCheckResult.Error && outcome.retryable) {
                if (launchRetryDelayMs > 0L) {
                    delay(launchRetryDelayMs)
                }
                lastAutoAttemptMs.set(clockMs())
                checkForUpdates(force = true, fromBackground = false)
            }
        }
    }

    /**
     * Called when VinChord returns to the foreground (ON_RESUME).
     * Re-checks quietly whenever the previous check failed, was only hydrated from disk cache,
     * or at least 30 minutes have elapsed since the last successful check.
     */
    fun checkOnForegroundResume() {
        scope.launch {
            hydrationCompleted.await()
            val nowMs = clockMs()
            val prevAttempt = lastAutoAttemptMs.get()
            if (nowMs - prevAttempt < FOREGROUND_RESUME_DEBOUNCE_MS) return@launch

            val state = _uiState.value
            if (state.checkResult is UpdateCheckResult.Checking) return@launch

            val needsRetry = state.checkResult is UpdateCheckResult.Error ||
                state.checkResult is UpdateCheckResult.Idle ||
                (state.checkResult is UpdateCheckResult.UpdateAvailable && state.checkResult.fromCache)
            val cooldownElapsed = !UpdateVersionLogic.isWithinCooldown(state.lastSuccessfulCheckMs, nowMs)

            if (!needsRetry && !cooldownElapsed) return@launch
            if (!lastAutoAttemptMs.compareAndSet(prevAttempt, nowMs)) return@launch

            checkForUpdates(force = true, fromBackground = false)
        }
    }

    /**
     * Shared update-check entry point used by app launch, manual UI button,
     * channel switching, and WorkManager background worker.
     *
     * Waits for initial disk hydration to finish so stale cached state can never overwrite
     * a newer network result, and coalesces overlapping checks for the same channel.
     */
    suspend fun checkForUpdates(
        force: Boolean,
        fromBackground: Boolean = false
    ): UpdateCheckResult {
        hydrationCompleted.await()
        val targetChannel = prefsStore.read().channel

        val deferred = inFlightMutex.withLock {
            val existing = inFlightCheck
            val canJoin = existing != null &&
                existing.isActive &&
                inFlightChannel == targetChannel &&
                (!force || inFlightForce)
            if (canJoin) {
                existing!!
            } else {
                lateinit var created: Deferred<UpdateCheckResult>
                created = scope.async(start = CoroutineStart.LAZY) {
                    try {
                        checkMutex.withLock {
                            executeUpdateCheck(force = force, fromBackground = fromBackground)
                        }
                    } finally {
                        withContext(NonCancellable) {
                            inFlightMutex.withLock {
                                if (inFlightCheck === created) {
                                    inFlightCheck = null
                                    inFlightChannel = null
                                    inFlightForce = false
                                }
                            }
                        }
                    }
                }
                inFlightCheck = created
                inFlightChannel = targetChannel
                inFlightForce = force
                created
            }
        }

        return deferred.await()
    }

    private suspend fun executeUpdateCheck(
        force: Boolean,
        fromBackground: Boolean
    ): UpdateCheckResult {
        val prefs = prefsStore.read()
        val nowMs = clockMs()

        if (isDebugBuild || installedPackageName != UpdateVersionLogic.PRODUCTION_APPLICATION_ID) {
            _uiState.update {
                it.copy(
                    selectedChannel = prefs.channel,
                    checkResult = UpdateCheckResult.DebugBuildBlocked
                )
            }
            return UpdateCheckResult.DebugBuildBlocked
        }

        if (!force && UpdateVersionLogic.isWithinCooldown(prefs.lastSuccessfulCheckMs, nowMs)) {
            val current = _uiState.value.checkResult
            if (current !is UpdateCheckResult.Idle && current !is UpdateCheckResult.Error) {
                return current
            }
        }

        _uiState.update {
            it.copy(
                selectedChannel = prefs.channel,
                checkResult = UpdateCheckResult.Checking,
                installState = UpdateInstallState.Idle
            )
        }

        val result = repository.fetchLatestForChannel(
            selectedChannel = prefs.channel,
            installedVersionCode = installedVersionCode,
            installedPackageName = installedPackageName,
            isDebugBuild = isDebugBuild,
            nowMs = nowMs
        )

        when (result) {
            is UpdateCheckResult.UpdateAvailable -> {
                prefsStore.recordSuccessfulCheck(nowMs, result.manifest)
                changelogStore?.recordFromManifest(result.manifest)
                if (fromBackground && appContext != null &&
                    result.manifest.versionCode > prefs.lastNotifiedVersionCode
                ) {
                    UpdateNotificationHelper.notifyUpdateAvailable(appContext, result.manifest)
                    prefsStore.recordNotifiedVersion(result.manifest.versionCode)
                }
                // Check if this exact update was already downloaded and verified
                var nextDownload = _uiState.value.downloadState
                if (downloader != null && verifier != null) {
                    val existingFile = downloader.targetApkFile(result.manifest)
                    if (existingFile.exists() && existingFile.length() == result.manifest.apkSizeBytes) {
                        val verify = verifier.verify(existingFile, result.manifest, installedVersionCode)
                        if (verify.valid) {
                            nextDownload = UpdateDownloadState.ReadyToInstall(
                                filePath = existingFile.absolutePath,
                                manifest = result.manifest,
                                verification = verify
                            )
                            prefsStore.recordDownloadedApk(
                                path = existingFile.absolutePath,
                                versionCode = result.manifest.versionCode,
                                sha256 = result.manifest.apkSha256
                            )
                        }
                    } else if (nextDownload is UpdateDownloadState.ReadyToInstall &&
                        nextDownload.manifest.versionCode != result.manifest.versionCode
                    ) {
                        nextDownload = UpdateDownloadState.Idle
                    }
                }
                _uiState.update {
                    it.copy(
                        selectedChannel = prefs.channel,
                        lastSuccessfulCheckMs = nowMs,
                        checkResult = result,
                        downloadState = nextDownload
                    )
                }
            }
            is UpdateCheckResult.UpToDate,
            is UpdateCheckResult.IncompatibleNewerInstalled,
            is UpdateCheckResult.UnsupportedMinVersion -> {
                prefsStore.recordSuccessfulCheck(nowMs, null)
                if (result is UpdateCheckResult.UpToDate && result.currentManifest != null) {
                    changelogStore?.recordFromManifest(result.currentManifest)
                }
                val refreshedChangelog = changelogStore?.loadMergedHistory(installedVersionCode)
                    ?: _uiState.value.changelogEntries
                _uiState.update {
                    it.copy(
                        selectedChannel = prefs.channel,
                        lastSuccessfulCheckMs = nowMs,
                        checkResult = result,
                        changelogEntries = refreshedChangelog
                    )
                }
            }
            else -> {
                _uiState.update {
                    it.copy(
                        selectedChannel = prefs.channel,
                        checkResult = result
                    )
                }
            }
        }
        return result
    }

    fun triggerManualCheck() {
        scope.launch {
            checkForUpdates(force = true, fromBackground = false)
        }
    }

    fun selectChannel(channel: UpdateChannel) {
        scope.launch {
            hydrationCompleted.await()
            if (_uiState.value.selectedChannel == channel) return@launch
            cancelDownload()
            prefsStore.setChannel(channel)
            _uiState.update {
                it.copy(
                    selectedChannel = channel,
                    downloadState = UpdateDownloadState.Idle,
                    installState = UpdateInstallState.Idle
                )
            }
            checkForUpdates(force = true, fromBackground = false)
        }
    }

    fun startDownload(manifest: UpdateManifest) {
        if (isDebugBuild || installedPackageName != UpdateVersionLogic.PRODUCTION_APPLICATION_ID) {
            _uiState.update { it.copy(checkResult = UpdateCheckResult.DebugBuildBlocked) }
            return
        }
        val activeDownloader = downloader ?: return
        if (downloadJob?.isActive == true) return
        // Immediately reflect Connecting/Downloading state synchronously on tap (0ms UI latency)
        _uiState.update {
            it.copy(
                installState = UpdateInstallState.Idle,
                downloadState = UpdateDownloadState.Downloading(
                    bytesDownloaded = 0L,
                    totalBytes = manifest.apkSizeBytes.coerceAtLeast(1L),
                    fileName = manifest.apkFileName
                )
            )
        }
        downloadJob = scope.launch {
            val result = activeDownloader.downloadAndVerify(
                manifest = manifest,
                installedVersionCode = installedVersionCode
            ) { state ->
                _uiState.update { it.copy(downloadState = state) }
            }
            if (result is UpdateDownloadState.ReadyToInstall) {
                prefsStore.recordDownloadedApk(
                    path = result.filePath,
                    versionCode = manifest.versionCode,
                    sha256 = manifest.apkSha256
                )
                appContext?.let { UpdateNotificationHelper.notifyDownloadVerifiedReady(it, manifest) }
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        _uiState.update {
            if (it.downloadState is UpdateDownloadState.Downloading) {
                it.copy(downloadState = UpdateDownloadState.Idle)
            } else it
        }
    }

    fun deleteDownloadedUpdate() {
        cancelDownload()
        scope.launch {
            downloader?.deleteDownloadedApks()
            prefsStore.clearDownloadedApk()
            _uiState.update {
                it.copy(
                    downloadState = UpdateDownloadState.Idle,
                    installState = UpdateInstallState.Idle
                )
            }
        }
    }

    fun launchInstall(context: Context) {
        val ready = _uiState.value.downloadState as? UpdateDownloadState.ReadyToInstall ?: return
        val apkFile = File(ready.filePath)
        val result = UpdateInstaller.launchSystemInstaller(context, apkFile)
        _uiState.update { it.copy(installState = result) }
    }

    fun clearInstallPromptState() {
        _uiState.update { it.copy(installState = UpdateInstallState.Idle) }
    }
}

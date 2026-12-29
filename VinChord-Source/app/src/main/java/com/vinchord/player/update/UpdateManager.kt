package com.vinchord.player.update

import android.content.Context
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.delay
import com.vinchord.player.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Single coordinator for all VinChord OTA update operations:
 *  - App-launch checks (non-blocking, 6-hour cooldown, once per session)
 *  - Background WorkManager checks (shared logic, deduplicated notifications)
 *  - Manual checks and Stable/Beta channel switching
 *  - App-private resumable APK download, 5-point security verification, and installer handoff
 */
class UpdateManager(
    context: Context,
    private val prefsStore: UpdatePreferencesStore = UpdatePreferencesStore(context),
    private val repository: GitHubUpdateRepository = GitHubUpdateRepository(
        userAgent = "VinChord-Android/${BuildConfig.VERSION_NAME}"
    ),
    private val verifier: ApkSecurityVerifier = ApkSecurityVerifier(context),
    private val downloader: UpdateDownloader = UpdateDownloader(context, verifier),
    private val changelogStore: UpdateChangelogStore = UpdateChangelogStore(context)
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val checkMutex = Mutex()
    private val checkedThisSession = AtomicBoolean(false)
    private val lastAutoAttemptMs = AtomicLong(0L)
    @Volatile
    private var downloadJob: Job? = null

    private val _uiState = MutableStateFlow(
        UpdateUiState(
            installedVersionName = BuildConfig.VERSION_NAME,
            installedVersionCode = BuildConfig.VERSION_CODE,
            isDebugBuild = BuildConfig.DEBUG
        )
    )
    val uiState: StateFlow<UpdateUiState> = _uiState.asStateFlow()

    init {
        scope.launch {
            hydrateFromDisk()
        }
    }

    private suspend fun hydrateFromDisk() {
        val prefs = prefsStore.read()
        val cachedManifest = prefs.cachedManifestJson.takeIf { it.isNotBlank() }
            ?.let { UpdateManifest.fromJson(it) }

        val hydratedCheck = when {
            BuildConfig.DEBUG || appContext.packageName != UpdateVersionLogic.PRODUCTION_APPLICATION_ID ->
                UpdateCheckResult.DebugBuildBlocked
            cachedManifest != null -> UpdateVersionLogic.evaluateCandidates(
                candidates = listOf(cachedManifest),
                selectedChannel = prefs.channel,
                installedVersionCode = BuildConfig.VERSION_CODE,
                installedPackageName = appContext.packageName,
                isDebugBuild = BuildConfig.DEBUG,
                checkedAtMs = prefs.lastSuccessfulCheckMs
            ).let { res ->
                if (res is UpdateCheckResult.UpdateAvailable) res.copy(fromCache = true) else res
            }
            prefs.lastSuccessfulCheckMs > 0L -> UpdateCheckResult.UpToDate(prefs.lastSuccessfulCheckMs)
            else -> UpdateCheckResult.Idle
        }

        // Restore verified downloaded APK state if still present and valid on disk
        var restoredDownload: UpdateDownloadState = UpdateDownloadState.Idle
        if (prefs.downloadedApkPath.isNotBlank() && cachedManifest != null &&
            prefs.downloadedApkVersionCode == cachedManifest.versionCode
        ) {
            val file = File(prefs.downloadedApkPath)
            if (file.exists() && file.length() == cachedManifest.apkSizeBytes) {
                val verification = verifier.verify(file, cachedManifest, BuildConfig.VERSION_CODE)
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

        val mergedChangelog = changelogStore.loadMergedHistory(BuildConfig.VERSION_CODE)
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
        lastAutoAttemptMs.set(System.currentTimeMillis())
        scope.launch {
            val outcome = checkForUpdates(force = true, fromBackground = false)
            if (outcome is UpdateCheckResult.Error && outcome.retryable) {
                delay(8_000L)
                lastAutoAttemptMs.set(System.currentTimeMillis())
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
        val nowMs = System.currentTimeMillis()
        val prevAttempt = lastAutoAttemptMs.get()
        if (nowMs - prevAttempt < 15_000L) return

        val state = _uiState.value
        if (state.checkResult is UpdateCheckResult.Checking) return

        val needsRetry = state.checkResult is UpdateCheckResult.Error ||
            state.checkResult is UpdateCheckResult.Idle ||
            (state.checkResult is UpdateCheckResult.UpdateAvailable && state.checkResult.fromCache)
        val cooldownElapsed = !UpdateVersionLogic.isWithinCooldown(state.lastSuccessfulCheckMs, nowMs)

        if (!needsRetry && !cooldownElapsed) return
        if (!lastAutoAttemptMs.compareAndSet(prevAttempt, nowMs)) return

        scope.launch {
            checkForUpdates(force = true, fromBackground = false)
        }
    }

    /**
     * Shared update-check entry point used by app launch, manual UI button,
     * channel switching, and WorkManager background worker.
     */
    suspend fun checkForUpdates(
        force: Boolean,
        fromBackground: Boolean = false
    ): UpdateCheckResult = checkMutex.withLock {
        val prefs = prefsStore.read()
        val nowMs = System.currentTimeMillis()

        if (BuildConfig.DEBUG || appContext.packageName != UpdateVersionLogic.PRODUCTION_APPLICATION_ID) {
            _uiState.update {
                it.copy(
                    selectedChannel = prefs.channel,
                    checkResult = UpdateCheckResult.DebugBuildBlocked
                )
            }
            return@withLock UpdateCheckResult.DebugBuildBlocked
        }

        if (!force && UpdateVersionLogic.isWithinCooldown(prefs.lastSuccessfulCheckMs, nowMs)) {
            val current = _uiState.value.checkResult
            if (current !is UpdateCheckResult.Idle && current !is UpdateCheckResult.Error) {
                return@withLock current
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
            installedVersionCode = BuildConfig.VERSION_CODE,
            installedPackageName = appContext.packageName,
            isDebugBuild = BuildConfig.DEBUG,
            nowMs = nowMs
        )

        when (result) {
            is UpdateCheckResult.UpdateAvailable -> {
                prefsStore.recordSuccessfulCheck(nowMs, result.manifest)
                changelogStore.recordFromManifest(result.manifest)
                if (fromBackground && result.manifest.versionCode > prefs.lastNotifiedVersionCode) {
                    UpdateNotificationHelper.notifyUpdateAvailable(appContext, result.manifest)
                    prefsStore.recordNotifiedVersion(result.manifest.versionCode)
                }
                // Check if this exact update was already downloaded and verified
                val existingFile = downloader.targetApkFile(result.manifest)
                var nextDownload = _uiState.value.downloadState
                if (existingFile.exists() && existingFile.length() == result.manifest.apkSizeBytes) {
                    val verify = verifier.verify(existingFile, result.manifest, BuildConfig.VERSION_CODE)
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
                    changelogStore.recordFromManifest(result.currentManifest)
                }
                val refreshedChangelog = changelogStore.loadMergedHistory(BuildConfig.VERSION_CODE)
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
        result
    }

    fun triggerManualCheck() {
        scope.launch {
            checkForUpdates(force = true, fromBackground = false)
        }
    }

    fun selectChannel(channel: UpdateChannel) {
        if (_uiState.value.selectedChannel == channel) return
        cancelDownload()
        scope.launch {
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
        if (BuildConfig.DEBUG || appContext.packageName != UpdateVersionLogic.PRODUCTION_APPLICATION_ID) {
            _uiState.update { it.copy(checkResult = UpdateCheckResult.DebugBuildBlocked) }
            return
        }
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
            val result = downloader.downloadAndVerify(
                manifest = manifest,
                installedVersionCode = BuildConfig.VERSION_CODE
            ) { state ->
                _uiState.update { it.copy(downloadState = state) }
            }
            if (result is UpdateDownloadState.ReadyToInstall) {
                prefsStore.recordDownloadedApk(
                    path = result.filePath,
                    versionCode = manifest.versionCode,
                    sha256 = manifest.apkSha256
                )
                UpdateNotificationHelper.notifyDownloadVerifiedReady(appContext, manifest)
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
            downloader.deleteDownloadedApks()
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

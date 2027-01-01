package com.vinchord.player.update

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class UpdateLogicTest {

    @Test
    fun resumedContentRangeMustMatchRequestedOffsetAndManifestSize() {
        assertTrue(isValidResumedContentRange("bytes 500-999/1000", 500L, 1000L, 500L))
        assertFalse(isValidResumedContentRange("bytes 499-999/1000", 500L, 1000L, 501L))
        assertFalse(isValidResumedContentRange("bytes 500-998/1000", 500L, 1000L, 499L))
        assertFalse(isValidResumedContentRange("bytes 500-999/1001", 500L, 1000L, 500L))
        assertFalse(isValidResumedContentRange(null, 500L, 1000L, 500L))
        assertFalse(isValidResumedContentRange("bytes 500-999/*", 500L, 1000L, 500L))
        assertFalse(isValidResumedContentRange("bytes 500-999/1000", 500L, 1000L, 499L))
    }

    private val validSha = "a".repeat(64)
    private val otherSha = "b".repeat(64)
    private val trustedCertSha = "c".repeat(64)
    private val rogueCertSha = "d".repeat(64)

    private class FakeUpdatePreferencesGateway(
        initial: StoredUpdatePrefs = StoredUpdatePrefs(),
        private val firstReadGate: CompletableDeferred<Unit>? = null,
        private val failFirstRead: Boolean = false
    ) : UpdatePreferencesGateway {
        @Volatile
        var current: StoredUpdatePrefs = initial
        private val readCount = AtomicInteger(0)

        override suspend fun read(): StoredUpdatePrefs {
            val callIndex = readCount.incrementAndGet()
            if (callIndex == 1) {
                firstReadGate?.await()
                if (failFirstRead) {
                    throw IllegalStateException("Simulated DataStore read failure")
                }
            }
            return current
        }

        override suspend fun setChannel(channel: UpdateChannel) {
            current = current.copy(
                channel = channel,
                cachedManifestJson = "",
                lastSuccessfulCheckMs = 0L
            )
        }

        override suspend fun recordSuccessfulCheck(timestampMs: Long, manifest: UpdateManifest?) {
            current = current.copy(
                lastSuccessfulCheckMs = timestampMs,
                cachedManifestJson = manifest?.toJson().orEmpty()
            )
        }

        override suspend fun recordNotifiedVersion(versionCode: Int) {
            current = current.copy(lastNotifiedVersionCode = versionCode)
        }

        override suspend fun recordDownloadedApk(path: String, versionCode: Int, sha256: String) {
            current = current.copy(
                downloadedApkPath = path,
                downloadedApkVersionCode = versionCode,
                downloadedApkSha256 = sha256
            )
        }

        override suspend fun clearDownloadedApk() {
            current = current.copy(
                downloadedApkPath = "",
                downloadedApkVersionCode = 0,
                downloadedApkSha256 = ""
            )
        }
    }

    private fun workflowManifestJson(
        appId: String = UpdateVersionLogic.PRODUCTION_APPLICATION_ID,
        channel: String = "stable",
        versionName: String = "1.0.0-alpha.296",
        versionCode: Int = 296,
        minSupportedVersionCode: Int = 1,
        apkUrl: String = "https://github.com/ggpandas-netizen/VinChordOTAUpdate/releases/download/v$versionName-b$versionCode/VinChord-v$versionName-code$versionCode-release.apk",
        sha256: String = validSha,
        size: Long = 24_500_000L,
        releaseNotes: String = "Public OTA release notes",
        mandatory: Boolean = false,
        releaseTag: String = "v$versionName-b$versionCode",
        releaseUrl: String = "https://github.com/ggpandas-netizen/VinChordOTAUpdate/releases/tag/v$versionName-b$versionCode"
    ): String = """
        {
          "appId": "$appId",
          "channel": "$channel",
          "versionName": "$versionName",
          "versionCode": $versionCode,
          "minSupportedVersionCode": $minSupportedVersionCode,
          "apkUrl": "$apkUrl",
          "sha256": "$sha256",
          "size": $size,
          "releaseNotes": "$releaseNotes",
          "mandatory": $mandatory,
          "releaseTag": "$releaseTag",
          "releaseUrl": "$releaseUrl"
        }
    """.trimIndent()

    private fun sampleManifest(
        channel: UpdateChannel = UpdateChannel.STABLE,
        versionCode: Int = 296,
        versionName: String = "1.0.0-alpha.296",
        appId: String = UpdateVersionLogic.PRODUCTION_APPLICATION_ID,
        minSupported: Int = 1
    ) = UpdateManifest(
        applicationId = appId,
        channel = channel,
        versionName = versionName,
        versionCode = versionCode,
        minSupportedVersionCode = minSupported,
        apkFileName = "VinChord-v$versionName-code$versionCode-release.apk",
        apkUrl = "https://github.com/ggpandas-netizen/VinChordOTAUpdate/releases/download/v$versionName-b$versionCode/VinChord-v$versionName-code$versionCode-release.apk",
        apkSha256 = validSha,
        apkSizeBytes = 24_500_000L,
        releaseNotes = "Test release notes",
        mandatory = false,
        releaseTag = "v$versionName-b$versionCode",
        publishedAt = "2026-12-14T00:00:00Z",
        releaseUrl = "https://github.com/ggpandas-netizen/VinChordOTAUpdate/releases/tag/v$versionName-b$versionCode"
    )

    @Test
    fun parsesStableManifestFromPublicWorkflowSchema() {
        val parsed = UpdateManifest.fromJson(workflowManifestJson(channel = "stable", versionCode = 296))
        assertNotNull(parsed)
        assertEquals(UpdateVersionLogic.PRODUCTION_APPLICATION_ID, parsed!!.applicationId)
        assertEquals(UpdateChannel.STABLE, parsed.channel)
        assertEquals("1.0.0-alpha.296", parsed.versionName)
        assertEquals(296, parsed.versionCode)
        assertEquals(1, parsed.minSupportedVersionCode)
        assertEquals(validSha, parsed.apkSha256)
        assertEquals(24_500_000L, parsed.apkSizeBytes)
        assertEquals("VinChord-v1.0.0-alpha.296-code296-release.apk", parsed.apkFileName)
        assertEquals("v1.0.0-alpha.296-b296", parsed.releaseTag)
    }

    @Test
    fun parsesBetaManifestAndRoundTripsJson() {
        val raw = workflowManifestJson(channel = "beta", versionCode = 297, versionName = "1.0.0-beta.297", mandatory = true)
        val parsed = UpdateManifest.fromJson(raw)
        assertNotNull(parsed)
        assertEquals(UpdateChannel.BETA, parsed!!.channel)
        assertEquals(297, parsed.versionCode)
        assertTrue(parsed.mandatory)

        val roundTripped = UpdateManifest.fromJson(parsed.toJson())
        assertNotNull(roundTripped)
        assertEquals(parsed.applicationId, roundTripped!!.applicationId)
        assertEquals(parsed.apkSha256, roundTripped.apkSha256)
        assertEquals(parsed.apkSizeBytes, roundTripped.apkSizeBytes)
    }

    @Test
    fun rejectsInvalidJsonAndMissingFields() {
        assertNull(UpdateManifest.fromJson(""))
        assertNull(UpdateManifest.fromJson("{not valid json"))
        assertNull(UpdateManifest.fromJson("{}"))
        assertNull(UpdateManifest.fromJson(workflowManifestJson(versionCode = 0)))
        assertNull(UpdateManifest.fromJson(workflowManifestJson(size = 0L)))
        assertNotNull(UpdateManifest.fromJson(workflowManifestJson(minSupportedVersionCode = 0)))
        assertNull(UpdateManifest.fromJson(workflowManifestJson(minSupportedVersionCode = -1)))
        assertNull(UpdateManifest.fromJson(workflowManifestJson(releaseTag = "")))
        assertNull(UpdateManifest.fromJson(workflowManifestJson(channel = "nightly")))
    }

    @Test
    fun rejectsWrongApplicationId() {
        assertNull(UpdateManifest.fromJson(workflowManifestJson(appId = "com.vinchord.player.debug")))
        assertNull(UpdateManifest.fromJson(workflowManifestJson(appId = "com.example.other")))
        assertNull(UpdateManifest.fromJson(workflowManifestJson(appId = "")))
    }

    @Test
    fun rejectsInvalidSha256() {
        assertNull(UpdateManifest.fromJson(workflowManifestJson(sha256 = "not-a-sha")))
        assertNull(UpdateManifest.fromJson(workflowManifestJson(sha256 = "a".repeat(63))))
        assertNull(UpdateManifest.fromJson(workflowManifestJson(sha256 = "z".repeat(64))))
    }

    @Test
    fun rejectsNonHttpsOrMalformedUrls() {
        assertNull(
            UpdateManifest.fromJson(
                workflowManifestJson(apkUrl = "http://github.com/ggpandas-netizen/VinChordOTAUpdate/a.apk")
            )
        )
        assertNull(
            UpdateManifest.fromJson(
                workflowManifestJson(releaseUrl = "http://github.com/ggpandas-netizen/VinChordOTAUpdate/releases/tag/v1")
            )
        )
        assertNull(UpdateManifest.fromJson(workflowManifestJson(apkUrl = "https:///missing-host.apk")))
        assertNull(UpdateManifest.fromJson(workflowManifestJson(releaseUrl = "")))
    }

    @Test
    fun evaluatesVersionComparisonAndMinSupportedVersion() {
        val upToDate = UpdateVersionLogic.evaluateCandidates(
            candidates = listOf(sampleManifest(versionCode = 295)),
            selectedChannel = UpdateChannel.STABLE,
            installedVersionCode = 295,
            installedPackageName = UpdateVersionLogic.PRODUCTION_APPLICATION_ID,
            isDebugBuild = false,
            checkedAtMs = 1000L
        )
        assertTrue(upToDate is UpdateCheckResult.UpToDate)

        val downgradeBlocked = UpdateVersionLogic.evaluateCandidates(
            candidates = listOf(sampleManifest(channel = UpdateChannel.STABLE, versionCode = 294)),
            selectedChannel = UpdateChannel.STABLE,
            installedVersionCode = 296,
            installedPackageName = UpdateVersionLogic.PRODUCTION_APPLICATION_ID,
            isDebugBuild = false,
            checkedAtMs = 1000L
        )
        assertTrue(downgradeBlocked is UpdateCheckResult.IncompatibleNewerInstalled)
        val incompatible = downgradeBlocked as UpdateCheckResult.IncompatibleNewerInstalled
        assertEquals(296, incompatible.installedVersionCode)
        assertEquals(294, incompatible.latestChannelVersionCode)

        val unsupportedMin = UpdateVersionLogic.evaluateCandidates(
            candidates = listOf(sampleManifest(versionCode = 300, minSupported = 298)),
            selectedChannel = UpdateChannel.STABLE,
            installedVersionCode = 295,
            installedPackageName = UpdateVersionLogic.PRODUCTION_APPLICATION_ID,
            isDebugBuild = false,
            checkedAtMs = 1000L
        )
        assertTrue(unsupportedMin is UpdateCheckResult.UnsupportedMinVersion)
    }

    @Test
    fun enforcesStableAndBetaChannelIsolation() = runTest {
        val requestedUrls = mutableListOf<String>()
        val stableRepo = GitHubUpdateRepository(
            httpFetcher = { url ->
                requestedUrls += url
                when (url) {
                    GitHubUpdateRepository.STABLE_MANIFEST_URL ->
                        GitHubUpdateRepository.HttpResult.Success(workflowManifestJson(channel = "stable", versionCode = 295))
                    GitHubUpdateRepository.BETA_MANIFEST_URL ->
                        GitHubUpdateRepository.HttpResult.Success(workflowManifestJson(channel = "beta", versionCode = 297))
                    else -> GitHubUpdateRepository.HttpResult.NotFound
                }
            }
        )

        val stableResult = stableRepo.fetchLatestForChannel(
            selectedChannel = UpdateChannel.STABLE,
            installedVersionCode = 295,
            installedPackageName = UpdateVersionLogic.PRODUCTION_APPLICATION_ID,
            isDebugBuild = false,
            nowMs = 2000L
        )
        assertTrue(stableResult is UpdateCheckResult.UpToDate)
        assertEquals(listOf(GitHubUpdateRepository.STABLE_MANIFEST_URL), requestedUrls)

        // Beta receives newer Beta or newer Stable
        requestedUrls.clear()
        val betaResult = stableRepo.fetchLatestForChannel(
            selectedChannel = UpdateChannel.BETA,
            installedVersionCode = 295,
            installedPackageName = UpdateVersionLogic.PRODUCTION_APPLICATION_ID,
            isDebugBuild = false,
            nowMs = 2000L
        )
        assertTrue(betaResult is UpdateCheckResult.UpdateAvailable)
        assertEquals(297, (betaResult as UpdateCheckResult.UpdateAvailable).manifest.versionCode)
        assertEquals(
            listOf(GitHubUpdateRepository.BETA_MANIFEST_URL, GitHubUpdateRepository.STABLE_MANIFEST_URL),
            requestedUrls
        )

        // Stable rejects a misconfigured beta manifest served at stable.json
        val poisonedStableRepo = GitHubUpdateRepository(
            httpFetcher = {
                GitHubUpdateRepository.HttpResult.Success(workflowManifestJson(channel = "beta", versionCode = 299))
            }
        )
        val poisonedResult = poisonedStableRepo.fetchLatestForChannel(
            selectedChannel = UpdateChannel.STABLE,
            installedVersionCode = 295,
            installedPackageName = UpdateVersionLogic.PRODUCTION_APPLICATION_ID,
            isDebugBuild = false,
            nowMs = 2000L
        )
        assertTrue(poisonedResult is UpdateCheckResult.Error)
    }

    @Test
    fun rejectsApkHashAndSizeMismatch() {
        val manifest = sampleManifest(versionCode = 296)

        val sizeMismatch = ApkSecurityVerifier.verifyFileIntegrity(
            actualSizeBytes = manifest.apkSizeBytes - 1L,
            actualSha256 = validSha,
            manifest = manifest
        )
        assertNotNull(sizeMismatch)
        assertFalse(sizeMismatch!!.valid)
        assertFalse(sizeMismatch.sizeMatched)

        val hashMismatch = ApkSecurityVerifier.verifyFileIntegrity(
            actualSizeBytes = manifest.apkSizeBytes,
            actualSha256 = otherSha,
            manifest = manifest
        )
        assertNotNull(hashMismatch)
        assertFalse(hashMismatch!!.valid)
        assertTrue(hashMismatch.sizeMatched)
        assertFalse(hashMismatch.sha256Matched)

        val matched = ApkSecurityVerifier.verifyFileIntegrity(
            actualSizeBytes = manifest.apkSizeBytes,
            actualSha256 = validSha.uppercase(),
            manifest = manifest
        )
        assertNull(matched)
    }

    @Test
    fun rejectsSigningCertificateMismatchAndAcceptsMatchingReleaseKey() {
        val manifest = sampleManifest(versionCode = 296)

        val badCert = ApkSecurityVerifier.verifyParsedArchive(
            installedPackageName = UpdateVersionLogic.PRODUCTION_APPLICATION_ID,
            installedVersionCode = 295,
            installedCertSha256s = setOf(trustedCertSha),
            archivePackageName = UpdateVersionLogic.PRODUCTION_APPLICATION_ID,
            archiveVersionCode = 296L,
            archiveCertSha256s = setOf(rogueCertSha),
            manifest = manifest
        )
        assertFalse(badCert.valid)
        assertFalse(badCert.signatureMatched)

        val validArchive = ApkSecurityVerifier.verifyParsedArchive(
            installedPackageName = UpdateVersionLogic.PRODUCTION_APPLICATION_ID,
            installedVersionCode = 295,
            installedCertSha256s = setOf(trustedCertSha),
            archivePackageName = UpdateVersionLogic.PRODUCTION_APPLICATION_ID,
            archiveVersionCode = 296L,
            archiveCertSha256s = setOf(trustedCertSha),
            manifest = manifest
        )
        assertTrue(validArchive.valid)
        assertTrue(validArchive.signatureMatched)
        assertTrue(validArchive.packageIdMatched)
        assertTrue(validArchive.versionNewer)
    }

    @Test
    fun excludesDebugBuildsWithoutMakingNetworkRequests() = runTest {
        var networkCalled = false
        val repo = GitHubUpdateRepository(
            httpFetcher = {
                networkCalled = true
                GitHubUpdateRepository.HttpResult.Success(workflowManifestJson(versionCode = 300))
            }
        )

        val debugRes = repo.fetchLatestForChannel(
            selectedChannel = UpdateChannel.STABLE,
            installedVersionCode = 295,
            installedPackageName = "com.vinchord.player.debug",
            isDebugBuild = true,
            nowMs = 1000L
        )
        assertTrue(debugRes is UpdateCheckResult.DebugBuildBlocked)
        assertFalse(networkCalled)
    }

    @Test
    fun handlesNetworkFailureAndSucceedsOnRetry() = runTest {
        var attempts = 0
        val repo = GitHubUpdateRepository(
            httpFetcher = {
                attempts++
                if (attempts == 1) {
                    GitHubUpdateRepository.HttpResult.NetworkError(
                        title = "No internet connection",
                        message = "Connect to the internet to check for VinChord updates."
                    )
                } else {
                    GitHubUpdateRepository.HttpResult.Success(workflowManifestJson(channel = "stable", versionCode = 296))
                }
            }
        )

        val first = repo.fetchLatestForChannel(
            selectedChannel = UpdateChannel.STABLE,
            installedVersionCode = 295,
            installedPackageName = UpdateVersionLogic.PRODUCTION_APPLICATION_ID,
            isDebugBuild = false,
            nowMs = 1000L
        )
        assertTrue(first is UpdateCheckResult.Error)
        assertTrue((first as UpdateCheckResult.Error).retryable)

        val retry = repo.fetchLatestForChannel(
            selectedChannel = UpdateChannel.STABLE,
            installedVersionCode = 295,
            installedPackageName = UpdateVersionLogic.PRODUCTION_APPLICATION_ID,
            isDebugBuild = false,
            nowMs = 2000L
        )
        assertTrue(retry is UpdateCheckResult.UpdateAvailable)
        assertEquals(296, (retry as UpdateCheckResult.UpdateAvailable).manifest.versionCode)
        assertEquals(2, attempts)
    }

    @Test
    fun launchCooldownWindowWorks() {
        val cooldown = UpdateVersionLogic.LAUNCH_COOLDOWN_MS
        assertTrue(UpdateVersionLogic.isWithinCooldown(1000L, 1000L + cooldown - 1L))
        assertFalse(UpdateVersionLogic.isWithinCooldown(1000L, 1000L + cooldown))
        assertFalse(UpdateVersionLogic.isWithinCooldown(0L, 1000L))
    }

    @Test
    fun mergesDynamicGitHubChangelogOverBundledEntries() {
        val bundled = listOf(
            ChangelogEntry(299, "1.0.0-alpha.299", "beta", summary = "Phase 2", notes = "Bundled 299 notes", isLiveSynced = false),
            ChangelogEntry(298, "1.0.0-alpha.298", "beta", summary = "Phase 1", notes = "Bundled 298 notes", isLiveSynced = false),
            ChangelogEntry(300, "1.0.0-alpha.300", "beta", summary = "Future", notes = "Future notes", isLiveSynced = false)
        )
        val dynamic = listOf(
            ChangelogEntry(299, "1.0.0-alpha.299", "beta", notes = "Live edited GitHub 299 notes", isLiveSynced = true)
        )
        val merged = UpdateChangelogStore.mergeEntries(bundled, dynamic, maxVersionCode = 299)
        assertEquals(2, merged.size)
        assertEquals(299, merged[0].versionCode)
        assertEquals("Live edited GitHub 299 notes", merged[0].notes)
        assertEquals("Phase 2", merged[0].summary)
        assertTrue(merged[0].isLiveSynced)
        assertEquals(298, merged[1].versionCode)
        assertFalse(merged[1].isLiveSynced)
    }

    private fun dualArchManifestJson(
        channel: String = "beta",
        versionCode: Int = 314,
        versionName: String = "1.0.0-beta.2"
    ): String = """
        {
          "schemaVersion": 2,
          "appId": "com.vinchord.player",
          "channel": "$channel",
          "versionName": "$versionName",
          "versionCode": $versionCode,
          "minSupportedVersionCode": 0,
          "mandatory": false,
          "releaseTag": "vinchord-build-$versionCode",
          "releaseUrl": "https://github.com/ggpandas-netizen/VinChord/releases/tag/vinchord-build-$versionCode",
          "apkUrl": "https://github.com/ggpandas-netizen/VinChord/releases/download/vinchord-build-$versionCode/VinChord-arm64-v8a.apk",
          "sha256": "$validSha",
          "size": 25000000,
          "source": {
            "url": "https://github.com/ggpandas-netizen/VinChord/releases/download/vinchord-build-$versionCode/VinChord-Source.zip",
            "sha256": "$trustedCertSha"
          },
          "variants": {
            "arm64-v8a": {
              "apkUrl": "https://github.com/ggpandas-netizen/VinChord/releases/download/vinchord-build-$versionCode/VinChord-arm64-v8a.apk",
              "sha256": "$validSha",
              "size": 25000000
            },
            "armeabi-v7a": {
              "apkUrl": "https://github.com/ggpandas-netizen/VinChord/releases/download/vinchord-build-$versionCode/VinChord-armeabi-v7a.apk",
              "sha256": "$otherSha",
              "size": 22000000
            }
          },
          "releaseNotes": "Dual-architecture release"
        }
    """.trimIndent()

    @Test
    fun selectsArm64AndArmv7VariantsBySupportedAbis() {
        val raw = dualArchManifestJson()

        val arm64 = UpdateManifest.fromJson(raw, supportedAbis = listOf("arm64-v8a", "armeabi-v7a"))
        assertNotNull(arm64)
        assertEquals("arm64-v8a", arm64!!.selectedAbi)
        assertEquals("VinChord-arm64-v8a.apk", arm64.apkFileName)
        assertEquals(validSha, arm64.apkSha256)
        assertEquals(25_000_000L, arm64.apkSizeBytes)
        assertNotNull(arm64.sourceArchive)
        assertEquals(trustedCertSha, arm64.sourceArchive!!.sha256)

        val armv7 = UpdateManifest.fromJson(raw, supportedAbis = listOf("armeabi-v7a"))
        assertNotNull(armv7)
        assertEquals("armeabi-v7a", armv7!!.selectedAbi)
        assertEquals("VinChord-armeabi-v7a.apk", armv7.apkFileName)
        assertEquals(otherSha, armv7.apkSha256)
        assertEquals(22_000_000L, armv7.apkSizeBytes)

        val (unsupported, reason) = UpdateManifest.parseWithReason(raw, supportedAbis = listOf("x86_64", "x86"))
        assertNull(unsupported)
        assertNotNull(reason)
        assertTrue(reason!!.startsWith(UpdateManifest.UNSUPPORTED_ABI_REASON_PREFIX))
    }

    @Test
    fun repositoryRejectsUnsupportedAbiWithoutRetry() = runTest {
        val repo = GitHubUpdateRepository(
            supportedAbisProvider = { listOf("x86_64") },
            httpFetcher = {
                GitHubUpdateRepository.HttpResult.Success(dualArchManifestJson(channel = "beta", versionCode = 314))
            }
        )
        val res = repo.fetchLatestForChannel(
            selectedChannel = UpdateChannel.BETA,
            installedVersionCode = 313,
            installedPackageName = UpdateVersionLogic.PRODUCTION_APPLICATION_ID,
            isDebugBuild = false,
            nowMs = 5000L
        )
        assertTrue(res is UpdateCheckResult.Error)
        assertFalse((res as UpdateCheckResult.Error).retryable)
    }

    @Test
    fun rejectsEmptyOrMissingMatchingVariantInDualArchManifest() {
        val emptyVariantsJson = """
            {
              "schemaVersion": 2,
              "appId": "com.vinchord.player",
              "channel": "beta",
              "versionName": "1.0.0-beta.2",
              "versionCode": 314,
              "minSupportedVersionCode": 0,
              "mandatory": false,
              "releaseTag": "vinchord-build-314",
              "releaseUrl": "https://github.com/ggpandas-netizen/VinChord/releases/tag/vinchord-build-314",
              "variants": {},
              "releaseNotes": "Empty variants"
            }
        """.trimIndent()
        val (emptyParsed, emptyReason) = UpdateManifest.parseWithReason(emptyVariantsJson, supportedAbis = listOf("arm64-v8a"))
        assertNull(emptyParsed)
        assertEquals("empty variants map", emptyReason)

        val arm64OnlyJson = """
            {
              "schemaVersion": 2,
              "appId": "com.vinchord.player",
              "channel": "beta",
              "versionName": "1.0.0-beta.2",
              "versionCode": 314,
              "minSupportedVersionCode": 0,
              "mandatory": false,
              "releaseTag": "vinchord-build-314",
              "releaseUrl": "https://github.com/ggpandas-netizen/VinChord/releases/tag/vinchord-build-314",
              "variants": {
                "arm64-v8a": {
                  "apkUrl": "https://github.com/ggpandas-netizen/VinChord/releases/download/vinchord-build-314/VinChord-arm64-v8a.apk",
                  "sha256": "$validSha",
                  "size": 25000000
                }
              },
              "releaseNotes": "ARM64 only"
            }
        """.trimIndent()
        val (armv7Parsed, armv7Reason) = UpdateManifest.parseWithReason(arm64OnlyJson, supportedAbis = listOf("armeabi-v7a"))
        assertNull(armv7Parsed)
        assertNotNull(armv7Reason)
        assertTrue(armv7Reason!!.startsWith(UpdateManifest.UNSUPPORTED_ABI_REASON_PREFIX))
    }

    // -------------------------------------------------------------------------
    // OTA Reliability Regression Tests
    // -------------------------------------------------------------------------

    @Test
    fun missingStableManifestReturnsRetryableErrorInsteadOfUpToDate() = runTest {
        val repo = GitHubUpdateRepository(
            httpFetcher = { GitHubUpdateRepository.HttpResult.NotFound }
        )

        val result = repo.fetchLatestForChannel(
            selectedChannel = UpdateChannel.STABLE,
            installedVersionCode = 340,
            installedPackageName = UpdateVersionLogic.PRODUCTION_APPLICATION_ID,
            isDebugBuild = false,
            nowMs = 10_000L
        )

        assertTrue(result is UpdateCheckResult.Error)
        val err = result as UpdateCheckResult.Error
        assertTrue(err.retryable)
        assertTrue(err.message.contains("404"))
    }

    @Test
    fun missingBetaManifestStillFallsBackToValidStableManifest() = runTest {
        val repo = GitHubUpdateRepository(
            httpFetcher = { url ->
                when (url) {
                    GitHubUpdateRepository.BETA_MANIFEST_URL -> GitHubUpdateRepository.HttpResult.NotFound
                    GitHubUpdateRepository.STABLE_MANIFEST_URL ->
                        GitHubUpdateRepository.HttpResult.Success(
                            workflowManifestJson(channel = "stable", versionCode = 345, versionName = "1.1.0")
                        )
                    else -> GitHubUpdateRepository.HttpResult.NotFound
                }
            }
        )

        val result = repo.fetchLatestForChannel(
            selectedChannel = UpdateChannel.BETA,
            installedVersionCode = 340,
            installedPackageName = UpdateVersionLogic.PRODUCTION_APPLICATION_ID,
            isDebugBuild = false,
            nowMs = 10_000L
        )

        assertTrue(result is UpdateCheckResult.UpdateAvailable)
        val available = result as UpdateCheckResult.UpdateAvailable
        assertEquals(UpdateChannel.STABLE, available.manifest.channel)
        assertEquals(345, available.manifest.versionCode)
    }

    @Test
    fun missingBothBetaAndStableManifestsReturnsRetryableError() = runTest {
        val repo = GitHubUpdateRepository(
            httpFetcher = { GitHubUpdateRepository.HttpResult.NotFound }
        )

        val result = repo.fetchLatestForChannel(
            selectedChannel = UpdateChannel.BETA,
            installedVersionCode = 340,
            installedPackageName = UpdateVersionLogic.PRODUCTION_APPLICATION_ID,
            isDebugBuild = false,
            nowMs = 10_000L
        )

        assertTrue(result is UpdateCheckResult.Error)
        assertTrue((result as UpdateCheckResult.Error).retryable)
    }

    @Test
    fun invalidManifestReturnsRetryableErrorInsteadOfUpToDate() = runTest {
        val repo = GitHubUpdateRepository(
            httpFetcher = { GitHubUpdateRepository.HttpResult.Success("{invalid-json") }
        )

        val result = repo.fetchLatestForChannel(
            selectedChannel = UpdateChannel.STABLE,
            installedVersionCode = 340,
            installedPackageName = UpdateVersionLogic.PRODUCTION_APPLICATION_ID,
            isDebugBuild = false,
            nowMs = 10_000L
        )

        assertTrue(result is UpdateCheckResult.Error)
        assertTrue((result as UpdateCheckResult.Error).retryable)
    }

    @Test
    fun genuineNoUpdateResponseStillReturnsUpToDate() = runTest {
        val repo = GitHubUpdateRepository(
            httpFetcher = {
                GitHubUpdateRepository.HttpResult.Success(
                    workflowManifestJson(channel = "stable", versionCode = 342, versionName = "1.0.0")
                )
            }
        )

        val result = repo.fetchLatestForChannel(
            selectedChannel = UpdateChannel.STABLE,
            installedVersionCode = 342,
            installedPackageName = UpdateVersionLogic.PRODUCTION_APPLICATION_ID,
            isDebugBuild = false,
            nowMs = 15_000L
        )

        assertTrue(result is UpdateCheckResult.UpToDate)
        val upToDate = result as UpdateCheckResult.UpToDate
        assertEquals(15_000L, upToDate.checkedAtMs)
        assertEquals(342, upToDate.currentManifest?.versionCode)
    }

    @Test
    fun betaChannelSelectsNewerBetaOverOlderStableAndNewerStableOverOlderBeta() = runTest {
        val betaNewerRepo = GitHubUpdateRepository(
            httpFetcher = { url ->
                when (url) {
                    GitHubUpdateRepository.BETA_MANIFEST_URL ->
                        GitHubUpdateRepository.HttpResult.Success(
                            workflowManifestJson(channel = "beta", versionCode = 346, versionName = "1.0.0-beta.34")
                        )
                    GitHubUpdateRepository.STABLE_MANIFEST_URL ->
                        GitHubUpdateRepository.HttpResult.Success(
                            workflowManifestJson(channel = "stable", versionCode = 344, versionName = "1.0.0")
                        )
                    else -> GitHubUpdateRepository.HttpResult.NotFound
                }
            }
        )
        val betaWins = betaNewerRepo.fetchLatestForChannel(
            selectedChannel = UpdateChannel.BETA,
            installedVersionCode = 342,
            installedPackageName = UpdateVersionLogic.PRODUCTION_APPLICATION_ID,
            isDebugBuild = false,
            nowMs = 20_000L
        )
        assertTrue(betaWins is UpdateCheckResult.UpdateAvailable)
        val betaAvailable = betaWins as UpdateCheckResult.UpdateAvailable
        assertEquals(UpdateChannel.BETA, betaAvailable.manifest.channel)
        assertEquals(346, betaAvailable.manifest.versionCode)

        val stableNewerRepo = GitHubUpdateRepository(
            httpFetcher = { url ->
                when (url) {
                    GitHubUpdateRepository.BETA_MANIFEST_URL ->
                        GitHubUpdateRepository.HttpResult.Success(
                            workflowManifestJson(channel = "beta", versionCode = 344, versionName = "1.0.0-beta.32")
                        )
                    GitHubUpdateRepository.STABLE_MANIFEST_URL ->
                        GitHubUpdateRepository.HttpResult.Success(
                            workflowManifestJson(channel = "stable", versionCode = 348, versionName = "1.1.0")
                        )
                    else -> GitHubUpdateRepository.HttpResult.NotFound
                }
            }
        )
        val stableWins = stableNewerRepo.fetchLatestForChannel(
            selectedChannel = UpdateChannel.BETA,
            installedVersionCode = 342,
            installedPackageName = UpdateVersionLogic.PRODUCTION_APPLICATION_ID,
            isDebugBuild = false,
            nowMs = 20_000L
        )
        assertTrue(stableWins is UpdateCheckResult.UpdateAvailable)
        val stableAvailable = stableWins as UpdateCheckResult.UpdateAvailable
        assertEquals(UpdateChannel.STABLE, stableAvailable.manifest.channel)
        assertEquals(348, stableAvailable.manifest.versionCode)
    }

    @Test
    fun slowDiskHydrationCannotOverwriteNewerNetworkUpdateResult() = runBlocking {
        val hydrationGate = CompletableDeferred<Unit>()
        val prefsGateway = FakeUpdatePreferencesGateway(
            initial = StoredUpdatePrefs(
                channel = UpdateChannel.BETA,
                lastSuccessfulCheckMs = 5_000L,
                cachedManifestJson = "" // Stale disk state would hydrate as UpToDate
            ),
            firstReadGate = hydrationGate
        )
        val repo = GitHubUpdateRepository(
            httpFetcher = { url ->
                when (url) {
                    GitHubUpdateRepository.BETA_MANIFEST_URL ->
                        GitHubUpdateRepository.HttpResult.Success(
                            workflowManifestJson(channel = "beta", versionCode = 350, versionName = "1.0.0-beta.38")
                        )
                    else -> GitHubUpdateRepository.HttpResult.NotFound
                }
            }
        )
        val managerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val manager = UpdateManager(
                prefsStore = prefsGateway,
                repository = repo,
                installedVersionCode = 342,
                scope = managerScope,
                clockMs = { 50_000L }
            )

            // Launch network check while disk hydration is still suspended on hydrationGate
            val checkDeferred = async { manager.checkForUpdates(force = true, fromBackground = false) }
            // Release slow disk hydration after network check has already been requested
            hydrationGate.complete(Unit)

            val result = checkDeferred.await()
            assertTrue(result is UpdateCheckResult.UpdateAvailable)
            assertEquals(350, (result as UpdateCheckResult.UpdateAvailable).manifest.versionCode)

            // Final UI state must hold the newer network result, never overwritten by stale UpToDate
            val finalCheck = manager.uiState.value.checkResult
            assertTrue(finalCheck is UpdateCheckResult.UpdateAvailable)
            val available = finalCheck as UpdateCheckResult.UpdateAvailable
            assertEquals(350, available.manifest.versionCode)
            assertFalse(available.fromCache)
        } finally {
            managerScope.cancel()
        }
    }

    @Test
    fun failedDiskHydrationStillUnblocksNetworkUpdateChecks() = runBlocking {
        val prefsGateway = FakeUpdatePreferencesGateway(
            initial = StoredUpdatePrefs(channel = UpdateChannel.STABLE),
            failFirstRead = true
        )
        val repo = GitHubUpdateRepository(
            httpFetcher = {
                GitHubUpdateRepository.HttpResult.Success(
                    workflowManifestJson(channel = "stable", versionCode = 351, versionName = "1.2.0")
                )
            }
        )
        val managerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val manager = UpdateManager(
                prefsStore = prefsGateway,
                repository = repo,
                installedVersionCode = 342,
                scope = managerScope,
                clockMs = { 60_000L }
            )

            val result = manager.checkForUpdates(force = true, fromBackground = false)
            assertTrue(result is UpdateCheckResult.UpdateAvailable)
            assertEquals(351, (result as UpdateCheckResult.UpdateAvailable).manifest.versionCode)
        } finally {
            managerScope.cancel()
        }
    }

    @Test
    fun duplicateConcurrentUpdateChecksCoalesceWithoutConflictingState() = runBlocking {
        val fetchCount = AtomicInteger(0)
        val fetchStarted = CountDownLatch(1)
        val allowFetchFinish = CountDownLatch(1)

        val prefsGateway = FakeUpdatePreferencesGateway(
            initial = StoredUpdatePrefs(channel = UpdateChannel.STABLE)
        )
        val repo = GitHubUpdateRepository(
            httpFetcher = {
                fetchCount.incrementAndGet()
                fetchStarted.countDown()
                allowFetchFinish.await(5, TimeUnit.SECONDS)
                GitHubUpdateRepository.HttpResult.Success(
                    workflowManifestJson(channel = "stable", versionCode = 352, versionName = "1.3.0")
                )
            }
        )
        val managerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val manager = UpdateManager(
                prefsStore = prefsGateway,
                repository = repo,
                installedVersionCode = 342,
                scope = managerScope,
                clockMs = { 70_000L }
            )

            val first = async(Dispatchers.IO) { manager.checkForUpdates(force = true, fromBackground = false) }
            assertTrue(fetchStarted.await(5, TimeUnit.SECONDS))
            val second = async(Dispatchers.IO) { manager.checkForUpdates(force = true, fromBackground = false) }
            // Give second caller a moment to join the in-flight check before releasing HTTP response
            Thread.sleep(50L)
            allowFetchFinish.countDown()

            val firstResult = first.await()
            val secondResult = second.await()

            assertEquals(1, fetchCount.get())
            assertTrue(firstResult is UpdateCheckResult.UpdateAvailable)
            assertTrue(secondResult is UpdateCheckResult.UpdateAvailable)
            assertEquals(352, (firstResult as UpdateCheckResult.UpdateAvailable).manifest.versionCode)
            assertEquals(352, (secondResult as UpdateCheckResult.UpdateAvailable).manifest.versionCode)
            assertTrue(manager.uiState.value.checkResult is UpdateCheckResult.UpdateAvailable)
        } finally {
            managerScope.cancel()
        }
    }

    @Test
    fun networkFailureInManagerDoesNotStampCooldownAndRemainsRetryable() = runBlocking {
        val attempts = AtomicInteger(0)
        val prefsGateway = FakeUpdatePreferencesGateway(
            initial = StoredUpdatePrefs(channel = UpdateChannel.STABLE)
        )
        val repo = GitHubUpdateRepository(
            httpFetcher = {
                if (attempts.incrementAndGet() == 1) {
                    GitHubUpdateRepository.HttpResult.NetworkError(
                        title = "No internet connection",
                        message = "Offline"
                    )
                } else {
                    GitHubUpdateRepository.HttpResult.Success(
                        workflowManifestJson(channel = "stable", versionCode = 353, versionName = "1.4.0")
                    )
                }
            }
        )
        val managerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val manager = UpdateManager(
                prefsStore = prefsGateway,
                repository = repo,
                installedVersionCode = 342,
                scope = managerScope,
                clockMs = { 80_000L }
            )

            val first = manager.checkForUpdates(force = false, fromBackground = false)
            assertTrue(first is UpdateCheckResult.Error)
            assertTrue((first as UpdateCheckResult.Error).retryable)
            assertEquals(0L, prefsGateway.current.lastSuccessfulCheckMs)

            // Even with force = false, a subsequent check retries because no successful check was recorded
            val second = manager.checkForUpdates(force = false, fromBackground = false)
            assertTrue(second is UpdateCheckResult.UpdateAvailable)
            assertEquals(353, (second as UpdateCheckResult.UpdateAvailable).manifest.versionCode)
            assertEquals(80_000L, prefsGateway.current.lastSuccessfulCheckMs)
        } finally {
            managerScope.cancel()
        }
    }
}

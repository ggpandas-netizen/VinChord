package com.vinchord.player

import com.vinchord.player.update.UpdateChannel
import com.vinchord.player.update.UpdateCheckResult
import com.vinchord.player.update.UpdateManifest
import com.vinchord.player.update.UpdateVersionLogic
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BetaReadinessTest {

    @Test
    fun bundledChangelogJson_containsCurrentBuild314Beta2AndDescendingOrder() {
        val candidates = listOf(
            File("src/main/assets/changelog.json"),
            File("app/src/main/assets/changelog.json")
        )
        val file = candidates.firstOrNull { it.isFile }
        assertNotNull("Expected bundled assets/changelog.json to exist", file)

        val arr = JSONArray(file!!.readText())
        assertTrue("Expected at least 1 changelog entry", arr.length() >= 1)

        val latest = arr.getJSONObject(0)
        assertEquals(314, latest.getInt("versionCode"))
        assertEquals("1.0.0-beta.2", latest.getString("versionName"))
        assertTrue(latest.getJSONArray("notes").length() >= 3)

        var prevCode = Int.MAX_VALUE
        for (i in 0 until arr.length()) {
            val code = arr.getJSONObject(i).getInt("versionCode")
            assertTrue("Expected descending versionCode order at index $i", code < prevCode)
            prevCode = code
        }
    }

    @Test
    fun betaOtaManifest_triggersUpdateAvailableFromBuild303To304() {
        val sha = "a".repeat(64)
        val manifest = UpdateManifest(
            applicationId = UpdateVersionLogic.PRODUCTION_APPLICATION_ID,
            channel = UpdateChannel.BETA,
            versionName = "1.0.0-beta.2",
            versionCode = 304,
            minSupportedVersionCode = 0,
            apkFileName = "VinChord-v1.0.0-beta.2-code304-release.apk",
            apkUrl = "https://github.com/ggpandas-netizen/VinChordOTAUpdate/releases/download/v1.0.0-beta.2/VinChord-v1.0.0-beta.2-code304-release.apk",
            apkSha256 = sha,
            apkSizeBytes = 25_000_000L,
            releaseNotes = "Beta 2 update",
            mandatory = false,
            releaseTag = "v1.0.0-beta.2",
            publishedAt = "2026-12-20",
            releaseUrl = "https://github.com/ggpandas-netizen/VinChordOTAUpdate/releases/tag/v1.0.0-beta.2"
        )

        val roundTripped = UpdateManifest.fromJson(manifest.toJson())
        assertNotNull(roundTripped)
        assertEquals(304, roundTripped!!.versionCode)

        val result = UpdateVersionLogic.evaluateCandidates(
            candidates = listOf(roundTripped),
            selectedChannel = UpdateChannel.BETA,
            installedVersionCode = 303,
            installedPackageName = UpdateVersionLogic.PRODUCTION_APPLICATION_ID,
            isDebugBuild = false,
            checkedAtMs = 1_700_000_000_000L
        )
        assertTrue(result is UpdateCheckResult.UpdateAvailable)
        assertEquals(304, (result as UpdateCheckResult.UpdateAvailable).manifest.versionCode)
    }
}

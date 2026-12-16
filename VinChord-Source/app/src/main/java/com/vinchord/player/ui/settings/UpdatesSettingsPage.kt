package com.vinchord.player.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import com.vinchord.player.update.ApkVerificationResult
import com.vinchord.player.update.UpdateChannel
import com.vinchord.player.update.UpdateCheckResult
import com.vinchord.player.update.UpdateDownloadState
import com.vinchord.player.update.UpdateInstallState
import com.vinchord.player.update.UpdateInstaller
import com.vinchord.player.update.ChangelogEntry
import com.vinchord.player.update.UpdateManager
import java.text.DateFormat
import java.util.Date

@Composable
fun UpdatesSettingsPage(
    updateManager: UpdateManager
) {
    val context = LocalContext.current
    val state by updateManager.uiState.collectAsState()
    val accent = LocalVinylDynamicAccent.current
    val cardColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Installed Version & Check Status Card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = cardColor,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.SystemUpdate,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "VinChord ${state.installedVersionName}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Build ${state.installedVersionCode} · ${state.selectedChannel.label} channel",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                val lastCheckText = if (state.lastSuccessfulCheckMs > 0L) {
                    "Last checked: ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(state.lastSuccessfulCheckMs))}"
                } else {
                    "Last checked: Never"
                }
                Text(
                    text = lastCheckText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                val isChecking = state.checkResult is UpdateCheckResult.Checking
                Button(
                    onClick = { updateManager.triggerManualCheck() },
                    enabled = !isChecking && !state.isDebugBuild,
                    colors = ButtonDefaults.buttonColors(containerColor = accent),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isChecking) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Checking GitHub Releases…")
                    } else {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Check for Updates")
                    }
                }
            }
        }

        // 2. Release Channel Selector (Stable vs Beta)
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = cardColor,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Update Channel",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Stable receives verified public releases only. Beta receives pre-releases as well as newer Stable releases. Downgrades are always blocked.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    UpdateChannel.entries.forEach { channel ->
                        val selected = state.selectedChannel == channel
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) accent else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { updateManager.selectChannel(channel) }
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = channel.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) accent else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = channel.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Check Result / Available Update / Download / Verification / Install Card
        when (val result = state.checkResult) {
            UpdateCheckResult.Idle -> Unit

            UpdateCheckResult.Checking -> {
                StatusBannerCard(
                    cardColor = cardColor,
                    icon = Icons.Default.Refresh,
                    iconTint = accent,
                    title = "Checking for updates…",
                    subtitle = "Contacting GitHub Releases (ggpandas-netizen/VinChordOTAUpdate)."
                )
            }

            UpdateCheckResult.DebugBuildBlocked -> {
                StatusBannerCard(
                    cardColor = cardColor,
                    icon = Icons.Default.Security,
                    iconTint = MaterialTheme.colorScheme.tertiary,
                    title = "Debug build detected",
                    subtitle = "In-app OTA updates only apply to signed Release builds of com.vinchord.player so Debug and Release installs never conflict."
                )
            }

            is UpdateCheckResult.UpToDate -> {
                StatusBannerCard(
                    cardColor = cardColor,
                    icon = Icons.Default.CheckCircle,
                    iconTint = Color(0xFF2E7D32),
                    title = "VinChord is up to date",
                    subtitle = "You are on the latest ${state.selectedChannel.label} release."
                )
            }

            is UpdateCheckResult.IncompatibleNewerInstalled -> {
                StatusBannerCard(
                    cardColor = cardColor,
                    icon = Icons.Default.Security,
                    iconTint = accent,
                    title = "No compatible ${result.channel.label} update",
                    subtitle = "Your installed build (${result.installedVersionCode}) is newer than the latest ${result.channel.label} release (build ${result.latestChannelVersionCode}). Downgrades are blocked to protect your library and settings."
                )
            }

            is UpdateCheckResult.UnsupportedMinVersion -> {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = cardColor,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Manual update required",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "This release requires build ${result.minSupportedVersionCode} or newer for direct OTA updates (you have build ${result.installedVersionCode}).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (result.releaseUrl.startsWith("https://")) {
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(result.releaseUrl)))
                                    }
                                },
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("Open GitHub Release")
                            }
                        }
                    }
                }
            }

            is UpdateCheckResult.Error -> {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = cardColor,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Text(
                                text = result.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        Text(
                            text = result.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (result.retryable) {
                            OutlinedButton(
                                onClick = { updateManager.triggerManualCheck() },
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("Retry Check")
                            }
                        }
                    }
                }
            }

            is UpdateCheckResult.UpdateAvailable -> {
                val manifest = result.manifest
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = cardColor,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "VinChord ${manifest.versionName}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Build ${manifest.versionCode} · ${manifest.channel.label} · ${formatBytes(manifest.apkSizeBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (manifest.mandatory) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.errorContainer
                                ) {
                                    Text(
                                        text = "Recommended",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        if (manifest.releaseNotes.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Release Notes",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = accent
                                    )
                                    FormattedReleaseNotes(
                                        rawNotes = manifest.releaseNotes,
                                        accent = accent,
                                        compact = false
                                    )
                                }
                            }
                        }

                        when (val dl = state.downloadState) {
                            UpdateDownloadState.Idle -> {
                                Button(
                                    onClick = { updateManager.startDownload(manifest) },
                                    colors = ButtonDefaults.buttonColors(containerColor = accent),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Download Update (${formatBytes(manifest.apkSizeBytes)})")
                                }
                            }

                            is UpdateDownloadState.Downloading -> {
                                val smoothProgress by animateFloatAsState(
                                    targetValue = dl.progress.coerceIn(0f, 1f),
                                    animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
                                    label = "settingsUpdateDownloadProgress"
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = if (dl.bytesDownloaded <= 0L) "Connecting…" else "Downloading… ${(dl.progress * 100).toInt()}%",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "${formatBytes(dl.bytesDownloaded)} / ${formatBytes(dl.totalBytes)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (dl.bytesDownloaded <= 0L) {
                                        LinearProgressIndicator(
                                            color = accent,
                                            trackColor = accent.copy(alpha = 0.16f),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(6.dp)
                                                .clip(RoundedCornerShape(999.dp))
                                        )
                                    } else {
                                        LinearProgressIndicator(
                                            progress = { smoothProgress },
                                            color = accent,
                                            trackColor = accent.copy(alpha = 0.16f),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(6.dp)
                                                .clip(RoundedCornerShape(999.dp))
                                        )
                                    }
                                    TextButton(onClick = { updateManager.cancelDownload() }) {
                                        Text("Pause / Cancel")
                                    }
                                }
                            }

                            is UpdateDownloadState.Verifying -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = accent)
                                    Text(
                                        text = "Verifying SHA-256 & signing certificate…",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }

                            is UpdateDownloadState.ReadyToInstall -> {
                                VerificationChecklist(verification = dl.verification)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Button(
                                        onClick = { updateManager.launchInstall(context) },
                                        colors = ButtonDefaults.buttonColors(containerColor = accent),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Default.InstallMobile, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Install Update")
                                    }
                                    OutlinedButton(
                                        onClick = { updateManager.deleteDownloadedUpdate() },
                                        shape = RoundedCornerShape(14.dp)
                                    ) {
                                        Icon(Icons.Default.DeleteOutline, contentDescription = "Delete downloaded APK", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }

                            is UpdateDownloadState.Error -> {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = dl.message,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                    if (dl.canRetry) {
                                        OutlinedButton(
                                            onClick = { updateManager.startDownload(manifest) },
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Text("Retry Download")
                                        }
                                    }
                                }
                            }
                        }

                        // Installer permission / handoff feedback
                        when (val inst = state.installState) {
                            UpdateInstallState.Idle -> Unit
                            UpdateInstallState.LaunchingInstaller -> {
                                Text(
                                    text = "Opening Android's package installer. Confirm installation there—if you cancel, the verified APK stays saved here.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            UpdateInstallState.NeedsUnknownSourcesPermission -> {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "Allow app installs from VinChord",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "Android requires permission for VinChord to launch the installer for GitHub Releases updates. Enable it in Settings, then return and tap Install Update.",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                        OutlinedButton(
                                            onClick = {
                                                UpdateInstaller.openUnknownSourcesSettings(context)
                                                updateManager.clearInstallPromptState()
                                            },
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Text("Open Install Permission Settings")
                                        }
                                    }
                                }
                            }
                            UpdateInstallState.Cancelled -> {
                                Text(
                                    text = "Installation was cancelled. The verified APK is still ready whenever you want to install.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            is UpdateInstallState.Error -> {
                                Text(
                                    text = inst.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Dynamic Change Record for Installed Build (+ Recent History)
        if (state.changelogEntries.isNotEmpty()) {
            InstalledChangeRecordCard(
                installedVersionCode = state.installedVersionCode,
                entries = state.changelogEntries,
                cardColor = cardColor,
                accent = accent
            )
        }
    }
}

@Composable
private fun InstalledChangeRecordCard(
    installedVersionCode: Int,
    entries: List<ChangelogEntry>,
    cardColor: Color,
    accent: Color
) {
    val currentEntry = entries.firstOrNull { it.versionCode == installedVersionCode } ?: entries.first()
    val previousEntries = entries.filter { it.versionCode != currentEntry.versionCode }
    var showPrevious by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cardColor,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "What's in Your Version",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "v${currentEntry.versionName} · Build ${currentEntry.versionCode}" +
                            if (currentEntry.publishedAt.isNotBlank()) " · ${currentEntry.publishedAt}" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = accent.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = if (currentEntry.isLiveSynced) "Live Synced" else "Bundled",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = accent,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            if (currentEntry.summary.isNotBlank()) {
                Text(
                    text = currentEntry.summary,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            FormattedReleaseNotes(
                rawNotes = currentEntry.notes,
                accent = accent,
                compact = false
            )

            if (previousEntries.isNotEmpty()) {
                TextButton(
                    onClick = { showPrevious = !showPrevious },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (showPrevious) "Hide Previous Builds"
                        else "View Previous Builds (${previousEntries.size})"
                    )
                }

                if (showPrevious) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        previousEntries.forEach { entry ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "v${entry.versionName} · Build ${entry.versionCode}" +
                                            if (entry.summary.isNotBlank()) " — ${entry.summary}" else "",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    FormattedReleaseNotes(
                                        rawNotes = entry.notes,
                                        accent = accent,
                                        compact = true
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VerificationChecklist(verification: ApkVerificationResult) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color(0xFF2E7D32).copy(alpha = 0.12f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.VerifiedUser,
                contentDescription = null,
                tint = Color(0xFF2E7D32),
                modifier = Modifier.size(20.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Verified & ready to install",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF2E7D32)
                )
                val checks = buildList {
                    if (verification.sha256Matched) add("SHA-256")
                    if (verification.signatureMatched) add("Release key")
                    if (verification.packageIdMatched) add("Package ID")
                    if (verification.versionNewer) add("Newer build")
                }.joinToString(" · ")
                Text(
                    text = "Passed: $checks",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun StatusBannerCard(
    cardColor: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cardColor,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(18.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(22.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) String.format("%.1f MB", mb) else String.format("%d KB", (bytes / 1024L).coerceAtLeast(1L))
}


private sealed class ReleaseNoteBlock {
    data class Title(val text: String) : ReleaseNoteBlock()
    data class Section(val text: String) : ReleaseNoteBlock()
    data class Bullet(val text: String) : ReleaseNoteBlock()
    data class Paragraph(val text: String) : ReleaseNoteBlock()
}

private val HEADING_INLINE_SPLIT = Regex("""\s+(?=#{2,4}\s+)""")
private val BULLET_INLINE_SPLIT = Regex("""\s+[-•]\s+(?=(?:[A-Z0-9`*]|\*\*))""")

private fun parseReleaseNoteBlocks(rawNotes: String): List<ReleaseNoteBlock> {
    if (rawNotes.isBlank()) return emptyList()

    // 1. Normalize line breaks & restore structure if GitHub Actions collapsed newlines into spaces
    val normalized = rawNotes
        .replace("\r\n", "\n")
        .replace("\\n", "\n")
        .replace(HEADING_INLINE_SPLIT, "\n")

    val expandedLines = buildList {
        normalized.lines().forEach { rawLine ->
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) return@forEach

            // Handle flattened "## Heading ### Subheading" or "### Section - Bullet 1 - Bullet 2"
            if (trimmed.startsWith("#")) {
                val bulletMatch = BULLET_INLINE_SPLIT.find(trimmed)
                if (bulletMatch != null) {
                    val headingPart = trimmed.substring(0, bulletMatch.range.first).trim()
                    val restPart = trimmed.substring(bulletMatch.range.first).trim()
                    if (headingPart.isNotEmpty()) add(headingPart)
                    restPart.split(BULLET_INLINE_SPLIT).forEach { seg ->
                        val cleaned = seg.trim().removePrefix("-").removePrefix("•").trim()
                        if (cleaned.isNotEmpty()) add("- $cleaned")
                    }
                } else {
                    add(trimmed)
                }
            } else if (trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("• ")) {
                val content = trimmed.drop(2).trim()
                val parts = content.split(BULLET_INLINE_SPLIT)
                parts.forEach { seg ->
                    val cleaned = seg.trim()
                    if (cleaned.isNotEmpty()) add("- $cleaned")
                }
            } else {
                val parts = trimmed.split(BULLET_INLINE_SPLIT)
                if (parts.size > 1) {
                    parts.forEachIndexed { idx, seg ->
                        val cleaned = seg.trim()
                        if (cleaned.isNotEmpty()) {
                            if (idx == 0) add(cleaned) else add("- $cleaned")
                        }
                    }
                } else {
                    add(trimmed)
                }
            }
        }
    }

    val blocks = mutableListOf<ReleaseNoteBlock>()
    expandedLines.forEach { line ->
        when {
            line.startsWith("### ") || line.startsWith("#### ") -> {
                val text = line.dropWhile { it == '#' }.trim()
                if (text.isNotEmpty()) blocks += ReleaseNoteBlock.Section(text)
            }
            line.startsWith("## ") || line.startsWith("# ") -> {
                val text = line.dropWhile { it == '#' }.trim()
                // Skip redundant top banner like "VinChord v1.0.0-beta.1 (Build 304)" already shown in card header
                val isRedundantVersionBanner = text.startsWith("VinChord v", ignoreCase = true) &&
                    text.contains("Build ", ignoreCase = true)
                if (text.isNotEmpty() && !isRedundantVersionBanner) {
                    blocks += ReleaseNoteBlock.Title(text)
                }
            }
            line.startsWith("- ") || line.startsWith("* ") || line.startsWith("• ") -> {
                val text = line.drop(2).trim()
                if (text.isNotEmpty()) blocks += ReleaseNoteBlock.Bullet(text)
            }
            else -> {
                blocks += ReleaseNoteBlock.Paragraph(line)
            }
        }
    }
    return blocks
}

private val INLINE_TOKEN_REGEX = Regex("""(`[^`]+`|\*\*[^*]+\*\*|\*[^*]+\*)""")

private fun buildReleaseNoteAnnotatedString(
    raw: String,
    accent: Color,
    strongColor: Color,
    bodyColor: Color,
    codeBgColor: Color,
    autoBoldLeadIn: Boolean = true
): AnnotatedString {
    val text = raw.replace("->", "→")
    return buildAnnotatedString {
        var cursor = 0

        // Auto-bold concise lead-in label before ":" (e.g. "Animation Polish: ...") when not already markdown-bolded
        if (autoBoldLeadIn && !text.startsWith("**") && !text.startsWith("`")) {
            val colonIdx = text.indexOf(':')
            if (colonIdx in 3..42 && colonIdx + 1 < text.length && text[colonIdx + 1] == ' ') {
                val lead = text.substring(0, colonIdx + 1)
                if (!lead.contains('`') && !lead.contains("http", ignoreCase = true)) {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = strongColor)) {
                        append(lead)
                    }
                    cursor = colonIdx + 1
                }
            }
        }

        val matches = INLINE_TOKEN_REGEX.findAll(text, startIndex = cursor)
        for (match in matches) {
            if (match.range.first > cursor) {
                withStyle(SpanStyle(color = bodyColor)) {
                    append(text.substring(cursor, match.range.first))
                }
            }
            val token = match.value
            when {
                token.startsWith("`") && token.endsWith("`") -> {
                    val inner = token.substring(1, token.length - 1)
                    withStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 0.92.em,
                            color = accent,
                            background = codeBgColor
                        )
                    ) {
                        append(" $inner ")
                    }
                }
                token.startsWith("**") && token.endsWith("**") -> {
                    val inner = token.substring(2, token.length - 2)
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = strongColor)) {
                        append(inner)
                    }
                }
                token.startsWith("*") && token.endsWith("*") -> {
                    val inner = token.substring(1, token.length - 1)
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic, color = strongColor)) {
                        append(inner)
                    }
                }
                else -> append(token)
            }
            cursor = match.range.last + 1
        }
        if (cursor < text.length) {
            withStyle(SpanStyle(color = bodyColor)) {
                append(text.substring(cursor))
            }
        }
    }
}

@Composable
private fun FormattedReleaseNotes(
    rawNotes: String,
    accent: Color,
    compact: Boolean = false
) {
    val blocks = remember(rawNotes) { parseReleaseNoteBlocks(rawNotes) }
    val strongColor = MaterialTheme.colorScheme.onSurface
    val bodyColor = MaterialTheme.colorScheme.onSurfaceVariant
    val codeBgColor = accent.copy(alpha = 0.12f)
    val bodyStyle = if (compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium
    val lineHeight = if (compact) 18.sp else 20.sp

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp)
    ) {
        blocks.forEachIndexed { index, block ->
            when (block) {
                is ReleaseNoteBlock.Title -> {
                    if (index > 0) Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = block.text,
                        style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = strongColor
                    )
                }
                is ReleaseNoteBlock.Section -> {
                    if (index > 0) Spacer(modifier = Modifier.height(if (compact) 4.dp else 6.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(14.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(accent)
                        )
                        Text(
                            text = block.text,
                            style = if (compact) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = strongColor
                        )
                    }
                }
                is ReleaseNoteBlock.Bullet -> {
                    val annotated = remember(block.text, accent, strongColor, bodyColor, codeBgColor) {
                        buildReleaseNoteAnnotatedString(
                            raw = block.text,
                            accent = accent,
                            strongColor = strongColor,
                            bodyColor = bodyColor,
                            codeBgColor = codeBgColor
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = if (compact) 6.dp else 7.dp)
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(accent.copy(alpha = 0.85f))
                        )
                        Text(
                            text = annotated,
                            style = bodyStyle.copy(lineHeight = lineHeight),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                is ReleaseNoteBlock.Paragraph -> {
                    val annotated = remember(block.text, accent, strongColor, bodyColor, codeBgColor) {
                        buildReleaseNoteAnnotatedString(
                            raw = block.text,
                            accent = accent,
                            strongColor = strongColor,
                            bodyColor = bodyColor,
                            codeBgColor = codeBgColor,
                            autoBoldLeadIn = false
                        )
                    }
                    Text(
                        text = annotated,
                        style = bodyStyle.copy(lineHeight = lineHeight)
                    )
                }
            }
        }
    }
}

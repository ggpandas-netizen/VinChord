package com.vinchord.player.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import com.vinchord.player.ui.theme.contrastInkOnFill
import com.vinchord.player.ui.theme.readableAccentOnGlass
import com.vinchord.player.update.UpdateChannel
import com.vinchord.player.update.UpdateCheckResult
import com.vinchord.player.update.UpdateDownloadState
import com.vinchord.player.update.UpdateManifest
import com.vinchord.player.update.UpdateUiState
import java.util.Locale

/**
 * Compact frosted-glass floating update window displayed when VinChord detects a newer
 * verified release. Replaces the top notification strip with a clean modal card showing
 * version details, scrollable release notes / changelog, "Later" and "Update" buttons,
 * and live download progress morphing.
 */
@Composable
fun UpdateAvailableDialog(
    updateState: UpdateUiState,
    dismissedVersionCode: Int,
    onDownload: (UpdateManifest) -> Unit,
    onInstall: () -> Unit,
    onDismiss: (Int) -> Unit,
    onCancelDownload: () -> Unit = {}
) {
    val available = updateState.checkResult as? UpdateCheckResult.UpdateAvailable
    val manifest = available?.manifest ?: return
    if (manifest.versionCode == dismissedVersionCode) return

    val accent = LocalVinylDynamicAccent.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val onAccent = accent.contrastInkOnFill()
    val safeBannerAccent = accent.readableAccentOnGlass(isDarkSurface = isDark)
    val dl = updateState.downloadState

    val parsedLines = remember(manifest.releaseNotes) {
        parseUpdateChangelogLines(manifest.releaseNotes)
    }

    FrostedGlassDialog(
        onDismissRequest = { onDismiss(manifest.versionCode) },
        alignment = Alignment.Center
    ) {
        // Header row: icon badge + title + version/channel pills
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(accent.copy(alpha = if (isDark) 0.22f else 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.SystemUpdate,
                    contentDescription = null,
                    tint = safeBannerAccent,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Update Available",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "v${manifest.versionName} (Build ${manifest.versionCode})",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = safeBannerAccent
                    )
                    if (manifest.apkSizeBytes > 0L) {
                        Text(
                            text = "· ${formatUpdateBytes(manifest.apkSizeBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = accent.copy(alpha = if (isDark) 0.20f else 0.12f)
            ) {
                Text(
                    text = if (manifest.channel == UpdateChannel.BETA) "Beta" else "Stable",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = safeBannerAccent,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                )
            }
        }

        // Scrollable What's New / Changelog box
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.50f else 0.62f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 210.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "What's New",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = safeBannerAccent
                )
                if (parsedLines.isEmpty()) {
                    Text(
                        text = "Includes performance improvements, animation refinements, and bug fixes.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    parsedLines.forEach { item ->
                        if (item.isHeader) {
                            Text(
                                text = item.text,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 6.dp)
                                        .size(5.dp)
                                        .clip(CircleShape)
                                        .background(accent.copy(alpha = 0.85f))
                                )
                                Text(
                                    text = item.text,
                                    style = MaterialTheme.typography.bodySmall,
                                    lineHeight = 17.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Download / Verification / Action controls
        when (dl) {
            is UpdateDownloadState.Downloading -> {
                val dlProgress = if (dl.bytesDownloaded <= 0L) null else dl.progress.coerceIn(0f, 1f)
                val dlSubtitle = if (dl.totalBytes > 0L) {
                    "${formatUpdateBytes(dl.bytesDownloaded)} / ${formatUpdateBytes(dl.totalBytes)}"
                } else {
                    "Preparing download…"
                }
                DownloadProgressMorphButton(
                    phase = DownloadMorphPhase.DOWNLOADING,
                    idleLabel = "Update",
                    progress = dlProgress,
                    subtitle = dlSubtitle,
                    accentColor = accent,
                    onClick = {},
                    onCancel = onCancelDownload
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = { onDismiss(manifest.versionCode) }) {
                        Text("Later (continue in background)")
                    }
                }
            }

            is UpdateDownloadState.Verifying -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = accent
                    )
                    Text(
                        text = "Verifying SHA-256 & signing certificate…",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            is UpdateDownloadState.ReadyToInstall -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = Color(0xFF16A34A),
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Verified and ready to install",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF16A34A)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { onDismiss(manifest.versionCode) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                    ) {
                        Text("Later", fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = onInstall,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = onAccent
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1.35f)
                            .heightIn(min = 44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.InstallMobile,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Install", fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            is UpdateDownloadState.Error -> {
                Text(
                    text = dl.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { onDismiss(manifest.versionCode) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                    ) {
                        Text("Later", fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = { onDownload(manifest) },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = onAccent
                        ),
                        modifier = Modifier
                            .weight(1.35f)
                            .heightIn(min = 44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Retry", fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            UpdateDownloadState.Idle -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { onDismiss(manifest.versionCode) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                    ) {
                        Text("Later", fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = { onDownload(manifest) },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = onAccent
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1.35f)
                            .heightIn(min = 44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Update", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

private data class ChangelogRow(val text: String, val isHeader: Boolean)

private fun parseUpdateChangelogLines(raw: String): List<ChangelogRow> {
    if (raw.isBlank()) return emptyList()
    val out = mutableListOf<ChangelogRow>()
    raw.lineSequence().forEach { line ->
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed == "---" || trimmed == "***") return@forEach
        val cleaned = trimmed
            .replace(Regex("\\*\\*(.*?)\\*\\*"), "$1")
            .replace(Regex("`([^`]+)`"), "$1")
        when {
            cleaned.startsWith("###") || cleaned.startsWith("##") || cleaned.startsWith("#") -> {
                val h = cleaned.trimStart('#').trim()
                if (h.isNotEmpty() && !h.startsWith("VinChord v", ignoreCase = true)) {
                    out.add(ChangelogRow(h, isHeader = true))
                }
            }
            cleaned.startsWith("- ") || cleaned.startsWith("* ") || cleaned.startsWith("• ") -> {
                val b = cleaned.drop(2).trim()
                if (b.isNotEmpty()) out.add(ChangelogRow(b, isHeader = false))
            }
            else -> out.add(ChangelogRow(cleaned, isHeader = false))
        }
    }
    return out
}

private fun formatUpdateBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.1f MB", mb)
}

package com.vinchord.player.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.clip
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import com.vinchord.player.update.UpdateCheckResult
import com.vinchord.player.update.UpdateDownloadState
import com.vinchord.player.update.UpdateManifest
import com.vinchord.player.update.UpdateUiState
import kotlin.math.roundToInt

/**
 * Frosted-glass, accent-aware top banner displayed when VinChord's every-launch background
 * update checker discovers a newer verified release.
 */
@Composable
fun UpdateAvailableBanner(
    updateState: UpdateUiState,
    dismissedVersionCode: Int,
    onDownload: (UpdateManifest) -> Unit,
    onInstall: () -> Unit,
    onDismiss: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val available = updateState.checkResult as? UpdateCheckResult.UpdateAvailable
    val manifest = available?.manifest
    val visible = manifest != null && manifest.versionCode != dismissedVersionCode
    val accent = LocalVinylDynamicAccent.current
    val onAccent = if (accent.luminance() > 0.55f) Color.Black else Color.White

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
        modifier = modifier
    ) {
        if (manifest != null) {
            val dl = updateState.downloadState
            val subtitle = when (dl) {
                is UpdateDownloadState.Downloading -> {
                    if (dl.bytesDownloaded <= 0L) "Connecting to update server…"
                    else "Downloading update · ${(dl.progress * 100f).roundToInt()}%"
                }
                is UpdateDownloadState.Verifying -> "Verifying SHA-256 & signature…"
                is UpdateDownloadState.ReadyToInstall -> "Verified and ready to install"
                is UpdateDownloadState.Error -> dl.message
                UpdateDownloadState.Idle -> "v${manifest.versionName} (Build ${manifest.versionCode}) is available"
            }

            val actionLabel = when (dl) {
                is UpdateDownloadState.Downloading -> if (dl.bytesDownloaded <= 0L) "Starting…" else "${(dl.progress * 100f).roundToInt()}%"
                is UpdateDownloadState.Verifying -> "Checking"
                is UpdateDownloadState.ReadyToInstall -> "Install"
                is UpdateDownloadState.Error -> "Retry"
                UpdateDownloadState.Idle -> "Download"
            }

            val actionEnabled = dl !is UpdateDownloadState.Downloading && dl !is UpdateDownloadState.Verifying

            val rawBannerProgress = (dl as? UpdateDownloadState.Downloading)?.progress?.coerceIn(0f, 1f) ?: 0f
            val smoothBannerProgress by animateFloatAsState(
                targetValue = rawBannerProgress,
                animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
                label = "bannerDownloadProgress"
            )

            QuietGlassSurface(
                shape = RoundedCornerShape(20.dp),
                glassMode = QuietGlassMode.FROSTED_BLUR,
                borderColor = accent.copy(alpha = 0.28f),
                shadowElevation = 8.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = if (dl is UpdateDownloadState.Downloading) 8.dp else 10.dp),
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
                            text = "Update available",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Button(
                        onClick = {
                            if (dl is UpdateDownloadState.ReadyToInstall) {
                                onInstall()
                            } else {
                                onDownload(manifest)
                            }
                        },
                        enabled = actionEnabled,
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = onAccent,
                            disabledContainerColor = accent.copy(alpha = 0.35f),
                            disabledContentColor = onAccent.copy(alpha = 0.75f)
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        modifier = Modifier.heightIn(min = 38.dp)
                    ) {
                        Text(
                            text = actionLabel,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    IconButton(
                        onClick = { onDismiss(manifest.versionCode) },
                        modifier = Modifier.sizeIn(minWidth = 44.dp, minHeight = 44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Dismiss update banner",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                if (dl is UpdateDownloadState.Downloading) {
                    if (dl.bytesDownloaded <= 0L) {
                        LinearProgressIndicator(
                            color = accent,
                            trackColor = accent.copy(alpha = 0.16f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 14.dp, bottom = 10.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(999.dp))
                        )
                    } else {
                        LinearProgressIndicator(
                            progress = { smoothBannerProgress },
                            color = accent,
                            trackColor = accent.copy(alpha = 0.16f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 14.dp, bottom = 10.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(999.dp))
                        )
                    }
                }
                }
            }
        }
    }
}

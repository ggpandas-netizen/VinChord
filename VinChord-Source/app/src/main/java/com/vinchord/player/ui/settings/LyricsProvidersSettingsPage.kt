package com.vinchord.player.ui.settings

import com.vinchord.player.ui.theme.vinylBouncyTouch
import androidx.compose.animation.AnimatedVisibility
import com.vinchord.player.ui.components.ToggleSquashSwitch
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.vinchord.player.lyrics.LyricsProviderCatalog
import com.vinchord.player.lyrics.LyricsProviderDescriptor
import com.vinchord.player.lyrics.LyricsProviderSettings
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import com.vinchord.player.ui.theme.readableAccentOn

/**
 * Dedicated P1.3 Lyrics Providers settings screen:
 * - Global online-lyrics master switch
 * - Enabled providers list with drag-and-drop reordering + accessible up/down priority buttons
 * - Disabled providers list with individual enable/disable toggles
 * - Expandable attribution, license & commercial-status disclosure per provider
 */
@Composable
fun LyricsProvidersSettingsPage(
    providerSettings: LyricsProviderSettings,
    onOnlineLyricsEnabledChanged: (Boolean) -> Unit,
    onProviderSettingsChanged: (enabledOrder: List<String>, disabledIds: Set<String>) -> Unit
) {
    val reconciled = remember(providerSettings) { providerSettings.reconciled() }
    val enabledDescriptors = remember(reconciled.enabledOrder) {
        reconciled.enabledOrder.mapNotNull { LyricsProviderCatalog.BY_ID[it] }
    }
    val disabledDescriptors = remember(reconciled.disabledIds) {
        LyricsProviderCatalog.ALL.filter { it.id in reconciled.disabledIds }
    }
    var expandedLicenseId by remember { mutableStateOf<String?>(null) }

    val accent = LocalVinylDynamicAccent.current
    val density = LocalDensity.current
    val uriHandler = LocalUriHandler.current

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Master online lookup toggle
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "Online Lyrics Lookup",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Embedded tags and local .ttml/.lrc sidecars always take priority. Online providers run sequentially in your order below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                ToggleSquashSwitch(
                    checked = reconciled.onlineLyricsEnabled,
                    onCheckedChange = onOnlineLyricsEnabledChanged
                )
            }
        }

        // Enabled Providers Section
        Text(
            text = "ENABLED PROVIDERS (HOLD & DRAG OR USE ARROWS TO REORDER)",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, top = 4.dp)
        )

        if (enabledDescriptors.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (reconciled.onlineLyricsEnabled) {
                        "No online providers enabled. Enable at least one provider below, or turn off Online Lyrics Lookup to stay strictly offline."
                    } else {
                        "Online lyrics lookup is off. Only embedded tags, local sidecars, and manually imported lyrics will be used."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            var draggingIndex by remember { mutableIntStateOf(-1) }
            var dragOffsetY by remember { mutableFloatStateOf(0f) }
            val swapThresholdPx = with(density) { 68.dp.toPx() }
            val latestReconciled by rememberUpdatedState(reconciled)
            val latestOnChanged by rememberUpdatedState(onProviderSettingsChanged)

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                enabledDescriptors.forEachIndexed { index, desc ->
                    val isDragging = draggingIndex == index
                    ProviderCardRow(
                        descriptor = desc,
                        priorityNumber = index + 1,
                        enabled = true,
                        canMoveUp = index > 0,
                        canMoveDown = index < enabledDescriptors.lastIndex,
                        isDragging = isDragging,
                        isLicenseExpanded = expandedLicenseId == desc.id,
                        onToggleEnabled = {
                            val next = reconciled.disableProvider(desc.id)
                            onProviderSettingsChanged(next.enabledOrder, next.disabledIds)
                        },
                        onMoveUp = {
                            val next = reconciled.moveEnabled(index, index - 1)
                            onProviderSettingsChanged(next.enabledOrder, next.disabledIds)
                        },
                        onMoveDown = {
                            val next = reconciled.moveEnabled(index, index + 1)
                            onProviderSettingsChanged(next.enabledOrder, next.disabledIds)
                        },
                        onToggleLicense = {
                            expandedLicenseId = if (expandedLicenseId == desc.id) null else desc.id
                        },
                        onOpenAttribution = {
                            if (desc.attributionUrl.isNotBlank()) {
                                runCatching { uriHandler.openUri(desc.attributionUrl) }
                            }
                        },
                        modifier = Modifier
                            .zIndex(if (isDragging) 4f else 0f)
                            .graphicsLayer {
                                translationY = if (isDragging) dragOffsetY else 0f
                                scaleX = if (isDragging) 1.02f else 1f
                                scaleY = if (isDragging) 1.02f else 1f
                            }
                            .pointerInput(desc.id) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        draggingIndex = latestReconciled.enabledOrder.indexOf(desc.id)
                                        dragOffsetY = 0f
                                    },
                                    onDragCancel = {
                                        draggingIndex = -1
                                        dragOffsetY = 0f
                                    },
                                    onDragEnd = {
                                        draggingIndex = -1
                                        dragOffsetY = 0f
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        dragOffsetY += dragAmount.y
                                        val curSettings = latestReconciled
                                        val cur = draggingIndex
                                        if (cur >= 0) {
                                            if (dragOffsetY > swapThresholdPx && cur < curSettings.enabledOrder.lastIndex) {
                                                val next = curSettings.moveEnabled(cur, cur + 1)
                                                draggingIndex = cur + 1
                                                dragOffsetY -= swapThresholdPx
                                                latestOnChanged(next.enabledOrder, next.disabledIds)
                                            } else if (dragOffsetY < -swapThresholdPx && cur > 0) {
                                                val next = curSettings.moveEnabled(cur, cur - 1)
                                                draggingIndex = cur - 1
                                                dragOffsetY += swapThresholdPx
                                                latestOnChanged(next.enabledOrder, next.disabledIds)
                                            }
                                        }
                                    }
                                )
                            }
                    )
                }
            }
        }

        // Disabled Providers Section
        if (disabledDescriptors.isNotEmpty()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "DISABLED PROVIDERS (NEVER QUERIED)",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                disabledDescriptors.forEach { desc ->
                    ProviderCardRow(
                        descriptor = desc,
                        priorityNumber = null,
                        enabled = false,
                        canMoveUp = false,
                        canMoveDown = false,
                        isDragging = false,
                        isLicenseExpanded = expandedLicenseId == desc.id,
                        onToggleEnabled = {
                            val next = reconciled.enableProvider(desc.id)
                            onProviderSettingsChanged(next.enabledOrder, next.disabledIds)
                        },
                        onMoveUp = {},
                        onMoveDown = {},
                        onToggleLicense = {
                            expandedLicenseId = if (expandedLicenseId == desc.id) null else desc.id
                        },
                        onOpenAttribution = {
                            if (desc.attributionUrl.isNotBlank()) {
                                runCatching { uriHandler.openUri(desc.attributionUrl) }
                            }
                        }
                    )
                }
            }
        }

        Text(
            text = "Only verified non-scraping community providers are included. AI translation settings remain separate under Translation & Languages.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun ProviderCardRow(
    descriptor: LyricsProviderDescriptor,
    priorityNumber: Int?,
    enabled: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    isDragging: Boolean,
    isLicenseExpanded: Boolean,
    onToggleEnabled: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onToggleLicense: () -> Unit,
    onOpenAttribution: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalVinylDynamicAccent.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isDragging) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainerLow,
        border = if (isDragging) BorderStroke(1.5.dp, accent) else null,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (enabled) {
                    Icon(
                        imageVector = Icons.Default.DragHandle,
                        contentDescription = "Reorder ${descriptor.displayName}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val safeProviderAccent = accent.readableAccentOn(MaterialTheme.colorScheme.surface)
                        if (priorityNumber != null) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = accent.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = "#$priorityNumber",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = safeProviderAccent,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = descriptor.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = "${descriptor.capabilitySummary} · ${descriptor.commercialStatus.badgeLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = accent.readableAccentOn(MaterialTheme.colorScheme.surface).copy(alpha = 0.90f),
                        modifier = Modifier.padding(top = 2.dp)
                    )
                    Text(
                        text = descriptor.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }

                if (enabled) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        IconButton(onClick = onMoveUp, enabled = canMoveUp, modifier = Modifier.size(28.dp).vinylBouncyTouch(pressedScale = 0.88f)) {
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowUp,
                                contentDescription = "Move up",
                                tint = if (canMoveUp) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.30f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(onClick = onMoveDown, enabled = canMoveDown, modifier = Modifier.size(28.dp).vinylBouncyTouch(pressedScale = 0.88f)) {
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = "Move down",
                                tint = if (canMoveDown) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.30f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                IconButton(onClick = onToggleLicense, modifier = Modifier.size(32.dp).vinylBouncyTouch(pressedScale = 0.88f)) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = "Attribution and license info",
                        tint = if (isLicenseExpanded) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }

                ToggleSquashSwitch(
                    checked = enabled,
                    onCheckedChange = { onToggleEnabled() }
                )
            }

            AnimatedVisibility(visible = isLicenseExpanded) {
                Surface(
                    onClick = onOpenAttribution,
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = descriptor.attributionText,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = accent
                        )
                        Text(
                            text = descriptor.licenseSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (descriptor.attributionUrl.isNotBlank()) {
                            Text(
                                text = descriptor.attributionUrl,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                            )
                        }
                    }
                }
            }
        }
    }
}

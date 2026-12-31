package com.vinchord.player.ui.player

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BluetoothAudio
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.vinchord.player.cast.CastUiState
import com.vinchord.player.ui.components.FrostedGlassDialog
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.vinchord.player.data.local.GlassSurfaceStyle
import com.vinchord.player.ui.components.LocalGlassSurfaceStyle
import com.vinchord.player.ui.components.QuietGlassDropdownPanel
import com.vinchord.player.ui.components.liquidGlassRimOverlay
import com.vinchord.player.ui.components.vinChordGlassButtonFill
import com.vinchord.player.ui.components.vinChordGlassButtonSurface
import com.vinchord.player.ui.theme.tactileIconBounce
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent

data class ActiveAudioOutputDevice(
    val name: String,
    val subtitle: String,
    val icon: ImageVector,
    val isExternal: Boolean
)

fun detectActiveAudioOutput(context: Context): ActiveAudioOutputDevice {
    val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        ?: return ActiveAudioOutputDevice("Phone Speaker", "Internal Speaker", Icons.Default.PhoneAndroid, false)
    val outputs = runCatching { am.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }.getOrDefault(emptyArray())

    // Priority: USB DAC -> Bluetooth A2DP/BLE -> Wired Headset -> Phone Speaker
    outputs.firstOrNull {
        it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
            it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
            it.type == AudioDeviceInfo.TYPE_USB_ACCESSORY
    }?.let { usb ->
        val label = usb.productName?.toString()?.trim().takeUnless { it.isNullOrBlank() } ?: "USB DAC"
        return ActiveAudioOutputDevice(label, "USB Direct Audio", Icons.Default.Usb, true)
    }

    outputs.firstOrNull {
        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET) ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
    }?.let { bt ->
        val label = bt.productName?.toString()?.trim().takeUnless { it.isNullOrBlank() } ?: "Bluetooth"
        return ActiveAudioOutputDevice(label, "Bluetooth Audio", Icons.Default.BluetoothAudio, true)
    }

    outputs.firstOrNull {
        it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET
    }?.let { wired ->
        val label = wired.productName?.toString()?.trim().takeUnless { it.isNullOrBlank() } ?: "Wired Audio"
        return ActiveAudioOutputDevice(label, "3.5mm / Wired Output", Icons.Default.Headphones, true)
    }

    return ActiveAudioOutputDevice("Phone Speaker", "This phone", Icons.Default.PhoneAndroid, false)
}

fun listAvailableAudioOutputs(context: Context): List<ActiveAudioOutputDevice> {
    val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return listOf(
        ActiveAudioOutputDevice("This phone", "Internal Speaker", Icons.Default.PhoneAndroid, false)
    )
    val outputs = runCatching { am.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }.getOrDefault(emptyArray())
    val list = mutableListOf(
        ActiveAudioOutputDevice("This phone", "Internal Speaker", Icons.Default.PhoneAndroid, false)
    )
    val seen = mutableSetOf("This phone")
    for (dev in outputs) {
        val mapped = when {
            dev.type == AudioDeviceInfo.TYPE_USB_DEVICE || dev.type == AudioDeviceInfo.TYPE_USB_HEADSET ->
                ActiveAudioOutputDevice(
                    dev.productName?.toString()?.trim().takeUnless { it.isNullOrBlank() } ?: "USB DAC",
                    "USB Direct Audio",
                    Icons.Default.Usb,
                    true
                )
            dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET) ->
                ActiveAudioOutputDevice(
                    dev.productName?.toString()?.trim().takeUnless { it.isNullOrBlank() } ?: "Bluetooth Audio",
                    "Bluetooth",
                    Icons.Default.BluetoothAudio,
                    true
                )
            dev.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || dev.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ->
                ActiveAudioOutputDevice(
                    dev.productName?.toString()?.trim().takeUnless { it.isNullOrBlank() } ?: "Wired Headphones",
                    "Wired Output",
                    Icons.Default.Headphones,
                    true
                )
            else -> null
        }
        if (mapped != null && seen.add(mapped.name)) {
            list.add(mapped)
        }
    }
    return list
}

/**
 * Phase C — Player 3-pill frosted action row:
 * [ Heart Pill ]  [ Live Playing Device Pill ]  [ 3-Dot Menu Card Pill (EQ, Sleep Timer, Track Studio) ]
 */
@Composable
fun PlayerFrostedActionRow(
    isFavourite: Boolean,
    hasTrack: Boolean,
    eqEnabled: Boolean,
    sleepTimerActive: Boolean,
    abRepeatLabel: String? = null,
    abRepeatActive: Boolean = false,
    trackRating: Int = 0,
    trackTitle: String,
    trackArtist: String,
    qualityBadge: String,
    onToggleFavourite: () -> Unit,
    onOpenEq: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onCycleAbRepeat: () -> Unit = {},
    onOpenRating: () -> Unit = {},
    onOpenTrackStudio: () -> Unit,
    castState: CastUiState = CastUiState(),
    onStartCastDiscovery: () -> Unit = {},
    onStopCastDiscovery: () -> Unit = {},
    onSelectCastDevice: (String) -> Unit = {},
    onDisconnectCast: () -> Unit = {},
    onSetCastVolume: (Float) -> Unit = {},
    liquidGlass: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val accent = LocalVinylDynamicAccent.current
    val isDarkSurface = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val useLiquidGlass = liquidGlass || LocalGlassSurfaceStyle.current == GlassSurfaceStyle.GLASSMORPHISM
    val activeDevice = remember(trackTitle) { detectActiveAudioOutput(context) }
    var showMenuCard by remember { mutableStateOf(false) }
    var menuAnchorBounds by remember { mutableStateOf<Rect?>(null) }
    var showDeviceSheet by remember { mutableStateOf(false) }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val pillBg = if (useLiquidGlass) {
            vinChordGlassButtonFill(isDarkSurface)
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        }
        val activeGlassTint = if (useLiquidGlass) accent.copy(alpha = 0.20f) else accent.copy(alpha = 0.16f)

        // 1. Heart pill
        Surface(
            onClick = onToggleFavourite,
            enabled = hasTrack,
            shape = CircleShape,
            color = if (isFavourite) activeGlassTint else pillBg,
            modifier = Modifier
                .size(40.dp)
                .then(
                    if (useLiquidGlass) {
                        Modifier.liquidGlassRimOverlay(
                            shape = CircleShape,
                            isDarkSurface = isDarkSurface,
                            rimWidth = 1.05.dp,
                            rainbowIntensity = 0.28f
                        )
                    } else Modifier
                )
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (isFavourite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = "Favourite",
                    tint = if (isFavourite) accent else MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier
                        .size(19.dp)
                        .tactileIconBounce(selected = isFavourite)
                )
            }
        }

        val pillDeviceName = when {
            castState.isConnected -> castState.connectedDeviceName.ifBlank { "Cast Device" }
            castState.isConnecting -> "Connecting…"
            else -> activeDevice.name
        }
        val pillDeviceIcon = when {
            castState.isConnected -> Icons.Default.CastConnected
            castState.isConnecting -> Icons.Default.Cast
            else -> activeDevice.icon
        }
        val pillExternalActive = castState.isConnected || castState.isConnecting || activeDevice.isExternal

        // 2. Playing Device pill (Speaker, Bluetooth, Wired, USB DAC, or Google Cast)
        Surface(
            onClick = { showDeviceSheet = true },
            shape = RoundedCornerShape(999.dp),
            color = if (pillExternalActive) activeGlassTint else pillBg,
            modifier = Modifier
                .height(40.dp)
                .widthIn(max = 210.dp)
                .then(
                    if (useLiquidGlass) {
                        Modifier.liquidGlassRimOverlay(
                            shape = RoundedCornerShape(999.dp),
                            isDarkSurface = isDarkSurface,
                            rimWidth = 1.05.dp,
                            rainbowIntensity = 0.28f
                        )
                    } else Modifier
                )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Icon(
                    imageVector = pillDeviceIcon,
                    contentDescription = "Active output device",
                    tint = if (pillExternalActive) accent else MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier
                        .size(16.dp)
                        .tactileIconBounce(selected = pillExternalActive)
                )
                Text(
                    text = pillDeviceName,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // 3. 3-dot pill opening frosted QuietGlassDropdownPanel (EQ, Sleep Timer, Track Studio)
        Box {
            val menuActive = eqEnabled || sleepTimerActive || abRepeatActive
            Surface(
                onClick = { showMenuCard = true },
                shape = CircleShape,
                color = if (menuActive) activeGlassTint else pillBg,
                modifier = Modifier
                    .size(40.dp)
                    .then(
                        if (useLiquidGlass) {
                            Modifier.liquidGlassRimOverlay(
                                shape = CircleShape,
                                isDarkSurface = isDarkSurface,
                                rimWidth = 1.05.dp,
                                rainbowIntensity = 0.28f
                            )
                        } else Modifier
                    )
                    .onGloballyPositioned { coords -> menuAnchorBounds = coords.boundsInRoot() }
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.MoreHoriz,
                        contentDescription = "More player controls",
                        tint = if (menuActive) accent else MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            QuietGlassDropdownPanel(
                expanded = showMenuCard,
                anchorBounds = menuAnchorBounds,
                alignEnd = true,
                onDismissRequest = { showMenuCard = false },
                menuWidth = 228.dp
            ) {
                FrostedPlayerMenuItem(
                    icon = Icons.Default.Equalizer,
                    label = "Equalizer (64-bit EQ)",
                    badge = if (eqEnabled) "ON" else null,
                    active = eqEnabled,
                    accent = accent,
                    onClick = {
                        showMenuCard = false
                        onOpenEq()
                    }
                )
                FrostedPlayerMenuItem(
                    icon = Icons.Default.Timer,
                    label = "Sleep Timer",
                    badge = if (sleepTimerActive) "ACTIVE" else null,
                    active = sleepTimerActive,
                    accent = accent,
                    onClick = {
                        showMenuCard = false
                        onOpenSleepTimer()
                    }
                )
                FrostedPlayerMenuItem(
                    icon = Icons.Default.Repeat,
                    label = abRepeatLabel ?: "A-B Repeat Loop",
                    badge = if (abRepeatActive) "ON" else null,
                    active = abRepeatActive,
                    accent = accent,
                    onClick = {
                        showMenuCard = false
                        onCycleAbRepeat()
                    }
                )
                FrostedPlayerMenuItem(
                    icon = Icons.Default.Star,
                    label = if (trackRating > 0) "Rating ($trackRating★)" else "Rate Track (1–5★)",
                    badge = if (trackRating > 0) "$trackRating★" else null,
                    active = trackRating > 0,
                    accent = accent,
                    onClick = {
                        showMenuCard = false
                        onOpenRating()
                    }
                )
                FrostedPlayerMenuItem(
                    icon = Icons.Default.Edit,
                    label = "Track Studio & Metadata",
                    badge = null,
                    active = false,
                    accent = accent,
                    onClick = {
                        showMenuCard = false
                        onOpenTrackStudio()
                    }
                )
            }
        }
    }

    if (showDeviceSheet) {
        ListenOnDeviceSheet(
            activeDevice = activeDevice,
            availableDevices = remember(showDeviceSheet) { listAvailableAudioOutputs(context) },
            castState = castState,
            trackTitle = trackTitle,
            trackArtist = trackArtist,
            qualityBadge = qualityBadge,
            onStartCastDiscovery = onStartCastDiscovery,
            onStopCastDiscovery = onStopCastDiscovery,
            onSelectCastDevice = onSelectCastDevice,
            onDisconnectCast = onDisconnectCast,
            onSetCastVolume = onSetCastVolume,
            onOpenSystemOutputSwitcher = {
                showDeviceSheet = false
                runCatching {
                    val intent = Intent("com.android.systemui.action.LAUNCH_MEDIA_OUTPUT_DIALOG").apply {
                        setPackage("com.android.systemui")
                        putExtra("package_name", context.packageName)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                }.onFailure {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
            },
            onDismiss = { showDeviceSheet = false }
        )
    }
}

@Composable
private fun FrostedPlayerMenuItem(
    icon: ImageVector,
    label: String,
    badge: String?,
    active: Boolean,
    accent: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(19.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (!badge.isNullOrBlank()) {
            Text(
                text = badge,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = accent
            )
        }
    }
}

@Composable
private fun ListenOnDeviceSheet(
    activeDevice: ActiveAudioOutputDevice,
    availableDevices: List<ActiveAudioOutputDevice>,
    castState: CastUiState,
    trackTitle: String,
    trackArtist: String,
    qualityBadge: String,
    onStartCastDiscovery: () -> Unit,
    onStopCastDiscovery: () -> Unit,
    onSelectCastDevice: (String) -> Unit,
    onDisconnectCast: () -> Unit,
    onSetCastVolume: (Float) -> Unit,
    onOpenSystemOutputSwitcher: () -> Unit,
    onDismiss: () -> Unit
) {
    val accent = LocalVinylDynamicAccent.current
    DisposableEffect(Unit) {
        onStartCastDiscovery()
        onDispose { onStopCastDiscovery() }
    }
    val heroDeviceName = if (castState.isConnected) castState.connectedDeviceName.ifBlank { "Cast Device" } else activeDevice.name
    val heroDeviceIcon = if (castState.isConnected) Icons.Default.CastConnected else activeDevice.icon
    val heroBadge = if (castState.isConnected) "GOOGLE CAST" else qualityBadge
    FrostedGlassDialog(
        onDismissRequest = onDismiss,
        alignment = Alignment.BottomCenter
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "Listen on",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(14.dp))

            // Active Device Hero Card
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = heroDeviceName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (heroBadge.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = accent.copy(alpha = 0.16f)
                                ) {
                                    Text(
                                        text = heroBadge,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = accent,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        if (trackTitle.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "$trackTitle — $trackArtist",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Icon(
                        imageVector = heroDeviceIcon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            if (castState.isConnected) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.VolumeUp,
                        contentDescription = "Cast volume",
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Slider(
                        value = castState.remoteVolume,
                        onValueChange = onSetCastVolume,
                        colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent),
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        onClick = onDisconnectCast,
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f)
                    ) {
                        Text(
                            text = "Stop Cast",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            availableDevices.forEach { dev ->
                val isCurrent = !castState.isConnected && (
                    dev.name.equals(activeDevice.name, ignoreCase = true) ||
                        (!activeDevice.isExternal && !dev.isExternal)
                    )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onOpenSystemOutputSwitcher() }
                        .padding(horizontal = 10.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(
                        imageVector = dev.icon,
                        contentDescription = null,
                        tint = if (isCurrent) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = dev.name,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                            color = if (isCurrent) accent else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = dev.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Cast to TV or Speaker",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )

            if (castState.availableDevices.isEmpty()) {
                val emptyLabel = when {
                    !castState.isAvailable -> "Google Cast requires Google Play services"
                    castState.isScanning -> "Scanning Wi-Fi for Cast devices…"
                    else -> "No Cast devices found on this Wi-Fi"
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Cast,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = castState.statusMessage ?: emptyLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                castState.availableDevices.forEach { castDev ->
                    val isSelected = castDev.isSelected && castState.isConnected
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                if (isSelected) onDisconnectCast() else onSelectCastDevice(castDev.routeId)
                            }
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Icon(
                            imageVector = if (isSelected) Icons.Default.CastConnected else Icons.Default.Cast,
                            contentDescription = null,
                            tint = if (isSelected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = castDev.name,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) accent else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = when {
                                    castDev.isConnecting -> "Connecting…"
                                    isSelected -> "Connected · Tap to disconnect"
                                    else -> castDev.description
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Phase C — Up Next / DJ Mix Header Controls:
 * Frosted circular Shuffle + Frosted circular Repeat (Off/All/One) + AutoMix DJ Order pill.
 */
@Composable
fun UpNextDjControlBar(
    shuffleEnabled: Boolean,
    repeatMode: Int,
    canDjOrder: Boolean,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSmartDjReorder: () -> Unit
) {
    val accent = LocalVinylDynamicAccent.current
    val isDarkSurface = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val useGlass = LocalGlassSurfaceStyle.current == GlassSurfaceStyle.GLASSMORPHISM
    val repeatActive = repeatMode != Player.REPEAT_MODE_OFF
    val baseChipBg = if (useGlass) vinChordGlassButtonFill(isDarkSurface) else MaterialTheme.colorScheme.surfaceVariant
    val activeChipBg = if (useGlass) accent.copy(alpha = 0.20f) else accent.copy(alpha = 0.16f)

    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Frosted circular Shuffle button
        Surface(
            onClick = onToggleShuffle,
            shape = CircleShape,
            color = if (shuffleEnabled) activeChipBg else baseChipBg,
            modifier = Modifier
                .size(34.dp)
                .then(
                    if (useGlass) Modifier.liquidGlassRimOverlay(CircleShape, isDarkSurface, 1.05.dp, 0.28f) else Modifier
                )
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.Shuffle,
                    contentDescription = "Shuffle",
                    tint = if (shuffleEnabled) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(16.dp)
                        .tactileIconBounce(selected = shuffleEnabled)
                )
            }
        }

        // Frosted circular Repeat button (Off -> Repeat All/Queue -> Repeat One)
        Surface(
            onClick = onCycleRepeat,
            shape = CircleShape,
            color = if (repeatActive) activeChipBg else baseChipBg,
            modifier = Modifier
                .size(34.dp)
                .then(
                    if (useGlass) Modifier.liquidGlassRimOverlay(CircleShape, isDarkSurface, 1.05.dp, 0.28f) else Modifier
                )
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (repeatMode == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                    contentDescription = "Repeat mode",
                    tint = if (repeatActive) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(16.dp)
                        .tactileIconBounce(selected = repeatActive)
                )
            }
        }

        // AutoMix / DJ Order frosted pill
        if (canDjOrder) {
            Surface(
                onClick = onSmartDjReorder,
                shape = RoundedCornerShape(50),
                color = accent.copy(alpha = 0.15f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.GraphicEq,
                        contentDescription = "AutoMix DJ Order",
                        tint = accent,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "AutoMix",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = accent
                    )
                }
            }
        }
    }
}

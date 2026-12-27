package com.vinchord.player.ui.theme

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.BatteryManager
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

@Immutable
data class PowerRenderPolicy(
    val isLowBatteryMode: Boolean = false,
    val discSpinMaxFps: Int = 120,
    val allowHighRefreshRate: Boolean = true
)

val LocalPowerRenderPolicy = compositionLocalOf { PowerRenderPolicy() }

private fun readCurrentPowerPolicy(context: Context, batteryIntent: Intent? = null): PowerRenderPolicy {
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    val powerSave = runCatching { pm?.isPowerSaveMode == true }.getOrDefault(false)

    val sticky = batteryIntent ?: runCatching {
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }.getOrNull()

    val level = sticky?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = sticky?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
    val status = sticky?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
        status == BatteryManager.BATTERY_STATUS_FULL
    val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 100

    val lowBattery = powerSave || (!isCharging && pct in 1..20)
    return PowerRenderPolicy(
        isLowBatteryMode = lowBattery,
        discSpinMaxFps = if (lowBattery) 30 else 120,
        allowHighRefreshRate = !lowBattery
    )
}

/**
 * Observes Android Battery Saver and low-battery (<= 20% unplugged) state via applicationContext.
 * Caps vinyl disc spin animations to 60 fps normally and 30 fps on low battery mode,
 * and allows high-refresh-rate UI only when battery state is healthy.
 */
@Composable
fun rememberPowerRenderPolicy(): PowerRenderPolicy {
    val appContext = LocalContext.current.applicationContext
    var policy by remember(appContext) { mutableStateOf(readCurrentPowerPolicy(appContext)) }

    DisposableEffect(appContext) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val c = ctx?.applicationContext ?: appContext
                val batIntent = if (intent?.action == Intent.ACTION_BATTERY_CHANGED) intent else null
                val next = readCurrentPowerPolicy(c, batIntent)
                if (next != policy) {
                    policy = next
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            addAction(Intent.ACTION_BATTERY_LOW)
            addAction(Intent.ACTION_BATTERY_OKAY)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }
        runCatching {
            ContextCompat.registerReceiver(
                appContext,
                receiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }
        onDispose {
            runCatching { appContext.unregisterReceiver(receiver) }
        }
    }

    return policy
}

fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
    return runCatching { pm.isIgnoringBatteryOptimizations(context.packageName) }.getOrDefault(false)
}

fun requestIgnoreBatteryOptimizations(context: Context) {
    // Play Store compliant: open system battery optimization settings directly.
    val settingsIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
        if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val launched = runCatching {
        context.startActivity(settingsIntent)
        true
    }.getOrDefault(false)

    if (!launched) {
        val appDetailsIntent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).apply {
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(appDetailsIntent) }
    }
}

fun oemManufacturerLabel(): String =
    Build.MANUFACTURER.orEmpty().trim().replaceFirstChar { it.uppercase() }.ifBlank { "Device" }

fun oemBatteryGuidanceText(): String {
    val mfr = Build.MANUFACTURER.orEmpty().lowercase()
    return when {
        mfr.contains("xiaomi") || mfr.contains("redmi") || mfr.contains("poco") ->
            "On Xiaomi / HyperOS / MIUI: set Battery Saver to 'No restrictions' and enable 'Autostart' so Bit-Perfect USB audio never stops when the screen sleeps."
        mfr.contains("samsung") ->
            "On Samsung One UI: open App Battery and select 'Unrestricted' (and exclude VinChord from Deep Sleeping Apps)."
        mfr.contains("oneplus") || mfr.contains("oppo") || mfr.contains("realme") ->
            "On OnePlus / ColorOS / Realme: enable 'Allow background activity' and 'Allow auto-launch' under Battery Usage."
        mfr.contains("vivo") || mfr.contains("iqoo") ->
            "On Vivo / iQOO: set Background Power Consumption to 'High background power usage' and enable Autostart."
        mfr.contains("huawei") || mfr.contains("honor") ->
            "On Huawei / Honor: set App Launch to 'Manage manually' and enable Auto-launch and Run in background."
        else ->
            "Set VinChord's Battery usage to 'Unrestricted' so Android Doze does not pause Bit-Perfect or USB DAC playback when the screen turns off."
    }
}

/**
 * OEM-universal deep-link launcher for background battery & autostart restrictions.
 * Safely tries manufacturer-specific power-manager activities and guarantees fallback to App Info.
 */
fun openOemBackgroundBatterySettings(context: Context) {
    val mfr = Build.MANUFACTURER.orEmpty().lowercase()
    val pkg = context.packageName
    val candidates = mutableListOf<Intent>()

    when {
        mfr.contains("xiaomi") || mfr.contains("redmi") || mfr.contains("poco") -> {
            candidates += Intent().setComponent(ComponentName("com.miui.powerkeeper", "com.miui.powerkeeper.ui.HiddenAppsConfigActivity")).apply {
                putExtra("package_name", pkg)
                putExtra("package_label", "VinChord")
            }
            candidates += Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"))
        }
        mfr.contains("oneplus") || mfr.contains("oppo") || mfr.contains("realme") -> {
            candidates += Intent().setComponent(ComponentName("com.oplus.battery", "com.oplus.powermanager.fuelgaue.PowerUsageModelActivity"))
            candidates += Intent().setComponent(ComponentName("com.coloros.oppoguardelf", "com.coloros.powermanager.fuelgaue.PowerUsageModelActivity"))
            candidates += Intent().setComponent(ComponentName("com.oneplus.security", "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity"))
        }
        mfr.contains("vivo") || mfr.contains("iqoo") -> {
            candidates += Intent().setComponent(ComponentName("com.iqoo.powersaving", "com.iqoo.powersaving.PowerSavingManagerActivity"))
            candidates += Intent().setComponent(ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"))
        }
        mfr.contains("huawei") || mfr.contains("honor") -> {
            candidates += Intent().setComponent(ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"))
            candidates += Intent().setComponent(ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"))
        }
        mfr.contains("samsung") -> {
            candidates += Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
        }
    }

    // Universal guaranteed fallbacks
    candidates += Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
    candidates += Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)

    for (intent in candidates) {
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val ok = runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        if (ok) return
    }
}

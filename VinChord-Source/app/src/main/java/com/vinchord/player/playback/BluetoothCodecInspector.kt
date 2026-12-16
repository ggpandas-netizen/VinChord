package com.vinchord.player.playback

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Parcelable
import androidx.core.content.ContextCompat

/**
 * Live negotiated Bluetooth A2DP / LE Audio codec readout for the Audio Signal Chain.
 * Uses BLUETOOTH_CONNECT on Android 12+ (API 31+) and gracefully degrades if permission is not
 * granted or an OEM hides codec status from non-system apps.
 */
data class ActiveBluetoothCodecInfo(
    val codecName: String? = null,
    val sampleRateHz: Int = 0,
    val bitsPerSample: Int = 0,
    val channelMode: String? = null,
    val permissionGranted: Boolean = false,
    val transportLabel: String = "Bluetooth A2DP"
) {
    fun formatCodecLine(): String? {
        val name = codecName?.takeIf { it.isNotBlank() } ?: return null
        val parts = mutableListOf(name)
        if (bitsPerSample > 0) parts += "${bitsPerSample}-bit"
        if (sampleRateHz > 0) {
            parts += if (sampleRateHz % 1000 == 0) "${sampleRateHz / 1000} kHz"
            else String.format("%.1f kHz", sampleRateHz / 1000.0)
        }
        return parts.joinToString(" · ")
    }
}

class BluetoothCodecInspector(
    context: Context,
    private val onCodecChanged: () -> Unit
) {
    private val appContext = context.applicationContext

    @Volatile private var a2dpProxy: BluetoothA2dp? = null
    @Volatile private var cachedCodecInfo: ActiveBluetoothCodecInfo = ActiveBluetoothCodecInfo(
        permissionGranted = hasNearbyDevicesPermission(appContext)
    )
    private var started = false
    private var receiverRegistered = false

    private val codecBroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != ACTION_A2DP_CODEC_CONFIG_CHANGED) return
            val statusObj = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_A2DP_CODEC_STATUS, Parcelable::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra<Parcelable>(EXTRA_A2DP_CODEC_STATUS)
                }
            }.getOrNull()
            if (statusObj != null) {
                parseCodecStatusObject(statusObj)?.let { parsed ->
                    cachedCodecInfo = parsed
                    onCodecChanged()
                    return
                }
            }
            refresh()
        }
    }

    private val profileListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile?) {
            if (profile == BluetoothProfile.A2DP && proxy is BluetoothA2dp) {
                a2dpProxy = proxy
                refresh()
            }
        }

        override fun onServiceDisconnected(profile: Int) {
            if (profile == BluetoothProfile.A2DP) {
                a2dpProxy = null
                refresh()
            }
        }
    }

    fun start() {
        if (started) return
        started = true
        registerCodecBroadcast()
        bindA2dpProxyIfPermitted()
        refresh()
    }

    fun stop() {
        if (!started) return
        started = false
        if (receiverRegistered) {
            runCatching { appContext.unregisterReceiver(codecBroadcastReceiver) }
            receiverRegistered = false
        }
        a2dpProxy?.let { proxy ->
            runCatching { getBluetoothAdapter()?.closeProfileProxy(BluetoothProfile.A2DP, proxy) }
        }
        a2dpProxy = null
    }

    fun snapshot(): ActiveBluetoothCodecInfo {
        val permitted = hasNearbyDevicesPermission(appContext)
        if (permitted && a2dpProxy == null && started) {
            bindA2dpProxyIfPermitted()
        }
        if (!permitted) {
            return ActiveBluetoothCodecInfo(permissionGranted = false)
        }
        return cachedCodecInfo.copy(permissionGranted = true)
    }

    @SuppressLint("MissingPermission")
    fun refresh() {
        val permitted = hasNearbyDevicesPermission(appContext)
        if (!permitted) {
            cachedCodecInfo = ActiveBluetoothCodecInfo(permissionGranted = false)
            onCodecChanged()
            return
        }
        if (a2dpProxy == null && started) {
            bindA2dpProxyIfPermitted()
        }
        val proxy = a2dpProxy ?: return
        val device = resolveActiveA2dpDevice(proxy) ?: return
        val statusObj = runCatching {
            val m = proxy.javaClass.getMethod("getCodecStatus", BluetoothDevice::class.java)
            m.invoke(proxy, device)
        }.getOrNull()
        val parsed = statusObj?.let { parseCodecStatusObject(it) }
        if (parsed != null) {
            cachedCodecInfo = parsed
            onCodecChanged()
        } else {
            cachedCodecInfo = cachedCodecInfo.copy(permissionGranted = true)
        }
    }

    private fun registerCodecBroadcast() {
        if (receiverRegistered) return
        val filter = IntentFilter(ACTION_A2DP_CODEC_CONFIG_CHANGED)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.registerReceiver(codecBroadcastReceiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                appContext.registerReceiver(codecBroadcastReceiver, filter)
            }
            receiverRegistered = true
        }
    }

    private fun bindA2dpProxyIfPermitted() {
        if (!hasNearbyDevicesPermission(appContext)) return
        val adapter = getBluetoothAdapter() ?: return
        runCatching {
            adapter.getProfileProxy(appContext, profileListener, BluetoothProfile.A2DP)
        }
    }

    private fun getBluetoothAdapter(): BluetoothAdapter? = runCatching {
        val mgr = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        mgr?.adapter
    }.getOrNull()

    @SuppressLint("MissingPermission")
    private fun resolveActiveA2dpDevice(proxy: BluetoothA2dp): BluetoothDevice? {
        val active = runCatching {
            val m = proxy.javaClass.getMethod("getActiveDevice")
            m.invoke(proxy) as? BluetoothDevice
        }.getOrNull()
        if (active != null) return active
        return runCatching { proxy.connectedDevices.firstOrNull() }.getOrNull()
    }

    private fun parseCodecStatusObject(statusObj: Any): ActiveBluetoothCodecInfo? {
        val config = runCatching {
            val m = statusObj.javaClass.getMethod("getCodecConfig")
            m.invoke(statusObj)
        }.getOrNull() ?: return null

        val codecType = runCatching {
            (config.javaClass.getMethod("getCodecType").invoke(config) as? Int) ?: -1
        }.getOrDefault(-1)

        val sampleRateFlags = runCatching {
            (config.javaClass.getMethod("getSampleRate").invoke(config) as? Int) ?: 0
        }.getOrDefault(0)

        val bitsFlags = runCatching {
            (config.javaClass.getMethod("getBitsPerSample").invoke(config) as? Int) ?: 0
        }.getOrDefault(0)

        val chFlags = runCatching {
            (config.javaClass.getMethod("getChannelMode").invoke(config) as? Int) ?: 0
        }.getOrDefault(0)

        val codecName = decodeCodecName(codecType, config.toString())
        val rateHz = decodeSampleRateHz(sampleRateFlags)
        val bits = decodeBitsPerSample(bitsFlags)
        val chMode = when {
            (chFlags and 0x2) != 0 -> "Stereo"
            (chFlags and 0x1) != 0 -> "Mono"
            else -> null
        }

        if (codecName == null && rateHz == 0 && bits == 0) return null
        return ActiveBluetoothCodecInfo(
            codecName = codecName,
            sampleRateHz = rateHz,
            bitsPerSample = bits,
            channelMode = chMode,
            permissionGranted = true,
            transportLabel = "Bluetooth A2DP"
        )
    }

    private fun decodeCodecName(type: Int, rawString: String): String? {
        val fromType = when (type) {
            0 -> "SBC"
            1 -> "AAC"
            2 -> "aptX"
            3 -> "aptX HD"
            4 -> "LDAC"
            5 -> "LC3"
            6 -> "Opus"
            else -> null
        }
        if (fromType != null) return fromType
        val upper = rawString.uppercase()
        return when {
            upper.contains("LHDC") -> "LHDC"
            upper.contains("LDAC") -> "LDAC"
            upper.contains("APTX_ADAPTIVE") || upper.contains("APTX ADAPTIVE") -> "aptX Adaptive"
            upper.contains("APTX_HD") || upper.contains("APTX HD") -> "aptX HD"
            upper.contains("APTX") -> "aptX"
            upper.contains("AAC") -> "AAC"
            upper.contains("LC3") -> "LC3"
            upper.contains("SBC") -> "SBC"
            else -> null
        }
    }

    private fun decodeSampleRateHz(flag: Int): Int = when {
        (flag and 0x20) != 0 -> 192_000
        (flag and 0x10) != 0 -> 176_400
        (flag and 0x08) != 0 -> 96_000
        (flag and 0x04) != 0 -> 88_200
        (flag and 0x02) != 0 -> 48_000
        (flag and 0x01) != 0 -> 44_100
        else -> 0
    }

    private fun decodeBitsPerSample(flag: Int): Int = when {
        (flag and 0x04) != 0 -> 32
        (flag and 0x02) != 0 -> 24
        (flag and 0x01) != 0 -> 16
        else -> 0
    }

    companion object {
        private const val ACTION_A2DP_CODEC_CONFIG_CHANGED =
            "android.bluetooth.a2dp.profile.action.CODEC_CONFIG_CHANGED"
        private const val EXTRA_A2DP_CODEC_STATUS =
            "android.bluetooth.extra.CODEC_STATUS"

        fun hasNearbyDevicesPermission(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.BLUETOOTH_CONNECT
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        }
    }
}

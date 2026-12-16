package com.vinchord.player.audio.usb

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbManager
import android.os.Build
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ActiveDacIdentity(
    val vendorId: Int,
    val productId: Int,
    val deviceName: String,
    val serialNumber: String? = null,
    val sessionGeneration: Long = 0L
)

/**
 * Identity of a previously active DAC whose disconnect hold is in effect.
 * Used to verify that a newly attached USB audio device matches the disconnected DAC
 * rather than allowing a different DAC to impersonate it.
 *
 * Identity limitation note: Android restricts `UsbDevice.serialNumber` until USB permission
 * is granted. When serialNumber is null, matching relies on (vendorId, productId); two
 * physically distinct units of the exact same model without readable serials cannot be
 * distinguished by VID/PID alone.
 */
data class DisconnectedDacIdentity(
    val vendorId: Int,
    val productId: Int,
    val serialNumber: String? = null,
    val lastDeviceName: String = ""
) {
    fun matchesCandidate(candidate: DiscoveredUsbDac): Boolean {
        if (candidate.vendorId != vendorId || candidate.productId != productId) return false
        if (!serialNumber.isNullOrBlank() && !candidate.serialNumber.isNullOrBlank()) {
            return serialNumber == candidate.serialNumber
        }
        return true
    }
}

data class DiscoveredUsbDac(
    val deviceName: String,
    val productName: String,
    val vendorId: Int,
    val productId: Int,
    val hasPermission: Boolean,
    val userDeclinedPermission: Boolean = false,
    val capabilities: UacDeviceCapabilities = UacDeviceCapabilities(),
    val probedUac2RatesHz: List<Int> = emptyList(),
    val serialNumber: String? = null,
    val sessionGeneration: Long = 0L
)

/**
 * Lifecycle-safe, device-identity-matched Android USB Host discovery and UAC descriptor
 * inspection for external USB DACs (Build 66 hardened).
 */
class UsbDacManager(context: Context) {

    private val appContext = context.applicationContext
    private val usbManager = appContext.getSystemService(Context.USB_SERVICE) as? UsbManager

    private val connLock = Any()
    private val sessionGenCounter = AtomicLong(0L)
    private val detachExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "vinchord-usb-detach").apply { isDaemon = true }
    }

    @Volatile
    private var registered = false
    private var activeConnection: UsbDeviceConnection? = null
    private var activeDevice: UsbDevice? = null
    private var activeIdentity: ActiveDacIdentity? = null
    private var disconnectedIdentity: DisconnectedDacIdentity? = null
    private var preferredDeviceKey: String? = null

    @Volatile
    private var declinedDeviceName: String? = null

    private val _discoveredDac = MutableStateFlow<DiscoveredUsbDac?>(null)
    val discoveredDac: StateFlow<DiscoveredUsbDac?> = _discoveredDac.asStateFlow()

    @Volatile
    var onDacDisconnected: ((reason: String) -> Unit)? = null

    @Volatile
    var onDacReconnected: ((dac: DiscoveredUsbDac) -> Unit)? = null

    @Volatile
    var onDifferentDacAttached: ((dac: DiscoveredUsbDac) -> Unit)? = null

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            val extraDevice = extractUsbDevice(intent)
            when (action) {
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                    if (extraDevice != null && !isUsbAudioDevice(extraDevice)) {
                        return
                    }
                    declinedDeviceName = null
                    val gen = sessionGenCounter.incrementAndGet()
                    scanConnectedDacs(expectedGeneration = gen)
                    val discovered = _discoveredDac.value ?: return
                    if (extraDevice != null &&
                        (discovered.vendorId != extraDevice.vendorId ||
                            discovered.productId != extraDevice.productId ||
                            discovered.deviceName != extraDevice.deviceName)
                    ) {
                        return
                    }
                    val expectedDisconnected = synchronized(connLock) { disconnectedIdentity }
                    if (expectedDisconnected != null) {
                        if (expectedDisconnected.matchesCandidate(discovered)) {
                            onDacReconnected?.invoke(discovered)
                        } else {
                            // A different USB audio DAC was attached — do NOT impersonate the disconnected DAC!
                            onDifferentDacAttached?.invoke(discovered)
                        }
                    } else {
                        onDacReconnected?.invoke(discovered)
                    }
                }
                ACTION_USB_PERMISSION -> {
                    val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                    val targetName = extraDevice?.deviceName ?: _discoveredDac.value?.deviceName
                    declinedDeviceName = if (!granted) targetName else null
                    val gen = sessionGenCounter.incrementAndGet()
                    scanConnectedDacs(expectedGeneration = gen)
                }
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    val matchesActive = synchronized(connLock) {
                        val matched = matchesActiveOrDiscoveredDacLocked(extraDevice)
                        if (matched) {
                            val act = activeIdentity
                            val disc = _discoveredDac.value
                            if (act != null) {
                                disconnectedIdentity = DisconnectedDacIdentity(
                                    vendorId = act.vendorId,
                                    productId = act.productId,
                                    serialNumber = act.serialNumber,
                                    lastDeviceName = act.deviceName
                                )
                            } else if (disc != null) {
                                disconnectedIdentity = DisconnectedDacIdentity(
                                    vendorId = disc.vendorId,
                                    productId = disc.productId,
                                    serialNumber = disc.serialNumber,
                                    lastDeviceName = disc.deviceName
                                )
                            }
                        }
                        matched
                    }
                    if (!matchesActive) {
                        return
                    }
                    declinedDeviceName = null
                    val detachGen = sessionGenCounter.incrementAndGet()
                    onDacDisconnected?.invoke("USB DAC disconnected. Playback paused.")
                    detachExecutor.execute {
                        NativeUsbAudioTransport.stop()
                        releaseActiveConnection()
                        if (sessionGenCounter.get() == detachGen) {
                            scanConnectedDacs(expectedGeneration = detachGen)
                        }
                    }
                }
            }
        }
    }

    fun clearDisconnectedIdentity() {
        synchronized(connLock) {
            disconnectedIdentity = null
        }
    }

    fun isWaitingForDisconnectedDac(): Boolean = synchronized(connLock) {
        disconnectedIdentity != null
    }

    fun matchesDisconnectedDac(dac: DiscoveredUsbDac): Boolean = synchronized(connLock) {
        val disc = disconnectedIdentity ?: return true
        disc.matchesCandidate(dac)
    }

    fun selectPreferredDac(vendorId: Int, productId: Int, deviceName: String) {
        synchronized(connLock) {
            preferredDeviceKey = formatDeviceKey(vendorId, productId, deviceName)
            disconnectedIdentity = null
        }
        scanConnectedDacs(expectedGeneration = sessionGenCounter.incrementAndGet())
    }

    fun start() {
        if (registered) return
        registered = true
        val filter = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
            addAction(ACTION_USB_PERMISSION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            appContext.registerReceiver(usbReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            appContext.registerReceiver(usbReceiver, filter)
        }
        scanConnectedDacs(expectedGeneration = sessionGenCounter.incrementAndGet())
    }

    fun stop() {
        if (!registered) return
        registered = false
        sessionGenCounter.incrementAndGet()
        runCatching { appContext.unregisterReceiver(usbReceiver) }
        detachExecutor.execute {
            NativeUsbAudioTransport.stop()
            releaseActiveConnection()
        }
    }

    fun scanConnectedDacs(expectedGeneration: Long = sessionGenCounter.get()) {
        val mgr = usbManager ?: run {
            _discoveredDac.value = null
            return
        }
        val audioDevice = selectDeterministicAudioDevice(mgr)
        if (expectedGeneration != sessionGenCounter.get()) {
            return
        }
        if (audioDevice == null) {
            declinedDeviceName = null
            releaseActiveConnection()
            _discoveredDac.value = null
            return
        }

        val hasPerm = mgr.hasPermission(audioDevice)
        if (hasPerm && declinedDeviceName == audioDevice.deviceName) {
            declinedDeviceName = null
        }
        val safeSerial = if (hasPerm) {
            runCatching { audioDevice.serialNumber?.trim()?.takeIf { it.isNotBlank() } }.getOrNull()
        } else {
            null
        }
        var probedRates: List<Int> = emptyList()
        val caps = if (hasPerm) {
            runCatching {
                val conn = mgr.openDevice(audioDevice)
                try {
                    val raw = conn?.rawDescriptors
                    val parsed = if (raw != null) UacDescriptorParser.parse(raw) else UacDeviceCapabilities()
                    if (conn != null && parsed.uacVersion == UacVersion.UAC2 && parsed.audioControlInterface >= 0) {
                        val firstAlt = parsed.streamingAltSettings.firstOrNull()
                        val chain = firstAlt?.let { parsed.resolvePlaybackChain(it) }
                        val clkId = chain?.clockSourceId?.takeIf { it > 0 }
                            ?: parsed.clockSources.firstOrNull { it.isFrequencyControllable }?.clockId
                            ?: parsed.clockSources.firstOrNull()?.clockId
                            ?: 0
                        if (clkId > 0) {
                            probedRates = NativeUsbAudioTransport.queryUac2SupportedRates(
                                fd = conn.fileDescriptor,
                                clockSourceId = clkId,
                                controlInterfaceNumber = parsed.audioControlInterface
                            )
                        }
                    }
                    parsed
                } finally {
                    conn?.close()
                }
            }.getOrDefault(UacDeviceCapabilities())
        } else {
            UacDeviceCapabilities()
        }

        if (expectedGeneration != sessionGenCounter.get()) {
            return
        }

        _discoveredDac.value = DiscoveredUsbDac(
            deviceName = audioDevice.deviceName,
            productName = audioDevice.productName?.trim().orEmpty().ifBlank { "USB Audio DAC" },
            vendorId = audioDevice.vendorId,
            productId = audioDevice.productId,
            hasPermission = hasPerm,
            userDeclinedPermission = declinedDeviceName == audioDevice.deviceName,
            capabilities = caps,
            probedUac2RatesHz = probedRates,
            serialNumber = safeSerial,
            sessionGeneration = expectedGeneration
        )
    }

    fun requestPermissionForActiveDac(userInitiated: Boolean = true): Boolean {
        val mgr = usbManager ?: return false
        val device = selectDeterministicAudioDevice(mgr) ?: return false
        if (mgr.hasPermission(device)) {
            scanConnectedDacs(expectedGeneration = sessionGenCounter.incrementAndGet())
            return true
        }
        if (!userInitiated && declinedDeviceName == device.deviceName) {
            return false
        }
        if (userInitiated) {
            declinedDeviceName = null
        }
        val intent = Intent(ACTION_USB_PERMISSION).setPackage(appContext.packageName)
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val pi = PendingIntent.getBroadcast(appContext, 0, intent, flags)
        mgr.requestPermission(device, pi)
        return true
    }

    fun ensureExclusiveConnection(
        interfaceNumber: Int,
        controlInterfaceNumber: Int = -1
    ): UsbDeviceConnection? = synchronized(connLock) {
        val mgr = usbManager ?: return null
        val device = selectDeterministicAudioDevice(mgr) ?: return null
        if (!mgr.hasPermission(device)) return null
        val existing = activeConnection
        val id = activeIdentity
        if (existing != null &&
            id != null &&
            id.deviceName == device.deviceName &&
            id.vendorId == device.vendorId &&
            id.productId == device.productId &&
            existing.fileDescriptor >= 0
        ) {
            return existing
        }
        return openExclusiveConnectionLocked(mgr, device, interfaceNumber, controlInterfaceNumber)
    }

    fun openExclusiveConnection(
        interfaceNumber: Int,
        controlInterfaceNumber: Int = -1
    ): UsbDeviceConnection? = synchronized(connLock) {
        val mgr = usbManager ?: return null
        val device = selectDeterministicAudioDevice(mgr) ?: return null
        if (!mgr.hasPermission(device)) return null
        return openExclusiveConnectionLocked(mgr, device, interfaceNumber, controlInterfaceNumber)
    }

    private fun openExclusiveConnectionLocked(
        mgr: UsbManager,
        device: UsbDevice,
        interfaceNumber: Int,
        controlInterfaceNumber: Int
    ): UsbDeviceConnection? {
        releaseActiveConnectionLocked()
        val conn = mgr.openDevice(device) ?: return null
        val allIfaces = (0 until device.interfaceCount).map { device.getInterface(it) }
        if (controlInterfaceNumber >= 0 && controlInterfaceNumber != interfaceNumber) {
            allIfaces.firstOrNull { it.id == controlInterfaceNumber }?.let { acIface ->
                conn.claimInterface(acIface, true)
            }
        }
        val targetIface = allIfaces.firstOrNull { it.id == interfaceNumber }
        if (targetIface != null && !conn.claimInterface(targetIface, true)) {
            conn.close()
            return null
        }
        val safeSerial = runCatching { device.serialNumber?.trim()?.takeIf { it.isNotBlank() } }.getOrNull()
        activeDevice = device
        activeConnection = conn
        activeIdentity = ActiveDacIdentity(
            vendorId = device.vendorId,
            productId = device.productId,
            deviceName = device.deviceName,
            serialNumber = safeSerial,
            sessionGeneration = sessionGenCounter.get()
        )
        preferredDeviceKey = formatDeviceKey(device.vendorId, device.productId, device.deviceName)
        return conn
    }

    fun releaseActiveConnection() = synchronized(connLock) {
        releaseActiveConnectionLocked()
    }

    private fun releaseActiveConnectionLocked() {
        runCatching { activeConnection?.close() }
        activeConnection = null
        activeDevice = null
        activeIdentity = null
    }

    private fun selectDeterministicAudioDevice(mgr: UsbManager): UsbDevice? {
        val audioDevices = mgr.deviceList.values
            .filter { isUsbAudioDevice(it) }
            .sortedWith(compareBy<UsbDevice>({ it.vendorId }, { it.productId }, { it.deviceName }))
        if (audioDevices.isEmpty()) return null

        val prefKey = synchronized(connLock) {
            activeIdentity?.let { formatDeviceKey(it.vendorId, it.productId, it.deviceName) } ?: preferredDeviceKey
        }
        if (prefKey != null) {
            audioDevices.firstOrNull { formatDeviceKey(it.vendorId, it.productId, it.deviceName) == prefKey }
                ?.let { return it }
        }
        return audioDevices.first()
    }

    private fun matchesActiveOrDiscoveredDacLocked(detached: UsbDevice?): Boolean {
        val active = activeIdentity
        val disc = _discoveredDac.value
        if (active == null && disc == null) return false
        if (detached == null) {
            val mgr = usbManager ?: return true
            return mgr.deviceList.values.none { isUsbAudioDevice(it) }
        }
        if (!isUsbAudioDevice(detached)) {
            return false
        }
        if (active != null) {
            return detached.vendorId == active.vendorId &&
                detached.productId == active.productId &&
                detached.deviceName == active.deviceName
        }
        return disc != null &&
            detached.vendorId == disc.vendorId &&
            detached.productId == disc.productId &&
            detached.deviceName == disc.deviceName
    }

    private fun extractUsbDevice(intent: Intent): UsbDevice? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
        }
    }

    private fun formatDeviceKey(vendorId: Int, productId: Int, deviceName: String): String =
        "${vendorId and 0xFFFF}:${productId and 0xFFFF}:$deviceName"

    private fun isUsbAudioDevice(device: UsbDevice): Boolean {
        if (device.deviceClass == UsbConstants.USB_CLASS_AUDIO) return true
        for (i in 0 until device.interfaceCount) {
            if (device.getInterface(i).interfaceClass == UsbConstants.USB_CLASS_AUDIO) {
                return true
            }
        }
        return false
    }

    companion object {
        const val ACTION_USB_PERMISSION = "com.vinchord.player.action.USB_DAC_PERMISSION"
    }
}

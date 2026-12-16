package com.vinchord.player.audio.usb

import com.vinchord.player.audio.pcm.PcmFormat
import com.vinchord.player.audio.pcm.PcmSampleFormat

enum class UacVersion(val label: String) {
    UAC1("UAC 1.0"),
    UAC2("UAC 2.0"),
    UAC3("UAC 3.0"),
    UNKNOWN("Unknown")
}

enum class IsoSyncType {
    NONE,
    ASYNCHRONOUS,
    ADAPTIVE,
    SYNCHRONOUS
}

data class UacClockSource(
    val clockId: Int,
    val attributes: Int,
    val controls: Int
) {
    val isFrequencyControllable: Boolean
        get() = (controls and 0x03) == 0x03 // Read/Write clock frequency control
}

data class UacClockSelector(
    val selectorId: Int,
    val sourceClockIds: List<Int>
)

data class UacTerminal(
    val terminalId: Int,
    val terminalType: Int,
    val isOutput: Boolean,
    val sourceId: Int = 0,
    val clockId: Int = 0
)

data class UacFeatureUnit(
    val unitId: Int,
    val sourceId: Int = 0,
    val supportsMute: Boolean,
    val supportsVolume: Boolean
)

data class UacStreamingAltSetting(
    val interfaceNumber: Int,
    val alternateSetting: Int,
    val terminalLink: Int = 0,
    val channels: Int,
    val subslotSizeBytes: Int,
    val bitResolution: Int,
    val discreteSampleRatesHz: List<Int>,
    val continuousRateRangeHz: IntRange?,
    val outEndpointAddress: Int,
    val maxPacketSize: Int,
    val interval: Int,
    val syncType: IsoSyncType,
    val feedbackEndpointAddress: Int? = null,
    val feedbackMaxPacketSize: Int = 0,
    val feedbackInterval: Int = 1,
    val isRawDsdAltSetting: Boolean = false
) {
    fun toPcmSampleFormat(): PcmSampleFormat? = when {
        subslotSizeBytes == 2 && bitResolution <= 16 -> PcmSampleFormat.PCM_16
        subslotSizeBytes == 3 && bitResolution <= 24 -> PcmSampleFormat.PCM_24_PACKED
        subslotSizeBytes == 4 && bitResolution == 24 -> PcmSampleFormat.PCM_24_IN_32
        subslotSizeBytes == 4 && bitResolution >= 32 -> PcmSampleFormat.PCM_32
        else -> null
    }

    fun supportsRate(rateHz: Int): Boolean {
        if (discreteSampleRatesHz.contains(rateHz)) return true
        if (continuousRateRangeHz != null && rateHz in continuousRateRangeHz) return true
        return false
    }
}

data class UacPlaybackChain(
    val clockSourceId: Int = 0,
    val clockSelectorId: Int = 0,
    val clockSelectorPin: Int = 0,
    val featureUnitId: Int = 0
)

data class UacDeviceCapabilities(
    val uacVersion: UacVersion = UacVersion.UNKNOWN,
    val audioControlInterface: Int = -1,
    val clockSources: List<UacClockSource> = emptyList(),
    val clockSelectors: List<UacClockSelector> = emptyList(),
    val terminals: List<UacTerminal> = emptyList(),
    val featureUnits: List<UacFeatureUnit> = emptyList(),
    val streamingAltSettings: List<UacStreamingAltSetting> = emptyList()
) {
    /**
     * Traces the UAC AudioControl topology starting from an AudioStreaming interface's
     * bTerminalLink (USB Input Terminal) to locate the exact playback Clock Source,
     * Clock Selector pin (if any), and playback Feature Unit (avoiding Mic/ADC units).
     */
    fun resolvePlaybackChain(alt: UacStreamingAltSetting): UacPlaybackChain {
        val inputTerminal = terminals.firstOrNull { !it.isOutput && it.terminalId == alt.terminalLink }
            ?: terminals.firstOrNull { !it.isOutput && it.terminalType == 0x0101 } // USB Streaming Input

        // Find Feature Unit fed directly by the playback Input Terminal, or feeding a Speaker/Headphone Output Terminal
        val playbackOutputTypes = setOf(0x0301, 0x0302, 0x0303, 0x0304, 0x0305, 0x0306, 0x0307, 0x0603)
        val outputTerminal = terminals.firstOrNull { it.isOutput && it.terminalType in playbackOutputTypes }
            ?: terminals.firstOrNull { it.isOutput && it.terminalType != 0x0101 }

        val linkedFu = featureUnits.firstOrNull { fu ->
            (inputTerminal != null && fu.sourceId == inputTerminal.terminalId) ||
                (outputTerminal != null && outputTerminal.sourceId == fu.unitId)
        } ?: featureUnits.firstOrNull { it.supportsVolume || it.supportsMute }
            ?: featureUnits.firstOrNull()

        // Resolve UAC2 Clock Source / Clock Selector attached to the playback terminal
        var resolvedClockId = 0
        var resolvedSelectorId = 0
        var resolvedSelectorPin = 0

        val terminalClockRef = inputTerminal?.clockId?.takeIf { it > 0 }
            ?: outputTerminal?.clockId?.takeIf { it > 0 }
            ?: 0

        if (terminalClockRef > 0) {
            val directClock = clockSources.firstOrNull { it.clockId == terminalClockRef }
            if (directClock != null) {
                resolvedClockId = directClock.clockId
            } else {
                val selector = clockSelectors.firstOrNull { it.selectorId == terminalClockRef }
                if (selector != null) {
                    resolvedSelectorId = selector.selectorId
                    val controllableIdx = selector.sourceClockIds.indexOfFirst { cid ->
                        clockSources.any { it.clockId == cid && it.isFrequencyControllable }
                    }
                    val pickIdx = if (controllableIdx >= 0) controllableIdx else 0
                    if (pickIdx < selector.sourceClockIds.size) {
                        resolvedClockId = selector.sourceClockIds[pickIdx]
                        resolvedSelectorPin = pickIdx + 1 // UAC2 selector pins are 1-based
                    }
                }
            }
        }

        if (resolvedClockId == 0) {
            resolvedClockId = clockSources.firstOrNull { it.isFrequencyControllable }?.clockId
                ?: clockSources.firstOrNull()?.clockId
                ?: 0
        }

        return UacPlaybackChain(
            clockSourceId = resolvedClockId,
            clockSelectorId = resolvedSelectorId,
            clockSelectorPin = resolvedSelectorPin,
            featureUnitId = linkedFu?.unitId ?: 0
        )
    }
}

data class UsbNegotiationResult(
    val supported: Boolean,
    val selectedAltSetting: UacStreamingAltSetting? = null,
    val selectedClockSource: UacClockSource? = null,
    val playbackChain: UacPlaybackChain = UacPlaybackChain(),
    val negotiatedFormat: PcmFormat? = null,
    val resamplingRequired: Boolean = false,
    val preservesIntegerSamples: Boolean = false,
    val reason: String
)

/**
 * Pure-Kotlin, bounds-checked USB Audio Class (UAC1 & UAC2) raw descriptor parser.
 * Parses AudioControl topology (Terminals, Feature Units, Clock Sources, Clock Selectors)
 * and AudioStreaming Type I PCM alternate settings + explicit feedback endpoints.
 */
object UacDescriptorParser {

    private const val DESC_INTERFACE = 0x04
    private const val DESC_ENDPOINT = 0x05
    private const val DESC_CS_INTERFACE = 0x24

    private const val USB_CLASS_AUDIO = 0x01
    private const val SUBCLASS_AUDIOCONTROL = 0x01
    private const val SUBCLASS_AUDIOSTREAMING = 0x02

    private const val AC_HEADER = 0x01
    private const val AC_INPUT_TERMINAL = 0x02
    private const val AC_OUTPUT_TERMINAL = 0x03
    private const val AC_FEATURE_UNIT = 0x06
    private const val AC_CLOCK_SOURCE = 0x0A
    private const val AC_CLOCK_SELECTOR = 0x0B

    private const val AS_GENERAL = 0x01
    private const val AS_FORMAT_TYPE = 0x02

    fun parse(raw: ByteArray): UacDeviceCapabilities {
        if (raw.size < 9) return UacDeviceCapabilities()

        var uacVersion = UacVersion.UNKNOWN
        var acInterface = -1
        val clocks = mutableListOf<UacClockSource>()
        val clockSelectors = mutableListOf<UacClockSelector>()
        val terminals = mutableListOf<UacTerminal>()
        val featureUnits = mutableListOf<UacFeatureUnit>()
        val altSettings = mutableListOf<UacStreamingAltSetting>()

        var curClass = -1
        var curSubclass = -1
        var curIfaceNum = -1
        var curAlt = -1

        // Pending AudioStreaming state for current interface/alt
        var pendingTerminalLink = 0
        var pendingChannels = 0
        var pendingSubslot = 0
        var pendingBits = 0
        var pendingDiscreteRates = mutableListOf<Int>()
        var pendingRange: IntRange? = null
        var pendingOutEp = -1
        var pendingMaxPkt = 0
        var pendingInterval = 1
        var pendingSync = IsoSyncType.NONE
        var pendingFeedbackEp: Int? = null
        var pendingFeedbackMaxPkt = 0
        var pendingFeedbackInterval = 1

        fun flushPendingStreaming() {
            if (curClass == USB_CLASS_AUDIO && curSubclass == SUBCLASS_AUDIOSTREAMING &&
                curAlt > 0 && pendingOutEp >= 0 && pendingChannels > 0 && pendingSubslot > 0
            ) {
                altSettings.add(
                    UacStreamingAltSetting(
                        interfaceNumber = curIfaceNum,
                        alternateSetting = curAlt,
                        terminalLink = pendingTerminalLink,
                        channels = pendingChannels,
                        subslotSizeBytes = pendingSubslot,
                        bitResolution = pendingBits,
                        discreteSampleRatesHz = pendingDiscreteRates.distinct().sorted(),
                        continuousRateRangeHz = pendingRange,
                        outEndpointAddress = pendingOutEp,
                        maxPacketSize = pendingMaxPkt,
                        interval = pendingInterval,
                        syncType = pendingSync,
                        feedbackEndpointAddress = pendingFeedbackEp,
                        feedbackMaxPacketSize = pendingFeedbackMaxPkt,
                        feedbackInterval = pendingFeedbackInterval
                    )
                )
            }
            pendingTerminalLink = 0
            pendingChannels = 0
            pendingSubslot = 0
            pendingBits = 0
            pendingDiscreteRates = mutableListOf()
            pendingRange = null
            pendingOutEp = -1
            pendingMaxPkt = 0
            pendingInterval = 1
            pendingSync = IsoSyncType.NONE
            pendingFeedbackEp = null
            pendingFeedbackMaxPkt = 0
            pendingFeedbackInterval = 1
        }

        var pos = 0
        while (pos + 2 <= raw.size) {
            val len = raw[pos].toInt() and 0xFF
            if (len < 2 || pos + len > raw.size) break
            val type = raw[pos + 1].toInt() and 0xFF

            when (type) {
                DESC_INTERFACE -> {
                    flushPendingStreaming()
                    if (len >= 9) {
                        curIfaceNum = raw[pos + 2].toInt() and 0xFF
                        curAlt = raw[pos + 3].toInt() and 0xFF
                        curClass = raw[pos + 5].toInt() and 0xFF
                        curSubclass = raw[pos + 6].toInt() and 0xFF
                        val proto = raw[pos + 7].toInt() and 0xFF
                        if (curClass == USB_CLASS_AUDIO && curSubclass == SUBCLASS_AUDIOCONTROL) {
                            acInterface = curIfaceNum
                            if (proto == 0x30) uacVersion = UacVersion.UAC3
                            else if (proto == 0x20) uacVersion = UacVersion.UAC2
                            else if (uacVersion == UacVersion.UNKNOWN) uacVersion = UacVersion.UAC1
                        }
                    }
                }

                DESC_CS_INTERFACE -> {
                    if (len >= 3 && curClass == USB_CLASS_AUDIO) {
                        val subtype = raw[pos + 2].toInt() and 0xFF
                        if (curSubclass == SUBCLASS_AUDIOCONTROL) {
                            when (subtype) {
                                AC_HEADER -> {
                                    if (len >= 5) {
                                        val bcd = readU16(raw, pos + 3)
                                        uacVersion = when {
                                        bcd >= 0x0300 -> UacVersion.UAC3
                                        bcd >= 0x0200 -> UacVersion.UAC2
                                        else -> UacVersion.UAC1
                                    }
                                    }
                                }
                                AC_INPUT_TERMINAL -> {
                                    if (len >= 8) {
                                        val tid = raw[pos + 3].toInt() and 0xFF
                                        val ttype = readU16(raw, pos + 4)
                                        val clkId = if (uacVersion == UacVersion.UAC2 && len >= 8) {
                                            raw[pos + 7].toInt() and 0xFF
                                        } else 0
                                        terminals.add(
                                            UacTerminal(
                                                terminalId = tid,
                                                terminalType = ttype,
                                                isOutput = false,
                                                clockId = clkId
                                            )
                                        )
                                    }
                                }
                                AC_OUTPUT_TERMINAL -> {
                                    if (len >= 9) {
                                        val tid = raw[pos + 3].toInt() and 0xFF
                                        val ttype = readU16(raw, pos + 4)
                                        val srcId = raw[pos + 7].toInt() and 0xFF
                                        val clkId = if (uacVersion == UacVersion.UAC2 && len >= 9) {
                                            raw[pos + 8].toInt() and 0xFF
                                        } else 0
                                        terminals.add(
                                            UacTerminal(
                                                terminalId = tid,
                                                terminalType = ttype,
                                                isOutput = true,
                                                sourceId = srcId,
                                                clockId = clkId
                                            )
                                        )
                                    }
                                }
                                AC_CLOCK_SOURCE -> {
                                    if (len >= 8) {
                                        clocks.add(
                                            UacClockSource(
                                                clockId = raw[pos + 3].toInt() and 0xFF,
                                                attributes = raw[pos + 4].toInt() and 0xFF,
                                                controls = raw[pos + 5].toInt() and 0xFF
                                            )
                                        )
                                    }
                                }
                                AC_CLOCK_SELECTOR -> {
                                    if (len >= 7) {
                                        val selId = raw[pos + 3].toInt() and 0xFF
                                        val nrInPins = raw[pos + 4].toInt() and 0xFF
                                        val pins = mutableListOf<Int>()
                                        for (p in 0 until nrInPins) {
                                            if (pos + 5 + p < pos + len) {
                                                pins.add(raw[pos + 5 + p].toInt() and 0xFF)
                                            }
                                        }
                                        clockSelectors.add(UacClockSelector(selId, pins))
                                    }
                                }
                                AC_FEATURE_UNIT -> {
                                    if (uacVersion == UacVersion.UAC2 && len >= 9) {
                                        val unitId = raw[pos + 3].toInt() and 0xFF
                                        val srcId = raw[pos + 4].toInt() and 0xFF
                                        // UAC2 bmaControls(0..N) are 32-bit words starting at offset 5
                                        var anyMute = false
                                        var anyVol = false
                                        var cPos = pos + 5
                                        while (cPos + 4 <= pos + len - 1) {
                                            val bits = readU32(raw, cPos)
                                            if ((bits and 0x03) != 0) anyMute = true
                                            if (((bits ushr 2) and 0x03) != 0) anyVol = true
                                            cPos += 4
                                        }
                                        featureUnits.add(
                                            UacFeatureUnit(
                                                unitId = unitId,
                                                sourceId = srcId,
                                                supportsMute = anyMute,
                                                supportsVolume = anyVol
                                            )
                                        )
                                    } else if (len >= 7) {
                                        val unitId = raw[pos + 3].toInt() and 0xFF
                                        val srcId = raw[pos + 4].toInt() and 0xFF
                                        val ctrlSize = (raw[pos + 5].toInt() and 0xFF).coerceAtLeast(1)
                                        var anyMute = false
                                        var anyVol = false
                                        var cPos = pos + 6
                                        while (cPos + ctrlSize <= pos + len - 1) {
                                            val b = raw[cPos].toInt() and 0xFF
                                            if ((b and 0x01) != 0) anyMute = true
                                            if ((b and 0x02) != 0) anyVol = true
                                            cPos += ctrlSize
                                        }
                                        featureUnits.add(
                                            UacFeatureUnit(
                                                unitId = unitId,
                                                sourceId = srcId,
                                                supportsMute = anyMute,
                                                supportsVolume = anyVol
                                            )
                                        )
                                    }
                                }
                            }
                        } else if (curSubclass == SUBCLASS_AUDIOSTREAMING) {
                            when (subtype) {
                                AS_GENERAL -> {
                                    if (len >= 4) {
                                        pendingTerminalLink = raw[pos + 3].toInt() and 0xFF
                                    }
                                    // UAC2 AS_GENERAL carries bNrChannels at offset 10
                                    if (uacVersion == UacVersion.UAC2 && len >= 11) {
                                        pendingChannels = raw[pos + 10].toInt() and 0xFF
                                    }
                                }
                                AS_FORMAT_TYPE -> {
                                    if (len >= 6 && (raw[pos + 3].toInt() and 0xFF) == 0x01) { // FORMAT_TYPE_I
                                        if (uacVersion == UacVersion.UAC2) {
                                            pendingSubslot = raw[pos + 4].toInt() and 0xFF
                                            pendingBits = raw[pos + 5].toInt() and 0xFF
                                        } else if (len >= 8) {
                                            pendingChannels = raw[pos + 4].toInt() and 0xFF
                                            pendingSubslot = raw[pos + 5].toInt() and 0xFF
                                            pendingBits = raw[pos + 6].toInt() and 0xFF
                                            val samFreqType = raw[pos + 7].toInt() and 0xFF
                                            if (samFreqType == 0 && len >= 14) {
                                                val minRate = readU24(raw, pos + 8)
                                                val maxRate = readU24(raw, pos + 11)
                                                if (minRate in 8000..maxRate) {
                                                    pendingRange = minRate..maxRate
                                                }
                                            } else {
                                                var rPos = pos + 8
                                                for (k in 0 until samFreqType) {
                                                    if (rPos + 3 > pos + len) break
                                                    val r = readU24(raw, rPos)
                                                    if (r > 0) pendingDiscreteRates.add(r)
                                                    rPos += 3
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                DESC_ENDPOINT -> {
                    if (len >= 7 && curClass == USB_CLASS_AUDIO && curSubclass == SUBCLASS_AUDIOSTREAMING) {
                        val epAddr = raw[pos + 2].toInt() and 0xFF
                        val bmAttr = raw[pos + 3].toInt() and 0xFF
                        val transferType = bmAttr and 0x03
                        if (transferType == 0x01) { // Isochronous
                            val isIn = (epAddr and 0x80) != 0
                            val usageType = (bmAttr ushr 4) and 0x03
                            val pktSize = readU16(raw, pos + 4)
                            val bInt = (raw[pos + 6].toInt() and 0xFF).coerceAtLeast(1)
                            if (!isIn) {
                                pendingOutEp = epAddr
                                pendingMaxPkt = pktSize
                                pendingInterval = bInt
                                pendingSync = when ((bmAttr ushr 2) and 0x03) {
                                    1 -> IsoSyncType.ASYNCHRONOUS
                                    2 -> IsoSyncType.ADAPTIVE
                                    3 -> IsoSyncType.SYNCHRONOUS
                                    else -> IsoSyncType.NONE
                                }
                            } else if (usageType == 0x01 || pendingFeedbackEp == null) {
                                pendingFeedbackEp = epAddr
                                pendingFeedbackMaxPkt = pktSize
                                pendingFeedbackInterval = bInt
                            }
                        }
                    }
                }
            }
            pos += len
        }
        flushPendingStreaming()

        return UacDeviceCapabilities(
            uacVersion = uacVersion,
            audioControlInterface = acInterface,
            clockSources = clocks,
            clockSelectors = clockSelectors,
            terminals = terminals,
            featureUnits = featureUnits,
            streamingAltSettings = altSettings
        )
    }

    private fun readU16(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)

    private fun readU24(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xFF) or
            ((b[o + 1].toInt() and 0xFF) shl 8) or
            ((b[o + 2].toInt() and 0xFF) shl 16)

    private fun readU32(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xFF) or
            ((b[o + 1].toInt() and 0xFF) shl 8) or
            ((b[o + 2].toInt() and 0xFF) shl 16) or
            ((b[o + 3].toInt() and 0xFF) shl 24)
}

object UsbFormatNegotiator {

    fun negotiate(
        source: PcmFormat,
        caps: UacDeviceCapabilities,
        uac2SupportedRatesHz: List<Int> = emptyList(),
        dspActive: Boolean = false,
        preferSingleAlt24Bit: Boolean = true
    ): UsbNegotiationResult {
        if (caps.uacVersion == UacVersion.UAC3) {
            return UsbNegotiationResult(
                supported = false,
                reason = "UAC 3.0 DAC detected — direct UAC3 transport is not yet implemented; using safe Android output."
            )
        }
        if (caps.streamingAltSettings.isEmpty()) {
            return UsbNegotiationResult(
                supported = false,
                reason = "No AudioStreaming PCM alternate settings found in USB descriptors."
            )
        }

        val matchingChannelAlts = caps.streamingAltSettings.filter { it.channels == source.channelCount }
        if (matchingChannelAlts.isEmpty()) {
            return UsbNegotiationResult(
                supported = false,
                reason = "DAC does not expose a ${source.channelCount}-channel streaming interface."
            )
        }

        val rateMatched = matchingChannelAlts.filter { alt ->
            if (caps.uacVersion == UacVersion.UAC2) {
                uac2SupportedRatesHz.isEmpty() || uac2SupportedRatesHz.contains(source.sampleRateHz)
            } else {
                alt.supportsRate(source.sampleRateHz)
            }
        }

        // For UAC 2.0 DACs, prefer a single 24-bit container (zero-padded for 16-bit tracks)
        // so switching between 16-bit and 24-bit tracks never calls USBDEVFS_SETINTERFACE
        // (avoids MediaTek xhci_mtk_hcd_v2 kernel races and eliminates alt-switch static bursts).
        val preferSingleAlt24 = preferSingleAlt24Bit &&
            caps.uacVersion == UacVersion.UAC2 &&
            source.sampleFormat.validBitsPerSample <= 24
        val bestExact = rateMatched
            .filter { it.toPcmSampleFormat() != null }
            .sortedWith(
                compareByDescending<UacStreamingAltSetting> {
                    when {
                        preferSingleAlt24 && it.bitResolution == 24 && it.subslotSizeBytes == 3 -> 120
                        preferSingleAlt24 && it.bitResolution == 24 -> 115
                        it.bitResolution == source.sampleFormat.validBitsPerSample -> 100
                        it.bitResolution > source.sampleFormat.validBitsPerSample -> 80 - (it.bitResolution - source.sampleFormat.validBitsPerSample)
                        else -> it.bitResolution
                    }
                }
            )
            .firstOrNull()

        if (bestExact != null) {
            val outFmt = bestExact.toPcmSampleFormat()!!
            val chain = caps.resolvePlaybackChain(bestExact)
            val resolvedClock = caps.clockSources.firstOrNull { it.clockId == chain.clockSourceId }
                ?: caps.clockSources.firstOrNull { it.isFrequencyControllable }
                ?: caps.clockSources.firstOrNull()
            val preservesInt = !dspActive &&
                source.sampleFormat.isInteger &&
                outFmt.validBitsPerSample >= source.sampleFormat.validBitsPerSample
            return UsbNegotiationResult(
                supported = true,
                selectedAltSetting = bestExact,
                selectedClockSource = resolvedClock,
                playbackChain = chain,
                negotiatedFormat = PcmFormat(
                    sampleRateHz = source.sampleRateHz,
                    channelCount = bestExact.channels,
                    sampleFormat = outFmt
                ),
                resamplingRequired = false,
                preservesIntegerSamples = preservesInt,
                reason = "Matched ${caps.uacVersion.label} alt=${bestExact.alternateSetting} (${bestExact.bitResolution}-bit / ${source.sampleRateHz} Hz)."
            )
        }

        return UsbNegotiationResult(
            supported = false,
            reason = "USB DAC does not support ${source.sampleRateHz} Hz natively in any ${source.channelCount}ch PCM alternate setting."
        )
    }
}

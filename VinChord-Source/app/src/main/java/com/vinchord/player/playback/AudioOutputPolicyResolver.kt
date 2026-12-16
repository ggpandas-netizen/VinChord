package com.vinchord.player.playback

import com.vinchord.player.audio.driver.AudioDriverProfile
import com.vinchord.player.audio.driver.AudioOutputDriver
import com.vinchord.player.audio.driver.TriStateOption

/**
 * Distinct transport selected by the derived audio output policy.
 * Separates transport ownership from DSP bypass and Android USB mixer requests (Build 77, Alt 3A).
 */
enum class ResolvedAudioTransport(val label: String) {
    DIRECT_USB_EXCLUSIVE("Direct USB Host (usbdevfs)"),
    ANDROID_HIRES("Android Hi-Res (Media3)"),
    ANDROID_AUDIOTRACK("Android AudioTrack (Media3)"),
    ANDROID_STANDARD("Standard Android (Media3)")
}

/**
 * Pure input snapshot for [AudioOutputPolicyResolver].
 * Never mutates stored preferences or persists redundant derived flags.
 */
data class AudioOutputPolicyInput(
    val selectedRoute: AudioRouteKind,
    val selectedDriver: AudioOutputDriver,
    val usbRouteDriver: AudioOutputDriver = selectedDriver,
    val driverProfile: AudioDriverProfile,
    val globalStrictBitPerfect: Boolean,
    val effectiveAndroidOutputMode: AudioOutputMode,
    val dacAttached: Boolean,
    val dacPermitted: Boolean,
    val dacMatchesActiveSession: Boolean = true,
    val androidSupportsBitPerfectMixer: Boolean = false,
    val routeSupportsBitPerfectMixer: Boolean = false,
    val dspHasActiveProcessing: Boolean = false
)

/**
 * Derived, non-persisted audio output policy decision.
 *
 * Explicitly separates:
 * 1. Transport ([selectedTransport], [directUsbEligible])
 * 2. DSP bypass ([bypassDsp], [strictBitPerfectRequested], [strictBitPerfectSupported], [strictBitPerfectEffective])
 * 3. Android USB mixer bit-perfect request ([requestAndroidMixerBitPerfect])
 */
data class AudioOutputPolicyDecision(
    val selectedTransport: ResolvedAudioTransport,
    val directUsbEligible: Boolean,
    val bypassDsp: Boolean,
    val requestAndroidMixerBitPerfect: Boolean,
    val strictBitPerfectRequested: Boolean,
    val strictBitPerfectSupported: Boolean,
    val strictBitPerfectEffective: Boolean,
    val requiresFallback: Boolean,
    val unsupportedReason: String?,
    val effectiveStatusLabel: String
)

/**
 * Pure, deterministic Build 77 policy resolver separating:
 * - Output Transport (`USB_EXCLUSIVE` vs Android-managed `HI_RES` / `AUDIOTRACK` / others)
 * - DSP Bypass Policy (`Strict Bit-Perfect` via per-driver tri-state + global toggle + `noEqTone`)
 * - Android USB Mixer Request (`AudioOutputMode.BIT_PERFECT_ATTEMPT`)
 *
 * Design rules (Alternative 3A):
 * - Changing an output driver NEVER mutates `audioOutputMode` or `globalStrictBitPerfect`.
 * - Enabling/disabling `Strict Bit-Perfect` NEVER mutates `routeDrivers[USB_DAC]`.
 * - `USB_EXCLUSIVE` MAY carry DSP-processed audio when Strict Bit-Perfect is OFF.
 * - Android mixer bit-perfect is NEVER requested or reported as active while Direct USB
 *   bypasses Android's audio mixer.
 */
object AudioOutputPolicyResolver {

    fun resolve(input: AudioOutputPolicyInput): AudioOutputPolicyDecision {
        val usbDriverRequested =
            input.selectedDriver == AudioOutputDriver.USB_EXCLUSIVE ||
                (input.usbRouteDriver == AudioOutputDriver.USB_EXCLUSIVE && input.dacAttached)

        val directUsbEligible = usbDriverRequested &&
            input.dacAttached &&
            input.dacPermitted &&
            input.dacMatchesActiveSession

        val selectedTransport = when {
            directUsbEligible -> ResolvedAudioTransport.DIRECT_USB_EXCLUSIVE
            input.selectedDriver == AudioOutputDriver.HI_RES -> ResolvedAudioTransport.ANDROID_HIRES
            input.selectedDriver == AudioOutputDriver.AUDIO_TRACK -> ResolvedAudioTransport.ANDROID_AUDIOTRACK
            else -> ResolvedAudioTransport.ANDROID_STANDARD
        }

        // Strict Bit-Perfect (DSP bypass) policy derived purely from per-driver tri-state + global flag
        val strictRequestedByProfile = when (input.driverProfile.bitPerfectMode) {
            TriStateOption.ENABLE -> true
            TriStateOption.DISABLE -> false
            TriStateOption.AUTO -> input.globalStrictBitPerfect
        }
        val androidBitPerfectModeRequested =
            !directUsbEligible && input.effectiveAndroidOutputMode == AudioOutputMode.BIT_PERFECT_ATTEMPT

        val strictBitPerfectRequested = strictRequestedByProfile || androidBitPerfectModeRequested
        val strictBitPerfectSupported = when {
            directUsbEligible -> true
            input.selectedDriver.supportsBitPerfect &&
                input.selectedRoute == AudioRouteKind.USB_DAC &&
                input.androidSupportsBitPerfectMixer &&
                input.routeSupportsBitPerfectMixer -> true
            else -> false
        }

        // Direct USB can carry DSP when strict bypass is OFF; Android Bit-Perfect Attempt also requests DSP bypass
        val bypassDsp = when {
            directUsbEligible -> strictRequestedByProfile || input.driverProfile.noEqTone
            else -> (strictRequestedByProfile && input.selectedDriver.supportsBitPerfect) ||
                androidBitPerfectModeRequested ||
                input.driverProfile.noEqTone
        }

        // Android USB mixer bit-perfect is NEVER requested while Direct USB bypasses Android's mixer
        val requestAndroidMixerBitPerfect = !directUsbEligible &&
            input.effectiveAndroidOutputMode == AudioOutputMode.BIT_PERFECT_ATTEMPT &&
            input.selectedRoute == AudioRouteKind.USB_DAC &&
            input.androidSupportsBitPerfectMixer &&
            input.routeSupportsBitPerfectMixer &&
            (bypassDsp || !input.dspHasActiveProcessing)

        val strictBitPerfectEffective = when {
            directUsbEligible -> bypassDsp
            else -> requestAndroidMixerBitPerfect && bypassDsp
        }

        val (requiresFallback, unsupportedReason) = when {
            usbDriverRequested && !input.dacAttached ->
                true to "USB Exclusive selected, but no USB DAC is attached."
            usbDriverRequested && !input.dacPermitted ->
                true to "USB Exclusive waiting for Android USB host permission."
            usbDriverRequested && !input.dacMatchesActiveSession ->
                true to "Different USB DAC attached; explicit selection required."
            strictRequestedByProfile && !input.selectedDriver.supportsBitPerfect ->
                false to "Strict Bit-Perfect is not supported by ${input.selectedDriver.label}."
            androidBitPerfectModeRequested && input.selectedRoute != AudioRouteKind.USB_DAC ->
                true to "Android Bit-Perfect Attempt requires a USB DAC route."
            androidBitPerfectModeRequested && !input.androidSupportsBitPerfectMixer ->
                true to "Android Bit-Perfect Attempt requires Android 14+."
            androidBitPerfectModeRequested && !input.routeSupportsBitPerfectMixer ->
                true to "USB route does not advertise Android bit-perfect mixer support."
            else -> false to null
        }

        val effectiveStatusLabel = when {
            directUsbEligible && strictBitPerfectEffective ->
                "USB Exclusive · Strict Bit-Perfect"
            directUsbEligible && input.dspHasActiveProcessing ->
                "USB Exclusive · DSP Processing Active"
            directUsbEligible ->
                "USB Exclusive · Direct USB Transport (DSP Available)"
            selectedTransport == ResolvedAudioTransport.ANDROID_HIRES && requestAndroidMixerBitPerfect ->
                "Hi-Res · Android Mixer Bit-Perfect Requested"
            selectedTransport == ResolvedAudioTransport.ANDROID_HIRES && strictRequestedByProfile && !strictBitPerfectSupported ->
                "Hi-Res · Strict Bit-Perfect Unsupported"
            selectedTransport == ResolvedAudioTransport.ANDROID_HIRES ->
                "Hi-Res · Android-Managed Output"
            selectedTransport == ResolvedAudioTransport.ANDROID_AUDIOTRACK && strictRequestedByProfile ->
                "AudioTrack · Strict Bit-Perfect Unsupported"
            selectedTransport == ResolvedAudioTransport.ANDROID_AUDIOTRACK ->
                "AudioTrack · Standard Android Output"
            strictRequestedByProfile && !strictBitPerfectSupported ->
                "${input.selectedDriver.label} · Strict Bit-Perfect Unsupported"
            else ->
                "${input.selectedDriver.label} · Standard Android Output"
        }

        return AudioOutputPolicyDecision(
            selectedTransport = selectedTransport,
            directUsbEligible = directUsbEligible,
            bypassDsp = bypassDsp,
            requestAndroidMixerBitPerfect = requestAndroidMixerBitPerfect,
            strictBitPerfectRequested = strictBitPerfectRequested,
            strictBitPerfectSupported = strictBitPerfectSupported,
            strictBitPerfectEffective = strictBitPerfectEffective,
            requiresFallback = requiresFallback,
            unsupportedReason = unsupportedReason,
            effectiveStatusLabel = effectiveStatusLabel
        )
    }
}

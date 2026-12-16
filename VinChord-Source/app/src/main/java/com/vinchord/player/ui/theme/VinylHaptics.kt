package com.vinchord.player.ui.theme

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import java.util.concurrent.atomic.AtomicLong

/**
 * Semantic haptic vocabulary for VinChord.
 * Maps distinct physical UI moments to Android's modern Compose HapticFeedbackType
 * constants with a 40 ms rate limit so rapid gestures never buzz into mud.
 */
enum class VinylHaptic {
    Tick,
    Step,
    Confirm,
    Reject,
    Detent,
    LongPress,
    ToggleOn,
    ToggleOff
}

private val lastVinylHapticMs = AtomicLong(0L)
private const val HAPTIC_MIN_INTERVAL_MS = 40L

fun HapticFeedback.playVinyl(
    type: VinylHaptic,
    enabled: Boolean = true,
    bypassRateLimit: Boolean = false
) {
    if (!enabled) return
    val now = SystemClock.uptimeMillis()
    val prev = lastVinylHapticMs.get()
    if (!bypassRateLimit && now - prev < HAPTIC_MIN_INTERVAL_MS) return
    lastVinylHapticMs.set(now)

    val composeType = when (type) {
        VinylHaptic.Tick -> HapticFeedbackType.SegmentTick
        VinylHaptic.Step -> HapticFeedbackType.SegmentFrequentTick
        VinylHaptic.Confirm -> HapticFeedbackType.Confirm
        VinylHaptic.Reject -> HapticFeedbackType.Reject
        VinylHaptic.Detent -> HapticFeedbackType.GestureThresholdActivate
        VinylHaptic.LongPress -> HapticFeedbackType.LongPress
        VinylHaptic.ToggleOn -> HapticFeedbackType.ToggleOn
        VinylHaptic.ToggleOff -> HapticFeedbackType.ToggleOff
    }
    performHapticFeedback(composeType)
}

@Composable
fun rememberVinylHapticPlayer(): (VinylHaptic) -> Unit {
    val haptic = LocalHapticFeedback.current
    val enabled = LocalVinylHapticsEnabled.current
    return { type -> haptic.playVinyl(type, enabled = enabled) }
}

package com.vinchord.player.ui.onboarding

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.lerp as lerpColor
import com.vinchord.player.ui.theme.LocalPowerRenderPolicy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.Image
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.vinchord.player.cloud.CloudServerConfig
import com.vinchord.player.library.ScanResult
import com.vinchord.player.ui.theme.SatoshiFontFamily
import com.vinchord.player.ui.theme.VinylCharcoal
import com.vinchord.player.ui.theme.VinylDarkBg
import com.vinchord.player.ui.theme.VinylIvory

@Composable
fun OnboardingFlow(
    hasStoragePermission: Boolean,
    safFolderUris: Set<String>,
    skipShortTracks: Boolean,
    isScanning: Boolean,
    lastScanResult: ScanResult?,
    reducedMotion: Boolean,
    onRequestPermission: () -> Unit,
    onAddSafFolder: () -> Unit,
    onRemoveSafFolder: (String) -> Unit,
    onToggleSkipShortTracks: (Boolean) -> Unit,
    onScanAndFinish: () -> Unit,
    initialProfileName: String = "Listener",
    initialProfileAvatarUri: String = "",
    onSaveProfile: (name: String, avatarUri: String?) -> Unit = { _, _ -> },
    onSaveOptionalCloudServer: (CloudServerConfig) -> Unit = {},
    hasActiveTrack: Boolean = false,
    activeArtworkUri: String? = null,
    miniArtworkBounds: Rect? = null,
    onBeginLibraryReveal: () -> Unit = {}
) {
    InteractiveVinylOnboarding(
        initialProfileName = initialProfileName,
        initialProfileAvatarUri = initialProfileAvatarUri,
        hasStoragePermission = hasStoragePermission,
        safFolderUris = safFolderUris,
        skipShortTracks = skipShortTracks,
        isScanning = isScanning,
        lastScanResult = lastScanResult,
        reducedMotion = reducedMotion,
        onRequestPermission = onRequestPermission,
        onAddSafFolder = onAddSafFolder,
        onRemoveSafFolder = onRemoveSafFolder,
        onToggleSkipShortTracks = onToggleSkipShortTracks,
        onSaveProfile = onSaveProfile,
        onSaveOptionalCloudServer = onSaveOptionalCloudServer,
        onCompleteOnboarding = onScanAndFinish,
        hasActiveTrack = hasActiveTrack,
        activeArtworkUri = activeArtworkUri,
        miniArtworkBounds = miniArtworkBounds,
        onBeginLibraryReveal = onBeginLibraryReveal
    )
}

/**
 * Dual-mode seamless Launcher -> Splash -> Home handoff for returning launches:
 * - Uses the unified VinChord crimson-label 12" LP (#D93B48) matching ic_launcher_vinyl_foreground.webp.
 * - When [hasCachedTrack] is true, glides smoothly onto the Mini-Player's artwork slot ([miniDiscBounds]).
 * - When [hasCachedTrack] is false, parts cleanly via Liner Curtain straight into Home.
 */
@Composable
fun VinChordRegularSplash(
    isDarkTheme: Boolean,
    reducedMotion: Boolean,
    hasCachedTrack: Boolean = false,
    miniDiscBounds: Rect? = null,
    hasCachedTrackProvider: () -> Boolean = { hasCachedTrack },
    miniDiscBoundsProvider: () -> Rect? = { miniDiscBounds },
    onFinished: () -> Unit
) {
    val context = LocalContext.current
    // Exact same pre-warmed 148-groove 180g crimson-label disc used by the launcher icon & system splash
    val sharedDiscBitmap = remember(context) { VinylDiscBitmapCache.getOrLoadLauncherDisc(context) }

    // Single continuous master timeline locked at startup (never restarts mid-spin when DataStore/layout resolves!)
    val elapsedMs = remember { mutableFloatStateOf(0f) }
    val totalDurationMs = remember(reducedMotion) {
        if (reducedMotion) 380f else 860f
    }

    val powerPolicy = LocalPowerRenderPolicy.current
    val minFrameStepNanos = if (powerPolicy.discSpinMaxFps <= 30) 1_000_000_000L / 30L else 0L

    LaunchedEffect(Unit) {
        val startNanos = withFrameNanos { it }
        var lastEmitNanos = 0L
        while (true) {
            val now = withFrameNanos { it }
            if (lastEmitNanos != 0L && minFrameStepNanos > 0L && (now - lastEmitNanos) < minFrameStepNanos) continue
            lastEmitNanos = now
            val ms = ((now - startNanos) / 1_000_000f).coerceAtLeast(0f)
            elapsedMs.floatValue = ms
            if (ms >= totalDurationMs) break
        }
        onFinished()
    }

    val isSystemDark = isSystemInDarkTheme()
    val systemSplashBg = if (isSystemDark) Color(0xFF1E1F22) else VinylIvory
    val bg = MaterialTheme.colorScheme.background
    val fg = if (isDarkTheme) VinylIvory else VinylCharcoal
    val density = LocalDensity.current

    // Android 12+ system splash renders a 108dp adaptive foreground inside a 288dp icon container:
    // 64/108 * 288dp = 170.67dp -> exact pixel-locked handoff from system splash with zero size pop!
    val systemMatchedDiscDp = 170.67.dp
    val smoothOutEasing = remember { CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f) }
    val exitGlideEasing = remember { CubicBezierEasing(0.32f, 0.0f, 0.18f, 1.0f) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val screenW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val screenH = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val centerX = screenW * 0.5f
        val centerY = screenH * 0.5f
        val baseDiscPx = with(density) { systemMatchedDiscDp.toPx() }

        val fallbackMiniCx = with(density) { 49.dp.toPx() }
        val fallbackMiniCy = screenH - with(density) { 114.dp.toPx() }
        val fallbackMiniDiam = with(density) { 38.dp.toPx() }

        val exitStartMs = if (reducedMotion) 180f else 480f
        val exitDurMs = (totalDurationMs - exitStartMs).coerceAtLeast(1f)

        // Backdrop & Wordmark layer (smoothly morphs from OS splash color to in-app/AMOLED theme bg with zero flash)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val exRaw = ((elapsedMs.floatValue - exitStartMs) / exitDurMs).coerceIn(0f, 1f)
                    val ex = exitGlideEasing.transform(exRaw)
                    alpha = (1f - ex * 1.15f).coerceIn(0f, 1f)
                }
                .drawBehind {
                    val blendT = (elapsedMs.floatValue / 180f).coerceIn(0f, 1f)
                    drawRect(lerpColor(systemSplashBg, bg, blendT))
                },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "VinChord",
                fontFamily = SatoshiFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
                letterSpacing = (-0.3).sp,
                color = fg,
                modifier = Modifier
                    .offset(y = 92.dp)
                    .graphicsLayer {
                        val t = elapsedMs.floatValue
                        val revealRaw = if (reducedMotion) 1f else ((t - 110f) / 240f).coerceIn(0f, 1f)
                        val reveal = smoothOutEasing.transform(revealRaw)
                        val fadeOutRaw = ((t - exitStartMs) / (exitDurMs * 0.58f)).coerceIn(0f, 1f)
                        alpha = (reveal * (1f - fadeOutRaw)).coerceIn(0f, 1f)
                        translationY = (1f - reveal) * 10.dp.toPx()
                    }
            )
        }

        // Identical 148-groove 180g Vinyl Disc on a single continuous velocity-matched 120Hz curve
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .size(systemMatchedDiscDp)
                .graphicsLayer {
                    val t = elapsedMs.floatValue
                    val norm = (t / totalDurationMs).coerceIn(0f, 1f)
                    val settleRaw = (t / exitStartMs.coerceAtLeast(1f)).coerceIn(0f, 1f)
                    val settle = smoothOutEasing.transform(settleRaw)
                    val exRaw = ((t - exitStartMs) / exitDurMs).coerceIn(0f, 1f)
                    val ex = exitGlideEasing.transform(exRaw)

                    val liveHasTrack = hasCachedTrackProvider()
                    val liveMiniRect = miniDiscBoundsProvider()?.takeIf { it.width >= 8f && it.height >= 8f }
                    val targetMiniCx = liveMiniRect?.center?.x ?: fallbackMiniCx
                    val targetMiniCy = liveMiniRect?.center?.y ?: fallbackMiniCy
                    val targetMiniDiam = liveMiniRect?.minDimension ?: fallbackMiniDiam
                    val targetMiniScale = (targetMiniDiam / baseDiscPx).coerceIn(0.18f, 0.45f)

                    // Single unbroken rotation across the entire splash (zero stop-and-restart stutter!)
                    rotationZ = if (reducedMotion) 0f else smoothOutEasing.transform(norm) * (if (liveHasTrack) 420f else 320f)

                    val holdScale = lerp(1.0f, 0.84f, settle)
                    if (liveHasTrack && !reducedMotion) {
                        val curScale = lerp(holdScale, targetMiniScale, ex)
                        scaleX = curScale
                        scaleY = curScale
                        val liftY = -settle * 10.dp.toPx()
                        translationX = lerp(0f, targetMiniCx - centerX, ex)
                        translationY = lerp(liftY, targetMiniCy - centerY, ex)
                        alpha = if (ex > 0.88f) ((1f - ex) / 0.12f).coerceIn(0f, 1f) else 1f
                    } else {
                        val exitScale = lerp(holdScale, holdScale * 0.92f, ex)
                        scaleX = exitScale
                        scaleY = exitScale
                        translationY = -settle * 10.dp.toPx() - ex * 14.dp.toPx()
                        alpha = (1f - ex * 1.2f).coerceIn(0f, 1f)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            if (sharedDiscBitmap != null) {
                Image(
                    bitmap = sharedDiscBitmap,
                    contentDescription = "VinChord Vinyl Disc",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                PhotorealisticFloatingVinyl(
                    rotationDegProvider = { 0f },
                    centerLabelColorProvider = { Color(0xFFD93B48) },
                    liftFractionProvider = { 0.25f },
                    isLightSurface = !isDarkTheme,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

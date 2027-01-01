package com.vinchord.player.ui.onboarding
import com.vinchord.player.ui.theme.vinylBouncyTouch
import androidx.compose.foundation.interaction.MutableInteractionSource

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import com.vinchord.player.ui.components.FluidCursorOutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil3.compose.AsyncImage
import com.vinchord.player.cloud.CloudProviderType
import com.vinchord.player.cloud.CloudServerConfig
import com.vinchord.player.library.ScanResult
import com.vinchord.player.playback.BluetoothCodecInspector
import com.vinchord.player.ui.components.AvatarCatalog
import com.vinchord.player.ui.components.BuiltInAvatarOption
import com.vinchord.player.ui.components.VinylSpinLoader
import com.vinchord.player.ui.theme.LocalVinylHapticsEnabled
import com.vinchord.player.ui.theme.SatoshiFontFamily
import com.vinchord.player.ui.theme.VinylIvory
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private val VinChordRed = Color(0xFFD93B48)

private enum class InteractiveBootStage(
    val stepIndex: Int,
    val surfaceColor: Color,
    val labelColor: Color
) {
    BOTTOM_FLICK(-1, Color(0xFF111014), VinChordRed),
    HELLO_NAME(0, Color(0xFF221419), Color(0xFFE0414F)),
    PROFILE_ICON(1, Color(0xFF162334), Color(0xFF56769C)),
    PERMISSIONS_FOLDERS(2, Color(0xFF142A24), Color(0xFF468772)),
    CLOUD_SETUP(3, Color(0xFF251A34), Color(0xFF8663A6)),
    SLEEVE_EXIT(4, Color(0xFF251A34), Color(0xFF8663A6))
}

private val AppleZoomEasing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
private val AppleTopTuckEasing = CubicBezierEasing(0.32f, 0.0f, 0.20f, 1.0f)
private val AppleMorphOutEasing = CubicBezierEasing(0.20f, 0.90f, 0.28f, 1.0f)

private val SLEEVE_CORNER_SHAPES = Array(33) { RoundedCornerShape(it.dp) }
private val SLEEVE_BG_COLORS = listOf(Color(0xFF231823), Color(0xFF361D2C), Color(0xFF141319))
private val SLEEVE_GLOW_COLORS = listOf(
    VinChordRed.copy(alpha = 0.84f),
    Color(0xFFB63A5C).copy(alpha = 0.32f),
    Color.Transparent
)

private inline fun lerpFloat(a: Float, b: Float, t: Float): Float = a + (b - a) * t

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InteractiveVinylOnboarding(
    initialProfileName: String,
    initialProfileAvatarUri: String,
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
    onSaveProfile: (name: String, avatarUri: String?) -> Unit,
    onSaveOptionalCloudServer: (CloudServerConfig) -> Unit,
    onCompleteOnboarding: () -> Unit,
    hasActiveTrack: Boolean = false,
    activeArtworkUri: String? = null,
    miniArtworkBounds: Rect? = null,
    onBeginLibraryReveal: () -> Unit = {}
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val hapticsEnabled = LocalVinylHapticsEnabled.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    var stage by remember { mutableStateOf(InteractiveBootStage.BOTTOM_FLICK) }
    var prevStageColor by remember { mutableStateOf(InteractiveBootStage.BOTTOM_FLICK.surfaceColor) }
    var navDirection by remember { mutableIntStateOf(1) }
    val curtainProgress = remember { Animatable(1f) }
    var hasPlayedLauncherIntro by remember { mutableStateOf(false) }
    var launcherSlideSettled by remember { mutableStateOf(reducedMotion) }

    var nameInput by remember { mutableStateOf(if (initialProfileName == "Listener") "" else initialProfileName) }
    var selectedAvatarUri by remember { mutableStateOf(initialProfileAvatarUri) }

    // Cloud setup optional fields
    var cloudType by remember { mutableStateOf(CloudProviderType.JELLYFIN) }
    var cloudUrl by remember { mutableStateOf("") }
    var cloudUser by remember { mutableStateOf("") }
    var cloudPass by remember { mutableStateOf("") }

    // Runtime permission state checks (Notification + Battery optimization)
    var notifGranted by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        )
    }
    var batteryExempt by remember {
        mutableStateOf(
            runCatching {
                val pm = context.getSystemService(PowerManager::class.java)
                pm?.isIgnoringBatteryOptimizations(context.packageName) == true
            }.getOrDefault(false)
        )
    }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notifGranted = granted
    }
    val batteryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        batteryExempt = runCatching {
            val pm = context.getSystemService(PowerManager::class.java)
            pm?.isIgnoringBatteryOptimizations(context.packageName) == true
        }.getOrDefault(false)
    }
    var nearbyGranted by remember {
        mutableStateOf(BluetoothCodecInspector.hasNearbyDevicesPermission(context))
    }
    val nearbySettingsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        nearbyGranted = BluetoothCodecInspector.hasNearbyDevicesPermission(context)
    }
    val nearbyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        nearbyGranted = granted || BluetoothCodecInspector.hasNearbyDevicesPermission(context)
        if (!nearbyGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:${context.packageName}")
                }
                nearbySettingsLauncher.launch(intent)
            }
        }
    }
    val photoPickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            selectedAvatarUri = uri.toString()
        }
    }

    fun transitionTo(next: InteractiveBootStage) {
        if (next == stage) return
        navDirection = if (next.stepIndex >= stage.stepIndex) 1 else -1
        prevStageColor = stage.surfaceColor
        stage = next
        if (next != InteractiveBootStage.SLEEVE_EXIT) {
            scope.launch {
                curtainProgress.snapTo(0f)
                curtainProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = if (reducedMotion) {
                        tween(durationMillis = 120)
                    } else {
                        spring(dampingRatio = 0.90f, stiffness = 215f)
                    }
                )
            }
        }
    }

    fun navigateBack() {
        val back = when (stage) {
            InteractiveBootStage.HELLO_NAME -> InteractiveBootStage.BOTTOM_FLICK
            InteractiveBootStage.PROFILE_ICON -> InteractiveBootStage.HELLO_NAME
            InteractiveBootStage.PERMISSIONS_FOLDERS -> InteractiveBootStage.PROFILE_ICON
            InteractiveBootStage.CLOUD_SETUP -> InteractiveBootStage.PERMISSIONS_FOLDERS
            else -> stage
        }
        if (back != stage) {
            transitionTo(back)
        }
    }

    BackHandler(enabled = stage != InteractiveBootStage.BOTTOM_FLICK && stage != InteractiveBootStage.SLEEVE_EXIT) {
        navigateBack()
    }

    // Center label smoothly morphs to harmonize with the newly revealed Liner Curtain page color
    val animatedLabelColorState = animateColorAsState(
        targetValue = stage.labelColor,
        animationSpec = if (reducedMotion) tween(120) else spring(dampingRatio = 0.88f, stiffness = 230f),
        label = "vinylCenterLabelColor"
    )

    // Physics Animatables (read exclusively inside graphicsLayer / Canvas draw phase -> 0 recompositions/frame!)
    val discScale = remember { Animatable(0.30f) }
    val discOffsetY = remember { Animatable(0f) }
    val discRotation = remember { Animatable(0f) }
    val discLift = remember { Animatable(0.16f) }
    val discAlpha = remember { Animatable(1f) }
    val introUiReveal = remember { Animatable(0f) }

    // Exit Sleeve Choreography Animatables
    val sleeveOffsetY = remember { Animatable(0f) }
    val sleeveOffsetX = remember { Animatable(0f) }
    val sleeveScale = remember { Animatable(0.88f) }
    val sleeveAlpha = remember { Animatable(0f) }
    val sleeveCornerDp = remember { Animatable(4f) }
    val sleeveSheen = remember { Animatable(0f) }
    val backdropAlpha = remember { Animatable(1f) }

    // Stationary-coordinate drag state (no recomposition during drag!)
    val dragDeltaYState = remember { mutableFloatStateOf(0f) }
    val isDraggingState = remember { mutableStateOf(false) }
    var flickVelocityY by remember { mutableFloatStateOf(0f) }
    var completedDispatched by remember { mutableStateOf(false) }
    var libraryRevealDispatched by remember { mutableStateOf(false) }
    var frozenAmbientOffset by remember { mutableFloatStateOf(0f) }
    val latestMiniBounds by rememberUpdatedState(miniArtworkBounds)

    // Battery-conscious infinite animations: only run when actively visible on screen
    val shouldAmbientSpin = !reducedMotion && stage != InteractiveBootStage.SLEEVE_EXIT
    val ambientDriftState = if (shouldAmbientSpin) {
        rememberInfiniteTransition(label = "vinylAmbientSpin").animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 28_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "ambientVinylDrift"
        )
    } else {
        remember { mutableFloatStateOf(0f) }
    }

    val shouldBreath = !reducedMotion && stage == InteractiveBootStage.BOTTOM_FLICK
    val breathPhaseState = if (shouldBreath) {
        rememberInfiniteTransition(label = "braunChevronBreath").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "braunBreathPhase"
        )
    } else {
        remember { mutableFloatStateOf(0.5f) }
    }

    fun fireHaptic() {
        if (hapticsEnabled) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    // OUTER FULL-SCREEN STAGE (NO imePadding here -> keeps vinyl & sleeve geometry 100% immune to IME!)
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val screenW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val screenH = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val discDiamPx = min(screenW * 0.94f, with(density) { 352.dp.toPx() })
        val discDiamDp = with(density) { discDiamPx.toDp() }
        val bottomHalfY = screenH * 0.50f
        val topHalfY = -screenH * 0.50f

        // Exact 1:1 square stage sleeve matching Build 242 PhysicalVinylStage (220.dp cap)
        val sleeveSizePx = min(screenW * 0.58f, with(density) { 220.dp.toPx() })
        val sleeveSizeDp = with(density) { sleeveSizePx.toDp() }
        val launcherIconStartScale = (with(density) { 108.dp.toPx() } / discDiamPx).coerceIn(0.24f, 0.40f)
        val sleeveFitDiscScale = ((sleeveSizePx * 0.94f) / discDiamPx).coerceIn(0.45f, 0.85f)

        // Stage choreography driver (keyed solely on stage; immune to keyboard height changes!)
        LaunchedEffect(stage) {
            when (stage) {
                InteractiveBootStage.BOTTOM_FLICK -> {
                    if (!hasPlayedLauncherIntro) {
                        hasPlayedLauncherIntro = true
                        if (reducedMotion) {
                            discScale.snapTo(1.0f)
                            discOffsetY.snapTo(bottomHalfY)
                            discLift.snapTo(0.16f)
                            introUiReveal.snapTo(1f)
                            launcherSlideSettled = true
                        } else {
                            // Beat 1: Launcher icon at dead-center smoothly zooms to full onboarding vinyl size
                            discScale.snapTo(launcherIconStartScale)
                            discOffsetY.snapTo(0f)
                            discLift.snapTo(0.42f)
                            introUiReveal.snapTo(0f)

                            val zoomScaleJob = launch {
                                discScale.animateTo(
                                    targetValue = 1.0f,
                                    animationSpec = tween(durationMillis = 440, easing = AppleZoomEasing)
                                )
                            }
                            val zoomSpinJob = launch {
                                discRotation.animateTo(
                                    targetValue = discRotation.value + 18f,
                                    animationSpec = tween(durationMillis = 440, easing = AppleZoomEasing)
                                )
                            }
                            zoomScaleJob.join()
                            zoomSpinJob.join()

                            // Beat 2: Calm hold at full onboarding vinyl size for 160ms
                            delay(160)

                            // Beat 3: Smoothly slide down to bottom dock + bloom hero copy & chevron cue
                            val slideYJob = launch {
                                discOffsetY.animateTo(
                                    targetValue = bottomHalfY,
                                    animationSpec = spring(dampingRatio = 0.88f, stiffness = 185f)
                                )
                            }
                            launch {
                                discRotation.animateTo(
                                    targetValue = discRotation.value + 38f,
                                    animationSpec = tween(durationMillis = 540, easing = FastOutSlowInEasing)
                                )
                            }
                            launch {
                                discLift.animateTo(0.16f, spring(dampingRatio = 0.90f, stiffness = 240f))
                            }
                            launch {
                                delay(140)
                                introUiReveal.animateTo(1f, tween(durationMillis = 360, easing = FastOutSlowInEasing))
                            }
                            slideYJob.join()
                            launcherSlideSettled = true
                        }
                    } else {
                        // Returning back from Step 1 -> glide smoothly from top dock back to bottom dock
                        launcherSlideSettled = true
                        introUiReveal.snapTo(1f)
                        val dur = if (reducedMotion) 120 else 520
                        launch { discScale.animateTo(1.0f, spring(dampingRatio = 0.86f, stiffness = 210f)) }
                        launch {
                            discOffsetY.animateTo(
                                targetValue = bottomHalfY,
                                animationSpec = if (reducedMotion) tween(dur) else spring(dampingRatio = 0.88f, stiffness = 195f)
                            )
                        }
                        launch { discRotation.animateTo(discRotation.value - 54f, tween(dur, easing = FastOutSlowInEasing)) }
                        launch { discLift.animateTo(0.16f, spring(dampingRatio = 0.90f, stiffness = 260f)) }
                    }
                }

                InteractiveBootStage.HELLO_NAME -> {
                    fireHaptic()
                    val v0 = flickVelocityY.coerceIn(-2800f, -380f)
                    flickVelocityY = 0f
                    launch { discScale.animateTo(1.0f, spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)) }
                    launch {
                        discOffsetY.animateTo(
                            targetValue = topHalfY,
                            animationSpec = if (reducedMotion) tween(140) else spring(dampingRatio = 0.88f, stiffness = 185f),
                            initialVelocity = if (reducedMotion) 0f else v0
                        )
                    }
                    launch {
                        discRotation.animateTo(
                            targetValue = discRotation.value + 96f,
                            animationSpec = tween(if (reducedMotion) 120 else 680, easing = CubicBezierEasing(0.18f, 0.92f, 0.28f, 1f))
                        )
                    }
                    launch { discLift.animateTo(0.24f, tween(340)) }
                }

                InteractiveBootStage.PROFILE_ICON,
                InteractiveBootStage.PERMISSIONS_FOLDERS,
                InteractiveBootStage.CLOUD_SETUP -> {
                    fireHaptic()
                    val spinStep = 64f * navDirection
                    launch { discOffsetY.animateTo(topHalfY, spring(dampingRatio = 0.86f, stiffness = 210f)) }
                    launch {
                        discRotation.animateTo(
                            targetValue = discRotation.value + spinStep,
                            animationSpec = tween(if (reducedMotion) 120 else 560, easing = CubicBezierEasing(0.22f, 0.95f, 0.32f, 1f))
                        )
                    }
                }

                InteractiveBootStage.SLEEVE_EXIT -> {
                    fireHaptic()
                    if (reducedMotion) {
                        if (!libraryRevealDispatched) {
                            libraryRevealDispatched = true
                            onBeginLibraryReveal()
                        }
                        backdropAlpha.animateTo(0f, tween(180))
                        discAlpha.snapTo(0f)
                        if (!completedDispatched) {
                            completedDispatched = true
                            onCompleteOnboarding()
                        }
                        return@LaunchedEffect
                    }

                    // Initialize sleeve off-screen at the bottom
                    sleeveOffsetX.snapTo(0f)
                    sleeveOffsetY.snapTo(screenH * 0.5f + sleeveSizePx * 0.72f)
                    sleeveScale.snapTo(0.88f)
                    sleeveAlpha.snapTo(0f)
                    sleeveCornerDp.snapTo(4f)
                    sleeveSheen.snapTo(0f)
                    discAlpha.snapTo(1f)

                    // Beat 1: Sleeve slides up from bottom to center stage while top-docked vinyl
                    // descends to align directly above the sleeve's TOP opening!
                    val discTopOpenY = -sleeveSizePx * 0.42f
                    val sleeveRiseYJob = launch {
                        sleeveOffsetY.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(dampingRatio = 0.86f, stiffness = 185f)
                        )
                    }
                    val sleeveRiseScaleJob = launch {
                        sleeveScale.animateTo(
                            targetValue = 1.0f,
                            animationSpec = spring(dampingRatio = 0.86f, stiffness = 185f)
                        )
                    }
                    launch {
                        sleeveAlpha.animateTo(1f, tween(durationMillis = 280, easing = FastOutSlowInEasing))
                    }
                    val discDescendJob = launch {
                        discOffsetY.animateTo(
                            targetValue = discTopOpenY,
                            animationSpec = tween(durationMillis = 600, easing = CubicBezierEasing(0.24f, 0.88f, 0.28f, 1f))
                        )
                    }
                    val discScaleJob = launch {
                        discScale.animateTo(
                            targetValue = sleeveFitDiscScale,
                            animationSpec = tween(durationMillis = 600, easing = CubicBezierEasing(0.24f, 0.88f, 0.28f, 1f))
                        )
                    }
                    launch {
                        discRotation.animateTo(
                            targetValue = discRotation.value + 52f,
                            animationSpec = tween(durationMillis = 600, easing = FastOutSlowInEasing)
                        )
                    }
                    sleeveRiseYJob.join()
                    sleeveRiseScaleJob.join()
                    discDescendJob.join()
                    discScaleJob.join()

                    // Beat 2: Vinyl disc slides straight DOWN from the TOP into the sleeve pocket!
                    val tuckJob = launch {
                        discOffsetY.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(durationMillis = 480, easing = AppleTopTuckEasing)
                        )
                    }
                    launch {
                        discRotation.animateTo(
                            targetValue = discRotation.value + 16f,
                            animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing)
                        )
                    }
                    // Subtle physical downward cushion as the LP seats inside the sleeve
                    val seatNudgeJob = launch {
                        delay(330)
                        val nudgePx = with(density) { 3.5.dp.toPx() }
                        sleeveOffsetY.animateTo(nudgePx, tween(110, easing = FastOutSlowInEasing))
                        sleeveOffsetY.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = 280f))
                    }
                    tuckJob.join()
                    discAlpha.snapTo(0f)
                    seatNudgeJob.join()

                    // Beat 3: Calm hold at dead center for 220ms with subtle studio sheen sweep
                    val sheenJob = launch {
                        sleeveSheen.animateTo(1f, tween(durationMillis = 220, easing = LinearEasing))
                    }
                    delay(220)
                    sheenJob.join()

                    // Reveal the live Main Library underneath right before Beat 4 so there is ZERO flash!
                    if (!libraryRevealDispatched) {
                        libraryRevealDispatched = true
                        onBeginLibraryReveal()
                    }
                    // Allow 2 layout frames so MiniPlayerBar reports its live anchors.mini bounds
                    withFrameNanos { }
                    withFrameNanos { }

                    // Beat 4: Dual Landing — Dock onto MiniPlayer if music is playing, or Morph into Main Library
                    if (hasActiveTrack) {
                        val liveMini = latestMiniBounds
                        val centerX = screenW * 0.5f
                        val centerY = screenH * 0.5f
                        val targetCx = liveMini?.center?.x ?: with(density) { 49.dp.toPx() }
                        val targetCy = liveMini?.center?.y ?: (screenH - with(density) { 114.dp.toPx() })
                        val targetDiamPx = (liveMini?.minDimension ?: with(density) { 44.dp.toPx() }).coerceAtLeast(24f)
                        val targetScale = (targetDiamPx / sleeveSizePx).coerceIn(0.16f, 0.45f)

                        val dockSpring = spring<Float>(dampingRatio = 0.84f, stiffness = 195f)
                        val bgJob = launch {
                            backdropAlpha.animateTo(0f, tween(durationMillis = 420, easing = FastOutSlowInEasing))
                        }
                        val xJob = launch { sleeveOffsetX.animateTo(targetCx - centerX, dockSpring) }
                        val yJob = launch { sleeveOffsetY.animateTo(targetCy - centerY, dockSpring) }
                        val sJob = launch { sleeveScale.animateTo(targetScale, dockSpring) }
                        val rJob = launch { sleeveCornerDp.animateTo(4f, tween(460, easing = FastOutSlowInEasing)) }

                        bgJob.join(); xJob.join(); yJob.join(); sJob.join(); rJob.join()
                        sleeveAlpha.animateTo(0f, tween(90, easing = FastOutSlowInEasing))
                    } else {
                        // Idle launch -> smoothly morph & expand centered sleeve into the Main Library page
                        val bgJob = launch {
                            backdropAlpha.animateTo(0f, tween(durationMillis = 540, easing = AppleMorphOutEasing))
                        }
                        val sJob = launch {
                            sleeveScale.animateTo(1.30f, tween(durationMillis = 560, easing = AppleMorphOutEasing))
                        }
                        val aJob = launch {
                            sleeveAlpha.animateTo(0f, tween(durationMillis = 440, easing = FastOutSlowInEasing))
                        }
                        val rJob = launch {
                            sleeveCornerDp.animateTo(4f, tween(durationMillis = 540, easing = AppleMorphOutEasing))
                        }
                        bgJob.join(); sJob.join(); aJob.join(); rJob.join()
                    }

                    if (!completedDispatched) {
                        completedDispatched = true
                        onCompleteOnboarding()
                    }
                }
            }
        }

        val contentTopPad = (discDiamDp * 0.55f).coerceIn(176.dp, 224.dp)

        // Helper lambdas (evaluated ONLY in graphicsLayer / Canvas draw phase -> zero recompositions!)
        val computeEffectiveY: () -> Float = {
            if (isDraggingState.value && stage == InteractiveBootStage.BOTTOM_FLICK) {
                (bottomHalfY + dragDeltaYState.floatValue).coerceIn(topHalfY, bottomHalfY + 42f)
            } else {
                val breathPx = if (stage == InteractiveBootStage.BOTTOM_FLICK && !isDraggingState.value && !reducedMotion) {
                    with(density) { (-5.0f * sin(breathPhaseState.value * PI.toFloat())).dp.toPx() } * introUiReveal.value
                } else 0f
                discOffsetY.value + breathPx
            }
        }

        val computeRevealProgress: () -> Float = {
            if (!launcherSlideSettled && stage == InteractiveBootStage.BOTTOM_FLICK) {
                0f
            } else {
                ((bottomHalfY - computeEffectiveY()) / (bottomHalfY - topHalfY).coerceAtLeast(1f)).coerceIn(0f, 1f)
            }
        }

        // 1. CURVED-ARC LINER CURTAIN PAGE BACKGROUND (Draw-phase only, fades out during Beat 4 landing)
        LinerCurtainSurface(
            previousColor = prevStageColor,
            currentColor = stage.surfaceColor,
            accentColor = stage.labelColor,
            progressProvider = { curtainProgress.value },
            discOriginYFractionProvider = {
                if (stage == InteractiveBootStage.BOTTOM_FLICK) {
                    ((screenH * 0.5f + computeEffectiveY()) / screenH).coerceIn(0f, 1f)
                } else 0f
            },
            discRadiusPx = discDiamPx * 0.49f,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = backdropAlpha.value }
        )

        // 1a. SINGLE Stationary Full-Screen Stage 0 Flick Gesture Catcher (eliminates duplicate-handler jitter!)
        if (stage == InteractiveBootStage.BOTTOM_FLICK) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(screenH) {
                        val velocityTracker = VelocityTracker()
                        detectVerticalDragGestures(
                            onDragStart = {
                                if (!launcherSlideSettled && !reducedMotion) return@detectVerticalDragGestures
                                velocityTracker.resetTracking()
                                isDraggingState.value = true
                                dragDeltaYState.floatValue = 0f
                                scope.launch { discLift.animateTo(0.92f, spring(dampingRatio = 0.86f, stiffness = 320f)) }
                            },
                            onVerticalDrag = { change, dragAmount ->
                                if (!isDraggingState.value) return@detectVerticalDragGestures
                                change.consume()
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                val nextDelta = dragDeltaYState.floatValue + dragAmount
                                // Soft rubber-band resistance only past top or below bottom dock
                                dragDeltaYState.floatValue = nextDelta.coerceIn(-screenH * 0.98f, 42f)
                            },
                            onDragCancel = {
                                if (!isDraggingState.value) return@detectVerticalDragGestures
                                val snapY = (bottomHalfY + dragDeltaYState.floatValue).coerceIn(topHalfY, bottomHalfY + 42f)
                                scope.launch {
                                    discOffsetY.snapTo(snapY)
                                    isDraggingState.value = false
                                    dragDeltaYState.floatValue = 0f
                                    discLift.animateTo(0.16f, spring(dampingRatio = 0.88f, stiffness = 260f))
                                    discOffsetY.animateTo(bottomHalfY, spring(dampingRatio = 0.86f, stiffness = 220f))
                                }
                            },
                            onDragEnd = {
                                if (!isDraggingState.value) return@detectVerticalDragGestures
                                val movedUpPx = -dragDeltaYState.floatValue
                                val velY = velocityTracker.calculateVelocity().y
                                val snapY = (bottomHalfY + dragDeltaYState.floatValue).coerceIn(topHalfY, bottomHalfY + 42f)
                                val distThresholdPx = with(density) { 52.dp.toPx() }
                                val flickMinDistPx = with(density) { 16.dp.toPx() }
                                val shouldAdvance = movedUpPx >= distThresholdPx || (velY < -320f && movedUpPx >= flickMinDistPx)
                                if (shouldAdvance) {
                                    flickVelocityY = velY
                                    scope.launch {
                                        // Snap BEFORE clearing isDragging so there is ZERO 1-frame snap-back
                                        discOffsetY.snapTo(snapY)
                                        isDraggingState.value = false
                                        dragDeltaYState.floatValue = 0f
                                        transitionTo(InteractiveBootStage.HELLO_NAME)
                                    }
                                } else {
                                    scope.launch {
                                        discOffsetY.snapTo(snapY)
                                        isDraggingState.value = false
                                        dragDeltaYState.floatValue = 0f
                                        discLift.animateTo(0.16f, spring(dampingRatio = 0.88f, stiffness = 260f))
                                        discOffsetY.animateTo(bottomHalfY, spring(dampingRatio = 0.86f, stiffness = 220f))
                                    }
                                }
                            }
                        )
                    }
            )

            // Atmospheric VinChord Stage 0 Hero Header (blooms after launcher slide-down; fades on drag)
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 72.dp, start = 32.dp, end = 32.dp)
                    .graphicsLayer {
                        val rev = computeRevealProgress()
                        val heroAlpha = ((1f - rev * 2.6f) * introUiReveal.value).coerceIn(0f, 1f)
                        alpha = heroAlpha
                        translationY = -rev * 56.dp.toPx() + (1f - introUiReveal.value) * 18.dp.toPx()
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "VINCHORD",
                    fontFamily = SatoshiFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    letterSpacing = 4.5.sp,
                    color = VinChordRed.copy(alpha = 0.92f)
                )
                Text(
                    text = "Pure Analog Soul.",
                    fontFamily = SatoshiFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 36.sp,
                    lineHeight = 42.sp,
                    textAlign = TextAlign.Center,
                    color = VinylIvory
                )
                Text(
                    text = "Bit-perfect lossless audio, tactile vinyl motion, and your library — offline first.",
                    fontFamily = SatoshiFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    textAlign = TextAlign.Center,
                    color = VinylIvory.copy(alpha = 0.62f)
                )
            }

            // 1b. Emerging H-E-L-L-O Greeting — only mounted once the disc has settled at bottom dock,
            // strictly invisible until the user actively drags/flicks upward!
            if (launcherSlideSettled) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .padding(top = contentTopPad, start = 24.dp, end = 24.dp)
                        .graphicsLayer {
                            val rev = computeRevealProgress()
                            // Keep HELLO completely hidden while disc slides mid-screen;
                            // reveal crisply right under the disc only once it nears the top dock (78%..100%).
                            val emerge = if (rev > 0.78f) {
                                ((rev - 0.78f) / 0.22f).coerceIn(0f, 1f)
                            } else 0f
                            alpha = emerge
                            translationY = (1f - emerge) * 18.dp.toPx()
                            val s = 0.96f + 0.04f * emerge
                            scaleX = s
                            scaleY = s
                        }
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        BreathingHelloWordmark(reducedMotion = reducedMotion)
                        Text(
                            text = "Welcome to VinChord. What should we call you?",
                            fontFamily = SatoshiFontFamily,
                            fontSize = 15.sp,
                            color = VinylIvory.copy(alpha = 0.72f)
                        )
                    }
                }
            }
        }

        // 2. Photorealistic Surface-Sliding Floating Vinyl Disc (100% GPU graphicsLayer + Draw-phase Canvas!)
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .size(discDiamDp)
                .graphicsLayer {
                    translationY = computeEffectiveY()
                    val sc = discScale.value
                    scaleX = sc
                    scaleY = sc
                    alpha = discAlpha.value
                }
        ) {
            PhotorealisticFloatingVinyl(
                rotationDegProvider = {
                    discRotation.value +
                        (if (shouldAmbientSpin) ambientDriftState.value else frozenAmbientOffset) +
                        (if (isDraggingState.value) -dragDeltaYState.floatValue * 0.18f else 0f)
                },
                centerLabelColorProvider = { animatedLabelColorState.value },
                liftFractionProvider = { discLift.value },
                isLightSurface = false,
                modifier = Modifier.fillMaxSize()
            )
        }

        // 2b. Tactile 1:1 Square Album Sleeve (rises from bottom on "Let's go" -> disc slides in from TOP -> holds -> morphs or docks!)
        if (stage == InteractiveBootStage.SLEEVE_EXIT) {
            OnboardingExitSleeve(
                artworkUri = activeArtworkUri,
                sheenProgressProvider = { sleeveSheen.value },
                cornerDpProvider = { sleeveCornerDp.value },
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(sleeveSizeDp)
                    .graphicsLayer {
                        translationX = sleeveOffsetX.value
                        translationY = sleeveOffsetY.value
                        val sc = sleeveScale.value
                        scaleX = sc
                        scaleY = sc
                        alpha = sleeveAlpha.value
                    }
            )
        }

        // 3. Crafted Breathing Braun Triple-Chevron Cue (Step 0 — blooms after launcher slide-down, fades on drag)
        if (stage == InteractiveBootStage.BOTTOM_FLICK) {
            BraunBreathingChevronCue(
                phaseProvider = { breathPhaseState.value },
                reducedMotion = reducedMotion,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = (discDiamDp * 0.56f).coerceAtLeast(186.dp))
                    .graphicsLayer {
                        val rev = computeRevealProgress()
                        alpha = ((1f - rev * 2.8f) * introUiReveal.value).coerceIn(0f, 1f)
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        if (launcherSlideSettled || reducedMotion) {
                            flickVelocityY = -920f
                            transitionTo(InteractiveBootStage.HELLO_NAME)
                        }
                    }
            )
        }

        // 4. Bidirectional Onboarding Steps + Persistent Morphing Footer (Back "←" & Next "→" <-> "Let's go →")
        if (stage != InteractiveBootStage.BOTTOM_FLICK && stage != InteractiveBootStage.SLEEVE_EXIT) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(top = contentTopPad, start = 24.dp, end = 24.dp, bottom = 20.dp)
                    .graphicsLayer {
                        val rev = if (stage == InteractiveBootStage.HELLO_NAME && !reducedMotion) {
                            ((computeRevealProgress() - 0.78f) / 0.22f).coerceIn(0f, 1f)
                        } else 1f
                        alpha = rev
                        translationY = (1f - rev) * 18.dp.toPx()
                    }
            ) {
                // Step progress pill indicator (4 steps, animates smoothly forward & back)
                OnboardingStepProgressBar(
                    currentStepIndex = stage.stepIndex.coerceIn(0, 3),
                    totalSteps = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp)
                )

                // Step content with directional horizontal slide + gentle fade
                AnimatedContent(
                    targetState = stage,
                    transitionSpec = {
                        val forward = targetState.stepIndex >= initialState.stepIndex
                        val dir = if (forward) 1 else -1
                        if (reducedMotion) {
                            fadeIn(tween(140)) togetherWith fadeOut(tween(110))
                        } else {
                            (fadeIn(spring(dampingRatio = 0.90f, stiffness = 260f)) +
                                slideInHorizontally(spring(dampingRatio = 0.88f, stiffness = 260f)) { it / 7 * dir }) togetherWith
                                (fadeOut(spring(dampingRatio = 0.92f, stiffness = 360f)) +
                                    slideOutHorizontally(spring(dampingRatio = 0.92f, stiffness = 320f)) { -it / 9 * dir })
                        }
                    },
                    modifier = Modifier.weight(1f),
                    label = "onboardingStepContent"
                ) { currentStage ->
                    when (currentStage) {
                        InteractiveBootStage.HELLO_NAME -> {
                            HelloNameStep(
                                name = nameInput,
                                reducedMotion = reducedMotion,
                                onNameChange = { nameInput = it }
                            )
                        }

                        InteractiveBootStage.PROFILE_ICON -> {
                            ProfileIconStep(
                                selectedAvatarUri = selectedAvatarUri,
                                reducedMotion = reducedMotion,
                                onPickFromGallery = { photoPickerLauncher.launch(arrayOf("image/*")) },
                                onSelectBuiltIn = { opt ->
                                    val uriStr = AvatarCatalog.builtInUri(opt.resName)
                                    selectedAvatarUri = if (AvatarCatalog.matchesOption(selectedAvatarUri, opt)) "" else uriStr
                                }
                            )
                        }

                        InteractiveBootStage.PERMISSIONS_FOLDERS -> {
                            PermissionsAndFoldersStep(
                                hasStoragePermission = hasStoragePermission,
                                notifGranted = notifGranted,
                                nearbyGranted = nearbyGranted,
                                batteryExempt = batteryExempt,
                                safFolderUris = safFolderUris,
                                reducedMotion = reducedMotion,
                                onRequestStorage = onRequestPermission,
                                onRequestNotifications = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        notifGranted = true
                                    }
                                },
                                onRequestNearby = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                        nearbyLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                                    } else {
                                        nearbyGranted = true
                                    }
                                },
                                onRequestBattery = {
                                    runCatching {
                                        batteryLauncher.launch(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                    }.onFailure {
                                        runCatching {
                                            val appDetails = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                                data = Uri.parse("package:${context.packageName}")
                                            }
                                            batteryLauncher.launch(appDetails)
                                        }
                                    }
                                },
                                onAddSafFolder = onAddSafFolder,
                                onRemoveSafFolder = onRemoveSafFolder
                            )
                        }

                        InteractiveBootStage.CLOUD_SETUP -> {
                            CloudSetupStep(
                                providerType = cloudType,
                                serverUrl = cloudUrl,
                                username = cloudUser,
                                password = cloudPass,
                                reducedMotion = reducedMotion,
                                onProviderChange = { cloudType = it },
                                onUrlChange = { cloudUrl = it },
                                onUserChange = { cloudUser = it },
                                onPassChange = { cloudPass = it }
                            )
                        }

                        else -> Unit
                    }
                }

                // Persistent Footer across all 4 steps so Back ("←") stays anchored and the right CTA
                // physically morphs from circular "→" into the wide crimson "Let's go →" pill on Step 4!
                val permissionsReady = hasStoragePermission || safFolderUris.isNotEmpty()
                val isFinalStep = stage == InteractiveBootStage.CLOUD_SETUP
                val ctaIsArrow = when (stage) {
                    InteractiveBootStage.HELLO_NAME -> nameInput.trim().isNotEmpty()
                    InteractiveBootStage.PROFILE_ICON -> selectedAvatarUri.isNotBlank()
                    InteractiveBootStage.PERMISSIONS_FOLDERS -> permissionsReady
                    InteractiveBootStage.CLOUD_SETUP -> true
                    else -> false
                }
                val ctaLocked = stage == InteractiveBootStage.PERMISSIONS_FOLDERS && !permissionsReady
                val footerHint = when (stage) {
                    InteractiveBootStage.HELLO_NAME -> if (nameInput.trim().isNotEmpty()) "Spin forward" else "Optional"
                    InteractiveBootStage.PROFILE_ICON -> if (selectedAvatarUri.isNotBlank()) "Avatar ready" else "Optional"
                    InteractiveBootStage.PERMISSIONS_FOLDERS -> if (permissionsReady) "Library ready" else "Allow storage or folder"
                    InteractiveBootStage.CLOUD_SETUP -> if (cloudUrl.trim().isNotEmpty()) "Connect & spin" else "All set"
                    else -> ""
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Tactile frosted Back button ("←") for going back & forth freely
                    Surface(
                        onClick = { navigateBack() },
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.10f),
                        modifier = Modifier
                            .size(52.dp)
                            .border(1.dp, Color.White.copy(alpha = 0.20f), CircleShape)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Previous step",
                                tint = VinylIvory,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }

                    Text(
                        text = footerHint,
                        fontFamily = SatoshiFontFamily,
                        fontSize = 12.sp,
                        color = VinylIvory.copy(alpha = 0.56f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp)
                    )

                    MorphingActionButton(
                        isArrow = ctaIsArrow,
                        isFinalStep = isFinalStep,
                        lockedUnskippable = ctaLocked,
                        isLoading = isFinalStep && isScanning,
                        onClick = {
                            when (stage) {
                                InteractiveBootStage.HELLO_NAME -> {
                                    val cleanName = nameInput.trim().ifBlank { "Listener" }
                                    onSaveProfile(cleanName, selectedAvatarUri.ifBlank { null })
                                    transitionTo(InteractiveBootStage.PROFILE_ICON)
                                }
                                InteractiveBootStage.PROFILE_ICON -> {
                                    val cleanName = nameInput.trim().ifBlank { "Listener" }
                                    onSaveProfile(cleanName, selectedAvatarUri.ifBlank { null })
                                    transitionTo(InteractiveBootStage.PERMISSIONS_FOLDERS)
                                }
                                InteractiveBootStage.PERMISSIONS_FOLDERS -> {
                                    transitionTo(InteractiveBootStage.CLOUD_SETUP)
                                }
                                InteractiveBootStage.CLOUD_SETUP -> {
                                    val cleanName = nameInput.trim().ifBlank { "Listener" }
                                    onSaveProfile(cleanName, selectedAvatarUri.ifBlank { null })
                                    val trimmedUrl = cloudUrl.trim()
                                    if (trimmedUrl.startsWith("http://") || trimmedUrl.startsWith("https://")) {
                                        onSaveOptionalCloudServer(
                                            CloudServerConfig(
                                                type = cloudType,
                                                name = cloudType.shortBadge,
                                                baseUrl = trimmedUrl,
                                                username = cloudUser.trim(),
                                                password = cloudPass
                                            )
                                        )
                                    }
                                    frozenAmbientOffset = ambientDriftState.value
                                    transitionTo(InteractiveBootStage.SLEEVE_EXIT)
                                }
                                else -> Unit
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun OnboardingStepProgressBar(
    currentStepIndex: Int,
    totalSteps: Int,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0 until totalSteps) {
            val isActive = i == currentStepIndex
            val pillW by animateDpAsState(
                targetValue = if (isActive) 24.dp else 7.dp,
                animationSpec = spring(dampingRatio = 0.80f, stiffness = 300f),
                label = "stepPillWidth_$i"
            )
            val pillColor by animateColorAsState(
                targetValue = when {
                    isActive -> VinylIvory
                    i < currentStepIndex -> VinylIvory.copy(alpha = 0.52f)
                    else -> Color.White.copy(alpha = 0.20f)
                },
                animationSpec = tween(240),
                label = "stepPillColor_$i"
            )
            Box(
                modifier = Modifier
                    .height(6.dp)
                    .width(pillW)
                    .clip(RoundedCornerShape(999.dp))
                    .background(pillColor)
            )
        }
    }
}

/**
 * Tactile 1:1 square album sleeve for the Onboarding Exit Choreography:
 * - Renders actual current track artwork (strict ContentScale.Crop, zero stretching!) when available,
 *   or VinChord's Master Pressing cover artwork when no track is loaded yet.
 * - Includes subtle spine crease, crisp hairline rim, and studio sheen sweep during the center hold.
 */
@Composable
private fun OnboardingExitSleeve(
    artworkUri: String?,
    sheenProgressProvider: () -> Float,
    cornerDpProvider: () -> Float,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .graphicsLayer {
                shape = SLEEVE_CORNER_SHAPES[cornerDpProvider().roundToInt().coerceIn(0, 32)]
                clip = true
                shadowElevation = 18.dp.toPx()
            }
            .background(Color(0xFF1A161E))
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (!artworkUri.isNullOrBlank()) {
                AsyncImage(
                    model = artworkUri,
                    contentDescription = "Album sleeve",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                // Crisp architectural VinChord Matte Collector's LP Jacket (4dp corners, clean paper stock, VinChord typography)
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    // Deep matte obsidian-charcoal archival cardboard gradient
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(Color(0xFF232227), Color(0xFF19181D), Color(0xFF131216)),
                            start = Offset.Zero,
                            end = Offset(w, h)
                        )
                    )
                    // Subtle embossed disc ring impression under matte paper stock
                    drawCircle(
                        color = Color.White.copy(alpha = 0.035f),
                        radius = w * 0.42f,
                        center = Offset(w * 0.52f, h * 0.50f),
                        style = Stroke(width = 1.2.dp.toPx())
                    )
                    // Subtle top thumb-notch shadow cut where the 180g vinyl slides in
                    val notchR = w * 0.09f
                    drawCircle(
                        color = Color(0xFF0B0A0E).copy(alpha = 0.72f),
                        radius = notchR,
                        center = Offset(w * 0.5f, 0f)
                    )
                }
                Text(
                    text = "VinChord",
                    fontFamily = SatoshiFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 18.sp,
                    letterSpacing = (-0.25).sp,
                    color = VinylIvory.copy(alpha = 0.90f),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 18.dp, bottom = 16.dp)
                )
            }

            // Physical paper spine crease, crisp 1px architectural jacket rim & studio sheen sweep
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val spineW = w * 0.068f
                drawRect(
                    brush = Brush.horizontalGradient(
                        0.0f to Color.White.copy(alpha = 0.14f),
                        0.38f to Color.Black.copy(alpha = 0.28f),
                        1.0f to Color.Transparent,
                        startX = 0f,
                        endX = spineW
                    ),
                    size = androidx.compose.ui.geometry.Size(spineW, h)
                )
                // Crisp vertical spine fold highlight
                val foldX = w * 0.055f
                drawLine(
                    color = Color.White.copy(alpha = 0.12f),
                    start = Offset(foldX, 0f),
                    end = Offset(foldX, h),
                    strokeWidth = 0.9.dp.toPx()
                )
                // Crisp outer paper edge border
                drawRect(
                    color = Color.White.copy(alpha = 0.14f),
                    style = Stroke(width = 0.9.dp.toPx())
                )

                val sheen = sheenProgressProvider().coerceIn(0f, 1f)
                if (sheen > 0.01f && sheen < 0.99f) {
                    val sx = lerpFloat(-w * 0.6f, w * 1.35f, sheen)
                    drawRect(
                        brush = Brush.linearGradient(
                            0.0f to Color.Transparent,
                            0.5f to Color.White.copy(alpha = 0.15f),
                            1.0f to Color.Transparent,
                            start = Offset(sx, 0f),
                            end = Offset(sx + w * 0.55f, h * 0.55f)
                        )
                    )
                }
            }
        }
    }
}

/**
 * VinChord Curved-Arc Liner Curtain: radiates the new page color outward along a concentric
 * circular arc hugging the vinyl disc's perimeter, reading progress & origin purely in Draw phase.
 */
@Composable
private fun LinerCurtainSurface(
    previousColor: Color,
    currentColor: Color,
    accentColor: Color,
    progressProvider: () -> Float,
    discOriginYFractionProvider: () -> Float,
    discRadiusPx: Float,
    modifier: Modifier = Modifier
) {
    val reusableArcPath = remember { Path() }
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val p = progressProvider().coerceIn(0f, 1f)
        val originYFrac = discOriginYFractionProvider()

        drawRect(color = previousColor, size = size)

        if (p >= 0.999f) {
            drawRect(color = currentColor, size = size)
            val settledOrigin = Offset(w * 0.5f, h * originYFrac)
            drawCircle(
                brush = Brush.radialGradient(
                    0.0f to accentColor.copy(alpha = 0.14f),
                    1.0f to Color.Transparent,
                    center = settledOrigin,
                    radius = w * 0.85f
                ),
                radius = w * 0.85f,
                center = settledOrigin
            )
            return@Canvas
        }

        if (p > 0.001f) {
            val origin = Offset(w * 0.5f, h * originYFrac)
            val startR = (discRadiusPx * 0.92f).coerceAtLeast(40f)
            val maxR = hypot(w * 0.5f, h) + 64.dp.toPx()
            val currentR = startR + (maxR - startR) * p

            val edgeAlpha = when {
                p < 0.10f -> p / 0.10f
                p > 0.84f -> (1f - p) / 0.16f
                else -> 1f
            }.coerceIn(0f, 1f)

            val shadowBandPx = 38.dp.toPx()
            val outerShadowR = currentR + shadowBandPx
            val stopInner = (currentR / outerShadowR).coerceIn(0.01f, 0.98f)
            drawCircle(
                brush = Brush.radialGradient(
                    0f to Color.Transparent,
                    stopInner to Color.Black.copy(alpha = 0.44f * edgeAlpha),
                    1f to Color.Transparent,
                    center = origin,
                    radius = outerShadowR
                ),
                radius = outerShadowR,
                center = origin
            )

            reusableArcPath.reset()
            reusableArcPath.addOval(
                Rect(
                    left = origin.x - currentR,
                    top = origin.y - currentR,
                    right = origin.x + currentR,
                    bottom = origin.y + currentR
                )
            )
            clipPath(reusableArcPath) {
                drawRect(color = currentColor, size = size)
                val innerBandStop = ((currentR - 54.dp.toPx()) / currentR).coerceIn(0.05f, 0.96f)
                drawCircle(
                    brush = Brush.radialGradient(
                        0f to accentColor.copy(alpha = 0.14f),
                        innerBandStop to accentColor.copy(alpha = 0.06f),
                        1f to accentColor.copy(alpha = 0.28f * edgeAlpha),
                        center = origin,
                        radius = currentR
                    ),
                    radius = currentR,
                    center = origin
                )
            }

            val rimColor = lerp(Color.White, accentColor, 0.45f)
            drawCircle(
                color = rimColor.copy(alpha = 0.56f * edgeAlpha),
                radius = currentR,
                center = origin,
                style = Stroke(width = 1.4.dp.toPx().coerceAtLeast(1.2f))
            )
        }
    }
}

/**
 * Crafted, breathing Braun Triple-Chevron swipe-up guide reading phase exclusively in Draw phase
 * with reusable Path (zero per-frame Path allocations!).
 */
@Composable
private fun BraunBreathingChevronCue(
    phaseProvider: () -> Float,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val reusableChevronPath = remember { Path() }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
    ) {
        Canvas(modifier = Modifier.size(width = 44.dp, height = 52.dp)) {
            val phase = phaseProvider()
            val cx = size.width * 0.5f
            val chevHalfW = 10.dp.toPx()
            val chevH = 6.5.dp.toPx()
            val spacing = 12.dp.toPx()
            val auraStroke = Stroke(width = 5.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            val coreStroke = Stroke(width = 1.9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)

            for (idx in 0 until 3) {
                val offsetPhase = (phase - (2 - idx) * 0.16f + 1f) % 1f
                val wave = if (reducedMotion) 0.65f else sin(offsetPhase * PI.toFloat()).coerceIn(0f, 1f)
                val alpha = 0.16f + wave * 0.82f
                val risePx = if (reducedMotion) 0f else -wave * 3.5.dp.toPx()
                val baseY = 12.dp.toPx() + idx * spacing + risePx

                reusableChevronPath.reset()
                reusableChevronPath.moveTo(cx - chevHalfW, baseY + chevH)
                reusableChevronPath.lineTo(cx, baseY)
                reusableChevronPath.lineTo(cx + chevHalfW, baseY + chevH)

                drawPath(
                    path = reusableChevronPath,
                    color = VinylIvory.copy(alpha = alpha * 0.24f),
                    style = auraStroke
                )
                drawPath(
                    path = reusableChevronPath,
                    color = VinylIvory.copy(alpha = alpha),
                    style = coreStroke
                )
            }
        }

        Text(
            text = "SWIPE UP",
            fontFamily = SatoshiFontFamily,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 2.6.sp,
            color = VinylIvory.copy(alpha = 0.72f)
        )
    }
}

@Composable
private fun StaggeredBlock(
    delayMs: Int,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    var shown by remember { mutableStateOf(reducedMotion) }
    LaunchedEffect(Unit) {
        if (!reducedMotion) {
            delay(delayMs.toLong())
            shown = true
        }
    }
    val alphaState = animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 380, easing = FastOutSlowInEasing),
        label = "staggerAlpha"
    )
    val offsetYState = animateFloatAsState(
        targetValue = if (shown) 0f else 20f,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 240f),
        label = "staggerY"
    )
    Box(
        modifier = modifier.graphicsLayer {
            alpha = alphaState.value
            translationY = offsetYState.value * density
        }
    ) {
        content()
    }
}

private enum class MorphCtaMode {
    SKIP,
    ARROW,
    LETS_GO
}

/**
 * Single Persistent Morphing Action Button across Steps 1–4:
 * - On optional Steps 1–2: morphs smoothly between frosted "Skip" pill (88.dp) and crimson "→" circle (56.dp).
 * - On required Step 3 (Permissions): renders as faded, unskippable "→" until storage/folder is granted.
 * - On final Step 4 (Cloud): smoothly expands from the circular "→" into the vibrant crimson "Let's go →" pill (148.dp),
 *   and cleanly morphs back into "→" if the user navigates back to Step 3!
 */
@Composable
private fun MorphingActionButton(
    isArrow: Boolean,
    isFinalStep: Boolean = false,
    lockedUnskippable: Boolean = false,
    isLoading: Boolean = false,
    onClick: () -> Unit
) {
    val ctaMode = when {
        isFinalStep -> MorphCtaMode.LETS_GO
        isArrow || lockedUnskippable -> MorphCtaMode.ARROW
        else -> MorphCtaMode.SKIP
    }

    val targetWidth by animateDpAsState(
        targetValue = when (ctaMode) {
            MorphCtaMode.LETS_GO -> 148.dp
            MorphCtaMode.ARROW -> 56.dp
            MorphCtaMode.SKIP -> 88.dp
        },
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 260f),
        label = "morphBtnWidth"
    )
    val targetBg by animateColorAsState(
        targetValue = when {
            lockedUnskippable -> VinChordRed.copy(alpha = 0.28f)
            ctaMode == MorphCtaMode.LETS_GO || ctaMode == MorphCtaMode.ARROW -> VinChordRed
            else -> Color.White.copy(alpha = 0.10f)
        },
        animationSpec = tween(300, easing = FastOutSlowInEasing),
        label = "morphBtnBg"
    )
    val targetBorder by animateColorAsState(
        targetValue = when {
            lockedUnskippable -> VinChordRed.copy(alpha = 0.35f)
            ctaMode == MorphCtaMode.SKIP -> Color.White.copy(alpha = 0.24f)
            else -> Color.Transparent
        },
        animationSpec = tween(280),
        label = "morphBtnBorder"
    )
    val btnAlphaState = animateFloatAsState(
        targetValue = if (lockedUnskippable) 0.45f else 1f,
        animationSpec = tween(240),
        label = "morphBtnAlpha"
    )

    Surface(
        onClick = { if (!lockedUnskippable && !isLoading) onClick() },
        enabled = !lockedUnskippable && !isLoading,
        shape = RoundedCornerShape(999.dp),
        color = targetBg,
        shadowElevation = if ((ctaMode == MorphCtaMode.ARROW || ctaMode == MorphCtaMode.LETS_GO) && !lockedUnskippable) 10.dp else 0.dp,
        modifier = Modifier
            .height(54.dp)
            .width(targetWidth)
            .graphicsLayer { alpha = btnAlphaState.value }
            .border(1.dp, targetBorder, RoundedCornerShape(999.dp))
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (isLoading) {
                VinylSpinLoader(size = 24.dp, accentColor = Color.White)
            } else {
                AnimatedContent(
                    targetState = ctaMode,
                    transitionSpec = {
                        (fadeIn(tween(220)) + scaleIn(tween(220), initialScale = 0.82f)) togetherWith
                            (fadeOut(tween(140)) + scaleOut(tween(140), targetScale = 0.82f))
                    },
                    label = "morphBtnContent"
                ) { mode ->
                    when (mode) {
                        MorphCtaMode.LETS_GO -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Text(
                                    text = "Let's go",
                                    fontFamily = SatoshiFontFamily,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = "Finish onboarding",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        MorphCtaMode.ARROW -> {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = "Continue",
                                tint = Color.White,
                                modifier = Modifier.size(23.dp)
                            )
                        }
                        MorphCtaMode.SKIP -> {
                            Text(
                                text = "Skip",
                                fontFamily = SatoshiFontFamily,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = VinylIvory.copy(alpha = 0.90f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BreathingHelloWordmark(
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val letters = remember { listOf("H", "E", "L", "L", "O") }
    val phaseState = if (!reducedMotion) {
        rememberInfiniteTransition(label = "helloBreathingWave").animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "helloWavePhase"
        )
    } else {
        remember { mutableFloatStateOf(0f) }
    }
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        letters.forEachIndexed { idx, ch ->
            Text(
                text = ch,
                fontFamily = SatoshiFontFamily,
                fontSize = 38.sp,
                fontWeight = FontWeight.Black,
                color = Color(0xFFE95663),
                modifier = Modifier.graphicsLayer {
                    val wave = if (reducedMotion) 0.5f else (0.5f + 0.5f * sin(phaseState.value - idx * 0.55f))
                    val letterScale = 0.985f + 0.055f * wave
                    scaleX = letterScale
                    scaleY = letterScale
                    translationY = (2.0f - 4.2f * wave).dp.toPx()
                    alpha = 0.78f + 0.22f * wave
                }
            )
        }
    }
}

@Composable
private fun HelloNameStep(
    name: String,
    reducedMotion: Boolean,
    onNameChange: (String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Top
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            BreathingHelloWordmark(reducedMotion = reducedMotion)
            StaggeredBlock(delayMs = 110, reducedMotion = reducedMotion) {
                Text(
                    text = "Welcome to VinChord. What should we call you?",
                    fontFamily = SatoshiFontFamily,
                    fontSize = 15.sp,
                    color = VinylIvory.copy(alpha = 0.72f)
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            StaggeredBlock(delayMs = 175, reducedMotion = reducedMotion) {
                FluidCursorOutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 28) onNameChange(it) },
                    placeholder = { Text("Enter your name", color = VinylIvory.copy(alpha = 0.42f)) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = VinChordRed,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.18f),
                        focusedTextColor = VinylIvory,
                        unfocusedTextColor = VinylIvory,
                        cursorColor = VinChordRed,
                        focusedContainerColor = Color.White.copy(alpha = 0.08f),
                        unfocusedContainerColor = Color.White.copy(alpha = 0.05f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileIconStep(
    selectedAvatarUri: String,
    reducedMotion: Boolean,
    onPickFromGallery: () -> Unit,
    onSelectBuiltIn: (BuiltInAvatarOption) -> Unit
) {
    val hasChoice = selectedAvatarUri.isNotBlank()
    val isCustomPhoto = hasChoice && !AvatarCatalog.isBuiltIn(selectedAvatarUri)

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Top
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            StaggeredBlock(delayMs = 40, reducedMotion = reducedMotion) {
                Text(
                    text = "Pick your profile icon",
                    fontFamily = SatoshiFontFamily,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = VinylIvory
                )
            }
            StaggeredBlock(delayMs = 100, reducedMotion = reducedMotion) {
                Text(
                    text = "Choose an illustrated VinChord avatar or upload a photo.",
                    fontSize = 14.sp,
                    color = VinylIvory.copy(alpha = 0.70f)
                )
            }

            StaggeredBlock(delayMs = 160, reducedMotion = reducedMotion) {
                Surface(
                    onClick = onPickFromGallery,
                    shape = RoundedCornerShape(16.dp),
                    color = Color.White.copy(alpha = 0.07f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            width = if (isCustomPhoto) 1.8.dp else 1.dp,
                            color = if (isCustomPhoto) VinylIvory else Color.White.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(16.dp)
                        )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.10f))
                        ) {
                            if (isCustomPhoto) {
                                AsyncImage(
                                    model = selectedAvatarUri,
                                    contentDescription = "Selected gallery photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(Icons.Default.AddAPhoto, contentDescription = "Pick photo", tint = VinylIvory, modifier = Modifier.size(22.dp))
                            }
                        }
                        Column {
                            Text("Upload from gallery", color = VinylIvory, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(
                                text = if (isCustomPhoto) "Custom photo selected" else "Use your own portrait",
                                color = VinylIvory.copy(alpha = 0.62f),
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            StaggeredBlock(delayMs = 220, reducedMotion = reducedMotion) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AvatarCatalog.options.chunked(4).forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            rowItems.forEach { option ->
                                val isSelected = AvatarCatalog.matchesOption(selectedAvatarUri, option)
                                Surface(
                                    onClick = { onSelectBuiltIn(option) },
                                    shape = CircleShape,
                                    color = Color.Transparent,
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1f)
                                        .border(
                                            width = if (isSelected) 3.dp else 1.dp,
                                            color = if (isSelected) VinylIvory else Color.White.copy(alpha = 0.16f),
                                            shape = CircleShape
                                        )
                                ) {
                                    Image(
                                        painter = painterResource(id = option.resId),
                                        contentDescription = option.label,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(CircleShape)
                                    )
                                }
                            }
                            repeat(4 - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

    }
}

@Composable
private fun PermissionsAndFoldersStep(
    hasStoragePermission: Boolean,
    notifGranted: Boolean,
    nearbyGranted: Boolean,
    batteryExempt: Boolean,
    safFolderUris: Set<String>,
    reducedMotion: Boolean,
    onRequestStorage: () -> Unit,
    onRequestNotifications: () -> Unit,
    onRequestNearby: () -> Unit,
    onRequestBattery: () -> Unit,
    onAddSafFolder: () -> Unit,
    onRemoveSafFolder: (String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Top
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StaggeredBlock(delayMs = 40, reducedMotion = reducedMotion) {
                Text(
                    text = "Permissions & Folders",
                    fontFamily = SatoshiFontFamily,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold,
                    color = VinylIvory
                )
            }
            StaggeredBlock(delayMs = 95, reducedMotion = reducedMotion) {
                Text(
                    text = "Required to scan local lossless files and keep playback uninterrupted.",
                    fontSize = 13.sp,
                    color = VinylIvory.copy(alpha = 0.70f)
                )
            }

            StaggeredBlock(delayMs = 145, reducedMotion = reducedMotion) {
                PermissionActionRow(
                    title = "Music & Storage",
                    subtitle = "Scan local FLAC, ALAC & DSD files",
                    granted = hasStoragePermission,
                    badgeOff = "Allow",
                    badgeOn = "Allowed",
                    icon = Icons.Default.FolderOpen,
                    onClick = onRequestStorage
                )
            }
            StaggeredBlock(delayMs = 195, reducedMotion = reducedMotion) {
                PermissionActionRow(
                    title = "Notifications",
                    subtitle = "Lockscreen & media session controls",
                    granted = notifGranted,
                    badgeOff = "Allow",
                    badgeOn = "Allowed",
                    icon = Icons.Default.Notifications,
                    onClick = onRequestNotifications
                )
            }
            StaggeredBlock(delayMs = 220, reducedMotion = reducedMotion) {
                PermissionActionRow(
                    title = "Nearby Devices",
                    subtitle = "Live Bluetooth codec & DAC output info",
                    granted = nearbyGranted,
                    badgeOff = "Allow",
                    badgeOn = "Allowed",
                    icon = Icons.Default.Bluetooth,
                    onClick = onRequestNearby
                )
            }
            StaggeredBlock(delayMs = 245, reducedMotion = reducedMotion) {
                PermissionActionRow(
                    title = "Unrestricted Battery",
                    subtitle = "Zero background audio drops",
                    granted = batteryExempt,
                    badgeOff = "Allow",
                    badgeOn = "Exempt",
                    icon = Icons.Default.BatteryChargingFull,
                    onClick = onRequestBattery
                )
            }
            StaggeredBlock(delayMs = 295, reducedMotion = reducedMotion) {
                PermissionActionRow(
                    title = "Local Music Folder",
                    subtitle = if (safFolderUris.isEmpty()) "Pick a folder to scan" else "${safFolderUris.size} folder(s) selected",
                    granted = safFolderUris.isNotEmpty(),
                    badgeOff = "Pick",
                    badgeOn = "Add",
                    icon = Icons.Default.CreateNewFolder,
                    onClick = onAddSafFolder
                )
            }

            safFolderUris.take(3).forEach { uriStr ->
                val shortName = Uri.parse(uriStr).lastPathSegment?.substringAfterLast(':') ?: uriStr
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.06f))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = shortName,
                        color = VinylIvory.copy(alpha = 0.86f),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { onRemoveSafFolder(uriStr) }, modifier = Modifier.size(24.dp).vinylBouncyTouch(pressedScale = 0.88f)) {
                        Icon(Icons.Default.Close, contentDescription = "Remove folder", tint = VinylIvory.copy(alpha = 0.65f), modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

    }
}

@Composable
private fun PermissionActionRow(
    title: String,
    subtitle: String,
    granted: Boolean,
    badgeOff: String,
    badgeOn: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (granted) Color(0xFF3F7866).copy(alpha = 0.28f) else Color.White.copy(alpha = 0.06f),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = if (granted) Color(0xFF52A68A).copy(alpha = 0.55f) else Color.White.copy(alpha = 0.09f),
                shape = RoundedCornerShape(14.dp)
            )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(icon, contentDescription = null, tint = VinylIvory.copy(alpha = 0.85f), modifier = Modifier.size(20.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = VinylIvory, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(subtitle, color = VinylIvory.copy(alpha = 0.64f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = if (granted) Color(0xFF478A75) else Color.White.copy(alpha = 0.12f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    if (granted) {
                        Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
                    }
                    Text(
                        text = if (granted) badgeOn else badgeOff,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CloudSetupStep(
    providerType: CloudProviderType,
    serverUrl: String,
    username: String,
    password: String,
    reducedMotion: Boolean,
    onProviderChange: (CloudProviderType) -> Unit,
    onUrlChange: (String) -> Unit,
    onUserChange: (String) -> Unit,
    onPassChange: (String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Top
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StaggeredBlock(delayMs = 40, reducedMotion = reducedMotion) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Cloud, contentDescription = null, tint = Color(0xFFA987C7), modifier = Modifier.size(22.dp))
                    Text(
                        text = "Cloud Library",
                        fontFamily = SatoshiFontFamily,
                        fontSize = 23.sp,
                        fontWeight = FontWeight.Bold,
                        color = VinylIvory
                    )
                }
            }
            StaggeredBlock(delayMs = 95, reducedMotion = reducedMotion) {
                Text(
                    text = "Optionally connect Jellyfin, Navidrome, or WebDAV — or skip for local-only.",
                    fontSize = 13.sp,
                    color = VinylIvory.copy(alpha = 0.70f)
                )
            }

            StaggeredBlock(delayMs = 150, reducedMotion = reducedMotion) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CloudProviderType.entries.forEach { type ->
                        FilterChip(
                            selected = providerType == type,
                            onClick = { onProviderChange(type) },
                            label = { Text(type.shortBadge, fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Color(0xFF8663A6).copy(alpha = 0.36f),
                                selectedLabelColor = VinylIvory,
                                labelColor = VinylIvory.copy(alpha = 0.72f)
                            )
                        )
                    }
                }
            }

            StaggeredBlock(delayMs = 205, reducedMotion = reducedMotion) {
                FluidCursorOutlinedTextField(
                    value = serverUrl,
                    onValueChange = onUrlChange,
                    placeholder = { Text(providerType.urlHint, color = VinylIvory.copy(alpha = 0.40f), fontSize = 12.sp) },
                    label = { Text("Server URL", color = VinylIvory.copy(alpha = 0.65f)) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFFA987C7),
                        unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
                        focusedTextColor = VinylIvory,
                        unfocusedTextColor = VinylIvory
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            StaggeredBlock(delayMs = 260, reducedMotion = reducedMotion) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FluidCursorOutlinedTextField(
                        value = username,
                        onValueChange = onUserChange,
                        label = { Text("Username", color = VinylIvory.copy(alpha = 0.65f)) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color(0xFFA987C7),
                            unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
                            focusedTextColor = VinylIvory,
                            unfocusedTextColor = VinylIvory
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    FluidCursorOutlinedTextField(
                        value = password,
                        onValueChange = onPassChange,
                        label = { Text("Password", color = VinylIvory.copy(alpha = 0.65f)) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color(0xFFA987C7),
                            unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
                            focusedTextColor = VinylIvory,
                            unfocusedTextColor = VinylIvory
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

    }
}

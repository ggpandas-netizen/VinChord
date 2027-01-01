package com.vinchord.player.ui.settings
import com.vinchord.player.ui.components.FrostedAlertDialog
import androidx.compose.ui.draw.clip
import com.vinchord.player.ui.components.VinylBackButton
import java.net.URL
import java.net.HttpURLConnection
import java.io.File
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.HazeState
import com.vinchord.player.ui.theme.vinylBouncyTouch
import com.vinchord.player.ui.components.LocalQuietGlassHazeState
import com.vinchord.player.ui.components.LocalLiquidGlassBackdrop
import com.vinchord.player.ui.components.LocalGlassSurfaceStyle
import com.vinchord.player.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.vinchord.player.ui.components.backdrop.backdrops.layerBackdrop
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.Image
import android.os.Build
import android.graphics.BitmapFactory
import com.vinchord.player.ui.components.ToggleSquashSwitch

import com.vinchord.player.scrobble.ScrobbleConfig

import com.vinchord.player.VinChordApplication
import com.vinchord.player.audio.eq.EqImportOutcome
import com.vinchord.player.audio.eq.EqPresetCodec
import com.vinchord.player.data.local.PlaylistEntity
import com.vinchord.player.data.local.TrackEntity
import com.vinchord.player.data.local.PlaylistTrackCrossRef
import com.vinchord.player.library.BackupPlaylistRecord
import com.vinchord.player.library.BackupTrackStatsRecord
import com.vinchord.player.library.PlaylistPortabilityCodec
import com.vinchord.player.library.VinChordBackupCodec
import com.vinchord.player.library.VinChordBackupPayload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.rememberCoroutineScope

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FontDownload
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.SystemUpdate
import com.vinchord.player.update.UpdateCheckResult
import com.vinchord.player.update.UpdateManager
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import com.vinchord.player.ui.components.FluidCursorOutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vinchord.player.BuildConfig
import com.vinchord.player.audio.VinChordLogger
import com.vinchord.player.diagnostics.OfflineCrashRecorder
import com.vinchord.player.audio.blend.BlendSettings
import com.vinchord.player.audio.driver.AudioDriverProfile
import com.vinchord.player.audio.driver.AudioOutputDriver
import com.vinchord.player.data.local.HoldSkipAction
import com.vinchord.player.data.local.HeroCarouselMode
import com.vinchord.player.data.local.HeroCarouselStyle
import com.vinchord.player.data.local.HomeCategory
import com.vinchord.player.data.local.NavTabType
import com.vinchord.player.data.local.PauseBehavior
import com.vinchord.player.data.local.DiscMaterial
import com.vinchord.player.data.local.PlayerStageTheme
import com.vinchord.player.data.local.StartupScreen
import com.vinchord.player.data.local.GlassSurfaceStyle
import com.vinchord.player.data.local.ThemeMode
import com.vinchord.player.data.local.LyricsAlignment
import com.vinchord.player.data.local.LyricsAnimationStyle
import com.vinchord.player.data.local.LyricsDisplayMode
import com.vinchord.player.data.local.LyricsBackgroundStyle
import com.vinchord.player.data.local.LyricsColorMode
import com.vinchord.player.data.local.LyricsColorPalette
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp
import com.vinchord.player.data.local.VinylFontOption
import com.vinchord.player.data.local.VinChordSettings
import com.vinchord.player.lyrics.AiTranslationConfig
import com.vinchord.player.lyrics.LyricsProviderSettings
import com.vinchord.player.audio.spatial.SpatialCapabilityProbe
import com.vinchord.player.playback.AudioOutputMode
import com.vinchord.player.playback.AudioOutputStatus
import com.vinchord.player.playback.SignalPathAssistantCard
import com.vinchord.player.playback.AudioRouteKind
import com.vinchord.player.playback.BitPerfectStatus
import com.vinchord.player.playback.ReplayGainMode
import com.vinchord.player.playback.ResamplingPolicy
import com.vinchord.player.ui.components.LinerCurtainHost
import com.vinchord.player.ui.components.MinimalDotScrollbar
import com.vinchord.player.ui.components.VinylPageHeaderSpec
import com.vinchord.player.ui.components.VinylUnifiedPageHeader
import com.vinchord.player.ui.theme.LocalVinylFontRoles
import com.vinchord.player.ui.components.VinylColumnDragHandle
import com.vinchord.player.ui.components.VinChordSlider
import com.vinchord.player.ui.components.rememberVinylColumnReorderState
import com.vinchord.player.ui.components.vinylColumnReorderableRow
import com.vinchord.player.ui.theme.LocalVinylAdaptiveLayout
import com.vinchord.player.ui.eq.EqStudioDialog
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import com.vinchord.player.ui.theme.vinylSpringCardPress
import com.vinchord.player.ui.theme.LocalVinylRailStartInset
import com.vinchord.player.ui.theme.isIgnoringBatteryOptimizations
import com.vinchord.player.ui.theme.oemBatteryGuidanceText
import com.vinchord.player.ui.theme.oemManufacturerLabel
import com.vinchord.player.ui.theme.openOemBackgroundBatterySettings
import com.vinchord.player.ui.theme.requestIgnoreBatteryOptimizations
import com.vinchord.player.ui.theme.toFontFamily
import com.vinchord.player.ui.theme.vinylSwitchColors
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.PaddingValues

data class AudioSettingsCallbacks(
    val onPerRouteProfilesChanged: (Boolean) -> Unit = {},
    val onRouteOutputModeChanged: (AudioRouteKind, AudioOutputMode?) -> Unit = { _, _ -> },
    val onReplayGainModeChanged: (ReplayGainMode) -> Unit = {},
    val onReplayGainPreampChanged: (Float) -> Unit = {},
    val onReplayGainFallbackChanged: (Float) -> Unit = {},
    val onDspPreampChanged: (Float) -> Unit = {},
    val onLimiterEnabledChanged: (Boolean) -> Unit = {},
    val onBalanceChanged: (Float) -> Unit = {},
    val onMonoDownmixChanged: (Boolean) -> Unit = {},
    val onSwapChannelsChanged: (Boolean) -> Unit = {},
    val onCrossfeedEnabledChanged: (Boolean) -> Unit = {},
    val onCrossfeedStrengthChanged: (Float) -> Unit = {},
    val onFadePlayPauseMsChanged: (Int) -> Unit = {},
    val onDuckShortFocusChanged: (Boolean) -> Unit = {},
    val onRestoreSoundShapingDefaults: () -> Unit = {},
    val onRestoreLoudnessDefaults: () -> Unit = {},
    val onRestoreInterruptionDefaults: () -> Unit = {},
    val onRestoreFidelityDefaults: () -> Unit = {},
    val onRequestUsbPermission: () -> Unit = {},
    val onGlobalPipeline64BitChanged: (Boolean) -> Unit = {},
    val onGlobalFollowTrackRateChanged: (Boolean) -> Unit = {},
    val onGlobalStrictBitPerfectChanged: (Boolean) -> Unit = {},
    val onSpatialAudioEnabledChanged: (Boolean) -> Unit = {},
    val onRestoreBitPerfectDefaults: () -> Unit = {},
    val onRouteDriverChanged: (AudioRouteKind, AudioOutputDriver) -> Unit = { _, _ -> },
    val onSaveDriverProfile: (AudioDriverProfile) -> Unit = {},
    val onRestoreDriverDefaults: (AudioOutputDriver) -> Unit = {},
    val onHoldSkipActionChanged: (HoldSkipAction) -> Unit = {},
    val onBlendSettingsChanged: (BlendSettings) -> Unit = {}
)

/**
 * Settings V3 Navigation Hierarchy:
 * 7 Primary Categories -> 30 Focused Pages -> Every setting has one canonical home,
 * preserving all existing DataStore keys & audio engine bindings.
 */
private enum class SettingsPage(
    val title: String,
    val parent: SettingsPage?,
    val isHubLayout: Boolean = false
) {
    HUB("Settings", null, isHubLayout = true),

    // Category 1 — Audio & Sound
    CAT_AUDIO("Audio & Sound", HUB, isHubLayout = true),
    AUDIO_QUALITY("Quality & Output Mode", CAT_AUDIO),
    AUDIO_ROUTES("Output Routes & Drivers", CAT_AUDIO),
    AUDIO_ROUTE_DETAIL("Route", AUDIO_ROUTES),
    AUDIO_DSP("Equalizer & Sound Shaping", CAT_AUDIO),
    AUDIO_LOUDNESS("Loudness Normalization", CAT_AUDIO),
    AUDIO_SIGNAL_PATH("Signal Path & Status", CAT_AUDIO),

    // Category 2 — Playback & Controls
    CAT_PLAYBACK("Playback & Controls", HUB, isHubLayout = true),
    PLAYBACK_TRANSITIONS("Transitions & AutoMix", CAT_PLAYBACK),
    PLAYBACK_CONTROLS("Gestures, Buttons & Haptics", CAT_PLAYBACK),
    PLAYBACK_FOCUS("Interruptions & Focus", CAT_PLAYBACK),
    PLAYBACK_SLEEP_TIMER("Sleep Timer", CAT_PLAYBACK),
    PLAYBACK_QUEUES("Saved Queues", CAT_PLAYBACK),

    // Category 3 — Appearance & Experience
    CAT_APPEARANCE("Appearance & Experience", HUB, isHubLayout = true),
    APPEARANCE_THEME("Theme & Display", CAT_APPEARANCE),
    APPEARANCE_TYPOGRAPHY("Typography", CAT_APPEARANCE),
    APPEARANCE_MOTION("Motion & Player Visuals", CAT_APPEARANCE),
    APPEARANCE_HOME("Home Screen", CAT_APPEARANCE),
    APPEARANCE_NAV_STARTUP("Navigation & Startup", CAT_APPEARANCE),

    // Category 4 — Music Library
    CAT_LIBRARY("Music Library", HUB, isHubLayout = true),
    LIBRARY_LOCAL("Local Folders & Scanning", CAT_LIBRARY),
    LIBRARY_CLOUD("Cloud & Remote Servers", CAT_LIBRARY),
    LIBRARY_METADATA("Metadata & Identification", CAT_LIBRARY),

    // Category 5 — Lyrics & Translation
    CAT_LYRICS("Lyrics & Translation", HUB, isHubLayout = true),
    LYRICS_CUSTOMIZATION("Lyrics Customization", CAT_LYRICS),
    LYRICS_SOURCES("Lyrics Sources", CAT_LYRICS),
    LYRICS_TRANSLATION("Translation & Romanization", CAT_LYRICS),
    LYRICS_LANGUAGE_PACKS("Offline Language Packs", LYRICS_TRANSLATION),

    // Category 6 — Accounts & Data
    CAT_DATA("Accounts & Data", HUB, isHubLayout = true),
    DATA_SCROBBLING("Scrobbling", CAT_DATA),
    DATA_BACKUP("Backup & Restore", CAT_DATA),
    DATA_CACHE("Cache & Storage", CAT_DATA),
    DATA_PERMISSIONS("Permissions & Background Access", CAT_DATA),

    // Category 7 — App Updates & About App (promoted directly to Settings Main Menu)
    CAT_ABOUT("About App", HUB, isHubLayout = true),
    ABOUT_UPDATES("App Updates", HUB),
    ABOUT_APP("About App", HUB),
    ABOUT_LEGAL("Credits, Legal & Privacy", ABOUT_APP),
    ABOUT_LOGS("Diagnostics & Logs", ABOUT_APP),
    ABOUT_SUPPORT("Help & Feedback", ABOUT_APP),
    ABOUT_ONBOARDING("Intro & Onboarding", ABOUT_APP),
    ABOUT_DEV_TOOLS("Developer Tools", ABOUT_APP);

    fun depth(): Int = if (parent == null) 0 else 1 + parent.depth()
}
private data class SettingsNavItem(
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
    val onClick: () -> Unit
)

private data class SettingsSearchEntry(
    val title: String,
    val parentCategory: String,
    val subtitle: String,
    val keywords: String,
    val icon: ImageVector,
    val page: SettingsPage
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: VinChordSettings,
    onBack: () -> Unit,
    onThemeModeChanged: (ThemeMode) -> Unit,
    onGlassSurfaceStyleChanged: (GlassSurfaceStyle) -> Unit = {},
    onHighRefreshRateChanged: (Boolean) -> Unit,
    onHomeCategoriesChanged: (List<HomeCategory>) -> Unit,
    onNavBarTabsChanged: (List<NavTabType>) -> Unit,
    onAutoHideNavBarChanged: (Boolean) -> Unit,
    onStartupScreenChanged: (StartupScreen) -> Unit,
    onTitleFontChanged: (VinylFontOption) -> Unit = {},
    onSubtitleFontChanged: (VinylFontOption) -> Unit = {},
    onSongTitleFontChanged: (VinylFontOption) -> Unit = {},
    onUiTextFontChanged: (VinylFontOption) -> Unit = {},
    onLyricsFontChanged: (VinylFontOption) -> Unit = {},
    onAllFontsChanged: (VinylFontOption) -> Unit = {},
    isEmbeddedTab: Boolean = false,
    onOpenProfile: () -> Unit = {},
    onPauseBehaviorChanged: (PauseBehavior) -> Unit,
    onPlayerStageThemeChanged: (PlayerStageTheme) -> Unit = {},
    onDiscMaterialChanged: (DiscMaterial) -> Unit = {},
    onManualScrubChanged: (Boolean) -> Unit,
    onReducedMotionChanged: (Boolean) -> Unit,
    onParallaxDepthChanged: (Boolean) -> Unit = {},
    playlists: List<PlaylistEntity> = emptyList(),
    onHeroCarouselModeChanged: (HeroCarouselMode) -> Unit = {},
    onHeroCarouselStyleChanged: (HeroCarouselStyle) -> Unit = {},
    onHeroCarouselAutoSlideChanged: (Boolean) -> Unit = {},
    onHeroPinnedPlaylistChanged: (Long) -> Unit = {},
    onShowListeningJourneyBannersChanged: (Boolean) -> Unit = {},
    onPreferredTranslationLanguageChanged: (String) -> Unit = {},
    onAutoTranslateLyricsChanged: (Boolean) -> Unit = {},
    onAutoRomanizeLyricsChanged: (Boolean) -> Unit = {},
    onLyricsDisplayModeChanged: (LyricsDisplayMode) -> Unit = {},
    onLyricsAnimationStyleChanged: (LyricsAnimationStyle) -> Unit = {},
    onLyricsColorModeChanged: (LyricsColorMode) -> Unit = {},
    onLyricsColorPaletteChanged: (LyricsColorPalette) -> Unit = {},
    onLyricsAlignmentChanged: (LyricsAlignment) -> Unit = {},
    onLyricsBackgroundStyleChanged: (LyricsBackgroundStyle) -> Unit = {},
    onLyricsBlurInactiveChanged: (Boolean) -> Unit = {},
    onSaveAiTranslationConfig: (AiTranslationConfig) -> Unit = {},
    allTracks: List<TrackEntity> = emptyList(),
    onHapticsEnabledChanged: (Boolean) -> Unit = {},
    onAnimationIntensityChanged: (Float) -> Unit,
    onGaplessChanged: (Boolean) -> Unit,
    onSkipShortTracksChanged: (Boolean) -> Unit,
    onOnlineLyricsChanged: (Boolean) -> Unit,
    onLyricsProvidersChanged: (List<String>, Set<String>) -> Unit = { _, _ -> },
    onOnlineMetadataChanged: (Boolean) -> Unit,
    onFingerprintConsentChanged: (Boolean) -> Unit,
    onAcoustIdKeySaved: (String) -> Unit,
    onAddSafFolder: () -> Unit,
    onRemoveSafFolder: (String) -> Unit,
    onScanSelectedFolders: () -> Unit,
    onScanWholeStorage: () -> Unit,
    onClearLyricsCache: () -> Unit,
    audioOutputStatus: AudioOutputStatus = AudioOutputStatus(),
    onAudioOutputModeChanged: (AudioOutputMode) -> Unit = {},
    onResamplingPolicyChanged: (ResamplingPolicy) -> Unit = {},
    onPreviewFirstBootSplash: () -> Unit = {},
    onReplayOnboarding: () -> Unit,
    audioCallbacks: AudioSettingsCallbacks = AudioSettingsCallbacks(),
    cloudMusicManager: com.vinchord.player.cloud.CloudMusicManager? = null,
    onSaveCloudServers: (List<com.vinchord.player.cloud.CloudServerConfig>) -> Unit = {},
    onChangeCloudCellularQuality: (com.vinchord.player.cloud.CloudCellularQuality) -> Unit = {},
    updateManager: UpdateManager? = null
) {
    var currentPage by remember { mutableStateOf(SettingsPage.HUB) }
    var searchExpanded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var acoustKeyDraft by remember(settings.acoustIdApiKey) { mutableStateOf(settings.acoustIdApiKey) }
    val clipboard = LocalClipboardManager.current
    var diagCopied by remember { mutableStateOf(false) }
    val settingsContext = LocalContext.current
    var pendingBitPerfectAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var showBatteryOptDialog by remember { mutableStateOf(false) }
    var selectedDriverRoute by remember { mutableStateOf(AudioRouteKind.USB_DAC) }
    var showEqStudioFromSettings by remember { mutableStateOf(false) }

    BackHandler(enabled = searchExpanded || currentPage != SettingsPage.HUB) {
        if (searchExpanded && currentPage == SettingsPage.HUB) {
            searchExpanded = false
            searchQuery = ""
        } else {
            currentPage = currentPage.parent ?: SettingsPage.HUB
        }
    }


    val searchIndex = remember {
        listOf(
            // 7 Primary Categories
            SettingsSearchEntry("Audio & Sound", "Settings", "Quality, output routes, equalizer, loudness & signal path", "audio sound dac hires dsp eq quality spatial bit-perfect", Icons.Default.GraphicEq, SettingsPage.CAT_AUDIO),
            SettingsSearchEntry("Playback & Controls", "Settings", "Transitions, AutoMix, gestures, focus, sleep timer & queues", "playback controls gapless automix crossfade focus timer haptics queue", Icons.Default.PlayCircle, SettingsPage.CAT_PLAYBACK),
            SettingsSearchEntry("Appearance & Experience", "Settings", "Theme, typography, motion, home screen & navigation", "appearance theme display fonts motion parallax home navbar startup", Icons.Default.Palette, SettingsPage.CAT_APPEARANCE),
            SettingsSearchEntry("Music Library", "Settings", "Local folders, scanning, cloud servers & metadata", "library folders scan storage filter saf cloud navidrome jellyfin webdav metadata fingerprint", Icons.Default.LibraryMusic, SettingsPage.CAT_LIBRARY),
            SettingsSearchEntry("Lyrics & Translation", "Settings", "Lyrics providers, translation, romanization & offline packs", "lyrics lrclib lrc.red translate romanize language offline mlkit ai", Icons.Default.Lyrics, SettingsPage.CAT_LYRICS),
            SettingsSearchEntry("Accounts & Data", "Settings", "Scrobbling, backup, cache clearing & system permissions", "accounts data scrobble lastfm listenbrainz backup restore m3u cache permissions battery usb", Icons.Default.Security, SettingsPage.CAT_DATA),
            SettingsSearchEntry("About App", "Settings", "Version, developer GitHub, credits, diagnostics & developer tools", "about app version logs diagnostics github credits ggpandas onboarding splash developer", Icons.Default.Info, SettingsPage.ABOUT_APP),

            // 1 — Audio & Sound
            SettingsSearchEntry("Quality & Output Mode", "Audio & Sound", "Output mode, resampling, 64-bit pipeline, Strict Bit-Perfect & Spatial Audio", "bit perfect bit-perfect hires hi-res 64-bit sample rate follow track quality lossless resampling per route spatial immersive multichannel surround", Icons.Default.HighQuality, SettingsPage.AUDIO_QUALITY),
            SettingsSearchEntry("Output Routes & Drivers", "Audio & Sound", "USB DAC, Wired, Bluetooth & Speaker drivers, dither, DSD & hearing safety", "output route driver aaudio audiotrack opensl usb exclusive dac wired headphones bluetooth speaker avrcp dither dsd hearing safety volume cap", Icons.Default.Speaker, SettingsPage.AUDIO_ROUTES),
            SettingsSearchEntry("Equalizer & Sound Shaping", "Audio & Sound", "EQ Studio, preamp, soft-knee limiter, L/R balance, mono & channel swap", "equalizer eq 31-band parametric dsp preamp limiter balance mono channel swap clipping bypassed", Icons.Default.Equalizer, SettingsPage.AUDIO_DSP),
            SettingsSearchEntry("Loudness Normalization", "Audio & Sound", "ReplayGain track/album gain, preamp & untagged fallback gain", "replaygain loudness normalization track gain album gain fallback bypassed", Icons.Default.VolumeUp, SettingsPage.AUDIO_LOUDNESS),
            SettingsSearchEntry("Signal Path & Status", "Audio & Sound", "Live signal path, route, sample rate, bit depth & underrun telemetry", "signal path status diagnostics route sample rate bit depth underrun telemetry verification", Icons.Default.Memory, SettingsPage.AUDIO_SIGNAL_PATH),

            // 2 — Playback & Controls
            SettingsSearchEntry("Transitions & AutoMix", "Playback & Controls", "Gapless playback, crossfade, BeatWeave AutoMix, curves & bass swap", "gapless crossfade automix dj blend mixing bpm beat bass swap tempo glide fade curve neural", Icons.Default.GraphicEq, SettingsPage.PLAYBACK_TRANSITIONS),
            SettingsSearchEntry("Gestures, Buttons & Haptics", "Playback & Controls", "Manual vinyl scrubbing, hold Next/Previous action & haptic feedback", "manual scrub scrubbing vinyl gesture hold next previous skip button haptic vibration", Icons.Default.TouchApp, SettingsPage.PLAYBACK_CONTROLS),
            SettingsSearchEntry("Interruptions & Focus", "Playback & Controls", "Audio focus ducking, smooth play/pause fade & disconnect handling", "audio focus ducking notification interruption play pause fade", Icons.Default.NotificationsOff, SettingsPage.PLAYBACK_FOCUS),
            SettingsSearchEntry("Sleep Timer", "Playback & Controls", "Gentle fade-out toggle and 5–120 s fade duration", "sleep timer fade countdown stop", Icons.Default.Timer, SettingsPage.PLAYBACK_SLEEP_TIMER),
            SettingsSearchEntry("Saved Queues", "Playback & Controls", "Save, load and switch up to 6 playback queues", "queue queues multi queue saved resume switch", Icons.Default.PlayCircle, SettingsPage.PLAYBACK_QUEUES),

            // 3 — Appearance & Experience
            SettingsSearchEntry("Theme & Display", "Appearance & Experience", "Ivory White, Pure Dark, AMOLED Black, System & high refresh rate", "theme light dark amoled display refresh rate 120hz 144hz 90hz", Icons.Default.Palette, SettingsPage.APPEARANCE_THEME),
            SettingsSearchEntry("Typography", "Appearance & Experience", "Satoshi & multi-font roles for titles, songs, UI and lyrics", "typography font fonts satoshi lora poppins serif song title subtitle ui lyrics", Icons.Default.FontDownload, SettingsPage.APPEARANCE_TYPOGRAPHY),
            SettingsSearchEntry("Motion & Player Visuals", "Appearance & Experience", "Reduced motion, animation intensity, 3D depth parallax & pause sleeve", "reduced motion animation intensity 3d parallax pause sleeve insert exposed vinyl visuals", Icons.Default.Vibration, SettingsPage.APPEARANCE_MOTION),
            SettingsSearchEntry("Home Screen", "Appearance & Experience", "Hero carousel look, source, auto-slide & home shelves", "home screen hero carousel look style backdrop blurred album art ambient wash floating card spotlight minimal auto slide pinned playlist categories shelves customize reorder banners", Icons.Default.Home, SettingsPage.APPEARANCE_HOME),
            SettingsSearchEntry("Navigation & Startup", "Appearance & Experience", "Auto-hide nav bar, bottom tabs reorder & default startup screen", "navigation navbar bottom tabs auto hide reorder startup launch screen", Icons.Default.ViewCarousel, SettingsPage.APPEARANCE_NAV_STARTUP),

            // 4 — Music Library
            SettingsSearchEntry("Local Folders & Scanning", "Music Library", "SAF folders, scan selected or whole storage & skip short tracks", "music sources saf folders add remove scan rescan whole storage filter skip short tracks 60 seconds ringtone", Icons.Default.Folder, SettingsPage.LIBRARY_LOCAL),
            SettingsSearchEntry("Cloud & Remote Servers", "Music Library", "OpenSubsonic, Navidrome, Jellyfin, WebDAV & mobile streaming quality", "cloud server navidrome subsonic opensubsonic jellyfin webdav nextcloud nas stream flac mobile data quality plex", Icons.Default.CloudQueue, SettingsPage.LIBRARY_CLOUD),
            SettingsSearchEntry("Metadata & Identification", "Music Library", "Online metadata/artwork lookup, audio fingerprint consent & AcoustID key", "metadata artwork cover itunes deezer musicbrainz lookup fingerprint acoustid recognition consent identify", Icons.Default.Fingerprint, SettingsPage.LIBRARY_METADATA),

            // 5 — Lyrics & Translation
            SettingsSearchEntry("Lyrics Customization", "Lyrics & Translation", "Animation style, colored lyrics, live sweep, alignment & background blur", "lyrics animation apple sing waterfall aurora sweep kinetic pop typewriter color alignment left center right background blur simple", Icons.Default.Lyrics, SettingsPage.LYRICS_CUSTOMIZATION),
            SettingsSearchEntry("Lyrics Sources", "Lyrics & Translation", "Online synced lyrics & provider priority (lrc.red, Better Lyrics, LRCLIB, AMLL)", "lyrics provider lrclib lrc.red better lyrics amll ttml synced online priority", Icons.Default.Lyrics, SettingsPage.LYRICS_SOURCES),
            SettingsSearchEntry("Translation & Romanization", "Lyrics & Translation", "Preferred language, auto-translate, auto-romanize & AI BYOK providers", "translate translation romanize language bilingual mlkit ai gemini groq openrouter claude ollama", Icons.Default.Translate, SettingsPage.LYRICS_TRANSLATION),
            SettingsSearchEntry("Offline Language Packs", "Lyrics & Translation", "Download or remove ~30 MB offline ML Kit translation packs", "offline language packs download remove mlkit storage", Icons.Default.Translate, SettingsPage.LYRICS_LANGUAGE_PACKS),

            // 6 — Accounts & Data
            SettingsSearchEntry("Scrobbling", "Accounts & Data", "ListenBrainz & Last.fm scrobbling with offline sync queue", "scrobble scrobbling lastfm last.fm listenbrainz history offline sync token", Icons.Default.CloudQueue, SettingsPage.DATA_SCROBBLING),
            SettingsSearchEntry("Backup & Restore", "Accounts & Data", "Export/restore .vinbackup archives & .m3u / .m3u8 playlists", "backup restore export import m3u m3u8 playlist vinbackup migration", Icons.Default.LibraryMusic, SettingsPage.DATA_BACKUP),
            SettingsSearchEntry("Cache & Storage", "Accounts & Data", "Clear downloaded lyrics cache & translation/romanization cache", "cache clear lyrics translation romanization storage", Icons.Default.DeleteOutline, SettingsPage.DATA_CACHE),
            SettingsSearchEntry("Permissions & Background Access", "Accounts & Data", "Unrestricted background battery, storage folders & exclusive USB permission", "permissions storage battery optimization unrestricted autostart usb host exclusive", Icons.Default.Security, SettingsPage.DATA_PERMISSIONS),

            // 7 — About & Support
        SettingsSearchEntry("App Updates", "Settings", "Stable & Beta channels, GitHub Releases OTA, checksum & signature verification", "update updates ota beta stable channel version release download install github", Icons.Default.SystemUpdate, SettingsPage.ABOUT_UPDATES),
        SettingsSearchEntry("Credits, Legal & Privacy", "About App", "Local-first privacy policy, open-source licenses, fonts & lyrics attributions", "legal privacy policy license open source notices attribution fonts ofl autoeq media3 oboe", Icons.Default.Gavel, SettingsPage.ABOUT_LEGAL),
            SettingsSearchEntry("About VinChord", "About App", "Version, build number, architecture & offline-first statement", "about vinchord version build info", Icons.Default.Info, SettingsPage.ABOUT_APP),
            SettingsSearchEntry("Diagnostics & Logs", "About App", "Live audio & system logs, export .txt, copy logs & safe diagnostics", "logs diagnostics export copy txt telemetry", Icons.Default.BugReport, SettingsPage.ABOUT_LOGS),
            SettingsSearchEntry("Help & Feedback", "About App", "Report an issue on GitHub & open repository", "support help feedback github issue bug report repo", Icons.Default.Info, SettingsPage.ABOUT_SUPPORT),
            SettingsSearchEntry("Intro & Onboarding", "About App", "Replay first-boot intro & preview first-boot splash animation", "onboarding intro tutorial first time setup splash animation preview", Icons.Default.RocketLaunch, SettingsPage.ABOUT_ONBOARDING),
            SettingsSearchEntry("Developer Tools", "About App", "Window class, viewport, fold posture & signal path shortcut", "developer tools diagnostics debug viewport fold posture", Icons.Default.Code, SettingsPage.ABOUT_DEV_TOOLS)
        )
    }
    val pageStateHolder = rememberSaveableStateHolder()
    val settingsHazeState = remember { HazeState() }
    val settingsLiquidBackdrop = rememberLayerBackdrop()
    val isSettingsGlass = LocalGlassSurfaceStyle.current == GlassSurfaceStyle.GLASSMORPHISM &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    CompositionLocalProvider(
        LocalQuietGlassHazeState provides settingsHazeState,
        LocalLiquidGlassBackdrop provides if (isSettingsGlass) settingsLiquidBackdrop else null
    ) {
    Surface(
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier
            .fillMaxSize()
            .hazeSource(state = settingsHazeState)
            .then(if (isSettingsGlass) Modifier.layerBackdrop(settingsLiquidBackdrop) else Modifier)
    ) {
        LinerCurtainHost(
            targetState = currentPage,
            directionProvider = { from, to -> if (to.depth() >= from.depth()) 1 else -1 },
            reducedMotion = settings.reducedMotion,
            isHierarchical = true,
            label = "settingsNested"
        ) { page ->
            pageStateHolder.SaveableStateProvider(page.name) {
                val pageScrollState = rememberScrollState()
                val railStartInset = LocalVinylRailStartInset.current
                Box(modifier = Modifier.fillMaxSize().padding(start = railStartInset)) {
                    val settingsAdaptive = LocalVinylAdaptiveLayout.current
                    Column(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .then(
                                when {
                                    settingsAdaptive.isUltraTabletLandscape && page.isHubLayout ->
                                        Modifier.widthIn(max = 1080.dp).fillMaxWidth().fillMaxHeight()
                                    (settingsAdaptive.useNavRail || settingsAdaptive.isTabletPortrait) && page.isHubLayout ->
                                        Modifier.widthIn(max = 900.dp).fillMaxWidth().fillMaxHeight()
                                    settingsAdaptive.isTabletExpanded ->
                                        Modifier.widthIn(max = 760.dp).fillMaxWidth().fillMaxHeight()
                                    settingsAdaptive.isTabletPortrait ->
                                        Modifier.widthIn(max = 700.dp).fillMaxWidth().fillMaxHeight()
                                    settingsAdaptive.useNavRail ->
                                        Modifier.widthIn(max = 560.dp).fillMaxWidth().fillMaxHeight()
                                    else -> Modifier.fillMaxSize()
                                }
                            )
                            .then(if (!isEmbeddedTab) Modifier.statusBarsPadding() else Modifier)
                            .verticalScroll(pageScrollState)
                            .padding(
                                start = 20.dp,
                                end = 20.dp,
                                top = 12.dp,
                                bottom = if (settingsAdaptive.useNavRail) 124.dp else 175.dp
                            ),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // Header — unified alignment with Home & Library (expanding frosted search pill in Settings HUB)
                        if (page == SettingsPage.HUB && isEmbeddedTab) {
                            VinylUnifiedPageHeader(
                                title = page.title,
                                profileName = settings.profileName,
                                profileAvatarUri = settings.profileAvatarUri,
                                onOpenProfile = onOpenProfile,
                                showSearch = true,
                                searchExpanded = searchExpanded,
                                searchQuery = searchQuery,
                                searchPlaceholder = "Search settings, USB, lyrics...",
                                onExpandSearch = { searchExpanded = true },
                                onCollapseSearch = {
                                    searchExpanded = false
                                    searchQuery = ""
                                },
                                onQueryChange = { searchQuery = it }
                            )
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(VinylPageHeaderSpec.RowHeight),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                VinylBackButton(
                                    onClick = {
                                        if (page != SettingsPage.HUB) {
                                            currentPage = page.parent ?: SettingsPage.HUB
                                        } else {
                                            onBack()
                                        }
                                    },
                                    modifier = Modifier.padding(end = 10.dp)
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    if (page.parent != null && page.parent != SettingsPage.HUB) {
                                        Text(
                                            text = page.parent.title,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = if (page == SettingsPage.AUDIO_ROUTE_DETAIL) {
                                            when (selectedDriverRoute) {
                                                AudioRouteKind.USB_DAC -> "USB DAC"
                                                AudioRouteKind.WIRED_HEADSET -> "Wired Headphones"
                                                AudioRouteKind.BLUETOOTH -> "Bluetooth"
                                                else -> "Built-in Speaker"
                                            }
                                        } else {
                                            page.title
                                        },
                                        fontFamily = LocalVinylFontRoles.current.title,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 24.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        when (page) {
                            SettingsPage.HUB -> {
                                if (searchQuery.isNotBlank()) {
                                    val tokens = searchQuery.trim().lowercase().split(" ").filter { it.isNotBlank() }
                                    val matches = searchIndex
                                        .filter { entry ->
                                            val haystack = "${entry.title} ${entry.parentCategory} ${entry.subtitle} ${entry.keywords}".lowercase()
                                            tokens.all { tok -> haystack.contains(tok) }
                                        }
                                        .take(18)

                                    if (matches.isEmpty()) {
                                        SettingsInfoBanner("No settings match \"$searchQuery\". Try \"bit-perfect\", \"automix\", \"lyrics\", \"scrobbling\", or \"cache\".")
                                    } else {
                                        SettingsGroupedSection {
                                            matches.forEachIndexed { idx, match ->
                                                SettingsListRow(
                                                    icon = match.icon,
                                                    title = match.title,
                                                    subtitle = "${match.parentCategory} · ${match.subtitle}",
                                                    onClick = {
                                                        searchQuery = ""
                                                        searchExpanded = false
                                                        currentPage = match.page
                                                    }
                                                )
                                                if (idx < matches.lastIndex) SettingsRowDivider()
                                            }
                                        }
                                    }
                                } else {
                                    val audioSummary = "${settings.audioOutputMode.label} · ${audioOutputStatus.route.routeKind.label}"
                                    val playbackSummary = buildString {
                                        append(if (settings.blendSettings.enabled) "AutoMix On" else if (settings.gaplessPlayback) "Gapless" else "Standard")
                                        append(" · ")
                                        append(settings.holdSkipAction.label)
                                    }
                                    val themeModeLabel = when (settings.themeMode) { ThemeMode.LIGHT -> "Light"; ThemeMode.DARK -> "Dark"; ThemeMode.AMOLED -> "AMOLED"; ThemeMode.SYSTEM -> "System" }
                                    val appearanceSummary = "$themeModeLabel · ${settings.titleFont.label}"
                                    val librarySummary = "${settings.safFolderUris.size} folder(s) · ${settings.cloudServers.size} server(s)"
                                    val lyricsSummary = if (settings.onlineLyricsEnabled) "Online Lyrics · ${settings.preferredTranslationLanguage.uppercase()}" else "Local Lyrics Only"
                                    val dataSummary = if (isIgnoringBatteryOptimizations(settingsContext)) "Battery Unrestricted · Backup & Cache" else "Scrobbling, Backup, Cache & Permissions"

                                    val mainUpdateUi = updateManager?.uiState?.collectAsState()?.value
                                    val mainUpdateSummary = when (val res = mainUpdateUi?.checkResult) {
                                        is UpdateCheckResult.UpdateAvailable ->
                                            "Update available: v${res.manifest.versionName} (${res.manifest.channel.label})"
                                        else ->
                                            "${mainUpdateUi?.selectedChannel?.label ?: "Stable"} channel · Check GitHub Releases"
                                    }
                                    val categories = listOf(
                                        SettingsNavItem(Icons.Default.GraphicEq, "Audio & Sound", audioSummary) { currentPage = SettingsPage.CAT_AUDIO },
                                        SettingsNavItem(Icons.Default.PlayCircle, "Playback & Controls", playbackSummary) { currentPage = SettingsPage.CAT_PLAYBACK },
                                        SettingsNavItem(Icons.Default.Palette, "Appearance & Experience", appearanceSummary) { currentPage = SettingsPage.CAT_APPEARANCE },
                                        SettingsNavItem(Icons.Default.LibraryMusic, "Music Library", librarySummary) { currentPage = SettingsPage.CAT_LIBRARY },
                                        SettingsNavItem(Icons.Default.Lyrics, "Lyrics & Translation", lyricsSummary) { currentPage = SettingsPage.CAT_LYRICS },
                                        SettingsNavItem(Icons.Default.Security, "Accounts & Data", dataSummary) { currentPage = SettingsPage.CAT_DATA },
                                        SettingsNavItem(Icons.Default.SystemUpdate, "App Updates", mainUpdateSummary) { currentPage = SettingsPage.ABOUT_UPDATES },
                                        SettingsNavItem(Icons.Default.Info, "About App", "Version ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE}) · Credits & GitHub") { currentPage = SettingsPage.ABOUT_APP }
                                    )
                                    SettingsCategoryMenu(
                                        items = categories,
                                        useTwoColumns = settingsAdaptive.useNavRail || settingsAdaptive.isTabletPortrait,
                                        columnGap = if (settingsAdaptive.isHorizontalFoldable) settingsAdaptive.effectiveHingeGapDp else 12.dp
                                    )

                                    SettingsGroupedSection {
                                        SettingsListRow(
                                            icon = Icons.Default.Memory,
                                            title = "Live Signal Path & Status",
                                            subtitle = "${audioOutputStatus.sourceFormat.displaySummary()} → ${audioOutputStatus.requestedFormatLabel}",
                                            onClick = { currentPage = SettingsPage.AUDIO_SIGNAL_PATH }
                                        )
                                    }
                                }
                            }

                            // =========================================================================
                            // 1 · AUDIO & SOUND
                            // =========================================================================
                            SettingsPage.CAT_AUDIO -> {
                                val items = listOf(
                                    SettingsNavItem(Icons.Default.HighQuality, "Quality & Output Mode", "${settings.audioOutputMode.label} · ${if (settings.globalPipeline64Bit) "64-bit" else "32-bit"} · Spatial Audio") { currentPage = SettingsPage.AUDIO_QUALITY },
                                    SettingsNavItem(Icons.Default.Speaker, "Output Routes & Drivers", "USB DAC, Wired, Bluetooth & Speaker driver profiles") { currentPage = SettingsPage.AUDIO_ROUTES },
                                    SettingsNavItem(Icons.Default.Equalizer, "Equalizer & Sound Shaping", "EQ Studio, preamp, soft limiter, balance & channels") { currentPage = SettingsPage.AUDIO_DSP },
                                    SettingsNavItem(Icons.Default.VolumeUp, "Loudness Normalization", "ReplayGain: ${settings.replayGainMode.label}") { currentPage = SettingsPage.AUDIO_LOUDNESS },
                                    SettingsNavItem(Icons.Default.Memory, "Signal Path & Status", "${audioOutputStatus.bitPerfectStatus.label} · Telemetry") { currentPage = SettingsPage.AUDIO_SIGNAL_PATH }
                                )
                                SettingsCategoryMenu(
                                    items = items,
                                    useTwoColumns = settingsAdaptive.useNavRail || settingsAdaptive.isTabletPortrait,
                                    columnGap = if (settingsAdaptive.isHorizontalFoldable) settingsAdaptive.effectiveHingeGapDp else 12.dp
                                )
                            }

                            // 1.1 Quality & Output Mode
                            SettingsPage.AUDIO_QUALITY -> {
                                SettingsGroupedSection {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text("Active Quality", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        StatusLine("Source Format", audioOutputStatus.sourceFormat.displaySummary())
                                        StatusLine("Output Format", audioOutputStatus.requestedFormatLabel)
                                        StatusLine("Bit-Perfect Status", audioOutputStatus.bitPerfectStatus.label)
                                        if (audioOutputStatus.spatialFormat.isSpatialOrSurround) {
                                            StatusLine("Spatial Track", audioOutputStatus.spatialFormat.detailLabel)
                                        }
                                    }
                                }

                                SettingsSectionHeading("Global Output & Resampling")
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    AudioOutputMode.entries.forEach { mode ->
                                        FilterChip(
                                            selected = settings.audioOutputMode == mode,
                                            onClick = {
                                                if (mode == AudioOutputMode.BIT_PERFECT_ATTEMPT && settings.audioOutputMode != AudioOutputMode.BIT_PERFECT_ATTEMPT) {
                                                    pendingBitPerfectAction = {
                                                        onAudioOutputModeChanged(mode)
                                                        audioCallbacks.onRequestUsbPermission()
                                                    }
                                                } else {
                                                    onAudioOutputModeChanged(mode)
                                                }
                                            },
                                            label = {
                                                Text(
                                                    when (mode) {
                                                        AudioOutputMode.SYSTEM_DEFAULT -> "Default"
                                                        AudioOutputMode.BEST_EFFORT_HIRES -> "Best-Effort"
                                                        AudioOutputMode.BIT_PERFECT_ATTEMPT -> "Android USB Mixer"
                                                    },
                                                    maxLines = 1
                                                )
                                            }
                                        )
                                    }
                                }
                                Text(
                                    text = settings.audioOutputMode.summary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                val lockResampling = settings.audioOutputMode == AudioOutputMode.BIT_PERFECT_ATTEMPT
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    ResamplingPolicy.entries.forEach { policy ->
                                        FilterChip(
                                            selected = if (lockResampling) policy == ResamplingPolicy.SOURCE_NATIVE else settings.resamplingPolicy == policy,
                                            enabled = !lockResampling || policy == ResamplingPolicy.SOURCE_NATIVE,
                                            onClick = { onResamplingPolicyChanged(policy) },
                                            label = {
                                                Text(
                                                    if (policy == ResamplingPolicy.SOURCE_NATIVE) "Native Rate" else "Match Output (DSP)",
                                                    maxLines = 1
                                                )
                                            }
                                        )
                                    }
                                }
                                Text(
                                    text = if (lockResampling) {
                                        "Locked to Native Source Rate while Bit-Perfect Attempt is active."
                                    } else {
                                        settings.resamplingPolicy.summary
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                ToggleRow(
                                    title = "Per-Route Output Profiles",
                                    subtitle = "Automatically switch output mode when USB DAC, Wired, Bluetooth, or Speaker connects",
                                    checked = settings.perRouteProfilesEnabled,
                                    onCheckedChange = audioCallbacks.onPerRouteProfilesChanged
                                )

                                if (settings.perRouteProfilesEnabled) {
                                    val configurableRoutes = listOf(
                                        AudioRouteKind.USB_DAC,
                                        AudioRouteKind.WIRED_HEADSET,
                                        AudioRouteKind.BLUETOOTH,
                                        AudioRouteKind.BUILTIN_SPEAKER
                                    )
                                    SettingsGroupedSection {
                                        configurableRoutes.forEachIndexed { idx, routeKind ->
                                            val savedMode = settings.routeOutputModes[routeKind]
                                            Column(
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(routeKind.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    FilterChip(
                                                        selected = savedMode == null,
                                                        onClick = { audioCallbacks.onRouteOutputModeChanged(routeKind, null) },
                                                        label = { Text("Global", maxLines = 1) }
                                                    )
                                                    FilterChip(
                                                        selected = savedMode == AudioOutputMode.BEST_EFFORT_HIRES,
                                                        onClick = { audioCallbacks.onRouteOutputModeChanged(routeKind, AudioOutputMode.BEST_EFFORT_HIRES) },
                                                        label = { Text("Hi-Res", maxLines = 1) }
                                                    )
                                                    if (routeKind == AudioRouteKind.USB_DAC) {
                                                        FilterChip(
                                                            selected = savedMode == AudioOutputMode.BIT_PERFECT_ATTEMPT,
                                                            onClick = {
                                                                pendingBitPerfectAction = {
                                                                    audioCallbacks.onRouteOutputModeChanged(routeKind, AudioOutputMode.BIT_PERFECT_ATTEMPT)
                                                                    audioCallbacks.onRequestUsbPermission()
                                                                }
                                                            },
                                                            label = { Text("Bit-Perfect", maxLines = 1) }
                                                        )
                                                    }
                                                }
                                            }
                                            if (idx < configurableRoutes.lastIndex) {
                                                SettingsRowDivider()
                                            }
                                        }
                                    }
                                }


                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                                BitPerfectSettingsPage(
                                    settings = settings,
                                    onGlobal64BitChanged = audioCallbacks.onGlobalPipeline64BitChanged,
                                    onGlobalFollowRateChanged = audioCallbacks.onGlobalFollowTrackRateChanged,
                                    onGlobalStrictBitPerfectChanged = { enabled ->
                                        audioCallbacks.onGlobalStrictBitPerfectChanged(enabled)
                                        if (enabled && !isIgnoringBatteryOptimizations(settingsContext)) {
                                            showBatteryOptDialog = true
                                        }
                                    },
                                    onOpenRouteDriver = { route ->
                                        selectedDriverRoute = route
                                        currentPage = SettingsPage.AUDIO_ROUTE_DETAIL
                                    },
                                    onRestoreDefaults = {
                                        audioCallbacks.onRestoreFidelityDefaults()
                                        audioCallbacks.onRestoreBitPerfectDefaults()
                                    }
                                )

                                val spatialCaps = remember(settingsContext, audioOutputStatus.route.routeKind) {
                                    SpatialCapabilityProbe.probe(settingsContext)
                                }
                                SettingsGroupedSection {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                                Text(
                                                    text = "Spatial Audio",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Text(
                                                    text = if (spatialCaps.deviceSupported) {
                                                        "Smart-bypasses stereo DSP only for verified multichannel/spatial tracks so native hardware spatialization works cleanly."
                                                    } else {
                                                        "This device does not advertise Android Spatializer or hardware spatial codecs."
                                                    },
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            ToggleSquashSwitch(
                                                checked = settings.spatialAudioEnabled && spatialCaps.deviceSupported,
                                                onCheckedChange = audioCallbacks.onSpatialAudioEnabledChanged,
                                                enabled = spatialCaps.deviceSupported
                                            )
                                        }
                                        StatusLine("Device Support", spatialCaps.summaryLabel)
                                        StatusLine("Hardware Decoders", spatialCaps.codecSummary)
                                    }
                                }

                                OutlinedButton(
                                    onClick = {
                                        audioCallbacks.onRestoreFidelityDefaults()
                                        audioCallbacks.onRestoreBitPerfectDefaults()
                                    },
                                    modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)
                                ) {
                                    Text("Reset Quality & Output Defaults")
                                }
                            }

                            // 1.2 Output Routes & Drivers (Route List)
                            SettingsPage.AUDIO_ROUTES -> {
                                val routeItems = listOf(
                                    SettingsNavItem(
                                        Icons.Default.Usb,
                                        "USB DAC",
                                        "Driver: ${settings.driverForRoute(AudioRouteKind.USB_DAC).label} · ${if (audioOutputStatus.route.isUsb) "Connected" else "Ready"}"
                                    ) {
                                        selectedDriverRoute = AudioRouteKind.USB_DAC
                                        currentPage = SettingsPage.AUDIO_ROUTE_DETAIL
                                    },
                                    SettingsNavItem(
                                        Icons.Default.Headphones,
                                        "Wired Headphones",
                                        "Driver: ${settings.driverForRoute(AudioRouteKind.WIRED_HEADSET).label} · Unplug pause safety on"
                                    ) {
                                        selectedDriverRoute = AudioRouteKind.WIRED_HEADSET
                                        currentPage = SettingsPage.AUDIO_ROUTE_DETAIL
                                    },
                                    SettingsNavItem(
                                        Icons.Default.Bluetooth,
                                        "Bluetooth",
                                        "Driver: ${settings.driverForRoute(AudioRouteKind.BLUETOOTH).label} · AVRCP & disconnect safety"
                                    ) {
                                        selectedDriverRoute = AudioRouteKind.BLUETOOTH
                                        currentPage = SettingsPage.AUDIO_ROUTE_DETAIL
                                    },
                                    SettingsNavItem(
                                        Icons.Default.Speaker,
                                        "Built-in Speaker",
                                        "Driver: ${settings.driverForRoute(AudioRouteKind.BUILTIN_SPEAKER).label}"
                                    ) {
                                        selectedDriverRoute = AudioRouteKind.BUILTIN_SPEAKER
                                        currentPage = SettingsPage.AUDIO_ROUTE_DETAIL
                                    }
                                )
                                SettingsCategoryMenu(
                                    items = routeItems,
                                    useTwoColumns = settingsAdaptive.useNavRail || settingsAdaptive.isTabletPortrait,
                                    columnGap = if (settingsAdaptive.isHorizontalFoldable) settingsAdaptive.effectiveHingeGapDp else 12.dp
                                )
                            }

                            // 1.2 Route Detail Page
                            SettingsPage.AUDIO_ROUTE_DETAIL -> {
                                SettingsGroupedSection {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text("Route Status", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        val isActiveRoute = audioOutputStatus.route.routeKind == selectedDriverRoute
                                        StatusLine("Active Driver", settings.driverForRoute(selectedDriverRoute).label)
                                        StatusLine("Connected Device", if (isActiveRoute) audioOutputStatus.route.deviceLabel else "Not currently active")
                                        if (isActiveRoute) {
                                            StatusLine("Reported Rates", audioOutputStatus.route.reportedRatesSummary())
                                            StatusLine("Reported Encodings", audioOutputStatus.route.reportedEncodingsSummary())
                                        }
                                        when (selectedDriverRoute) {
                                            AudioRouteKind.USB_DAC -> {
                                                StatusLine("USB State", if (audioOutputStatus.route.isUsb) "Connected" else "No USB DAC detected")
                                                StatusLine("Bit-Perfect Status", audioOutputStatus.bitPerfectStatus.label)
                                            }
                                            AudioRouteKind.WIRED_HEADSET -> {
                                                StatusLine("Disconnect Safety", "Always On (pauses on unplug)")
                                            }
                                            AudioRouteKind.BLUETOOTH -> {
                                                StatusLine("AVRCP & Headset Buttons", "Enabled via Media3")
                                                StatusLine("Disconnect Safety", "Always On (pauses on disconnect)")
                                                StatusLine("Headset Resumption", "Supported from lock screen & headsets")
                                            }
                                            else -> {
                                                StatusLine("Route", "Device internal speaker")
                                            }
                                        }
                                    }
                                }

                                OutputDriverSettingsPage(
                                    settings = settings,
                                    audioOutputStatus = audioOutputStatus,
                                    selectedRoute = selectedDriverRoute,
                                    onSelectRoute = { selectedDriverRoute = it },
                                    onSelectDriver = { route, driver ->
                                        if (driver == AudioOutputDriver.USB_EXCLUSIVE) {
                                            pendingBitPerfectAction = {
                                                audioCallbacks.onRouteDriverChanged(route, driver)
                                                audioCallbacks.onRequestUsbPermission()
                                            }
                                        } else {
                                            audioCallbacks.onRouteDriverChanged(route, driver)
                                        }
                                    },
                                    onSaveProfile = audioCallbacks.onSaveDriverProfile,
                                    onRestoreDriverDefaults = audioCallbacks.onRestoreDriverDefaults,
                                    onRequestUsbPermission = { currentPage = SettingsPage.DATA_PERMISSIONS },
                                    showRouteSelector = false
                                )
                            }

                            // 1.3 Equalizer & Sound Shaping
                            SettingsPage.AUDIO_DSP -> {
                                if (audioOutputStatus.outputMode == AudioOutputMode.BIT_PERFECT_ATTEMPT) {
                                    SettingsInfoBanner("Bit-Perfect Attempt is active: all DSP stages below are strictly bypassed so PCM samples remain untouched.")
                                }

                                SettingsSectionHeading("Equalizer & Dynamics")
                                SettingsGroupedSection {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = { showEqStudioFromSettings = true },
                                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).vinylBouncyTouch(pressedScale = 0.94f)
                                        ) {
                                            Text("Open EQ Studio (10/15/31-Band & Parametric)", textAlign = TextAlign.Center)
                                        }
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                                        var preampSlider by remember(settings.dspPreampDb) { mutableStateOf(settings.dspPreampDb) }
                                        var preampCommitMs by remember { mutableStateOf(0L) }
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text("Preamp Gain", style = MaterialTheme.typography.titleSmall)
                                                Text(
                                                    text = String.format("%+.1f dB", preampSlider),
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            VinChordSlider(
                                                value = preampSlider,
                                                onValueChange = { v ->
                                                    preampSlider = v
                                                    val now = android.os.SystemClock.elapsedRealtime()
                                                    if (now - preampCommitMs >= 120L) {
                                                        preampCommitMs = now
                                                        audioCallbacks.onDspPreampChanged(v)
                                                    }
                                                },
                                                onValueChangeFinished = {
                                                    preampCommitMs = android.os.SystemClock.elapsedRealtime()
                                                    audioCallbacks.onDspPreampChanged(preampSlider)
                                                },
                                                valueRange = -12f..12f
                                            )
                                        }
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                                        ToggleRow(
                                            title = "Soft-Knee Stereo Limiter",
                                            subtitle = "Prevents digital clipping when boosting Preamp, ReplayGain, or EQ",
                                            checked = settings.limiterEnabled,
                                            onCheckedChange = audioCallbacks.onLimiterEnabledChanged
                                        )
                                    }
                                }

                                SettingsSectionHeading("Stereo Balance & Routing")
                                SettingsGroupedSection {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        var balSlider by remember(settings.balance) { mutableStateOf(settings.balance) }
                                        var balCommitMs by remember { mutableStateOf(0L) }
                                        val balPct = (balSlider * 100f).roundToInt()
                                        val balLabel = when {
                                            balPct == 0 -> "Center"
                                            balPct < 0 -> "${-balPct}% Left"
                                            else -> "$balPct% Right"
                                        }
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text("L/R Balance", style = MaterialTheme.typography.titleSmall)
                                                Text(
                                                    text = balLabel,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            VinChordSlider(
                                                value = balSlider,
                                                onValueChange = { v ->
                                                    balSlider = v
                                                    val now = android.os.SystemClock.elapsedRealtime()
                                                    if (now - balCommitMs >= 120L) {
                                                        balCommitMs = now
                                                        audioCallbacks.onBalanceChanged(v)
                                                    }
                                                },
                                                onValueChangeFinished = {
                                                    balCommitMs = android.os.SystemClock.elapsedRealtime()
                                                    audioCallbacks.onBalanceChanged(balSlider)
                                                },
                                                valueRange = -1f..1f
                                            )
                                        }
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                                        ToggleRow(
                                            title = "Mono Downmix",
                                            subtitle = "Mix left and right channels equally to both ears",
                                            checked = settings.monoDownmix,
                                            onCheckedChange = audioCallbacks.onMonoDownmixChanged
                                        )
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                                        ToggleRow(
                                            title = "Swap Stereo Channels",
                                            subtitle = "Reverse left and right audio channels",
                                            checked = settings.swapChannels,
                                            onCheckedChange = audioCallbacks.onSwapChannelsChanged
                                        )
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                                        HeadphoneCrossfeedSettingsBlock(
                                            settings = settings,
                                            onCrossfeedEnabledChanged = audioCallbacks.onCrossfeedEnabledChanged,
                                            onCrossfeedStrengthChanged = audioCallbacks.onCrossfeedStrengthChanged
                                        )
                                    }
                                }


                                OutlinedButton(
                                    onClick = audioCallbacks.onRestoreSoundShapingDefaults,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).vinylBouncyTouch(pressedScale = 0.94f)
                                ) {
                                    Text("Restore Sound-Shaping Defaults", textAlign = TextAlign.Center)
                                }
                            }

                            // 1.4 Loudness Normalization
                            SettingsPage.AUDIO_LOUDNESS -> {
                                Text(
                                    text = "Reads embedded REPLAYGAIN_TRACK_GAIN / REPLAYGAIN_ALBUM_GAIN tags from FLAC and MP3 files. Automatically bypassed in Bit-Perfect Attempt mode.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    ReplayGainMode.entries.forEach { mode ->
                                        FilterChip(
                                            selected = settings.replayGainMode == mode,
                                            onClick = { audioCallbacks.onReplayGainModeChanged(mode) },
                                            label = { Text(mode.label, maxLines = 1) }
                                        )
                                    }
                                }
                                var rgPreampSlider by remember(settings.replayGainPreampDb) { mutableStateOf(settings.replayGainPreampDb) }
                                var rgPreampCommitMs by remember { mutableStateOf(0L) }
                                Text("ReplayGain Preamp (${String.format("%+.1f dB", rgPreampSlider)})", style = MaterialTheme.typography.titleMedium)
                                VinChordSlider(
                                    value = rgPreampSlider,
                                    onValueChange = { v ->
                                        rgPreampSlider = v
                                        val now = android.os.SystemClock.elapsedRealtime()
                                        if (now - rgPreampCommitMs >= 120L) {
                                            rgPreampCommitMs = now
                                            audioCallbacks.onReplayGainPreampChanged(v)
                                        }
                                    },
                                    onValueChangeFinished = {
                                        rgPreampCommitMs = android.os.SystemClock.elapsedRealtime()
                                        audioCallbacks.onReplayGainPreampChanged(rgPreampSlider)
                                    },
                                    valueRange = -6f..6f
                                )
                                var rgFallbackSlider by remember(settings.replayGainFallbackDb) { mutableStateOf(settings.replayGainFallbackDb) }
                                var rgFallbackCommitMs by remember { mutableStateOf(0L) }
                                Text("Fallback Gain for Untagged Tracks (${String.format("%+.1f dB", rgFallbackSlider)})", style = MaterialTheme.typography.titleMedium)
                                VinChordSlider(
                                    value = rgFallbackSlider,
                                    onValueChange = { v ->
                                        rgFallbackSlider = v
                                        val now = android.os.SystemClock.elapsedRealtime()
                                        if (now - rgFallbackCommitMs >= 120L) {
                                            rgFallbackCommitMs = now
                                            audioCallbacks.onReplayGainFallbackChanged(v)
                                        }
                                    },
                                    onValueChangeFinished = {
                                        rgFallbackCommitMs = android.os.SystemClock.elapsedRealtime()
                                        audioCallbacks.onReplayGainFallbackChanged(rgFallbackSlider)
                                    },
                                    valueRange = -6f..6f
                                )
                                OutlinedButton(
                                    onClick = audioCallbacks.onRestoreLoudnessDefaults,
                                    modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)
                                ) {
                                    Text("Restore Loudness Defaults")
                                }
                            }

                            // 1.5 Signal Path & Status
                            SettingsPage.AUDIO_SIGNAL_PATH -> {
                                SettingsGroupedSection {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text("Live Signal Path", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                        StatusLine("Active Profile", audioOutputStatus.activeProfileLabel)
                                        StatusLine("Active Route", "${audioOutputStatus.route.routeKind.label} (${audioOutputStatus.route.deviceLabel})")
                                        StatusLine("Reported Rates", audioOutputStatus.route.reportedRatesSummary())
                                        StatusLine("Reported Encodings", audioOutputStatus.route.reportedEncodingsSummary())
                                        StatusLine("Source Format", audioOutputStatus.sourceFormat.displaySummary())
                                        StatusLine("Requested Output", audioOutputStatus.requestedFormatLabel)
                                        StatusLine("Android Path", audioOutputStatus.reportedOutputPathLabel)
                                        StatusLine("Bit-Perfect Status", audioOutputStatus.bitPerfectStatus.label)
                                        StatusLine("Active DSP", audioOutputStatus.activeDspSummary)
                                        audioOutputStatus.activeReplayGainDb?.let { rg ->
                                            StatusLine("ReplayGain Applied", String.format("%+.2f dB", rg))
                                        }
                                        StatusLine(
                                            "Telemetry",
                                            "Underruns: ${audioOutputStatus.underrunCount} · Errors: ${audioOutputStatus.decoderErrorCount} · Limiter hits: ${audioOutputStatus.limiterHits}"
                                        )
                                        audioOutputStatus.fallbackReason?.let { reason ->
                                            Text(
                                                text = "Fallback: $reason",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = audioOutputStatus.hardwareVerificationNote,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        SignalPathAssistantCard(
                                            status = audioOutputStatus,
                                            modifier = Modifier.padding(top = 8.dp)
                                        )
                                    }
                                }
                                OutlinedButton(
                                    onClick = { currentPage = SettingsPage.ABOUT_LOGS },
                                    modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)
                                ) {
                                    Text("Open Audio Logs & Diagnostic Export")
                                }
                            }

                            // =========================================================================
                            // 2 · PLAYBACK & CONTROLS
                            // =========================================================================
                            SettingsPage.CAT_PLAYBACK -> {
                                val items = listOf(
                                    SettingsNavItem(Icons.Default.GraphicEq, "Transitions & AutoMix", if (settings.blendSettings.enabled) "${settings.blendSettings.style.label} · ${settings.blendSettings.djMixMode.label}" else if (settings.gaplessPlayback) "Gapless playback on" else "Standard transitions") { currentPage = SettingsPage.PLAYBACK_TRANSITIONS },
                                    SettingsNavItem(Icons.Default.TouchApp, "Gestures, Buttons & Haptics", "${settings.holdSkipAction.label} · Haptics ${if (settings.hapticsEnabled) "On" else "Off"}") { currentPage = SettingsPage.PLAYBACK_CONTROLS },
                                    SettingsNavItem(Icons.Default.NotificationsOff, "Interruptions & Focus", "Ducking ${if (settings.duckOnShortFocusLoss) "On" else "Off"} · ${settings.fadePlayPauseMs} ms fade") { currentPage = SettingsPage.PLAYBACK_FOCUS },
                                    SettingsNavItem(Icons.Default.Timer, "Sleep Timer", if (settings.blendSettings.sleepTimerFadeEnabled) "Gentle ${settings.blendSettings.sleepTimerFadeSec}s fade-out" else "Fade-out off") { currentPage = SettingsPage.PLAYBACK_SLEEP_TIMER },
                                    SettingsNavItem(Icons.Default.PlayCircle, "Saved Queues", "Save & switch up to 6 concurrent queues") { currentPage = SettingsPage.PLAYBACK_QUEUES }
                                )
                                SettingsCategoryMenu(
                                    items = items,
                                    useTwoColumns = settingsAdaptive.useNavRail || settingsAdaptive.isTabletPortrait,
                                    columnGap = if (settingsAdaptive.isHorizontalFoldable) settingsAdaptive.effectiveHingeGapDp else 12.dp
                                )
                            }

                            // 2.1 Transitions & AutoMix
                            SettingsPage.PLAYBACK_TRANSITIONS -> {
                                ToggleRow(
                                    title = "Gapless Playback",
                                    subtitle = "Use native Media3 continuous transitions between consecutive album tracks",
                                    checked = settings.gaplessPlayback,
                                    onCheckedChange = onGaplessChanged
                                )
                                val appContainer = (settingsContext.applicationContext as VinChordApplication).container
                                val isBpNow = audioOutputStatus.bitPerfectStatus == BitPerfectStatus.REQUESTED_AND_ACCEPTED ||
                                    audioOutputStatus.activeDriverLabel == AudioOutputDriver.USB_EXCLUSIVE.label
                                CrossfadeSettingsPage(
                                    blend = settings.blendSettings,
                                    isBitPerfectPlaying = isBpNow,
                                    modelManager = appContainer.beatWeaveModelManager,
                                    onUpdate = audioCallbacks.onBlendSettingsChanged
                                )
                            }

                            // 2.2 Gestures, Buttons & Haptics
                            SettingsPage.PLAYBACK_CONTROLS -> {
                                ToggleRow(
                                    title = "Manual Vinyl Scrubbing",
                                    subtitle = "Allow direct touch scrubbing on the spinning vinyl disc",
                                    checked = settings.manualVinylScrubbing,
                                    onCheckedChange = onManualScrubChanged
                                )
                                SettingsSectionHeading("Hold Next / Previous Button Action")
                                Text(
                                    text = "Tap always skips track; holding triggers the selected action with a smooth button fill.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    HoldSkipAction.entries.forEach { action ->
                                        FilterChip(
                                            selected = settings.holdSkipAction == action,
                                            onClick = { audioCallbacks.onHoldSkipActionChanged(action) },
                                            label = { Text(action.label) }
                                        )
                                    }
                                }
                                ToggleRow(
                                    title = "Haptic Feedback",
                                    subtitle = "Subtle tactile ticks when seeking, scrubbing, or flipping covers",
                                    checked = settings.hapticsEnabled,
                                    onCheckedChange = onHapticsEnabledChanged
                                )
                            }

                            // 2.3 Interruptions & Focus
                            SettingsPage.PLAYBACK_FOCUS -> {
                                ToggleRow(
                                    title = "Duck Volume on Short Notifications",
                                    subtitle = "Lower playback briefly for alerts instead of pausing",
                                    checked = settings.duckOnShortFocusLoss,
                                    onCheckedChange = audioCallbacks.onDuckShortFocusChanged
                                )
                                Text("Smooth Play/Pause Fade (${settings.fadePlayPauseMs} ms)", style = MaterialTheme.typography.titleMedium)
                                VinChordSlider(
                                    value = settings.fadePlayPauseMs.toFloat(),
                                    onValueChange = { audioCallbacks.onFadePlayPauseMsChanged(it.roundToInt()) },
                                    valueRange = 0f..400f
                                )
                                Text(
                                    text = "Media3 handles permanent audio focus loss (phone calls, other players) and unplug/disconnect pause safety automatically.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedButton(
                                    onClick = audioCallbacks.onRestoreInterruptionDefaults,
                                    modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)
                                ) {
                                    Text("Restore Interruption Defaults")
                                }
                            }

                            // 2.4 Sleep Timer (Single Canonical Home)
                            SettingsPage.PLAYBACK_SLEEP_TIMER -> {
                                ToggleRow(
                                    title = "Gentle Fade-Out",
                                    subtitle = "Gradually lower volume over the final seconds before stopping playback",
                                    checked = settings.blendSettings.sleepTimerFadeEnabled,
                                    onCheckedChange = { enabled ->
                                        audioCallbacks.onBlendSettingsChanged(
                                            settings.blendSettings.copy(sleepTimerFadeEnabled = enabled)
                                        )
                                    }
                                )
                                if (settings.blendSettings.sleepTimerFadeEnabled) {
                                    Text("Fade Duration (${settings.blendSettings.sleepTimerFadeSec} s)", style = MaterialTheme.typography.titleMedium)
                                    VinChordSlider(
                                        value = settings.blendSettings.sleepTimerFadeSec.toFloat(),
                                        onValueChange = { sec ->
                                            audioCallbacks.onBlendSettingsChanged(
                                                settings.blendSettings.copy(sleepTimerFadeSec = sec.roundToInt().coerceIn(5, 120))
                                            )
                                        },
                                        valueRange = 5f..120f
                                    )
                                }
                                SettingsInfoBanner("Start or adjust an active Sleep Timer countdown directly from the Player controls bar.")
                            }

                            // 2.5 Saved Queues
                            SettingsPage.PLAYBACK_QUEUES -> {
                                val appContainer = (settingsContext.applicationContext as VinChordApplication).container
                                val queueScope = rememberCoroutineScope()
                                val savedSlots by appContainer.multiQueueManager.slots.collectAsStateWithLifecycle()
                                val liveUi by appContainer.playbackController.uiState.collectAsStateWithLifecycle()
                                var newQueueName by remember { mutableStateOf("") }
                                var queueStatus by remember { mutableStateOf<String?>(null) }

                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "Save Active Queue (${liveUi.queue.size} tracks)",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        FluidCursorOutlinedTextField(
                                            value = newQueueName,
                                            onValueChange = { newQueueName = it },
                                            placeholder = { Text("Queue name (e.g. Late Night Vinyl)") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        OutlinedButton(
                                            onClick = {
                                                val ids = liveUi.queue.map { it.id }
                                                if (ids.isEmpty()) {
                                                    queueStatus = "No active queue to save."
                                                } else {
                                                    val saved = appContainer.multiQueueManager.saveQueue(
                                                        name = newQueueName,
                                                        trackIds = ids,
                                                        activeIndex = liveUi.currentIndex,
                                                        positionMs = liveUi.positionMs
                                                    )
                                                    if (saved != null) {
                                                        newQueueName = ""
                                                        queueStatus = "Saved '${saved.name}' (${saved.trackIds.size} tracks)."
                                                    }
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)
                                        ) { Text("Save Current Queue Slot") }
                                    }
                                }

                                if (savedSlots.isEmpty()) {
                                    SettingsInfoBanner("Save up to 6 independent queues here. Each slot remembers its exact track order and resume position.")
                                } else {
                                    savedSlots.forEach { slot ->
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(slot.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                                    Text(
                                                        text = "${slot.trackIds.size} tracks · Track #${slot.activeIndex + 1} · ${slot.positionMs / 1000L}s",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                TextButton(
                                                    onClick = {
                                                        queueScope.launch(Dispatchers.IO) {
                                                            val byId = appContainer.database.trackDao().getAllSnapshot().associateBy { it.id }
                                                            val resolved = slot.trackIds.mapNotNull { byId[it] }
                                                            if (resolved.isNotEmpty()) {
                                                                val safeIdx = slot.activeIndex.coerceIn(0, resolved.lastIndex)
                                                                withContext(Dispatchers.Main) {
                                                                    appContainer.playbackController.playQueue(resolved, safeIdx, playImmediately = true)
                                                                    if (slot.positionMs > 0L) {
                                                                        appContainer.playbackController.seekTo(slot.positionMs)
                                                                    }
                                                                    queueStatus = "Switched to '${slot.name}'."
                                                                }
                                                            }
                                                        }
                                                    }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                                                ) { Text("Load") }
                                                TextButton(
                                                    onClick = { appContainer.multiQueueManager.deleteSlot(slot.id) }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                                                ) { Text("Delete") }
                                            }
                                        }
                                    }
                                }
                                if (queueStatus != null) {
                                    Text(
                                        text = queueStatus!!,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = LocalVinylDynamicAccent.current,
                                        fontWeight = FontWeight.Medium
                                    )
                                }

                            }

                            // =========================================================================
                            // 3 · APPEARANCE & EXPERIENCE
                            // =========================================================================
                            SettingsPage.CAT_APPEARANCE -> {
                                val items = listOf(
                                    SettingsNavItem(Icons.Default.Palette, "Theme & Display", "${when (settings.themeMode) { ThemeMode.LIGHT -> "Light"; ThemeMode.DARK -> "Dark"; ThemeMode.AMOLED -> "AMOLED"; ThemeMode.SYSTEM -> "System" }} · ${settings.glassSurfaceStyle.label} · ${if (settings.highRefreshRate) "Peak Refresh Rate" else "Standard Refresh"}") { currentPage = SettingsPage.APPEARANCE_THEME },
                                    SettingsNavItem(Icons.Default.FontDownload, "Typography", "Title: ${settings.titleFont.label} · Body: ${settings.uiTextFont.label}") { currentPage = SettingsPage.APPEARANCE_TYPOGRAPHY },
                                    SettingsNavItem(Icons.Default.Vibration, "Motion & Player Visuals", "${if (settings.reducedMotion) "Reduced Motion" else "${(settings.animationIntensity.coerceIn(0f, 1f) * 100).roundToInt()}% intensity"} · Sleeve behavior") { currentPage = SettingsPage.APPEARANCE_MOTION },
                                    SettingsNavItem(Icons.Default.Home, "Home Screen", "${settings.heroCarouselStyle.title} · ${settings.heroCarouselMode.title}") { currentPage = SettingsPage.APPEARANCE_HOME },
                                    SettingsNavItem(Icons.Default.ViewCarousel, "Navigation & Startup", "${settings.navBarTabs.size} tabs · Opens on ${settings.startupScreen.title}") { currentPage = SettingsPage.APPEARANCE_NAV_STARTUP }
                                )
                                SettingsCategoryMenu(
                                    items = items,
                                    useTwoColumns = settingsAdaptive.useNavRail || settingsAdaptive.isTabletPortrait,
                                    columnGap = if (settingsAdaptive.isHorizontalFoldable) settingsAdaptive.effectiveHingeGapDp else 12.dp
                                )
                            }

                            // 3.1 Theme & Display
                            SettingsPage.APPEARANCE_THEME -> {
                                SettingsSectionHeading("Theme")
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.horizontalScroll(rememberScrollState())
                                ) {
                                    ThemeMode.entries.forEach { mode ->
                                        val label = if (mode == ThemeMode.AMOLED) "AMOLED" else mode.name.lowercase().replaceFirstChar { it.uppercase() }
                                        FilterChip(
                                            selected = settings.themeMode == mode,
                                            onClick = { onThemeModeChanged(mode) },
                                            label = { Text(label) }
                                        )
                                    }
                                }
                                SettingsSectionHeading("Glass & Floating Surfaces")
                                Text(
                                    text = settings.glassSurfaceStyle.subtitle + " (only affects floating glass elements, not the main UI theme).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.horizontalScroll(rememberScrollState())
                                ) {
                                    GlassSurfaceStyle.entries.forEach { style ->
                                        FilterChip(
                                            selected = settings.glassSurfaceStyle == style,
                                            onClick = { onGlassSurfaceStyleChanged(style) },
                                            label = { Text(style.label) }
                                        )
                                    }
                                }
                                ToggleRow(
                                    title = "Consistent High Refresh Rate",
                                    subtitle = "Lock your display's peak refresh rate (120 Hz / 144 Hz / 90 Hz) app-wide",
                                    checked = settings.highRefreshRate,
                                    onCheckedChange = onHighRefreshRateChanged
                                )

                            }

                            // 3.2 Typography
                            SettingsPage.APPEARANCE_TYPOGRAPHY -> {
                                SettingsGroupedSection {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "LIVE PREVIEW",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "Library & Headings",
                                            style = MaterialTheme.typography.headlineMedium.copy(fontFamily = settings.titleFont.toFontFamily())
                                        )
                                        Text(
                                            text = "Bohemian Rhapsody",
                                            style = MaterialTheme.typography.titleLarge.copy(fontFamily = settings.songTitleFont.toFontFamily())
                                        )
                                        Text(
                                            text = "Queen · A Night at the Opera · FLAC 24-bit",
                                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = settings.subtitleFont.toFontFamily()),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "Controls, menus, and general interface text",
                                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = settings.uiTextFont.toFontFamily())
                                        )
                                        Text(
                                            text = "“Is this the real life? Is this just fantasy?”",
                                            style = MaterialTheme.typography.bodyLarge.copy(fontFamily = settings.lyricsFont.toFontFamily()),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                FontRolePickerRow(
                                    label = "Apply to All Areas",
                                    selected = if (setOf(settings.titleFont, settings.subtitleFont, settings.songTitleFont, settings.uiTextFont, settings.lyricsFont).size == 1) settings.titleFont else null,
                                    onSelect = onAllFontsChanged
                                )
                                FontRolePickerRow("Titles & Headings", settings.titleFont, onTitleFontChanged)
                                FontRolePickerRow("Song Titles", settings.songTitleFont, onSongTitleFontChanged)
                                FontRolePickerRow("Subtitles & Artists", settings.subtitleFont, onSubtitleFontChanged)
                                FontRolePickerRow("UI & Body Text", settings.uiTextFont, onUiTextFontChanged)
                                FontRolePickerRow("Lyrics Text", settings.lyricsFont, onLyricsFontChanged)

                            }

                            // 3.3 Motion & Player Visuals
                            SettingsPage.APPEARANCE_MOTION -> {
                                SettingsSectionHeading("Motion")
                                ToggleRow(
                                    title = "Reduced Motion",
                                    subtitle = "Minimize record spinning, motion blur, and sleeve rummaging",
                                    checked = settings.reducedMotion,
                                    onCheckedChange = onReducedMotionChanged
                                )
                                val clampedIntensity = settings.animationIntensity.coerceIn(0f, 1f)
                                Text("Animation Intensity (${(clampedIntensity * 100).roundToInt()}%)", style = MaterialTheme.typography.titleMedium)
                                VinChordSlider(
                                    value = clampedIntensity,
                                    onValueChange = { onAnimationIntensityChanged(it.coerceIn(0f, 1f)) },
                                    valueRange = 0f..1f
                                )
                                ToggleRow(
                                    title = "3D Depth Parallax",
                                    subtitle = "Subtle GPU gyroscope depth on artwork & floating glass (paused in Reduced Motion)",
                                    checked = settings.parallaxDepthEnabled && !settings.reducedMotion,
                                    onCheckedChange = onParallaxDepthChanged
                                )
                                SettingsSectionHeading("Player Stage & Discs")
                                val rawStageAccent = LocalVinylDynamicAccent.current
                                val isStageLight = MaterialTheme.colorScheme.surface.luminance() > 0.5f
                                val stageAccent = if (isStageLight && rawStageAccent.luminance() > 0.48f) {
                                    lerp(rawStageAccent, MaterialTheme.colorScheme.onSurface, 0.44f)
                                } else {
                                    rawStageAccent
                                }
                                Text("Player Stage Theme", style = MaterialTheme.typography.titleMedium)
                                SettingsGroupedSection {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        PlayerStageTheme.entries.forEach { stage ->
                                            val selected = settings.playerStageTheme == stage
                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = if (selected) stageAccent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                                border = BorderStroke(
                                                    width = if (selected) 1.2.dp else 0.75.dp,
                                                    color = if (selected) stageAccent.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                                                ),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 3.dp)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .clickable { onPlayerStageThemeChanged(stage) }
                                            ) {
                                                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                                                    Text(
                                                        text = stage.label,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                                        color = if (selected) stageAccent else MaterialTheme.colorScheme.onSurface
                                                    )
                                                    Text(
                                                        text = stage.subtitle,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                Text("Disc Material", style = MaterialTheme.typography.titleMedium)
                                SettingsGroupedSection {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        DiscMaterial.entries.forEach { mat ->
                                            val selected = settings.discMaterial == mat
                                            val swatchColor = when (mat) {
                                                DiscMaterial.OBSIDIAN_VINYL -> Color(0xFF141418)
                                                DiscMaterial.ALBUM_WAX -> rawStageAccent
                                                DiscMaterial.SPLATTER_PRESSING -> lerp(rawStageAccent, Color(0xFF141418), 0.35f)
                                                DiscMaterial.SILVER_CD -> Color(0xFFCBD5E1)
                                                DiscMaterial.GOLD_RECORD -> Color(0xFFD97706)
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = if (selected) stageAccent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                                border = BorderStroke(
                                                    width = if (selected) 1.2.dp else 0.75.dp,
                                                    color = if (selected) stageAccent.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                                                ),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 3.dp)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .clickable { onDiscMaterialChanged(mat) }
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(22.dp)
                                                            .clip(CircleShape)
                                                            .background(swatchColor)
                                                    )
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = mat.label,
                                                            style = MaterialTheme.typography.titleSmall,
                                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                                            color = if (selected) stageAccent else MaterialTheme.colorScheme.onSurface
                                                        )
                                                        Text(
                                                            text = mat.subtitle,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                Text("Pause Sleeve Behavior", style = MaterialTheme.typography.titleMedium)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = settings.pauseBehavior == PauseBehavior.FULLY_INSERT,
                                        onClick = { onPauseBehaviorChanged(PauseBehavior.FULLY_INSERT) },
                                        label = { Text("Insert Fully") }
                                    )
                                    FilterChip(
                                        selected = settings.pauseBehavior == PauseBehavior.PARTIALLY_EXPOSED,
                                        onClick = { onPauseBehaviorChanged(PauseBehavior.PARTIALLY_EXPOSED) },
                                        label = { Text("Leave Partially Out") }
                                    )
                                }
                            }

                            // 3.4 Home Screen
                            SettingsPage.APPEARANCE_HOME -> {
                                Text(
                                    text = "Home Hero Carousel",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Choose what appears in the top vinyl Hero carousel on your Home screen (default: Recently Played).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    HeroCarouselMode.entries.forEach { mode ->
                                        val selected = settings.heroCarouselMode == mode
                                        Surface(
                                            onClick = { onHeroCarouselModeChanged(mode) },
                                            shape = RoundedCornerShape(12.dp),
                                            color = if (selected) LocalVinylDynamicAccent.current.copy(alpha = 0.16f)
                                            else MaterialTheme.colorScheme.surfaceVariant,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = mode.title,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                        color = if (selected) LocalVinylDynamicAccent.current else MaterialTheme.colorScheme.onSurface
                                                    )
                                                    Text(
                                                        text = mode.subtitle,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                if (selected) {
                                                    Text(
                                                        text = "Active",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = LocalVinylDynamicAccent.current
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                if (settings.heroCarouselMode == HeroCarouselMode.PINNED_PLAYLIST && playlists.isNotEmpty()) {
                                    Text(
                                        text = "Pinned Hero Playlist",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        playlists.forEach { pl ->
                                            val pinned = pl.id == settings.heroPinnedPlaylistId
                                            Surface(
                                                onClick = { onHeroPinnedPlaylistChanged(pl.id) },
                                                shape = RoundedCornerShape(10.dp),
                                                color = if (pinned) LocalVinylDynamicAccent.current.copy(alpha = 0.16f)
                                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    text = if (pinned) "${pl.name}  ✓" else pl.name,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = if (pinned) FontWeight.SemiBold else FontWeight.Normal,
                                                    color = if (pinned) LocalVinylDynamicAccent.current else MaterialTheme.colorScheme.onSurface,
                                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                Text(
                                    text = "Hero Carousel Look",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Customize the visual presentation and backdrop of the Home Hero Carousel.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    HeroCarouselStyle.entries.forEach { style ->
                                        val selected = settings.heroCarouselStyle == style
                                        Surface(
                                            onClick = { onHeroCarouselStyleChanged(style) },
                                            shape = RoundedCornerShape(12.dp),
                                            color = if (selected) LocalVinylDynamicAccent.current.copy(alpha = 0.16f)
                                            else MaterialTheme.colorScheme.surfaceVariant,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = style.title,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                        color = if (selected) LocalVinylDynamicAccent.current else MaterialTheme.colorScheme.onSurface
                                                    )
                                                    Text(
                                                        text = style.subtitle,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                if (selected) {
                                                    Text(
                                                        text = "Active",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = LocalVinylDynamicAccent.current
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                ToggleRow(
                                    title = "Auto-Slide Hero Carousel",
                                    subtitle = "Automatically advance featured tracks every few seconds (pauses while swiping)",
                                    checked = settings.heroCarouselAutoSlide,
                                    onCheckedChange = onHeroCarouselAutoSlideChanged
                                )
                                ToggleRow(
                                    title = "Listening Journey Banners",
                                    subtitle = "Show editorial banners for Most Played, Rediscover, Listening Journey & For You",
                                    checked = settings.showListeningJourneyBanners,
                                    onCheckedChange = onShowListeningJourneyBannersChanged
                                )
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                Text(
                                    text = "Home Shelves",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Toggle shelves and drag handles to reorder sections on the Home screen.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                val rowPitchPx = with(LocalDensity.current) { 64.dp.toPx() }
                                val liveHomeCats = remember { mutableStateListOf<HomeCategory>() }
                                val homeReorderState = rememberVinylColumnReorderState(
                                    itemCount = liveHomeCats.size,
                                    rowPitchPx = rowPitchPx,
                                    onMove = { from, to ->
                                        if (from in liveHomeCats.indices && to in liveHomeCats.indices && from != to) {
                                            val moved = liveHomeCats.removeAt(from)
                                            liveHomeCats.add(to, moved)
                                        }
                                    },
                                    onDragEnd = { onHomeCategoriesChanged(liveHomeCats.toList()) }
                                )
                                LaunchedEffect(settings.homeCategories, homeReorderState.draggingKey) {
                                    if (homeReorderState.draggingKey == null) {
                                        liveHomeCats.clear()
                                        liveHomeCats.addAll(settings.homeCategories)
                                    }
                                }
                                val disabledHomeCats = remember(settings.homeCategories) {
                                    HomeCategory.entries.filter { it !in settings.homeCategories }
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    liveHomeCats.forEachIndexed { idx, cat ->
                                        key("home_cat_${cat.name}") {
                                            val itemKey = "home_cat_${cat.name}"
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = MaterialTheme.colorScheme.surfaceVariant,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .vinylColumnReorderableRow(homeReorderState, itemKey)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Checkbox(
                                                        checked = true,
                                                        onCheckedChange = { checked ->
                                                            if (!checked && liveHomeCats.size > 1) {
                                                                val next = liveHomeCats.toMutableList().apply { remove(cat) }
                                                                onHomeCategoriesChanged(next)
                                                            }
                                                        }
                                                    )
                                                    Text(cat.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                                    if (liveHomeCats.size > 1) {
                                                        VinylColumnDragHandle(
                                                            state = homeReorderState,
                                                            itemKey = itemKey,
                                                            currentIndex = idx
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    disabledHomeCats.forEach { cat ->
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.60f),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Checkbox(
                                                    checked = false,
                                                    onCheckedChange = { checked ->
                                                        if (checked) {
                                                            onHomeCategoriesChanged(settings.homeCategories + cat)
                                                        }
                                                    }
                                                )
                                                Text(
                                                    text = cat.title,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                    }
                                }

                            }

                            // 3.5 Navigation & Startup
                            SettingsPage.APPEARANCE_NAV_STARTUP -> {
                                ToggleRow(
                                    title = "Auto-hide Navigation Bar",
                                    subtitle = "Slide the navigation bar off-screen while scrolling down",
                                    checked = settings.autoHideNavBar,
                                    onCheckedChange = onAutoHideNavBarChanged
                                )
                                SettingsSectionHeading("Bottom Navigation Tabs")
                                Text(
                                    text = "Home (first) and Settings (last) stay pinned. Drag handles to reorder middle tabs.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                val rowPitchPx = with(LocalDensity.current) { 64.dp.toPx() }
                                val middleEnabled = remember(settings.navBarTabs) {
                                    settings.navBarTabs.filter { it != NavTabType.HOME && it != NavTabType.SETTINGS }
                                }
                                val liveMiddleTabs = remember { mutableStateListOf<NavTabType>() }
                                val navReorderState = rememberVinylColumnReorderState(
                                    itemCount = liveMiddleTabs.size,
                                    rowPitchPx = rowPitchPx,
                                    onMove = { from, to ->
                                        if (from in liveMiddleTabs.indices && to in liveMiddleTabs.indices && from != to) {
                                            val moved = liveMiddleTabs.removeAt(from)
                                            liveMiddleTabs.add(to, moved)
                                        }
                                    },
                                    onDragEnd = {
                                        onNavBarTabsChanged(listOf(NavTabType.HOME) + liveMiddleTabs.toList() + listOf(NavTabType.SETTINGS))
                                    }
                                )
                                LaunchedEffect(middleEnabled, navReorderState.draggingKey) {
                                    if (navReorderState.draggingKey == null) {
                                        liveMiddleTabs.clear()
                                        liveMiddleTabs.addAll(middleEnabled)
                                    }
                                }
                                val disabledMiddleTabs = remember(middleEnabled) {
                                    NavTabType.entries.filter { it != NavTabType.HOME && it != NavTabType.SETTINGS && it != NavTabType.SEARCH && it !in middleEnabled }
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Checkbox(checked = true, enabled = false, onCheckedChange = {})
                                            Text("${NavTabType.HOME.title} (Pinned)", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                        }
                                    }
                                    liveMiddleTabs.forEachIndexed { midIdx, tab ->
                                        key("nav_mid_${tab.name}") {
                                            val itemKey = "nav_mid_${tab.name}"
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = MaterialTheme.colorScheme.surfaceVariant,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .vinylColumnReorderableRow(navReorderState, itemKey)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Checkbox(
                                                        checked = true,
                                                        onCheckedChange = { checked ->
                                                            if (!checked) {
                                                                val nextMid = liveMiddleTabs.toMutableList().apply { remove(tab) }
                                                                onNavBarTabsChanged(listOf(NavTabType.HOME) + nextMid + listOf(NavTabType.SETTINGS))
                                                            }
                                                        }
                                                    )
                                                    Text(tab.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                                    if (liveMiddleTabs.size > 1) {
                                                        VinylColumnDragHandle(
                                                            state = navReorderState,
                                                            itemKey = itemKey,
                                                            currentIndex = midIdx
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    disabledMiddleTabs.forEach { tab ->
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.60f),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Checkbox(
                                                    checked = false,
                                                    enabled = middleEnabled.size < 3,
                                                    onCheckedChange = { checked ->
                                                        if (checked && middleEnabled.size < 3) {
                                                            val nextMid = middleEnabled + tab
                                                            onNavBarTabsChanged(listOf(NavTabType.HOME) + nextMid + listOf(NavTabType.SETTINGS))
                                                        }
                                                    }
                                                )
                                                Text(
                                                    text = tab.title,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Checkbox(checked = true, enabled = false, onCheckedChange = {})
                                            Text("${NavTabType.SETTINGS.title} (Pinned)", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                        }
                                    }
                                }

                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                                SettingsSectionHeading("Default Startup Screen")
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    StartupScreen.entries.forEach { screen ->
                                        FilterChip(
                                            selected = settings.startupScreen == screen,
                                            onClick = { onStartupScreenChanged(screen) },
                                            label = { Text(screen.title, maxLines = 1) }
                                        )
                                    }
                                }
                            }

                            // =========================================================================
                            // 4 · MUSIC LIBRARY
                            // =========================================================================
                            SettingsPage.CAT_LIBRARY -> {
                                val items = listOf(
                                    SettingsNavItem(Icons.Default.Folder, "Local Folders & Scanning", "${settings.safFolderUris.size} folder(s) · Scan & filters") { currentPage = SettingsPage.LIBRARY_LOCAL },
                                    SettingsNavItem(Icons.Default.CloudQueue, "Cloud & Remote Servers", "${settings.cloudServers.size} server(s) · OpenSubsonic, Jellyfin & WebDAV") { currentPage = SettingsPage.LIBRARY_CLOUD },
                                    SettingsNavItem(Icons.Default.Fingerprint, "Metadata & Identification", if (settings.onlineMetadataEnabled) "Online lookup on · AcoustID" else "Offline tags · AcoustID") { currentPage = SettingsPage.LIBRARY_METADATA }
                                )
                                SettingsCategoryMenu(
                                    items = items,
                                    useTwoColumns = settingsAdaptive.useNavRail || settingsAdaptive.isTabletPortrait,
                                    columnGap = if (settingsAdaptive.isHorizontalFoldable) settingsAdaptive.effectiveHingeGapDp else 12.dp
                                )
                            }

                            // 4.1 Local Folders & Scanning
                            SettingsPage.LIBRARY_LOCAL -> {
                                SettingsSectionHeading("Folders")
                                OutlinedButton(onClick = onAddSafFolder, modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)) {
                                    Text("Add Music Folder (${settings.safFolderUris.size} linked)")
                                }
                                if (settings.safFolderUris.isEmpty()) {
                                    SettingsInfoBanner("No custom folders added yet. Add specific folders via Android Storage Access Framework, or scan whole storage below.")
                                } else {
                                    SettingsGroupedSection {
                                        settings.safFolderUris.forEachIndexed { idx, uriStr ->
                                            val label = runCatching {
                                                Uri.parse(uriStr).lastPathSegment?.substringAfterLast(':') ?: uriStr
                                            }.getOrDefault(uriStr)
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                                IconButton(onClick = { onRemoveSafFolder(uriStr) }, modifier = Modifier.size(28.dp).vinylBouncyTouch(pressedScale = 0.88f)) {
                                                    Icon(Icons.Default.Close, contentDescription = "Remove folder", modifier = Modifier.size(16.dp))
                                                }
                                            }
                                            if (idx < settings.safFolderUris.size - 1) SettingsRowDivider()
                                        }
                                    }
                                }
                                OutlinedButton(onClick = { currentPage = SettingsPage.DATA_PERMISSIONS }, modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)) {
                                    Text("Manage Folder & Background Access")
                                }

                                SettingsSectionHeading("Scan")
                                OutlinedButton(onClick = onScanSelectedFolders, modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)) {
                                    Text(if (settings.safFolderUris.isNotEmpty()) "Scan Selected Folders" else "Rescan Library")
                                }
                                OutlinedButton(onClick = onScanWholeStorage, modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)) {
                                    Text("Scan Whole Android Storage (Skip Already Added)")
                                }
                                SettingsInfoBanner("VinChord deduplicates tracks across SAF folders and MediaStore automatically so albums never appear twice.")

                                SettingsSectionHeading("Filters")
                                ToggleRow(
                                    title = "Skip tracks shorter than 60 seconds",
                                    subtitle = "Exclude short clips, ringtones, and voice notes under 1 minute",
                                    checked = settings.skipShortTracks,
                                    onCheckedChange = onSkipShortTracksChanged
                                )
                            }

                            // 4.2 Cloud & Remote Servers
                            SettingsPage.LIBRARY_CLOUD -> {
                                if (cloudMusicManager != null) {
                                    CloudSettingsPage(
                                        servers = settings.cloudServers,
                                        cellularQuality = settings.cloudCellularQuality,
                                        cloudMusicManager = cloudMusicManager,
                                        onSaveServers = onSaveCloudServers,
                                        onChangeCellularQuality = onChangeCloudCellularQuality
                                    )
                                }
                                SettingsInfoBanner("Planned connectors: Plex, Dropbox, OneDrive, and SMB remain on the roadmap. OpenSubsonic / Navidrome, Jellyfin, and WebDAV are live above.")
                            }

                            // 4.3 Metadata & Identification
                            SettingsPage.LIBRARY_METADATA -> {
                                ToggleRow(
                                    title = "Online Metadata & Artwork Lookup",
                                    subtitle = "Allow lookups on iTunes, Deezer & MusicBrainz inside Track Studio",
                                    checked = settings.onlineMetadataEnabled,
                                    onCheckedChange = onOnlineMetadataChanged
                                )
                                ToggleRow(
                                    title = "Audio Fingerprint Upload Consent",
                                    subtitle = "Required before sending a short audio snippet for online recognition",
                                    checked = settings.fingerprintConsentGiven,
                                    onCheckedChange = onFingerprintConsentChanged
                                )
                                FluidCursorOutlinedTextField(
                                    value = acoustKeyDraft,
                                    onValueChange = { acoustKeyDraft = it },
                                    label = { Text("Optional AcoustID API Key") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedButton(
                                    onClick = { onAcoustIdKeySaved(acoustKeyDraft.trim()) },
                                    modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)
                                ) {
                                    Text("Save AcoustID Key")
                                }
                            }

                            // =========================================================================
                            // 5 · LYRICS & TRANSLATION
                            // =========================================================================
                            SettingsPage.CAT_LYRICS -> {
                                val items = listOf(
                                    SettingsNavItem(
                                        Icons.Default.Lyrics,
                                        "Lyrics Customization",
                                        "${settings.lyricsAnimationStyle.label} · ${settings.lyricsColorMode.label} · ${settings.lyricsAlignment.label}"
                                    ) { currentPage = SettingsPage.LYRICS_CUSTOMIZATION },
                                    SettingsNavItem(Icons.Default.Lyrics, "Lyrics Sources", if (settings.onlineLyricsEnabled) "Online providers & priority order" else "Local tags & sidecars only") { currentPage = SettingsPage.LYRICS_SOURCES },
                                    SettingsNavItem(Icons.Default.Translate, "Translation & Romanization", "${settings.preferredTranslationLanguage.uppercase()} · ${if (settings.autoTranslateLyrics) "Auto-translate On" else "On-demand"}") { currentPage = SettingsPage.LYRICS_TRANSLATION },
                                    SettingsNavItem(Icons.Default.Translate, "Offline Language Packs", "Download or remove ~30 MB ML Kit language packs") { currentPage = SettingsPage.LYRICS_LANGUAGE_PACKS }
                                )
                                SettingsCategoryMenu(
                                    items = items,
                                    useTwoColumns = settingsAdaptive.useNavRail || settingsAdaptive.isTabletPortrait,
                                    columnGap = if (settingsAdaptive.isHorizontalFoldable) settingsAdaptive.effectiveHingeGapDp else 12.dp
                                )
                            }

                            // 5.0 Lyrics Customization
                            SettingsPage.LYRICS_CUSTOMIZATION -> {
                                val rawCustomAccent = LocalVinylDynamicAccent.current
                                val isLightSurface = MaterialTheme.colorScheme.surface.luminance() > 0.5f
                                val customAccent = if (isLightSurface && rawCustomAccent.luminance() > 0.48f) {
                                    lerp(rawCustomAccent, MaterialTheme.colorScheme.onSurface, 0.44f)
                                } else {
                                    rawCustomAccent
                                }
                                SettingsSectionHeading("Lyrics Display Mode")
                                SettingsGroupedSection {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text(
                                            text = "Switch between classic scrolling lines, neon wireframes, poster stacks, or particle/matrix swarms.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                        LyricsDisplayMode.entries.forEach { mode ->
                                            val selected = settings.lyricsDisplayMode == mode
                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = if (selected) customAccent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                                border = BorderStroke(
                                                    width = if (selected) 1.2.dp else 0.75.dp,
                                                    color = if (selected) customAccent.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                                                ),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 3.dp)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .clickable { onLyricsDisplayModeChanged(mode) }
                                            ) {
                                                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                                                    Text(
                                                        text = mode.label,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                                        color = if (selected) customAccent else MaterialTheme.colorScheme.onSurface
                                                    )
                                                    Text(
                                                        text = mode.subtitle,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                SettingsSectionHeading("Animation Style")
                                SettingsGroupedSection {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = "Choose how active lyrics animate during playback.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    LyricsAnimationStyle.entries.forEach { style ->
                                        val selected = settings.lyricsAnimationStyle == style
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = if (selected) customAccent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                            border = BorderStroke(
                                                width = if (selected) 1.2.dp else 0.75.dp,
                                                color = if (selected) customAccent.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 3.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .clickable { onLyricsAnimationStyleChanged(style) }
                                        ) {
                                            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                                                Text(
                                                    text = style.label,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                                    color = if (selected) customAccent else MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = style.subtitle,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                    }
                                }

                                SettingsSectionHeading("Lyrics Color & Live Sweep")
                                SettingsGroupedSection {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                    LyricsColorMode.entries.forEach { mode ->
                                        val selected = settings.lyricsColorMode == mode
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = if (selected) customAccent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                            border = BorderStroke(
                                                width = if (selected) 1.2.dp else 0.75.dp,
                                                color = if (selected) customAccent.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 3.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .clickable { onLyricsColorModeChanged(mode) }
                                        ) {
                                            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                                                Text(
                                                    text = mode.label,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                                    color = if (selected) customAccent else MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = mode.subtitle,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                    }
                                }

                                SettingsSectionHeading("Color Combinations (Tonal & Sweep)")
                                SettingsGroupedSection {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        LyricsColorPalette.entries.forEach { palette ->
                                            val selected = settings.lyricsColorPalette == palette
                                            val swatches = when (palette) {
                                                LyricsColorPalette.ALBUM_TONAL -> listOf(
                                                    lerp(rawCustomAccent, Color.White, 0.52f),
                                                    rawCustomAccent,
                                                    lerp(rawCustomAccent, Color(0xFF14110F), 0.32f)
                                                )
                                                LyricsColorPalette.SOLAR_GOLD -> listOf(Color(0xFFFFF4C2), Color(0xFFFFD54F), Color(0xFFFFA726))
                                                LyricsColorPalette.OCEAN_MIST -> listOf(Color(0xFFCFFAFE), Color(0xFF67E8F9), Color(0xFF38BDF8))
                                                LyricsColorPalette.ROSE_VELVET -> listOf(Color(0xFFFFE4E6), Color(0xFFFDA4AF), Color(0xFFFB7185))
                                                LyricsColorPalette.EMERALD_GLOW -> listOf(Color(0xFFD1FAE5), Color(0xFF6EE7B7), Color(0xFF34D399))
                                                LyricsColorPalette.VIOLET_DUSK -> listOf(Color(0xFFEDE9FE), Color(0xFFC4B5FD), Color(0xFFA78BFA))
                                                LyricsColorPalette.SPECTRUM -> listOf(Color(0xFFF472B6), Color(0xFF60A5FA), Color(0xFF34D399))
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = if (selected) customAccent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                                border = BorderStroke(
                                                    width = if (selected) 1.2.dp else 0.75.dp,
                                                    color = if (selected) customAccent.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                                                ),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 3.dp)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .clickable { onLyricsColorPaletteChanged(palette) }
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = palette.label,
                                                            style = MaterialTheme.typography.titleSmall,
                                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                                            color = if (selected) customAccent else MaterialTheme.colorScheme.onSurface
                                                        )
                                                        Text(
                                                            text = palette.subtitle,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                                        swatches.forEach { dotColor ->
                                                            Box(
                                                                modifier = Modifier
                                                                    .size(14.dp)
                                                                    .clip(CircleShape)
                                                                    .background(dotColor)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                SettingsSectionHeading("Text Alignment")
                                SettingsGroupedSection {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        LyricsAlignment.entries.forEach { align ->
                                            val selected = settings.lyricsAlignment == align
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = if (selected) customAccent.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                                border = BorderStroke(
                                                    width = if (selected) 1.2.dp else 0.75.dp,
                                                    color = if (selected) customAccent.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .clickable { onLyricsAlignmentChanged(align) }
                                            ) {
                                                Box(
                                                    modifier = Modifier.padding(vertical = 10.dp),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = align.label,
                                                        style = MaterialTheme.typography.labelLarge,
                                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                        color = if (selected) customAccent else MaterialTheme.colorScheme.onSurface
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    }
                                }

                                SettingsSectionHeading("Lyrics Background & Blur")
                                SettingsGroupedSection {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                    LyricsBackgroundStyle.entries.forEach { bg ->
                                        val selected = settings.lyricsBackgroundStyle == bg
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = if (selected) customAccent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                            border = BorderStroke(
                                                width = if (selected) 1.2.dp else 0.75.dp,
                                                color = if (selected) customAccent.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 3.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .clickable { onLyricsBackgroundStyleChanged(bg) }
                                        ) {
                                            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                                                Text(
                                                    text = bg.label,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                                    color = if (selected) customAccent else MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = bg.subtitle,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                    if (settings.lyricsBackgroundStyle != LyricsBackgroundStyle.SIMPLE) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        ToggleRow(
                                            title = "Blur Inactive Lyrics",
                                            subtitle = "Soft depth-of-field blur on past & upcoming lines",
                                            checked = settings.lyricsBlurInactive,
                                            onCheckedChange = onLyricsBlurInactiveChanged
                                        )
                                    }
                                    }
                                }
                            }

                            // 5.1 Lyrics Sources
                            SettingsPage.LYRICS_SOURCES -> {
                                LyricsProvidersSettingsPage(
                                    providerSettings = LyricsProviderSettings(
                                        onlineLyricsEnabled = settings.onlineLyricsEnabled,
                                        enabledOrder = settings.lyricsProviderOrder,
                                        disabledIds = settings.disabledLyricsProviders
                                    ),
                                    onOnlineLyricsEnabledChanged = onOnlineLyricsChanged,
                                    onProviderSettingsChanged = onLyricsProvidersChanged
                                )

                            }

                            // 5.2 Translation & Romanization
                            SettingsPage.LYRICS_TRANSLATION -> {
                                val appContainer = (settingsContext.applicationContext as VinChordApplication).container
                                LanguageSettingsPage(
                                    preferredLanguageCode = settings.preferredTranslationLanguage,
                                    autoTranslateLyrics = settings.autoTranslateLyrics,
                                    autoRomanizeLyrics = settings.autoRomanizeLyrics,
                                    aiConfig = AiTranslationConfig(
                                        provider = settings.aiTranslationProvider,
                                        apiKey = settings.aiTranslationApiKey,
                                        model = settings.aiTranslationModel,
                                        customBaseUrl = settings.aiTranslationCustomBaseUrl,
                                        style = settings.lyricsTranslationStyle
                                    ),
                                    translationManager = appContainer.lyricsTranslationManager,
                                    onSelectPreferredLanguage = onPreferredTranslationLanguageChanged,
                                    onToggleAutoTranslate = onAutoTranslateLyricsChanged,
                                    onToggleAutoRomanize = onAutoRomanizeLyricsChanged,
                                    onSaveAiConfig = onSaveAiTranslationConfig,
                                    onOpenOfflinePacks = { currentPage = SettingsPage.LYRICS_LANGUAGE_PACKS }
                                )
                            }

                            // 5.3 Offline Language Packs
                            SettingsPage.LYRICS_LANGUAGE_PACKS -> {
                                val appContainer = (settingsContext.applicationContext as VinChordApplication).container
                                OfflineLanguagePacksPage(
                                    preferredLanguageCode = settings.preferredTranslationLanguage,
                                    translationManager = appContainer.lyricsTranslationManager,
                                    onSelectPreferredLanguage = onPreferredTranslationLanguageChanged
                                )
                            }

                            // =========================================================================
                            // 6 · ACCOUNTS & DATA
                            // =========================================================================
                            SettingsPage.CAT_DATA -> {
                                val items = listOf(
                                    SettingsNavItem(Icons.Default.CloudQueue, "Scrobbling", "ListenBrainz & Last.fm with offline queue") { currentPage = SettingsPage.DATA_SCROBBLING },
                                    SettingsNavItem(Icons.Default.LibraryMusic, "Backup & Restore", "Export/restore .vinbackup & .m3u / .m3u8 playlists") { currentPage = SettingsPage.DATA_BACKUP },
                                    SettingsNavItem(Icons.Default.DeleteOutline, "Cache & Storage", "Clear lyrics & translation/romanization caches") { currentPage = SettingsPage.DATA_CACHE },
                                    SettingsNavItem(Icons.Default.Security, "Permissions & Background Access", "Battery optimization, storage folders & USB access") { currentPage = SettingsPage.DATA_PERMISSIONS }
                                )
                                SettingsCategoryMenu(
                                    items = items,
                                    useTwoColumns = settingsAdaptive.useNavRail || settingsAdaptive.isTabletPortrait,
                                    columnGap = if (settingsAdaptive.isHorizontalFoldable) settingsAdaptive.effectiveHingeGapDp else 12.dp
                                )
                            }

                            // 6.1 Scrobbling
                            SettingsPage.DATA_SCROBBLING -> {
                                val appContainer = (settingsContext.applicationContext as VinChordApplication).container
                                val scrobbleState by appContainer.scrobbleManager.uiState.collectAsStateWithLifecycle()
                                var lbEnabled by remember(scrobbleState.config.listenBrainzEnabled) { mutableStateOf(scrobbleState.config.listenBrainzEnabled) }
                                var lbToken by remember(scrobbleState.config.listenBrainzToken) { mutableStateOf(scrobbleState.config.listenBrainzToken) }
                                var lfmEnabled by remember(scrobbleState.config.lastFmEnabled) { mutableStateOf(scrobbleState.config.lastFmEnabled) }
                                var lfmKey by remember(scrobbleState.config.lastFmApiKey) { mutableStateOf(scrobbleState.config.lastFmApiKey) }
                                var lfmSecret by remember(scrobbleState.config.lastFmApiSecret) { mutableStateOf(scrobbleState.config.lastFmApiSecret) }
                                var lfmSession by remember(scrobbleState.config.lastFmSessionKey) { mutableStateOf(scrobbleState.config.lastFmSessionKey) }

                                SettingsInfoBanner("Status: ${scrobbleState.lastStatus} · Offline queue: ${scrobbleState.queuedCount} pending listen(s). Keys are stored strictly locally in private app storage and sent only over HTTPS to ListenBrainz / Last.fm.")

                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        ToggleRow(
                                            title = "ListenBrainz Scrobbling",
                                            subtitle = "Open-source MusicBrainz listen history (requires User Token)",
                                            checked = lbEnabled,
                                            onCheckedChange = { lbEnabled = it }
                                        )
                                        if (lbEnabled) {
                                            FluidCursorOutlinedTextField(
                                                value = lbToken,
                                                onValueChange = { lbToken = it },
                                                label = { Text("ListenBrainz User Token") },
                                                visualTransformation = PasswordVisualTransformation(),
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        ToggleRow(
                                            title = "Last.fm Scrobbling",
                                            subtitle = "Standard Last.fm API 2.0 scrobbling with MD5 signing",
                                            checked = lfmEnabled,
                                            onCheckedChange = { lfmEnabled = it }
                                        )
                                        if (lfmEnabled) {
                                            FluidCursorOutlinedTextField(
                                                value = lfmKey,
                                                onValueChange = { lfmKey = it },
                                                label = { Text("Last.fm API Key") },
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            FluidCursorOutlinedTextField(
                                                value = lfmSecret,
                                                onValueChange = { lfmSecret = it },
                                                label = { Text("Last.fm API Secret") },
                                                visualTransformation = PasswordVisualTransformation(),
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            FluidCursorOutlinedTextField(
                                                value = lfmSession,
                                                onValueChange = { lfmSession = it },
                                                label = { Text("Last.fm Session Key (sk)") },
                                                visualTransformation = PasswordVisualTransformation(),
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                }

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            appContainer.scrobbleManager.updateConfig(
                                                ScrobbleConfig(
                                                    listenBrainzEnabled = lbEnabled,
                                                    listenBrainzToken = lbToken,
                                                    lastFmEnabled = lfmEnabled,
                                                    lastFmApiKey = lfmKey,
                                                    lastFmApiSecret = lfmSecret,
                                                    lastFmSessionKey = lfmSession
                                                )
                                            )
                                        },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                        modifier = Modifier.weight(1f).vinylBouncyTouch(pressedScale = 0.94f)
                                    ) { Text("Save Settings", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                                    OutlinedButton(
                                        onClick = { appContainer.scrobbleManager.flushOfflineQueueAsync() },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                        modifier = Modifier.weight(1f).vinylBouncyTouch(pressedScale = 0.94f)
                                    ) { Text("Sync Queue (${scrobbleState.queuedCount})", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                                }
                            }

                            // 6.2 Backup & Restore
                            SettingsPage.DATA_BACKUP -> {
                                val backupScope = rememberCoroutineScope()
                                val appContainer = (settingsContext.applicationContext as VinChordApplication).container
                                var backupStatus by remember { mutableStateOf<String?>(null) }

                                val exportBackupLauncher = rememberLauncherForActivityResult(
                                    contract = ActivityResultContracts.CreateDocument("application/json")
                                ) { uri ->
                                    if (uri != null) {
                                        backupScope.launch(Dispatchers.IO) {
                                            val result = runCatching {
                                                val allTracks = appContainer.database.trackDao().getAllSnapshot()
                                                val playlists = appContainer.database.playlistDao().observePlaylists().first()
                                                val plRecords = playlists.map { pl ->
                                                    val tracks = appContainer.database.playlistDao().getTracksForPlaylist(pl.id)
                                                    BackupPlaylistRecord(
                                                        name = pl.name,
                                                        tracks = tracks.map { VinChordBackupCodec.refFromTrack(it) }
                                                    )
                                                }
                                                val stats = allTracks
                                                    .filter { it.isFavourite || it.playCount > 0 }
                                                    .map {
                                                        BackupTrackStatsRecord(
                                                            ref = VinChordBackupCodec.refFromTrack(it),
                                                            isFavourite = it.isFavourite,
                                                            playCount = it.playCount
                                                        )
                                                    }
                                                val eqJson = VinChordBackupCodec.exportCustomEqPresets(
                                                    appContainer.eqStudioRepository.state.value.presets
                                                )
                                                val text = VinChordBackupCodec.encode(
                                                    VinChordBackupPayload(
                                                        playlists = plRecords,
                                                        trackStats = stats,
                                                        customEqPresetsJson = eqJson
                                                    )
                                                )
                                                settingsContext.contentResolver.openOutputStream(uri)?.use { os ->
                                                    os.write(text.toByteArray(Charsets.UTF_8))
                                                }
                                                "Exported ${plRecords.size} playlists, ${stats.size} track stats & ${eqJson.size} custom EQ presets."
                                            }
                                            withContext(Dispatchers.Main) {
                                                backupStatus = result.getOrElse { "Backup export failed: ${it.message}" }
                                            }
                                        }
                                    }
                                }

                                val restoreBackupLauncher = rememberLauncherForActivityResult(
                                    contract = ActivityResultContracts.OpenDocument()
                                ) { uri ->
                                    if (uri != null) {
                                        backupScope.launch(Dispatchers.IO) {
                                            val result = runCatching {
                                                val text = settingsContext.contentResolver.openInputStream(uri)
                                                    ?.bufferedReader()?.use { it.readText() }
                                                    ?: error("Could not read backup file")
                                                val payload = VinChordBackupCodec.decode(text)
                                                    ?: error("Invalid .vinbackup file")
                                                val library = appContainer.database.trackDao().getAllSnapshot()
                                                val plDao = appContainer.database.playlistDao()
                                                var plCount = 0
                                                payload.playlists.forEach { pl ->
                                                    val matched = pl.tracks.mapNotNull {
                                                        VinChordBackupCodec.matchRefToLibrary(it, library)
                                                    }
                                                    if (matched.isNotEmpty()) {
                                                        val newId = plDao.insertPlaylist(PlaylistEntity(name = pl.name))
                                                        matched.forEachIndexed { pos, tr ->
                                                            plDao.addTrackToPlaylist(PlaylistTrackCrossRef(newId, tr.id, pos))
                                                        }
                                                        plCount++
                                                    }
                                                }
                                                var statsCount = 0
                                                payload.trackStats.forEach { st ->
                                                    val tr = VinChordBackupCodec.matchRefToLibrary(st.ref, library) ?: return@forEach
                                                    if (st.isFavourite && !tr.isFavourite) {
                                                        appContainer.database.trackDao().setFavourite(tr.id, true)
                                                    }
                                                    if (st.playCount > tr.playCount) {
                                                        appContainer.database.trackDao().updateTrack(tr.copy(playCount = st.playCount))
                                                    }
                                                    statsCount++
                                                }
                                                var eqCount = 0
                                                payload.customEqPresetsJson.forEach { rawEq ->
                                                    val parsed = EqPresetCodec.importAuto(rawEq.toByteArray(Charsets.UTF_8), "backup.vineq")
                                                    if (parsed is EqImportOutcome.Success) {
                                                        appContainer.eqStudioRepository.commitImportedPreset(parsed.preset, activateImmediately = false)
                                                        eqCount++
                                                    }
                                                }
                                                "Restored $plCount playlists, $statsCount track stats & $eqCount custom EQ presets."
                                            }
                                            withContext(Dispatchers.Main) {
                                                backupStatus = result.getOrElse { "Restore failed: ${it.message}" }
                                            }
                                        }
                                    }
                                }

                                val exportM3uLauncher = rememberLauncherForActivityResult(
                                    contract = ActivityResultContracts.CreateDocument("audio/x-mpegurl")
                                ) { uri ->
                                    if (uri != null) {
                                        backupScope.launch(Dispatchers.IO) {
                                            val result = runCatching {
                                                val tracks = appContainer.database.trackDao().getAllSnapshot()
                                                val favs = tracks.filter { it.isFavourite }.ifEmpty { tracks }
                                                val m3u = PlaylistPortabilityCodec.exportM3u8("VinChord Library", favs)
                                                settingsContext.contentResolver.openOutputStream(uri)?.use { os ->
                                                    os.write(m3u.toByteArray(Charsets.UTF_8))
                                                }
                                                "Exported ${favs.size} tracks to .m3u8 playlist."
                                            }
                                            withContext(Dispatchers.Main) {
                                                backupStatus = result.getOrElse { "M3U8 export failed: ${it.message}" }
                                            }
                                        }
                                    }
                                }

                                val importM3uLauncher = rememberLauncherForActivityResult(
                                    contract = ActivityResultContracts.OpenDocument()
                                ) { uri ->
                                    if (uri != null) {
                                        backupScope.launch(Dispatchers.IO) {
                                            val result = runCatching {
                                                val text = settingsContext.contentResolver.openInputStream(uri)
                                                    ?.bufferedReader()?.use { it.readText() }
                                                    ?: error("Could not read playlist file")
                                                val (parsedName, entries) = PlaylistPortabilityCodec.parseM3u8(text)
                                                val library = appContainer.database.trackDao().getAllSnapshot()
                                                val matched = PlaylistPortabilityCodec.matchEntriesToLibrary(entries, library)
                                                if (matched.isEmpty()) error("No matching tracks found in library")
                                                val plDao = appContainer.database.playlistDao()
                                                val name = parsedName ?: "Imported Playlist"
                                                val newId = plDao.insertPlaylist(PlaylistEntity(name = name))
                                                matched.forEachIndexed { pos, tr ->
                                                    plDao.addTrackToPlaylist(PlaylistTrackCrossRef(newId, tr.id, pos))
                                                }
                                                "Imported '$name' with ${matched.size}/${entries.size} matched tracks."
                                            }
                                            withContext(Dispatchers.Main) {
                                                backupStatus = result.getOrElse { "M3U8 import failed: ${it.message}" }
                                            }
                                        }
                                    }
                                }

                                SettingsGroupedSection {
                                    BoxWithConstraints(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                                        val stackButtons = maxWidth < 330.dp
                                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Text(
                                                    text = "Full VinChord Backup (.vinbackup)",
                                                    style = MaterialTheme.typography.titleMedium
                                                )
                                                Text(
                                                    text = "Exports playlists, favourites, play counts, and custom EQ Studio presets in a portable file that survives phone migrations.",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            if (stackButtons) {
                                                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                                    OutlinedButton(
                                                        onClick = { exportBackupLauncher.launch("vinchord_backup.vinbackup") },
                                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).vinylBouncyTouch(pressedScale = 0.94f)
                                                    ) { Text("Export Backup", maxLines = 1, textAlign = TextAlign.Center) }
                                                    OutlinedButton(
                                                        onClick = { restoreBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).vinylBouncyTouch(pressedScale = 0.94f)
                                                    ) { Text("Restore Backup", maxLines = 1, textAlign = TextAlign.Center) }
                                                }
                                            } else {
                                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                                    OutlinedButton(
                                                        onClick = { exportBackupLauncher.launch("vinchord_backup.vinbackup") },
                                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).vinylBouncyTouch(pressedScale = 0.94f)
                                                    ) { Text("Export Backup", maxLines = 1, textAlign = TextAlign.Center) }
                                                    OutlinedButton(
                                                        onClick = { restoreBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).vinylBouncyTouch(pressedScale = 0.94f)
                                                    ) { Text("Restore Backup", maxLines = 1, textAlign = TextAlign.Center) }
                                                }
                                            }
                                        }
                                    }
                                }

                                SettingsGroupedSection {
                                    BoxWithConstraints(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                                        val stackButtons = maxWidth < 330.dp
                                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Text(
                                                    text = "Standard Playlists (.m3u / .m3u8)",
                                                    style = MaterialTheme.typography.titleMedium
                                                )
                                                Text(
                                                    text = "Interoperate with foobar2000, MusicBee, Poweramp, and Symfonium. Imported entries match by path, filename, or artist + title.",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            if (stackButtons) {
                                                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                                    OutlinedButton(
                                                        onClick = { exportM3uLauncher.launch("vinchord_playlist.m3u8") },
                                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).vinylBouncyTouch(pressedScale = 0.94f)
                                                    ) { Text("Export .m3u8", maxLines = 1, textAlign = TextAlign.Center) }
                                                    OutlinedButton(
                                                        onClick = { importM3uLauncher.launch(arrayOf("audio/x-mpegurl", "text/*", "*/*")) },
                                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).vinylBouncyTouch(pressedScale = 0.94f)
                                                    ) { Text("Import .m3u8", maxLines = 1, textAlign = TextAlign.Center) }
                                                }
                                            } else {
                                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                                    OutlinedButton(
                                                        onClick = { exportM3uLauncher.launch("vinchord_playlist.m3u8") },
                                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).vinylBouncyTouch(pressedScale = 0.94f)
                                                    ) { Text("Export .m3u8", maxLines = 1, textAlign = TextAlign.Center) }
                                                    OutlinedButton(
                                                        onClick = { importM3uLauncher.launch(arrayOf("audio/x-mpegurl", "text/*", "*/*")) },
                                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).vinylBouncyTouch(pressedScale = 0.94f)
                                                    ) { Text("Import .m3u8", maxLines = 1, textAlign = TextAlign.Center) }
                                                }
                                            }
                                        }
                                    }
                                }

                                if (backupStatus != null) {
                                    Text(
                                        text = backupStatus!!,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = LocalVinylDynamicAccent.current,
                                        fontWeight = FontWeight.Medium
                                    )
                                }

                            }

                            // 6.3 Cache & Storage (Single Canonical Home for All Cache Clearing)
                            SettingsPage.DATA_CACHE -> {
                                val appContainer = (settingsContext.applicationContext as VinChordApplication).container
                                var cacheClearedNotice by remember { mutableStateOf<String?>(null) }

                                SettingsSectionHeading("Lyrics Cache")
                                OutlinedButton(
                                    onClick = {
                                        onClearLyricsCache()
                                        cacheClearedNotice = "Cleared downloaded lyrics cache."
                                    },
                                    modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)
                                ) {
                                    Text("Clear Lyrics Cache")
                                }
                                SettingsInfoBanner("Removes downloaded .lrc entries without affecting embedded file tags or your music library.")

                                SettingsSectionHeading("Translation & Romanization Cache")
                                OutlinedButton(
                                    onClick = {
                                        appContainer.lyricsTranslationManager.clearTranslationCache()
                                        cacheClearedNotice = "Cleared translation & romanization cache."
                                    },
                                    modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)
                                ) {
                                    Text("Clear Translation & Romanization Cache")
                                }
                                SettingsInfoBanner("Removes cached lyric translations and romanizations. Downloaded offline ML Kit language packs remain untouched.")

                                if (cacheClearedNotice != null) {
                                    Text(
                                        text = cacheClearedNotice.orEmpty(),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = LocalVinylDynamicAccent.current,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }

                            // 6.4 Permissions & Background Access
                            SettingsPage.DATA_PERMISSIONS -> {
                                val batteryUnrestricted = isIgnoringBatteryOptimizations(settingsContext)

                                SettingsSectionHeading("Background Battery Manager (${oemManufacturerLabel()})")
                                SettingsGroupedSection {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        StatusLine(
                                            "Background Battery",
                                            if (batteryUnrestricted) "Unrestricted (Safe for screen-off Bit-Perfect)" else "Optimized (Audio may cut off on sleep)"
                                        )
                                        Text(
                                            text = oemBatteryGuidanceText(),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                OutlinedButton(
                                    onClick = { requestIgnoreBatteryOptimizations(settingsContext) },
                                    modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)
                                ) {
                                    Text(if (batteryUnrestricted) "Re-check Android Battery Exemption" else "Allow Unrestricted Background Battery")
                                }
                                OutlinedButton(
                                    onClick = { openOemBackgroundBatterySettings(settingsContext) },
                                    modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)
                                ) {
                                    Text("Open ${oemManufacturerLabel()} Battery & Auto-Start Settings")
                                }

                                SettingsSectionHeading("Storage & USB Permissions")
                                SettingsGroupedSection {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        StatusLine("Music Folders (SAF)", "${settings.safFolderUris.size} folder(s) granted")
                                        StatusLine("USB Host Access", if (audioOutputStatus.route.isUsb) "USB DAC detected" else "Requested when DAC connects")
                                    }
                                }
                                OutlinedButton(onClick = onAddSafFolder, modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)) {
                                    Text("Manage Music Folder Access")
                                }
                                OutlinedButton(onClick = audioCallbacks.onRequestUsbPermission, modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)) {
                                    Text("Request Exclusive USB Permission")
                                }

                            }

                            // =========================================================================
                            // 7 · ABOUT & SUPPORT
                            // =========================================================================
                            SettingsPage.CAT_ABOUT -> {
                                val updateUi = updateManager?.uiState?.collectAsState()?.value
                                val updateSummary = when (val res = updateUi?.checkResult) {
                                    is UpdateCheckResult.UpdateAvailable ->
                                        "Update available: v${res.manifest.versionName} (${res.manifest.channel.label})"
                                    else ->
                                        "${updateUi?.selectedChannel?.label ?: "Stable"} channel · Check GitHub Releases"
                                }
                                val items = listOf(
                                    SettingsNavItem(Icons.Default.SystemUpdate, "App Updates", updateSummary) { currentPage = SettingsPage.ABOUT_UPDATES },
                                    SettingsNavItem(Icons.Default.Gavel, "Legal, Privacy & Notices", "Privacy summary, open-source & font licenses") { currentPage = SettingsPage.ABOUT_LEGAL },
                                    SettingsNavItem(Icons.Default.Info, "About VinChord", "Version ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})") { currentPage = SettingsPage.ABOUT_APP },
                                    SettingsNavItem(Icons.Default.BugReport, "Diagnostics & Logs", "Live audio/system logs, export .txt & safe diagnostics") { currentPage = SettingsPage.ABOUT_LOGS },
                                    SettingsNavItem(Icons.Default.Info, "Help & Feedback", "Report an issue & open GitHub repository") { currentPage = SettingsPage.ABOUT_SUPPORT },
                                    SettingsNavItem(Icons.Default.RocketLaunch, "Intro & Onboarding", "Replay first-boot intro & preview splash animation") { currentPage = SettingsPage.ABOUT_ONBOARDING },
                                    SettingsNavItem(Icons.Default.Code, "Developer Tools", "Viewport, fold posture & live signal path shortcut") { currentPage = SettingsPage.ABOUT_DEV_TOOLS }
                                )
                                SettingsCategoryMenu(
                                    items = items,
                                    useTwoColumns = settingsAdaptive.useNavRail || settingsAdaptive.isTabletPortrait,
                                    columnGap = if (settingsAdaptive.isHorizontalFoldable) settingsAdaptive.effectiveHingeGapDp else 12.dp
                                )
                            }

                            // 7.0 App Updates (OTA Stable + Beta)
                            SettingsPage.ABOUT_LEGAL -> {
                                LegalNoticesSettingsPage()
                            }

                            SettingsPage.ABOUT_UPDATES -> {
                                if (updateManager != null) {
                                    UpdatesSettingsPage(updateManager = updateManager)
                                }
                            }

                            // 7.1 About App (App Info, Developer Profile w/ Permanent Cached GitHub Avatar, Repo & Support)
                            SettingsPage.ABOUT_APP -> {
                                val aboutAppContext = LocalContext.current
                                val aboutAccent = LocalVinylDynamicAccent.current

                                SettingsGroupedSection {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text("VinChord ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                        StatusLine("Build Number", BuildConfig.VERSION_CODE.toString())
                                        StatusLine("Architecture", "Kotlin · Jetpack Compose · Media3 · Oboe C++17")
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = "Offline-first native Android vinyl music player. All listening data, profiles, and custom sleeves stay local on your device.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                // Developer & GitHub Repository Card with permanently cached GitHub profile picture
                                SettingsGroupedSection {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                                        ) {
                                            PermanentCachedGitHubAvatar(
                                                username = "ggpandas-netizen",
                                                size = 60.dp
                                            )
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                Text(
                                                    text = "ggpandas-netizen",
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Text(
                                                    text = "Creator & Maintainer of VinChord",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Text(
                                                    text = "github.com/ggpandas-netizen",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = aboutAccent
                                                )
                                            }
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = {
                                                    runCatching {
                                                        aboutAppContext.startActivity(
                                                            Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/ggpandas-netizen"))
                                                        )
                                                    }
                                                },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .vinylBouncyTouch(pressedScale = 0.94f, inScrollContainer = true)
                                            ) {
                                                Text("GitHub Profile", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    runCatching {
                                                        aboutAppContext.startActivity(
                                                            Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/ggpandas-netizen/VinChord"))
                                                        )
                                                    }
                                                },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .vinylBouncyTouch(pressedScale = 0.94f, inScrollContainer = true)
                                            ) {
                                                Text("VinChord Repo", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                    }
                                }

                                // Credits, Diagnostics, Help, Onboarding & Developer Tools
                                SettingsCategoryMenu(
                                    items = listOf(
                                        SettingsNavItem(Icons.Default.Gavel, "Credits, Legal & Privacy", "Open-source libraries, kyant0 Liquid Glass, fonts & privacy") { currentPage = SettingsPage.ABOUT_LEGAL },
                                        SettingsNavItem(Icons.Default.BugReport, "Diagnostics & Logs", "Live audio/system logs, export .txt & safe diagnostics") { currentPage = SettingsPage.ABOUT_LOGS },
                                        SettingsNavItem(Icons.Default.Info, "Help & Feedback", "Report an issue & open GitHub repository") { currentPage = SettingsPage.ABOUT_SUPPORT },
                                        SettingsNavItem(Icons.Default.RocketLaunch, "Intro & Onboarding", "Replay first-boot intro & preview splash animation") { currentPage = SettingsPage.ABOUT_ONBOARDING },
                                        SettingsNavItem(Icons.Default.Code, "Developer Tools", "Viewport, fold posture & live signal path shortcut") { currentPage = SettingsPage.ABOUT_DEV_TOOLS }
                                    ),
                                    useTwoColumns = settingsAdaptive.useNavRail || settingsAdaptive.isTabletPortrait,
                                    columnGap = if (settingsAdaptive.isHorizontalFoldable) settingsAdaptive.effectiveHingeGapDp else 12.dp
                                )
                            }

                            // 7.2 Diagnostics & Logs
                            SettingsPage.ABOUT_LOGS -> {
                                val aboutContext = LocalContext.current
                                val liveLogs by VinChordLogger.logs.collectAsStateWithLifecycle()
                                var logsExportStatus by remember { mutableStateOf<String?>(null) }
                                val exportLogsLauncher = rememberLauncherForActivityResult(
                                    contract = ActivityResultContracts.CreateDocument("text/plain")
                                ) { uri ->
                                    if (uri != null) {
                                        val payload = VinChordLogger.buildExportText(
                                            diagnosticsSnapshot = audioOutputStatus.buildSafeDiagnostics(),
                                            versionName = BuildConfig.VERSION_NAME,
                                            versionCode = BuildConfig.VERSION_CODE
                                        )
                                        val ok = runCatching {
                                            aboutContext.contentResolver.openOutputStream(uri)?.use { out ->
                                                out.write(payload.toByteArray(Charsets.UTF_8))
                                            }
                                            true
                                        }.getOrDefault(false)
                                        logsExportStatus = if (ok) "Exported logs (.txt)" else "Export failed"
                                    }
                                }

                                SettingsGroupedSection {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                "Audio & System Logs (${liveLogs.size})",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            TextButton(onClick = {
                                                VinChordLogger.clear()
                                                logsExportStatus = "Logs cleared"
                                            }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) {
                                                Text("Clear", maxLines = 1, softWrap = false)
                                            }
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.background,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 96.dp, max = 220.dp)
                                        ) {
                                            val previewText = if (liveLogs.isEmpty()) {
                                                "No audio or USB events recorded yet. Play or skip tracks to capture live diagnostics."
                                            } else {
                                                liveLogs.takeLast(40).joinToString("\n")
                                            }
                                            Text(
                                                text = previewText,
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(10.dp)
                                            )
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = { exportLogsLauncher.launch("VinChord_Logs_Build${BuildConfig.VERSION_CODE}.txt") },
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                                modifier = Modifier.weight(1f).vinylBouncyTouch(pressedScale = 0.94f)
                                            ) {
                                                Text("Export .txt", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    val payload = VinChordLogger.buildExportText(
                                                        diagnosticsSnapshot = audioOutputStatus.buildSafeDiagnostics(),
                                                        versionName = BuildConfig.VERSION_NAME,
                                                        versionCode = BuildConfig.VERSION_CODE
                                                    )
                                                    clipboard.setText(AnnotatedString(payload))
                                                    logsExportStatus = "Logs copied to clipboard"
                                                },
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                                modifier = Modifier.weight(1f).vinylBouncyTouch(pressedScale = 0.94f)
                                            ) {
                                                Text("Copy Logs", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                        logsExportStatus?.let { msg ->
                                            Text(
                                                text = msg,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                                OutlinedButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(audioOutputStatus.buildSafeDiagnostics()))
                                        diagCopied = true
                                    },
                                    modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)
                                ) {
                                    Text(if (diagCopied) "Safe Audio Diagnostics Copied" else "Copy Safe Audio Diagnostics")
                                }

                                val crashContext = LocalContext.current
                                var hasCrashLog by remember { mutableStateOf(OfflineCrashRecorder.hasCrashReport(crashContext)) }
                                var crashStatusMsg by remember { mutableStateOf<String?>(null) }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            val report = OfflineCrashRecorder.buildCombinedCrashReport(crashContext)
                                            if (report != null) {
                                                clipboard.setText(AnnotatedString(report))
                                                crashStatusMsg = "Offline crash report copied to clipboard"
                                            } else {
                                                hasCrashLog = false
                                                crashStatusMsg = "No crashes or abnormal exits recorded"
                                            }
                                        },
                                        enabled = hasCrashLog,
                                        modifier = Modifier.weight(1f).vinylBouncyTouch(pressedScale = 0.94f)
                                    ) {
                                        Text(
                                            if (hasCrashLog) "Copy Last Crash Report" else "No Crashes Recorded",
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (hasCrashLog) {
                                        OutlinedButton(
                                            onClick = {
                                                OfflineCrashRecorder.clearCrashReports(crashContext)
                                                hasCrashLog = false
                                                crashStatusMsg = "Crash log cleared"
                                            }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                                        ) {
                                            Text("Clear")
                                        }
                                    }
                                }
                                crashStatusMsg?.let { msg ->
                                    Text(
                                        text = msg,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }

                                OutlinedButton(
                                    onClick = { currentPage = SettingsPage.AUDIO_SIGNAL_PATH },
                                    modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)
                                ) {
                                    Text("Inspect Live Signal Path & Status")
                                }
                            }

                            // 7.3 Help & Feedback
                            SettingsPage.ABOUT_SUPPORT -> {
                                val supportContext = LocalContext.current
                                OutlinedButton(
                                    onClick = {
                                        val url = "https://github.com/ggpandas-netizen/VinChord/issues/new"
                                        runCatching { supportContext.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                                    },
                                    modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)
                                ) {
                                    Text("Report an Issue on GitHub")
                                }
                                OutlinedButton(
                                    onClick = {
                                        val url = "https://github.com/ggpandas-netizen/VinChord"
                                        runCatching { supportContext.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                                    },
                                    modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)
                                ) {
                                    Text("Open GitHub Repository")
                                }

                            }

                            // 7.4 Intro & Onboarding (Single Canonical Home for Splash Preview)
                            SettingsPage.ABOUT_ONBOARDING -> {
                                OutlinedButton(onClick = onReplayOnboarding, modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)) {
                                    Text("Replay First-Boot Intro & Folder Setup")
                                }
                                OutlinedButton(onClick = onPreviewFirstBootSplash, modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)) {
                                    Text("Preview First-Boot Splash Animation")
                                }
                            }

                            // 7.5 Developer Tools
                            SettingsPage.ABOUT_DEV_TOOLS -> {
                                SettingsGroupedSection {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text("Developer Diagnostics", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        StatusLine("Window Class", settingsAdaptive.windowClass.name)
                                        StatusLine("Viewport", "${settingsAdaptive.widthDp} × ${settingsAdaptive.heightDp} dp")
                                        StatusLine("Fold Posture", settingsAdaptive.foldPosture.name)
                                        StatusLine("Animation Intensity", "${(settings.animationIntensity.coerceIn(0f, 1f) * 100).roundToInt()}%")
                                        StatusLine("Reduced Motion", if (settings.reducedMotion) "Enabled" else "Off")
                                    }
                                }
                                OutlinedButton(onClick = { currentPage = SettingsPage.AUDIO_SIGNAL_PATH }, modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)) {
                                    Text("Inspect Live Audio Signal Path")
                                }
                            }
                        }
                    }

                    if (pageScrollState.maxValue > 0) {
                        MinimalDotScrollbar(
                            scrollState = pageScrollState,
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(
                                    top = if (settingsAdaptive.isShortLandscape) 48.dp else 128.dp,
                                    bottom = if (settingsAdaptive.isShortLandscape) 72.dp else 160.dp,
                                    end = 4.dp
                                )
                                .heightIn(max = 340.dp)
                        )
                    }
                }
            }
        }
    }

    val confirmBpAction = pendingBitPerfectAction
    if (confirmBpAction != null) {
        FrostedAlertDialog(
            onDismissRequest = { pendingBitPerfectAction = null },
            title = { Text("Exclusive USB Audio Access") },
            text = {
                Text(
                    "HEARING SAFETY NOTICE: Switching into or out of Bit-Perfect / USB Exclusive Mode bypasses Android's software mixer and can cause a sudden loud volume jump. Please lower your volume or remove earphones before switching to protect your hearing.\n\nWhile exclusive USB DAC access is active, in-app DSP is bypassed and system sounds may not play through the DAC."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingBitPerfectAction = null
                        confirmBpAction()
                        if (!isIgnoringBatteryOptimizations(settingsContext)) {
                            showBatteryOptDialog = true
                        }
                    }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                ) { Text("Continue & Ask Permission") }
            },
            dismissButton = {
                TextButton(onClick = { pendingBitPerfectAction = null }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) { Text("Cancel") }
            }
        )
    }

    if (showEqStudioFromSettings) {
        EqStudioDialog(
            track = null,
            isPlaying = false,
            onTogglePlayPause = {},
            audioOutputStatus = audioOutputStatus,
            onDismiss = { showEqStudioFromSettings = false }
        )
    }

    if (showBatteryOptDialog) {
        FrostedAlertDialog(
            onDismissRequest = { showBatteryOptDialog = false },
            title = { Text("Allow Background Battery Usage") },
            text = {
                Text(
                    "Bit-Perfect audio can cut off when your screen sleeps if background battery is restricted.\n\n" + oemBatteryGuidanceText()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showBatteryOptDialog = false
                        requestIgnoreBatteryOptimizations(settingsContext)
                    }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                ) { Text("Allow Unrestricted") }
            },
            dismissButton = {
                TextButton(onClick = { showBatteryOptDialog = false }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) { Text("Not Now") }
            }
        )
    }
    }
}

@Composable
private fun SettingsCategoryMenu(
    items: List<SettingsNavItem>,
    useTwoColumns: Boolean,
    columnGap: androidx.compose.ui.unit.Dp
) {
    if (useTwoColumns) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(columnGap)
                ) {
                    pair.forEach { item ->
                        SettingsGroupedSection(modifier = Modifier.weight(1f)) {
                            SettingsListRow(
                                icon = item.icon,
                                title = item.title,
                                subtitle = item.subtitle,
                                onClick = item.onClick
                            )
                        }
                    }
                    if (pair.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    } else {
        SettingsGroupedSection {
            items.forEachIndexed { idx, item ->
                SettingsListRow(
                    icon = item.icon,
                    title = item.title,
                    subtitle = item.subtitle,
                    onClick = item.onClick
                )
                if (idx < items.lastIndex) {
                    SettingsRowDivider()
                }
            }
        }
    }
}

@Composable
private fun SettingsGroupedSection(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.52f),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            content()
        }
    }
}

@Composable
private fun SettingsListRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .vinylSpringCardPress()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.84f),
            modifier = Modifier.size(21.dp)
        )
        Spacer(Modifier.width(14.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(10.dp))
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun SettingsRowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 51.dp, end = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    )
}

@Composable
private fun SettingsSectionHeading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
    )
}

@Composable
private fun SettingsInfoBanner(text: String) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
        )
    }
}

@Composable
private fun StatusLine(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
internal fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        ToggleSquashSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun FontRolePickerRow(
    label: String,
    selected: VinylFontOption?,
    onSelect: (VinylFontOption) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
        ) {
            VinylFontOption.entries.forEach { option ->
                FilterChip(
                    selected = selected == option,
                    onClick = { onSelect(option) },
                    label = {
                        Text(
                            text = option.label,
                            fontFamily = option.toFontFamily(),
                            fontWeight = if (selected == option) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                )
            }
        }
    }
}


/**
 * Displays the developer's GitHub profile picture from permanent internal storage
 * (`filesDir/dev_avatar_<username>.png`) so it works 100% offline forever once cached,
 * while asynchronously checking GitHub with ETag (`If-None-Match`) when online and
 * atomically updating the permanent file whenever a new avatar is published.
 */
@Composable
private fun PermanentCachedGitHubAvatar(
    username: String,
    size: androidx.compose.ui.unit.Dp = 60.dp
) {
    val context = LocalContext.current
    val accent = LocalVinylDynamicAccent.current
    val safeName = remember(username) { username.replace(Regex("[^A-Za-z0-9_-]"), "_") }
    val avatarFile = remember(safeName) { File(context.filesDir, "dev_avatar_${safeName}.png") }
    val etagFile = remember(safeName) { File(context.filesDir, "dev_avatar_${safeName}.etag") }

    var avatarVersion by remember(safeName) { mutableStateOf(0) }
    val bitmap = remember(avatarFile.absolutePath, avatarVersion) {
        if (avatarFile.exists() && avatarFile.length() > 0L) {
            runCatching { BitmapFactory.decodeFile(avatarFile.absolutePath) }.getOrNull()
        } else null
    }

    LaunchedEffect(username) {
        withContext(Dispatchers.IO) {
            runCatching {
                val url = URL("https://github.com/$username.png?size=256")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = true
                    connectTimeout = 8_000
                    readTimeout = 8_000
                    setRequestProperty("User-Agent", "VinChord-Android/${BuildConfig.VERSION_NAME}")
                    if (avatarFile.exists() && avatarFile.length() > 0L && etagFile.exists()) {
                        val savedEtag = runCatching { etagFile.readText().trim() }.getOrNull()
                        if (!savedEtag.isNullOrBlank()) {
                            setRequestProperty("If-None-Match", savedEtag)
                        }
                    }
                }
                try {
                    val code = conn.responseCode
                    if (code == HttpURLConnection.HTTP_OK) {
                        val bytes = conn.inputStream.use { it.readBytes() }
                        if (bytes.isNotEmpty() && BitmapFactory.decodeByteArray(bytes, 0, bytes.size) != null) {
                            val existingBytes = if (avatarFile.exists()) runCatching { avatarFile.readBytes() }.getOrNull() else null
                            val changed = existingBytes == null || !existingBytes.contentEquals(bytes)
                            if (changed) {
                                val tmp = File(context.filesDir, "dev_avatar_${safeName}.png.tmp")
                                tmp.writeBytes(bytes)
                                if (!tmp.renameTo(avatarFile)) {
                                    avatarFile.writeBytes(bytes)
                                    tmp.delete()
                                }
                                withContext(Dispatchers.Main) {
                                    avatarVersion++
                                }
                            }
                            conn.getHeaderField("ETag")?.trim()?.takeIf { it.isNotBlank() }?.let { tag ->
                                runCatching { etagFile.writeText(tag) }
                            }
                        }
                    }
                } finally {
                    conn.disconnect()
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(accent.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "$username GitHub profile picture",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = username.take(2).uppercase(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = accent
            )
        }
    }
}

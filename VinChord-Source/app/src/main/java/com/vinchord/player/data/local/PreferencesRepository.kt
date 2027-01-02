package com.vinchord.player.data.local

import androidx.compose.runtime.Immutable
import com.vinchord.player.lyrics.LyricsProviderCatalog
import com.vinchord.player.lyrics.LyricsProviderSettings
import com.vinchord.player.lyrics.LyricsTranslationStyle

import android.content.Context
import com.vinchord.player.audio.driver.AudioDriverProfile
import com.vinchord.player.audio.blend.BlendSettingsCodec
import com.vinchord.player.cloud.CloudCellularQuality
import com.vinchord.player.cloud.CloudServerCodec
import com.vinchord.player.cloud.CloudServerConfig
import com.vinchord.player.audio.blend.BlendSettings
import com.vinchord.player.audio.driver.AudioDriverProfileCodec
import com.vinchord.player.audio.driver.AudioOutputDriver
import com.vinchord.player.playback.AudioOutputMode
import com.vinchord.player.playback.AudioRouteKind
import com.vinchord.player.playback.ReplayGainMode
import com.vinchord.player.playback.ResamplingPolicy
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.vinchordDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "vinchord_prefs",
    corruptionHandler = ReplaceFileCorruptionHandler(
        produceNewData = { emptyPreferences() }
    )
)

enum class ThemeMode { LIGHT, DARK, AMOLED, SYSTEM }

enum class LyricsDisplayMode(val label: String, val subtitle: String) {
    CLASSIC("Line by Line", "Classic vertical synced lyrics with word animations"),
    NEON_WIREFRAME("Neon Wireframe", "Hollow neon strokes flooding with solid glowing fill"),
    ECHO_STACK("Echo Poster Stack", "Escalating 3–4 line poster blocks with smooth stanza cuts"),
    MATRIX_SWARM("Matrix Glyph Swarm", "Tiny floating letters assembling into lyric silhouettes"),
    STARDUST_PARTICLES("Stardust Particles", "Luminous dot-matrix particles morphing between lines")
}

enum class LyricsAnimationStyle(val label: String, val subtitle: String) {
    APPLE_SING("Apple Sing", "Word-by-word lift, soft bloom & smooth syllable sweep"),
    WATERFALL("Waterfall", "Luminous downward fill cascading across active lines"),
    AURORA_SWEEP("Aurora Sweep", "Glowing multi-color gradient sweeping across vocals"),
    CINEMATIC_FOCUS("Cinematic Focus", "Active line snaps into sharp focus & gentle scale"),
    KINETIC_POP("Kinetic Pop", "Elastic upward spring entrance with crisp downbeat punch"),
    TYPEWRITER("Typewriter", "Progressive ink reveal synced to vocal timing")
}

enum class LyricsColorMode(val label: String, val subtitle: String) {
    MONOCHROME("Monochrome", "Classic high-contrast white / theme lyrics"),
    ALBUM_ACCENT("Album Accent", "Colored lyrics matching the current cover art"),
    LIVE_SWEEP("Live Color Sweep", "Animated multi-color gradient sweeping in real time")
}

enum class LyricsColorPalette(val label: String, val subtitle: String) {
    ALBUM_TONAL("Album Tonal", "Harmonious light, mid & rich shades of the album color"),
    SOLAR_GOLD("Golden Amber", "Warm cream, honey gold & deep amber"),
    OCEAN_MIST("Ocean Mist", "Ice cyan, sky blue & deep azure"),
    ROSE_VELVET("Rose Velvet", "Soft blush, coral rose & crimson"),
    EMERALD_GLOW("Emerald Glow", "Mint frost, jade & vibrant emerald"),
    VIOLET_DUSK("Violet Dusk", "Lavender mist, iris & royal violet"),
    SPECTRUM("Spectrum Aurora", "Smooth multi-color aurora gradient")
}


enum class LyricsAlignment(val label: String) {
    LEFT("Left"),
    CENTER("Center"),
    RIGHT("Right")
}

enum class LyricsBackgroundStyle(val label: String, val subtitle: String) {
    ORIGINAL("Original (Black)", "Default pure black studio lyrics backdrop"),
    BLURRED_ART("Blurred Artwork", "Ambient blurred cover art behind the lyrics"),
    SIMPLE("Clean White", "Pure white editorial canvas with crisp dark or colored ink lyrics")
}


enum class GlassSurfaceStyle(val label: String, val subtitle: String) {
    FROSTED("Frosted", "Calm satin backdrop blur on floating glass elements"),
    GLASSMORPHISM("Glassmorphism", "Crystal-clear AGSL liquid glass with prismatic rainbow rim"),
    MATERIAL("Material", "Clean solid Material 3 tonal surfaces with zero blur overhead")
}

enum class VinylFontOption(val label: String, val tagline: String) {
    SATOSHI("Satoshi", "Clean geometric sans"),
    LORA("Lora", "Editorial warm serif"),
    POPPINS("Poppins", "Modern geometric"),
    DANCING_SCRIPT("Dancing Script", "Expressive cursive"),
    PALLY("Pally", "Friendly rounded"),
    GAMBARINO("Gambarino", "Classic display serif")
}
enum class PauseBehavior { FULLY_INSERT, PARTIALLY_EXPOSED }

enum class PlayerStageTheme(val label: String, val subtitle: String) {
    VINYL_SLEEVE("Vinyl Sleeve", "Signature album sleeve with pull-out spinning disc"),
    OPEN_PLATTER("Open Platter", "Full-stage turntable, rotary scratch-seek & interruptible tonearm"),
    OPTICAL_DECK("Optical CD / MD", "Translucent jewel case, tilt rainbow sheen, laser sled & slot eject"),
    LIQUID_GLASS("Liquid Glass", "Simple minimalist player with floating optical glass sleeve & prismatic controls")
}

enum class DiscMaterial(val label: String, val subtitle: String) {
    OBSIDIAN_VINYL("Obsidian Vinyl", "Classic matte black microgrooves"),
    ALBUM_WAX("Translucent Album Wax", "Colored vinyl tinted from the active cover art"),
    SPLATTER_PRESSING("Splatter Pressing", "Dual-tone marble & splatter collector pressing"),
    SILVER_CD("Iridescent Silver CD", "Brushed metallic disc with rainbow diffraction"),
    GOLD_RECORD("Gold Pressing", "Luminous studio collector's gold record")
}

enum class HoldSkipAction(val label: String) {
    SEEK_5S("Seek ±5s"),
    SEEK_10S("Seek ±10s"),
    FAST_FORWARD_1_5X("Hold 1.5x FF"),
    FAST_FORWARD_2X("Hold 2.0x FF"),
    PLAYBACK_SPEED("Speed ±0.25x"),
    VOLUME("Volume ±")
}
enum class LibrarySort(val label: String) {
    TITLE("Title"),
    ARTIST("Artist"),
    ALBUM("Album"),
    RECENTLY_ADDED("Date Added"),
    MOST_PLAYED("Most Played"),
    RECENTLY_PLAYED("Recently Played"),
    DURATION("Duration")
}
enum class LibraryViewMode { CARDS, GRID, GRID_3, GRID_4, LIST }

enum class AiTranslationProvider(
    val label: String,
    val defaultModel: String,
    val defaultBaseUrl: String,
    val recommendedModels: List<String> = emptyList()
) {
    NONE("Offline ML Kit Only", "", "", emptyList()),
    GEMINI(
        "Google Gemini (Free)",
        "gemini-3.5-flash-lite",
        "https://generativelanguage.googleapis.com/v1beta",
        listOf("gemini-3.5-flash-lite", "gemini-3.8-flash", "gemini-3.6-flash")
    ),
    GROQ(
        "Groq (Free)",
        "openai/gpt-oss-20b",
        "https://api.groq.com/openai/v1",
        listOf("openai/gpt-oss-20b", "llama-3.3-70b-versatile", "qwen/qwen3.8-27b", "openai/gpt-oss-120b")
    ),
    OPENROUTER(
        "OpenRouter (Free)",
        "openrouter/free",
        "https://openrouter.ai/api/v1",
        listOf("openrouter/free")
    ),
    ANTHROPIC(
        "Anthropic Claude",
        "claude-haiku-5-5",
        "https://api.anthropic.com/v1",
        listOf("claude-haiku-5-5", "claude-sonnet-5-5", "claude-haiku-4-5")
    ),
    CUSTOM_OPENAI(
        "Custom / Ollama",
        "gemma4",
        "http://192.168.1.10:11434/v1",
        listOf("gemma4", "llama3.2")
    )
}

enum class HeroCarouselMode(val title: String, val subtitle: String) {
    RECENTLY_PLAYED("Recently Played", "Your latest listening spins"),
    NOW_PLAYING("Now Playing", "Active track with spinning vinyl disc"),
    NEWLY_ADDED("Newly Added", "Fresh additions in your library"),
    FAVOURITES("Favourites", "Your hearted songs"),
    LEAST_HEARD("Rediscover", "Least heard gems in your library"),
    FOR_YOU("For You", "Smart offline blend of favourites & hidden gems"),
    PINNED_PLAYLIST("Pinned Playlist", "Play directly from a chosen playlist")
}

enum class HeroCarouselStyle(val title: String, val subtitle: String) {
    AMBIENT_WASH("Ambient Wash", "Taller palette-tinted gradient glow that fades seamlessly"),
    BLURRED_ART("Blurred Album Art", "Full-bleed blurred artwork backdrop with adaptive scrim"),
    FLOATING_CARD("Floating Matte Card", "Shadowed matte card framing sleeve, vinyl & controls"),
    FULL_BLEED_SPOTLIGHT("Full-Bleed Spotlight", "Cinematic cover-art hero card with overlaid title & play pill"),
    STUDIO_MINIMAL("Studio Minimal", "Pure clean canvas with floating sleeve & spinning vinyl")
}

enum class HomeCategory(val title: String) {
    MOST_PLAYED("Most Played"),
    ALBUMS("Albums"),
    PLAYLISTS("Playlists"),
    RECENTLY_ADDED("Recently Added"),
    FAVOURITES("Favourites")
}

enum class StartupScreen(val title: String) {
    HOME("Home"),
    PLAYER_LAST_PLAYED("Player (Last Played)"),
    LIBRARY("Library"),
    ALBUMS("Albums"),
    PLAYLISTS("Playlists"),
    SEARCH("Search")
}

enum class NavTabType(val title: String) {
    HOME("Home"),
    LIBRARY("Library"),
    SEARCH("Search"),
    PLAYLISTS("Playlists"),
    SETTINGS("Settings"),
    ALBUMS("Albums"),
    FOLDERS("Folders"),
    ARTISTS("Artists")
}

val DEFAULT_NAV_TABS = listOf(
    NavTabType.HOME,
    NavTabType.LIBRARY,
    NavTabType.SETTINGS
)

@Immutable
data class VinChordSettings(
    val onboardingCompleted: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val glassSurfaceStyle: GlassSurfaceStyle = GlassSurfaceStyle.FROSTED,
    val highRefreshRate: Boolean = true,
    val titleFont: VinylFontOption = VinylFontOption.SATOSHI,
    val subtitleFont: VinylFontOption = VinylFontOption.SATOSHI,
    val songTitleFont: VinylFontOption = VinylFontOption.SATOSHI,
    val uiTextFont: VinylFontOption = VinylFontOption.SATOSHI,
    val lyricsFont: VinylFontOption = VinylFontOption.SATOSHI,
    val pauseBehavior: PauseBehavior = PauseBehavior.FULLY_INSERT,
    val playerStageTheme: PlayerStageTheme = PlayerStageTheme.VINYL_SLEEVE,
    val discMaterial: DiscMaterial = DiscMaterial.OBSIDIAN_VINYL,
    val manualVinylScrubbing: Boolean = true,
    val reducedMotion: Boolean = false,
    val parallaxDepthEnabled: Boolean = true,
    val heroCarouselMode: HeroCarouselMode = HeroCarouselMode.RECENTLY_PLAYED,
    val heroCarouselStyle: HeroCarouselStyle = HeroCarouselStyle.AMBIENT_WASH,
    val heroCarouselAutoSlide: Boolean = true,
    val heroPinnedPlaylistId: Long = -1L,
    val showListeningJourneyBanners: Boolean = true,
    val preferredTranslationLanguage: String = "en",
    val autoTranslateLyrics: Boolean = false,
    val autoRomanizeLyrics: Boolean = false,
    val lyricsDisplayMode: LyricsDisplayMode = LyricsDisplayMode.CLASSIC,
    val lyricsAnimationStyle: LyricsAnimationStyle = LyricsAnimationStyle.APPLE_SING,
    val lyricsColorMode: LyricsColorMode = LyricsColorMode.MONOCHROME,
    val lyricsColorPalette: LyricsColorPalette = LyricsColorPalette.ALBUM_TONAL,
    val lyricsAlignment: LyricsAlignment = LyricsAlignment.LEFT,
    val lyricsBackgroundStyle: LyricsBackgroundStyle = LyricsBackgroundStyle.ORIGINAL,
    val lyricsBlurInactive: Boolean = true,
    val aiTranslationProvider: AiTranslationProvider = AiTranslationProvider.NONE,
    val aiTranslationApiKey: String = "",
    val aiTranslationModel: String = "",
    val aiTranslationCustomBaseUrl: String = "",
    val lyricsTranslationStyle: LyricsTranslationStyle = LyricsTranslationStyle.FAITHFUL_POETIC,
    val hapticsEnabled: Boolean = true,
    val animationIntensity: Float = 1.0f,
    val gaplessPlayback: Boolean = true,
    val playbackSpeed: Float = 1.0f,
    val librarySort: LibrarySort = LibrarySort.TITLE,
    val librarySortAscending: Boolean = true,
    val libraryViewMode: LibraryViewMode = LibraryViewMode.LIST,
    val homeCategories: List<HomeCategory> = listOf(
        HomeCategory.ALBUMS,
        HomeCategory.PLAYLISTS
    ),
    val navBarTabs: List<NavTabType> = DEFAULT_NAV_TABS,
    val autoHideNavBar: Boolean = false,
    val startupScreen: StartupScreen = StartupScreen.HOME,
    val skipShortTracks: Boolean = false,
    val libraryGridHideText: Boolean = false,
    val onlineLyricsEnabled: Boolean = true,
    val lyricsProviderOrder: List<String> = LyricsProviderCatalog.DEFAULT_ENABLED_ORDER,
    val disabledLyricsProviders: Set<String> = LyricsProviderCatalog.DEFAULT_DISABLED_IDS,
    val onlineMetadataEnabled: Boolean = false,
    val fingerprintConsentGiven: Boolean = false,
    val acoustIdApiKey: String = "",
    val profileName: String = "Listener",
    val profileBio: String = "",
    val profileAvatarUri: String = "",
    val lastTrackId: Long = -1L,
    val lastPositionMs: Long = 0L,
    val lastTrackTitle: String = "",
    val lastTrackArtist: String = "",
    val lastTrackArtworkUri: String = "",

    val safFolderUris: Set<String> = emptySet(),
    val audioOutputMode: AudioOutputMode = AudioOutputMode.SYSTEM_DEFAULT,
    val resamplingPolicy: ResamplingPolicy = ResamplingPolicy.SOURCE_NATIVE,
    val replayGainMode: ReplayGainMode = ReplayGainMode.OFF,
    val replayGainPreampDb: Float = 0f,
    val replayGainFallbackDb: Float = 0f,
    val dspPreampDb: Float = 0f,
    val limiterEnabled: Boolean = true,
    val balance: Float = 0f,
    val monoDownmix: Boolean = false,
    val swapChannels: Boolean = false,
    val crossfeedEnabled: Boolean = false,
    val crossfeedStrength: Float = 0.35f,
    val fadePlayPauseMs: Int = 120,
    val duckOnShortFocusLoss: Boolean = true,
    val perRouteProfilesEnabled: Boolean = true,
    val routeOutputModes: Map<AudioRouteKind, AudioOutputMode> = emptyMap(),
    val globalPipeline64Bit: Boolean = true,
    val globalFollowTrackRate: Boolean = true,
    val globalStrictBitPerfect: Boolean = false,
    val spatialAudioEnabled: Boolean = false,
    val routeDrivers: Map<AudioRouteKind, AudioOutputDriver> = emptyMap(),
    val driverProfiles: Map<AudioOutputDriver, AudioDriverProfile> = emptyMap(),
    val holdSkipAction: HoldSkipAction = HoldSkipAction.SEEK_5S,
    val blendSettings: BlendSettings = BlendSettings(),
    val cloudServers: List<CloudServerConfig> = emptyList(),
    val cloudCellularQuality: CloudCellularQuality = CloudCellularQuality.LOSSLESS
) {
    fun driverForRoute(route: AudioRouteKind): AudioOutputDriver =
        routeDrivers[route] ?: AudioOutputDriver.defaultForRoute(route)

    fun profileForDriver(driver: AudioOutputDriver): AudioDriverProfile =
        driverProfiles[driver] ?: AudioDriverProfile.defaultFor(driver)
}

class PreferencesRepository(private val context: Context) {
    private val syncPrefs by lazy {
        context.applicationContext.getSharedPreferences("vinchord_sync_prefs", Context.MODE_PRIVATE)
    }

    private object Keys {
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val GLASS_SURFACE_STYLE = stringPreferencesKey("glass_surface_style")
        val HIGH_REFRESH_RATE = booleanPreferencesKey("high_refresh_rate")
        val PAUSE_BEHAVIOR = stringPreferencesKey("pause_behavior")
        val PLAYER_STAGE_THEME = stringPreferencesKey("player_stage_theme")
        val DISC_MATERIAL = stringPreferencesKey("disc_material")
        val MANUAL_SCRUB = booleanPreferencesKey("manual_scrub")
        val REDUCED_MOTION = booleanPreferencesKey("reduced_motion")
        val PARALLAX_DEPTH_ENABLED = booleanPreferencesKey("parallax_depth_enabled")
        val HERO_CAROUSEL_MODE = stringPreferencesKey("hero_carousel_mode")
        val HERO_CAROUSEL_STYLE = stringPreferencesKey("hero_carousel_style")
        val HERO_CAROUSEL_AUTO_SLIDE = booleanPreferencesKey("hero_carousel_auto_slide")
        val HERO_PINNED_PLAYLIST_ID = longPreferencesKey("hero_pinned_playlist_id")
        val SHOW_LISTENING_JOURNEY_BANNERS = booleanPreferencesKey("show_listening_journey_banners")
        val PREFERRED_TRANSLATION_LANGUAGE = stringPreferencesKey("preferred_translation_language")
        val AUTO_TRANSLATE_LYRICS = booleanPreferencesKey("auto_translate_lyrics")
        val AUTO_ROMANIZE_LYRICS = booleanPreferencesKey("auto_romanize_lyrics")
        val LYRICS_DISPLAY_MODE = stringPreferencesKey("lyrics_display_mode")
        val LYRICS_ANIMATION_STYLE = stringPreferencesKey("lyrics_animation_style")
        val LYRICS_COLOR_MODE = stringPreferencesKey("lyrics_color_mode")
        val LYRICS_COLOR_PALETTE = stringPreferencesKey("lyrics_color_palette")
        val LYRICS_ALIGNMENT = stringPreferencesKey("lyrics_alignment")
        val LYRICS_BACKGROUND_STYLE = stringPreferencesKey("lyrics_background_style")
        val LYRICS_BLUR_INACTIVE = booleanPreferencesKey("lyrics_blur_inactive")
        val AI_TRANSLATION_PROVIDER = stringPreferencesKey("ai_translation_provider")
        val AI_TRANSLATION_API_KEY = stringPreferencesKey("ai_translation_api_key")
        val AI_TRANSLATION_MODEL = stringPreferencesKey("ai_translation_model")
        val AI_TRANSLATION_CUSTOM_BASE_URL = stringPreferencesKey("ai_translation_custom_base_url")
        val LYRICS_TRANSLATION_STYLE = stringPreferencesKey("lyrics_translation_style")
        val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
        val ANIMATION_INTENSITY = floatPreferencesKey("animation_intensity")
        val GAPLESS = booleanPreferencesKey("gapless")
        val PLAYBACK_SPEED = floatPreferencesKey("playback_speed")
        val LIBRARY_SORT = stringPreferencesKey("library_sort")
        val LIBRARY_SORT_ASC = booleanPreferencesKey("library_sort_asc")
        val LIBRARY_VIEW_MODE = stringPreferencesKey("library_view_mode")
        val HOME_CATEGORIES = stringPreferencesKey("home_categories")
        val NAV_BAR_TABS = stringPreferencesKey("nav_bar_tabs")
        val AUTO_HIDE_NAV_BAR = booleanPreferencesKey("auto_hide_nav_bar")
        val STARTUP_SCREEN = stringPreferencesKey("startup_screen")
        val SKIP_SHORT_TRACKS = booleanPreferencesKey("skip_short_tracks")
        val LIBRARY_GRID_HIDE_TEXT = booleanPreferencesKey("library_grid_hide_text")
        val ONLINE_LYRICS = booleanPreferencesKey("online_lyrics")
        val LYRICS_PROVIDER_ORDER = stringPreferencesKey("lyrics_provider_order")
        val DISABLED_LYRICS_PROVIDERS = stringPreferencesKey("disabled_lyrics_providers")
        val ONLINE_METADATA = booleanPreferencesKey("online_metadata")
        val FINGERPRINT_CONSENT = booleanPreferencesKey("fingerprint_consent")
        val ACOUSTID_KEY = stringPreferencesKey("acoustid_api_key")
        val PROFILE_NAME = stringPreferencesKey("profile_name")
        val PROFILE_BIO = stringPreferencesKey("profile_bio")
        val PROFILE_AVATAR = stringPreferencesKey("profile_avatar")
        val LAST_TRACK_ID = longPreferencesKey("last_track_id")
        val LAST_POSITION_MS = longPreferencesKey("last_position_ms")
        val LAST_TRACK_TITLE = stringPreferencesKey("last_track_title")
        val LAST_TRACK_ARTIST = stringPreferencesKey("last_track_artist")
        val LAST_TRACK_ARTWORK = stringPreferencesKey("last_track_artwork")
        val SAF_FOLDERS = stringSetPreferencesKey("saf_folders")
        val AUDIO_OUTPUT_MODE = stringPreferencesKey("audio_output_mode")
        val RESAMPLING_POLICY = stringPreferencesKey("resampling_policy")
        val REPLAYGAIN_MODE = stringPreferencesKey("replaygain_mode")
        val REPLAYGAIN_PREAMP = floatPreferencesKey("replaygain_preamp")
        val REPLAYGAIN_FALLBACK = floatPreferencesKey("replaygain_fallback")
        val DSP_PREAMP = floatPreferencesKey("dsp_preamp")
        val LIMITER_ENABLED = booleanPreferencesKey("limiter_enabled")
        val BALANCE = floatPreferencesKey("balance")
        val MONO_DOWNMIX = booleanPreferencesKey("mono_downmix")
        val SWAP_CHANNELS = booleanPreferencesKey("swap_channels")
        val CROSSFEED_ENABLED = booleanPreferencesKey("crossfeed_enabled")
        val CROSSFEED_STRENGTH = floatPreferencesKey("crossfeed_strength")
        val FADE_PLAY_PAUSE_MS = intPreferencesKey("fade_play_pause_ms")
        val DUCK_SHORT_FOCUS = booleanPreferencesKey("duck_short_focus")
        val PER_ROUTE_PROFILES = booleanPreferencesKey("per_route_profiles")
        val ROUTE_OUTPUT_MODES = stringPreferencesKey("route_output_modes")
        val GLOBAL_PIPELINE_64 = booleanPreferencesKey("global_pipeline_64")
        val GLOBAL_FOLLOW_RATE = booleanPreferencesKey("global_follow_rate")
        val GLOBAL_STRICT_BP = booleanPreferencesKey("global_strict_bp")
        val SPATIAL_AUDIO_ENABLED = booleanPreferencesKey("spatial_audio_enabled")
        val ROUTE_DRIVERS = stringPreferencesKey("route_drivers")
        val HOLD_SKIP_ACTION = stringPreferencesKey("hold_skip_action")
        val BLEND_SETTINGS_RAW = stringPreferencesKey("blend_settings_raw")
        val CLOUD_SERVERS_JSON = stringPreferencesKey("cloud_servers_json")
        val CLOUD_CELLULAR_QUALITY = stringPreferencesKey("cloud_cellular_quality")
        val FONT_TITLE = stringPreferencesKey("font_title")
        val FONT_SUBTITLE = stringPreferencesKey("font_subtitle")
        val FONT_SONG_TITLE = stringPreferencesKey("font_song_title")
        val FONT_UI_TEXT = stringPreferencesKey("font_ui_text")
        val FONT_LYRICS = stringPreferencesKey("font_lyrics")
        fun driverProfileKey(driver: AudioOutputDriver) = stringPreferencesKey("driver_profile_${driver.id}")
    }

    val settingsFlow: Flow<VinChordSettings> = context.vinchordDataStore.data
        .catch { e ->
            if (e is IOException) emit(emptyPreferences()) else throw e
        }
        .map { prefs ->
        val rawHome = prefs[Keys.HOME_CATEGORIES]
        val parsedHome = if (rawHome.isNullOrBlank()) {
            listOf(HomeCategory.ALBUMS, HomeCategory.PLAYLISTS)
        } else {
            rawHome.split(",").mapNotNull { token ->
                runCatching { HomeCategory.valueOf(token.trim()) }.getOrNull()
            }.ifEmpty { listOf(HomeCategory.ALBUMS, HomeCategory.PLAYLISTS) }
        }

        val rawNav = prefs[Keys.NAV_BAR_TABS]
        val parsedNav = if (rawNav.isNullOrBlank()) {
            DEFAULT_NAV_TABS
        } else {
            val middle = rawNav.split(",")
                .mapNotNull { runCatching { NavTabType.valueOf(it.trim()) }.getOrNull() }
                .filter { it != NavTabType.HOME && it != NavTabType.SETTINGS && it != NavTabType.SEARCH }
                .distinct()
                .take(3)
            listOf(NavTabType.HOME) + middle + listOf(NavTabType.SETTINGS)
        }

        VinChordSettings(
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            themeMode = runCatching {
                val raw = prefs[Keys.THEME_MODE] ?: syncPrefs.getString("theme_mode", null) ?: ThemeMode.LIGHT.name
                if (syncPrefs.getString("theme_mode", null) != raw) {
                    syncPrefs.edit().putString("theme_mode", raw).apply()
                }
                ThemeMode.valueOf(raw)
            }.getOrDefault(ThemeMode.LIGHT),
            glassSurfaceStyle = runCatching {
                GlassSurfaceStyle.valueOf(prefs[Keys.GLASS_SURFACE_STYLE] ?: GlassSurfaceStyle.FROSTED.name)
            }.getOrDefault(GlassSurfaceStyle.FROSTED),
            highRefreshRate = prefs[Keys.HIGH_REFRESH_RATE] ?: true,
            titleFont = prefs[Keys.FONT_TITLE]?.let { runCatching { VinylFontOption.valueOf(it) }.getOrNull() } ?: VinylFontOption.SATOSHI,
            subtitleFont = prefs[Keys.FONT_SUBTITLE]?.let { runCatching { VinylFontOption.valueOf(it) }.getOrNull() } ?: VinylFontOption.SATOSHI,
            songTitleFont = prefs[Keys.FONT_SONG_TITLE]?.let { runCatching { VinylFontOption.valueOf(it) }.getOrNull() } ?: VinylFontOption.SATOSHI,
            uiTextFont = prefs[Keys.FONT_UI_TEXT]?.let { runCatching { VinylFontOption.valueOf(it) }.getOrNull() } ?: VinylFontOption.SATOSHI,
            lyricsFont = prefs[Keys.FONT_LYRICS]?.let { runCatching { VinylFontOption.valueOf(it) }.getOrNull() } ?: VinylFontOption.SATOSHI,
            pauseBehavior = runCatching {
                PauseBehavior.valueOf(prefs[Keys.PAUSE_BEHAVIOR] ?: PauseBehavior.FULLY_INSERT.name)
            }.getOrDefault(PauseBehavior.FULLY_INSERT),
            playerStageTheme = prefs[Keys.PLAYER_STAGE_THEME]?.let { runCatching { PlayerStageTheme.valueOf(it) }.getOrNull() } ?: PlayerStageTheme.VINYL_SLEEVE,
            discMaterial = prefs[Keys.DISC_MATERIAL]?.let { runCatching { DiscMaterial.valueOf(it) }.getOrNull() } ?: DiscMaterial.OBSIDIAN_VINYL,
            manualVinylScrubbing = prefs[Keys.MANUAL_SCRUB] ?: true,
            reducedMotion = prefs[Keys.REDUCED_MOTION] ?: false,
            parallaxDepthEnabled = prefs[Keys.PARALLAX_DEPTH_ENABLED] ?: true,
            heroCarouselMode = runCatching {
                val raw = prefs[Keys.HERO_CAROUSEL_MODE]
                    ?: syncPrefs.getString("hero_carousel_mode", null)
                    ?: HeroCarouselMode.RECENTLY_PLAYED.name
                HeroCarouselMode.valueOf(raw)
            }.getOrDefault(HeroCarouselMode.RECENTLY_PLAYED),
            heroCarouselStyle = runCatching {
                val raw = prefs[Keys.HERO_CAROUSEL_STYLE]
                    ?: syncPrefs.getString("hero_carousel_style", null)
                    ?: HeroCarouselStyle.AMBIENT_WASH.name
                HeroCarouselStyle.valueOf(raw)
            }.getOrDefault(HeroCarouselStyle.AMBIENT_WASH),
            heroCarouselAutoSlide = prefs[Keys.HERO_CAROUSEL_AUTO_SLIDE] ?: true,
            heroPinnedPlaylistId = prefs[Keys.HERO_PINNED_PLAYLIST_ID] ?: -1L,
            showListeningJourneyBanners = prefs[Keys.SHOW_LISTENING_JOURNEY_BANNERS] ?: true,
            preferredTranslationLanguage = prefs[Keys.PREFERRED_TRANSLATION_LANGUAGE] ?: "en",
            autoTranslateLyrics = prefs[Keys.AUTO_TRANSLATE_LYRICS] ?: false,
            autoRomanizeLyrics = prefs[Keys.AUTO_ROMANIZE_LYRICS] ?: false,
            lyricsDisplayMode = prefs[Keys.LYRICS_DISPLAY_MODE]?.let { runCatching { LyricsDisplayMode.valueOf(it) }.getOrNull() } ?: LyricsDisplayMode.CLASSIC,
            lyricsAnimationStyle = prefs[Keys.LYRICS_ANIMATION_STYLE]?.let { runCatching { LyricsAnimationStyle.valueOf(it) }.getOrNull() } ?: LyricsAnimationStyle.APPLE_SING,
            lyricsColorMode = prefs[Keys.LYRICS_COLOR_MODE]?.let { runCatching { LyricsColorMode.valueOf(it) }.getOrNull() } ?: LyricsColorMode.MONOCHROME,
            lyricsColorPalette = prefs[Keys.LYRICS_COLOR_PALETTE]?.let { runCatching { LyricsColorPalette.valueOf(it) }.getOrNull() } ?: LyricsColorPalette.ALBUM_TONAL,
            lyricsAlignment = prefs[Keys.LYRICS_ALIGNMENT]?.let { runCatching { LyricsAlignment.valueOf(it) }.getOrNull() } ?: LyricsAlignment.LEFT,
            lyricsBackgroundStyle = prefs[Keys.LYRICS_BACKGROUND_STYLE]?.let { runCatching { LyricsBackgroundStyle.valueOf(it) }.getOrNull() } ?: LyricsBackgroundStyle.ORIGINAL,
            lyricsBlurInactive = prefs[Keys.LYRICS_BLUR_INACTIVE] ?: true,
            aiTranslationProvider = prefs[Keys.AI_TRANSLATION_PROVIDER]?.let {
                runCatching { AiTranslationProvider.valueOf(it) }.getOrNull()
            } ?: AiTranslationProvider.NONE,
            aiTranslationApiKey = SecretStoreCrypto.decrypt(prefs[Keys.AI_TRANSLATION_API_KEY] ?: ""),
            aiTranslationModel = when (val rawModel = (prefs[Keys.AI_TRANSLATION_MODEL] ?: "").trim()) {
                "gemini-2.5-flash-lite", "gemini-2.5-flash", "gemini-2.0-flash-lite", "gemini-1.5-flash" -> "gemini-3.5-flash-lite"
                "gemini-2.5-pro" -> "gemini-3.8-flash"
                "gemini-3.5-flash" -> "gemini-3.6-flash"
                "claude-3-5-haiku-latest", "claude-3-5-haiku-20241022" -> "claude-haiku-5-5"
                "claude-sonnet-4-5", "claude-sonnet-4-5-20250929" -> "claude-sonnet-5-5"
                "qwen-qwq-32b" -> "openai/gpt-oss-20b"
                else -> rawModel
            },
            aiTranslationCustomBaseUrl = prefs[Keys.AI_TRANSLATION_CUSTOM_BASE_URL] ?: "",
            lyricsTranslationStyle = LyricsTranslationStyle.fromId(prefs[Keys.LYRICS_TRANSLATION_STYLE]),
            hapticsEnabled = prefs[Keys.HAPTICS_ENABLED] ?: true,
            animationIntensity = prefs[Keys.ANIMATION_INTENSITY] ?: 1.0f,
            gaplessPlayback = prefs[Keys.GAPLESS] ?: true,
            playbackSpeed = prefs[Keys.PLAYBACK_SPEED] ?: 1.0f,
            librarySort = runCatching {
                LibrarySort.valueOf(prefs[Keys.LIBRARY_SORT] ?: LibrarySort.TITLE.name)
            }.getOrDefault(LibrarySort.TITLE),
            librarySortAscending = prefs[Keys.LIBRARY_SORT_ASC] ?: true,
            libraryViewMode = runCatching {
                val rawMode = prefs[Keys.LIBRARY_VIEW_MODE]
                    ?: syncPrefs.getString("library_view_mode", null)
                    ?: LibraryViewMode.LIST.name
                LibraryViewMode.valueOf(rawMode)
            }.getOrDefault(LibraryViewMode.LIST),
            homeCategories = parsedHome,
            navBarTabs = parsedNav,
            autoHideNavBar = prefs[Keys.AUTO_HIDE_NAV_BAR] ?: false,
            startupScreen = runCatching {
                StartupScreen.valueOf(prefs[Keys.STARTUP_SCREEN] ?: StartupScreen.HOME.name)
            }.getOrDefault(StartupScreen.HOME),
            skipShortTracks = prefs[Keys.SKIP_SHORT_TRACKS] ?: false,
            libraryGridHideText = prefs[Keys.LIBRARY_GRID_HIDE_TEXT] ?: false,
            onlineLyricsEnabled = prefs[Keys.ONLINE_LYRICS] ?: true,
            lyricsProviderOrder = LyricsProviderSettings.fromPersisted(
                onlineLyricsEnabled = prefs[Keys.ONLINE_LYRICS] ?: true,
                rawEnabledOrder = prefs[Keys.LYRICS_PROVIDER_ORDER],
                rawDisabledIds = prefs[Keys.DISABLED_LYRICS_PROVIDERS]
            ).enabledOrder,
            disabledLyricsProviders = LyricsProviderSettings.fromPersisted(
                onlineLyricsEnabled = prefs[Keys.ONLINE_LYRICS] ?: true,
                rawEnabledOrder = prefs[Keys.LYRICS_PROVIDER_ORDER],
                rawDisabledIds = prefs[Keys.DISABLED_LYRICS_PROVIDERS]
            ).disabledIds,
            onlineMetadataEnabled = prefs[Keys.ONLINE_METADATA] ?: false,
            fingerprintConsentGiven = prefs[Keys.FINGERPRINT_CONSENT] ?: false,
            acoustIdApiKey = SecretStoreCrypto.decrypt(prefs[Keys.ACOUSTID_KEY] ?: ""),
            profileName = prefs[Keys.PROFILE_NAME] ?: "Listener",
            profileBio = prefs[Keys.PROFILE_BIO] ?: "",
            profileAvatarUri = prefs[Keys.PROFILE_AVATAR] ?: "",
            lastTrackId = prefs[Keys.LAST_TRACK_ID] ?: -1L,
            lastPositionMs = prefs[Keys.LAST_POSITION_MS] ?: 0L,
            lastTrackTitle = prefs[Keys.LAST_TRACK_TITLE] ?: "",
            lastTrackArtist = prefs[Keys.LAST_TRACK_ARTIST] ?: "",
            lastTrackArtworkUri = prefs[Keys.LAST_TRACK_ARTWORK] ?: "",

            safFolderUris = prefs[Keys.SAF_FOLDERS] ?: emptySet(),
            audioOutputMode = prefs[Keys.AUDIO_OUTPUT_MODE]?.let {
                runCatching { AudioOutputMode.valueOf(it) }.getOrNull()
            } ?: AudioOutputMode.SYSTEM_DEFAULT,
            resamplingPolicy = prefs[Keys.RESAMPLING_POLICY]?.let {
                runCatching { ResamplingPolicy.valueOf(it) }.getOrNull()
            } ?: ResamplingPolicy.SOURCE_NATIVE,
            replayGainMode = prefs[Keys.REPLAYGAIN_MODE]?.let {
                runCatching { ReplayGainMode.valueOf(it) }.getOrNull()
            } ?: ReplayGainMode.OFF,
            replayGainPreampDb = (prefs[Keys.REPLAYGAIN_PREAMP] ?: 0f).coerceIn(-6f, 6f),
            replayGainFallbackDb = (prefs[Keys.REPLAYGAIN_FALLBACK] ?: 0f).coerceIn(-6f, 6f),
            dspPreampDb = (prefs[Keys.DSP_PREAMP] ?: 0f).coerceIn(-12f, 12f),
            limiterEnabled = prefs[Keys.LIMITER_ENABLED] ?: true,
            balance = (prefs[Keys.BALANCE] ?: 0f).coerceIn(-1f, 1f),
            monoDownmix = prefs[Keys.MONO_DOWNMIX] ?: false,
            swapChannels = prefs[Keys.SWAP_CHANNELS] ?: false,
            crossfeedEnabled = prefs[Keys.CROSSFEED_ENABLED] ?: false,
            crossfeedStrength = (prefs[Keys.CROSSFEED_STRENGTH] ?: 0.35f).coerceIn(0f, 0.7f),
            fadePlayPauseMs = (prefs[Keys.FADE_PLAY_PAUSE_MS] ?: 120).coerceIn(0, 400),
            duckOnShortFocusLoss = prefs[Keys.DUCK_SHORT_FOCUS] ?: true,
            perRouteProfilesEnabled = prefs[Keys.PER_ROUTE_PROFILES] ?: true,
            routeOutputModes = parseRouteModes(prefs[Keys.ROUTE_OUTPUT_MODES]),
            globalPipeline64Bit = prefs[Keys.GLOBAL_PIPELINE_64] ?: true,
            globalFollowTrackRate = prefs[Keys.GLOBAL_FOLLOW_RATE] ?: true,
            globalStrictBitPerfect = prefs[Keys.GLOBAL_STRICT_BP] ?: false,
            spatialAudioEnabled = prefs[Keys.SPATIAL_AUDIO_ENABLED] ?: false,
            routeDrivers = parseRouteDrivers(prefs[Keys.ROUTE_DRIVERS]),
            driverProfiles = AudioOutputDriver.entries.associateWith { drv ->
                AudioDriverProfileCodec.decode(prefs[Keys.driverProfileKey(drv)], drv)
            },
            holdSkipAction = prefs[Keys.HOLD_SKIP_ACTION]?.let {
                runCatching { HoldSkipAction.valueOf(it) }.getOrNull()
            } ?: HoldSkipAction.SEEK_5S,
            blendSettings = BlendSettingsCodec.decode(prefs[Keys.BLEND_SETTINGS_RAW]),
            cloudServers = CloudServerCodec.decodeList(prefs[Keys.CLOUD_SERVERS_JSON]),
            cloudCellularQuality = prefs[Keys.CLOUD_CELLULAR_QUALITY]?.let { raw ->
                runCatching { CloudCellularQuality.valueOf(raw) }.getOrNull()
            } ?: CloudCellularQuality.LOSSLESS
        )
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.vinchordDataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        syncPrefs.edit().putString("theme_mode", mode.name).apply()
        context.vinchordDataStore.edit { it[Keys.THEME_MODE] = mode.name }
        com.vinchord.player.widget.WidgetUpdater.refreshFromLastState(context.applicationContext)
    }

    suspend fun setGlassSurfaceStyle(style: GlassSurfaceStyle) {
        context.vinchordDataStore.edit { it[Keys.GLASS_SURFACE_STYLE] = style.name }
    }

    suspend fun setHighRefreshRate(enabled: Boolean) {
        context.vinchordDataStore.edit { it[Keys.HIGH_REFRESH_RATE] = enabled }
    }

    suspend fun setPauseBehavior(behavior: PauseBehavior) {
        context.vinchordDataStore.edit { it[Keys.PAUSE_BEHAVIOR] = behavior.name }
    }

    suspend fun setPlayerStageTheme(theme: PlayerStageTheme) {
        context.vinchordDataStore.edit { it[Keys.PLAYER_STAGE_THEME] = theme.name }
    }

    suspend fun setDiscMaterial(material: DiscMaterial) {
        context.vinchordDataStore.edit { it[Keys.DISC_MATERIAL] = material.name }
    }

    suspend fun setManualVinylScrubbing(enabled: Boolean) {
        context.vinchordDataStore.edit { it[Keys.MANUAL_SCRUB] = enabled }
    }

    suspend fun setReducedMotion(enabled: Boolean) {
        context.vinchordDataStore.edit { it[Keys.REDUCED_MOTION] = enabled }
    }

    suspend fun setParallaxDepthEnabled(enabled: Boolean) {
        context.vinchordDataStore.edit { it[Keys.PARALLAX_DEPTH_ENABLED] = enabled }
    }

    suspend fun setHeroCarouselMode(mode: HeroCarouselMode) {
        syncPrefs.edit().putString("hero_carousel_mode", mode.name).apply()
        context.vinchordDataStore.edit { it[Keys.HERO_CAROUSEL_MODE] = mode.name }
    }

    suspend fun setHeroCarouselStyle(style: HeroCarouselStyle) {
        syncPrefs.edit().putString("hero_carousel_style", style.name).apply()
        context.vinchordDataStore.edit { it[Keys.HERO_CAROUSEL_STYLE] = style.name }
    }

    suspend fun setHeroCarouselAutoSlide(enabled: Boolean) {
        context.vinchordDataStore.edit { it[Keys.HERO_CAROUSEL_AUTO_SLIDE] = enabled }
    }

    suspend fun setHeroPinnedPlaylistId(playlistId: Long) {
        context.vinchordDataStore.edit { it[Keys.HERO_PINNED_PLAYLIST_ID] = playlistId }
    }

    suspend fun setShowListeningJourneyBanners(show: Boolean) {
        context.vinchordDataStore.edit { it[Keys.SHOW_LISTENING_JOURNEY_BANNERS] = show }
    }

    suspend fun setPreferredTranslationLanguage(langCode: String) {
        context.vinchordDataStore.edit { it[Keys.PREFERRED_TRANSLATION_LANGUAGE] = langCode }
    }

    suspend fun setAutoTranslateLyrics(enabled: Boolean) {
        context.vinchordDataStore.edit { it[Keys.AUTO_TRANSLATE_LYRICS] = enabled }
    }

    suspend fun setAutoRomanizeLyrics(enabled: Boolean) {
        context.vinchordDataStore.edit { it[Keys.AUTO_ROMANIZE_LYRICS] = enabled }
    }

    suspend fun setLyricsDisplayMode(mode: LyricsDisplayMode) {
        context.vinchordDataStore.edit { it[Keys.LYRICS_DISPLAY_MODE] = mode.name }
    }

    suspend fun setLyricsAnimationStyle(style: LyricsAnimationStyle) {
        context.vinchordDataStore.edit { it[Keys.LYRICS_ANIMATION_STYLE] = style.name }
    }

    suspend fun setLyricsColorMode(mode: LyricsColorMode) {
        context.vinchordDataStore.edit { it[Keys.LYRICS_COLOR_MODE] = mode.name }
    }

    suspend fun setLyricsColorPalette(palette: LyricsColorPalette) {
        context.vinchordDataStore.edit { it[Keys.LYRICS_COLOR_PALETTE] = palette.name }
    }

    suspend fun setLyricsAlignment(alignment: LyricsAlignment) {
        context.vinchordDataStore.edit { it[Keys.LYRICS_ALIGNMENT] = alignment.name }
    }

    suspend fun setLyricsBackgroundStyle(style: LyricsBackgroundStyle) {
        context.vinchordDataStore.edit { it[Keys.LYRICS_BACKGROUND_STYLE] = style.name }
    }

    suspend fun setLyricsBlurInactive(enabled: Boolean) {
        context.vinchordDataStore.edit { it[Keys.LYRICS_BLUR_INACTIVE] = enabled }
    }

    suspend fun setAiTranslationConfig(
        provider: AiTranslationProvider,
        apiKey: String,
        model: String,
        customBaseUrl: String,
        style: LyricsTranslationStyle = LyricsTranslationStyle.FAITHFUL_POETIC
    ) {
        context.vinchordDataStore.edit {
            it[Keys.AI_TRANSLATION_PROVIDER] = provider.name
            it[Keys.AI_TRANSLATION_API_KEY] = SecretStoreCrypto.encrypt(apiKey.trim())
            it[Keys.AI_TRANSLATION_MODEL] = model.trim()
            it[Keys.AI_TRANSLATION_CUSTOM_BASE_URL] = customBaseUrl.trim()
            it[Keys.LYRICS_TRANSLATION_STYLE] = style.id
        }
    }

    suspend fun setLyricsTranslationStyle(style: LyricsTranslationStyle) {
        context.vinchordDataStore.edit {
            it[Keys.LYRICS_TRANSLATION_STYLE] = style.id
        }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        context.vinchordDataStore.edit { it[Keys.HAPTICS_ENABLED] = enabled }
    }

    suspend fun setAnimationIntensity(intensity: Float) {
        context.vinchordDataStore.edit { it[Keys.ANIMATION_INTENSITY] = intensity.coerceIn(0.2f, 1.0f) }
    }

    suspend fun setGaplessPlayback(enabled: Boolean) {
        context.vinchordDataStore.edit { it[Keys.GAPLESS] = enabled }
    }

    suspend fun setPlaybackSpeed(speed: Float) {
        context.vinchordDataStore.edit { it[Keys.PLAYBACK_SPEED] = speed.coerceIn(0.5f, 2.0f) }
    }

    suspend fun setLibrarySort(sort: LibrarySort) {
        context.vinchordDataStore.edit { it[Keys.LIBRARY_SORT] = sort.name }
    }

    suspend fun setLibrarySortAscending(ascending: Boolean) {
        context.vinchordDataStore.edit { it[Keys.LIBRARY_SORT_ASC] = ascending }
    }

    suspend fun setLibraryViewMode(mode: LibraryViewMode) {
        syncPrefs.edit().putString("library_view_mode", mode.name).apply()
        context.vinchordDataStore.edit { it[Keys.LIBRARY_VIEW_MODE] = mode.name }
    }

    suspend fun setHomeCategories(categories: List<HomeCategory>) {
        context.vinchordDataStore.edit {
            it[Keys.HOME_CATEGORIES] = categories.joinToString(",") { c -> c.name }
        }
    }

    suspend fun setNavBarTabs(tabs: List<NavTabType>) {
        val middle = tabs.filter { it != NavTabType.HOME && it != NavTabType.SETTINGS && it != NavTabType.SEARCH }.distinct().take(3)
        val sanitized = listOf(NavTabType.HOME) + middle + listOf(NavTabType.SETTINGS)
        context.vinchordDataStore.edit {
            it[Keys.NAV_BAR_TABS] = sanitized.joinToString(",") { t -> t.name }
        }
    }

    suspend fun setAutoHideNavBar(enabled: Boolean) {
        context.vinchordDataStore.edit { it[Keys.AUTO_HIDE_NAV_BAR] = enabled }
    }

    suspend fun setSkipShortTracks(enabled: Boolean) {
        context.vinchordDataStore.edit { it[Keys.SKIP_SHORT_TRACKS] = enabled }
    }

    suspend fun setLibraryGridHideText(enabled: Boolean) {
        context.vinchordDataStore.edit { it[Keys.LIBRARY_GRID_HIDE_TEXT] = enabled }
    }

    suspend fun setOnlineLyricsEnabled(enabled: Boolean) {
        context.vinchordDataStore.edit { it[Keys.ONLINE_LYRICS] = enabled }
    }

    suspend fun setLyricsProviderSettings(enabledOrder: List<String>, disabledIds: Set<String>) {
        val reconciled = LyricsProviderSettings(
            onlineLyricsEnabled = true,
            enabledOrder = enabledOrder,
            disabledIds = disabledIds
        ).reconciled()
        context.vinchordDataStore.edit {
            it[Keys.LYRICS_PROVIDER_ORDER] = LyricsProviderSettings.encodeList(reconciled.enabledOrder)
            it[Keys.DISABLED_LYRICS_PROVIDERS] = LyricsProviderSettings.encodeList(reconciled.disabledIds)
        }
    }

    suspend fun setOnlineMetadataEnabled(enabled: Boolean) {
        context.vinchordDataStore.edit { it[Keys.ONLINE_METADATA] = enabled }
    }

    suspend fun setFingerprintConsent(granted: Boolean) {
        context.vinchordDataStore.edit { it[Keys.FINGERPRINT_CONSENT] = granted }
    }

    suspend fun setStartupScreen(screen: StartupScreen) {
        context.vinchordDataStore.edit { it[Keys.STARTUP_SCREEN] = screen.name }
    }

    suspend fun setAcoustIdApiKey(key: String) {
        context.vinchordDataStore.edit { it[Keys.ACOUSTID_KEY] = SecretStoreCrypto.encrypt(key.trim()) }
    }

    suspend fun updateProfile(name: String, bio: String, avatarUri: String? = null) {
        context.vinchordDataStore.edit { prefs ->
            prefs[Keys.PROFILE_NAME] = name.ifBlank { "Listener" }
            prefs[Keys.PROFILE_BIO] = bio
            if (avatarUri != null) {
                prefs[Keys.PROFILE_AVATAR] = avatarUri
            }
        }
    }

    suspend fun savePlaybackCheckpoint(trackId: Long, positionMs: Long) {
        context.vinchordDataStore.edit { prefs ->
            prefs[Keys.LAST_TRACK_ID] = trackId
            prefs[Keys.LAST_POSITION_MS] = positionMs
        }
    }

    suspend fun saveLastTrackSnapshot(
        trackId: Long,
        title: String,
        artist: String,
        artworkUri: String,
        positionMs: Long
    ) {
        context.vinchordDataStore.edit { prefs ->
            prefs[Keys.LAST_TRACK_ID] = trackId
            prefs[Keys.LAST_TRACK_TITLE] = title
            prefs[Keys.LAST_TRACK_ARTIST] = artist
            prefs[Keys.LAST_TRACK_ARTWORK] = artworkUri
            prefs[Keys.LAST_POSITION_MS] = positionMs
        }
    }

    suspend fun addSafFolder(uriString: String) {
        context.vinchordDataStore.edit { prefs ->
            val current = prefs[Keys.SAF_FOLDERS] ?: emptySet()
            prefs[Keys.SAF_FOLDERS] = current + uriString
        }
    }

    suspend fun removeSafFolder(uriString: String) {
        context.vinchordDataStore.edit { prefs ->
            val current = prefs[Keys.SAF_FOLDERS] ?: emptySet()
            prefs[Keys.SAF_FOLDERS] = current - uriString
        }
    }

    suspend fun setAudioOutputMode(mode: AudioOutputMode) {
        context.vinchordDataStore.edit { it[Keys.AUDIO_OUTPUT_MODE] = mode.name }
    }

    suspend fun setResamplingPolicy(policy: ResamplingPolicy) {
        context.vinchordDataStore.edit { it[Keys.RESAMPLING_POLICY] = policy.name }
    }

    private fun parseRouteModes(raw: String?): Map<AudioRouteKind, AudioOutputMode> {
        if (raw.isNullOrBlank()) return emptyMap()
        val out = mutableMapOf<AudioRouteKind, AudioOutputMode>()
        raw.split(",").forEach { entry ->
            val parts = entry.split(":")
            if (parts.size == 2) {
                val r = runCatching { AudioRouteKind.valueOf(parts[0].trim()) }.getOrNull()
                val m = runCatching { AudioOutputMode.valueOf(parts[1].trim()) }.getOrNull()
                if (r != null && m != null) out[r] = m
            }
        }
        return out
    }

    suspend fun setRouteOutputMode(route: AudioRouteKind, mode: AudioOutputMode?) {
        context.vinchordDataStore.edit { prefs ->
            val map = parseRouteModes(prefs[Keys.ROUTE_OUTPUT_MODES]).toMutableMap()
            if (mode == null) map.remove(route) else map[route] = mode
            prefs[Keys.ROUTE_OUTPUT_MODES] = map.entries.joinToString(",") { "${it.key.name}:${it.value.name}" }
        }
    }

    suspend fun setPerRouteProfilesEnabled(enabled: Boolean) {
        context.vinchordDataStore.edit { it[Keys.PER_ROUTE_PROFILES] = enabled }
    }

    suspend fun setReplayGainMode(mode: ReplayGainMode) {
        context.vinchordDataStore.edit { it[Keys.REPLAYGAIN_MODE] = mode.name }
    }

    suspend fun setReplayGainPreampDb(db: Float) {
        context.vinchordDataStore.edit { it[Keys.REPLAYGAIN_PREAMP] = db.coerceIn(-6f, 6f) }
    }

    suspend fun setReplayGainFallbackDb(db: Float) {
        context.vinchordDataStore.edit { it[Keys.REPLAYGAIN_FALLBACK] = db.coerceIn(-6f, 6f) }
    }

    suspend fun setDspPreampDb(db: Float) {
        context.vinchordDataStore.edit { it[Keys.DSP_PREAMP] = db.coerceIn(-12f, 12f) }
    }

    suspend fun setLimiterEnabled(enabled: Boolean) {
        context.vinchordDataStore.edit { it[Keys.LIMITER_ENABLED] = enabled }
    }

    suspend fun setBalance(balance: Float) {
        context.vinchordDataStore.edit { it[Keys.BALANCE] = balance.coerceIn(-1f, 1f) }
    }

    suspend fun setMonoDownmix(enabled: Boolean) {
        context.vinchordDataStore.edit { it[Keys.MONO_DOWNMIX] = enabled }
    }

    suspend fun setSwapChannels(enabled: Boolean) {
        context.vinchordDataStore.edit { it[Keys.SWAP_CHANNELS] = enabled }
    }

    suspend fun setCrossfeedEnabled(enabled: Boolean) {
        context.vinchordDataStore.edit { it[Keys.CROSSFEED_ENABLED] = enabled }
    }

    suspend fun setCrossfeedStrength(strength: Float) {
        context.vinchordDataStore.edit { it[Keys.CROSSFEED_STRENGTH] = strength.coerceIn(0f, 0.7f) }
    }

    suspend fun setFadePlayPauseMs(ms: Int) {
        context.vinchordDataStore.edit { it[Keys.FADE_PLAY_PAUSE_MS] = ms.coerceIn(0, 400) }
    }

    suspend fun setDuckOnShortFocusLoss(enabled: Boolean) {
        context.vinchordDataStore.edit { it[Keys.DUCK_SHORT_FOCUS] = enabled }
    }

    suspend fun restoreAudioDspDefaults() {
        context.vinchordDataStore.edit {
            it[Keys.REPLAYGAIN_MODE] = ReplayGainMode.OFF.name
            it[Keys.REPLAYGAIN_PREAMP] = 0f
            it[Keys.REPLAYGAIN_FALLBACK] = 0f
            it[Keys.DSP_PREAMP] = 0f
            it[Keys.LIMITER_ENABLED] = true
            it[Keys.BALANCE] = 0f
            it[Keys.MONO_DOWNMIX] = false
            it[Keys.SWAP_CHANNELS] = false
            it[Keys.CROSSFEED_ENABLED] = false
            it[Keys.CROSSFEED_STRENGTH] = 0.35f
            it[Keys.FADE_PLAY_PAUSE_MS] = 120
            it[Keys.DUCK_SHORT_FOCUS] = true
        }
    }

    suspend fun restoreSoundShapingDefaults() {
        context.vinchordDataStore.edit {
            it[Keys.DSP_PREAMP] = 0f
            it[Keys.LIMITER_ENABLED] = true
            it[Keys.BALANCE] = 0f
            it[Keys.MONO_DOWNMIX] = false
            it[Keys.SWAP_CHANNELS] = false
            it[Keys.CROSSFEED_ENABLED] = false
            it[Keys.CROSSFEED_STRENGTH] = 0.35f
        }
    }

    suspend fun restoreLoudnessDefaults() {
        context.vinchordDataStore.edit {
            it[Keys.REPLAYGAIN_MODE] = ReplayGainMode.OFF.name
            it[Keys.REPLAYGAIN_PREAMP] = 0f
            it[Keys.REPLAYGAIN_FALLBACK] = 0f
        }
    }

    suspend fun restoreInterruptionDefaults() {
        context.vinchordDataStore.edit {
            it[Keys.FADE_PLAY_PAUSE_MS] = 120
            it[Keys.DUCK_SHORT_FOCUS] = true
        }
    }

    suspend fun restoreFidelityDefaults() {
        context.vinchordDataStore.edit {
            it[Keys.AUDIO_OUTPUT_MODE] = AudioOutputMode.SYSTEM_DEFAULT.name
            it[Keys.RESAMPLING_POLICY] = ResamplingPolicy.SOURCE_NATIVE.name
            it[Keys.PER_ROUTE_PROFILES] = true
            it.remove(Keys.ROUTE_OUTPUT_MODES)
        }
    }

    private fun parseRouteDrivers(raw: String?): Map<AudioRouteKind, AudioOutputDriver> {
        if (raw.isNullOrBlank()) return emptyMap()
        val out = mutableMapOf<AudioRouteKind, AudioOutputDriver>()
        raw.split(",").forEach { entry ->
            val parts = entry.split(":")
            if (parts.size == 2) {
                val r = runCatching { AudioRouteKind.valueOf(parts[0].trim()) }.getOrNull()
                val d = AudioOutputDriver.fromId(parts[1].trim())
                if (r != null && d != null) out[r] = d
            }
        }
        return out
    }

    suspend fun setRouteDriver(route: AudioRouteKind, driver: AudioOutputDriver) {
        context.vinchordDataStore.edit { prefs ->
            val map = parseRouteDrivers(prefs[Keys.ROUTE_DRIVERS]).toMutableMap()
            map[route] = driver
            prefs[Keys.ROUTE_DRIVERS] = map.entries.joinToString(",") { "${it.key.name}:${it.value.id}" }
        }
    }

    suspend fun setGlobalPipeline64Bit(enabled: Boolean) {
        context.vinchordDataStore.edit { it[Keys.GLOBAL_PIPELINE_64] = enabled }
    }

    suspend fun setGlobalFollowTrackRate(enabled: Boolean) {
        context.vinchordDataStore.edit { it[Keys.GLOBAL_FOLLOW_RATE] = enabled }
    }

    suspend fun setGlobalStrictBitPerfect(enabled: Boolean) {
        context.vinchordDataStore.edit { it[Keys.GLOBAL_STRICT_BP] = enabled }
    }

    suspend fun setSpatialAudioEnabled(enabled: Boolean) {
        context.vinchordDataStore.edit { it[Keys.SPATIAL_AUDIO_ENABLED] = enabled }
    }

    suspend fun restoreBitPerfectDefaults() {
        context.vinchordDataStore.edit {
            it[Keys.GLOBAL_PIPELINE_64] = true
            it[Keys.GLOBAL_FOLLOW_RATE] = true
            it[Keys.GLOBAL_STRICT_BP] = false
        }
    }

    suspend fun saveDriverProfile(profile: AudioDriverProfile) {
        context.vinchordDataStore.edit {
            it[Keys.driverProfileKey(profile.driver)] = AudioDriverProfileCodec.encode(profile)
        }
    }

    suspend fun restoreDriverProfileDefaults(driver: AudioOutputDriver) {
        context.vinchordDataStore.edit {
            it.remove(Keys.driverProfileKey(driver))
        }
    }

    suspend fun setHoldSkipAction(action: HoldSkipAction) {
        context.vinchordDataStore.edit { it[Keys.HOLD_SKIP_ACTION] = action.name }
    }

    suspend fun setBlendSettings(blend: BlendSettings) {
        context.vinchordDataStore.edit { it[Keys.BLEND_SETTINGS_RAW] = BlendSettingsCodec.encode(blend) }
    }

    suspend fun setCloudServers(servers: List<CloudServerConfig>) {
        context.vinchordDataStore.edit { it[Keys.CLOUD_SERVERS_JSON] = CloudServerCodec.encodeList(servers) }
    }

    suspend fun setCloudCellularQuality(quality: CloudCellularQuality) {
        context.vinchordDataStore.edit { it[Keys.CLOUD_CELLULAR_QUALITY] = quality.name }
    }

    suspend fun setTitleFont(font: VinylFontOption) {
        context.vinchordDataStore.edit { it[Keys.FONT_TITLE] = font.name }
    }

    suspend fun setSubtitleFont(font: VinylFontOption) {
        context.vinchordDataStore.edit { it[Keys.FONT_SUBTITLE] = font.name }
    }

    suspend fun setSongTitleFont(font: VinylFontOption) {
        context.vinchordDataStore.edit { it[Keys.FONT_SONG_TITLE] = font.name }
    }

    suspend fun setUiTextFont(font: VinylFontOption) {
        context.vinchordDataStore.edit { it[Keys.FONT_UI_TEXT] = font.name }
    }

    suspend fun setLyricsFont(font: VinylFontOption) {
        context.vinchordDataStore.edit { it[Keys.FONT_LYRICS] = font.name }
    }

    suspend fun setAllFonts(font: VinylFontOption) {
        context.vinchordDataStore.edit {
            it[Keys.FONT_TITLE] = font.name
            it[Keys.FONT_SUBTITLE] = font.name
            it[Keys.FONT_SONG_TITLE] = font.name
            it[Keys.FONT_UI_TEXT] = font.name
            it[Keys.FONT_LYRICS] = font.name
        }
    }
}

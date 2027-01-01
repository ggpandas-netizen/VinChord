package com.vinchord.player.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import com.vinchord.player.ui.theme.vinylBouncyTouch

private data class NoticeItem(
    val title: String,
    val license: String,
    val detail: String
)

private val openSourceLibraries = listOf(
    NoticeItem("AndroidX Media3 (ExoPlayer & Session)", "Apache-2.0", "Media playback pipeline, MediaSessionService, and Android Auto media library integration."),
    NoticeItem("Google Oboe", "Apache-2.0", "Low-latency native C++ AAudio / OpenSL ES audio output library."),
    NoticeItem("Jetpack Compose, Room, Paging 3, WorkManager & DataStore", "Apache-2.0", "Modern Android UI toolkit, local SQLite/FTS4 database, paged library loading, and background update checks."),
    NoticeItem("kyant0 AndroidLiquidGlass (Backdrop Optics)", "Apache-2.0", "Real-time Android 12+ AGSL optical refraction, specular rim highlights, and interactive liquid glass surfaces for Jetpack Compose."),
    NoticeItem("Haze (Chris Banes)", "Apache-2.0", "Real-time GPU frosted glass blur surfaces for Jetpack Compose."),
    NoticeItem("AndroidX Palette", "Apache-2.0", "Adaptive album artwork color extraction powering Dual-Pane Ambient Wash and dynamic tonal accents."),
    NoticeItem("Coil 3 & OkHttp", "Apache-2.0", "Asynchronous album artwork loading, disk caching, and HTTPS image networking."),
    NoticeItem("BeatWeave (analysis & learned-beats)", "MIT", "On-device neural beat/downbeat detection and bar-aligned AutoMix planning (zero GPL modules)."),
    NoticeItem("Google Guava & Kotlin Coroutines", "Apache-2.0", "Concurrency primitives and core Android utilities."),
    NoticeItem("Google ML Kit (Language ID & On-Device Translation)", "Google APIs Terms", "Optional on-device lyrics language detection and offline translation models.")
)

private val inHouseEnginesNotices = listOf(
    NoticeItem("VinChord Kinetic Lyrics Engine", "VinChord Original", "Custom 120Hz GPU Canvas choreography featuring vocal-locked Matrix Glyph Swarm, Alien Dust Particles, and Apple-Sing inspired line/word kinetics."),
    NoticeItem("Unified Spring Motion & Predictive Back System", "VinChord Original", "Velocity-carrying Push/Pop page transitions, tactile bouncy touch responses, and low-power motion scaling.")
)

private val fontAndDataNotices = listOf(
    NoticeItem("AutoEQ Headphone Preset Catalog", "MIT", "Community-measured headphone parametric EQ targets bundled for per-route headphone tuning."),
    NoticeItem("Lora, Poppins & Dancing Script", "SIL Open Font License 1.1", "Open-licensed typography bundled for editorial headings, body copy, and lyric accents."),
    NoticeItem("Satoshi, Gambarino & Pally", "Fontshare Free Font License (ITF)", "Display and UI typography licensed under Indian Type Foundry's Fontshare Free Font License.")
)

private val lyricsProviderNotices = listOf(
    NoticeItem("LRCLIB", "Community API", "Open community synced-lyrics lookup. Queries send track title, artist, album, and duration on demand."),
    NoticeItem("lrc.red & Better Lyrics", "Community Services", "Optional synced and word-level lyrics providers; attribution remains visible in Lyrics settings."),
    NoticeItem("AMLL TTML DB", "Community Cache", "Optional word-synced TTML lyrics repository accessed via original VinChord client code.")
)

@Composable
fun LegalNoticesSettingsPage() {
    val cardColor = MaterialTheme.colorScheme.surfaceContainerLow
    val context = LocalContext.current
    val accent = LocalVinylDynamicAccent.current

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Privacy Summary
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = cardColor,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Privacy Summary (Local-First)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "VinChord stores your library, playlists, EQ profiles, and playback history strictly on-device with zero ads, analytics, or telemetry. Credentials for optional servers are encrypted using Android Keystore.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Network traffic occurs only when you use or enable: Public OTA update checks (ggpandas-netizen/VinChordOTAUpdate, no tokens sent), developer avatar caching on About App, lyrics lookups, metadata/cover art enrichment, manual audio fingerprinting, on-device ML Kit model downloads or custom AI translation, Last.fm/ListenBrainz scrobbling, or your own self-hosted Navidrome/Subsonic/Jellyfin/WebDAV server.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 2. Open-Source Libraries
        NoticeSectionCard(
            heading = "Open-Source Software & Credits",
            items = openSourceLibraries,
            cardColor = cardColor
        )

        // 3. VinChord Engines & Recent Additions
        NoticeSectionCard(
            heading = "VinChord Engines & Visual Systems",
            items = inHouseEnginesNotices,
            cardColor = cardColor
        )

        // 4. Fonts & Audio Data
        NoticeSectionCard(
            heading = "Fonts & Audio Data Attributions",
            items = fontAndDataNotices,
            cardColor = cardColor
        )

        // 5. Lyrics Providers
        NoticeSectionCard(
            heading = "Lyrics Provider Attributions",
            items = lyricsProviderNotices,
            cardColor = cardColor
        )

        // 6. Creator & VinChord License
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = cardColor,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Creator & VinChord License",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Created and maintained by ggpandas-netizen.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "https://github.com/ggpandas-netizen",
                    style = MaterialTheme.typography.labelMedium,
                    color = accent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .vinylBouncyTouch(pressedScale = 0.95f, inScrollContainer = true)
                        .clickable {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/ggpandas-netizen"))
                                )
                            }
                        }
                        .padding(vertical = 2.dp)
                )
                Text(
                    text = "Copyright © 2026–2027 VinChord. All Rights Reserved. Contact: Vinchord.official@gmail.com",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun NoticeSectionCard(
    heading: String,
    items: List<NoticeItem>,
    cardColor: androidx.compose.ui.graphics.Color
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cardColor,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = heading,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            items.forEach { item ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "${item.title} · ${item.license}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = item.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

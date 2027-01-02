package com.vinchord.player.ui.home
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.vinchord.player.ui.components.rememberAppleFling

import androidx.compose.foundation.border
import androidx.compose.ui.graphics.luminance
import com.vinchord.player.ui.theme.LocalVinylAdaptiveLayout
import com.vinchord.player.ui.theme.VinylSleeveCornerRadius
import com.vinchord.player.ui.theme.VinylSleeveShape
import com.vinchord.player.ui.theme.floatingAlbumShadow
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import android.os.Build
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.vinchord.player.analytics.TopPicksRecommendationEngine
import com.vinchord.player.data.local.ListeningEventEntity
import com.vinchord.player.data.local.PlaylistEntity
import com.vinchord.player.data.local.TrackEntity
import com.vinchord.player.ui.components.VinylArtBucket
import com.vinchord.player.ui.components.rememberVinylArtRequest
import com.vinchord.player.ui.theme.LocalVinylFontRoles
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import com.vinchord.player.ui.theme.LocalPowerRenderPolicy
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.platform.LocalContext
import com.vinchord.player.ui.components.prefetchVinylArt

private data class TopPickItem(
    val id: String,
    val badge: String,
    val kindLabel: String,
    val title: String,
    val subtitle: String,
    val artworkUri: String,
    val useAnimatedAbstract: Boolean,
    val palette: Triple<Color, Color, Color>,
    val tracks: List<TrackEntity>
)

private val ABSTRACT_PALETTES = listOf(
    Triple(Color(0xFF38BDF8), Color(0xFF1E3A8A), Color(0xFF2DD4BF)), // Arctic Borealis
    Triple(Color(0xFFA78BFA), Color(0xFF3B0764), Color(0xFFF472B6)), // Twilight Silk
    Triple(Color(0xFF34D399), Color(0xFF064E3B), Color(0xFF38BDF8)), // Coastal Emerald
    Triple(Color(0xFFFBBF24), Color(0xFF7C2D12), Color(0xFFFB7185)), // Solar Dusk
    Triple(Color(0xFF60A5FA), Color(0xFF1E1B4B), Color(0xFF818CF8)), // Nordic Indigo
    Triple(Color(0xFFE879F9), Color(0xFF312E81), Color(0xFF22D3EE))  // Orchid Tide
)

/**
 * Phase D — "Top Picks for You":
 * Habit-learning mixed horizontal carousel of curated playlists + songs with live abstract
 * animated gradient cards. Learns locally from genre, play counts, favourites, and recency,
 * and alternates picks on every launch or manual refresh.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TopPicksForYouSection(
    allTracks: List<TrackEntity>,
    habitRankedTracks: List<TrackEntity>,
    playlists: List<PlaylistEntity>,
    reducedMotion: Boolean,
    isHomeScrolling: () -> Boolean = { false },
    onPlayTracks: (List<TrackEntity>, Int) -> Unit,
    onHoldTracks: (String, List<TrackEntity>) -> Unit,
    recentEvents: List<ListeningEventEntity> = emptyList(),
    bpmProvider: (Long) -> Double = { 0.0 }
) {
    if (allTracks.isEmpty()) return

    var refreshNonce by remember { mutableIntStateOf((System.currentTimeMillis() / 300_000L).toInt()) }

    val picks = remember(allTracks, habitRankedTracks, recentEvents, playlists, refreshNonce) {
        TopPicksRecommendationEngine.buildTopPicks(
            allTracks = allTracks,
            habitRankedTracks = habitRankedTracks,
            recentEvents = recentEvents,
            bpmProvider = bpmProvider,
            seed = refreshNonce
        ).map { rec ->
            TopPickItem(
                id = rec.id,
                badge = rec.badge,
                kindLabel = rec.kindLabel,
                title = rec.title,
                subtitle = rec.subtitle,
                artworkUri = rec.artworkUri,
                useAnimatedAbstract = rec.useAnimatedAbstract,
                palette = ABSTRACT_PALETTES[rec.paletteIndex % ABSTRACT_PALETTES.size],
                tracks = rec.tracks
            )
        }
    }
    if (picks.isEmpty()) return

    val picksContext = LocalContext.current
    LaunchedEffect(picks) {
        val heroUris = picks.take(4).mapNotNull { it.artworkUri.takeIf { u -> u.isNotBlank() } }
        if (heroUris.isNotEmpty()) {
            prefetchVinylArt(picksContext, heroUris, VinylArtBucket.HERO_720)
        }
    }

    val picksRowState = rememberLazyListState()
    val lifecycleOwner = LocalLifecycleOwner.current
    val powerPolicy = LocalPowerRenderPolicy.current
    val targetMeshFps = powerPolicy.discSpinMaxFps.coerceIn(15, 60)
    val minMeshStepNanos = (1_000_000_000L / targetMeshFps) - 1_500_000L
    val phaseAState = remember { mutableFloatStateOf(0f) }
    val phaseBState = remember { mutableFloatStateOf(0f) }
    val hasAbstractPick = remember(picks) { picks.any { it.useAnimatedAbstract || it.artworkUri.isBlank() } }
    LaunchedEffect(lifecycleOwner, reducedMotion, hasAbstractPick, minMeshStepNanos) {
        if (reducedMotion || !hasAbstractPick) return@LaunchedEffect
        val twoPi = (2.0 * PI).toFloat()
        val rateA = twoPi / 12.0f
        val rateB = twoPi / 18.5f
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var lastTickNanos = 0L
            while (true) {
                val now = withFrameNanos { it }
                if (lastTickNanos == 0L) {
                    lastTickNanos = now
                    continue
                }
                val elapsed = now - lastTickNanos
                if (elapsed < minMeshStepNanos) continue
                lastTickNanos = now
                if (!isHomeScrolling() && !picksRowState.isScrollInProgress) {
                    val dtSec = (elapsed / 1_000_000_000f).coerceIn(0f, 0.067f)
                    phaseAState.floatValue = (phaseAState.floatValue + dtSec * rateA) % twoPi
                    phaseBState.floatValue = (phaseBState.floatValue + dtSec * rateB) % twoPi
                }
            }
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Top Picks for You",
                fontFamily = LocalVinylFontRoles.current.title,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                color = MaterialTheme.colorScheme.onBackground
            )
            Surface(
                onClick = { refreshNonce++ },
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh picks",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "Refresh",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        LazyRow(
            state = picksRowState,
            flingBehavior = rememberAppleFling(),
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val cardShape = RoundedCornerShape(14.dp)
            items(picks, key = { it.id }) { pick ->
                val isAbstract = pick.useAnimatedAbstract || pick.artworkUri.isBlank()
                Box(
                    modifier = Modifier
                        .width(208.dp)
                        .height(258.dp)
                        .clip(cardShape)
                        .combinedClickable(
                            onClick = {
                                if (pick.tracks.isNotEmpty()) onPlayTracks(pick.tracks, 0)
                            },
                            onLongClick = {
                                if (pick.tracks.isNotEmpty()) onHoldTracks(pick.title, pick.tracks)
                            }
                        )
                ) {
                    if (isAbstract) {
                        val seedOffset = remember(pick.id) {
                            (kotlin.math.abs(pick.id.hashCode()) % 360) * (PI / 180.0).toFloat()
                        }
                        AuroraGlassWaveBackdrop(
                            cardId = pick.id,
                            palette = pick.palette,
                            seedOffset = seedOffset,
                            phaseAProvider = { if (reducedMotion) seedOffset else phaseAState.floatValue + seedOffset },
                            phaseBProvider = { if (reducedMotion) seedOffset * 0.7f else phaseBState.floatValue + seedOffset * 0.7f },
                            cardShape = cardShape,
                            modifier = Modifier.fillMaxSize()
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = Color.White.copy(alpha = 0.16f),
                                    modifier = Modifier.border(
                                        width = 0.75.dp,
                                        color = Color.White.copy(alpha = 0.28f),
                                        shape = RoundedCornerShape(999.dp)
                                    )
                                ) {
                                    Text(
                                        text = pick.badge,
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Default.AutoAwesome,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.88f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }

                            Text(
                                text = pick.title,
                                fontFamily = LocalVinylFontRoles.current.title,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 22.sp,
                                lineHeight = 25.sp,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                color = Color.White
                            )

                            Column {
                                Text(
                                    text = pick.kindLabel.uppercase(),
                                    color = Color.White.copy(alpha = 0.78f),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.8.sp
                                )
                                Text(
                                    text = pick.subtitle,
                                    color = Color.White.copy(alpha = 0.90f),
                                    fontSize = 11.5.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    } else {
                        // Song / Album Pick Card with real frosted glass backing behind typography
                        AsyncImage(
                            model = rememberVinylArtRequest(pick.artworkUri, VinylArtBucket.GRID_320, VinylArtBucket.THUMB_160),
                            contentDescription = pick.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )

                        // Top badge row over artwork
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color.Black.copy(alpha = 0.38f)
                            ) {
                                Text(
                                    text = pick.badge,
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.88f),
                                modifier = Modifier.size(16.dp)
                            )
                        }

                        // Smooth atmospheric bottom scrim (avoids nested hazeSource double-pass while scrolling Home)
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .fillMaxHeight(0.60f)
                                .background(
                                    Brush.verticalGradient(
                                        colorStops = arrayOf(
                                            0.00f to Color.Transparent,
                                            0.22f to Color(0xFF0C0E12).copy(alpha = 0.06f),
                                            0.45f to Color(0xFF0C0E12).copy(alpha = 0.24f),
                                            0.68f to Color(0xFF0C0E12).copy(alpha = 0.52f),
                                            0.86f to Color(0xFF0C0E12).copy(alpha = 0.74f),
                                            1.00f to Color(0xFF0C0E12).copy(alpha = 0.86f)
                                        )
                                    )
                                )
                        )
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = pick.kindLabel.uppercase(),
                                    color = Color.White.copy(alpha = 0.74f),
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.8.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = pick.title,
                                    fontFamily = LocalVinylFontRoles.current.title,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = Color.White
                                )
                                Text(
                                    text = pick.subtitle,
                                    color = Color.White.copy(alpha = 0.86f),
                                    fontSize = 11.5.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AuroraGlassWaveBackdrop(
    cardId: String,
    palette: Triple<Color, Color, Color>,
    seedOffset: Float,
    phaseAProvider: () -> Float,
    phaseBProvider: () -> Float,
    cardShape: RoundedCornerShape,
    modifier: Modifier = Modifier
) {
    val (c1, c2, c3) = palette
    val supportsGpuBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val backWavePaths = remember(cardId) { Array(4) { Path() } }
    val midWavePaths = remember(cardId) { Array(2) { Path() } }
    val baseColors = remember(c2) {
        listOf(
            Color(0xFF070A13),
            c2.copy(alpha = 0.72f),
            Color(0xFF090D18)
        )
    }

    Box(modifier = modifier) {
        // 1. Deep velvet atmospheric base
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        colors = baseColors,
                        start = Offset(0f, 0f),
                        end = Offset(600f, 900f)
                    )
                )
        )

        // 2. Deep diffused aurora wave curtains (heavily blurred on API 31+ for genuine aurora glow)
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (supportsGpuBlur) {
                        Modifier.blur(radius = 26.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle)
                    } else {
                        Modifier
                    }
                )
        ) {
            val phaseA = phaseAProvider()
            val phaseB = phaseBProvider()
            val w = size.width
            val h = size.height
            val steps = 6
            val stepX = w / steps.toFloat()

            for (layer in 0..3) {
                val path = backWavePaths[layer]
                path.reset()
                val baseY = h * (0.20f + layer * 0.19f)
                val bandThickness = h * (0.34f + (layer % 2) * 0.08f)
                val amp1 = h * (0.095f + layer * 0.015f)
                val amp2 = h * 0.045f
                val driftA = phaseA * (if (layer % 2 == 0) 1f else -1f) + layer * 1.45f + seedOffset * 0.3f
                val driftB = phaseB + layer * 0.95f

                // Top undulating aurora crest
                var prevX = -w * 0.08f
                var prevY = baseY + sin(driftA) * amp1 + cos(driftB) * amp2
                path.moveTo(prevX, prevY)
                for (i in 1..steps) {
                    val x = if (i == steps) w * 1.08f else i * stepX
                    val norm = i.toFloat() / steps.toFloat()
                    val y = baseY +
                        sin(norm * 3.6f + driftA) * amp1 +
                        cos(norm * 5.8f - driftB) * amp2
                    val midX = (prevX + x) * 0.5f
                    val midY = (prevY + y) * 0.5f
                    path.quadraticTo(prevX, prevY, midX, midY)
                    prevX = x
                    prevY = y
                }
                path.lineTo(prevX, prevY)

                // Soft lower ribbon edge
                val bottomY = (baseY + bandThickness).coerceAtMost(h * 1.15f)
                path.lineTo(w * 1.08f, bottomY)
                path.lineTo(-w * 0.08f, bottomY)
                path.close()

                val waveColor = when (layer) {
                    0 -> c2
                    1 -> c1
                    2 -> c3
                    else -> c1
                }
                val peakAlpha = when (layer) {
                    0 -> if (supportsGpuBlur) 0.85f else 0.52f
                    1 -> if (supportsGpuBlur) 0.78f else 0.44f
                    2 -> if (supportsGpuBlur) 0.72f else 0.38f
                    else -> if (supportsGpuBlur) 0.56f else 0.30f
                }

                drawPath(
                    path = path,
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to Color.Transparent,
                            0.22f to waveColor.copy(alpha = peakAlpha),
                            0.58f to waveColor.copy(alpha = peakAlpha * 0.48f),
                            1.00f to Color.Transparent
                        ),
                        startY = (baseY - amp1 - amp2).coerceAtLeast(0f),
                        endY = bottomY
                    ),
                    blendMode = BlendMode.Screen
                )
            }
        }

        // 3. Midground translucent silk flow ribbons (lighter blur for layered glass depth)
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (supportsGpuBlur) {
                        Modifier.blur(radius = 9.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle)
                    } else {
                        Modifier
                    }
                )
        ) {
            val phaseA = phaseAProvider()
            val phaseB = phaseBProvider()
            val w = size.width
            val h = size.height
            val steps = 6
            val stepX = w / steps.toFloat()

            for (layer in 0..1) {
                val path = midWavePaths[layer]
                path.reset()
                val baseY = h * (0.42f + layer * 0.24f)
                val bandHeight = h * 0.20f
                val amp = h * (0.065f + layer * 0.015f)
                val shift = phaseB * (if (layer == 0) 1f else -1f) + layer * 2.1f + phaseA * 0.5f

                var prevX = -w * 0.06f
                var prevY = baseY + sin(shift) * amp
                path.moveTo(prevX, prevY)
                for (i in 1..steps) {
                    val x = if (i == steps) w * 1.06f else i * stepX
                    val norm = i.toFloat() / steps.toFloat()
                    val y = baseY +
                        sin(norm * 4.2f + shift) * amp +
                        cos(norm * 2.6f + phaseA) * (amp * 0.45f)
                    path.quadraticTo(prevX, prevY, (prevX + x) * 0.5f, (prevY + y) * 0.5f)
                    prevX = x
                    prevY = y
                }
                path.lineTo(prevX, prevY)
                path.lineTo(w * 1.06f, baseY + bandHeight)
                path.lineTo(-w * 0.06f, baseY + bandHeight)
                path.close()

                val silkColor = if (layer == 0) c3 else c1
                drawPath(
                    path = path,
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to silkColor.copy(alpha = if (supportsGpuBlur) 0.34f else 0.22f),
                            0.35f to silkColor.copy(alpha = if (supportsGpuBlur) 0.16f else 0.10f),
                            1.00f to Color.Transparent
                        ),
                        startY = (baseY - amp * 1.5f).coerceAtLeast(0f),
                        endY = baseY + bandHeight
                    ),
                    blendMode = BlendMode.Screen
                )
            }
        }

        // 4. Frosted glass container sheen + bottom typography legibility scrim
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        colorStops = arrayOf(
                            0.00f to Color.White.copy(alpha = 0.16f),
                            0.32f to Color.White.copy(alpha = 0.05f),
                            0.65f to Color.Transparent,
                            1.00f to Color.White.copy(alpha = 0.04f)
                        ),
                        start = Offset(0f, 0f),
                        end = Offset(600f, 800f)
                    )
                )
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to Color.Black.copy(alpha = 0.08f),
                            0.42f to Color.Black.copy(alpha = 0.10f),
                            0.72f to Color.Black.copy(alpha = 0.30f),
                            1.00f to Color.Black.copy(alpha = 0.62f)
                        )
                    )
                )
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.32f),
                            Color.White.copy(alpha = 0.09f),
                            Color.White.copy(alpha = 0.18f)
                        )
                    ),
                    shape = cardShape
                )
        )
    }
}

/**
 * Phase D — "Recently Added" horizontal section sorted strictly newest-first by `dateAdded`.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RecentlyAddedHomeSection(
    recentlyAdded: List<TrackEntity>,
    onSeeAllClick: () -> Unit,
    onPlayTracks: (List<TrackEntity>, Int) -> Unit,
    onHoldTracks: (String, List<TrackEntity>) -> Unit
) {
    val sortedNewest = remember(recentlyAdded) {
        recentlyAdded.sortedByDescending { it.dateAdded }.take(15)
    }
    if (sortedNewest.isEmpty()) return
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val adaptive = LocalVinylAdaptiveLayout.current
    val uniformSleeveSize = when {
        adaptive.isUltraTabletLandscape -> 156.dp
        adaptive.isTabletExpanded -> 144.dp
        adaptive.useNavRail -> 132.dp
        else -> 124.dp
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .combinedClickable(onClick = onSeeAllClick, onLongClick = {})
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = "Recently Added",
                fontFamily = LocalVinylFontRoles.current.title,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = MaterialTheme.colorScheme.onBackground
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Open Recently Added",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        LazyRow(
            flingBehavior = rememberAppleFling(),
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(sortedNewest.size, key = { idx -> "recent_${sortedNewest[idx].id}" }) { idx ->
                val track = sortedNewest[idx]
                Column(
                    modifier = Modifier
                        .width(uniformSleeveSize)
                        .combinedClickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onPlayTracks(sortedNewest, idx) },
                            onLongClick = { onHoldTracks(track.title, listOf(track)) }
                        )
                ) {
                    Box(
                        modifier = Modifier
                            .size(uniformSleeveSize)
                            .floatingAlbumShadow(cornerRadius = VinylSleeveCornerRadius, isDark = isDark)
                            .clip(VinylSleeveShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .border(
                                width = 0.5.dp,
                                color = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.07f),
                                shape = VinylSleeveShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (track.displaySleeveUri.isNotBlank()) {
                            AsyncImage(
                                model = rememberVinylArtRequest(track.displaySleeveUri, VinylArtBucket.GRID_320, VinylArtBucket.THUMB_160),
                                contentDescription = track.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.MusicNote,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(7.dp))
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = track.artist,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

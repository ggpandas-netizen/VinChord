package com.vinchord.player.ui.home
import androidx.compose.foundation.interaction.MutableInteractionSource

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
import androidx.compose.ui.draw.clip
import android.os.Build
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.vinchord.player.data.local.PlaylistEntity
import com.vinchord.player.data.local.TrackEntity
import com.vinchord.player.ui.components.VinylArtBucket
import com.vinchord.player.ui.components.rememberVinylArtRequest
import com.vinchord.player.ui.theme.LocalVinylFontRoles
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import com.vinchord.player.ui.theme.LocalPowerRenderPolicy
import androidx.compose.runtime.LaunchedEffect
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
    Triple(Color(0xFF1D8AA3), Color(0xFF2D3A8C), Color(0xFF10B981)),
    Triple(Color(0xFFE04B5A), Color(0xFF7C2D6A), Color(0xFFF59E0B)),
    Triple(Color(0xFF7C3AED), Color(0xFFDB2777), Color(0xFF2563EB)),
    Triple(Color(0xFFD97706), Color(0xFF991B1B), Color(0xFFEC4899)),
    Triple(Color(0xFF059669), Color(0xFF0F766E), Color(0xFF84CC16)),
    Triple(Color(0xFF0284C7), Color(0xFF4338CA), Color(0xFF14B8A6))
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
    onPlayTracks: (List<TrackEntity>, Int) -> Unit,
    onHoldTracks: (String, List<TrackEntity>) -> Unit
) {
    if (allTracks.isEmpty()) return

    var refreshNonce by remember { mutableIntStateOf((System.currentTimeMillis() / 300_000L).toInt()) }

    val picks = remember(allTracks, habitRankedTracks, playlists, refreshNonce) {
        buildHabitTopPicks(allTracks, habitRankedTracks, playlists, refreshNonce)
    }
    if (picks.isEmpty()) return

    val picksContext = LocalContext.current
    LaunchedEffect(picks) {
        val heroUris = picks.take(4).mapNotNull { it.artworkUri.takeIf { u -> u.isNotBlank() } }
        if (heroUris.isNotEmpty()) {
            prefetchVinylArt(picksContext, heroUris, VinylArtBucket.HERO_720)
        }
    }

    val infinite = if (!reducedMotion) rememberInfiniteTransition(label = "topPicksAbstractMesh") else null
    val phaseAState = infinite?.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5_800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "abstractPhaseA"
    )
    val phaseBState = infinite?.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 8_400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "abstractPhaseB"
    )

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
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(picks, key = { it.id }) { pick ->
                Box(
                    modifier = Modifier
                        .width(208.dp)
                        .height(258.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .combinedClickable(
                            onClick = {
                                if (pick.tracks.isNotEmpty()) onPlayTracks(pick.tracks, 0)
                            },
                            onLongClick = {
                                if (pick.tracks.isNotEmpty()) onHoldTracks(pick.title, pick.tracks)
                            }
                        )
                ) {
                    val isAbstract = pick.useAnimatedAbstract || pick.artworkUri.isBlank()
                    val cardHazeState = remember(pick.id) { HazeState() }

                    if (isAbstract) {
                        val seedOffset = remember(pick.id) { (kotlin.math.abs(pick.id.hashCode()) % 360) * (PI / 180.0).toFloat() }
                        val (c1, c2, c3) = pick.palette
                        val wavePath = remember(pick.id) { Path() }
                        val baseColors = remember(c2) { listOf(Color(0xFF0D0F16), c2.copy(alpha = 0.42f), Color(0xFF0B0D12)) }
                        val orb1Colors = remember(c1) { listOf(c1.copy(alpha = 0.92f), Color.Transparent) }
                        val orb2Colors = remember(c2) { listOf(c2.copy(alpha = 0.86f), Color.Transparent) }
                        val orb3Colors = remember(c3) { listOf(c3.copy(alpha = 0.78f), Color.Transparent) }

                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val w = size.width
                            val h = size.height
                            val tA = if (reducedMotion) seedOffset else (phaseAState?.value ?: 0f) + seedOffset
                            val tB = if (reducedMotion) seedOffset * 0.7f else (phaseBState?.value ?: 0f) + seedOffset * 0.7f

                            // Deep atmospheric base
                            drawRect(
                                brush = Brush.linearGradient(
                                    colors = baseColors,
                                    start = Offset(0f, 0f),
                                    end = Offset(w, h)
                                )
                            )

                            // 3 luminous aurora orbs sweeping across wide Lissajous paths
                            val o1 = Offset(w * (0.48f + 0.34f * cos(tA)), h * (0.34f + 0.28f * sin(tB)))
                            val o2 = Offset(w * (0.52f - 0.32f * sin(tB)), h * (0.68f + 0.24f * cos(tA)))
                            val o3 = Offset(w * (0.50f + 0.28f * cos(tA - tB * 0.5f)), h * (0.48f - 0.30f * sin(tA)))

                            drawCircle(
                                brush = Brush.radialGradient(orb1Colors, center = o1, radius = w * 0.62f),
                                radius = w * 0.62f,
                                center = o1
                            )
                            drawCircle(
                                brush = Brush.radialGradient(orb2Colors, center = o2, radius = w * 0.58f),
                                radius = w * 0.58f,
                                center = o2
                            )
                            drawCircle(
                                brush = Brush.radialGradient(orb3Colors, center = o3, radius = w * 0.50f),
                                radius = w * 0.50f,
                                center = o3
                            )

                            // Flowing kinetic silk ribbons (reuses single pre-allocated Path per card)
                            for (layer in 0..2) {
                                val baseY = h * (0.36f + layer * 0.19f)
                                val amp = h * (0.09f + layer * 0.025f)
                                val shift = tA + layer * 1.35f
                                val ribbonColor = when (layer) {
                                    0 -> c3
                                    1 -> c1
                                    else -> c2
                                }
                                wavePath.reset()
                                wavePath.moveTo(0f, baseY + sin(shift) * amp)
                                wavePath.cubicTo(
                                    w * 0.33f, baseY + cos(shift + 0.8f) * amp * 1.45f,
                                    w * 0.66f, baseY - sin(tB + layer * 1.1f) * amp * 1.45f,
                                    w, baseY + cos(shift + 1.6f) * amp
                                )
                                wavePath.lineTo(w, h)
                                wavePath.lineTo(0f, h)
                                wavePath.close()
                                drawPath(
                                    path = wavePath,
                                    brush = Brush.verticalGradient(
                                        colors = listOf(
                                            ribbonColor.copy(alpha = 0.26f),
                                            ribbonColor.copy(alpha = 0.04f)
                                        ),
                                        startY = baseY - amp,
                                        endY = h
                                    )
                                )
                                val crestPath = Path().apply {
                                    moveTo(0f, baseY + sin(shift) * amp)
                                    cubicTo(
                                        w * 0.33f, baseY + cos(shift + 0.8f) * amp * 1.45f,
                                        w * 0.66f, baseY - sin(tB + layer * 1.1f) * amp * 1.45f,
                                        w, baseY + cos(shift + 1.6f) * amp
                                    )
                                }
                                drawPath(
                                    path = crestPath,
                                    color = Color.White.copy(alpha = 0.16f - layer * 0.03f),
                                    style = Stroke(width = 1.2.dp.toPx())
                                )
                            }
                        }

                        // Smooth eased atmospheric legibility gradient on abstract cards
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colorStops = arrayOf(
                                            0.0f to Color.Black.copy(alpha = 0.05f),
                                            0.35f to Color.Black.copy(alpha = 0.10f),
                                            0.62f to Color.Black.copy(alpha = 0.24f),
                                            0.84f to Color.Black.copy(alpha = 0.48f),
                                            1.0f to Color.Black.copy(alpha = 0.68f)
                                        )
                                    )
                                )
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
                                    color = Color.Black.copy(alpha = 0.30f)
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
                                    tint = Color.White.copy(alpha = 0.86f),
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
                            modifier = Modifier
                                .fillMaxSize()
                                .hazeSource(state = cardHazeState)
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

                        // Seamless progressive hazy bottom blur + eased atmospheric scrim (zero hard seam)
                        val useRealBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                            !LocalPowerRenderPolicy.current.isLowBatteryMode
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .fillMaxHeight(0.58f)
                                .then(
                                    if (useRealBlur) {
                                        Modifier.hazeBlur(
                                            input = HazeInput.Sources(cardHazeState),
                                            style = TopPickCardBlurStyle,
                                            performanceMode = HazePerformanceMode.Performance
                                        )
                                    } else {
                                        Modifier
                                    }
                                )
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

private fun buildHabitTopPicks(
    allTracks: List<TrackEntity>,
    habitRankedTracks: List<TrackEntity>,
    playlists: List<PlaylistEntity>,
    seed: Int
): List<TopPickItem> {
    val rng = Random(seed)
    val result = mutableListOf<TopPickItem>()

    // 1. Habit-learned genre mix (weighted by playCount + favourites)
    val topGenres = allTracks
        .filter { it.genre.isNotBlank() }
        .groupBy { it.genre.trim() }
        .entries
        .sortedByDescending { (_, list) -> list.sumOf { (it.playCount * 2) + (if (it.isFavourite) 4 else 1) } }

    topGenres.firstOrNull()?.let { (genreName, gTracks) ->
        val shuffled = gTracks.shuffled(rng)
        val artistsLine = shuffled.map { it.artist }.distinct().take(3).joinToString(", ")
        result.add(
            TopPickItem(
                id = "habit_genre_${genreName}_$seed",
                badge = "Habit Mix",
                kindLabel = "Playlist",
                title = "$genreName Flow",
                subtitle = "$artistsLine & more",
                artworkUri = "",
                useAnimatedAbstract = true,
                palette = ABSTRACT_PALETTES[kotlin.math.abs(seed) % ABSTRACT_PALETTES.size],
                tracks = shuffled
            )
        )
    }

    // 2. Spotlight Song from listening habits / library (alternates on launch)
    val songPool = (habitRankedTracks.take(12) + allTracks.shuffled(rng).take(12)).distinctBy { it.id }
    songPool.firstOrNull()?.let { leadSong ->
        result.add(
            TopPickItem(
                id = "pick_song_1_${leadSong.id}",
                badge = if (leadSong.isFavourite) "Favourite" else "For You",
                kindLabel = "From Your Library",
                title = leadSong.title,
                subtitle = "${leadSong.artist} · ${leadSong.album}",
                artworkUri = leadSong.displaySleeveUri,
                useAnimatedAbstract = leadSong.displaySleeveUri.isBlank(),
                palette = ABSTRACT_PALETTES[(kotlin.math.abs(seed) + 1) % ABSTRACT_PALETTES.size],
                tracks = listOf(leadSong) + songPool.filterNot { it.id == leadSong.id }.take(15)
            )
        )
    }

    // 3. Discovery / Rediscover Abstract Mix (tracks with fewer plays + favourite artists)
    val favArtists = allTracks.filter { it.isFavourite || it.playCount >= 2 }.map { it.artist }.toSet()
    val discoveryTracks = allTracks
        .sortedBy { it.playCount }
        .sortedByDescending { if (it.artist in favArtists) 1 else 0 }
        .take(20)
        .shuffled(rng)
    if (discoveryTracks.isNotEmpty()) {
        val artistsLine = discoveryTracks.map { it.artist }.distinct().take(3).joinToString(", ")
        result.add(
            TopPickItem(
                id = "habit_discover_$seed",
                badge = "Daily Mix",
                kindLabel = "Playlist",
                title = "Vinyl Discovery",
                subtitle = "$artistsLine & more",
                artworkUri = "",
                useAnimatedAbstract = true,
                palette = ABSTRACT_PALETTES[(kotlin.math.abs(seed) + 2) % ABSTRACT_PALETTES.size],
                tracks = discoveryTracks
            )
        )
    }

    // 4. Second Song/Album Pick (alternating)
    songPool.drop(1).firstOrNull()?.let { secondSong ->
        result.add(
            TopPickItem(
                id = "pick_song_2_${secondSong.id}",
                badge = "In Rotation",
                kindLabel = "Song Pick",
                title = secondSong.title,
                subtitle = "${secondSong.artist} · ${secondSong.album}",
                artworkUri = secondSong.displaySleeveUri,
                useAnimatedAbstract = secondSong.displaySleeveUri.isBlank(),
                palette = ABSTRACT_PALETTES[(kotlin.math.abs(seed) + 3) % ABSTRACT_PALETTES.size],
                tracks = listOf(secondSong) + allTracks.shuffled(rng).take(15)
            )
        )
    }

    // 5. Second Genre / Favourites Abstract Mix
    val favs = allTracks.filter { it.isFavourite }.shuffled(rng)
    if (favs.isNotEmpty()) {
        val artistsLine = favs.map { it.artist }.distinct().take(3).joinToString(", ")
        result.add(
            TopPickItem(
                id = "habit_favs_$seed",
                badge = "Your Taste",
                kindLabel = "Playlist",
                title = "Liked Essentials",
                subtitle = "$artistsLine & more",
                artworkUri = "",
                useAnimatedAbstract = true,
                palette = ABSTRACT_PALETTES[(kotlin.math.abs(seed) + 4) % ABSTRACT_PALETTES.size],
                tracks = favs
            )
        )
    }

    return result
}

private val TopPickCardBlurStyle = HazeBlurStyle {
    blurEnabled(true)
    blurRadius(26.dp)
    backgroundColor(Color(0xFF0E1014))
    colorEffects(emptyList())
    fallbackColorEffect(HazeColorEffect.tint(Color(0xFF0E1014).copy(alpha = 0.62f)))
    noiseFactor(0.03f)
    progressive(
        HazeProgressive.verticalGradient(
            startIntensity = 0f,
            endIntensity = 1f
        )
    )
}

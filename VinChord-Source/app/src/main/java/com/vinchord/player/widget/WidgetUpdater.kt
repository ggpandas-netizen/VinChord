package com.vinchord.player.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Bundle
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.vinchord.player.MainActivity
import com.vinchord.player.R
import com.vinchord.player.playback.VinChordPlaybackService
import kotlin.math.roundToInt

data class WidgetPlaybackSnapshot(
    val trackId: Long = -1L,
    val title: String = "",
    val artist: String = "",
    val artworkUri: String = "",
    val isPlaying: Boolean = false,
    val isFavourite: Boolean = false,
    val progressPercent: Int = 0,
    val durationMs: Long = 0L,
    val formatLabel: String = ""
)

data class WidgetLyricsLines(
    val prevLine: String = "",
    val currLine: String = "",
    val nextLine: String = ""
)

object WidgetUpdater {
    @Volatile
    private var lastSnapshot = WidgetPlaybackSnapshot()

    @Volatile
    private var lastLyricsLines = WidgetLyricsLines()

    @Volatile
    private var cachedArtUri: String = ""

    @Volatile
    private var cachedArtBitmap: Bitmap? = null

    @Volatile
    private var cachedLyricsCardKey: String = ""

    @Volatile
    private var cachedLyricsCardBitmap: Bitmap? = null

    fun hasActiveLyricsWidgets(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        return manager.getAppWidgetIds(ComponentName(context, LiveLyricsWidgetProvider::class.java)).isNotEmpty()
    }

    /**
     * Event-driven update for all 8 minimal floating widgets (four 4x1 + 2x2 to 4x4).
     * Never runs on a polling timer; only invoked on track change, play/pause, favorite, or resize.
     */
    fun updateAll(context: Context, snapshot: WidgetPlaybackSnapshot) {
        lastSnapshot = snapshot
        val manager = AppWidgetManager.getInstance(context)

        val smallIds = manager.getAppWidgetIds(ComponentName(context, SmallVinylWidgetProvider::class.java))
        val plaqueIds = manager.getAppWidgetIds(ComponentName(context, TypographyPlaqueWidgetProvider::class.java))
        val monoIds = manager.getAppWidgetIds(ComponentName(context, TypographyMonoWidgetProvider::class.java))
        val floatBarIds = manager.getAppWidgetIds(ComponentName(context, FloatingSleeveBarWidgetProvider::class.java))
        val pocketIds = manager.getAppWidgetIds(ComponentName(context, LargeSleeveWidgetProvider::class.java))
        val gatefoldIds = manager.getAppWidgetIds(ComponentName(context, MediumVinylWidgetProvider::class.java))
        val lyricsIds = manager.getAppWidgetIds(ComponentName(context, LiveLyricsWidgetProvider::class.java))
        val collectorIds = manager.getAppWidgetIds(ComponentName(context, CollectorShowcaseWidgetProvider::class.java))

        if (smallIds.isEmpty() && plaqueIds.isEmpty() && monoIds.isEmpty() && floatBarIds.isEmpty() &&
            pocketIds.isEmpty() && gatefoldIds.isEmpty() && lyricsIds.isEmpty() && collectorIds.isEmpty()
        ) {
            return
        }

        val isDark = isSystemNightMode(context)
        val artBitmap = resolveArtworkCached(context, snapshot.artworkUri)
        val palette = WidgetArtworkRenderer.extractPalette(artBitmap, isDark)
        val invertedPalette = WidgetArtworkRenderer.extractPalette(artBitmap, !isDark)
        val openAppIntent = createOpenAppIntent(context)

        if (smallIds.isNotEmpty()) updateOverhangDisc4x1(context, manager, smallIds, snapshot, artBitmap, palette, isDark, openAppIntent)
        if (plaqueIds.isNotEmpty()) updateTypoPlaque4x1(context, manager, plaqueIds, snapshot, palette, isDark, openAppIntent)
        if (monoIds.isNotEmpty()) updateTypoMono4x1(context, manager, monoIds, snapshot, invertedPalette, !isDark, openAppIntent)
        if (floatBarIds.isNotEmpty()) updateFloatingSleeve4x1(context, manager, floatBarIds, snapshot, artBitmap, palette, isDark, openAppIntent)
        if (pocketIds.isNotEmpty()) updateDiscPocket2x2(context, manager, pocketIds, snapshot, artBitmap, palette, isDark, openAppIntent)
        if (gatefoldIds.isNotEmpty()) updateSplitGatefold4x2(context, manager, gatefoldIds, snapshot, artBitmap, palette, isDark, openAppIntent)
        if (lyricsIds.isNotEmpty()) updateLiveLyricsFull(context, manager, lyricsIds, snapshot, lastLyricsLines, artBitmap, palette, isDark, openAppIntent)
        if (collectorIds.isNotEmpty()) updateCollectorShowcase4x4(context, manager, collectorIds, snapshot, artBitmap, palette, isDark, openAppIntent)
    }

    /**
     * Pushes a lyric-line update to all pinned Live Lyrics widgets using cached card bitmaps
     * and full `updateAppWidget` (prevents OEM launchers like OxygenOS/ColorOS/HyperOS from
     * silently dropping `partiallyUpdateAppWidget` on auto-sizing TextViews).
     */
    fun updateLiveLyricsTextOnly(context: Context, lines: WidgetLyricsLines) {
        lastLyricsLines = lines
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, LiveLyricsWidgetProvider::class.java))
        if (ids.isEmpty()) return

        val snapshot = lastSnapshot
        val isDark = isSystemNightMode(context)
        val artBitmap = resolveArtworkCached(context, snapshot.artworkUri)
        val palette = WidgetArtworkRenderer.extractPalette(artBitmap, isDark)
        val openAppIntent = createOpenAppIntent(context)
        updateLiveLyricsFull(context, manager, ids, snapshot, lines, artBitmap, palette, isDark, openAppIntent)
    }

    fun refreshFromLastState(context: Context) {
        updateAll(context, lastSnapshot)
    }

    private fun resolveWidgetPixels(
        manager: AppWidgetManager,
        widgetId: Int,
        defaultW: Int,
        defaultH: Int,
        maxEdge: Int = 460
    ): Pair<Int, Int> {
        val opts = runCatching { manager.getAppWidgetOptions(widgetId) }.getOrNull()
        val wDp = opts?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)?.takeIf { it > 0 } ?: defaultW
        val hDp = opts?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)?.takeIf { it > 0 } ?: defaultH
        val scale = (maxEdge.toFloat() / maxOf(wDp, hDp).coerceAtLeast(1)).coerceAtMost(2.0f)
        return Pair((wDp * scale).roundToInt().coerceAtLeast(140), (hDp * scale).roundToInt().coerceAtLeast(80))
    }

    private fun barCornerRadius(heightPx: Int): Float = (heightPx * 0.16f).coerceIn(11f, 16f)

    private fun cardCornerRadius(widthPx: Int, heightPx: Int): Float =
        (minOf(widthPx, heightPx) * 0.075f).coerceIn(14f, 20f)

    // 4x1 #1: Overhang Disc Bar
    private fun updateOverhangDisc4x1(
        context: Context,
        manager: AppWidgetManager,
        ids: IntArray,
        snapshot: WidgetPlaybackSnapshot,
        artBitmap: Bitmap?,
        palette: WidgetPalette,
        isDark: Boolean,
        openAppIntent: PendingIntent
    ) {
        val title = snapshot.title.ifBlank { context.getString(R.string.widget_empty_title) }
        val artist = snapshot.artist.ifBlank { context.getString(R.string.widget_empty_artist) }
        val pillBg = WidgetArtworkRenderer.renderCirclePill(72, palette.accentPillBg)

        for (id in ids) {
            val (w, h) = resolveWidgetPixels(manager, id, 300, 82, 460)
            val cardBg = WidgetArtworkRenderer.renderOverhangDiscCard(
                widthPx = w,
                heightPx = h,
                radiusPx = barCornerRadius(h),
                palette = palette,
                isDark = isDark,
                artBitmap = artBitmap
            )
            val views = RemoteViews(context.packageName, R.layout.widget_small)
            views.setImageViewBitmap(R.id.widget_card_bg, cardBg)
            views.setImageViewBitmap(R.id.widget_play_pill_bg, pillBg)

            views.setTextViewText(R.id.widget_title, title)
            views.setTextColor(R.id.widget_title, palette.primaryText)
            views.setTextViewText(R.id.widget_artist, artist)
            views.setTextColor(R.id.widget_artist, palette.secondaryText)

            views.setImageViewResource(R.id.widget_play_pause, if (snapshot.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play)
            views.setInt(R.id.widget_play_pause, "setColorFilter", palette.accentPillIcon)
            views.setInt(R.id.widget_prev, "setColorFilter", palette.secondaryText)
            views.setInt(R.id.widget_next, "setColorFilter", palette.secondaryText)

            views.setOnClickPendingIntent(R.id.widget_root, openAppIntent)
            views.setOnClickPendingIntent(R.id.widget_play_pause, broadcastActionIntent(context, VinChordPlaybackService.ACTION_TOGGLE_PLAY, 101))
            views.setOnClickPendingIntent(R.id.widget_prev, broadcastActionIntent(context, VinChordPlaybackService.ACTION_PREVIOUS, 102))
            views.setOnClickPendingIntent(R.id.widget_next, broadcastActionIntent(context, VinChordPlaybackService.ACTION_NEXT, 103))
            manager.updateAppWidget(id, views)
        }
    }

    // 4x1 #2: Editorial Plaque (Pure Centered Typography, Zero Buttons — Framed Serif Gallery)
    private fun updateTypoPlaque4x1(
        context: Context,
        manager: AppWidgetManager,
        ids: IntArray,
        snapshot: WidgetPlaybackSnapshot,
        palette: WidgetPalette,
        isDark: Boolean,
        openAppIntent: PendingIntent
    ) {
        val title = snapshot.title.ifBlank { context.getString(R.string.widget_empty_title) }
        val artist = snapshot.artist.ifBlank { context.getString(R.string.widget_empty_artist) }
        val dash = WidgetArtworkRenderer.renderRoundedBar(38, 3, palette.accentPillBg)

        for (id in ids) {
            val (w, h) = resolveWidgetPixels(manager, id, 300, 76, 460)
            val cardBg = WidgetArtworkRenderer.renderFloatingCard(
                widthPx = w,
                heightPx = h,
                radiusPx = barCornerRadius(h),
                palette = palette,
                isDark = isDark,
                galleryInsetFrame = true
            )
            val views = RemoteViews(context.packageName, R.layout.widget_typo_plaque)
            views.setImageViewBitmap(R.id.widget_card_bg, cardBg)
            views.setImageViewBitmap(R.id.widget_micro_dash, dash)
            views.setTextViewText(R.id.widget_title, title)
            views.setTextColor(R.id.widget_title, palette.primaryText)
            views.setTextViewText(R.id.widget_artist, artist)
            views.setTextColor(R.id.widget_artist, palette.secondaryText)
            views.setOnClickPendingIntent(R.id.widget_root, openAppIntent)
            manager.updateAppWidget(id, views)
        }
    }

    // 4x1 #3: Studio Index (Pure Centered Typography, Zero Buttons — Inverted High-Contrast Studio Label)
    private fun updateTypoMono4x1(
        context: Context,
        manager: AppWidgetManager,
        ids: IntArray,
        snapshot: WidgetPlaybackSnapshot,
        palette: WidgetPalette,
        isDarkCard: Boolean,
        openAppIntent: PendingIntent
    ) {
        val title = snapshot.title.ifBlank { context.getString(R.string.widget_empty_title) }
        val artist = snapshot.artist.ifBlank { context.getString(R.string.widget_empty_artist) }

        for (id in ids) {
            val (w, h) = resolveWidgetPixels(manager, id, 300, 76, 460)
            val cardBg = WidgetArtworkRenderer.renderFloatingCard(
                widthPx = w,
                heightPx = h,
                radiusPx = barCornerRadius(h) * 0.85f,
                palette = palette,
                isDark = isDarkCard,
                studioIndexHairlines = true
            )
            val views = RemoteViews(context.packageName, R.layout.widget_typo_mono)
            views.setImageViewBitmap(R.id.widget_card_bg, cardBg)
            views.setTextViewText(R.id.widget_artist, artist)
            views.setTextColor(R.id.widget_artist, palette.secondaryText)
            views.setTextViewText(R.id.widget_title, title)
            views.setTextColor(R.id.widget_title, palette.primaryText)
            views.setOnClickPendingIntent(R.id.widget_root, openAppIntent)
            manager.updateAppWidget(id, views)
        }
    }

    // 4x1 #4: Floating Sleeve Bar
    private fun updateFloatingSleeve4x1(
        context: Context,
        manager: AppWidgetManager,
        ids: IntArray,
        snapshot: WidgetPlaybackSnapshot,
        artBitmap: Bitmap?,
        palette: WidgetPalette,
        isDark: Boolean,
        openAppIntent: PendingIntent
    ) {
        val title = snapshot.title.ifBlank { context.getString(R.string.widget_empty_title) }
        val artist = snapshot.artist.ifBlank { context.getString(R.string.widget_empty_artist) }
        val sleeveBmp = WidgetArtworkRenderer.renderRoundedSleeveBitmap(144, 0.12f, artBitmap, withShadow = true)
        val pillBg = WidgetArtworkRenderer.renderCirclePill(72, palette.accentPillBg)

        for (id in ids) {
            val (w, h) = resolveWidgetPixels(manager, id, 300, 78, 460)
            val cardBg = WidgetArtworkRenderer.renderFloatingCard(
                widthPx = w,
                heightPx = h,
                radiusPx = barCornerRadius(h),
                palette = palette,
                isDark = isDark,
                leftInsetPx = 9f,
                topInsetPx = 8f,
                rightInsetPx = 9f,
                bottomInsetPx = 13f
            )
            val views = RemoteViews(context.packageName, R.layout.widget_floating_sleeve_bar)
            views.setImageViewBitmap(R.id.widget_card_bg, cardBg)
            views.setImageViewBitmap(R.id.widget_artwork, sleeveBmp)
            views.setImageViewBitmap(R.id.widget_play_pill_bg, pillBg)

            views.setTextViewText(R.id.widget_title, title)
            views.setTextColor(R.id.widget_title, palette.primaryText)
            views.setTextViewText(R.id.widget_artist, artist)
            views.setTextColor(R.id.widget_artist, palette.secondaryText)

            views.setImageViewResource(R.id.widget_fav, if (snapshot.isFavourite) R.drawable.ic_widget_fav_filled else R.drawable.ic_widget_fav_outline)
            views.setInt(R.id.widget_fav, "setColorFilter", if (snapshot.isFavourite) palette.accentPillBg else palette.secondaryText)
            views.setImageViewResource(R.id.widget_play_pause, if (snapshot.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play)
            views.setInt(R.id.widget_play_pause, "setColorFilter", palette.accentPillIcon)

            views.setOnClickPendingIntent(R.id.widget_root, openAppIntent)
            views.setOnClickPendingIntent(R.id.widget_play_pause, broadcastActionIntent(context, VinChordPlaybackService.ACTION_TOGGLE_PLAY, 141))
            views.setOnClickPendingIntent(R.id.widget_fav, broadcastActionIntent(context, VinChordPlaybackService.ACTION_TOGGLE_FAVOURITE, 142))
            manager.updateAppWidget(id, views)
        }
    }

    // 2x2 (scalable up to 4x4): Top-Pocket Disc Tile
    private fun updateDiscPocket2x2(
        context: Context,
        manager: AppWidgetManager,
        ids: IntArray,
        snapshot: WidgetPlaybackSnapshot,
        artBitmap: Bitmap?,
        palette: WidgetPalette,
        isDark: Boolean,
        openAppIntent: PendingIntent
    ) {
        val title = snapshot.title.ifBlank { context.getString(R.string.widget_empty_title) }
        val artist = snapshot.artist.ifBlank { context.getString(R.string.widget_empty_artist) }
        val microDash = WidgetArtworkRenderer.renderRoundedBar(48, 4, palette.accentPillBg)
        val statusLabel = when {
            snapshot.title.isBlank() -> "TAP TO PLAY"
            snapshot.durationMs > 0L -> "${if (snapshot.isPlaying) "PLAYING" else "PAUSED"} · ${formatDuration(snapshot.durationMs)}"
            snapshot.isPlaying -> "PLAYING"
            else -> "PAUSED"
        }

        for (id in ids) {
            val (w, h) = resolveWidgetPixels(manager, id, 180, 180, 420)
            val cardBg = WidgetArtworkRenderer.renderPocketDiscCard(
                widthPx = w,
                heightPx = h,
                radiusPx = cardCornerRadius(w, h),
                palette = palette,
                isDark = isDark,
                artBitmap = artBitmap
            )

            val views = RemoteViews(context.packageName, R.layout.widget_large_sleeve)
            views.setImageViewBitmap(R.id.widget_card_bg, cardBg)
            views.setImageViewBitmap(R.id.widget_micro_dash, microDash)

            views.setInt(R.id.widget_waveform, "setColorFilter", palette.secondaryText)
            views.setTextViewText(R.id.widget_artist, artist)
            views.setTextColor(R.id.widget_artist, palette.secondaryText)
            views.setTextViewText(R.id.widget_title, title)
            views.setTextColor(R.id.widget_title, palette.primaryText)
            views.setTextViewText(R.id.widget_play_pause, statusLabel)
            views.setTextColor(R.id.widget_play_pause, palette.primaryText)
            views.setInt(R.id.widget_prev, "setColorFilter", palette.secondaryText)
            views.setInt(R.id.widget_next, "setColorFilter", palette.secondaryText)

            views.setOnClickPendingIntent(R.id.widget_root, openAppIntent)
            views.setOnClickPendingIntent(R.id.widget_play_pause, broadcastActionIntent(context, VinChordPlaybackService.ACTION_TOGGLE_PLAY, 121))
            views.setOnClickPendingIntent(R.id.widget_prev, broadcastActionIntent(context, VinChordPlaybackService.ACTION_PREVIOUS, 122))
            views.setOnClickPendingIntent(R.id.widget_next, broadcastActionIntent(context, VinChordPlaybackService.ACTION_NEXT, 123))
            manager.updateAppWidget(id, views)
        }
    }

    // 4x2 (scalable up to 4x4): Split Gatefold Sleeve (Full-Bleed Sleeve + Static Peeking 180g Vinyl)
    private fun updateSplitGatefold4x2(
        context: Context,
        manager: AppWidgetManager,
        ids: IntArray,
        snapshot: WidgetPlaybackSnapshot,
        artBitmap: Bitmap?,
        palette: WidgetPalette,
        isDark: Boolean,
        openAppIntent: PendingIntent
    ) {
        val title = snapshot.title.ifBlank { context.getString(R.string.widget_empty_title) }
        val artist = snapshot.artist.ifBlank { context.getString(R.string.widget_empty_artist) }
        val formatBadge = snapshot.formatLabel.ifBlank { "LOSSLESS" }
        val pillBg = WidgetArtworkRenderer.renderCirclePill(76, palette.accentPillBg)

        for (id in ids) {
            val (w, h) = resolveWidgetPixels(manager, id, 320, 160, 460)
            val cardBg = WidgetArtworkRenderer.renderSplitGatefoldCard(
                widthPx = w,
                heightPx = h,
                radiusPx = cardCornerRadius(w, h),
                palette = palette,
                isDark = isDark,
                artBitmap = artBitmap
            )

            val views = RemoteViews(context.packageName, R.layout.widget_medium)
            views.setImageViewBitmap(R.id.widget_card_bg, cardBg)
            views.setImageViewBitmap(R.id.widget_play_pill_bg, pillBg)

            views.setTextViewText(R.id.widget_format, formatBadge)
            views.setTextColor(R.id.widget_format, palette.tertiaryText)
            views.setTextViewText(R.id.widget_title, title)
            views.setTextColor(R.id.widget_title, palette.primaryText)
            views.setTextViewText(R.id.widget_artist, artist)
            views.setTextColor(R.id.widget_artist, palette.secondaryText)

            views.setImageViewResource(R.id.widget_play_pause, if (snapshot.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play)
            views.setInt(R.id.widget_play_pause, "setColorFilter", palette.accentPillIcon)
            views.setInt(R.id.widget_next, "setColorFilter", palette.primaryText)
            views.setImageViewResource(R.id.widget_fav, if (snapshot.isFavourite) R.drawable.ic_widget_fav_filled else R.drawable.ic_widget_fav_outline)
            views.setInt(R.id.widget_fav, "setColorFilter", if (snapshot.isFavourite) palette.accentPillBg else palette.secondaryText)

            views.setOnClickPendingIntent(R.id.widget_root, openAppIntent)
            views.setOnClickPendingIntent(R.id.widget_play_pause, broadcastActionIntent(context, VinChordPlaybackService.ACTION_TOGGLE_PLAY, 111))
            views.setOnClickPendingIntent(R.id.widget_next, broadcastActionIntent(context, VinChordPlaybackService.ACTION_NEXT, 113))
            views.setOnClickPendingIntent(R.id.widget_fav, broadcastActionIntent(context, VinChordPlaybackService.ACTION_TOGGLE_FAVOURITE, 114))
            manager.updateAppWidget(id, views)
        }
    }

    // 4x2 / 3x3: Unclipped Peeking Vinyl Live Lyrics Card
    private fun updateLiveLyricsFull(
        context: Context,
        manager: AppWidgetManager,
        ids: IntArray,
        snapshot: WidgetPlaybackSnapshot,
        lines: WidgetLyricsLines,
        artBitmap: Bitmap?,
        palette: WidgetPalette,
        isDark: Boolean,
        openAppIntent: PendingIntent
    ) {
        val title = snapshot.title.ifBlank { context.getString(R.string.widget_empty_title) }
        val artist = snapshot.artist.ifBlank { context.getString(R.string.widget_empty_artist) }
        val thumbBmp = WidgetArtworkRenderer.renderRoundedSleeveBitmap(72, 0.16f, artBitmap, withShadow = false)
        val pillBg = WidgetArtworkRenderer.renderCirclePill(60, palette.accentPillBg)
        val currentLineText = when {
            snapshot.title.isBlank() -> context.getString(R.string.widget_lyrics_idle)
            lines.currLine.isNotBlank() -> lines.currLine
            else -> context.getString(R.string.widget_lyrics_instrumental)
        }

        for (id in ids) {
            val (w, h) = resolveWidgetPixels(manager, id, 320, 175, 460)
            val cacheKey = "${id}_${snapshot.trackId}_${snapshot.artworkUri}_${isDark}_${w}_${h}"
            val existingCard = cachedLyricsCardBitmap
            val cardBg = if (cacheKey == cachedLyricsCardKey && existingCard != null && !existingCard.isRecycled) {
                existingCard
            } else {
                WidgetArtworkRenderer.renderLiveLyricsCard(
                    widthPx = w,
                    heightPx = h,
                    radiusPx = cardCornerRadius(w, h),
                    palette = palette,
                    isDark = isDark,
                    artBitmap = artBitmap
                ).also {
                    cachedLyricsCardKey = cacheKey
                    cachedLyricsCardBitmap = it
                }
            }
            val views = RemoteViews(context.packageName, R.layout.widget_live_lyrics)
            views.setImageViewBitmap(R.id.widget_card_bg, cardBg)
            views.setImageViewBitmap(R.id.widget_artwork, thumbBmp)
            views.setImageViewBitmap(R.id.widget_play_pill_bg, pillBg)

            views.setTextViewText(R.id.widget_lyrics_header, title)
            views.setTextColor(R.id.widget_lyrics_header, palette.primaryText)
            views.setTextViewText(R.id.widget_artist, artist)
            views.setTextColor(R.id.widget_artist, palette.secondaryText)

            views.setTextViewText(R.id.widget_lyric_prev, lines.prevLine)
            views.setTextColor(R.id.widget_lyric_prev, palette.tertiaryText)
            views.setTextViewText(R.id.widget_lyric_curr, currentLineText)
            views.setTextColor(R.id.widget_lyric_curr, palette.primaryText)
            views.setTextViewText(R.id.widget_lyric_next, lines.nextLine)
            views.setTextColor(R.id.widget_lyric_next, palette.tertiaryText)
            views.setTextColor(R.id.widget_brand, palette.tertiaryText)

            views.setImageViewResource(R.id.widget_play_pause, if (snapshot.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play)
            views.setInt(R.id.widget_play_pause, "setColorFilter", palette.accentPillIcon)

            views.setOnClickPendingIntent(R.id.widget_root, openAppIntent)
            views.setOnClickPendingIntent(R.id.widget_play_pause, broadcastActionIntent(context, VinChordPlaybackService.ACTION_TOGGLE_PLAY, 131))
            manager.updateAppWidget(id, views)
        }
    }

    // 4x4: Collector's Record Showcase (Max OEM Size)
    private fun updateCollectorShowcase4x4(
        context: Context,
        manager: AppWidgetManager,
        ids: IntArray,
        snapshot: WidgetPlaybackSnapshot,
        artBitmap: Bitmap?,
        palette: WidgetPalette,
        isDark: Boolean,
        openAppIntent: PendingIntent
    ) {
        val title = snapshot.title.ifBlank { context.getString(R.string.widget_empty_title) }
        val artist = snapshot.artist.ifBlank { context.getString(R.string.widget_empty_artist) }
        val formatBadge = snapshot.formatLabel.ifBlank { "LOSSLESS" }
        val durationText = if (snapshot.durationMs > 0L) formatDuration(snapshot.durationMs) else ""
        val pillBg = WidgetArtworkRenderer.renderCirclePill(88, palette.accentPillBg)

        for (id in ids) {
            val (w, h) = resolveWidgetPixels(manager, id, 320, 320, 460)
            val cardBg = WidgetArtworkRenderer.renderFloatingCard(
                widthPx = w,
                heightPx = h,
                radiusPx = cardCornerRadius(w, h),
                palette = palette,
                isDark = isDark
            )
            val heroStage = WidgetArtworkRenderer.renderCollectorSleeveAndVinyl(w - 40, (h * 0.44f).roundToInt(), artBitmap)

            val views = RemoteViews(context.packageName, R.layout.widget_collector_showcase)
            views.setImageViewBitmap(R.id.widget_card_bg, cardBg)
            views.setImageViewBitmap(R.id.widget_artwork, heroStage)
            views.setImageViewBitmap(R.id.widget_play_pill_bg, pillBg)

            views.setTextColor(R.id.widget_brand, palette.tertiaryText)
            views.setTextViewText(R.id.widget_format, formatBadge)
            views.setTextColor(R.id.widget_format, palette.tertiaryText)
            views.setTextViewText(R.id.widget_title, title)
            views.setTextColor(R.id.widget_title, palette.primaryText)
            views.setTextViewText(R.id.widget_artist, artist)
            views.setTextColor(R.id.widget_artist, palette.secondaryText)
            views.setTextViewText(R.id.widget_duration_meta, durationText)
            views.setTextColor(R.id.widget_duration_meta, palette.secondaryText)

            views.setImageViewResource(R.id.widget_fav, if (snapshot.isFavourite) R.drawable.ic_widget_fav_filled else R.drawable.ic_widget_fav_outline)
            views.setInt(R.id.widget_fav, "setColorFilter", if (snapshot.isFavourite) palette.accentPillBg else palette.secondaryText)
            views.setImageViewResource(R.id.widget_play_pause, if (snapshot.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play)
            views.setInt(R.id.widget_play_pause, "setColorFilter", palette.accentPillIcon)
            views.setInt(R.id.widget_prev, "setColorFilter", palette.primaryText)
            views.setInt(R.id.widget_next, "setColorFilter", palette.primaryText)

            views.setOnClickPendingIntent(R.id.widget_root, openAppIntent)
            views.setOnClickPendingIntent(R.id.widget_play_pause, broadcastActionIntent(context, VinChordPlaybackService.ACTION_TOGGLE_PLAY, 151))
            views.setOnClickPendingIntent(R.id.widget_prev, broadcastActionIntent(context, VinChordPlaybackService.ACTION_PREVIOUS, 152))
            views.setOnClickPendingIntent(R.id.widget_next, broadcastActionIntent(context, VinChordPlaybackService.ACTION_NEXT, 153))
            views.setOnClickPendingIntent(R.id.widget_fav, broadcastActionIntent(context, VinChordPlaybackService.ACTION_TOGGLE_FAVOURITE, 154))
            manager.updateAppWidget(id, views)
        }
    }

    private fun formatDuration(durationMs: Long): String {
        val totalSec = (durationMs / 1000L).coerceAtLeast(0L)
        val mins = totalSec / 60L
        val secs = totalSec % 60L
        return if (secs < 10L) "$mins:0$secs" else "$mins:$secs"
    }

    private fun resolveArtworkCached(context: Context, uriStr: String): Bitmap? {
        if (uriStr.isBlank()) {
            cachedArtUri = ""
            cachedArtBitmap = null
            return null
        }
        val existing = cachedArtBitmap
        if (uriStr == cachedArtUri && existing != null && !existing.isRecycled) {
            return existing
        }
        val decoded = WidgetArtworkRenderer.loadScaledArtwork(context, uriStr)
        cachedArtUri = uriStr
        cachedArtBitmap = decoded
        return decoded
    }

    private fun isSystemNightMode(context: Context): Boolean {
        val uiMode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return uiMode == Configuration.UI_MODE_NIGHT_YES
    }

    private fun createOpenAppIntent(context: Context): PendingIntent {
        return PendingIntent.getActivity(
            context,
            100,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun broadcastActionIntent(context: Context, action: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, WidgetActionReceiver::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

class WidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val serviceIntent = Intent(context, VinChordPlaybackService::class.java).apply {
            this.action = action
        }
        runCatching {
            ContextCompat.startForegroundService(context, serviceIntent)
        }.onFailure {
            runCatching { context.startService(serviceIntent) }
        }
    }
}

abstract class BaseVinChordWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        WidgetUpdater.refreshFromLastState(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        WidgetUpdater.refreshFromLastState(context)
    }
}

class SmallVinylWidgetProvider : BaseVinChordWidgetProvider()
class TypographyPlaqueWidgetProvider : BaseVinChordWidgetProvider()
class TypographyMonoWidgetProvider : BaseVinChordWidgetProvider()
class FloatingSleeveBarWidgetProvider : BaseVinChordWidgetProvider()
class LargeSleeveWidgetProvider : BaseVinChordWidgetProvider()
class MediumVinylWidgetProvider : BaseVinChordWidgetProvider()
class LiveLyricsWidgetProvider : BaseVinChordWidgetProvider()
class CollectorShowcaseWidgetProvider : BaseVinChordWidgetProvider()

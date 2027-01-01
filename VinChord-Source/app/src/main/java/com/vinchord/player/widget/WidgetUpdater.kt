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

object WidgetUpdater {
    @Volatile
    private var lastSnapshot = WidgetPlaybackSnapshot()

    @Volatile
    private var cachedArtUri: String = ""

    @Volatile
    private var cachedArtBitmap: Bitmap? = null

    /**
     * Event-driven update for all 7 minimal floating widgets (four 4x1 + 2x2, 4x2, 4x4).
     * Never runs on a polling timer; only invoked on track change, play/pause, favorite, theme change, or resize.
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
        val collectorIds = manager.getAppWidgetIds(ComponentName(context, CollectorShowcaseWidgetProvider::class.java))

        if (smallIds.isEmpty() && plaqueIds.isEmpty() && monoIds.isEmpty() && floatBarIds.isEmpty() &&
            pocketIds.isEmpty() && gatefoldIds.isEmpty() && collectorIds.isEmpty()
        ) {
            return
        }

        val (isDark, isAmoled) = resolveWidgetTheme(context)
        val artBitmap = resolveArtworkCached(context, snapshot.artworkUri)
        val palette = WidgetArtworkRenderer.extractPalette(artBitmap, isDark = isDark, isAmoled = isAmoled)
        val openAppIntent = createOpenAppIntent(context)

        if (smallIds.isNotEmpty()) updateOverhangDisc4x1(context, manager, smallIds, snapshot, artBitmap, palette, isDark, openAppIntent)
        if (plaqueIds.isNotEmpty()) updateTypoPlaque4x1(context, manager, plaqueIds, snapshot, palette, isDark, openAppIntent)
        if (monoIds.isNotEmpty()) updateTypoMono4x1(context, manager, monoIds, snapshot, palette, isDark, openAppIntent)
        if (floatBarIds.isNotEmpty()) updateFloatingSleeve4x1(context, manager, floatBarIds, snapshot, artBitmap, palette, isDark, openAppIntent)
        if (pocketIds.isNotEmpty()) updateDiscPocket2x2(context, manager, pocketIds, snapshot, artBitmap, palette, isDark, openAppIntent)
        if (gatefoldIds.isNotEmpty()) updateSplitGatefold4x2(context, manager, gatefoldIds, snapshot, artBitmap, palette, isDark, openAppIntent)
        if (collectorIds.isNotEmpty()) updateCollectorShowcase4x4(context, manager, collectorIds, snapshot, artBitmap, palette, isDark, openAppIntent)
    }

    fun refreshFromLastState(context: Context) {
        updateAll(context, lastSnapshot)
    }

    private fun resolveWidgetPixels(
        manager: AppWidgetManager,
        widgetId: Int,
        defaultW: Int,
        defaultH: Int,
        maxEdge: Int = 840
    ): Triple<Int, Int, Float> {
        val opts = runCatching { manager.getAppWidgetOptions(widgetId) }.getOrNull()
        val wDp = opts?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)?.takeIf { it > 0 } ?: defaultW
        val hDp = opts?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)?.takeIf { it > 0 } ?: defaultH
        val scale = (maxEdge.toFloat() / maxOf(wDp, hDp).coerceAtLeast(1)).coerceIn(1.4f, 2.8f)
        val wPx = (wDp * scale).roundToInt().coerceAtLeast(220)
        val hPx = (hDp * scale).roundToInt().coerceAtLeast(110)
        return Triple(wPx, hPx, scale)
    }

    private fun barCornerRadius(heightPx: Int, scale: Float): Float =
        (heightPx * 0.165f).coerceIn(13f * scale, 18f * scale)

    private fun cardCornerRadius(widthPx: Int, heightPx: Int, scale: Float): Float =
        (minOf(widthPx, heightPx) * 0.085f).coerceIn(16f * scale, 22f * scale)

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
        val pillBg = WidgetArtworkRenderer.renderCirclePill(128, palette.accentPillBg)

        for (id in ids) {
            val (w, h, scale) = resolveWidgetPixels(manager, id, 310, 82, 860)
            val cardBg = WidgetArtworkRenderer.renderOverhangDiscCard(
                widthPx = w,
                heightPx = h,
                radiusPx = barCornerRadius(h, scale),
                palette = palette,
                isDark = isDark,
                artBitmap = artBitmap,
                densityScale = scale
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
        val dash = WidgetArtworkRenderer.renderRoundedBar(84, 6, palette.accentPillBg)

        for (id in ids) {
            val (w, h, scale) = resolveWidgetPixels(manager, id, 310, 78, 820)
            val cardBg = WidgetArtworkRenderer.renderFloatingCard(
                widthPx = w,
                heightPx = h,
                radiusPx = barCornerRadius(h, scale),
                palette = palette,
                isDark = isDark,
                densityScale = scale,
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

    // 4x1 #3: Studio Mono (Pure Centered Typography — accurately follows Light / Dark / AMOLED / System theme)
    private fun updateTypoMono4x1(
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

        for (id in ids) {
            val (w, h, scale) = resolveWidgetPixels(manager, id, 310, 78, 820)
            val cardBg = WidgetArtworkRenderer.renderFloatingCard(
                widthPx = w,
                heightPx = h,
                radiusPx = barCornerRadius(h, scale) * 0.88f,
                palette = palette,
                isDark = isDark,
                densityScale = scale,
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
        val sleeveBmp = WidgetArtworkRenderer.renderRoundedSleeveBitmap(240, 0.12f, artBitmap, withShadow = true)
        val pillBg = WidgetArtworkRenderer.renderCirclePill(128, palette.accentPillBg)

        for (id in ids) {
            val (w, h, scale) = resolveWidgetPixels(manager, id, 310, 80, 820)
            val cardBg = WidgetArtworkRenderer.renderFloatingCard(
                widthPx = w,
                heightPx = h,
                radiusPx = barCornerRadius(h, scale),
                palette = palette,
                isDark = isDark,
                densityScale = scale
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
        val microDash = WidgetArtworkRenderer.renderRoundedBar(96, 6, palette.accentPillBg)
        val statusLabel = when {
            snapshot.title.isBlank() -> "TAP TO PLAY"
            snapshot.durationMs > 0L -> "${if (snapshot.isPlaying) "PLAYING" else "PAUSED"} · ${formatDuration(snapshot.durationMs)}"
            snapshot.isPlaying -> "PLAYING"
            else -> "PAUSED"
        }

        for (id in ids) {
            val (w, h, scale) = resolveWidgetPixels(manager, id, 180, 180, 680)
            val cardBg = WidgetArtworkRenderer.renderPocketDiscCard(
                widthPx = w,
                heightPx = h,
                radiusPx = cardCornerRadius(w, h, scale),
                palette = palette,
                isDark = isDark,
                artBitmap = artBitmap,
                densityScale = scale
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
        val pillBg = WidgetArtworkRenderer.renderCirclePill(128, palette.accentPillBg)

        for (id in ids) {
            val (w, h, scale) = resolveWidgetPixels(manager, id, 320, 165, 840)
            val cardBg = WidgetArtworkRenderer.renderSplitGatefoldCard(
                widthPx = w,
                heightPx = h,
                radiusPx = cardCornerRadius(w, h, scale),
                palette = palette,
                isDark = isDark,
                artBitmap = artBitmap,
                densityScale = scale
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

    // 4x4: Collector's Record Showcase (High-res floating sleeve + 180g vinyl stage)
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
        val pillBg = WidgetArtworkRenderer.renderCirclePill(144, palette.accentPillBg)

        for (id in ids) {
            val (w, h, scale) = resolveWidgetPixels(manager, id, 320, 320, 640)
            val cardBg = WidgetArtworkRenderer.renderFloatingCard(
                widthPx = w,
                heightPx = h,
                radiusPx = cardCornerRadius(w, h, scale),
                palette = palette,
                isDark = isDark,
                densityScale = scale
            )
            // Dedicated high-res hero stage bitmap so vinyl grooves and album sleeve stay tack-sharp
            val heroW = maxOf(680, (w * 1.15f).roundToInt().coerceAtMost(780))
            val heroH = maxOf(340, (h * 0.56f).roundToInt().coerceAtMost(420))
            val heroStage = WidgetArtworkRenderer.renderCollectorSleeveAndVinyl(heroW, heroH, artBitmap)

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
        val decoded = WidgetArtworkRenderer.loadScaledArtwork(context, uriStr, targetSizePx = 640)
        cachedArtUri = uriStr
        cachedArtBitmap = decoded
        return decoded
    }

    /**
     * Follows the user's in-app VinChord ThemeMode preference (LIGHT, DARK, AMOLED, SYSTEM)
     * and falls back cleanly to the Android system night mode when set to SYSTEM or unset.
     */
    private fun resolveWidgetTheme(context: Context): Pair<Boolean, Boolean> {
        val prefs = context.applicationContext.getSharedPreferences("vinchord_sync_prefs", Context.MODE_PRIVATE)
        return when (prefs.getString("theme_mode", null)) {
            "LIGHT" -> Pair(false, false)
            "DARK" -> Pair(true, false)
            "AMOLED" -> Pair(true, true)
            "SYSTEM", null -> Pair(isSystemNightMode(context), false)
            else -> Pair(isSystemNightMode(context), false)
        }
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
class CollectorShowcaseWidgetProvider : BaseVinChordWidgetProvider()

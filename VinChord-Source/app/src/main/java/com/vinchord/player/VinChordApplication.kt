package com.vinchord.player

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.request.allowHardware
import coil3.request.allowRgb565
import coil3.request.crossfade
import com.vinchord.player.di.AppContainer
import com.vinchord.player.library.ArtPyramidCache
import com.vinchord.player.diagnostics.OfflineCrashRecorder
import com.vinchord.player.playback.VinChordPlaybackService
import com.vinchord.player.update.UpdateNotificationHelper
import com.vinchord.player.update.UpdateScheduler
import okio.Path.Companion.toOkioPath

class VinChordApplication : Application(), SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        OfflineCrashRecorder.install(this)
        ArtPyramidCache.initialize(this)
        container = AppContainer(this)
        createPlaybackNotificationChannel()
        UpdateNotificationHelper.createChannel(this)
        UpdateScheduler.schedulePeriodicChecks(this)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        return ImageLoader.Builder(context)
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(this, 0.30)
                    .build()
            }
            .diskCache {
                // Stored in app-private noBackupFilesDir so cached artwork survives app updates
                // and OS cache sweeps, while still being wiped completely on uninstall.
                DiskCache.Builder()
                    .directory(
                        noBackupFilesDir.resolve("coil_art_cache").apply {
                            mkdirs()
                            ArtPyramidCache.ensureNoMedia(this)
                        }.toOkioPath()
                    )
                    .maxSizeBytes(180L * 1024L * 1024L)
                    .build()
            }
            .allowHardware(true)
            .allowRgb565(false)
            .crossfade(false)
            .build()
    }

    private fun createPlaybackNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                VinChordPlaybackService.NOTIFICATION_CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }
}

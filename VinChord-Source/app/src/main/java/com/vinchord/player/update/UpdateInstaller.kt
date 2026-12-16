package com.vinchord.player.update

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.vinchord.player.BuildConfig
import java.io.File

/**
 * Hands off a verified APK to Android's user-approved package installer via FileProvider.
 * Never attempts silent installation and never deletes the downloaded APK on cancellation.
 */
object UpdateInstaller {
    fun canInstallPackages(context: Context): Boolean {
        if (!BuildConfig.ALLOW_IN_APP_OTA_INSTALL) return false
        return runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
    }

    fun openUnknownSourcesSettings(context: Context): Boolean {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).apply {
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun launchSystemInstaller(context: Context, apkFile: File): UpdateInstallState {
        if (!BuildConfig.ALLOW_IN_APP_OTA_INSTALL) {
            return UpdateInstallState.Error("In-app APK installation is disabled in this distribution build.")
        }
        if (!apkFile.exists() || !apkFile.isFile) {
            return UpdateInstallState.Error("Downloaded update APK is no longer available. Please download it again.")
        }
        if (!canInstallPackages(context)) {
            return UpdateInstallState.NeedsUnknownSourcesPermission
        }

        val authority = "${context.packageName}.fileprovider"
        val contentUri = runCatching {
            FileProvider.getUriForFile(context, authority, apkFile)
        }.getOrElse { e ->
            return UpdateInstallState.Error(
                "Could not prepare secure installer URI: ${e.localizedMessage ?: "FileProvider error"}"
            )
        }

        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return try {
            context.startActivity(installIntent)
            UpdateInstallState.LaunchingInstaller
        } catch (_: ActivityNotFoundException) {
            UpdateInstallState.Error("Android's package installer is unavailable on this device.")
        } catch (e: SecurityException) {
            UpdateInstallState.Error("Installation permission was denied by Android: ${e.localizedMessage.orEmpty()}")
        } catch (e: Exception) {
            UpdateInstallState.Error("Could not launch installer: ${e.localizedMessage ?: "Unknown error"}")
        }
    }
}

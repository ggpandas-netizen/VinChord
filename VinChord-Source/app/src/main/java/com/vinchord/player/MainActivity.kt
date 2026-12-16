package com.vinchord.player

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.lifecycleScope
import com.vinchord.player.data.local.VinChordSettings
import com.vinchord.player.playback.ExternalAudioIntentResolver
import com.vinchord.player.playback.ExternalAudioRequest
import com.vinchord.player.ui.VinChordApp
import com.vinchord.player.ui.onboarding.VinylDiscBitmapCache
import com.vinchord.player.ui.theme.RefreshRateManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

enum class VinChordShortcutAction {
    SHUFFLE_ALL,
    RESUME_LAST
}

class MainActivity : ComponentActivity() {

    private var hasStoragePermission by mutableStateOf(false)
    private var initialSettings by mutableStateOf<VinChordSettings?>(null)
    private var splashAssetsReady by mutableStateOf(false)
    private var pendingExternalAudioRequest by mutableStateOf<ExternalAudioRequest?>(null)
    private var pendingShortcutAction by mutableStateOf<VinChordShortcutAction?>(null)
    private var pendingSafCallback: ((Uri) -> Unit)? = null
    private var pendingImageCallback: ((Uri) -> Unit)? = null
    private var pendingLrcCallback: ((Uri) -> Unit)? = null
    private var pendingDeleteCallback: ((Boolean) -> Unit)? = null
    private var pendingWriteCallback: ((Boolean) -> Unit)? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasStoragePermission = checkAudioPermission()
        dispatchIncomingIntent(intent)
    }

    private val safFolderLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }.onFailure {
                runCatching {
                    contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }
            pendingSafCallback?.invoke(uri)
        }
        pendingSafCallback = null
    }

    private val imagePickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingImageCallback?.invoke(uri)
        }
        pendingImageCallback = null
    }

    private val lrcPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingLrcCallback?.invoke(uri)
        }
        pendingLrcCallback = null
    }

    private val deleteRequestLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        pendingDeleteCallback?.invoke(result.resultCode == Activity.RESULT_OK)
        pendingDeleteCallback = null
    }

    private val writeRequestLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        pendingWriteCallback?.invoke(result.resultCode == Activity.RESULT_OK)
        pendingWriteCallback = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }

        hasStoragePermission = checkAudioPermission()
        dispatchIncomingIntent(intent)
        val container = (application as VinChordApplication).container

        splashScreen.setKeepOnScreenCondition { initialSettings == null || !splashAssetsReady }
        splashScreen.setOnExitAnimationListener { provider ->
            // Hand off instantaneously on the exact frame Compose draws the identical 170.67dp disc
            provider.remove()
        }
        lifecycleScope.launch {
            val prewarmJob = launch(Dispatchers.Default) {
                VinylDiscBitmapCache.prewarmSplashAssets(applicationContext)
            }
            initialSettings = runCatching {
                container.preferencesRepository.settingsFlow.first()
            }.getOrDefault(VinChordSettings())
            prewarmJob.join()
            splashAssetsReady = true
        }

        setContent {
            val loaded = initialSettings ?: return@setContent
            VinChordApp(
                container = container,
                initialSettings = loaded,
                hasStoragePermission = hasStoragePermission,
                onRequestPermission = { requestRuntimePermissions() },
                onPickSafFolder = { cb ->
                    pendingSafCallback = cb
                    safFolderLauncher.launch(null)
                },
                onPickImage = { cb ->
                    pendingImageCallback = cb
                    imagePickerLauncher.launch(arrayOf("image/*"))
                },
                onPickLrcFile = { cb ->
                    pendingLrcCallback = cb
                    lrcPickerLauncher.launch(arrayOf("text/*", "application/octet-stream", "*/*"))
                },
                onDeleteMediaUrisPermanently = { uris, onResult ->
                    deleteMediaUrisPermanently(uris, onResult)
                },
                onRequestMediaWritePermission = { uris, onResult ->
                    requestMediaWritePermission(uris, onResult)
                },
                externalAudioRequest = pendingExternalAudioRequest,
                onExternalAudioRequestConsumed = { pendingExternalAudioRequest = null },
                shortcutAction = pendingShortcutAction,
                onShortcutActionConsumed = { pendingShortcutAction = null }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        dispatchIncomingIntent(intent)
    }

    private fun dispatchIncomingIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            ACTION_SHORTCUT_SHUFFLE_ALL -> {
                pendingShortcutAction = VinChordShortcutAction.SHUFFLE_ALL
                return
            }

            ACTION_SHORTCUT_RESUME_LAST -> {
                pendingShortcutAction = VinChordShortcutAction.RESUME_LAST
                return
            }
        }
        ExternalAudioIntentResolver.extractExternalAudioRequest(intent)?.let {
            pendingExternalAudioRequest = it
        }
    }

    companion object {
        const val ACTION_SHORTCUT_SHUFFLE_ALL = "com.vinchord.player.action.SHUFFLE_ALL"
        const val ACTION_SHORTCUT_RESUME_LAST = "com.vinchord.player.action.RESUME_LAST"
    }

    override fun onResume() {
        super.onResume()
        RefreshRateManager.applyRefreshRate(this)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            RefreshRateManager.applyRefreshRate(this)
        }
    }

    private fun requestMediaWritePermission(uris: List<Uri>, onResult: (Boolean) -> Unit) {
        if (uris.isEmpty()) {
            onResult(false)
            return
        }
        val mediaStoreUris = uris.filter { it.authority == MediaStore.AUTHORITY }
        if (mediaStoreUris.isEmpty() || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            onResult(true)
            return
        }
        runCatching {
            val pi = MediaStore.createWriteRequest(contentResolver, mediaStoreUris)
            pendingWriteCallback = onResult
            writeRequestLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
        }.onFailure {
            onResult(false)
        }
    }

    private fun deleteMediaUrisPermanently(uris: List<Uri>, onResult: (Boolean) -> Unit) {
        if (uris.isEmpty()) {
            onResult(false)
            return
        }
        val mediaStoreUris = uris.filter { it.authority == MediaStore.AUTHORITY }
        val otherUris = uris.filter { it.authority != MediaStore.AUTHORITY }

        var deletedOther = false
        otherUris.forEach { uri ->
            val ok = runCatching {
                DocumentFile.fromSingleUri(this, uri)?.delete() == true ||
                    contentResolver.delete(uri, null, null) > 0
            }.getOrDefault(false)
            if (ok) deletedOther = true
        }

        if (mediaStoreUris.isEmpty()) {
            onResult(deletedOther)
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                val pi = MediaStore.createDeleteRequest(contentResolver, mediaStoreUris)
                pendingDeleteCallback = onResult
                deleteRequestLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
            }.onFailure {
                onResult(deletedOther)
            }
        } else {
            var deletedAny = deletedOther
            mediaStoreUris.forEach { uri ->
                val rows = runCatching { contentResolver.delete(uri, null, null) }.getOrDefault(0)
                if (rows > 0) deletedAny = true
            }
            onResult(deletedAny)
        }
    }

    private fun checkAudioPermission(): Boolean {
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestRuntimePermissions() {
        val storagePerm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        permissionLauncher.launch(arrayOf(storagePerm))
    }

    override fun onStart() {
        super.onStart()
        (application as VinChordApplication).container.playbackController.setUiVisible(true)
    }

    override fun onStop() {
        (application as VinChordApplication).container.playbackController.setUiVisible(false)
        super.onStop()
    }
}

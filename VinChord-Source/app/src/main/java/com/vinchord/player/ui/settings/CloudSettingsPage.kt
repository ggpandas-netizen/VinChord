package com.vinchord.player.ui.settings

import com.vinchord.player.ui.theme.vinylBouncyTouch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Edit
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import coil3.compose.AsyncImage
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import com.vinchord.player.ui.components.VinylSpinLoader
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import com.vinchord.player.ui.components.FluidCursorOutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.vinchord.player.cloud.CloudCellularQuality
import com.vinchord.player.cloud.CloudMusicManager
import com.vinchord.player.cloud.CloudProviderType
import com.vinchord.player.cloud.CloudServerConfig
import com.vinchord.player.ui.components.FrostedGlassDialog
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CloudSettingsPage(
    servers: List<CloudServerConfig>,
    cellularQuality: CloudCellularQuality,
    cloudMusicManager: CloudMusicManager,
    onSaveServers: (List<CloudServerConfig>) -> Unit,
    onChangeCellularQuality: (CloudCellularQuality) -> Unit
) {
    val scope = rememberCoroutineScope()
    val accent = LocalVinylDynamicAccent.current

    var selectedType by remember { mutableStateOf(CloudProviderType.SUBSONIC) }
    var nameInput by remember { mutableStateOf("") }
    var urlInput by remember { mutableStateOf("") }
    var userInput by remember { mutableStateOf("") }
    var passInput by remember { mutableStateOf("") }
    var testing by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }
    var renamingServer by remember { mutableStateOf<CloudServerConfig?>(null) }
    var renameInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (servers.isNotEmpty()) {
            Text(
                text = "Connected Servers",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            servers.forEach { srv ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Top: Full-width Server Name + Status Dot (never truncated by action icons)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (srv.customImageUri.isNotBlank()) {
                                AsyncImage(
                                    model = srv.customImageUri,
                                    contentDescription = srv.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                )
                            } else {
                                Icon(
                                    imageVector = if (srv.enabled) Icons.Default.Cloud else Icons.Default.CloudOff,
                                    contentDescription = null,
                                    tint = if (srv.enabled) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Text(
                                text = srv.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(if (srv.enabled) Color(0xFF22C55E) else MaterialTheme.colorScheme.outline)
                                )
                                Text(
                                    text = if (srv.enabled) "Active" else "Paused",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (srv.enabled) Color(0xFF22C55E) else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // Middle: Full-width Server Details cleanly underneath
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "${srv.type.shortBadge} · ${srv.normalizedBaseUrl()}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (srv.serverVersion.isNotBlank()) {
                                Text(
                                    text = srv.serverVersion,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        // Bottom-Right Corner: Action Icons
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = {
                                    renamingServer = srv
                                    renameInput = srv.name
                                },
                                modifier = Modifier.size(38.dp).vinylBouncyTouch(pressedScale = 0.88f)
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = "Rename server", modifier = Modifier.size(19.dp))
                            }
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        testing = true
                                        val res = cloudMusicManager.testConnection(srv)
                                        testing = false
                                        statusMessage = "${srv.name}: ${res.message}"
                                        statusIsError = !res.success
                                        if (res.success) {
                                            onSaveServers(servers.map {
                                                if (it.id == srv.id) {
                                                    it.copy(
                                                        serverVersion = res.serverVersion.ifBlank { it.serverVersion },
                                                        authToken = res.authToken.ifBlank { it.authToken },
                                                        userId = res.userId.ifBlank { it.userId }
                                                    )
                                                } else it
                                            })
                                        }
                                    }
                                },
                                modifier = Modifier.size(38.dp).vinylBouncyTouch(pressedScale = 0.88f)
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = "Test server connection", modifier = Modifier.size(19.dp))
                            }
                            IconButton(
                                onClick = {
                                    val nextEnabled = !srv.enabled
                                    onSaveServers(servers.map {
                                        if (it.id == srv.id) it.copy(enabled = nextEnabled) else it
                                    })
                                    statusMessage = if (nextEnabled) "Connected ${srv.name}" else "Disconnected ${srv.name}"
                                    statusIsError = false
                                },
                                modifier = Modifier.size(38.dp).vinylBouncyTouch(pressedScale = 0.88f)
                            ) {
                                Icon(
                                    imageVector = if (srv.enabled) Icons.Default.CloudOff else Icons.Default.Cloud,
                                    contentDescription = if (srv.enabled) "Disconnect server" else "Connect server",
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    onSaveServers(servers.filterNot { it.id == srv.id })
                                    statusMessage = "Removed ${srv.name}"
                                    statusIsError = false
                                },
                                modifier = Modifier.size(38.dp).vinylBouncyTouch(pressedScale = 0.88f)
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Remove server", modifier = Modifier.size(19.dp))
                            }
                        }
                    }
                }
            }
        }

        // Add Cloud Server Card (Subsonic / Jellyfin / WebDAV)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Add Cloud Server",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CloudProviderType.entries.forEach { pType ->
                        FilterChip(
                            selected = selectedType == pType,
                            onClick = { selectedType = pType },
                            label = { Text(pType.shortBadge) }
                        )
                    }
                }
                Text(
                    text = when (selectedType) {
                        CloudProviderType.SUBSONIC -> "Navidrome, Gonic, Airsonic, Subsonic, Ampache & Funkwhale. Salted MD5 auth + lossless raw Wi-Fi streaming."
                        CloudProviderType.JELLYFIN -> "Self-hosted Jellyfin server. Authenticates with token auth and streams untouched lossless audio."
                        CloudProviderType.WEBDAV -> "Nextcloud, Synology/QNAP NAS, Koofr, pCloud & InfiniCloud. Browse folders directly with authenticated streaming."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                FluidCursorOutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = { Text("Display Name (e.g. Home ${selectedType.shortBadge})") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                FluidCursorOutlinedTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    label = { Text("Server URL (${selectedType.urlHint})") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                FluidCursorOutlinedTextField(
                    value = userInput,
                    onValueChange = { userInput = it },
                    label = { Text("Username") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                FluidCursorOutlinedTextField(
                    value = passInput,
                    onValueChange = { passInput = it },
                    label = { Text(if (selectedType == CloudProviderType.WEBDAV) "App Password / Password" else "Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                val trimmedUrl = urlInput.trim()
                if (trimmedUrl.startsWith("http://", ignoreCase = true)) {
                    val temp = CloudServerConfig(name = "check", baseUrl = trimmedUrl, username = "", password = "")
                    Text(
                        text = if (temp.isLocalLanUrl()) {
                            "Local LAN HTTP detected — supported for home servers."
                        } else {
                            "Warning: Remote http:// is unencrypted. Use https:// for public servers."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (temp.isLocalLanUrl()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val canSubmit = !testing && trimmedUrl.isNotBlank() &&
                        (selectedType == CloudProviderType.WEBDAV || (userInput.isNotBlank() && passInput.isNotBlank()))
                    Button(
                        enabled = canSubmit,
                        onClick = {
                            val candidate = CloudServerConfig(
                                type = selectedType,
                                name = nameInput.trim().ifBlank { selectedType.shortBadge },
                                baseUrl = trimmedUrl,
                                username = userInput.trim(),
                                password = passInput
                            )
                            scope.launch {
                                testing = true
                                statusMessage = null
                                val res = cloudMusicManager.testConnection(candidate)
                                testing = false
                                statusMessage = res.message
                                statusIsError = !res.success
                                if (res.success) {
                                    onSaveServers(
                                        servers + candidate.copy(
                                            serverVersion = res.serverVersion,
                                            authToken = res.authToken,
                                            userId = res.userId
                                        )
                                    )
                                    nameInput = ""
                                    urlInput = ""
                                    userInput = ""
                                    passInput = ""
                                }
                            }
                        }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                    ) {
                        if (testing) {
                            VinylSpinLoader(
                                size = 18.dp,
                                accentColor = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text(if (testing) "Testing..." else "Test & Save")
                    }

                    OutlinedButton(
                        enabled = canSubmit,
                        onClick = {
                            val candidate = CloudServerConfig(
                                type = selectedType,
                                name = nameInput.trim().ifBlank { selectedType.shortBadge },
                                baseUrl = trimmedUrl,
                                username = userInput.trim(),
                                password = passInput
                            )
                            onSaveServers(servers + candidate)
                            statusMessage = "Saved ${candidate.name} (offline)"
                            statusIsError = false
                            nameInput = ""
                            urlInput = ""
                            userInput = ""
                            passInput = ""
                        }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                    ) {
                        Text("Save Offline")
                    }
                }

                if (statusMessage != null) {
                    Text(
                        text = statusMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = if (statusIsError) MaterialTheme.colorScheme.error else accent
                    )
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Mobile Data Stream Quality",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Wi-Fi always streams untouched original lossless into VinChord's audiophile pipeline. Choose an optional bitrate cap for cellular networks.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(2.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CloudCellularQuality.entries.forEach { q ->
                        FilterChip(
                            selected = cellularQuality == q,
                            onClick = { onChangeCellularQuality(q) },
                            label = { Text(q.label) }
                        )
                    }
                }
            }
        }
    }

    val targetRename = renamingServer
    if (targetRename != null) {
        FrostedGlassDialog(onDismissRequest = { renamingServer = null }) {
            Text("Rename Cloud Server", style = MaterialTheme.typography.titleLarge)
            FluidCursorOutlinedTextField(
                value = renameInput,
                onValueChange = { renameInput = it },
                label = { Text("Server Display Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = { renamingServer = null }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) { Text("Cancel") }
                TextButton(
                    enabled = renameInput.trim().isNotBlank(),
                    onClick = {
                        val nextName = renameInput.trim()
                        onSaveServers(servers.map {
                            if (it.id == targetRename.id) it.copy(name = nextName) else it
                        })
                        statusMessage = "Renamed server to $nextName"
                        statusIsError = false
                        renamingServer = null
                    }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                ) { Text("Save") }
            }
        }
    }
}

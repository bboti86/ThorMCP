package com.thormcp.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.thormcp.app.BuildConfig
import com.thormcp.app.R
import com.thormcp.app.data.prefs.AppSettings
import com.thormcp.app.emulators.EmulatorSnapshot
import com.thormcp.app.mcp.HubSyncStatusSnapshot
import com.thormcp.app.mcp.ServerStatusSnapshot
import com.thormcp.app.ui.components.SectionHeader
import com.thormcp.app.ui.theme.ThorAmber
import com.thormcp.app.ui.theme.ThorCyan
import com.thormcp.app.ui.theme.ThorEmerald
import com.thormcp.app.ui.theme.ThorRose
import com.thormcp.app.ui.theme.ThorSurfaceElevated
import com.thormcp.app.ui.theme.ThorTextSecondary

internal fun formatVersionTag(versionName: String): String {
    val trimmed = versionName.trim()
    if (trimmed.isEmpty() || trimmed.equals("unknown", ignoreCase = true)) return ""
    return if (trimmed.startsWith("v", ignoreCase = true)) trimmed else "v$trimmed"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    serverStatus: ServerStatusSnapshot,
    hubSyncStatus: HubSyncStatusSnapshot,
    hasOverlayPermission: Boolean,
    emulatorSnapshot: EmulatorSnapshot?,
    igdbTestState: ConnectionTestState,
    rommTestState: ConnectionTestState,
    hubTestState: ConnectionTestState,
    resolveTreeUri: (Uri) -> String?,
    onRequestOverlayPermission: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onRestartServer: () -> Unit,
    onGenerateBearerToken: () -> Unit,
    onTestIgdb: (String, String) -> Unit,
    onTestRomm: (String, String, String, String) -> Unit,
    onTestHub: (String, String) -> Unit,
    onSyncToHub: () -> Unit,
    onRefreshEmulators: () -> Unit,
    onShowMessage: (String) -> Unit,
) {
    var portText by remember(settings.port) { mutableStateOf(settings.port.toString()) }
    var bearerText by remember(settings.bearerToken) { mutableStateOf(settings.bearerToken) }
    var assetsPath by remember(settings.retroHraiAssetsPath) { mutableStateOf(settings.retroHraiAssetsPath) }
    var romsPath by remember(settings.romsRootPath) { mutableStateOf(settings.romsRootPath) }
    var savesPath by remember(settings.savesRootPath) { mutableStateOf(settings.savesRootPath) }
    var customEmulators by remember(settings.customEmulatorPackages) { mutableStateOf(settings.customEmulatorPackages) }

    var igdbId by remember(settings.igdbClientId) { mutableStateOf(settings.igdbClientId) }
    var igdbSecret by remember(settings.igdbClientSecret) { mutableStateOf(settings.igdbClientSecret) }
    var rommUrl by remember(settings.rommBaseUrl) { mutableStateOf(settings.rommBaseUrl) }
    var rommUser by remember(settings.rommUsername) { mutableStateOf(settings.rommUsername) }
    var rommPass by remember(settings.rommPassword) { mutableStateOf(settings.rommPassword) }
    var rommToken by remember(settings.rommApiToken) { mutableStateOf(settings.rommApiToken) }

    var deviceNameText by remember(settings.deviceName) { mutableStateOf(settings.deviceName) }
    var deviceIdText by remember(settings.deviceId) { mutableStateOf(settings.deviceId) }
    var hubUrlText by remember(settings.hubBaseUrl) { mutableStateOf(settings.hubBaseUrl) }
    var hubTokenText by remember(settings.hubApiToken) { mutableStateOf(settings.hubApiToken) }

    var showSecrets by remember { mutableStateOf(false) }
    var showAllEmulators by remember { mutableStateOf(false) }

    var activePickerTarget by remember { mutableStateOf<String?>(null) }
    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            val resolved = resolveTreeUri(uri)
            if (resolved != null) {
                when (activePickerTarget) {
                    "assets" -> {
                        assetsPath = resolved
                        onUpdateSettings { it.copy(retroHraiAssetsPath = resolved) }
                    }
                    "roms" -> {
                        romsPath = resolved
                        onUpdateSettings { it.copy(romsRootPath = resolved) }
                    }
                    "saves" -> {
                        savesPath = resolved
                        onUpdateSettings { it.copy(savesRootPath = resolved) }
                    }
                }
                onShowMessage("Selected $resolved")
            } else {
                onShowMessage("Could not resolve filesystem path from selected URI.")
            }
        }
        activePickerTarget = null
    }

    LaunchedEffect(settings.bearerToken) {
        bearerText = settings.bearerToken
    }

    val pendingNetworkRestart = serverStatus.isRunning &&
        (settings.port != serverStatus.port || settings.bindAddress != serverStatus.bindHost)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            CompactCard {
                SectionHeader(
                    icon = Icons.Rounded.FolderCopy,
                    title = "STORAGE DIRECTORIES",
                )
                Spacer(Modifier.height(6.dp))
                PathPickerField(
                    label = "Frontend Assets / Metadata Folder(s)",
                    value = assetsPath,
                    onValueChange = {
                        assetsPath = it
                        onUpdateSettings { s -> s.copy(retroHraiAssetsPath = it) }
                    },
                    onPickClick = {
                        activePickerTarget = "assets"
                        folderPicker.launch(null)
                    },
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Supports RetroHrai!, ES-DE, Pegasus, LaunchBox, Daijishō (comma-separated for multiple)",
                    style = MaterialTheme.typography.labelSmall,
                    color = ThorTextSecondary,
                )
                Spacer(Modifier.height(4.dp))
                val frontendPresets = listOf(
                    "RetroHrai" to "/storage/emulated/0/RetroHrai",
                    "ES-DE" to "/storage/emulated/0/ES-DE",
                    "LaunchBox" to "/storage/emulated/0/LaunchBox",
                    "Pegasus" to "/storage/emulated/0/Pegasus",
                    "Daijisho" to "/storage/emulated/0/Daijisho",
                )
                val configuredAssetPaths = assetsPath
                    .split(',', '\n', ';')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for ((presetName, presetPath) in frontendPresets) {
                        val isActive = configuredAssetPaths.any { it.equals(presetPath, ignoreCase = true) }
                        Surface(
                            color = if (isActive) ThorCyan.copy(alpha = 0.16f) else ThorSurfaceElevated,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(
                                1.dp,
                                if (isActive) ThorCyan.copy(alpha = 0.65f) else ThorTextSecondary.copy(alpha = 0.35f),
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable {
                                    val updatedList = if (isActive) {
                                        if (configuredAssetPaths.size > 1) {
                                            configuredAssetPaths.filterNot { it.equals(presetPath, ignoreCase = true) }
                                        } else {
                                            configuredAssetPaths
                                        }
                                    } else {
                                        configuredAssetPaths + presetPath
                                    }
                                    val joined = updatedList.distinct().joinToString(", ")
                                    assetsPath = joined
                                    onUpdateSettings { s -> s.copy(retroHraiAssetsPath = joined) }
                                },
                        ) {
                            Text(
                                text = if (isActive) "✓ $presetName" else "+ $presetName",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isActive) ThorCyan else ThorTextSecondary,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                PathPickerField(
                    label = "ROMs Root Folder",
                    value = romsPath,
                    onValueChange = {
                        romsPath = it
                        onUpdateSettings { s -> s.copy(romsRootPath = it) }
                    },
                    onPickClick = {
                        activePickerTarget = "roms"
                        folderPicker.launch(null)
                    },
                )
                Spacer(Modifier.height(6.dp))
                PathPickerField(
                    label = "RetroArch / Saves Root Folder",
                    value = savesPath,
                    onValueChange = {
                        savesPath = it
                        onUpdateSettings { s -> s.copy(savesRootPath = it) }
                    },
                    onPickClick = {
                        activePickerTarget = "saves"
                        folderPicker.launch(null)
                    },
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = customEmulators,
                    onValueChange = {
                        customEmulators = it
                        onUpdateSettings { s -> s.copy(customEmulatorPackages = it) }
                    },
                    label = { Text("Custom Emulator Packages (comma-separated)") },
                    placeholder = { Text("com.example.emu, org.custom.core") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                )
            }
        }

        item {
            CompactCard {
                SectionHeader(
                    icon = Icons.Rounded.Lan,
                    title = "NETWORK, AUTH & SERVICE",
                    trailing = if (pendingNetworkRestart) {
                        { MiniBadge(text = "RESTART NEEDED", color = ThorAmber) }
                    } else {
                        null
                    },
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = portText,
                        onValueChange = { raw ->
                            val digits = raw.filter { it.isDigit() }.take(5)
                            portText = digits
                            digits.toIntOrNull()?.takeIf { it in 1024..65535 }?.let { p ->
                                onUpdateSettings { s -> s.copy(port = p) }
                            }
                        },
                        label = { Text("Port") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.width(108.dp),
                        shape = RoundedCornerShape(8.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        CompactToggleRow(
                            title = "Bind LAN (0.0.0.0)",
                            subtitle = if (settings.bindToLan) "Accessible on Wi-Fi LAN" else "Localhost 127.0.0.1 only",
                            checked = settings.bindToLan,
                            onCheckedChange = { checked ->
                                onUpdateSettings { s -> s.copy(bindToLan = checked) }
                            },
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = bearerText,
                    onValueChange = {
                        bearerText = it
                        onUpdateSettings { s -> s.copy(bearerToken = it) }
                    },
                    label = { Text("Optional Bearer API Token") },
                    placeholder = { Text("Leave blank for unauthenticated access") },
                    singleLine = true,
                    visualTransformation = if (showSecrets) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        Row {
                            IconButton(onClick = { showSecrets = !showSecrets }, modifier = Modifier.size(32.dp)) {
                                Icon(
                                    imageVector = if (showSecrets) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = "Toggle visibility",
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            IconButton(onClick = onGenerateBearerToken, modifier = Modifier.size(32.dp)) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoFixHigh,
                                    contentDescription = "Generate token",
                                    tint = ThorCyan,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                )

                Spacer(Modifier.height(6.dp))
                CompactToggleRow(
                    title = "Acquire WakeLock & Wi-Fi Lock",
                    subtitle = "Prevents connection drops when screens dim",
                    checked = settings.keepWakeAndWifiLock,
                    onCheckedChange = { checked ->
                        onUpdateSettings { s -> s.copy(keepWakeAndWifiLock = checked) }
                    },
                )
                CompactToggleRow(
                    title = "Auto-Start Server on Boot",
                    subtitle = "Starts MCP ForegroundService after BOOT_COMPLETED",
                    checked = settings.autoStartOnBoot,
                    onCheckedChange = { checked ->
                        onUpdateSettings { s -> s.copy(autoStartOnBoot = checked) }
                    },
                )

                if (serverStatus.isRunning) {
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = {
                            onRestartServer()
                            onShowMessage("Restarting server with updated network settings...")
                        },
                        border = BorderStroke(
                            1.dp,
                            (if (pendingNetworkRestart) ThorAmber else ThorCyan).copy(alpha = 0.7f),
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(36.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                            tint = if (pendingNetworkRestart) ThorAmber else ThorCyan,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (pendingNetworkRestart) {
                                "Apply Pending Port / Bind (Restart Server)"
                            } else {
                                "Restart Server"
                            },
                            color = if (pendingNetworkRestart) ThorAmber else ThorCyan,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        }

        item {
            CompactCard {
                SectionHeader(
                    icon = Icons.Rounded.Public,
                    title = "IGDB API v4 (TWITCH OAUTH)",
                    trailing = {
                        MiniBadge(
                            text = if (settings.isIgdbConfigured) "CONFIGURED" else "OPTIONAL",
                            color = if (settings.isIgdbConfigured) ThorEmerald else ThorTextSecondary,
                        )
                    },
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = igdbId,
                    onValueChange = {
                        igdbId = it
                        onUpdateSettings { s -> s.copy(igdbClientId = it) }
                    },
                    label = { Text("Twitch Client ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = igdbSecret,
                    onValueChange = {
                        igdbSecret = it
                        onUpdateSettings { s -> s.copy(igdbClientSecret = it) }
                    },
                    label = { Text("Twitch Client Secret") },
                    singleLine = true,
                    visualTransformation = if (showSecrets) VisualTransformation.None else PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                )
                Spacer(Modifier.height(6.dp))
                TestConnectionRow(
                    state = igdbTestState,
                    onTest = { onTestIgdb(igdbId, igdbSecret) },
                )
            }
        }

        item {
            CompactCard {
                SectionHeader(
                    icon = Icons.Rounded.Dns,
                    title = "SELF-HOSTED ROMM SERVER",
                    trailing = {
                        MiniBadge(
                            text = if (settings.isRommConfigured) "CONFIGURED" else "OPTIONAL",
                            color = if (settings.isRommConfigured) ThorEmerald else ThorTextSecondary,
                        )
                    },
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = rommUrl,
                    onValueChange = {
                        rommUrl = it
                        onUpdateSettings { s -> s.copy(rommBaseUrl = it) }
                    },
                    label = { Text("RomM Base URL") },
                    placeholder = { Text("http://192.168.1.50:8080") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = rommUser,
                        onValueChange = {
                            rommUser = it
                            onUpdateSettings { s -> s.copy(rommUsername = it) }
                        },
                        label = { Text("Username") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(8.dp),
                    )
                    OutlinedTextField(
                        value = rommPass,
                        onValueChange = {
                            rommPass = it
                            onUpdateSettings { s -> s.copy(rommPassword = it) }
                        },
                        label = { Text("Password") },
                        singleLine = true,
                        visualTransformation = if (showSecrets) VisualTransformation.None else PasswordVisualTransformation(),
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(8.dp),
                    )
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = rommToken,
                    onValueChange = {
                        rommToken = it
                        onUpdateSettings { s -> s.copy(rommApiToken = it) }
                    },
                    label = { Text("Or OAuth2 Bearer Token") },
                    singleLine = true,
                    visualTransformation = if (showSecrets) VisualTransformation.None else PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                )
                Spacer(Modifier.height(6.dp))
                TestConnectionRow(
                    state = rommTestState,
                    onTest = { onTestRomm(rommUrl, rommUser, rommPass, rommToken) },
                )
            }
        }

        item {
            CompactCard {
                SectionHeader(
                    icon = Icons.Rounded.Hub,
                    title = "HOME HUB SYNC (MULTI-DEVICE)",
                    trailing = {
                        MiniBadge(
                            text = if (settings.isHubSyncConfigured) "CONFIGURED" else "OPTIONAL",
                            color = if (settings.isHubSyncConfigured) ThorEmerald else ThorTextSecondary,
                        )
                    },
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = deviceNameText,
                        onValueChange = {
                            deviceNameText = it
                            onUpdateSettings { s -> s.copy(deviceName = it) }
                        },
                        label = { Text("Device Name") },
                        placeholder = { Text("AYN Thor") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(8.dp),
                    )
                    OutlinedTextField(
                        value = deviceIdText,
                        onValueChange = {
                            deviceIdText = it
                            onUpdateSettings { s -> s.copy(deviceId = it) }
                        },
                        label = { Text("Device ID") },
                        placeholder = { Text("ayn-thor-...") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(8.dp),
                    )
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = hubUrlText,
                    onValueChange = {
                        hubUrlText = it
                        onUpdateSettings { s -> s.copy(hubBaseUrl = it) }
                    },
                    label = { Text("ThorMCP-Hub Base URL") },
                    placeholder = { Text("http://192.168.1.50:8765") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = hubTokenText,
                    onValueChange = {
                        hubTokenText = it
                        onUpdateSettings { s -> s.copy(hubApiToken = it) }
                    },
                    label = { Text("Hub Sync / Bearer Token") },
                    singleLine = true,
                    visualTransformation = if (showSecrets) VisualTransformation.None else PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                )
                Spacer(Modifier.height(6.dp))
                CompactToggleRow(
                    title = "Auto-Sync After Index",
                    subtitle = "Pushes compressed library delta after each ROM scan",
                    checked = settings.autoSyncToHub,
                    onCheckedChange = { checked ->
                        onUpdateSettings { s -> s.copy(autoSyncToHub = checked) }
                    },
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = { onTestHub(hubUrlText, hubTokenText) },
                        enabled = hubTestState !is ConnectionTestState.Testing,
                        colors = ButtonDefaults.buttonColors(containerColor = ThorCyan, contentColor = Color.Black),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.height(34.dp),
                    ) {
                        if (hubTestState is ConnectionTestState.Testing) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = Color.Black)
                            Spacer(Modifier.width(6.dp))
                            Text("Testing...", style = MaterialTheme.typography.labelMedium)
                        } else {
                            Text("Test Connection", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    OutlinedButton(
                        onClick = onSyncToHub,
                        enabled = settings.isHubSyncConfigured && !hubSyncStatus.isSyncing,
                        border = BorderStroke(1.dp, ThorEmerald.copy(alpha = 0.65f)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.height(34.dp),
                    ) {
                        if (hubSyncStatus.isSyncing) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = ThorEmerald)
                            Spacer(Modifier.width(6.dp))
                            Text("Syncing...", style = MaterialTheme.typography.labelMedium, color = ThorEmerald)
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(15.dp), tint = ThorEmerald)
                            Spacer(Modifier.width(5.dp))
                            Text("Sync Now", style = MaterialTheme.typography.labelMedium, color = ThorEmerald)
                        }
                    }
                }
                when (hubTestState) {
                    is ConnectionTestState.Success -> {
                        Spacer(Modifier.height(4.dp))
                        Text(text = hubTestState.message, style = MaterialTheme.typography.bodySmall, color = ThorEmerald)
                    }
                    is ConnectionTestState.Failure -> {
                        Spacer(Modifier.height(4.dp))
                        Text(text = hubTestState.message, style = MaterialTheme.typography.bodySmall, color = ThorRose)
                    }
                    ConnectionTestState.Testing -> {
                        Spacer(Modifier.height(4.dp))
                        Text(text = "Contacting ThorMCP-Hub...", style = MaterialTheme.typography.bodySmall, color = ThorAmber)
                    }
                    ConnectionTestState.Idle -> Unit
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Last sync: ${hubSyncStatus.lastMessage}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (hubSyncStatus.lastError != null) ThorRose else ThorTextSecondary,
                )
            }
        }

        item {
            CompactCard {
                SectionHeader(
                    icon = Icons.Rounded.Tune,
                    title = "MCP TOOLS & INDEXING",
                )
                Spacer(Modifier.height(4.dp))
                CompactToggleRow(
                    title = "Enable launch_game_on_device Tool",
                    subtitle = "Allows AI clients to launch games via Android intents",
                    checked = settings.allowLaunchTool,
                    onCheckedChange = { checked ->
                        onUpdateSettings { s -> s.copy(allowLaunchTool = checked) }
                    },
                )
                if (settings.allowLaunchTool) {
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            MiniBadge(
                                text = if (hasOverlayPermission) "OVERLAY GRANTED" else "OVERLAY REQUIRED",
                                color = if (hasOverlayPermission) ThorEmerald else ThorAmber,
                            )
                            Text(
                                text = if (hasOverlayPermission) {
                                    "Background emulator launches allowed"
                                } else {
                                    "Needed on Android 13+ for background launches"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = ThorTextSecondary,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = onRequestOverlayPermission,
                            border = BorderStroke(
                                1.dp,
                                (if (hasOverlayPermission) ThorCyan else ThorAmber).copy(alpha = 0.6f),
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.height(30.dp),
                        ) {
                            Text(
                                text = if (hasOverlayPermission) "Manage" else "Grant",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (hasOverlayPermission) ThorCyan else ThorAmber,
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
                CompactToggleRow(
                    title = "Periodic Background Sync",
                    subtitle = "Incremental scan every 30 minutes while server runs",
                    checked = settings.periodicReindexEnabled,
                    onCheckedChange = { checked ->
                        onUpdateSettings { s -> s.copy(periodicReindexEnabled = checked) }
                    },
                )
            }
        }

        item {
            CompactCard {
                SectionHeader(
                    icon = Icons.Rounded.Extension,
                    title = "DETECTED EMULATORS & CORES",
                    trailing = {
                        IconButton(onClick = onRefreshEmulators, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh emulators", tint = ThorCyan, modifier = Modifier.size(16.dp))
                        }
                    },
                )
                val installed = emulatorSnapshot?.installedEmulators.orEmpty()
                val cores = emulatorSnapshot?.retroArchCores.orEmpty()
                val launcherCount = installed.count { it.category == "launcher" }
                val emuOnlyCount = installed.size - launcherCount
                Text(
                    text = "$emuOnlyCount emulators • $launcherCount frontends • ${cores.size} RetroArch cores",
                    style = MaterialTheme.typography.bodySmall,
                    color = ThorCyan,
                )
                val visibleEmulators = if (showAllEmulators) installed else installed.take(10)
                visibleEmulators.forEach { emu ->
                    val ver = formatVersionTag(emu.versionName)
                    val roleTag = if (emu.category == "launcher") " [Frontend]" else ""
                    val versionSuffix = if (ver.isNotEmpty()) " $ver" else ""
                    Text(
                        text = "• ${emu.displayName}$roleTag (${emu.packageName})$versionSuffix",
                        style = MaterialTheme.typography.labelSmall,
                        color = ThorTextSecondary,
                    )
                }
                if (cores.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    val visibleCores = if (showAllEmulators) cores else cores.take(8)
                    val moreCores = if (!showAllEmulators && cores.size > 8) " (+${cores.size - 8} more)" else ""
                    Text(
                        text = "Cores: ${visibleCores.joinToString(", ") { it.coreName }}$moreCores",
                        style = MaterialTheme.typography.labelSmall,
                        color = ThorEmerald,
                    )
                }
                if (installed.size > 10 || cores.size > 8) {
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = { showAllEmulators = !showAllEmulators },
                        border = BorderStroke(1.dp, ThorCyan.copy(alpha = 0.45f)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(28.dp),
                    ) {
                        Text(
                            text = if (showAllEmulators) "Show fewer" else "Show all (${installed.size})",
                            style = MaterialTheme.typography.labelSmall,
                            color = ThorCyan,
                        )
                    }
                }
            }
        }

        item {
            CompactCard {
                SectionHeader(
                    icon = Icons.Rounded.Info,
                    title = "ABOUT THORMCP",
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_brand_mark),
                        contentDescription = "ThorMCP Icon",
                        modifier = Modifier.size(34.dp),
                    )
                    Column {
                        Text(
                            text = "ThorMCP v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = "MCP Kotlin SDK 0.16.0 • Ktor CIO 3.5.2 • Room FTS4",
                            style = MaterialTheme.typography.labelSmall,
                            color = ThorCyan,
                        )
                        Text(
                            text = "Obtainium-ready signed GitHub Releases build",
                            style = MaterialTheme.typography.labelSmall,
                            color = ThorTextSecondary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PathPickerField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    onPickClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            singleLine = true,
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(8.dp),
        )
        OutlinedButton(
            onClick = onPickClick,
            border = BorderStroke(1.dp, ThorCyan.copy(alpha = 0.5f)),
            contentPadding = PaddingValues(horizontal = 10.dp),
            modifier = Modifier.height(48.dp),
        ) {
            Icon(Icons.Rounded.FolderOpen, contentDescription = "Pick $label", tint = ThorCyan, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun CompactToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = ThorTextSecondary)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun TestConnectionRow(
    state: ConnectionTestState,
    onTest: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Button(
            onClick = onTest,
            enabled = state !is ConnectionTestState.Testing,
            colors = ButtonDefaults.buttonColors(containerColor = ThorCyan, contentColor = Color.Black),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            modifier = Modifier.height(34.dp),
        ) {
            if (state is ConnectionTestState.Testing) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = Color.Black)
                Spacer(Modifier.width(6.dp))
                Text("Testing...", style = MaterialTheme.typography.labelMedium)
            } else {
                Text("Test Connection", style = MaterialTheme.typography.labelMedium)
            }
        }
        when (state) {
            is ConnectionTestState.Success -> Text(
                text = state.message,
                style = MaterialTheme.typography.bodySmall,
                color = ThorEmerald,
            )
            is ConnectionTestState.Failure -> Text(
                text = state.message,
                style = MaterialTheme.typography.bodySmall,
                color = ThorRose,
            )
            ConnectionTestState.Testing -> Text(
                text = "Contacting remote endpoint...",
                style = MaterialTheme.typography.bodySmall,
                color = ThorAmber,
            )
            ConnectionTestState.Idle -> Unit
        }
    }
}

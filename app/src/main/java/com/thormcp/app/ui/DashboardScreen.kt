package com.thormcp.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.thormcp.app.data.db.PlatformStatRow
import com.thormcp.app.data.prefs.AppSettings
import com.thormcp.app.mcp.HubSyncStatusSnapshot
import com.thormcp.app.mcp.IndexStatusSnapshot
import com.thormcp.app.mcp.ServerStatusSnapshot
import com.thormcp.app.mcp.ToolCallLogEntry
import com.thormcp.app.ui.components.PulsingStatusDot
import com.thormcp.app.ui.components.SectionHeader
import com.thormcp.app.ui.components.formatByteSize
import com.thormcp.app.ui.components.formatUptime
import com.thormcp.app.ui.theme.ThorAmber
import com.thormcp.app.ui.theme.ThorBorder
import com.thormcp.app.ui.theme.ThorCyan
import com.thormcp.app.ui.theme.ThorEmerald
import com.thormcp.app.ui.theme.ThorRose
import com.thormcp.app.ui.theme.ThorSurface
import com.thormcp.app.ui.theme.ThorSurfaceElevated
import com.thormcp.app.ui.theme.ThorTextSecondary
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val prettyConfigJson = Json { prettyPrint = true }

internal fun buildMcpClientConfigJson(url: String, bearerToken: String): String {
    val trimmedToken = bearerToken.trim()
    val root = buildJsonObject {
        putJsonObject("mcpServers") {
            putJsonObject("thormcp") {
                put("type", "http")
                put("url", url)
                if (trimmedToken.isNotEmpty()) {
                    putJsonObject("headers") {
                        put("Authorization", "Bearer $trimmedToken")
                    }
                }
            }
        }
    }
    return prettyConfigJson.encodeToString(JsonObject.serializer(), root)
}

@Composable
fun DashboardScreen(
    serverStatus: ServerStatusSnapshot,
    indexStatus: IndexStatusSnapshot,
    hubSyncStatus: HubSyncStatusSnapshot,
    settings: AppSettings,
    hasAllFilesAccess: Boolean,
    hasOverlayPermission: Boolean,
    lanIp: String?,
    totalGames: Int,
    playedGames: Int,
    totalStorageBytes: Long,
    platformStats: List<PlatformStatRow>,
    recentLogs: List<ToolCallLogEntry>,
    onRequestOverlayPermission: () -> Unit,
    onToggleServer: (Boolean) -> Unit,
    onReindex: () -> Unit,
    onSyncToHub: () -> Unit,
    onClearLogs: () -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val effectivePort = if (serverStatus.isRunning) serverStatus.port else settings.port
    val effectiveLanIp = serverStatus.lanIp ?: lanIp
    val localUrl = "http://127.0.0.1:$effectivePort/mcp"
    val lanUrl = effectiveLanIp?.let { "http://$it:$effectivePort/mcp" }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!hasAllFilesAccess) {
            item {
                StoragePermissionCard(
                    onGrantClick = {
                        val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                            data = Uri.parse("package:${context.packageName}")
                        }
                        runCatching { context.startActivity(intent) }
                            .onFailure {
                                context.startActivity(
                                    Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION),
                                )
                            }
                    },
                )
            }
        }

        if (settings.allowLaunchTool && !hasOverlayPermission) {
            item {
                OverlayPermissionCard(onGrantClick = onRequestOverlayPermission)
            }
        }

        item {
            ServerControlCard(
                serverStatus = serverStatus,
                hubSyncStatus = hubSyncStatus,
                settings = settings,
                hasOverlayPermission = hasOverlayPermission,
                onToggleServer = onToggleServer,
            )
        }

        item {
            EndpointsCard(
                localUrl = localUrl,
                lanUrl = lanUrl,
                bindToLan = settings.bindToLan,
                port = effectivePort,
                bearerToken = settings.bearerToken,
                onCopy = { label, value ->
                    copyToClipboard(context, label, value)
                    onShowMessage("Copied $label")
                },
            )
        }

        item {
            LibrarySnapshotCard(
                totalGames = totalGames,
                playedGames = playedGames,
                platformsCount = platformStats.size,
                totalStorageBytes = totalStorageBytes,
                indexStatus = indexStatus,
                settings = settings,
                hubSyncStatus = hubSyncStatus,
                onReindex = onReindex,
                onSyncToHub = onSyncToHub,
            )
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionHeader(
                    icon = Icons.Rounded.Terminal,
                    title = "MCP ACTIVITY LOG (${recentLogs.size})",
                    trailing = if (recentLogs.isNotEmpty()) {
                        {
                            IconButton(
                                onClick = onClearLogs,
                                modifier = Modifier.size(28.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteSweep,
                                    contentDescription = "Clear logs",
                                    tint = ThorTextSecondary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    } else {
                        null
                    },
                )
            }
        }

        if (recentLogs.isEmpty()) {
            item {
                CompactCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PowerSettingsNew,
                            contentDescription = null,
                            tint = if (serverStatus.isRunning) ThorEmerald else ThorTextSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = if (serverStatus.isRunning) {
                                "Listening for MCP tool calls & resource reads on $localUrl..."
                            } else {
                                "Start the server above and point an AI client to $localUrl to view live MCP traffic."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = ThorTextSecondary,
                        )
                    }
                }
            }
        } else {
            items(recentLogs, key = { it.id }) { entry ->
                ToolLogEntryCard(entry = entry)
            }
        }
    }
}

@Composable
private fun StoragePermissionCard(onGrantClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF231807)),
        border = BorderStroke(1.dp, ThorAmber.copy(alpha = 0.6f)),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = ThorAmber, modifier = Modifier.size(18.dp))
                Text(
                    text = "All Files Access Required",
                    style = MaterialTheme.typography.titleSmall,
                    color = ThorAmber,
                )
            }
            Text(
                text = "ThorMCP needs MANAGE_EXTERNAL_STORAGE to index ROMs, RetroHrai gamelist.xml assets, RetroArch cores, and save files.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Button(
                onClick = onGrantClick,
                colors = ButtonDefaults.buttonColors(containerColor = ThorAmber, contentColor = Color.Black),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.height(34.dp),
            ) {
                Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Grant Storage Permission", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun OverlayPermissionCard(onGrantClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1F1909)),
        border = BorderStroke(1.dp, ThorAmber.copy(alpha = 0.55f)),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Layers, contentDescription = null, tint = ThorAmber, modifier = Modifier.size(18.dp))
                Text(
                    text = "Overlay Permission Needed for Background Launches",
                    style = MaterialTheme.typography.titleSmall,
                    color = ThorAmber,
                )
            }
            Text(
                text = "Android 13+ blocks background apps from launching emulators directly unless 'Display over other apps' (SYSTEM_ALERT_WINDOW) is granted. Without it, remote launch requests post a tap-to-launch notification instead.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Button(
                onClick = onGrantClick,
                colors = ButtonDefaults.buttonColors(containerColor = ThorAmber, contentColor = Color.Black),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.height(34.dp),
            ) {
                Icon(Icons.Rounded.Layers, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Grant Overlay Permission", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ServerControlCard(
    serverStatus: ServerStatusSnapshot,
    hubSyncStatus: HubSyncStatusSnapshot,
    settings: AppSettings,
    hasOverlayPermission: Boolean,
    onToggleServer: (Boolean) -> Unit,
) {
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(serverStatus.isRunning, serverStatus.startedAtMs) {
        if (serverStatus.isRunning && serverStatus.startedAtMs != null) {
            while (true) {
                nowMs = System.currentTimeMillis()
                delay(1_000L)
            }
        }
    }

    val activeToolCount = 4 +
        (if (settings.isRommConfigured) 1 else 0) +
        (if (settings.allowLaunchTool) 1 else 0)

    val borderColor = if (serverStatus.isRunning) ThorEmerald.copy(alpha = 0.5f) else ThorBorder
    val cardShape = RoundedCornerShape(12.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(
                if (serverStatus.isRunning) {
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF0A1D18),
                            ThorSurface,
                        ),
                    )
                } else {
                    Brush.verticalGradient(colors = listOf(ThorSurface, ThorSurface))
                },
            )
            .border(1.dp, borderColor, cardShape),
    ) {
        Column(modifier = Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StatusPill(
                            text = if (serverStatus.isRunning) "ONLINE" else "STOPPED",
                            color = if (serverStatus.isRunning) ThorEmerald else ThorTextSecondary,
                            pulsing = serverStatus.isRunning,
                        )
                        Text(
                            text = "${serverStatus.activeSessions} client${if (serverStatus.activeSessions == 1) "" else "s"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = ThorCyan,
                        )
                        if (serverStatus.isRunning && serverStatus.startedAtMs != null) {
                            Text(
                                text = "UP ${formatUptime(nowMs - serverStatus.startedAtMs)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = ThorEmerald,
                            )
                        }
                    }
                    Text(
                        text = "$activeToolCount/6 MCP tools • 2 resources active",
                        style = MaterialTheme.typography.bodySmall,
                        color = ThorTextSecondary,
                    )
                }

                Switch(
                    checked = serverStatus.isRunning,
                    onCheckedChange = onToggleServer,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.Black,
                        checkedTrackColor = ThorEmerald,
                    ),
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                MiniBadge(
                    text = if (settings.bindToLan) "LAN 0.0.0.0" else "LOCAL 127.0.0.1",
                    color = ThorCyan,
                )
                if (settings.bearerToken.isNotBlank()) {
                    MiniBadge(text = "BEARER AUTH", color = ThorEmerald)
                }
                if (settings.keepWakeAndWifiLock) {
                    MiniBadge(text = "WAKE+WIFI LOCK", color = ThorAmber)
                }
                if (settings.allowLaunchTool) {
                    MiniBadge(
                        text = if (hasOverlayPermission) "LAUNCH READY" else "LAUNCH: NOTIFY",
                        color = if (hasOverlayPermission) ThorEmerald else ThorAmber,
                    )
                }
                if (settings.isIgdbConfigured) {
                    MiniBadge(text = "IGDB READY", color = ThorCyan)
                }
                if (settings.isRommConfigured) {
                    MiniBadge(text = "ROMM READY", color = ThorEmerald)
                }
                if (settings.isHubSyncConfigured) {
                    val hubBadgeText = when {
                        hubSyncStatus.isSyncing -> "HUB SYNCING"
                        hubSyncStatus.lastError != null -> "HUB ERROR"
                        hubSyncStatus.lastSyncedAt != null -> "HUB SYNCED"
                        else -> "HUB READY"
                    }
                    val hubBadgeColor = when {
                        hubSyncStatus.lastError != null -> ThorRose
                        hubSyncStatus.lastSyncedAt != null -> ThorEmerald
                        else -> ThorCyan
                    }
                    MiniBadge(text = hubBadgeText, color = hubBadgeColor)
                }
            }

            if (!serverStatus.errorMessage.isNullOrBlank()) {
                Text(
                    text = serverStatus.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = ThorRose,
                )
            }
        }
    }
}

@Composable
private fun EndpointsCard(
    localUrl: String,
    lanUrl: String?,
    bindToLan: Boolean,
    port: Int,
    bearerToken: String,
    onCopy: (String, String) -> Unit,
) {
    CompactCard {
        SectionHeader(
            icon = Icons.Rounded.Hub,
            title = "MCP ENDPOINTS (STREAMABLE HTTP + SSE)",
        )
        Spacer(Modifier.height(6.dp))
        EndpointRow(
            label = "Local",
            url = localUrl,
            onCopy = { onCopy("Local MCP URL", localUrl) },
        )
        if (bindToLan) {
            Spacer(Modifier.height(4.dp))
            EndpointRow(
                label = "LAN",
                url = lanUrl ?: "Wi-Fi IP unavailable (0.0.0.0:$port/mcp)",
                enabled = lanUrl != null,
                onCopy = { lanUrl?.let { onCopy("LAN MCP URL", it) } },
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "SSE: /sse  •  Health: /health",
                style = MaterialTheme.typography.labelSmall,
                color = ThorTextSecondary,
            )
            OutlinedButton(
                onClick = {
                    val targetUrl = if (bindToLan && lanUrl != null) lanUrl else localUrl
                    onCopy("MCP Client JSON", buildMcpClientConfigJson(targetUrl, bearerToken))
                },
                border = BorderStroke(1.dp, ThorCyan.copy(alpha = 0.45f)),
                contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp),
                modifier = Modifier.height(28.dp),
            ) {
                Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(13.dp), tint = ThorCyan)
                Spacer(Modifier.width(4.dp))
                Text("Copy JSON Config", style = MaterialTheme.typography.labelSmall, color = ThorCyan)
            }
        }
    }
}

@Composable
private fun EndpointRow(
    label: String,
    url: String,
    enabled: Boolean = true,
    onCopy: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(ThorSurfaceElevated)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = label.uppercase(), style = MaterialTheme.typography.labelSmall, color = ThorTextSecondary)
            Text(
                text = url,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = if (enabled) ThorCyan else ThorTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onCopy, enabled = enabled, modifier = Modifier.size(30.dp)) {
            Icon(
                imageVector = Icons.Rounded.ContentCopy,
                contentDescription = "Copy $label URL",
                tint = if (enabled) ThorCyan else ThorTextSecondary,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun LibrarySnapshotCard(
    totalGames: Int,
    playedGames: Int,
    platformsCount: Int,
    totalStorageBytes: Long,
    indexStatus: IndexStatusSnapshot,
    settings: AppSettings,
    hubSyncStatus: HubSyncStatusSnapshot,
    onReindex: () -> Unit,
    onSyncToHub: () -> Unit,
) {
    val playedRatio = if (totalGames > 0) (playedGames.toFloat() / totalGames.toFloat()).coerceIn(0f, 1f) else 0f
    val playedPct = (playedRatio * 100f).toInt()
    val backlogCount = (totalGames - playedGames).coerceAtLeast(0)

    CompactCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                SectionHeader(
                    icon = Icons.Rounded.Storage,
                    title = "LIBRARY SNAPSHOT",
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatColumn(value = totalGames.toString(), label = "Games", color = ThorCyan)
                    StatColumn(value = platformsCount.toString(), label = "Systems", color = MaterialTheme.colorScheme.onSurface)
                    StatColumn(value = playedGames.toString(), label = "Saves", color = ThorEmerald)
                    StatColumn(value = formatByteSize(totalStorageBytes), label = "Size", color = ThorAmber)
                }
            }

            OutlinedButton(
                onClick = onReindex,
                enabled = !indexStatus.isIndexing,
                border = BorderStroke(1.dp, ThorCyan.copy(alpha = 0.6f)),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier.height(34.dp),
            ) {
                if (indexStatus.isIndexing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = ThorCyan,
                    )
                } else {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(15.dp), tint = ThorCyan)
                }
                Spacer(Modifier.width(5.dp))
                Text(
                    text = if (indexStatus.isIndexing) "Scanning..." else "Re-index",
                    style = MaterialTheme.typography.labelMedium,
                    color = ThorCyan,
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Played vs. Backlog ($playedPct% played)",
                style = MaterialTheme.typography.labelSmall,
                color = ThorTextSecondary,
            )
            Text(
                text = "$backlogCount unplayed",
                style = MaterialTheme.typography.labelSmall,
                color = ThorAmber,
            )
        }
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(ThorSurfaceElevated),
        ) {
            if (playedRatio > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(playedRatio)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(ThorCyan, ThorEmerald),
                            ),
                        ),
                )
            }
        }

        Spacer(Modifier.height(6.dp))
        Text(
            text = indexStatus.message,
            style = MaterialTheme.typography.labelSmall,
            color = ThorTextSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        if (settings.isHubSyncConfigured) {
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(ThorSurfaceElevated)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "HUB (${settings.deviceName.ifBlank { settings.deviceId.ifBlank { "This Device" } }})",
                        style = MaterialTheme.typography.labelSmall,
                        color = ThorCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = hubSyncStatus.lastMessage,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (hubSyncStatus.lastError != null) ThorRose else ThorTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(
                    onClick = onSyncToHub,
                    enabled = !hubSyncStatus.isSyncing,
                    border = BorderStroke(1.dp, ThorEmerald.copy(alpha = 0.6f)),
                    contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp),
                    modifier = Modifier.height(28.dp),
                ) {
                    if (hubSyncStatus.isSyncing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(12.dp),
                            strokeWidth = 2.dp,
                            color = ThorEmerald,
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Syncing...", style = MaterialTheme.typography.labelSmall, color = ThorEmerald)
                    } else {
                        Icon(Icons.Rounded.Hub, contentDescription = null, modifier = Modifier.size(13.dp), tint = ThorEmerald)
                        Spacer(Modifier.width(4.dp))
                        Text("Sync Hub", style = MaterialTheme.typography.labelSmall, color = ThorEmerald)
                    }
                }
            }
        }
    }
}

@Composable
private fun StatColumn(value: String, label: String, color: Color) {
    Column {
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = color,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = ThorTextSecondary,
        )
    }
}

@Composable
private fun ToolLogEntryCard(entry: ToolCallLogEntry) {
    val timeText = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(entry.timestampMs))
    val isResource = entry.toolOrResourceName.startsWith("resource:")
    val dotColor = when {
        !entry.success -> ThorRose
        isResource -> ThorAmber
        else -> ThorEmerald
    }
    CompactCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f),
            ) {
                PulsingStatusDot(color = dotColor, active = false, size = 7.dp)
                Text(
                    text = entry.toolOrResourceName,
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = "$timeText • ${entry.durationMs}ms",
                style = MaterialTheme.typography.labelSmall,
                color = ThorTextSecondary,
            )
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = entry.resultSummary,
            style = MaterialTheme.typography.bodySmall,
            color = if (entry.success) ThorCyan else ThorRose,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (entry.argumentsSummary != "{}") {
            Text(
                text = "args: ${entry.argumentsSummary}",
                style = MaterialTheme.typography.labelSmall,
                color = ThorTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun CompactCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = ThorSurface),
        border = BorderStroke(1.dp, ThorBorder),
    ) {
        Column(modifier = Modifier.padding(11.dp)) {
            content()
        }
    }
}

@Composable
fun StatusPill(
    text: String,
    color: Color,
    pulsing: Boolean = false,
) {
    Surface(
        color = color.copy(alpha = 0.16f),
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.5f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            PulsingStatusDot(color = color, active = pulsing, size = 6.dp)
            Text(text = text, style = MaterialTheme.typography.labelSmall, color = color)
        }
    }
}

@Composable
fun MiniBadge(text: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.12f),
        shape = RoundedCornerShape(6.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    cm?.setPrimaryClip(ClipData.newPlainText(label, text))
}

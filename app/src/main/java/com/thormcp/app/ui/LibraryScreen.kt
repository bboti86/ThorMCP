package com.thormcp.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.thormcp.app.data.db.GameEntity
import com.thormcp.app.data.db.PlatformStatRow
import com.thormcp.app.emulators.InstalledEmulator
import com.thormcp.app.ui.components.LocalCoverArtThumbnail
import com.thormcp.app.ui.components.PlatformBadge
import com.thormcp.app.ui.components.formatByteSize
import com.thormcp.app.ui.theme.ThorAmber
import com.thormcp.app.ui.theme.ThorCyan
import com.thormcp.app.ui.theme.ThorEmerald
import com.thormcp.app.ui.theme.ThorSurface
import com.thormcp.app.ui.theme.ThorTextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LibraryScreen(
    searchQuery: String,
    selectedFilter: String?,
    platformStats: List<PlatformStatRow>,
    games: List<GameEntity>,
    onSearchChange: (String) -> Unit,
    onFilterChange: (String?) -> Unit,
    loadCompatibleEmulators: suspend (String) -> List<InstalledEmulator>,
    onLaunchGame: (GameEntity, String?) -> Unit,
    onReindex: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    var selectedGame by remember { mutableStateOf<GameEntity?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = {
                Text(
                    text = "FTS search title, genre, developer...",
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            leadingIcon = {
                Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchChange("") }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear search", modifier = Modifier.size(16.dp))
                    }
                }
            },
            shape = RoundedCornerShape(10.dp),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            CompactFilterChip(
                selected = selectedFilter == null,
                label = "All",
                onClick = { onFilterChange(null) },
            )
            CompactFilterChip(
                selected = selectedFilter == MainViewModel.FILTER_PLAYED,
                label = "Has Saves",
                onClick = {
                    onFilterChange(
                        if (selectedFilter == MainViewModel.FILTER_PLAYED) null else MainViewModel.FILTER_PLAYED,
                    )
                },
            )
            for (stat in platformStats) {
                CompactFilterChip(
                    selected = selectedFilter == stat.platform,
                    label = "${stat.platform.uppercase()} (${stat.gameCount})",
                    onClick = {
                        onFilterChange(if (selectedFilter == stat.platform) null else stat.platform)
                    },
                )
            }
        }

        if (games.isEmpty()) {
            LibraryEmptyStateCard(
                isFiltered = searchQuery.isNotBlank() || selectedFilter != null,
                onReindex = onReindex,
                onOpenSettings = onOpenSettings,
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(games, key = { it.id }) { game ->
                    GameRowCard(
                        game = game,
                        onClick = { selectedGame = game },
                    )
                }
            }
        }
    }

    selectedGame?.let { game ->
        GameDetailsDialog(
            game = game,
            loadCompatibleEmulators = loadCompatibleEmulators,
            onDismiss = { selectedGame = null },
            onLaunch = { pkg ->
                onLaunchGame(game, pkg)
                selectedGame = null
            },
        )
    }
}

@Composable
private fun LibraryEmptyStateCard(
    isFiltered: Boolean,
    onReindex: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    CompactCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.SportsEsports,
                contentDescription = null,
                tint = ThorCyan,
                modifier = Modifier.size(30.dp),
            )
            Text(
                text = if (isFiltered) "No matching games" else "Your library is empty",
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = if (isFiltered) {
                    "Try clearing your search query or switching platform filters."
                } else {
                    "Point ThorMCP at your ROMs and RetroHrai! assets directories in Settings, then run a library scan."
                },
                style = MaterialTheme.typography.bodySmall,
                color = ThorTextSecondary,
            )
            if (!isFiltered) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onReindex,
                        colors = ButtonDefaults.buttonColors(containerColor = ThorCyan, contentColor = Color.Black),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.height(34.dp),
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Re-index Now", style = MaterialTheme.typography.labelMedium)
                    }
                    OutlinedButton(
                        onClick = onOpenSettings,
                        border = BorderStroke(1.dp, ThorCyan.copy(alpha = 0.5f)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.height(34.dp),
                    ) {
                        Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(15.dp), tint = ThorCyan)
                        Spacer(Modifier.width(5.dp))
                        Text("Storage Paths", style = MaterialTheme.typography.labelMedium, color = ThorCyan)
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactFilterChip(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = ThorCyan.copy(alpha = 0.2f),
            selectedLabelColor = ThorCyan,
        ),
        modifier = Modifier.height(30.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GameRowCard(
    game: GameEntity,
    onClick: () -> Unit,
) {
    CompactCard(
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            LocalCoverArtThumbnail(
                coverArtPath = game.coverArtPath,
                platform = game.platform,
                width = 46.dp,
                height = 60.dp,
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = game.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(6.dp))
                    PlatformBadge(platform = game.platform)
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    if (game.hasSaveData) {
                        MiniBadge(text = "SAVED", color = ThorEmerald)
                    }
                    if (!game.manualPdfPath.isNullOrBlank()) {
                        MiniBadge(text = "PDF", color = ThorAmber)
                    }
                    formatRatingBadge(game.rating)?.let { ratingText ->
                        MiniBadge(text = "★ $ratingText", color = ThorAmber)
                    }
                    if (game.fileSizeBytes > 0L) {
                        MiniBadge(text = formatByteSize(game.fileSizeBytes), color = ThorTextSecondary)
                    }
                    game.genre?.let { genre ->
                        Text(
                            text = genre,
                            style = MaterialTheme.typography.labelSmall,
                            color = ThorTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.align(Alignment.CenterVertically),
                        )
                    }
                }

                if (!game.description.isNullOrBlank()) {
                    Text(
                        text = game.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = ThorTextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun GameDetailsDialog(
    game: GameEntity,
    loadCompatibleEmulators: suspend (String) -> List<InstalledEmulator>,
    onDismiss: () -> Unit,
    onLaunch: (String?) -> Unit,
) {
    var emulators by remember(game.id) { mutableStateOf<List<InstalledEmulator>>(emptyList()) }
    LaunchedEffect(game.id) {
        emulators = loadCompatibleEmulators(game.platform)
    }

    val lastPlayedStr = game.lastPlayedTimestamp?.let {
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(it))
    } ?: "None detected"

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ThorSurface,
        title = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LocalCoverArtThumbnail(
                    coverArtPath = game.coverArtPath,
                    platform = game.platform,
                    width = 56.dp,
                    height = 74.dp,
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = game.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PlatformBadge(platform = game.platform)
                        formatRatingBadge(game.rating)?.let { ratingText ->
                            MiniBadge(text = "★ $ratingText", color = ThorAmber)
                        }
                    }
                    Text(
                        text = game.genre ?: "Uncategorized",
                        style = MaterialTheme.typography.labelSmall,
                        color = ThorTextSecondary,
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (!game.description.isNullOrBlank()) {
                    Text(game.description, style = MaterialTheme.typography.bodySmall)
                }
                DetailLine("Developer", game.developer ?: "Unknown")
                DetailLine("Publisher", game.publisher ?: "Unknown")
                DetailLine("Release", game.releaseDate ?: "Unknown")
                DetailLine("Size", formatByteSize(game.fileSizeBytes))
                DetailLine("Last Save/Play", lastPlayedStr)
                DetailLine("ROM Path", game.romPath, monospace = true)
                game.coverArtPath?.let { DetailLine("Cover Art", it, monospace = true) }
                game.manualPdfPath?.let { DetailLine("Manual PDF", it, monospace = true) }

                if (emulators.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Text("Compatible Installed Emulators:", style = MaterialTheme.typography.labelMedium, color = ThorCyan)
                    for (emu in emulators) {
                        OutlinedButton(
                            onClick = { onLaunch(emu.packageName) },
                            border = BorderStroke(1.dp, ThorEmerald.copy(alpha = 0.5f)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(34.dp),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp), tint = ThorEmerald)
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Launch in ${emu.displayName}",
                                style = MaterialTheme.typography.labelMedium,
                                color = ThorEmerald,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onLaunch(null) },
                colors = ButtonDefaults.buttonColors(containerColor = ThorCyan, contentColor = Color.Black),
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Launch Default")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
    )
}

@Composable
private fun DetailLine(label: String, value: String, monospace: Boolean = false) {
    Column {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = ThorTextSecondary)
        Text(
            text = value,
            style = if (monospace) {
                MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace)
            } else {
                MaterialTheme.typography.bodySmall
            },
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

private fun formatRatingBadge(rating: Float?): String? {
    if (rating == null || rating <= 0f) return null
    return if (rating <= 1.0f) {
        "${(rating * 100f).toInt()}%"
    } else {
        String.format(Locale.US, "%.1f", rating)
    }
}

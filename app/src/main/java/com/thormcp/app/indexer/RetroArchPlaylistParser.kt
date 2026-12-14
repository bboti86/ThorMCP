package com.thormcp.app.indexer

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

data class PlaylistEntry(
    val romPath: String,
    val label: String?,
    val corePath: String?,
    val coreName: String?,
    val platformHint: String?,
)

@Serializable
private data class RetroArchPlaylistJson(
    val items: List<RetroArchPlaylistItemJson> = emptyList(),
)

@Serializable
private data class RetroArchPlaylistItemJson(
    val path: String = "",
    val label: String? = null,
    @SerialName("core_path")
    val corePath: String? = null,
    @SerialName("core_name")
    val coreName: String? = null,
    @SerialName("db_name")
    val dbName: String? = null,
)

object RetroArchPlaylistParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parse(content: String, playlistFileName: String = ""): List<PlaylistEntry> {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return emptyList()

        val fallbackPlatform = inferPlatformFromPlaylistName(playlistFileName)
        return if (trimmed.startsWith("{")) {
            val parsed = runCatching { json.decodeFromString<RetroArchPlaylistJson>(trimmed) }
                .getOrNull() ?: return emptyList()
            parsed.items
                .filter { it.path.isNotBlank() }
                .map { item ->
                    val dbPlatform = item.dbName
                        ?.removeSuffix(".lpl")
                        ?.let { inferPlatformFromPlaylistName(it) }
                    PlaylistEntry(
                        romPath = item.path,
                        label = item.label?.takeIf { it.isNotBlank() },
                        corePath = item.corePath?.takeIf { it.isNotBlank() && it != "DETECT" },
                        coreName = item.coreName?.takeIf { it.isNotBlank() && it != "DETECT" },
                        platformHint = dbPlatform ?: fallbackPlatform,
                    )
                }
        } else {
            parseLegacyLines(trimmed, fallbackPlatform)
        }
    }

    private fun parseLegacyLines(content: String, fallbackPlatform: String?): List<PlaylistEntry> {
        val lines = content.lines()
        val entries = mutableListOf<PlaylistEntry>()
        var i = 0
        while (i + 1 < lines.size) {
            val path = lines[i].trim()
            if (path.isEmpty()) {
                i++
                continue
            }
            val label = lines.getOrNull(i + 1)?.trim()?.takeIf { it.isNotEmpty() }
            val corePath = lines.getOrNull(i + 2)?.trim()?.takeIf { it.isNotEmpty() && it != "DETECT" }
            val coreName = lines.getOrNull(i + 3)?.trim()?.takeIf { it.isNotEmpty() && it != "DETECT" }
            val dbName = lines.getOrNull(i + 5)?.trim()?.removeSuffix(".lpl")
            entries += PlaylistEntry(
                romPath = path,
                label = label,
                corePath = corePath,
                coreName = coreName,
                platformHint = dbName?.let { inferPlatformFromPlaylistName(it) } ?: fallbackPlatform,
            )
            i += 6
        }
        return entries
    }

    private fun inferPlatformFromPlaylistName(name: String): String? {
        val lower = name.removeSuffix(".lpl").lowercase()
        return when {
            "super nintendo" in lower || "snes" in lower -> "snes"
            "nintendo entertainment system" in lower || lower.endsWith("nes") -> "nes"
            "game boy advance" in lower || "gba" in lower -> "gba"
            "game boy color" in lower || "gbc" in lower -> "gbc"
            "game boy" in lower -> "gb"
            "nintendo ds" in lower || "nds" in lower -> "nds"
            "nintendo 3ds" in lower || "3ds" in lower -> "3ds"
            "nintendo 64" in lower || "n64" in lower -> "n64"
            "gamecube" in lower -> "gc"
            "wii u" in lower -> "wiiu"
            "wii" in lower -> "wii"
            "playstation portable" in lower || "psp" in lower -> "psp"
            "playstation 2" in lower || "ps2" in lower -> "ps2"
            "playstation" in lower || "psx" in lower -> "psx"
            "dreamcast" in lower -> "dreamcast"
            "saturn" in lower -> "saturn"
            "mega drive" in lower || "genesis" in lower -> "genesis"
            "master system" in lower -> "sms"
            "game gear" in lower -> "gamegear"
            "pc engine" in lower || "turbografx" in lower -> "pcengine"
            "neo geo" in lower -> "neogeo"
            "fbneo" in lower || "mame" in lower || "arcade" in lower -> "arcade"
            "scummvm" in lower -> "scummvm"
            else -> PlatformCatalog.findBySlugOrAlias(lower)?.slug
        }
    }
}

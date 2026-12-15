package com.thormcp.app.sync

import com.thormcp.app.BuildConfig
import com.thormcp.app.data.db.GameDao
import com.thormcp.app.data.prefs.SettingsProvider
import com.thormcp.app.emulators.EmulatorLookup
import com.thormcp.app.indexer.SaveFileInfo
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.MessageDigest

@Serializable
data class SyncSaveFileDto(
    val path: String,
    val type: String = "save",
    @SerialName("modified_at")
    val modifiedAt: Long = 0L,
    @SerialName("size_bytes")
    val sizeBytes: Long = 0L,
)

@Serializable
data class SyncGameDto(
    @SerialName("device_game_id")
    val deviceGameId: Long,
    val title: String,
    @SerialName("normalized_title")
    val normalizedTitle: String,
    val platform: String,
    @SerialName("rom_path")
    val romPath: String,
    @SerialName("file_size_bytes")
    val fileSizeBytes: Long = 0L,
    @SerialName("file_modified_at")
    val fileModifiedAt: Long = 0L,
    val description: String? = null,
    val genre: String? = null,
    @SerialName("release_date")
    val releaseDate: String? = null,
    val developer: String? = null,
    val publisher: String? = null,
    val players: String? = null,
    val rating: Float? = null,
    @SerialName("cover_art_path")
    val coverArtPath: String? = null,
    @SerialName("manual_pdf_path")
    val manualPdfPath: String? = null,
    @SerialName("has_save_data")
    val hasSaveData: Boolean = false,
    @SerialName("save_files")
    val saveFiles: List<SyncSaveFileDto> = emptyList(),
    @SerialName("last_played_timestamp")
    val lastPlayedTimestamp: Long? = null,
    @SerialName("metadata_source")
    val metadataSource: String = "filename",
)

@Serializable
data class SyncEmulatorDto(
    @SerialName("package_name")
    val packageName: String,
    @SerialName("display_name")
    val displayName: String,
    @SerialName("version_name")
    val versionName: String = "",
    @SerialName("version_code")
    val versionCode: Long = 0L,
    val category: String = "standalone",
    @SerialName("supported_platforms")
    val supportedPlatforms: List<String> = emptyList(),
    @SerialName("is_custom")
    val isCustom: Boolean = false,
)

@Serializable
data class SyncRetroArchCoreDto(
    @SerialName("core_name")
    val coreName: String,
    @SerialName("file_name")
    val fileName: String,
    val path: String = "",
    val source: String = "config",
    @SerialName("supported_platforms")
    val supportedPlatforms: List<String> = emptyList(),
)

@Serializable
data class SyncSnapshotPayload(
    @SerialName("schema_version")
    val schemaVersion: Int = 1,
    @SerialName("device_id")
    val deviceId: String,
    @SerialName("device_name")
    val deviceName: String,
    @SerialName("app_version")
    val appVersion: String,
    @SerialName("lan_mcp_url")
    val lanMcpUrl: String? = null,
    @SerialName("auth_required")
    val authRequired: Boolean = false,
    @SerialName("snapshot_hash")
    val snapshotHash: String,
    @SerialName("synced_at")
    val syncedAt: Long,
    @SerialName("retroarch_base_path")
    val retroarchBasePath: String? = null,
    val games: List<SyncGameDto> = emptyList(),
    @SerialName("installed_emulators")
    val installedEmulators: List<SyncEmulatorDto> = emptyList(),
    @SerialName("retroarch_cores")
    val retroarchCores: List<SyncRetroArchCoreDto> = emptyList(),
)

@Serializable
data class HubPushResponse(
    val status: String = "ok",
    @SerialName("device_id")
    val deviceId: String = "",
    @SerialName("snapshot_hash")
    val snapshotHash: String = "",
    @SerialName("games_count")
    val gamesCount: Int = 0,
)

@Serializable
private data class CanonicalHashSeed(
    val schemaVersion: Int = 1,
    val deviceId: String,
    val deviceName: String,
    val retroarchBasePath: String?,
    val games: List<SyncGameDto>,
    val installedEmulators: List<SyncEmulatorDto>,
    val retroarchCores: List<SyncRetroArchCoreDto>,
)

class SyncSnapshotBuilder(
    private val gameDao: GameDao,
    private val emulatorDetector: EmulatorLookup,
    private val settingsProvider: SettingsProvider,
    private val appVersion: String = BuildConfig.VERSION_NAME,
    private val timeProviderMs: () -> Long = { System.currentTimeMillis() },
) {
    private val saveFilesJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val canonicalJson = Json {
        encodeDefaults = true
        explicitNulls = true
    }

    suspend fun buildSnapshot(lanIp: String?): SyncSnapshotPayload {
        val settings = settingsProvider.getCurrentSettings()
        val deviceId = settings.deviceId.trim().ifEmpty { "android-handheld" }
        val deviceName = settings.deviceName.trim().ifEmpty { deviceId }
        val lanMcpUrl = if (settings.bindToLan && !lanIp.isNullOrBlank()) {
            "http://$lanIp:${settings.port}/mcp"
        } else {
            null
        }

        val allGames = gameDao.getAllGames()
            .sortedBy { it.romPath }
            .map { g ->
                val saves = parseSaveFiles(g.saveFilesJson)
                    .sortedBy { it.path }
                    .map { sf ->
                        SyncSaveFileDto(
                            path = sf.path,
                            type = sf.type,
                            modifiedAt = sf.modifiedAt,
                            sizeBytes = sf.sizeBytes,
                        )
                    }
                SyncGameDto(
                    deviceGameId = g.id,
                    title = g.title,
                    normalizedTitle = g.normalizedTitle,
                    platform = g.platform,
                    romPath = g.romPath,
                    fileSizeBytes = g.fileSizeBytes,
                    fileModifiedAt = g.fileModifiedAt,
                    description = g.description,
                    genre = g.genre,
                    releaseDate = g.releaseDate,
                    developer = g.developer,
                    publisher = g.publisher,
                    players = g.players,
                    rating = g.rating,
                    coverArtPath = g.coverArtPath,
                    manualPdfPath = g.manualPdfPath,
                    hasSaveData = g.hasSaveData,
                    saveFiles = saves,
                    lastPlayedTimestamp = g.lastPlayedTimestamp,
                    metadataSource = g.metadataSource,
                )
            }

        val emuSnapshot = emulatorDetector.getSnapshot(platformFilter = null)
        val emulators = emuSnapshot.installedEmulators
            .sortedBy { it.packageName }
            .map { e ->
                SyncEmulatorDto(
                    packageName = e.packageName,
                    displayName = e.displayName,
                    versionName = e.versionName,
                    versionCode = e.versionCode,
                    category = e.category,
                    supportedPlatforms = e.supportedPlatforms.sorted(),
                    isCustom = e.isCustom,
                )
            }

        val cores = emuSnapshot.retroArchCores
            .sortedWith(compareBy({ it.coreName }, { it.fileName }))
            .map { c ->
                SyncRetroArchCoreDto(
                    coreName = c.coreName,
                    fileName = c.fileName,
                    path = c.path,
                    source = c.source,
                    supportedPlatforms = c.supportedPlatforms.sorted(),
                )
            }

        val hashSeed = CanonicalHashSeed(
            deviceId = deviceId,
            deviceName = deviceName,
            retroarchBasePath = emuSnapshot.retroArchBasePath,
            games = allGames,
            installedEmulators = emulators,
            retroarchCores = cores,
        )
        val canonicalBytes = canonicalJson
            .encodeToString(CanonicalHashSeed.serializer(), hashSeed)
            .toByteArray(Charsets.UTF_8)
        val snapshotHash = sha256Hex(canonicalBytes)

        return SyncSnapshotPayload(
            schemaVersion = 1,
            deviceId = deviceId,
            deviceName = deviceName,
            appVersion = appVersion,
            lanMcpUrl = lanMcpUrl,
            authRequired = settings.bearerToken.isNotBlank(),
            snapshotHash = snapshotHash,
            syncedAt = timeProviderMs(),
            retroarchBasePath = emuSnapshot.retroArchBasePath,
            games = allGames,
            installedEmulators = emulators,
            retroarchCores = cores,
        )
    }

    private fun parseSaveFiles(raw: String): List<SaveFileInfo> =
        runCatching { saveFilesJson.decodeFromString<List<SaveFileInfo>>(raw) }.getOrDefault(emptyList())

    companion object {
        fun sha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}

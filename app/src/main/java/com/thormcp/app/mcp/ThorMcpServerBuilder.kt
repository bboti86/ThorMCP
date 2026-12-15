package com.thormcp.app.mcp

import com.thormcp.app.BuildConfig
import com.thormcp.app.data.db.FtsQuerySanitizer
import com.thormcp.app.data.db.GameDao
import com.thormcp.app.data.db.GameEntity
import com.thormcp.app.data.prefs.AppSettings
import com.thormcp.app.data.prefs.SettingsProvider
import com.thormcp.app.emulators.EmulatorLookup
import com.thormcp.app.emulators.GameLauncher
import com.thormcp.app.external.IgdbClient
import com.thormcp.app.external.RommClient
import com.thormcp.app.indexer.PlatformCatalog
import com.thormcp.app.indexer.RomFilenameNormalizer
import com.thormcp.app.indexer.SaveFileInfo
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.server.ServerOptions
import io.modelcontextprotocol.kotlin.sdk.types.CallToolRequest
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import io.modelcontextprotocol.kotlin.sdk.types.ReadResourceResult
import io.modelcontextprotocol.kotlin.sdk.types.ServerCapabilities
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import io.modelcontextprotocol.kotlin.sdk.types.TextResourceContents
import io.modelcontextprotocol.kotlin.sdk.types.ToolAnnotations
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

class ThorMcpServerBuilder(
    private val gameDao: GameDao,
    private val settingsRepository: SettingsProvider,
    private val emulatorDetector: EmulatorLookup,
    private val gameLauncher: GameLauncher,
    private val igdbClient: IgdbClient,
    private val rommClient: RommClient,
    private val runtimeState: ServerRuntimeState,
) {
    private val prettyJson = Json {
        prettyPrint = true
        encodeDefaults = true
    }

    fun build(initialSettings: AppSettings): Server {
        val server = Server(
            serverInfo = Implementation(
                name = "ThorMCP",
                version = BuildConfig.VERSION_NAME,
            ),
            options = ServerOptions(
                capabilities = ServerCapabilities(
                    tools = ServerCapabilities.Tools(listChanged = true),
                    resources = ServerCapabilities.Resources(subscribe = false, listChanged = true),
                ),
            ),
            instructions = "ThorMCP exposes the local retro game library, installed emulators, " +
                "save activity, and optional IGDB/RomM external lookups running on an AYN Thor Android handheld.",
        )

        registerCoreTools(server)
        syncDynamicTools(server, initialSettings)
        registerResources(server)
        return server
    }

    fun syncDynamicTools(server: Server, settings: AppSettings) {
        server.removeTool(TOOL_CHECK_ROMM)
        if (settings.isRommConfigured) {
            registerCheckRommTool(server)
        }

        server.removeTool(TOOL_LAUNCH_GAME)
        if (settings.allowLaunchTool) {
            registerLaunchGameTool(server)
        }
    }

    private fun registerCoreTools(server: Server) {
        server.addTool(
            name = TOOL_SEARCH_LOCAL_LIBRARY,
            description = "Search owned retro games indexed on the AYN Thor handheld by title/synopsis/developer " +
                "keyword, platform (e.g. snes, gba, ps2, psp, nds, 3ds, atari2600, pcenginecd), genre, or save activity. " +
                "Includes per-game disk size (file_size_bytes, file_size_mb) and supports size/title/recency sorting.",
            inputSchema = ToolSchema(
                properties = buildJsonObject {
                    putJsonObject("query") {
                        put("type", "string")
                        put("description", "Optional full-text keyword query across title, description, genre, and developer.")
                    }
                    putJsonObject("platform") {
                        put("type", "string")
                        put(
                            "description",
                            "Optional platform filter such as snes, gba, ps2, ps3, psp, nds, 3ds, gc, wii, switch, xbox, xbox360, windows, ports, flash, arcade, atari2600, pcenginecd.",
                        )
                    }
                    putJsonObject("genre") {
                        put("type", "string")
                        put("description", "Optional genre substring filter (e.g. RPG, Platformer, Action).")
                    }
                    putJsonObject("has_save_data") {
                        put("type", "boolean")
                        put("description", "Optional filter for games with local save/state files (true) or unplayed (false).")
                    }
                    putJsonObject("sort_by") {
                        put("type", "string")
                        put(
                            "description",
                            "Optional sort order: 'default' (saved first, then title), 'size_desc' (largest disk usage first), 'size_asc' (smallest first), 'title', or 'last_played'.",
                        )
                    }
                    putJsonObject("limit") {
                        put("type", "integer")
                        put("description", "Maximum results to return (default 25, max 100).")
                    }
                },
            ),
            toolAnnotations = ToolAnnotations(
                title = "Search Local Library",
                readOnlyHint = true,
                destructiveHint = false,
                idempotentHint = true,
                openWorldHint = false,
            ),
        ) { request ->
            executeLoggedTool(TOOL_SEARCH_LOCAL_LIBRARY, request.arguments) { args ->
                val rawQuery = args.stringArg("query")?.takeIf { it.isNotBlank() }
                val platform = args.stringArg("platform")?.takeIf { it.isNotBlank() }
                    ?.let { PlatformCatalog.normalizePlatform(it) }
                val genre = args.stringArg("genre")?.takeIf { it.isNotBlank() }
                val hasSaveData = args.boolArg("has_save_data")
                val rawSortBy = args.stringArg("sort_by")?.trim()?.lowercase()
                val sortBy = if (rawSortBy in VALID_SORT_OPTIONS) rawSortBy!! else "default"
                val limit = (args.intArg("limit") ?: 25).coerceIn(1, 100)

                val ftsQuery = FtsQuerySanitizer.toPrefixMatchQuery(rawQuery)
                val matches = if (ftsQuery != null) {
                    val ftsRows = gameDao.searchFts(ftsQuery, platform, genre, hasSaveData, limit, sortBy)
                    if (ftsRows.isNotEmpty()) {
                        ftsRows
                    } else {
                        gameDao.searchFiltered(rawQuery, platform, genre, hasSaveData, limit, sortBy)
                    }
                } else {
                    gameDao.searchFiltered(rawQuery, platform, genre, hasSaveData, limit, sortBy)
                }

                val payload = buildJsonObject {
                    put("count", matches.size)
                    put("query", rawQuery)
                    put("platform", platform)
                    put("sort_by", sortBy)
                    putJsonArray("games") {
                        for (game in matches) {
                            add(gameSummaryJson(game))
                        }
                    }
                }
                prettyJson.encodeToString(JsonObject.serializer(), payload) to "Returned ${matches.size} local games"
            }
        }

        server.addTool(
            name = TOOL_GET_LOCAL_GAME_DETAILS,
            description = "Get full metadata, exact ROM file path, ROM & save disk usage (bytes/MB), local cover art/PDF manual paths, " +
                "save-file timestamps, and compatible installed emulators for a specific owned game.",
            inputSchema = ToolSchema(
                properties = buildJsonObject {
                    putJsonObject("game_id") {
                        put("type", "integer")
                        put("description", "Numeric database ID of the local game.")
                    }
                    putJsonObject("title") {
                        put("type", "string")
                        put("description", "Game title to look up when game_id is not provided.")
                    }
                },
            ),
            toolAnnotations = ToolAnnotations(
                title = "Get Local Game Details",
                readOnlyHint = true,
                destructiveHint = false,
                idempotentHint = true,
                openWorldHint = false,
            ),
        ) { request ->
            executeLoggedTool(TOOL_GET_LOCAL_GAME_DETAILS, request.arguments) { args ->
                val gameId = args.longArg("game_id")
                val title = args.stringArg("title")?.takeIf { it.isNotBlank() }
                if (gameId == null && title == null) {
                    throw IllegalArgumentException("Provide either 'game_id' or 'title'.")
                }

                val game = when {
                    gameId != null -> gameDao.getById(gameId)
                    else -> {
                        val norm = RomFilenameNormalizer.normalizeForMatching(title!!)
                        gameDao.findByExactTitleOrNormalized(title, norm)
                            ?: gameDao.findByTitleLike(title)
                    }
                } ?: throw IllegalStateException("No matching local game found.")

                val compatibleEmulators = emulatorDetector.findCompatibleEmulators(game.platform)
                val saveFiles = parseSaveFiles(game.saveFilesJson)
                val saveFilesTotalBytes = saveFiles.sumOf { it.sizeBytes }
                val totalDiskBytes = game.fileSizeBytes + saveFilesTotalBytes

                val payload = buildJsonObject {
                    put("game_id", game.id)
                    put("title", game.title)
                    put("platform", game.platform)
                    put("rom_path", game.romPath)
                    put("file_size_bytes", game.fileSizeBytes)
                    put("file_size_mb", roundMb(game.fileSizeBytes))
                    put("save_files_total_bytes", saveFilesTotalBytes)
                    put("total_disk_bytes", totalDiskBytes)
                    put("total_disk_mb", roundMb(totalDiskBytes))
                    put("file_modified_at", game.fileModifiedAt)
                    put("description", game.description)
                    put("genre", game.genre)
                    put("release_date", game.releaseDate)
                    put("developer", game.developer)
                    put("publisher", game.publisher)
                    put("players", game.players)
                    put("rating", game.rating)
                    put("cover_art_path", game.coverArtPath)
                    put("manual_pdf_path", game.manualPdfPath)
                    put("has_manual_pdf", !game.manualPdfPath.isNullOrBlank())
                    put("has_save_data", game.hasSaveData)
                    put("last_played_timestamp", game.lastPlayedTimestamp)
                    put("metadata_source", game.metadataSource)
                    putJsonArray("save_files") {
                        for (sf in saveFiles) {
                            add(
                                buildJsonObject {
                                    put("path", sf.path)
                                    put("type", sf.type)
                                    put("modified_at", sf.modifiedAt)
                                    put("size_bytes", sf.sizeBytes)
                                },
                            )
                        }
                    }
                    putJsonArray("compatible_emulators") {
                        for (emu in compatibleEmulators) {
                            add(
                                buildJsonObject {
                                    put("package_name", emu.packageName)
                                    put("display_name", emu.displayName)
                                    put("version_name", emu.versionName)
                                    put("category", emu.category)
                                },
                            )
                        }
                    }
                }
                prettyJson.encodeToString(JsonObject.serializer(), payload) to "Found '${game.title}' (${game.platform})"
            }
        }

        server.addTool(
            name = TOOL_LIST_INSTALLED_EMULATORS,
            description = "List installed standalone emulators and frontends on the device plus " +
                "detected RetroArch cores in shared storage, optionally filtered by platform.",
            inputSchema = ToolSchema(
                properties = buildJsonObject {
                    putJsonObject("platform") {
                        put("type", "string")
                        put("description", "Optional platform filter (e.g. ps2, 3ds, psp, snes, gc, switch).")
                    }
                },
            ),
            toolAnnotations = ToolAnnotations(
                title = "List Installed Emulators",
                readOnlyHint = true,
                destructiveHint = false,
                idempotentHint = true,
                openWorldHint = false,
            ),
        ) { request ->
            executeLoggedTool(TOOL_LIST_INSTALLED_EMULATORS, request.arguments) { args ->
                val platform = args.stringArg("platform")?.takeIf { it.isNotBlank() }
                val snapshot = emulatorDetector.getSnapshot(platformFilter = platform)
                val payload = buildJsonObject {
                    put("platform_filter", platform?.let { PlatformCatalog.normalizePlatform(it) })
                    put("retroarch_base_path", snapshot.retroArchBasePath)
                    put("installed_count", snapshot.installedEmulators.size)
                    putJsonArray("installed_emulators") {
                        for (emu in snapshot.installedEmulators) {
                            add(
                                buildJsonObject {
                                    put("package_name", emu.packageName)
                                    put("display_name", emu.displayName)
                                    put("version_name", emu.versionName)
                                    put("version_code", emu.versionCode)
                                    put("category", emu.category)
                                    put("is_custom", emu.isCustom)
                                    putJsonArray("supported_platforms") {
                                        emu.supportedPlatforms.forEach { add(JsonPrimitive(it)) }
                                    }
                                },
                            )
                        }
                    }
                    put("retroarch_cores_count", snapshot.retroArchCores.size)
                    putJsonArray("retroarch_cores") {
                        for (core in snapshot.retroArchCores) {
                            add(
                                buildJsonObject {
                                    put("core_name", core.coreName)
                                    put("file_name", core.fileName)
                                    put("path", core.path)
                                    put("source", core.source)
                                    putJsonArray("supported_platforms") {
                                        core.supportedPlatforms.forEach { add(JsonPrimitive(it)) }
                                    }
                                },
                            )
                        }
                    }
                }
                prettyJson.encodeToString(JsonObject.serializer(), payload) to
                    "${snapshot.installedEmulators.size} emulators, ${snapshot.retroArchCores.size} cores"
            }
        }

        server.addTool(
            name = TOOL_SEARCH_EXTERNAL_GAMEDB,
            description = "Search the IGDB v4 game database for games or recommendations, automatically " +
                "cross-checking ownership against the local device library and (if configured) your RomM server.",
            inputSchema = ToolSchema(
                properties = buildJsonObject {
                    putJsonObject("query") {
                        put("type", "string")
                        put("description", "Game search query (can be empty when using similar_to).")
                    }
                    putJsonObject("platform") {
                        put("type", "string")
                        put("description", "Optional platform filter (e.g. snes, gba, ps2, psp, 3ds, gc).")
                    }
                    putJsonObject("genre") {
                        put("type", "string")
                        put("description", "Optional genre filter (e.g. Role-playing, Platform, Adventure).")
                    }
                    putJsonObject("similar_to") {
                        put("type", "string")
                        put("description", "Optional reference game title to find IGDB similar games.")
                    }
                    putJsonObject("exclude_owned") {
                        put("type", "boolean")
                        put("description", "Exclude games already owned locally on the AYN Thor (default true).")
                    }
                },
                required = listOf("query"),
            ),
            toolAnnotations = ToolAnnotations(
                title = "Search External Game DB (IGDB)",
                readOnlyHint = true,
                destructiveHint = false,
                idempotentHint = false,
                openWorldHint = true,
            ),
        ) { request ->
            executeLoggedTool(TOOL_SEARCH_EXTERNAL_GAMEDB, request.arguments) { args ->
                val settings = settingsRepository.getCurrentSettings()
                if (!settings.isIgdbConfigured) {
                    throw IllegalStateException("IGDB Client ID and Client Secret are not configured in ThorMCP Settings.")
                }

                val query = args.stringArg("query").orEmpty()
                val platform = args.stringArg("platform")?.takeIf { it.isNotBlank() }
                val genre = args.stringArg("genre")?.takeIf { it.isNotBlank() }
                val similarTo = args.stringArg("similar_to")?.takeIf { it.isNotBlank() }
                val excludeOwned = args.boolArg("exclude_owned") ?: true

                val igdbResults = igdbClient.searchGames(
                    clientId = settings.igdbClientId,
                    clientSecret = settings.igdbClientSecret,
                    query = query,
                    platform = platform,
                    genre = genre,
                    similarTo = similarTo,
                    limit = 25,
                )

                val ownedIndex = OwnershipMatcher.OwnedLibraryIndex(gameDao.getAllOwnedTitles())

                val rommResults = if (settings.isRommConfigured) {
                    val rommQuery = query.ifBlank { similarTo.orEmpty() }
                    runCatching {
                        rommClient.searchRoms(settings, rommQuery, platform, limit = 50)
                    }.getOrDefault(emptyList())
                } else {
                    emptyList()
                }

                var excludedCount = 0
                val annotated = mutableListOf<JsonObject>()
                for (game in igdbResults) {
                    val localMatches = OwnershipMatcher.matchLocalForIgdb(game, ownedIndex)
                    val rommMatches = OwnershipMatcher.matchRommForIgdb(game, rommResults)

                    val ownershipStatus = when {
                        localMatches.isNotEmpty() -> "OWNED_ON_DEVICE"
                        rommMatches.isNotEmpty() -> "AVAILABLE_ON_ROMM"
                        else -> "NOT_OWNED"
                    }

                    if (excludeOwned && ownershipStatus == "OWNED_ON_DEVICE") {
                        excludedCount++
                        continue
                    }

                    annotated += buildJsonObject {
                        put("igdb_id", game.igdbId)
                        put("title", game.title)
                        put("ownership_status", ownershipStatus)
                        putJsonArray("owned_platforms") {
                            localMatches.map { it.platform }.distinct().forEach { add(JsonPrimitive(it)) }
                        }
                        if (rommMatches.isNotEmpty()) {
                            putJsonArray("romm_platforms") {
                                rommMatches.mapNotNull { it.platformSlug ?: it.platformName }
                                    .distinct()
                                    .forEach { add(JsonPrimitive(it)) }
                            }
                        }
                        put("release_date", game.releaseDate)
                        put("rating", game.rating)
                        putJsonArray("genres") { game.genres.forEach { add(JsonPrimitive(it)) } }
                        putJsonArray("platforms") { game.platforms.forEach { add(JsonPrimitive(it)) } }
                        putJsonArray("developers") { game.developers.forEach { add(JsonPrimitive(it)) } }
                        putJsonArray("publishers") { game.publishers.forEach { add(JsonPrimitive(it)) } }
                        put("summary", game.summary)
                        put("cover_url", game.coverUrl)
                        put("igdb_url", game.igdbUrl)
                    }
                }

                val payload = buildJsonObject {
                    put("query", query)
                    put("similar_to", similarTo)
                    put("exclude_owned", excludeOwned)
                    put("total_igdb_hits", igdbResults.size)
                    put("excluded_owned_count", excludedCount)
                    put("returned_count", annotated.size)
                    putJsonArray("results") { annotated.forEach { add(it) } }
                }
                prettyJson.encodeToString(JsonObject.serializer(), payload) to
                    "IGDB ${igdbResults.size} hits -> ${annotated.size} returned ($excludedCount owned filtered)"
            }
        }
    }

    private fun registerCheckRommTool(server: Server) {
        server.addTool(
            name = TOOL_CHECK_ROMM,
            description = "Query the configured self-hosted RomM server (/api/roms) to check if a game is " +
                "available on your home library server, cross-referenced with whether it's already on your handheld.",
            inputSchema = ToolSchema(
                properties = buildJsonObject {
                    putJsonObject("query") {
                        put("type", "string")
                        put("description", "Game title or filename query to search on RomM.")
                    }
                    putJsonObject("platform") {
                        put("type", "string")
                        put("description", "Optional platform filter (e.g. ps2, snes, gba, psp).")
                    }
                },
                required = listOf("query"),
            ),
            toolAnnotations = ToolAnnotations(
                title = "Check RomM Server",
                readOnlyHint = true,
                destructiveHint = false,
                idempotentHint = true,
                openWorldHint = true,
            ),
        ) { request ->
            executeLoggedTool(TOOL_CHECK_ROMM, request.arguments) { args ->
                val settings = settingsRepository.getCurrentSettings()
                if (!settings.isRommConfigured) {
                    throw IllegalStateException("RomM integration is not configured in Settings.")
                }
                val query = args.stringArg("query").orEmpty()
                val platform = args.stringArg("platform")?.takeIf { it.isNotBlank() }
                val roms = rommClient.searchRoms(settings, query, platform, limit = 30)
                val ownedIndex = OwnershipMatcher.OwnedLibraryIndex(gameDao.getAllOwnedTitles())

                val payload = buildJsonObject {
                    put("romm_url", settings.rommBaseUrl)
                    put("count", roms.size)
                    putJsonArray("roms") {
                        for (rom in roms) {
                            val localMatches = OwnershipMatcher.matchLocalForRomm(rom, ownedIndex)
                            add(
                                buildJsonObject {
                                    put("romm_id", rom.rommId)
                                    put("title", rom.title)
                                    put("file_name", rom.fileName)
                                    put("platform_slug", rom.platformSlug)
                                    put("platform_name", rom.platformName)
                                    put("size_bytes", rom.sizeBytes)
                                    put("owned_on_device", localMatches.isNotEmpty())
                                    put("summary", rom.summary)
                                },
                            )
                        }
                    }
                }
                prettyJson.encodeToString(JsonObject.serializer(), payload) to "Found ${roms.size} ROMs on RomM"
            }
        }
    }

    private fun registerLaunchGameTool(server: Server) {
        server.addTool(
            name = TOOL_LAUNCH_GAME,
            description = "Launch an indexed local game directly on the AYN Thor handheld using a compatible " +
                "installed emulator (or explicit emulator_package override).",
            inputSchema = ToolSchema(
                properties = buildJsonObject {
                    putJsonObject("game_id") {
                        put("type", "integer")
                        put("description", "Numeric database ID of the game to launch (from search_local_library).")
                    }
                    putJsonObject("emulator_package") {
                        put("type", "string")
                        put("description", "Optional Android package name override (e.g. com.retroarch.aarch64, org.ppsspp.ppsspp).")
                    }
                },
                required = listOf("game_id"),
            ),
            toolAnnotations = ToolAnnotations(
                title = "Launch Game On Device",
                readOnlyHint = false,
                destructiveHint = false,
                idempotentHint = false,
                openWorldHint = false,
            ),
        ) { request ->
            executeLoggedTool(TOOL_LAUNCH_GAME, request.arguments) { args ->
                val settings = settingsRepository.getCurrentSettings()
                if (!settings.allowLaunchTool) {
                    throw IllegalStateException("launch_game_on_device is disabled in ThorMCP Settings.")
                }
                val gameId = args.longArg("game_id")
                    ?: throw IllegalArgumentException("'game_id' integer parameter is required.")
                val emulatorPkg = args.stringArg("emulator_package")?.takeIf { it.isNotBlank() }
                val game = gameDao.getById(gameId)
                    ?: throw IllegalStateException("Game ID $gameId not found in local library.")

                val result = gameLauncher.launchGame(game, emulatorPkg)
                val payload = buildJsonObject {
                    put("launched", result.launched)
                    put("game_id", game.id)
                    put("game_title", result.gameTitle)
                    put("rom_path", result.romPath)
                    put("emulator_package", result.emulatorPackage)
                    put("emulator_name", result.emulatorName)
                    put("launch_method", result.launchMethod)
                    put("message", result.message)
                }
                if (!result.launched && result.launchMethod != "notification_prompt") {
                    throw IllegalStateException(result.message)
                }
                prettyJson.encodeToString(JsonObject.serializer(), payload) to result.message
            }
        }
    }

    private fun registerResources(server: Server) {
        server.addResource(
            uri = RESOURCE_LIBRARY_STATS,
            name = "Library Statistics",
            description = "Summary JSON of indexed retro games per platform, played vs. backlog counts, and ROM storage usage.",
            mimeType = "application/json",
        ) { request ->
            val start = System.currentTimeMillis()
            val stats = gameDao.getPlatformStats()
            val totalGames = gameDao.getTotalCount()
            val playedCount = gameDao.getTotalPlayedCount()
            val totalBytes = gameDao.getTotalStorageBytes()
            val indexStatus = runtimeState.indexStatus.value

            val payload = buildJsonObject {
                put("total_games", totalGames)
                put("played_count", playedCount)
                put("backlog_count", (totalGames - playedCount).coerceAtLeast(0))
                put("platforms_count", stats.size)
                put("total_storage_bytes", totalBytes)
                put("total_storage_mb", roundMb(totalBytes))
                put("last_indexed_at", indexStatus.lastIndexedAt)
                putJsonArray("platforms") {
                    for (row in stats) {
                        add(
                            buildJsonObject {
                                put("platform", row.platform)
                                put("game_count", row.gameCount)
                                put("played_count", row.playedCount)
                                put("backlog_count", (row.gameCount - row.playedCount).coerceAtLeast(0))
                                put("storage_bytes", row.totalBytes)
                                put("storage_mb", roundMb(row.totalBytes))
                            },
                        )
                    }
                }
            }
            val text = prettyJson.encodeToString(JsonObject.serializer(), payload)
            runtimeState.recordToolCall(
                name = "resource:$RESOURCE_LIBRARY_STATS",
                argumentsSummary = "read",
                durationMs = System.currentTimeMillis() - start,
                success = true,
                resultSummary = "$totalGames games across ${stats.size} platforms",
            )
            ReadResourceResult(
                contents = listOf(
                    TextResourceContents(
                        text = text,
                        uri = request.uri,
                        mimeType = "application/json",
                    ),
                ),
            )
        }

        server.addResource(
            uri = RESOURCE_INSTALLED_EMULATORS,
            name = "Installed Emulators Snapshot",
            description = "Snapshot JSON of all detected standalone emulators, mapped platforms, and RetroArch cores.",
            mimeType = "application/json",
        ) { request ->
            val start = System.currentTimeMillis()
            val snapshot = emulatorDetector.getSnapshot()
            val payload = buildJsonObject {
                put("scanned_at", snapshot.scannedAt)
                put("retroarch_base_path", snapshot.retroArchBasePath)
                putJsonArray("installed_emulators") {
                    for (emu in snapshot.installedEmulators) {
                        add(
                            buildJsonObject {
                                put("package_name", emu.packageName)
                                put("display_name", emu.displayName)
                                put("version_name", emu.versionName)
                                put("version_code", emu.versionCode)
                                put("category", emu.category)
                                put("is_custom", emu.isCustom)
                                putJsonArray("supported_platforms") {
                                    emu.supportedPlatforms.forEach { add(JsonPrimitive(it)) }
                                }
                            },
                        )
                    }
                }
                putJsonArray("retroarch_cores") {
                    for (core in snapshot.retroArchCores) {
                        add(
                            buildJsonObject {
                                put("core_name", core.coreName)
                                put("file_name", core.fileName)
                                put("path", core.path)
                                put("source", core.source)
                                putJsonArray("supported_platforms") {
                                    core.supportedPlatforms.forEach { add(JsonPrimitive(it)) }
                                }
                            },
                        )
                    }
                }
            }
            val text = prettyJson.encodeToString(JsonObject.serializer(), payload)
            runtimeState.recordToolCall(
                name = "resource:$RESOURCE_INSTALLED_EMULATORS",
                argumentsSummary = "read",
                durationMs = System.currentTimeMillis() - start,
                success = true,
                resultSummary = "${snapshot.installedEmulators.size} emulators, ${snapshot.retroArchCores.size} cores",
            )
            ReadResourceResult(
                contents = listOf(
                    TextResourceContents(
                        text = text,
                        uri = request.uri,
                        mimeType = "application/json",
                    ),
                ),
            )
        }
    }

    private suspend fun executeLoggedTool(
        toolName: String,
        args: JsonObject?,
        block: suspend (JsonObject?) -> Pair<String, String>,
    ): CallToolResult {
        val start = System.currentTimeMillis()
        val argsSummary = args?.toString() ?: "{}"
        return try {
            val (jsonOutput, logNote) = block(args)
            runtimeState.recordToolCall(
                name = toolName,
                argumentsSummary = argsSummary,
                durationMs = System.currentTimeMillis() - start,
                success = true,
                resultSummary = logNote,
            )
            CallToolResult(
                content = listOf(TextContent(text = jsonOutput)),
                isError = false,
            )
        } catch (t: Throwable) {
            val msg = t.message ?: t::class.simpleName ?: "Tool execution failed"
            runtimeState.recordToolCall(
                name = toolName,
                argumentsSummary = argsSummary,
                durationMs = System.currentTimeMillis() - start,
                success = false,
                resultSummary = msg,
            )
            CallToolResult(
                content = listOf(TextContent(text = """{"error": ${JsonPrimitive(msg)}}""")),
                isError = true,
            )
        }
    }

    private fun gameSummaryJson(game: GameEntity): JsonObject = buildJsonObject {
        put("game_id", game.id)
        put("title", game.title)
        put("platform", game.platform)
        put("rom_path", game.romPath)
        put("file_size_bytes", game.fileSizeBytes)
        put("file_size_mb", roundMb(game.fileSizeBytes))
        put("genre", game.genre)
        put("release_date", game.releaseDate)
        put("developer", game.developer)
        put("publisher", game.publisher)
        put("rating", game.rating)
        put("has_save_data", game.hasSaveData)
        put("last_played_timestamp", game.lastPlayedTimestamp)
        put("has_manual_pdf", !game.manualPdfPath.isNullOrBlank())
        put("has_cover_art", !game.coverArtPath.isNullOrBlank())
        put("metadata_source", game.metadataSource)
        put("synopsis", game.description?.take(400))
    }

    private fun roundMb(bytes: Long): Double =
        Math.round((bytes / (1024.0 * 1024.0)) * 100.0) / 100.0

    private fun parseSaveFiles(rawJson: String): List<SaveFileInfo> =
        runCatching { Json.decodeFromString<List<SaveFileInfo>>(rawJson) }.getOrDefault(emptyList())

    private fun JsonObject?.stringArg(key: String): String? {
        val el: JsonElement = this?.get(key) ?: return null
        return (el as? JsonPrimitive)?.content
    }

    private fun JsonObject?.intArg(key: String): Int? =
        this?.get(key)?.jsonPrimitive?.intOrNull

    private fun JsonObject?.longArg(key: String): Long? =
        this?.get(key)?.jsonPrimitive?.longOrNull

    private fun JsonObject?.boolArg(key: String): Boolean? =
        this?.get(key)?.jsonPrimitive?.booleanOrNull

    companion object {
        const val TOOL_SEARCH_LOCAL_LIBRARY = "search_local_library"
        const val TOOL_GET_LOCAL_GAME_DETAILS = "get_local_game_details"
        const val TOOL_LIST_INSTALLED_EMULATORS = "list_installed_emulators"
        const val TOOL_SEARCH_EXTERNAL_GAMEDB = "search_external_gamedb"
        const val TOOL_CHECK_ROMM = "check_romm_server"
        const val TOOL_LAUNCH_GAME = "launch_game_on_device"

        const val RESOURCE_LIBRARY_STATS = "thor://library/stats"
        const val RESOURCE_INSTALLED_EMULATORS = "thor://emulators/installed"

        private val VALID_SORT_OPTIONS = setOf("default", "size_desc", "size_asc", "title", "last_played")
    }
}

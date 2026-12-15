package com.thormcp.app.mcp

import com.thormcp.app.data.db.ExistingRomInfo
import com.thormcp.app.data.db.GameDao
import com.thormcp.app.data.db.GameEntity
import com.thormcp.app.data.db.OwnedTitleInfo
import com.thormcp.app.data.db.PlatformStatRow
import com.thormcp.app.data.prefs.AppSettings
import com.thormcp.app.data.prefs.SettingsProvider
import com.thormcp.app.emulators.DetectedRetroArchCore
import com.thormcp.app.emulators.EmulatorLookup
import com.thormcp.app.emulators.EmulatorSnapshot
import com.thormcp.app.emulators.GameLauncher
import com.thormcp.app.emulators.InstalledEmulator
import com.thormcp.app.emulators.LaunchPlatformBridge
import com.thormcp.app.emulators.RetroArchLaunchSpec
import com.thormcp.app.external.IgdbClient
import com.thormcp.app.external.IgdbGameResult
import com.thormcp.app.external.RommClient
import com.thormcp.app.external.RommSearchResult
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class OwnershipMatcherAndServerToolsTest {

    private lateinit var tempRoot: File

    @Before
    fun setUp() {
        tempRoot = Files.createTempDirectory("thormcp_mcp_tools_test").toFile()
    }

    @After
    fun tearDown() {
        tempRoot.deleteRecursively()
    }

    private class FakeSettingsProvider(private val settings: AppSettings) : SettingsProvider {
        override suspend fun getCurrentSettings(): AppSettings = settings
    }

    private class FakeEmulatorLookup : EmulatorLookup {
        private val retroArch = InstalledEmulator(
            packageName = "com.retroarch.aarch64",
            displayName = "RetroArch (AArch64)",
            versionName = "1.19.1",
            versionCode = 100L,
            category = "retroarch",
            supportedPlatforms = listOf("snes", "gba"),
        )

        override suspend fun getSnapshot(platformFilter: String?): EmulatorSnapshot = EmulatorSnapshot(
            installedEmulators = listOf(retroArch),
            retroArchCores = emptyList(),
            retroArchBasePath = "/storage/emulated/0/RetroArch",
            scannedAt = 1L,
        )

        override suspend fun findCompatibleEmulators(platform: String): List<InstalledEmulator> =
            if (platform in retroArch.supportedPlatforms) listOf(retroArch) else emptyList()

        override suspend fun findBestRetroArchCore(platform: String): DetectedRetroArchCore? = null
    }

    private class StubGameDao(private val games: List<GameEntity>) : GameDao {
        override suspend fun searchFts(
            ftsQuery: String,
            platform: String?,
            genre: String?,
            hasSaveData: Boolean?,
            limit: Int,
            sortBy: String,
        ): List<GameEntity> = searchFiltered(null, platform, genre, hasSaveData, limit, sortBy)

        override suspend fun searchFiltered(
            likeQuery: String?,
            platform: String?,
            genre: String?,
            hasSaveData: Boolean?,
            limit: Int,
            sortBy: String,
        ): List<GameEntity> {
            val filtered = games.filter { g ->
                (platform == null || g.platform.equals(platform, ignoreCase = true)) &&
                    (genre == null || (g.genre ?: "").contains(genre, ignoreCase = true)) &&
                    (hasSaveData == null || g.hasSaveData == hasSaveData) &&
                    (likeQuery == null || g.title.contains(likeQuery, ignoreCase = true))
            }
            val sorted = when (sortBy) {
                "size_desc" -> filtered.sortedByDescending { it.fileSizeBytes }
                "size_asc" -> filtered.sortedBy { it.fileSizeBytes }
                "title" -> filtered.sortedBy { it.title.lowercase() }
                "last_played" -> filtered.sortedByDescending { it.lastPlayedTimestamp ?: 0L }
                else -> filtered.sortedBy { it.title.lowercase() }
            }
            return sorted.take(limit)
        }

        override suspend fun getById(id: Long): GameEntity? = games.firstOrNull { it.id == id }
        override suspend fun findByExactTitleOrNormalized(title: String, normalizedTitle: String): GameEntity? =
            games.firstOrNull { it.title.equals(title, ignoreCase = true) || it.normalizedTitle == normalizedTitle }

        override suspend fun findByTitleLike(title: String): GameEntity? =
            games.firstOrNull { it.title.contains(title, ignoreCase = true) }

        override suspend fun getAllExistingRomInfo(): List<ExistingRomInfo> = emptyList()
        override suspend fun getAllOwnedTitles(): List<OwnedTitleInfo> =
            games.map { OwnedTitleInfo(it.normalizedTitle, it.platform) }

        override suspend fun getAllGames(): List<GameEntity> = games

        override suspend fun getPlatformStats(): List<PlatformStatRow> =
            games.groupBy { it.platform }.map { (plat, rows) ->
                PlatformStatRow(
                    platform = plat,
                    gameCount = rows.size,
                    playedCount = rows.count { it.hasSaveData },
                    totalBytes = rows.sumOf { it.fileSizeBytes },
                )
            }

        override fun observePlatformStats(): Flow<List<PlatformStatRow>> = MutableStateFlow(emptyList())
        override suspend fun getTotalCount(): Int = games.size
        override fun observeTotalCount(): Flow<Int> = MutableStateFlow(games.size)
        override suspend fun getTotalPlayedCount(): Int = games.count { it.hasSaveData }
        override fun observePlayedCount(): Flow<Int> = MutableStateFlow(0)
        override suspend fun getTotalStorageBytes(): Long = games.sumOf { it.fileSizeBytes }
        override fun observeTotalStorageBytes(): Flow<Long> = MutableStateFlow(0L)
        override fun observeRecentOrAll(limit: Int): Flow<List<GameEntity>> = MutableStateFlow(games)
        override suspend fun upsertAll(games: List<GameEntity>) = Unit
        override suspend fun deleteByRomPaths(romPaths: List<String>) = Unit
        override suspend fun clearAll() = Unit
    }

    private fun parseToolJson(rawBody: String): JsonObject {
        val trimmed = rawBody.trim()
        val envelope = if (trimmed.startsWith("{")) {
            Json.parseToJsonElement(trimmed).jsonObject
        } else {
            val sseData = trimmed.lineSequence()
                .filter { it.startsWith("data:") }
                .map { it.removePrefix("data:").trim() }
                .first { it.startsWith("{") }
            Json.parseToJsonElement(sseData).jsonObject
        }
        val textContent = envelope["result"]!!.jsonObject["content"]!!
            .jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content
        return Json.parseToJsonElement(textContent).jsonObject
    }

    private fun parseResourceJson(rawBody: String): JsonObject {
        val trimmed = rawBody.trim()
        val envelope = if (trimmed.startsWith("{")) {
            Json.parseToJsonElement(trimmed).jsonObject
        } else {
            val sseData = trimmed.lineSequence()
                .filter { it.startsWith("data:") }
                .map { it.removePrefix("data:").trim() }
                .first { it.startsWith("{") }
            Json.parseToJsonElement(sseData).jsonObject
        }
        val text = envelope["result"]!!.jsonObject["contents"]!!
            .jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content
        return Json.parseToJsonElement(text).jsonObject
    }

    @Test
    fun `OwnershipMatcher prevents cross-platform Super Mario World false positives and matches reordered Advance 2 title`() {
        val owned = OwnershipMatcher.OwnedLibraryIndex(
            listOf(
                OwnedTitleInfo(normalizedTitle = "super mario world", platform = "snes"),
                OwnedTitleInfo(normalizedTitle = "super mario advance 2 super mario world", platform = "gba"),
            ),
        )

        val smwSnes = IgdbGameResult(
            igdbId = 1070L,
            title = "Super Mario World",
            summary = null,
            releaseDate = "1990-11-21",
            rating = 90.0,
            genres = listOf("Platform"),
            platforms = listOf("SNES"),
            platformIds = listOf(19),
            developers = emptyList(),
            publishers = emptyList(),
            coverUrl = null,
            igdbUrl = null,
        )
        assertEquals(listOf("snes"), OwnershipMatcher.matchLocalForIgdb(smwSnes, owned).map { it.platform })

        // Nelsonic LCD, Famicom bootleg, Genesis hack, and GBA variant must NOT false-positive on SNES ROM
        val smwNelsonic = smwSnes.copy(
            igdbId = 178104L,
            platforms = listOf("Handheld Electronic LCD"),
            platformIds = listOf(307),
        )
        assertTrue(OwnershipMatcher.matchLocalForIgdb(smwNelsonic, owned).isEmpty())

        val smwFamicom = smwSnes.copy(igdbId = 150031L, platforms = listOf("NES"), platformIds = listOf(18))
        assertTrue(OwnershipMatcher.matchLocalForIgdb(smwFamicom, owned).isEmpty())

        val smwGenesis = smwSnes.copy(igdbId = 387455L, platforms = listOf("SMD"), platformIds = listOf(29))
        assertTrue(OwnershipMatcher.matchLocalForIgdb(smwGenesis, owned).isEmpty())

        // Token-set subtitle permutation matches GBA Advance 2 cleanly
        val sma2 = smwSnes.copy(
            igdbId = 16617L,
            title = "Super Mario World: Super Mario Advance 2",
            platforms = listOf("GBA"),
            platformIds = listOf(24),
        )
        assertEquals(listOf("gba"), OwnershipMatcher.matchLocalForIgdb(sma2, owned).map { it.platform })

        // RomM platform awareness
        val rommGbaSmw = RommSearchResult(
            rommId = 10L,
            title = "Super Mario World",
            fileName = "smw.gba",
            platformSlug = "gba",
            platformName = "Game Boy Advance",
            summary = null,
            sizeBytes = 4_000_000L,
            regions = emptyList(),
        )
        assertTrue(OwnershipMatcher.matchLocalForRomm(rommGbaSmw, owned).isEmpty())
    }

    @Test
    fun `MCP tools expose disk usage sorting, game details disk totals, platform-aware IGDB and RomM status, and notification_prompt`() = testApplication {
        val romSmall = File(tempRoot, "snes/Super Mario World.sfc").apply {
            parentFile!!.mkdirs()
            writeBytes(ByteArray(524_288))
        }
        val games = listOf(
            GameEntity(
                id = 1L,
                title = "Super Mario World",
                normalizedTitle = "super mario world",
                platform = "snes",
                romPath = romSmall.absolutePath,
                fileSizeBytes = 524_288L,
                hasSaveData = true,
                saveFilesJson = """[{"path":"/saves/smw.srm","type":"save","modifiedAt":1000,"sizeBytes":32768}]""",
                metadataSource = "gamelist.xml",
            ),
            GameEntity(
                id = 2L,
                title = "Super Mario Advance 2 - Super Mario World",
                normalizedTitle = "super mario advance 2 super mario world",
                platform = "gba",
                romPath = "/ROMs/gba/SMA2.gba",
                fileSizeBytes = 4_194_304L,
                hasSaveData = false,
                metadataSource = "filename",
            ),
        )

        val mockEngine = MockEngine { request ->
            val url = request.url.toString()
            val jsonHeaders = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
            when {
                url.contains("id.twitch.tv/oauth2/token") -> respond(
                    content = """{"access_token":"tok123","expires_in":3600}""",
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )
                url.contains("api.igdb.com/v4/games") -> respond(
                    content = """
                        [
                          {"id":1070,"name":"Super Mario World","platforms":[{"id":19,"name":"SNES","abbreviation":"SNES"}]},
                          {"id":178104,"name":"Super Mario World","platforms":[{"id":307,"name":"Handheld Electronic LCD"}]},
                          {"id":16617,"name":"Super Mario World: Super Mario Advance 2","platforms":[{"id":24,"name":"GBA","abbreviation":"GBA"}]}
                        ]
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )
                url.contains("/api/platforms") -> respond(
                    content = """[{"id":1,"slug":"snes","name":"Super Nintendo"},{"id":2,"slug":"gba","name":"Game Boy Advance"}]""",
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )
                url.contains("/api/roms") -> respond(
                    content = """{"items":[{"id":99,"name":"Super Mario World","fs_name":"smw.nes","platform_slug":"nes","platform_display_name":"NES","fs_size_bytes":262144}]}""",
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )
                else -> respond(content = "{}", status = HttpStatusCode.NotFound, headers = jsonHeaders)
            }
        }
        val mockHttp = HttpClient(mockEngine) {
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true; isLenient = true })
            }
        }

        val settings = AppSettings(
            igdbClientId = "cid",
            igdbClientSecret = "csec",
            rommBaseUrl = "http://romm.local:8080",
            rommApiToken = "rommtok",
            allowLaunchTool = true,
        )
        val settingsProvider = FakeSettingsProvider(settings)
        val balBlockedBridge = object : LaunchPlatformBridge {
            override fun canStartActivityDirectly(): Boolean = false
            override fun canResolveRetroArch(packageName: String): Boolean = true
            override fun startRetroArch(packageName: String, spec: RetroArchLaunchSpec): Boolean = false
            override fun postRetroArchNotification(game: GameEntity, emulatorName: String, packageName: String, spec: RetroArchLaunchSpec): Boolean = true
            override fun canResolveView(packageName: String, romFile: File): Boolean = false
            override fun startView(packageName: String, romFile: File): Boolean = false
            override fun postViewNotification(game: GameEntity, emulatorName: String, packageName: String, romFile: File): Boolean = false
            override fun canResolveMain(packageName: String): Boolean = false
            override fun startMain(packageName: String, romPath: String): Boolean = false
            override fun postMainNotification(game: GameEntity, emulatorName: String, packageName: String, romPath: String): Boolean = false
        }

        val fakeDao = StubGameDao(games)
        val emulatorLookup = FakeEmulatorLookup()
        val builder = ThorMcpServerBuilder(
            gameDao = fakeDao,
            settingsRepository = settingsProvider,
            emulatorDetector = emulatorLookup,
            gameLauncher = GameLauncher(emulatorLookup, settingsProvider, balBlockedBridge),
            igdbClient = IgdbClient(mockHttp),
            rommClient = RommClient(mockHttp),
            runtimeState = ServerRuntimeState(),
        )

        application {
            configureThorMcpModule(
                mcpServer = builder.build(settings),
                bindToLan = true,
                bearerTokenProvider = { "" },
                gameDao = fakeDao,
            )
        }

        val initResp = client.post("/mcp") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Accept, "application/json, text/event-stream")
            setBody("""{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-11-25","capabilities":{},"clientInfo":{"name":"test","version":"1.0"}}}""")
        }
        val sid = initResp.headers["Mcp-Session-Id"]!!

        // 1. search_local_library with sort_by=size_desc exposes disk size & metadata_source
        val searchResp = client.post("/mcp") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Accept, "application/json, text/event-stream")
            header("Mcp-Session-Id", sid)
            setBody("""{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"search_local_library","arguments":{"sort_by":"size_desc"}}}""")
        }
        val searchJson = parseToolJson(searchResp.bodyAsText())
        val firstGame = searchJson["games"]!!.jsonArray[0].jsonObject
        assertEquals("Super Mario Advance 2 - Super Mario World", firstGame["title"]!!.jsonPrimitive.content)
        assertEquals(4_194_304L, firstGame["file_size_bytes"]!!.jsonPrimitive.long)
        assertEquals(4.0, firstGame["file_size_mb"]!!.jsonPrimitive.double, 0.01)
        assertEquals("filename", firstGame["metadata_source"]!!.jsonPrimitive.content)

        // 2. get_local_game_details exposes save_files_total_bytes + total_disk_bytes/mb
        val detailResp = client.post("/mcp") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Accept, "application/json, text/event-stream")
            header("Mcp-Session-Id", sid)
            setBody("""{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"get_local_game_details","arguments":{"game_id":1}}}""")
        }
        val detailJson = parseToolJson(detailResp.bodyAsText())
        assertEquals(524_288L, detailJson["file_size_bytes"]!!.jsonPrimitive.long)
        assertEquals(32_768L, detailJson["save_files_total_bytes"]!!.jsonPrimitive.long)
        assertEquals(557_056L, detailJson["total_disk_bytes"]!!.jsonPrimitive.long)
        assertEquals(0.53, detailJson["total_disk_mb"]!!.jsonPrimitive.double, 0.01)

        // 3. thor://library/stats includes storage_mb per platform
        val statsResp = client.post("/mcp") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Accept, "application/json, text/event-stream")
            header("Mcp-Session-Id", sid)
            setBody("""{"jsonrpc":"2.0","id":4,"method":"resources/read","params":{"uri":"thor://library/stats"}}""")
        }
        val statsJson = parseResourceJson(statsResp.bodyAsText())
        val firstPlatform = statsJson["platforms"]!!.jsonArray[0].jsonObject
        assertTrue(firstPlatform.containsKey("storage_mb"))

        // 4. IGDB cross-check uses platform-aware + token-set matching
        val igdbResp = client.post("/mcp") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Accept, "application/json, text/event-stream")
            header("Mcp-Session-Id", sid)
            setBody("""{"jsonrpc":"2.0","id":5,"method":"tools/call","params":{"name":"search_external_gamedb","arguments":{"query":"Super Mario World","exclude_owned":false}}}""")
        }
        val igdbResults = parseToolJson(igdbResp.bodyAsText())["results"]!!.jsonArray
        val byIgdbId = igdbResults.associateBy { it.jsonObject["igdb_id"]!!.jsonPrimitive.long }
        assertEquals("OWNED_ON_DEVICE", byIgdbId[1070L]!!.jsonObject["ownership_status"]!!.jsonPrimitive.content)
        assertEquals("NOT_OWNED", byIgdbId[178104L]!!.jsonObject["ownership_status"]!!.jsonPrimitive.content)
        assertEquals("OWNED_ON_DEVICE", byIgdbId[16617L]!!.jsonObject["ownership_status"]!!.jsonPrimitive.content)

        // 5. RomM cross-check respects platform (NES RomM entry != owned SNES ROM)
        val rommResp = client.post("/mcp") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Accept, "application/json, text/event-stream")
            header("Mcp-Session-Id", sid)
            setBody("""{"jsonrpc":"2.0","id":6,"method":"tools/call","params":{"name":"check_romm_server","arguments":{"query":"Super Mario World"}}}""")
        }
        val rommJson = parseToolJson(rommResp.bodyAsText())
        assertFalse(rommJson["roms"]!!.jsonArray[0].jsonObject["owned_on_device"]!!.jsonPrimitive.boolean)

        // 6. launch_game_on_device returns structured notification_prompt JSON when BAL blocks direct launch
        val launchResp = client.post("/mcp") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Accept, "application/json, text/event-stream")
            header("Mcp-Session-Id", sid)
            setBody("""{"jsonrpc":"2.0","id":7,"method":"tools/call","params":{"name":"launch_game_on_device","arguments":{"game_id":1}}}""")
        }
        val launchJson = parseToolJson(launchResp.bodyAsText())
        assertFalse(launchJson["launched"]!!.jsonPrimitive.boolean)
        assertEquals("notification_prompt", launchJson["launch_method"]!!.jsonPrimitive.content)
    }
}

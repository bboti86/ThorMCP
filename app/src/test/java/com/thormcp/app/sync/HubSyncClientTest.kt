package com.thormcp.app.sync

import com.thormcp.app.data.db.ExistingRomInfo
import com.thormcp.app.data.db.GameDao
import com.thormcp.app.data.db.GameEntity
import com.thormcp.app.data.db.OwnedTitleInfo
import com.thormcp.app.data.db.PlatformStatRow
import com.thormcp.app.data.prefs.AppSettings
import com.thormcp.app.data.prefs.DeviceIdentityDefaults
import com.thormcp.app.data.prefs.SettingsProvider
import com.thormcp.app.emulators.DetectedRetroArchCore
import com.thormcp.app.emulators.EmulatorLookup
import com.thormcp.app.emulators.EmulatorSnapshot
import com.thormcp.app.emulators.InstalledEmulator
import com.thormcp.app.mcp.ServerRuntimeState
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.ByteArrayContent
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.zip.GZIPInputStream

class HubSyncClientTest {

    private class FakeSyncGameDao(private val list: List<GameEntity>) : GameDao {
        override suspend fun searchFts(
            ftsQuery: String,
            platform: String?,
            genre: String?,
            hasSaveData: Boolean?,
            limit: Int,
            sortBy: String,
        ): List<GameEntity> = list

        override suspend fun searchFiltered(
            likeQuery: String?,
            platform: String?,
            genre: String?,
            hasSaveData: Boolean?,
            limit: Int,
            sortBy: String,
        ): List<GameEntity> = list

        override suspend fun getById(id: Long): GameEntity? = list.firstOrNull { it.id == id }
        override suspend fun findByExactTitleOrNormalized(title: String, normalizedTitle: String): GameEntity? = null
        override suspend fun findByTitleLike(title: String): GameEntity? = null
        override suspend fun getAllExistingRomInfo(): List<ExistingRomInfo> = emptyList()
        override suspend fun getAllOwnedTitles(): List<OwnedTitleInfo> =
            list.map { OwnedTitleInfo(it.normalizedTitle, it.platform) }

        override suspend fun getAllGames(): List<GameEntity> = list
        override suspend fun getPlatformStats(): List<PlatformStatRow> = emptyList()
        override fun observePlatformStats(): Flow<List<PlatformStatRow>> = MutableStateFlow(emptyList())
        override suspend fun getTotalCount(): Int = list.size
        override fun observeTotalCount(): Flow<Int> = MutableStateFlow(list.size)
        override suspend fun getTotalPlayedCount(): Int = list.count { it.hasSaveData }
        override fun observePlayedCount(): Flow<Int> = MutableStateFlow(0)
        override suspend fun getTotalStorageBytes(): Long = list.sumOf { it.fileSizeBytes }
        override fun observeTotalStorageBytes(): Flow<Long> = MutableStateFlow(0L)
        override fun observeRecentOrAll(limit: Int): Flow<List<GameEntity>> = MutableStateFlow(list)
        override suspend fun upsertAll(games: List<GameEntity>) = Unit
        override suspend fun deleteByRomPaths(romPaths: List<String>) = Unit
        override suspend fun clearAll() = Unit
    }

    private class FakeEmulatorLookup : EmulatorLookup {
        override suspend fun getSnapshot(platformFilter: String?): EmulatorSnapshot = EmulatorSnapshot(
            installedEmulators = listOf(
                InstalledEmulator(
                    packageName = "com.retroarch.aarch64",
                    displayName = "RetroArch (AArch64)",
                    versionName = "1.20.0",
                    versionCode = 12000L,
                    category = "retroarch",
                    supportedPlatforms = listOf("snes"),
                ),
            ),
            retroArchCores = listOf(
                DetectedRetroArchCore(
                    coreName = "Snes9x",
                    fileName = "snes9x_libretro_android.so",
                    path = "/storage/emulated/0/RetroArch/config/Snes9x",
                    source = "config",
                    supportedPlatforms = listOf("snes"),
                ),
            ),
            retroArchBasePath = "/storage/emulated/0/RetroArch",
            scannedAt = 1000L,
        )

        override suspend fun findCompatibleEmulators(platform: String): List<InstalledEmulator> = emptyList()
        override suspend fun findBestRetroArchCore(platform: String): DetectedRetroArchCore? = null
    }

    @Test
    fun `device identity slugify produces stable lowercase slugs`() {
        assertEquals(
            "ayn-thor-1a2b3c",
            DeviceIdentityDefaults.generateDeviceId("AYN Thor", "1A2B3C"),
        )
        assertEquals(
            "android-handheld-00ff11",
            DeviceIdentityDefaults.generateDeviceId("   ", "00ff11"),
        )
    }

    @Test
    fun `snapshot hash ignores volatile syncedAt and lanIp while reflecting game changes`() = runBlocking {
        var now = 1_000_000L
        val games = mutableListOf(
            GameEntity(
                id = 2852L,
                title = "Super Mario World",
                normalizedTitle = "super mario world",
                platform = "snes",
                romPath = "/ROMs/snes/Super Mario World (USA).sfc",
                fileSizeBytes = 524_288L,
                hasSaveData = true,
                saveFilesJson = """[{"path":"/Saves/Snes9x/SMW.srm","type":"sram","modifiedAt":500,"sizeBytes":2048}]""",
                lastPlayedTimestamp = 500L,
            ),
        )
        val settingsProvider = object : SettingsProvider {
            override suspend fun getCurrentSettings(): AppSettings = AppSettings(
                deviceId = "ayn-thor-a1b2c3",
                deviceName = "AYN Thor",
                port = 8765,
                bindToLan = true,
            )
        }
        val builder = SyncSnapshotBuilder(
            gameDao = FakeSyncGameDao(games),
            emulatorDetector = FakeEmulatorLookup(),
            settingsProvider = settingsProvider,
            appVersion = "0.2.0",
            timeProviderMs = { now },
        )

        val snap1 = builder.buildSnapshot("10.0.0.97")
        now = 2_000_000L
        val snap2 = builder.buildSnapshot("10.0.0.150")

        assertEquals(snap1.snapshotHash, snap2.snapshotHash)
        assertEquals("http://10.0.0.97:8765/mcp", snap1.lanMcpUrl)
        assertEquals("http://10.0.0.150:8765/mcp", snap2.lanMcpUrl)
        assertEquals(1, snap1.games.first().saveFiles.size)

        games += GameEntity(
            id = 2853L,
            title = "Chrono Trigger",
            normalizedTitle = "chrono trigger",
            platform = "snes",
            romPath = "/ROMs/snes/Chrono Trigger.sfc",
            fileSizeBytes = 4_194_304L,
        )
        val snap3 = builder.buildSnapshot("10.0.0.150")
        assertNotEquals(snap1.snapshotHash, snap3.snapshotHash)
    }

    @Test
    fun `pushSnapshot gzips payload, skips unchanged hash, and testConnection validates ping`() = runBlocking {
        var pushCount = 0
        var lastEncoding: String? = null
        var lastAuth: String? = null
        var decompressedBody: String? = null

        val engine = MockEngine { req ->
            when (req.url.encodedPath) {
                "/api/sync/ping" -> {
                    val auth = req.headers[HttpHeaders.Authorization]
                    if (auth != "Bearer hub-secret") {
                        respond(
                            content = """{"error":"Unauthorized"}""",
                            status = HttpStatusCode.Unauthorized,
                            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                        )
                    } else {
                        respond(
                            content = """{"status":"ok","server":"ThorMCP-Hub","devices_count":2}""",
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                        )
                    }
                }

                "/api/sync/push" -> {
                    pushCount++
                    lastAuth = req.headers[HttpHeaders.Authorization]
                    lastEncoding = req.headers[HttpHeaders.ContentEncoding]
                    val bytes = (req.body as ByteArrayContent).bytes()
                    decompressedBody = GZIPInputStream(ByteArrayInputStream(bytes))
                        .bufferedReader(Charsets.UTF_8)
                        .use { it.readText() }
                    respond(
                        content = """{"status":"updated","device_id":"ayn-thor-1","games_count":1}""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }

                else -> respond("Not found", HttpStatusCode.NotFound)
            }
        }

        val httpClient = HttpClient(engine) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        }
        val settingsProvider = object : SettingsProvider {
            override suspend fun getCurrentSettings(): AppSettings = AppSettings(
                deviceId = "ayn-thor-1",
                deviceName = "AYN Thor",
                hubBaseUrl = "http://10.0.0.50:8765/",
                hubApiToken = "hub-secret",
            )
        }
        val builder = SyncSnapshotBuilder(
            gameDao = FakeSyncGameDao(
                listOf(
                    GameEntity(
                        id = 1L,
                        title = "Super Metroid",
                        normalizedTitle = "super metroid",
                        platform = "snes",
                        romPath = "/ROMs/snes/Super Metroid.sfc",
                        fileSizeBytes = 3_145_728L,
                    ),
                ),
            ),
            emulatorDetector = FakeEmulatorLookup(),
            settingsProvider = settingsProvider,
            appVersion = "0.2.0",
        )
        val runtimeState = ServerRuntimeState()
        val syncClient = HubSyncClient(builder, settingsProvider, runtimeState, httpClient)

        // Ping failure on wrong token, success on valid token
        assertTrue(syncClient.testConnection("http://10.0.0.50:8765", "wrong").isFailure)
        val pingOk = syncClient.testConnection("http://10.0.0.50:8765", "hub-secret")
        assertTrue(pingOk.isSuccess)
        assertTrue(pingOk.getOrThrow().contains("2 device"))

        // First push sends gzip payload
        val res1 = syncClient.pushSnapshot("10.0.0.97", force = false).getOrThrow()
        assertFalse(res1.skippedUnchanged)
        assertEquals(1, pushCount)
        assertEquals("gzip", lastEncoding)
        assertEquals("Bearer hub-secret", lastAuth)
        assertTrue(decompressedBody!!.contains("Super Metroid"))

        // Second non-forced push skips network call because snapshotHash matches
        val res2 = syncClient.pushSnapshot("10.0.0.97", force = false).getOrThrow()
        assertTrue(res2.skippedUnchanged)
        assertEquals(1, pushCount)

        // Forced push sends again
        val res3 = syncClient.pushSnapshot("10.0.0.97", force = true).getOrThrow()
        assertFalse(res3.skippedUnchanged)
        assertEquals(2, pushCount)
    }
}

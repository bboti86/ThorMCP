package com.thormcp.app.mcp

import com.thormcp.app.data.db.ExistingRomInfo
import com.thormcp.app.data.db.GameDao
import com.thormcp.app.data.db.GameEntity
import com.thormcp.app.data.db.OwnedTitleInfo
import com.thormcp.app.data.db.PlatformStatRow
import com.thormcp.app.data.prefs.AppSettings
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readRawBytes
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.server.ServerOptions
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import io.modelcontextprotocol.kotlin.sdk.types.ReadResourceResult
import io.modelcontextprotocol.kotlin.sdk.types.ServerCapabilities
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import io.modelcontextprotocol.kotlin.sdk.types.TextResourceContents
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket

class KtorMcpServerTest {

    private class FakeGameDao : GameDao {
        private val games = listOf(
            GameEntity(
                id = 1L,
                title = "Chrono Trigger",
                normalizedTitle = "chrono trigger",
                platform = "snes",
                romPath = "/storage/emulated/0/ROMs/snes/Chrono Trigger (USA).sfc",
                fileSizeBytes = 4_194_304L,
                hasSaveData = true,
            ),
        )

        override suspend fun searchFts(
            ftsQuery: String,
            platform: String?,
            genre: String?,
            hasSaveData: Boolean?,
            limit: Int,
            sortBy: String,
        ): List<GameEntity> = games

        override suspend fun searchFiltered(
            likeQuery: String?,
            platform: String?,
            genre: String?,
            hasSaveData: Boolean?,
            limit: Int,
            sortBy: String,
        ): List<GameEntity> = games

        override suspend fun getById(id: Long): GameEntity? = games.firstOrNull { it.id == id }
        override suspend fun findByExactTitleOrNormalized(title: String, normalizedTitle: String): GameEntity? =
            games.firstOrNull()

        override suspend fun findByTitleLike(title: String): GameEntity? = games.firstOrNull()
        override suspend fun getAllExistingRomInfo(): List<ExistingRomInfo> = emptyList()
        override suspend fun getAllOwnedTitles(): List<OwnedTitleInfo> =
            games.map { OwnedTitleInfo(it.normalizedTitle, it.platform) }

        override suspend fun getAllGames(): List<GameEntity> = games

        override suspend fun getPlatformStats(): List<PlatformStatRow> =
            listOf(PlatformStatRow(platform = "snes", gameCount = 1, playedCount = 1, totalBytes = 4_194_304L))

        override fun observePlatformStats(): Flow<List<PlatformStatRow>> = MutableStateFlow(emptyList())
        override suspend fun getTotalCount(): Int = games.size
        override fun observeTotalCount(): Flow<Int> = MutableStateFlow(games.size)
        override suspend fun getTotalPlayedCount(): Int = 1
        override fun observePlayedCount(): Flow<Int> = MutableStateFlow(1)
        override suspend fun getTotalStorageBytes(): Long = 4_194_304L
        override fun observeTotalStorageBytes(): Flow<Long> = MutableStateFlow(4_194_304L)
        override fun observeRecentOrAll(limit: Int): Flow<List<GameEntity>> = MutableStateFlow(games)
        override suspend fun upsertAll(games: List<GameEntity>) = Unit
        override suspend fun deleteByRomPaths(romPaths: List<String>) = Unit
        override suspend fun clearAll() = Unit
    }

    private fun createTestServer(): Server {
        val server = Server(
            serverInfo = Implementation(name = "ThorMCP", version = "0.1.1"),
            options = ServerOptions(
                capabilities = ServerCapabilities(
                    tools = ServerCapabilities.Tools(listChanged = true),
                    resources = ServerCapabilities.Resources(subscribe = false, listChanged = true),
                ),
            ),
        )
        server.addTool(
            name = "search_local_library",
            description = "Test local library search",
            inputSchema = ToolSchema(),
        ) { _ ->
            CallToolResult(content = listOf(TextContent("""{"count":1,"games":[{"title":"Chrono Trigger"}]}""")))
        }
        server.addResource(
            uri = "thor://library/stats",
            name = "Library Stats",
            description = "Stats resource",
            mimeType = "application/json",
        ) { req ->
            ReadResourceResult(
                contents = listOf(
                    TextResourceContents(
                        text = """{"total_games":1,"played_count":1}""",
                        uri = req.uri,
                        mimeType = "application/json",
                    ),
                ),
            )
        }
        return server
    }

    private fun parseMcpJsonPayload(rawBody: String): JsonObject {
        val trimmed = rawBody.trim()
        if (trimmed.startsWith("{")) {
            return Json.parseToJsonElement(trimmed).jsonObject
        }
        val sseData = trimmed.lineSequence()
            .filter { it.startsWith("data:") }
            .map { it.removePrefix("data:").trim() }
            .firstOrNull { it.startsWith("{") }
            ?: error("Unexpected MCP payload: $rawBody")
        return Json.parseToJsonElement(sseData).jsonObject
    }

    @Test
    fun `health, bearer auth, and MCP Streamable HTTP handshake work end-to-end`() = testApplication {
        val server = createTestServer()
        val fakeDao = FakeGameDao()
        application {
            configureThorMcpModule(
                mcpServer = server,
                bindToLan = true,
                bearerTokenProvider = { "secret-thor-token" },
                gameDao = fakeDao,
            )
        }

        // 1. Health endpoint works without Bearer auth
        val healthResp = client.get("/health")
        assertEquals(HttpStatusCode.OK, healthResp.status)
        val healthJson = Json.parseToJsonElement(healthResp.bodyAsText()).jsonObject
        assertEquals("ok", healthJson["status"]?.jsonPrimitive?.content)
        assertEquals("1", healthJson["indexed_games"]?.jsonPrimitive?.content)

        // 2. Unauthenticated or wrong Bearer token on /mcp returns 401
        val unauthResp = client.post("/mcp") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Accept, "application/json, text/event-stream")
            setBody("""{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}""")
        }
        assertEquals(HttpStatusCode.Unauthorized, unauthResp.status)

        // 3. Authenticated initialize establishes session
        val initResp = client.post("/mcp") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Accept, "application/json, text/event-stream")
            header(HttpHeaders.Authorization, "Bearer secret-thor-token")
            setBody(
                """
                {
                  "jsonrpc": "2.0",
                  "id": 1,
                  "method": "initialize",
                  "params": {
                    "protocolVersion": "2025-11-25",
                    "capabilities": {},
                    "clientInfo": {"name": "test-client", "version": "1.0.0"}
                  }
                }
                """.trimIndent(),
            )
        }
        assertEquals(HttpStatusCode.OK, initResp.status)
        val sessionId = initResp.headers["Mcp-Session-Id"]
        assertNotNull("Expected Mcp-Session-Id header", sessionId)

        // 4. Send notifications/initialized
        val notifResp = client.post("/mcp") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Accept, "application/json, text/event-stream")
            header(HttpHeaders.Authorization, "Bearer secret-thor-token")
            header("Mcp-Session-Id", sessionId!!)
            setBody("""{"jsonrpc":"2.0","method":"notifications/initialized"}""")
        }
        assertTrue(notifResp.status.value in 200..204)

        // 5. List tools
        val toolsResp = client.post("/mcp") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Accept, "application/json, text/event-stream")
            header(HttpHeaders.Authorization, "Bearer secret-thor-token")
            header("Mcp-Session-Id", sessionId)
            setBody("""{"jsonrpc":"2.0","id":2,"method":"tools/list","params":{}}""")
        }
        assertEquals(HttpStatusCode.OK, toolsResp.status)
        val toolsBody = parseMcpJsonPayload(toolsResp.bodyAsText())
        val toolsArray = toolsBody["result"]!!.jsonObject["tools"]!!.jsonArray
        assertEquals(1, toolsArray.size)
        assertEquals("search_local_library", toolsArray[0].jsonObject["name"]?.jsonPrimitive?.content)

        // 6. Call search_local_library
        val callResp = client.post("/mcp") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Accept, "application/json, text/event-stream")
            header(HttpHeaders.Authorization, "Bearer secret-thor-token")
            header("Mcp-Session-Id", sessionId)
            setBody("""{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"search_local_library","arguments":{}}}""")
        }
        assertEquals(HttpStatusCode.OK, callResp.status)
        assertTrue(callResp.bodyAsText().contains("Chrono Trigger"))

        // 7. Read resource thor://library/stats
        val resResp = client.post("/mcp") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Accept, "application/json, text/event-stream")
            header(HttpHeaders.Authorization, "Bearer secret-thor-token")
            header("Mcp-Session-Id", sessionId)
            setBody("""{"jsonrpc":"2.0","id":4,"method":"resources/read","params":{"uri":"thor://library/stats"}}""")
        }
        assertEquals(HttpStatusCode.OK, resResp.status)
        val resText = resResp.bodyAsText()
        assertTrue(resText.contains("total_games"))
    }

    @Test
    fun `live KtorMcpHost CIO loopback server responds to real HTTP MCP client`() = runBlocking {
        withTimeout(15_000) {
            val port = ServerSocket(0).use { it.localPort }
            val settings = AppSettings(
                port = port,
                bindToLan = false,
                bearerToken = "live-test-token",
            )
            val host = KtorMcpHost(createTestServer(), FakeGameDao())
            val httpClient = HttpClient(OkHttp)

            try {
                host.start(settings) { settings.bearerToken }
                val baseUrl = "http://127.0.0.1:$port"

                val healthResp = httpClient.get("$baseUrl/health")
                assertEquals(HttpStatusCode.OK, healthResp.status)
                val healthJson = Json.parseToJsonElement(healthResp.bodyAsText()).jsonObject
                assertEquals("ok", healthJson["status"]?.jsonPrimitive?.content)
                assertEquals("true", healthJson["auth_required"]?.jsonPrimitive?.content)

                val unauthResp = httpClient.post("$baseUrl/mcp") {
                    contentType(ContentType.Application.Json)
                    header(HttpHeaders.Accept, "application/json, text/event-stream")
                    setBody("""{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}""")
                }
                assertEquals(HttpStatusCode.Unauthorized, unauthResp.status)

                val initResp = httpClient.post("$baseUrl/mcp") {
                    contentType(ContentType.Application.Json)
                    header(HttpHeaders.Accept, "application/json, text/event-stream")
                    header(HttpHeaders.Authorization, "Bearer live-test-token")
                    setBody(
                        """
                        {
                          "jsonrpc": "2.0",
                          "id": 1,
                          "method": "initialize",
                          "params": {
                            "protocolVersion": "2025-11-25",
                            "capabilities": {},
                            "clientInfo": {"name": "okhttp-loopback", "version": "1.0.0"}
                          }
                        }
                        """.trimIndent(),
                    )
                }
                assertEquals(HttpStatusCode.OK, initResp.status)
                val sessionId = initResp.headers["Mcp-Session-Id"]
                assertNotNull("Expected Mcp-Session-Id from live CIO host", sessionId)

                val notifResp = httpClient.post("$baseUrl/mcp") {
                    contentType(ContentType.Application.Json)
                    header(HttpHeaders.Accept, "application/json, text/event-stream")
                    header(HttpHeaders.Authorization, "Bearer live-test-token")
                    header("Mcp-Session-Id", sessionId!!)
                    setBody("""{"jsonrpc":"2.0","method":"notifications/initialized"}""")
                }
                assertTrue(notifResp.status.value in 200..204)

                val listResp = httpClient.post("$baseUrl/mcp") {
                    contentType(ContentType.Application.Json)
                    header(HttpHeaders.Accept, "application/json, text/event-stream")
                    header(HttpHeaders.Authorization, "Bearer live-test-token")
                    header("Mcp-Session-Id", sessionId)
                    setBody("""{"jsonrpc":"2.0","id":2,"method":"tools/list","params":{}}""")
                }
                assertEquals(HttpStatusCode.OK, listResp.status)
                val listJson = parseMcpJsonPayload(listResp.bodyAsText())
                val tools = listJson["result"]!!.jsonObject["tools"]!!.jsonArray
                assertEquals("search_local_library", tools[0].jsonObject["name"]?.jsonPrimitive?.content)

                val callResp = httpClient.post("$baseUrl/mcp") {
                    contentType(ContentType.Application.Json)
                    header(HttpHeaders.Accept, "application/json, text/event-stream")
                    header(HttpHeaders.Authorization, "Bearer live-test-token")
                    header("Mcp-Session-Id", sessionId)
                    setBody("""{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"search_local_library","arguments":{}}}""")
                }
                assertEquals(HttpStatusCode.OK, callResp.status)
                assertTrue(callResp.bodyAsText().contains("Chrono Trigger"))

                val readResp = httpClient.post("$baseUrl/mcp") {
                    contentType(ContentType.Application.Json)
                    header(HttpHeaders.Accept, "application/json, text/event-stream")
                    header(HttpHeaders.Authorization, "Bearer live-test-token")
                    header("Mcp-Session-Id", sessionId)
                    setBody("""{"jsonrpc":"2.0","id":4,"method":"resources/read","params":{"uri":"thor://library/stats"}}""")
                }
                assertEquals(HttpStatusCode.OK, readResp.status)
                assertTrue(readResp.bodyAsText().contains("total_games"))
            } finally {
                httpClient.close()
                host.stop()
            }
        }
    }

    @Test
    fun `sync snapshot endpoint enforces bearer auth and supports ETag 304 and JSON export`() = testApplication {
        val server = createTestServer()
        val fakeDao = FakeGameDao()
        val fixedSnapshot = com.thormcp.app.sync.SyncSnapshotPayload(
            schemaVersion = 1,
            deviceId = "ayn-thor-test01",
            deviceName = "AYN Thor",
            appVersion = "0.2.0",
            lanMcpUrl = "http://10.0.0.97:8765/mcp",
            authRequired = true,
            snapshotHash = "deadbeefhash1234",
            syncedAt = 1_797_300_000_000L,
            retroarchBasePath = "/storage/emulated/0/RetroArch",
            games = listOf(
                com.thormcp.app.sync.SyncGameDto(
                    deviceGameId = 1L,
                    title = "Chrono Trigger",
                    normalizedTitle = "chrono trigger",
                    platform = "snes",
                    romPath = "/storage/emulated/0/ROMs/snes/Chrono Trigger (USA).sfc",
                    fileSizeBytes = 4_194_304L,
                    hasSaveData = true,
                ),
            ),
        )

        application {
            configureThorMcpModule(
                mcpServer = server,
                bindToLan = true,
                bearerTokenProvider = { "sync-token-123" },
                gameDao = fakeDao,
                snapshotProvider = { fixedSnapshot },
                deviceIdentityProvider = { "ayn-thor-test01" to "AYN Thor" },
            )
        }

        // Health advertises device identity
        val health = Json.parseToJsonElement(client.get("/health").bodyAsText()).jsonObject
        assertEquals("ayn-thor-test01", health["device_id"]?.jsonPrimitive?.content)
        assertEquals("AYN Thor", health["device_name"]?.jsonPrimitive?.content)

        // Unauthenticated snapshot request -> 401
        val unauth = client.get("/api/sync/snapshot")
        assertEquals(HttpStatusCode.Unauthorized, unauth.status)

        // Valid request -> 200 with ETag and JSON snapshot
        val okResp = client.get("/api/sync/snapshot") {
            header(HttpHeaders.Authorization, "Bearer sync-token-123")
        }
        assertEquals(HttpStatusCode.OK, okResp.status)
        assertEquals("\"deadbeefhash1234\"", okResp.headers[HttpHeaders.ETag])
        val snapshotObj = Json.parseToJsonElement(okResp.bodyAsText()).jsonObject
        assertEquals("ayn-thor-test01", snapshotObj["device_id"]?.jsonPrimitive?.content)
        assertEquals(1, snapshotObj["games"]?.jsonArray?.size)

        // Valid gzip request -> 200 with Content-Encoding: gzip and gunzippable JSON
        val gzResp = client.get("/api/sync/snapshot") {
            header(HttpHeaders.Authorization, "Bearer sync-token-123")
            header(HttpHeaders.AcceptEncoding, "gzip")
        }
        assertEquals(HttpStatusCode.OK, gzResp.status)
        assertEquals("gzip", gzResp.headers[HttpHeaders.ContentEncoding])
        assertEquals("\"deadbeefhash1234\"", gzResp.headers[HttpHeaders.ETag])
        val decompressed = java.util.zip.GZIPInputStream(java.io.ByteArrayInputStream(gzResp.readRawBytes()))
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }
        val gzSnapshotObj = Json.parseToJsonElement(decompressed).jsonObject
        assertEquals("ayn-thor-test01", gzSnapshotObj["device_id"]?.jsonPrimitive?.content)

        // Conditional If-None-Match -> 304 Not Modified
        val notModified = client.get("/api/sync/snapshot") {
            header(HttpHeaders.Authorization, "Bearer sync-token-123")
            header(HttpHeaders.IfNoneMatch, "\"deadbeefhash1234\"")
        }
        assertEquals(HttpStatusCode.NotModified, notModified.status)
    }
}

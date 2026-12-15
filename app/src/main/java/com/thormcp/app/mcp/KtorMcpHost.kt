package com.thormcp.app.mcp

import com.thormcp.app.BuildConfig
import com.thormcp.app.data.db.GameDao
import com.thormcp.app.data.prefs.AppSettings
import com.thormcp.app.sync.HubSyncClient
import com.thormcp.app.sync.SyncSnapshotPayload
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.createApplicationPlugin
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.cors.routing.CORS
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.server.mcp
import io.modelcontextprotocol.kotlin.sdk.server.mcpStreamableHttp
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.security.MessageDigest
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private val snapshotResponseJson = Json {
    encodeDefaults = true
    explicitNulls = true
}

internal fun etagMatchesIfNoneMatch(headerValue: String?, currentHash: String): Boolean {
    if (headerValue.isNullOrBlank()) return false
    return headerValue
        .split(',')
        .map { token ->
            token.trim()
                .removePrefix("W/")
                .removePrefix("w/")
                .trim()
                .trim('"')
        }
        .any { candidate -> candidate == "*" || candidate == currentHash }
}

fun Application.configureThorMcpModule(
    mcpServer: Server,
    bindToLan: Boolean,
    bearerTokenProvider: () -> String,
    gameDao: GameDao,
    snapshotProvider: (suspend () -> SyncSnapshotPayload)? = null,
    deviceIdentityProvider: () -> Pair<String, String> = { "" to "" },
) {
    install(CORS) {
        anyHost()
        allowMethod(HttpMethod.Options)
        allowMethod(HttpMethod.Get)
        allowMethod(HttpMethod.Post)
        allowMethod(HttpMethod.Delete)
        allowNonSimpleContentTypes = true
        allowHeader(HttpHeaders.Authorization)
        allowHeader(HttpHeaders.IfNoneMatch)
        allowHeader("Mcp-Session-Id")
        allowHeader("Mcp-Protocol-Version")
        exposeHeader("Mcp-Session-Id")
        exposeHeader("Mcp-Protocol-Version")
        exposeHeader(HttpHeaders.ETag)
    }

    val bearerAuthPlugin = createApplicationPlugin("ThorBearerAuth") {
        onCall { call ->
            if (call.request.httpMethod == HttpMethod.Options) return@onCall
            val requestPath = call.request.path()
            val protectedEndpoint = requestPath == "/mcp" ||
                requestPath.startsWith("/mcp/") ||
                requestPath == "/sse" ||
                requestPath.startsWith("/sse/") ||
                requestPath == "/api/sync" ||
                requestPath.startsWith("/api/sync/")
            if (!protectedEndpoint) return@onCall

            val expectedToken = bearerTokenProvider().trim()
            if (expectedToken.isEmpty()) return@onCall

            val authHeader = call.request.headers[HttpHeaders.Authorization].orEmpty()
            val provided = if (authHeader.startsWith("Bearer ", ignoreCase = true)) {
                authHeader.substring(7).trim()
            } else {
                ""
            }
            val matches = provided.isNotEmpty() && MessageDigest.isEqual(
                provided.toByteArray(Charsets.UTF_8),
                expectedToken.toByteArray(Charsets.UTF_8),
            )
            if (!matches) {
                call.response.header(HttpHeaders.WWWAuthenticate, """Bearer realm="ThorMCP"""")
                call.respondText(
                    text = """{"error":"Unauthorized: missing or invalid Bearer token"}""",
                    contentType = ContentType.Application.Json,
                    status = HttpStatusCode.Unauthorized,
                )
            }
        }
    }
    install(bearerAuthPlugin)

    // Note: mcpStreamableHttp installs ContentNegotiation (with McpJson) and SSE automatically.
    mcpStreamableHttp(
        path = "/mcp",
        enableDnsRebindingProtection = !bindToLan,
        sseHeartbeatConfig = {
            period = 15.seconds
        },
        sessionIdleTimeout = 30.minutes,
        maxSessions = 64,
    ) {
        mcpServer
    }

    routing {
        route("/sse") {
            @Suppress("DEPRECATION")
            mcp(enableDnsRebindingProtection = !bindToLan) {
                mcpServer
            }
        }

        get("/health") {
            val gamesCount = runCatching { gameDao.getTotalCount() }.getOrDefault(0)
            val (deviceId, deviceName) = deviceIdentityProvider()
            val payload = buildJsonObject {
                put("status", "ok")
                put("server", "ThorMCP")
                put("version", BuildConfig.VERSION_NAME)
                if (deviceId.isNotBlank()) put("device_id", deviceId)
                if (deviceName.isNotBlank()) put("device_name", deviceName)
                put("indexed_games", gamesCount)
                put("active_sessions", mcpServer.sessions.size)
                put("auth_required", bearerTokenProvider().isNotBlank())
            }
            call.respondText(
                text = Json.encodeToString(payload),
                contentType = ContentType.Application.Json,
                status = HttpStatusCode.OK,
            )
        }

        get("/api/sync/snapshot") {
            if (snapshotProvider == null) {
                call.respondText(
                    text = """{"error":"Sync snapshot export unavailable"}""",
                    contentType = ContentType.Application.Json,
                    status = HttpStatusCode.ServiceUnavailable,
                )
                return@get
            }
            val snapshot = snapshotProvider()
            val etag = "\"${snapshot.snapshotHash}\""
            call.response.header(HttpHeaders.ETag, etag)
            if (etagMatchesIfNoneMatch(call.request.headers[HttpHeaders.IfNoneMatch], snapshot.snapshotHash)) {
                call.respond(HttpStatusCode.NotModified)
                return@get
            }

            val rawJsonBytes = snapshotResponseJson
                .encodeToString(SyncSnapshotPayload.serializer(), snapshot)
                .toByteArray(Charsets.UTF_8)
            val acceptsGzip = call.request.headers[HttpHeaders.AcceptEncoding]
                ?.lowercase()
                ?.contains("gzip") == true
            if (acceptsGzip) {
                call.response.header(HttpHeaders.ContentEncoding, "gzip")
                call.respondBytes(
                    bytes = HubSyncClient.gzipBytes(rawJsonBytes),
                    contentType = ContentType.Application.Json,
                    status = HttpStatusCode.OK,
                )
            } else {
                call.respondBytes(
                    bytes = rawJsonBytes,
                    contentType = ContentType.Application.Json,
                    status = HttpStatusCode.OK,
                )
            }
        }
    }
}

class KtorMcpHost(
    private val mcpServer: Server,
    private val gameDao: GameDao,
    private val snapshotProvider: (suspend () -> SyncSnapshotPayload)? = null,
    private val deviceIdentityProvider: () -> Pair<String, String> = { "" to "" },
) {
    private var engine: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null

    suspend fun start(
        settings: AppSettings,
        bearerTokenProvider: () -> String,
    ) {
        stop()
        val server = embeddedServer(
            factory = CIO,
            host = settings.bindAddress,
            port = settings.port,
        ) {
            configureThorMcpModule(
                mcpServer = mcpServer,
                bindToLan = settings.bindToLan,
                bearerTokenProvider = bearerTokenProvider,
                gameDao = gameDao,
                snapshotProvider = snapshotProvider,
                deviceIdentityProvider = deviceIdentityProvider,
            )
        }
        server.start(wait = false)
        engine = server
    }

    fun activeSessionCount(): Int = mcpServer.sessions.size

    suspend fun stop() {
        val current = engine
        engine = null
        runCatching { mcpServer.close() }
        runCatching { current?.stop(gracePeriodMillis = 500L, timeoutMillis = 2_000L) }
    }
}

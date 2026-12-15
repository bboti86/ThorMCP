package com.thormcp.app.sync

import com.thormcp.app.data.prefs.SettingsProvider
import com.thormcp.app.mcp.ServerRuntimeState
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.ByteArrayContent
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

data class HubSyncOutcome(
    val status: String,
    val skippedUnchanged: Boolean,
    val gamesCount: Int,
    val snapshotHash: String,
    val message: String,
)

class HubSyncClient(
    private val snapshotBuilder: SyncSnapshotBuilder,
    private val settingsProvider: SettingsProvider,
    private val runtimeState: ServerRuntimeState,
    private val httpClient: HttpClient = createDefaultClient(),
    private val timeProviderMs: () -> Long = { System.currentTimeMillis() },
) {
    private val syncMutex = Mutex()
    private var lastPushedHash: String? = null
    private var lastPushedUrl: String? = null

    private val json = Json {
        encodeDefaults = true
        explicitNulls = true
        ignoreUnknownKeys = true
        isLenient = true
    }

    suspend fun testConnection(hubBaseUrl: String, hubApiToken: String): Result<String> = runCatching {
        val baseUrl = hubBaseUrl.trim().trimEnd('/')
        require(baseUrl.startsWith("http://") || baseUrl.startsWith("https://")) {
            "Hub Base URL must start with http:// or https://"
        }
        val response = httpClient.get("$baseUrl/api/sync/ping") {
            val token = hubApiToken.trim()
            if (token.isNotEmpty()) {
                header(HttpHeaders.Authorization, "Bearer $token")
            }
        }
        if (response.status == HttpStatusCode.Unauthorized) {
            error("Hub rejected sync token (HTTP 401 Unauthorized).")
        }
        if (response.status != HttpStatusCode.OK) {
            error("Hub returned HTTP ${response.status.value}: ${response.bodyAsText().take(200)}")
        }
        val body = response.bodyAsText()
        val parsed = runCatching { json.decodeFromString(JsonObject.serializer(), body) }.getOrNull()
        val devicesCount = parsed?.get("devices_count")?.jsonPrimitive?.content ?: "0"
        "Connected to ThorMCP-Hub ($devicesCount device(s) registered)."
    }

    suspend fun pushSnapshot(
        lanIp: String?,
        force: Boolean = false,
    ): Result<HubSyncOutcome> = syncMutex.withLock {
        val startMs = timeProviderMs()
        val settings = settingsProvider.getCurrentSettings()
        val baseUrl = settings.hubBaseUrl.trim().trimEnd('/')
        if (baseUrl.isEmpty()) {
            return Result.failure(IllegalStateException("Hub Base URL is not configured."))
        }
        if (!baseUrl.startsWith("http://") && !baseUrl.startsWith("https://")) {
            return Result.failure(IllegalArgumentException("Hub Base URL must start with http:// or https://"))
        }

        runtimeState.updateHubSync {
            it.copy(isSyncing = true, lastError = null, lastMessage = "Preparing snapshot...")
        }

        return runCatching {
            val snapshot = snapshotBuilder.buildSnapshot(lanIp)
            if (!force && lastPushedHash == snapshot.snapshotHash && lastPushedUrl == baseUrl) {
                val outcome = HubSyncOutcome(
                    status = "unchanged_local",
                    skippedUnchanged = true,
                    gamesCount = snapshot.games.size,
                    snapshotHash = snapshot.snapshotHash,
                    message = "Snapshot unchanged (${snapshot.games.size} games already synced).",
                )
                runtimeState.updateHubSync {
                    it.copy(
                        isSyncing = false,
                        lastSyncedAt = timeProviderMs(),
                        lastPushedHash = snapshot.snapshotHash,
                        lastGameCount = snapshot.games.size,
                        lastMessage = outcome.message,
                        lastError = null,
                    )
                }
                return@runCatching outcome
            }

            val rawJsonBytes = json
                .encodeToString(SyncSnapshotPayload.serializer(), snapshot)
                .toByteArray(Charsets.UTF_8)
            val gzippedBytes = gzipBytes(rawJsonBytes)

            val token = settings.hubApiToken.trim()
            val response = httpClient.post("$baseUrl/api/sync/push") {
                if (token.isNotEmpty()) {
                    header(HttpHeaders.Authorization, "Bearer $token")
                }
                header(HttpHeaders.ContentEncoding, "gzip")
                setBody(ByteArrayContent(gzippedBytes, ContentType.Application.Json))
            }

            if (response.status == HttpStatusCode.Unauthorized) {
                error("Hub rejected sync token (HTTP 401 Unauthorized).")
            }
            if (response.status != HttpStatusCode.OK) {
                error("Hub sync failed (${response.status.value}): ${response.bodyAsText().take(200)}")
            }

            val bodyText = response.bodyAsText()
            val pushResponse = runCatching { json.decodeFromString(HubPushResponse.serializer(), bodyText) }
                .getOrNull()
            val serverStatus = pushResponse?.status ?: "updated"
            lastPushedHash = snapshot.snapshotHash
            lastPushedUrl = baseUrl

            val durationMs = (timeProviderMs() - startMs).coerceAtLeast(0L)
            val msg = "Synced ${snapshot.games.size} games ($serverStatus, ${gzippedBytes.size / 1024} KB gz)"
            runtimeState.updateHubSync {
                it.copy(
                    isSyncing = false,
                    lastSyncedAt = timeProviderMs(),
                    lastPushedHash = snapshot.snapshotHash,
                    lastGameCount = snapshot.games.size,
                    lastMessage = msg,
                    lastError = null,
                )
            }
            runtimeState.recordToolCall(
                name = "hub:sync_push",
                argumentsSummary = "device=${snapshot.deviceId} force=$force",
                durationMs = durationMs,
                success = true,
                resultSummary = msg,
            )

            HubSyncOutcome(
                status = serverStatus,
                skippedUnchanged = false,
                gamesCount = snapshot.games.size,
                snapshotHash = snapshot.snapshotHash,
                message = msg,
            )
        }.onFailure { err ->
            val msg = err.message ?: "Hub sync failed"
            runtimeState.updateHubSync {
                it.copy(
                    isSyncing = false,
                    lastError = msg,
                    lastMessage = msg,
                )
            }
            runtimeState.recordToolCall(
                name = "hub:sync_push",
                argumentsSummary = "force=$force",
                durationMs = (timeProviderMs() - startMs).coerceAtLeast(0L),
                success = false,
                resultSummary = msg,
            )
        }
    }

    companion object {
        fun gzipBytes(data: ByteArray): ByteArray {
            val bos = ByteArrayOutputStream(data.size / 2 + 128)
            GZIPOutputStream(bos).use { gz ->
                gz.write(data)
            }
            return bos.toByteArray()
        }

        fun createDefaultClient(): HttpClient = HttpClient(OkHttp) {
            install(ContentNegotiation) {
                json(
                    Json {
                        ignoreUnknownKeys = true
                        isLenient = true
                    },
                )
            }
            install(HttpTimeout) {
                requestTimeoutMillis = 25_000
                connectTimeoutMillis = 8_000
                socketTimeoutMillis = 25_000
            }
        }
    }
}

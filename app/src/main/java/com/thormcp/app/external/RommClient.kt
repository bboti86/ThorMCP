package com.thormcp.app.external

import com.thormcp.app.data.prefs.AppSettings
import com.thormcp.app.indexer.PlatformCatalog
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import java.util.Base64

@Serializable
data class RommPlatformDto(
    val id: Int = 0,
    val slug: String? = null,
    @SerialName("fs_slug")
    val fsSlug: String? = null,
    val name: String? = null,
    @SerialName("rom_count")
    val romCount: Int? = null,
)

@Serializable
data class RommRomDto(
    val id: Long = 0L,
    val name: String? = null,
    @SerialName("fs_name")
    val fsName: String? = null,
    @SerialName("platform_id")
    val platformId: Int? = null,
    @SerialName("platform_slug")
    val platformSlug: String? = null,
    @SerialName("platform_display_name")
    val platformDisplayName: String? = null,
    val summary: String? = null,
    @SerialName("fs_size_bytes")
    val fsSizeBytes: Long? = null,
    val regions: List<String> = emptyList(),
)

@Serializable
data class RommSearchResult(
    val rommId: Long,
    val title: String,
    val fileName: String?,
    val platformSlug: String?,
    val platformName: String?,
    val summary: String?,
    val sizeBytes: Long?,
    val regions: List<String>,
)

class RommClient(
    private val httpClient: HttpClient = createDefaultClient(),
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    suspend fun testConnection(
        baseUrl: String,
        username: String,
        password: String,
        apiToken: String,
    ): Result<String> = runCatching {
        val normalizedUrl = baseUrl.trim().trimEnd('/')
        require(normalizedUrl.startsWith("http://") || normalizedUrl.startsWith("https://")) {
            "RomM Base URL must start with http:// or https://"
        }
        val platforms = fetchPlatforms(normalizedUrl, username, password, apiToken)
        "Connected to RomM (${platforms.size} platforms indexed on server)."
    }

    suspend fun searchRoms(
        settings: AppSettings,
        query: String,
        platform: String? = null,
        limit: Int = 25,
    ): List<RommSearchResult> {
        require(settings.isRommConfigured) {
            "RomM URL and credentials are not configured in Settings."
        }
        val baseUrl = settings.rommBaseUrl.trim().trimEnd('/')
        val platforms = runCatching {
            fetchPlatforms(baseUrl, settings.rommUsername, settings.rommPassword, settings.rommApiToken)
        }.getOrDefault(emptyList())

        val platformId = platform?.let { raw ->
            val targetNorm = PlatformCatalog.normalizePlatform(raw)
            platforms.firstOrNull { p ->
                val slugNorm = p.slug?.let { PlatformCatalog.normalizePlatform(it) }
                val fsNorm = p.fsSlug?.let { PlatformCatalog.normalizePlatform(it) }
                val nameNorm = p.name?.let { PlatformCatalog.normalizePlatform(it) }
                targetNorm == slugNorm || targetNorm == fsNorm || targetNorm == nameNorm ||
                    p.slug.equals(raw.trim(), ignoreCase = true) ||
                    p.fsSlug.equals(raw.trim(), ignoreCase = true)
            }?.id
        }

        val response = httpClient.get("$baseUrl/api/roms") {
            applyAuth(settings.rommUsername, settings.rommPassword, settings.rommApiToken)
            if (query.isNotBlank()) {
                parameter("search_term", query.trim())
            }
            if (platformId != null) {
                parameter("platform_ids", platformId)
            }
            parameter("limit", limit.coerceIn(1, 100))
            parameter("offset", 0)
        }
        if (response.status != HttpStatusCode.OK) {
            error("RomM /api/roms returned HTTP ${response.status.value}: ${response.bodyAsText().take(200)}")
        }

        val bodyText = response.bodyAsText()
        val dtos = decodeRomsResponse(bodyText)
        val platformLookup = platforms.associateBy { it.id }

        return dtos.map { dto ->
            val resolvedPlatform = dto.platformId?.let { platformLookup[it] }
            RommSearchResult(
                rommId = dto.id,
                title = dto.name?.takeIf { it.isNotBlank() } ?: dto.fsName ?: "ROM #${dto.id}",
                fileName = dto.fsName,
                platformSlug = dto.platformSlug ?: resolvedPlatform?.slug ?: resolvedPlatform?.fsSlug,
                platformName = dto.platformDisplayName ?: resolvedPlatform?.name,
                summary = dto.summary,
                sizeBytes = dto.fsSizeBytes,
                regions = dto.regions,
            )
        }
    }

    private suspend fun fetchPlatforms(
        baseUrl: String,
        username: String,
        password: String,
        apiToken: String,
    ): List<RommPlatformDto> {
        val response = httpClient.get("$baseUrl/api/platforms") {
            applyAuth(username, password, apiToken)
        }
        if (response.status != HttpStatusCode.OK) {
            error("RomM /api/platforms returned HTTP ${response.status.value}: ${response.bodyAsText().take(200)}")
        }
        val bodyText = response.bodyAsText()
        val element = json.parseToJsonElement(bodyText)
        return when (element) {
            is JsonArray -> json.decodeFromJsonElement(element)
            is JsonObject -> element["items"]?.let { json.decodeFromJsonElement<List<RommPlatformDto>>(it) } ?: emptyList()
            else -> emptyList()
        }
    }

    internal fun decodeRomsResponse(bodyText: String): List<RommRomDto> {
        val element = json.parseToJsonElement(bodyText)
        return when (element) {
            is JsonArray -> json.decodeFromJsonElement(element)
            is JsonObject -> {
                val items = element["items"] ?: element["results"] ?: return emptyList()
                json.decodeFromJsonElement(items)
            }
            else -> emptyList()
        }
    }

    private fun HttpRequestBuilder.applyAuth(
        username: String,
        password: String,
        apiToken: String,
    ) {
        if (apiToken.isNotBlank()) {
            header(HttpHeaders.Authorization, "Bearer ${apiToken.trim()}")
        } else if (username.isNotBlank() || password.isNotBlank()) {
            val encoded = Base64.getEncoder()
                .encodeToString("${username.trim()}:$password".toByteArray(Charsets.UTF_8))
            header(HttpHeaders.Authorization, "Basic $encoded")
        }
    }

    companion object {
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
                requestTimeoutMillis = 12_000
                connectTimeoutMillis = 8_000
                socketTimeoutMillis = 12_000
            }
        }
    }
}

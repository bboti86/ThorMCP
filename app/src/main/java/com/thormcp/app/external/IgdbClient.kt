package com.thormcp.app.external

import com.thormcp.app.indexer.PlatformCatalog
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

@Serializable
data class TwitchTokenResponse(
    @SerialName("access_token")
    val accessToken: String,
    @SerialName("expires_in")
    val expiresIn: Long = 3600L,
    @SerialName("token_type")
    val tokenType: String = "bearer",
)

@Serializable
data class IgdbPlatformDto(
    val id: Int = 0,
    val name: String = "",
    val abbreviation: String? = null,
)

@Serializable
data class IgdbGenreDto(
    val id: Int = 0,
    val name: String = "",
)

@Serializable
data class IgdbCompanyDto(
    val id: Int = 0,
    val name: String = "",
)

@Serializable
data class IgdbInvolvedCompanyDto(
    val id: Int = 0,
    val company: IgdbCompanyDto? = null,
    val developer: Boolean = false,
    val publisher: Boolean = false,
)

@Serializable
data class IgdbCoverDto(
    val id: Int = 0,
    val url: String? = null,
)

@Serializable
data class IgdbGameDto(
    val id: Long = 0L,
    val name: String = "",
    val summary: String? = null,
    @SerialName("first_release_date")
    val firstReleaseDate: Long? = null,
    @SerialName("total_rating")
    val totalRating: Double? = null,
    val genres: List<IgdbGenreDto> = emptyList(),
    val platforms: List<IgdbPlatformDto> = emptyList(),
    @SerialName("involved_companies")
    val involvedCompanies: List<IgdbInvolvedCompanyDto> = emptyList(),
    @SerialName("similar_games")
    val similarGames: List<Long> = emptyList(),
    val cover: IgdbCoverDto? = null,
    val url: String? = null,
)

@Serializable
data class IgdbGameResult(
    val igdbId: Long,
    val title: String,
    val summary: String?,
    val releaseDate: String?,
    val rating: Double?,
    val genres: List<String>,
    val platforms: List<String>,
    val platformIds: List<Int> = emptyList(),
    val developers: List<String>,
    val publishers: List<String>,
    val coverUrl: String?,
    val igdbUrl: String?,
)

class IgdbClient(
    private val httpClient: HttpClient = createDefaultClient(),
    private val timeProviderMs: () -> Long = { System.currentTimeMillis() },
) {
    private val tokenMutex = Mutex()
    private var cachedClientId: String? = null
    private var cachedClientSecret: String? = null
    private var cachedAccessToken: String? = null
    private var tokenExpiresAtMs: Long = 0L

    suspend fun testConnection(clientId: String, clientSecret: String): Result<String> = runCatching {
        require(clientId.isNotBlank() && clientSecret.isNotBlank()) {
            "IGDB Client ID and Client Secret are required."
        }
        invalidateToken()
        val token = getAccessToken(clientId.trim(), clientSecret.trim())
        val response = httpClient.post("https://api.igdb.com/v4/platforms") {
            header("Client-ID", clientId.trim())
            header("Authorization", "Bearer $token")
            contentType(ContentType.Text.Plain)
            setBody("fields id,name; limit 1;")
        }
        if (response.status != HttpStatusCode.OK) {
            error("IGDB returned HTTP ${response.status.value}: ${response.bodyAsText().take(200)}")
        }
        "Connected to IGDB API v4 (Twitch OAuth token verified)."
    }

    suspend fun searchGames(
        clientId: String,
        clientSecret: String,
        query: String,
        platform: String? = null,
        genre: String? = null,
        similarTo: String? = null,
        limit: Int = 15,
    ): List<IgdbGameResult> {
        require(clientId.isNotBlank() && clientSecret.isNotBlank()) {
            "IGDB API credentials are not configured in Settings."
        }
        val cleanId = clientId.trim()
        val cleanSecret = clientSecret.trim()
        val clampedLimit = limit.coerceIn(1, 50)

        val similarIds = if (!similarTo.isNullOrBlank()) {
            fetchSimilarGameIds(cleanId, cleanSecret, similarTo.trim())
        } else {
            emptyList()
        }
        if (!similarTo.isNullOrBlank() && similarIds.isEmpty()) {
            return emptyList()
        }

        val apicalypse = buildGamesQuery(
            query = query,
            platform = platform,
            genre = genre,
            similarIds = similarIds,
            limit = clampedLimit,
        )
        val dtos = executeGamesQuery(cleanId, cleanSecret, apicalypse)
        return dtos.map { it.toResult() }
    }

    private suspend fun fetchSimilarGameIds(
        clientId: String,
        clientSecret: String,
        title: String,
    ): List<Long> {
        val escaped = escapeApicalypseString(title)
        val body = """fields name,similar_games; search "$escaped"; where similar_games != null; limit 3;"""
        val matches = executeGamesQuery(clientId, clientSecret, body)
        return matches.flatMap { it.similarGames }.distinct().take(25)
    }

    internal fun buildGamesQuery(
        query: String,
        platform: String?,
        genre: String?,
        similarIds: List<Long>,
        limit: Int,
    ): String {
        val parts = mutableListOf(
            "fields id,name,summary,first_release_date,total_rating,genres.name,platforms.id,platforms.name,platforms.abbreviation,involved_companies.company.name,involved_companies.developer,involved_companies.publisher,cover.url,url;",
        )
        val trimmedQuery = query.trim()
        if (trimmedQuery.isNotEmpty() && similarIds.isEmpty()) {
            parts += """search "${escapeApicalypseString(trimmedQuery)}";"""
        }

        val whereClauses = mutableListOf<String>()
        if (similarIds.isNotEmpty()) {
            whereClauses += "id = (${similarIds.joinToString(",")})"
            if (trimmedQuery.isNotEmpty()) {
                whereClauses += """name ~ *"${escapeApicalypseString(trimmedQuery)}"*"""
            }
        } else {
            whereClauses += "version_parent = null"
        }

        val platformIds = PlatformCatalog.igdbPlatformIdsFor(platform)
        if (platformIds.isNotEmpty()) {
            whereClauses += "platforms = (${platformIds.joinToString(",")})"
        }
        if (!genre.isNullOrBlank()) {
            whereClauses += """genres.name ~ *"${escapeApicalypseString(genre.trim())}"*"""
        }

        if (whereClauses.isNotEmpty()) {
            parts += "where ${whereClauses.joinToString(" & ")};"
        }
        parts += "limit $limit;"
        return parts.joinToString(" ")
    }

    private suspend fun executeGamesQuery(
        clientId: String,
        clientSecret: String,
        apicalypseBody: String,
    ): List<IgdbGameDto> {
        var token = getAccessToken(clientId, clientSecret)
        var response = postGames(clientId, token, apicalypseBody)
        if (response.status == HttpStatusCode.Unauthorized) {
            invalidateToken()
            token = getAccessToken(clientId, clientSecret)
            response = postGames(clientId, token, apicalypseBody)
        }
        if (response.status != HttpStatusCode.OK) {
            error("IGDB request failed (${response.status.value}): ${response.bodyAsText().take(300)}")
        }
        return response.body()
    }

    private suspend fun postGames(clientId: String, accessToken: String, apicalypseBody: String) =
        httpClient.post("https://api.igdb.com/v4/games") {
            header("Client-ID", clientId)
            header("Authorization", "Bearer $accessToken")
            contentType(ContentType.Text.Plain)
            setBody(apicalypseBody)
        }

    private suspend fun getAccessToken(clientId: String, clientSecret: String): String = tokenMutex.withLock {
        val now = timeProviderMs()
        if (cachedAccessToken != null &&
            cachedClientId == clientId &&
            cachedClientSecret == clientSecret &&
            now < tokenExpiresAtMs - 300_000L
        ) {
            return cachedAccessToken!!
        }

        val response = httpClient.post("https://id.twitch.tv/oauth2/token") {
            parameter("client_id", clientId)
            parameter("client_secret", clientSecret)
            parameter("grant_type", "client_credentials")
        }
        if (response.status != HttpStatusCode.OK) {
            error("Twitch OAuth token request failed (${response.status.value}): ${response.bodyAsText().take(200)}")
        }
        val tokenResp: TwitchTokenResponse = response.body()
        cachedClientId = clientId
        cachedClientSecret = clientSecret
        cachedAccessToken = tokenResp.accessToken
        tokenExpiresAtMs = now + (tokenResp.expiresIn * 1000L)
        tokenResp.accessToken
    }

    private suspend fun invalidateToken() {
        tokenMutex.withLock {
            cachedAccessToken = null
            tokenExpiresAtMs = 0L
        }
    }

    private fun escapeApicalypseString(raw: String): String =
        raw.replace("\\", "\\\\").replace("\"", "\\\"")

    private fun IgdbGameDto.toResult(): IgdbGameResult {
        val dateStr = firstReleaseDate?.let { epochSec ->
            Instant.ofEpochSecond(epochSec)
                .atOffset(ZoneOffset.UTC)
                .toLocalDate()
                .format(DateTimeFormatter.ISO_LOCAL_DATE)
        }
        val devs = involvedCompanies.filter { it.developer }.mapNotNull { it.company?.name }.distinct()
        val pubs = involvedCompanies.filter { it.publisher }.mapNotNull { it.company?.name }.distinct()
        val coverUrlNormalized = cover?.url?.let { raw ->
            val withScheme = if (raw.startsWith("//")) "https:$raw" else raw
            withScheme.replace("t_thumb", "t_cover_big")
        }
        return IgdbGameResult(
            igdbId = id,
            title = name,
            summary = summary,
            releaseDate = dateStr,
            rating = totalRating,
            genres = genres.map { it.name }.filter { it.isNotBlank() },
            platforms = platforms.map { it.abbreviation?.takeIf { a -> a.isNotBlank() } ?: it.name }
                .filter { it.isNotBlank() },
            platformIds = platforms.map { it.id }.filter { it > 0 },
            developers = devs,
            publishers = pubs,
            coverUrl = coverUrlNormalized,
            igdbUrl = url,
        )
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
                requestTimeoutMillis = 15_000
                connectTimeoutMillis = 10_000
                socketTimeoutMillis = 15_000
            }
        }
    }
}

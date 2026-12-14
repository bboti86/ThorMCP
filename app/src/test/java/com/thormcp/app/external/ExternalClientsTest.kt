package com.thormcp.app.external

import com.thormcp.app.data.prefs.AppSettings
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalClientsTest {

    @Test
    fun `IgdbClient caches Twitch OAuth token and parses games`() = runTest {
        var oauthCalls = 0
        var igdbCalls = 0
        val engine = MockEngine { request ->
            when {
                request.url.host == "id.twitch.tv" -> {
                    oauthCalls++
                    respond(
                        content = """{"access_token":"tok_abc","expires_in":3600,"token_type":"bearer"}""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }
                request.url.host == "api.igdb.com" -> {
                    igdbCalls++
                    assertEquals("client_123", request.headers["Client-ID"])
                    assertEquals("Bearer tok_abc", request.headers["Authorization"])
                    respond(
                        content = """
                            [
                              {
                                "id": 1942,
                                "name": "Chrono Trigger",
                                "summary": "Classic JRPG",
                                "first_release_date": 794880000,
                                "total_rating": 95.5,
                                "genres": [{"id": 12, "name": "Role-playing (RPG)"}],
                                "platforms": [{"id": 19, "name": "Super Nintendo Entertainment System", "abbreviation": "SNES"}],
                                "involved_companies": [{"id": 1, "company": {"id": 2, "name": "Square"}, "developer": true, "publisher": true}],
                                "cover": {"id": 10, "url": "//images.igdb.com/igdb/image/upload/t_thumb/co1234.jpg"},
                                "url": "https://www.igdb.com/games/chrono-trigger"
                              }
                            ]
                        """.trimIndent(),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }
                else -> error("Unexpected host ${request.url.host}")
            }
        }

        val httpClient = HttpClient(engine) {
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true })
            }
        }
        val client = IgdbClient(httpClient = httpClient, timeProviderMs = { 1_000_000L })

        val first = client.searchGames("client_123", "secret_xyz", query = "Chrono Trigger", platform = "snes")
        val second = client.searchGames("client_123", "secret_xyz", query = "Chrono Trigger", platform = "snes")

        assertEquals(1, oauthCalls)
        assertEquals(2, igdbCalls)
        assertEquals(1, first.size)
        assertEquals(1, second.size)
        assertEquals("Chrono Trigger", first[0].title)
        assertEquals(listOf("SNES"), first[0].platforms)
        assertEquals(listOf("Square"), first[0].developers)
        assertTrue(first[0].coverUrl?.startsWith("https://") == true)
    }

    @Test
    fun `RommClient resolves platform filter and decodes paginated items`() = runTest {
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/platforms" -> respond(
                    content = """[{"id": 7, "slug": "ps2", "fs_slug": "ps2", "name": "PlayStation 2", "rom_count": 12}]""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                "/api/roms" -> {
                    assertEquals("7", request.url.parameters["platform_ids"])
                    assertEquals("Shadow", request.url.parameters["search_term"])
                    assertEquals("Bearer my_romm_token", request.headers[HttpHeaders.Authorization])
                    respond(
                        content = """
                            {
                              "items": [
                                {
                                  "id": 99,
                                  "name": "Shadow of the Colossus",
                                  "fs_name": "Shadow of the Colossus (USA).chd",
                                  "platform_id": 7,
                                  "platform_slug": "ps2",
                                  "fs_size_bytes": 1234567890
                                }
                              ],
                              "total": 1
                            }
                        """.trimIndent(),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }
                else -> error("Unexpected path ${request.url.encodedPath}")
            }
        }

        val httpClient = HttpClient(engine) {
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true })
            }
        }
        val rommClient = RommClient(httpClient = httpClient)
        val settings = AppSettings(
            rommBaseUrl = "http://192.168.1.10:8080",
            rommApiToken = "my_romm_token",
        )

        val roms = rommClient.searchRoms(settings, query = "Shadow", platform = "ps2")
        assertEquals(1, roms.size)
        assertEquals("Shadow of the Colossus", roms[0].title)
        assertEquals("ps2", roms[0].platformSlug)
    }
}

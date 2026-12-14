package com.thormcp.app.indexer

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.Reader
import java.io.StringReader

data class ScrapedMetadata(
    val romPath: String? = null,
    val title: String? = null,
    val platform: String? = null,
    val description: String? = null,
    val genre: String? = null,
    val releaseDate: String? = null,
    val developer: String? = null,
    val publisher: String? = null,
    val players: String? = null,
    val rating: Float? = null,
    val coverArtPath: String? = null,
    val manualPdfPath: String? = null,
    val lastPlayedTimestamp: Long? = null,
    val source: String = "gamelist.xml",
)

object GamelistXmlParser {

    fun parse(xmlContent: String, platformHint: String? = null): List<ScrapedMetadata> =
        parse(StringReader(xmlContent), platformHint)

    fun parse(reader: Reader, platformHint: String? = null): List<ScrapedMetadata> {
        val factory = XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = false
        }
        val parser = factory.newPullParser()
        parser.setInput(reader)

        val results = mutableListOf<ScrapedMetadata>()
        var inGame = false
        var currentTag: String? = null

        var path: String? = null
        var name: String? = null
        var desc: String? = null
        var image: String? = null
        var cover: String? = null
        var boxart: String? = null
        var thumbnail: String? = null
        var manual: String? = null
        var genre: String? = null
        var releaseDate: String? = null
        var developer: String? = null
        var publisher: String? = null
        var players: String? = null
        var rating: Float? = null
        var lastPlayed: Long? = null

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name?.lowercase()
                    if (tag == "game" || tag == "folder") {
                        if (tag == "game") {
                            inGame = true
                            path = null
                            name = null
                            desc = null
                            image = null
                            cover = null
                            boxart = null
                            thumbnail = null
                            manual = null
                            genre = null
                            releaseDate = null
                            developer = null
                            publisher = null
                            players = null
                            rating = null
                            lastPlayed = null
                        }
                    } else if (inGame) {
                        currentTag = tag
                    }
                }

                XmlPullParser.TEXT -> {
                    if (inGame && currentTag != null) {
                        val text = parser.text?.trim().orEmpty()
                        if (text.isNotEmpty()) {
                            when (currentTag) {
                                "path" -> path = text
                                "name", "title" -> name = text
                                "desc", "description" -> desc = text
                                "image" -> image = text
                                "cover" -> cover = text
                                "boxart" -> boxart = text
                                "thumbnail" -> thumbnail = text
                                "manual" -> manual = text
                                "genre" -> genre = text
                                "releasedate" -> releaseDate = normalizeReleaseDate(text)
                                "developer" -> developer = text
                                "publisher" -> publisher = text
                                "players" -> players = text
                                "rating" -> rating = text.toFloatOrNull()
                                "lastplayed" -> lastPlayed = parseEsTimestamp(text)
                            }
                        }
                    }
                }

                XmlPullParser.END_TAG -> {
                    val tag = parser.name?.lowercase()
                    if (tag == "game" && inGame) {
                        val art = boxart ?: cover ?: image ?: thumbnail
                        if (!path.isNullOrBlank() || !name.isNullOrBlank()) {
                            results += ScrapedMetadata(
                                romPath = path,
                                title = name,
                                platform = platformHint,
                                description = desc,
                                genre = genre,
                                releaseDate = releaseDate,
                                developer = developer,
                                publisher = publisher,
                                players = players,
                                rating = rating,
                                coverArtPath = art,
                                manualPdfPath = manual,
                                lastPlayedTimestamp = lastPlayed,
                                source = "gamelist.xml",
                            )
                        }
                        inGame = false
                        currentTag = null
                    } else {
                        currentTag = null
                    }
                }
            }
            eventType = parser.next()
        }
        return results
    }

    internal fun normalizeReleaseDate(raw: String): String {
        val trimmed = raw.trim()
        // EmulationStation format: 19911121T000000
        if (trimmed.length >= 8 && trimmed.take(8).all { it.isDigit() }) {
            val year = trimmed.substring(0, 4)
            val month = trimmed.substring(4, 6)
            val day = trimmed.substring(6, 8)
            return "$year-$month-$day"
        }
        return trimmed
    }

    internal fun parseEsTimestamp(raw: String): Long? {
        val trimmed = raw.trim()
        if (trimmed.length < 8 || !trimmed.take(8).all { it.isDigit() }) return null
        return runCatching {
            val format = if (trimmed.contains('T')) {
                java.time.LocalDateTime.parse(
                    trimmed.take(15),
                    java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss"),
                )
            } else {
                java.time.LocalDate.parse(
                    trimmed.take(8),
                    java.time.format.DateTimeFormatter.BASIC_ISO_DATE,
                ).atStartOfDay()
            }
            format.toInstant(java.time.ZoneOffset.UTC).toEpochMilli()
        }.getOrNull()
    }
}

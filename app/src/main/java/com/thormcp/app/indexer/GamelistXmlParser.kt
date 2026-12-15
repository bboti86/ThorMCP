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

    fun parse(
        xmlContent: String,
        platformHint: String? = null,
        sourceLabel: String = "gamelist.xml",
    ): List<ScrapedMetadata> = parse(StringReader(xmlContent), platformHint, sourceLabel)

    fun parse(
        reader: Reader,
        platformHint: String? = null,
        sourceLabel: String = "gamelist.xml",
    ): List<ScrapedMetadata> {
        val factory = XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = false
        }
        val parser = factory.newPullParser()
        parser.setInput(reader)

        val results = mutableListOf<ScrapedMetadata>()
        var inGame = false
        var currentTag: String? = null
        val textBuffer = StringBuilder()

        var path: String? = null
        var name: String? = null
        var xmlPlatform: String? = null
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
                            currentTag = null
                            textBuffer.setLength(0)
                            path = null
                            name = null
                            xmlPlatform = null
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
                        textBuffer.setLength(0)
                    }
                }

                XmlPullParser.TEXT -> {
                    if (inGame && currentTag != null) {
                        parser.text?.let { textBuffer.append(it) }
                    }
                }

                XmlPullParser.END_TAG -> {
                    val tag = parser.name?.lowercase()
                    if (tag == "game" && inGame) {
                        val art = boxart ?: cover ?: image ?: thumbnail
                        val resolvedPlatform = xmlPlatform ?: platformHint
                        if (!path.isNullOrBlank() || !name.isNullOrBlank()) {
                            results += ScrapedMetadata(
                                romPath = path,
                                title = name,
                                platform = resolvedPlatform,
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
                                source = sourceLabel,
                            )
                        }
                        inGame = false
                        currentTag = null
                        textBuffer.setLength(0)
                    } else if (inGame && tag == currentTag) {
                        val text = textBuffer.toString().trim()
                        if (text.isNotEmpty()) {
                            when (tag) {
                                "path", "applicationpath" -> path = text.replace('\\', '/')
                                "name", "title" -> name = text
                                "platform" -> xmlPlatform = PlatformCatalog.normalizePlatform(text)
                                    .takeIf { it != "unknown" }
                                "desc", "description", "notes" -> desc = text
                                "image" -> image = text
                                "cover" -> cover = text
                                "boxart" -> boxart = text
                                "thumbnail" -> thumbnail = text
                                "manual" -> manual = text
                                "genre" -> genre = text
                                "releasedate" -> releaseDate = normalizeReleaseDate(text)
                                "developer" -> developer = text
                                "publisher" -> publisher = text
                                "players", "maxplayers" -> players = text
                                "rating", "communitystarrating" -> rating = text.toFloatOrNull()
                                "lastplayed", "lastplayeddate" -> lastPlayed = parseEsTimestamp(text)
                            }
                        }
                        currentTag = null
                        textBuffer.setLength(0)
                    } else {
                        currentTag = null
                        textBuffer.setLength(0)
                    }
                }
            }
            eventType = parser.next()
        }
        return results
    }

    internal fun normalizeReleaseDate(raw: String): String {
        val trimmed = raw.trim()
        // ISO date/datetime e.g. 1995-03-11T00:00:00-05:00
        if (trimmed.length >= 10 &&
            trimmed[4] == '-' &&
            trimmed[7] == '-' &&
            trimmed.substring(0, 4).all { it.isDigit() }
        ) {
            return trimmed.substring(0, 10)
        }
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
        if (trimmed.length >= 10 && trimmed[4] == '-' && trimmed[7] == '-') {
            val isoParsed = runCatching {
                java.time.OffsetDateTime.parse(trimmed).toInstant().toEpochMilli()
            }.getOrNull() ?: runCatching {
                java.time.LocalDateTime.parse(trimmed.take(19))
                    .toInstant(java.time.ZoneOffset.UTC)
                    .toEpochMilli()
            }.getOrNull() ?: runCatching {
                java.time.LocalDate.parse(trimmed.take(10))
                    .atStartOfDay()
                    .toInstant(java.time.ZoneOffset.UTC)
                    .toEpochMilli()
            }.getOrNull()
            if (isoParsed != null) return isoParsed
        }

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

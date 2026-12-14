package com.thormcp.app.indexer

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonPrimitive

object JsonMetadataParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parse(content: String, platformHint: String? = null, sourceLabel: String = "json"): List<ScrapedMetadata> {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return emptyList()

        val root = runCatching { json.parseToJsonElement(trimmed) }.getOrNull() ?: return emptyList()
        return when (root) {
            is JsonArray -> root.mapNotNull { (it as? JsonObject)?.toMetadata(platformHint, sourceLabel) }
            is JsonObject -> {
                val listElement = root["games"] ?: root["items"] ?: root["roms"] ?: root["entries"]
                when {
                    listElement is JsonArray -> {
                        listElement.mapNotNull { (it as? JsonObject)?.toMetadata(platformHint, sourceLabel) }
                    }
                    looksLikeSingleGame(root) -> {
                        listOfNotNull(root.toMetadata(platformHint, sourceLabel))
                    }
                    else -> {
                        // Map keyed by filename or romPath
                        root.entries.mapNotNull { (key, value) ->
                            val obj = value as? JsonObject ?: return@mapNotNull null
                            obj.toMetadata(platformHint, sourceLabel, fallbackPath = key)
                        }
                    }
                }
            }
            else -> emptyList()
        }
    }

    private fun looksLikeSingleGame(obj: JsonObject): Boolean {
        val markerKeys = setOf("title", "name", "romPath", "rom_path", "path", "file", "filename", "description", "desc")
        return obj.keys.any { it in markerKeys }
    }

    private fun JsonObject.toMetadata(
        platformHint: String?,
        sourceLabel: String,
        fallbackPath: String? = null,
    ): ScrapedMetadata? {
        val romPath = firstString("romPath", "rom_path", "path", "file", "filename", "rom") ?: fallbackPath
        val title = firstString("title", "name", "gameName", "game_name")
        if (romPath.isNullOrBlank() && title.isNullOrBlank()) return null

        val rawPlatform = firstString("platform", "system", "console") ?: platformHint
        return ScrapedMetadata(
            romPath = romPath,
            title = title,
            platform = rawPlatform?.let { PlatformCatalog.normalizePlatform(it) },
            description = firstString("description", "desc", "summary", "synopsis"),
            genre = firstStringOrJoined("genre", "genres"),
            releaseDate = firstString("releaseDate", "release_date", "releasedate", "year"),
            developer = firstStringOrJoined("developer", "developers"),
            publisher = firstStringOrJoined("publisher", "publishers"),
            players = firstString("players", "maxPlayers"),
            rating = firstFloat("rating", "score"),
            coverArtPath = firstString("coverArtPath", "cover_art_path", "cover", "boxart", "image", "thumbnail"),
            manualPdfPath = firstString("manualPdfPath", "manual_pdf_path", "manual", "manualPath"),
            source = sourceLabel,
        )
    }

    private fun JsonObject.firstString(vararg keys: String): String? {
        for (key in keys) {
            val el = this[key] ?: continue
            if (el is JsonPrimitive && el.isString) {
                val value = el.content.trim()
                if (value.isNotEmpty()) return value
            }
            if (el is JsonPrimitive && !el.isString) {
                val value = el.content.trim()
                if (value.isNotEmpty() && value != "null") return value
            }
        }
        return null
    }

    private fun JsonObject.firstStringOrJoined(vararg keys: String): String? {
        for (key in keys) {
            val el: JsonElement = this[key] ?: continue
            when (el) {
                is JsonPrimitive -> {
                    val v = el.content.trim()
                    if (v.isNotEmpty() && v != "null") return v
                }
                is JsonArray -> {
                    val joined = el.mapNotNull { it.jsonPrimitive.content.trim().takeIf { s -> s.isNotEmpty() } }
                        .joinToString(", ")
                    if (joined.isNotEmpty()) return joined
                }
                else -> Unit
            }
        }
        return null
    }

    private fun JsonObject.firstFloat(vararg keys: String): Float? {
        for (key in keys) {
            val prim = this[key] as? JsonPrimitive ?: continue
            prim.floatOrNull?.let { return it }
        }
        return null
    }
}

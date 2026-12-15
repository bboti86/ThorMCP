package com.thormcp.app.indexer

object PegasusMetadataParser {

    private val artPriority = mapOf(
        "boxfront" to 5,
        "cover" to 4,
        "poster" to 3,
        "tile" to 2,
        "screenshot" to 1,
    )

    private class MutableGameBlock(
        var title: String? = null,
        var platform: String? = null,
        var romPath: String? = null,
        val descriptionLines: MutableList<String> = mutableListOf(),
        var genre: String? = null,
        var developer: String? = null,
        var publisher: String? = null,
        var releaseDate: String? = null,
        var players: String? = null,
        var rating: Float? = null,
        var bestArtPriority: Int = -1,
        var coverArtPath: String? = null,
        var manualPdfPath: String? = null,
    ) {
        fun updateArt(kind: String, path: String) {
            val priority = artPriority[kind] ?: return
            if (path.isNotBlank() && priority > bestArtPriority) {
                bestArtPriority = priority
                coverArtPath = path
            }
        }

        fun toMetadata(sourceLabel: String): ScrapedMetadata? {
            if (title.isNullOrBlank() && romPath.isNullOrBlank()) return null
            val description = descriptionLines
                .joinToString("\n")
                .trim()
                .takeIf { it.isNotEmpty() }
            return ScrapedMetadata(
                romPath = romPath,
                title = title,
                platform = platform,
                description = description,
                genre = genre,
                releaseDate = releaseDate,
                developer = developer,
                publisher = publisher,
                players = players,
                rating = rating,
                coverArtPath = coverArtPath,
                manualPdfPath = manualPdfPath,
                source = sourceLabel,
            )
        }
    }

    fun parse(
        content: String,
        platformHint: String? = null,
        sourceLabel: String = "metadata.pegasus.txt",
    ): List<ScrapedMetadata> {
        if (content.isBlank()) return emptyList()

        val results = mutableListOf<ScrapedMetadata>()
        var currentCollectionPlatform: String? = platformHint
        var currentGame: MutableGameBlock? = null
        var activeMultilineKey: String? = null

        fun flushCurrentGame() {
            currentGame?.toMetadata(sourceLabel)?.let { results += it }
            currentGame = null
            activeMultilineKey = null
        }

        for (rawLine in content.lineSequence()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                if (trimmed.isEmpty() && activeMultilineKey == "description") {
                    activeMultilineKey = null
                }
                continue
            }

            val isIndented = rawLine.first().isWhitespace()
            if (isIndented && activeMultilineKey != null) {
                val game = currentGame ?: continue
                when (activeMultilineKey) {
                    "description" -> {
                        if (trimmed == ".") {
                            game.descriptionLines += ""
                        } else {
                            game.descriptionLines += trimmed
                        }
                    }
                    "files" -> {
                        if (game.romPath.isNullOrBlank()) {
                            game.romPath = trimmed
                        }
                    }
                    "genres" -> {
                        game.genre = appendCommaValue(game.genre, trimmed)
                    }
                    "developers" -> {
                        game.developer = appendCommaValue(game.developer, trimmed)
                    }
                    "publishers" -> {
                        game.publisher = appendCommaValue(game.publisher, trimmed)
                    }
                }
                continue
            }

            val colonIdx = rawLine.indexOf(':')
            if (colonIdx <= 0) {
                activeMultilineKey = null
                continue
            }

            val key = rawLine.substring(0, colonIdx).trim().lowercase()
            val value = rawLine.substring(colonIdx + 1).trim()
            activeMultilineKey = null

            when (key) {
                "collection" -> {
                    flushCurrentGame()
                    val inferred = PlatformCatalog.findBySlugOrAlias(value)?.slug
                    currentCollectionPlatform = platformHint ?: inferred ?: currentCollectionPlatform
                }
                "game" -> {
                    flushCurrentGame()
                    currentGame = MutableGameBlock(
                        title = value.takeIf { it.isNotEmpty() },
                        platform = currentCollectionPlatform,
                    )
                }
                else -> {
                    val game = currentGame ?: continue
                    when (key) {
                        "file" -> if (value.isNotEmpty()) game.romPath = value
                        "files" -> {
                            if (value.isNotEmpty() && game.romPath.isNullOrBlank()) {
                                game.romPath = value
                            }
                            activeMultilineKey = "files"
                        }
                        "description", "summary" -> {
                            if (value.isNotEmpty()) {
                                game.descriptionLines += value
                            }
                            activeMultilineKey = "description"
                        }
                        "genre", "genres" -> {
                            if (value.isNotEmpty()) {
                                game.genre = appendCommaValue(game.genre, value)
                            }
                            activeMultilineKey = "genres"
                        }
                        "developer", "developers" -> {
                            if (value.isNotEmpty()) {
                                game.developer = appendCommaValue(game.developer, value)
                            }
                            activeMultilineKey = "developers"
                        }
                        "publisher", "publishers" -> {
                            if (value.isNotEmpty()) {
                                game.publisher = appendCommaValue(game.publisher, value)
                            }
                            activeMultilineKey = "publishers"
                        }
                        "release" -> if (value.isNotEmpty()) game.releaseDate = value
                        "players" -> if (value.isNotEmpty()) game.players = value
                        "rating" -> parseRating(value)?.let { game.rating = it }
                        "assets.boxfront" -> game.updateArt("boxfront", value)
                        "assets.cover" -> game.updateArt("cover", value)
                        "assets.poster" -> game.updateArt("poster", value)
                        "assets.tile" -> game.updateArt("tile", value)
                        "assets.screenshot" -> game.updateArt("screenshot", value)
                        "assets.manual" -> if (value.isNotEmpty()) game.manualPdfPath = value
                    }
                }
            }
        }

        flushCurrentGame()
        return results
    }

    private fun appendCommaValue(existing: String?, addition: String): String {
        val clean = addition.trim()
        if (clean.isEmpty()) return existing.orEmpty()
        if (existing.isNullOrBlank()) return clean
        val existingParts = existing.split(',').map { it.trim().lowercase() }
        return if (clean.lowercase() in existingParts) existing else "$existing, $clean"
    }

    private fun parseRating(raw: String): Float? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.endsWith("%")) {
            val pct = trimmed.removeSuffix("%").trim().toFloatOrNull() ?: return null
            return (pct / 100f).coerceIn(0f, 1f)
        }
        val num = trimmed.toFloatOrNull() ?: return null
        return if (num > 1f) (num / 100f).coerceIn(0f, 1f) else num.coerceIn(0f, 1f)
    }
}

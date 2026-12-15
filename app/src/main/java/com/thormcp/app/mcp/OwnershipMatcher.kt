package com.thormcp.app.mcp

import com.thormcp.app.data.db.OwnedTitleInfo
import com.thormcp.app.external.IgdbGameResult
import com.thormcp.app.external.RommSearchResult
import com.thormcp.app.indexer.PlatformCatalog
import com.thormcp.app.indexer.RomFilenameNormalizer

object OwnershipMatcher {

    private val ARTICLES = setOf("the", "a", "an")

    fun canonicalTokenSet(title: String): Set<String> {
        val tokens = RomFilenameNormalizer.normalizeForMatching(title)
            .split(' ')
            .filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return emptySet()
        val withoutArticles = tokens.filterNotTo(linkedSetOf()) { it in ARTICLES }
        return if (withoutArticles.isNotEmpty()) withoutArticles else tokens.toCollection(linkedSetOf())
    }

    fun normalizeExternalPlatform(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        return PlatformCatalog.findBySlugOrAlias(trimmed)?.slug ?: trimmed.lowercase()
    }

    class OwnedLibraryIndex(rows: List<OwnedTitleInfo>) {
        private val byExactNorm = HashMap<String, MutableList<OwnedTitleInfo>>()
        private val byTokenSet = HashMap<Set<String>, MutableList<OwnedTitleInfo>>()

        init {
            for (row in rows) {
                val norm = row.normalizedTitle.trim().lowercase()
                if (norm.isNotEmpty()) {
                    byExactNorm.getOrPut(norm) { mutableListOf() }.add(row)
                    val tokens = canonicalTokenSet(norm)
                    if (tokens.size >= 2) {
                        byTokenSet.getOrPut(tokens) { mutableListOf() }.add(row)
                    }
                }
            }
        }

        fun findTitleMatches(title: String): List<OwnedTitleInfo> {
            val norm = RomFilenameNormalizer.normalizeForMatching(title)
            if (norm.isEmpty()) return emptyList()
            val matches = linkedSetOf<OwnedTitleInfo>()
            byExactNorm[norm]?.let { matches += it }
            val tokens = canonicalTokenSet(title)
            if (tokens.size >= 2) {
                byTokenSet[tokens]?.let { matches += it }
            }
            return matches.toList()
        }
    }

    fun matchLocalForIgdb(
        igdbGame: IgdbGameResult,
        ownedIndex: OwnedLibraryIndex,
    ): List<OwnedTitleInfo> {
        val titleMatches = ownedIndex.findTitleMatches(igdbGame.title)
        if (titleMatches.isEmpty()) return emptyList()

        val externalPlatforms = PlatformCatalog.normalizeIgdbPlatforms(
            platformIds = igdbGame.platformIds,
            platformNames = igdbGame.platforms,
        )
        if (externalPlatforms.isEmpty()) return titleMatches

        return titleMatches.filter { local ->
            PlatformCatalog.normalizePlatform(local.platform) in externalPlatforms
        }
    }

    fun matchRommForIgdb(
        igdbGame: IgdbGameResult,
        rommResults: List<RommSearchResult>,
    ): List<RommSearchResult> {
        if (rommResults.isEmpty()) return emptyList()
        val targetNorm = RomFilenameNormalizer.normalizeForMatching(igdbGame.title)
        if (targetNorm.isEmpty()) return emptyList()
        val targetTokens = canonicalTokenSet(igdbGame.title)
        val externalPlatforms = PlatformCatalog.normalizeIgdbPlatforms(
            platformIds = igdbGame.platformIds,
            platformNames = igdbGame.platforms,
        )

        return rommResults.filter { rom ->
            val romNorm = RomFilenameNormalizer.normalizeForMatching(rom.title)
            val titleMatches = romNorm == targetNorm ||
                (targetTokens.size >= 2 && canonicalTokenSet(rom.title) == targetTokens)
            if (!titleMatches) return@filter false

            if (externalPlatforms.isEmpty()) return@filter true
            val romPlatform = normalizeExternalPlatform(rom.platformSlug ?: rom.platformName)
                ?: return@filter true
            romPlatform in externalPlatforms
        }
    }

    fun matchLocalForRomm(
        rom: RommSearchResult,
        ownedIndex: OwnedLibraryIndex,
    ): List<OwnedTitleInfo> {
        val titleMatches = ownedIndex.findTitleMatches(rom.title)
        if (titleMatches.isEmpty()) return emptyList()

        val romPlatform = normalizeExternalPlatform(rom.platformSlug ?: rom.platformName)
            ?: return titleMatches
        return titleMatches.filter { local ->
            PlatformCatalog.normalizePlatform(local.platform) == romPlatform
        }
    }
}

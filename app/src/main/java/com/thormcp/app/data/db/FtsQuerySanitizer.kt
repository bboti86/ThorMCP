package com.thormcp.app.data.db

object FtsQuerySanitizer {

    private val NON_TOKEN_CHARS = Regex("[^\\p{L}\\p{N}]+")
    private val FTS_RESERVED_KEYWORDS = setOf("AND", "OR", "NOT", "NEAR")

    fun toPrefixMatchQuery(rawQuery: String?): String? {
        if (rawQuery.isNullOrBlank()) return null
        val tokens = rawQuery
            .trim()
            .split(NON_TOKEN_CHARS)
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() && it.uppercase() !in FTS_RESERVED_KEYWORDS }
            .distinct()
            .take(12)

        if (tokens.isEmpty()) return null
        return tokens.joinToString(separator = " ") { "$it*" }
    }
}

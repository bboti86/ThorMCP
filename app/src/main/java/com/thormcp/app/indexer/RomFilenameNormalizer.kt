package com.thormcp.app.indexer

object RomFilenameNormalizer {

    private val COMPOUND_EXTENSIONS = listOf(
        ".nkit.iso",
        ".nkit.gcz",
        ".p8.png",
        ".tar.gz",
    )

    private val SAVE_SUFFIX_REGEX = Regex(
        pattern = """(?:\.(?:srm|sav|state\d*|auto|mcd|ps2|dsv|raw|gci|eep|fla|sra|mpk|ppst|sta|bak|rtc))+$""",
        option = RegexOption.IGNORE_CASE,
    )

    private val PAREN_TAG_REGEX = Regex("""\s*\([^)]*\)""")
    private val BRACKET_TAG_REGEX = Regex("""\s*\[[^\]]*\]""")
    private val BRACE_TAG_REGEX = Regex("""\s*\{[^}]*\}""")
    private val DECRYPTED_SUFFIX_REGEX = Regex("""(?:\s*[-–—]\s*|\s+)decrypted$""", RegexOption.IGNORE_CASE)
    private val MULTI_SPACE_REGEX = Regex("""\s{2,}""")
    private val LEADING_ARTICLES_REGEX = Regex("""^(the|a|an)\s+""", RegexOption.IGNORE_CASE)
    private val NON_ALNUM_REGEX = Regex("""[^a-z0-9\s]""")

    fun stripExtension(fileName: String): String {
        val lower = fileName.lowercase()
        for (ext in COMPOUND_EXTENSIONS) {
            if (lower.endsWith(ext)) {
                return fileName.dropLast(ext.length)
            }
        }
        val dot = fileName.lastIndexOf('.')
        return if (dot > 0) fileName.substring(0, dot) else fileName
    }

    fun cleanDisplayTitle(fileNameOrStem: String): String {
        val stem = stripExtension(fileNameOrStem)
        return stem
            .replace('_', ' ')
            .replace(PAREN_TAG_REGEX, "")
            .replace(BRACKET_TAG_REGEX, "")
            .replace(BRACE_TAG_REGEX, "")
            .trim()
            .replace(DECRYPTED_SUFFIX_REGEX, "")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
            .ifEmpty { stem.trim() }
    }

    fun normalizeForMatching(title: String): String {
        val stripped = cleanDisplayTitle(title)
            .lowercase()
            .replace("&", " and ")
            .replace(NON_ALNUM_REGEX, " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
        return stripped.replace(LEADING_ARTICLES_REGEX, "").trim()
    }

    fun normalizeSaveKey(fileName: String): String {
        var current = fileName.trim()
        // Strip known chained save extensions such as Game.srm.bak or Game.iso.state0
        var previous: String
        do {
            previous = current
            current = current.replace(SAVE_SUFFIX_REGEX, "")
        } while (current != previous)
        val stem = stripExtension(current)
        return normalizeForMatching(stem)
    }
}

package com.thormcp.app.indexer

import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

object ParamSfoParser {

    private const val SFO_MAGIC = 0x46535000 // "\u0000PSF" in little-endian
    private val MULTI_SPACE_REGEX = Regex("""\s+""")

    fun parseTitle(file: File): String? {
        if (!file.exists() || !file.isFile) return null
        val len = file.length()
        if (len < 20L) return null
        val toRead = minOf(len, 65_536L).toInt()
        val bytes = runCatching {
            FileInputStream(file).use { input ->
                val buf = ByteArray(toRead)
                var read = 0
                while (read < toRead) {
                    val n = input.read(buf, read, toRead - read)
                    if (n <= 0) break
                    read += n
                }
                if (read == toRead) buf else buf.copyOf(read)
            }
        }.getOrNull() ?: return null
        return parseTitle(bytes, 0)
    }

    fun parseTitle(bytes: ByteArray, startOffset: Int = 0): String? {
        if (startOffset < 0 || bytes.size - startOffset < 20) return null
        val buf = ByteBuffer.wrap(bytes, startOffset, bytes.size - startOffset).order(ByteOrder.LITTLE_ENDIAN)
        val magic = buf.getInt(startOffset)
        if (magic != SFO_MAGIC) return null

        val keyTableRel = buf.getInt(startOffset + 8)
        val dataTableRel = buf.getInt(startOffset + 12)
        val entryCount = buf.getInt(startOffset + 16)

        if (entryCount !in 1..256) return null
        if (keyTableRel < 20 || dataTableRel < keyTableRel) return null

        val indexTableStart = startOffset + 20
        val indexTableEnd = indexTableStart + entryCount * 16
        val keyTableAbs = startOffset + keyTableRel
        val dataTableAbs = startOffset + dataTableRel
        if (indexTableEnd > keyTableAbs || dataTableAbs > bytes.size) return null

        var title: String? = null
        var sTitle: String? = null

        for (i in 0 until entryCount) {
            val entryPos = indexTableStart + i * 16
            val keyOffset = buf.getShort(entryPos).toInt() and 0xFFFF
            val dataLen = buf.getInt(entryPos + 4)
            val dataMaxLen = buf.getInt(entryPos + 8)
            val dataOffset = buf.getInt(entryPos + 12)

            if (dataLen <= 0 || dataMaxLen <= 0 || dataOffset < 0) continue

            val keyAbs = keyTableAbs + keyOffset
            if (keyAbs < keyTableAbs || keyAbs >= dataTableAbs) continue
            val key = readNullTerminatedAscii(bytes, keyAbs, dataTableAbs)
            if (key != "TITLE" && key != "STITLE") continue

            val valStart = dataTableAbs + dataOffset
            if (valStart < dataTableAbs || valStart >= bytes.size) continue
            val maxReadable = minOf(dataLen, dataMaxLen, bytes.size - valStart)
            if (maxReadable <= 0) continue

            val raw = readNullTerminatedUtf8(bytes, valStart, valStart + maxReadable)
                .replace(MULTI_SPACE_REGEX, " ")
                .trim()
            if (raw.isEmpty()) continue

            if (key == "TITLE") {
                title = raw
                break
            } else if (sTitle == null) {
                sTitle = raw
            }
        }

        return title ?: sTitle
    }

    private fun readNullTerminatedAscii(bytes: ByteArray, start: Int, limit: Int): String {
        var end = start
        while (end < limit && bytes[end].toInt() != 0) end++
        return String(bytes, start, end - start, Charsets.US_ASCII)
    }

    private fun readNullTerminatedUtf8(bytes: ByteArray, start: Int, limit: Int): String {
        var end = start
        while (end < limit && bytes[end].toInt() != 0) end++
        return String(bytes, start, end - start, Charsets.UTF_8)
    }
}

object Ps3PkgParser {

    private val PKG_MAGIC = byteArrayOf(0x7F, 0x50, 0x4B, 0x47)
    private val PLAINTEXT_SFO_HEADER = byteArrayOf(0x00, 0x50, 0x53, 0x46, 0x01, 0x01, 0x00, 0x00)
    private val OPAQUE_CDN_REGEX = Regex("""^[A-Za-z0-9_-]{36,}$""")
    private val CONTENT_ID_REGEX = Regex("""^[A-Za-z0-9]{6}-([A-Za-z0-9]+)_\d+-([A-Za-z0-9_.-]+)$""")
    private val CONTENT_LABEL_TRAILING_PAD_REGEX = Regex("""(?:_+|0{4,}\d?)$""")

    fun isOpaqueCdnFilename(fileName: String): Boolean {
        val stem = fileName.removeSuffix(".pkg").removeSuffix(".PKG")
        return OPAQUE_CDN_REGEX.matches(stem)
    }

    fun extractTitle(file: File): String? {
        if (!file.exists() || !file.isFile || file.length() < 0x54L) return null
        val toRead = minOf(file.length(), 262_144L).toInt()
        val buf = runCatching {
            FileInputStream(file).use { input ->
                val data = ByteArray(toRead)
                var read = 0
                while (read < toRead) {
                    val n = input.read(data, read, toRead - read)
                    if (n <= 0) break
                    read += n
                }
                if (read == toRead) data else data.copyOf(read)
            }
        }.getOrNull() ?: return null

        if (buf.size < 4 || !matchesBytes(buf, 0, PKG_MAGIC)) return null

        // 1. Check for plaintext embedded PARAM.SFO header inside the initial PKG region
        val sfoOffset = findSubarray(buf, PLAINTEXT_SFO_HEADER, startFrom = 0x80)
        if (sfoOffset >= 0) {
            ParamSfoParser.parseTitle(buf, sfoOffset)?.takeIf { it.isNotBlank() }?.let { return it }
        }

        // 2. For opaque PSN CDN filenames (e.g. 61kG89J3Kla...pkg), fall back to plaintext PKG Content ID at 0x30
        if (isOpaqueCdnFilename(file.name) && buf.size >= 0x54) {
            var end = 0x30
            val maxEnd = minOf(0x54, buf.size)
            while (end < maxEnd && buf[end].toInt() != 0) end++
            val contentId = String(buf, 0x30, end - 0x30, Charsets.US_ASCII)
                .trim()
                .takeIf { cid -> cid.isNotEmpty() && cid.all { ch -> ch.code in 0x20..0x7E } }
                ?: return null
            return formatContentIdTitle(contentId)
        }

        return null
    }

    internal fun formatContentIdTitle(contentId: String): String {
        val match = CONTENT_ID_REGEX.matchEntire(contentId) ?: return contentId
        val productCode = match.groupValues[1]
        val rawLabel = match.groupValues[2]
        val cleanedLabel = rawLabel
            .replace(CONTENT_LABEL_TRAILING_PAD_REGEX, "")
            .replace('_', ' ')
            .trim()
        return if (cleanedLabel.isNotBlank()) {
            "$cleanedLabel [$productCode]"
        } else {
            contentId
        }
    }

    private fun matchesBytes(haystack: ByteArray, offset: Int, needle: ByteArray): Boolean {
        if (offset < 0 || offset + needle.size > haystack.size) return false
        for (i in needle.indices) {
            if (haystack[offset + i] != needle[i]) return false
        }
        return true
    }

    private fun findSubarray(haystack: ByteArray, needle: ByteArray, startFrom: Int): Int {
        val limit = haystack.size - needle.size
        if (limit < startFrom) return -1
        for (i in startFrom..limit) {
            if (matchesBytes(haystack, i, needle)) return i
        }
        return -1
    }
}

object WiiUMetaXmlParser {

    private val LONGNAME_REGEX = Regex(
        pattern = """<longname_en(?:\s[^>]*)?>\s*(?:<!\[CDATA\[(.*?)\]\]>|([^<]*))\s*</longname_en>""",
        options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val SHORTNAME_REGEX = Regex(
        pattern = """<shortname_en(?:\s[^>]*)?>\s*(?:<!\[CDATA\[(.*?)\]\]>|([^<]*))\s*</shortname_en>""",
        options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val TITLE_ID_REGEX = Regex(
        pattern = """<title_id(?:\s[^>]*)?>\s*([0-9a-fA-F]{16})\s*</title_id>""",
        option = RegexOption.IGNORE_CASE,
    )
    private val UPDATE_DLC_FOLDER_REGEX = Regex(
        pattern = """(?:[\[(](?:update|upd|dlc)\b|0005000[ecEC])""",
        option = RegexOption.IGNORE_CASE,
    )
    private val MULTI_SPACE_REGEX = Regex("""\s+""")

    fun parseTitle(metaXmlFile: File): String? {
        if (!metaXmlFile.exists() || !metaXmlFile.isFile) return null
        val text = runCatching { metaXmlFile.readText() }.getOrNull() ?: return null
        val raw = extractTag(LONGNAME_REGEX, text) ?: extractTag(SHORTNAME_REGEX, text) ?: return null
        return unescapeXml(raw)
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
            .takeIf { it.isNotEmpty() }
    }

    fun isUpdateOrDlcFolder(dirName: String, metaXmlFile: File?): Boolean {
        if (UPDATE_DLC_FOLDER_REGEX.containsMatchIn(dirName)) return true
        if (metaXmlFile != null && metaXmlFile.exists() && metaXmlFile.isFile) {
            val text = runCatching { metaXmlFile.readText() }.getOrNull()
            val titleId = text?.let { TITLE_ID_REGEX.find(it)?.groupValues?.get(1) }
            if (titleId != null && (titleId.startsWith("0005000e", ignoreCase = true) || titleId.startsWith("0005000c", ignoreCase = true))) {
                return true
            }
        }
        return false
    }

    private fun extractTag(regex: Regex, text: String): String? {
        val m = regex.find(text) ?: return null
        return m.groupValues[1].ifEmpty { m.groupValues[2] }.takeIf { it.isNotBlank() }
    }

    private fun unescapeXml(raw: String): String = raw
        .replace("&amp;", "&")
        .replace("&apos;", "'")
        .replace("&#39;", "'")
        .replace("&quot;", "\"")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
}

object SwitchFileFilter {

    private val SWITCH_TITLE_ID_REGEX = Regex("""[\[(](0100[0-9a-fA-F]{12})[\])]""")
    private val UPDATE_OR_DLC_TAG_REGEX = Regex(
        pattern = """[\[(](?:upd|update|patch|dlc)(?:\b[^\]\)]*)?[\])]""",
        option = RegexOption.IGNORE_CASE,
    )
    private val SWITCH_PATCH_VERSION_REGEX = Regex("""[\[(]v(\d+)[\])]""", RegexOption.IGNORE_CASE)

    fun isUpdateOrDlc(fileName: String): Boolean {
        if (UPDATE_OR_DLC_TAG_REGEX.containsMatchIn(fileName)) {
            return true
        }
        val titleIdMatch = SWITCH_TITLE_ID_REGEX.find(fileName)
        if (titleIdMatch != null) {
            val titleId = titleIdMatch.groupValues[1]
            // Base games end with 000; updates end with 800; DLCs end with 001..7ff
            return !titleId.endsWith("000", ignoreCase = true)
        }
        val versionMatch = SWITCH_PATCH_VERSION_REGEX.find(fileName)
        if (versionMatch != null) {
            val version = versionMatch.groupValues[1].toLongOrNull() ?: 0L
            if (version > 0L && version % 65536L == 0L) {
                return true
            }
        }
        return false
    }
}

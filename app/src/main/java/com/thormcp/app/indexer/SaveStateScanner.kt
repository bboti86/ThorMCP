package com.thormcp.app.indexer

import kotlinx.serialization.Serializable
import java.io.File

@Serializable
data class SaveFileInfo(
    val path: String,
    val type: String,
    val modifiedAt: Long,
    val sizeBytes: Long,
)

class SaveStateScanner(
    private val defaultExtraRoots: List<String> = DEFAULT_EXTRA_ROOTS,
) {

    companion object {
        val SAVE_EXTENSIONS = setOf(
            "srm", "sav", "mcd", "ps2", "dsv", "eep", "fla", "sra", "mpk", "raw", "gci", "rtc",
        )
        private val STATE_BASE_EXTENSIONS = setOf("state", "auto", "ppst", "sta")
        private val NUMBERED_STATE_REGEX = Regex("""^(state|slot|s)\d+$""", RegexOption.IGNORE_CASE)
        val DEFAULT_EXTRA_ROOTS = listOf(
            "/storage/emulated/0/RetroArch/saves",
            "/storage/emulated/0/RetroArch/states",
            "/storage/emulated/0/PSP/SAVEDATA",
            "/storage/emulated/0/PSP/PPSSPP_STATE",
            "/storage/emulated/0/DraStic/backup",
            "/storage/emulated/0/DraStic/savestates",
        )
    }

    fun scanSaveFiles(
        savesRootPath: String,
        romsRootPath: String,
    ): Map<String, List<SaveFileInfo>> {
        val index = HashMap<String, MutableList<SaveFileInfo>>()
        val trimmedSaves = savesRootPath.trim()
        val candidateRoots = buildSet {
            if (trimmedSaves.isNotBlank()) {
                add(trimmedSaves)
                add("$trimmedSaves/saves")
                add("$trimmedSaves/states")
                File(trimmedSaves).parentFile?.takeIf { it.parentFile != null }?.let { parent ->
                    add("${parent.absolutePath}/states")
                    add("${parent.absolutePath}/States")
                }
            }
            if (romsRootPath.isNotBlank()) {
                add(romsRootPath.trim())
            }
            addAll(defaultExtraRoots)
        }.filter { it.isNotBlank() }

        val visitedDirs = HashSet<String>()
        for (rootPath in candidateRoots) {
            val root = File(rootPath)
            if (!root.exists() || !root.isDirectory) continue
            walkSaves(root, depth = 0, maxDepth = 5, visitedDirs = visitedDirs, index = index)
        }
        return index
    }

    private fun walkSaves(
        dir: File,
        depth: Int,
        maxDepth: Int,
        visitedDirs: MutableSet<String>,
        index: MutableMap<String, MutableList<SaveFileInfo>>,
    ) {
        if (depth > maxDepth) return
        val canonical = runCatching { dir.canonicalPath }.getOrElse { dir.absolutePath }
        if (!visitedDirs.add(canonical)) return

        val children = dir.listFiles() ?: return
        for (child in children) {
            if (child.isDirectory) {
                if (!child.name.startsWith(".")) {
                    walkSaves(child, depth + 1, maxDepth, visitedDirs, index)
                }
            } else if (child.isFile) {
                val saveType = classifySaveFile(child.name) ?: continue
                val key = RomFilenameNormalizer.normalizeSaveKey(child.name)
                if (key.isEmpty()) continue
                val info = SaveFileInfo(
                    path = child.absolutePath,
                    type = saveType,
                    modifiedAt = child.lastModified(),
                    sizeBytes = child.length(),
                )
                index.getOrPut(key) { mutableListOf() }.add(info)
            }
        }
    }

    fun classifySaveFile(fileName: String): String? {
        val lower = fileName.lowercase()
        val ext = lower.substringAfterLast('.', "")
        if (ext.isEmpty() || ext == lower) return null

        if (ext == "bak" || ext == "png") {
            val withoutLast = lower.substringBeforeLast('.')
            val prevExt = withoutLast.substringAfterLast('.', "")
            if (prevExt in STATE_BASE_EXTENSIONS || NUMBERED_STATE_REGEX.matches(prevExt)) {
                return "state"
            }
            if (prevExt in SAVE_EXTENSIONS) {
                return "save"
            }
            return null
        }

        return when {
            ext in SAVE_EXTENSIONS -> "save"
            ext in STATE_BASE_EXTENSIONS || NUMBERED_STATE_REGEX.matches(ext) -> "state"
            else -> null
        }
    }
}

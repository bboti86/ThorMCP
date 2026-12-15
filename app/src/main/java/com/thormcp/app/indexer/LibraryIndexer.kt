package com.thormcp.app.indexer

import com.thormcp.app.data.db.DirectoryStateDao
import com.thormcp.app.data.db.DirectoryStateEntity
import com.thormcp.app.data.db.ExistingRomInfo
import com.thormcp.app.data.db.GameDao
import com.thormcp.app.data.db.GameEntity
import com.thormcp.app.data.prefs.SettingsRepository
import com.thormcp.app.mcp.ServerRuntimeState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

data class IndexSummary(
    val totalGames: Int,
    val addedOrUpdated: Int,
    val removed: Int,
    val skippedUnchangedDirs: Int,
    val durationMs: Long,
    val incrementalShortCircuit: Boolean,
)

class LibraryIndexer(
    private val gameDao: GameDao,
    private val directoryStateDao: DirectoryStateDao,
    private val settingsRepository: SettingsRepository,
    private val saveStateScanner: SaveStateScanner,
    private val runtimeState: ServerRuntimeState,
) {
    private val indexMutex = Mutex()
    private val json = Json { encodeDefaults = false }

    suspend fun indexLibrary(forceFull: Boolean = false): IndexSummary = indexMutex.withLock {
        val startMs = System.currentTimeMillis()
        runtimeState.updateIndexing(isIndexing = true, message = "Scanning storage...")
        try {
            val summary = withContext(Dispatchers.IO) {
                performIndex(forceFull)
            }
            val totalGames = gameDao.getTotalCount()
            val platformsCount = gameDao.getPlatformStats().size
            runtimeState.updateIndexing(
                isIndexing = false,
                lastIndexedAt = System.currentTimeMillis(),
                lastDurationMs = summary.durationMs,
                message = "Indexed $totalGames games across $platformsCount platforms in ${summary.durationMs}ms",
            )
            summary
        } catch (t: Throwable) {
            runtimeState.updateIndexing(
                isIndexing = false,
                message = "Index failed: ${t.message ?: t::class.simpleName}",
            )
            throw t
        }
    }

    private suspend fun performIndex(forceFull: Boolean): IndexSummary {
        val startMs = System.currentTimeMillis()
        val settings = settingsRepository.getCurrentSettings()
        val romsRoot = File(settings.romsRootPath)
        val assetRoots = settings.frontendAssetsPathList
            .map { File(it) }
            .filter { it.exists() && it.isDirectory }
        val savesRoot = File(settings.savesRootPath)

        val romFiles = mutableListOf<DiscoveredRom>()
        val scannedDirs = mutableListOf<DirectoryStateEntity>()
        val now = System.currentTimeMillis()

        if (romsRoot.exists() && romsRoot.isDirectory) {
            collectRomDirectories(romsRoot, romsRoot, scannedDirs, romFiles, now)
        }

        val existingRecords = gameDao.getAllExistingRomInfo().associateBy { it.romPath }
        val previousDirs = directoryStateDao.getAll().associateBy { it.dirPath }

        // Fast-path incremental check when directory mtimes, counts, and save/asset roots are untouched
        val saveIndex = saveStateScanner.scanSaveFiles(settings.savesRootPath, settings.romsRootPath)

        if (!forceFull &&
            existingRecords.isNotEmpty() &&
            scannedDirs.size == previousDirs.size &&
            scannedDirs.all { dir ->
                val prev = previousDirs[dir.dirPath]
                prev != null && prev.lastModifiedAt == dir.lastModifiedAt && prev.fileCount == dir.fileCount
            } &&
            !hasSaveChangesSince(saveIndex, previousDirs.values.minOfOrNull { it.lastScannedAt } ?: 0L)
        ) {
            // Check that every discovered ROM already exists with identical mtime & size
            val discoveredPaths = romFiles.mapTo(HashSet()) { it.file.absolutePath }
            if (discoveredPaths.size == existingRecords.size &&
                romFiles.all { rom ->
                    val existing = existingRecords[rom.file.absolutePath]
                    existing != null &&
                        existing.fileModifiedAt == rom.file.lastModified() &&
                        existing.fileSizeBytes == rom.file.length()
                }
            ) {
                return IndexSummary(
                    totalGames = existingRecords.size,
                    addedOrUpdated = 0,
                    removed = 0,
                    skippedUnchangedDirs = scannedDirs.size,
                    durationMs = System.currentTimeMillis() - startMs,
                    incrementalShortCircuit = true,
                )
            }
        }

        // Load metadata maps from frontend asset folders (RetroHrai!, ES-DE, Pegasus, LaunchBox, Daijisho), ROM folders, and RetroArch playlists
        val metadataIndex = MetadataIndex()
        for (assetsRoot in assetRoots) {
            loadMetadataFromDirectory(assetsRoot, assetsRoot, metadataIndex, depth = 0, maxDepth = 4)
        }
        if (romsRoot.exists() && romsRoot.isDirectory) {
            loadMetadataFromDirectory(romsRoot, romsRoot, metadataIndex, depth = 0, maxDepth = 4)
        }
        val playlistRoot = File(savesRoot, "playlists")
        val playlistEntries = loadRetroArchPlaylists(playlistRoot)

        // Include playlist entries whose ROM file exists even if outside romsRootPath
        val seenRomPaths = romFiles.mapTo(HashSet()) { it.file.absolutePath }
        for (entry in playlistEntries) {
            val file = File(entry.romPath)
            if (file.exists() && file.isFile && seenRomPaths.add(file.absolutePath)) {
                val platform = entry.platformHint ?: PlatformCatalog.detectPlatformFromPath(file, romsRoot)
                romFiles += DiscoveredRom(file = file, platform = platform)
            }
        }

        val playlistByPath = playlistEntries.associateBy { it.romPath }
        val upserts = mutableListOf<GameEntity>()

        for (rom in romFiles) {
            val existing: ExistingRomInfo? = existingRecords[rom.file.absolutePath]
            val meta = metadataIndex.findMatch(rom.file, rom.platform, romsRoot)
            val playlistMeta = playlistByPath[rom.file.absolutePath]

            val displayTitle = meta?.title?.takeIf { it.isNotBlank() }
                ?: playlistMeta?.label?.let { RomFilenameNormalizer.cleanDisplayTitle(it) }
                ?: RomFilenameNormalizer.cleanDisplayTitle(rom.file.name)

            val normalizedTitle = RomFilenameNormalizer.normalizeForMatching(displayTitle)
            val saveKey = RomFilenameNormalizer.normalizeSaveKey(rom.file.name)
            val matchedSaves = saveIndex[saveKey].orEmpty()

            val coverArtPath = resolveRelativeAsset(
                rawPath = meta?.coverArtPath,
                romFile = rom.file,
                assetRoots = assetRoots,
                platform = rom.platform,
                defaultSubdirs = listOf("covers", "boxart", "images", "media"),
                extensions = listOf("png", "jpg", "jpeg", "webp"),
                isManual = false,
            )
            val manualPdfPath = resolveRelativeAsset(
                rawPath = meta?.manualPdfPath,
                romFile = rom.file,
                assetRoots = assetRoots,
                platform = rom.platform,
                defaultSubdirs = listOf("manuals", "docs"),
                extensions = listOf("pdf"),
                isManual = true,
            )

            val latestSaveMs = matchedSaves.maxOfOrNull { it.modifiedAt }
            val lastPlayed = listOfNotNull(meta?.lastPlayedTimestamp, latestSaveMs).maxOrNull()
            val hasSaves = matchedSaves.isNotEmpty() || (meta?.lastPlayedTimestamp != null)

            upserts += GameEntity(
                id = existing?.id ?: 0L,
                title = displayTitle,
                normalizedTitle = normalizedTitle,
                platform = rom.platform,
                romPath = rom.file.absolutePath,
                fileSizeBytes = rom.file.length(),
                fileModifiedAt = rom.file.lastModified(),
                description = meta?.description,
                genre = meta?.genre,
                releaseDate = meta?.releaseDate,
                developer = meta?.developer,
                publisher = meta?.publisher,
                players = meta?.players,
                rating = meta?.rating,
                coverArtPath = coverArtPath,
                manualPdfPath = manualPdfPath,
                hasSaveData = hasSaves,
                saveFilesJson = if (matchedSaves.isEmpty()) "[]" else json.encodeToString(matchedSaves),
                lastPlayedTimestamp = lastPlayed,
                metadataSource = meta?.source ?: if (playlistMeta != null) "retroarch.lpl" else "filename",
                indexedAt = now,
            )
        }

        val currentPaths = romFiles.mapTo(HashSet()) { it.file.absolutePath }
        val deletedPaths = existingRecords.keys.filter { it !in currentPaths }

        gameDao.applyIncrementalChanges(upserts = upserts, deletedPaths = deletedPaths)
        directoryStateDao.clearAll()
        if (scannedDirs.isNotEmpty()) {
            directoryStateDao.upsertAll(scannedDirs)
        }

        return IndexSummary(
            totalGames = upserts.size,
            addedOrUpdated = upserts.size,
            removed = deletedPaths.size,
            skippedUnchangedDirs = 0,
            durationMs = System.currentTimeMillis() - startMs,
            incrementalShortCircuit = false,
        )
    }

    private fun hasSaveChangesSince(saveIndex: Map<String, List<SaveFileInfo>>, lastScanMs: Long): Boolean {
        if (lastScanMs <= 0L) return true
        return saveIndex.values.any { list -> list.any { it.modifiedAt > lastScanMs } }
    }

    private fun collectRomDirectories(
        dir: File,
        rootDir: File,
        scannedDirs: MutableList<DirectoryStateEntity>,
        romFiles: MutableList<DiscoveredRom>,
        now: Long,
        depth: Int = 0,
    ) {
        if (depth > 6) return
        val children = dir.listFiles() ?: return
        val hasCueOrM3u = children.any {
            it.isFile && (it.extension.equals("cue", ignoreCase = true) ||
                it.extension.equals("m3u", ignoreCase = true))
        }

        val platformHint = if (dir == rootDir) null else PlatformCatalog.detectPlatformFromPath(
            File(dir, "dummy"),
            rootDir,
        )

        var fileCount = 0
        for (child in children) {
            if (child.isDirectory) {
                if (!PlatformCatalog.isMediaOrSupportFolder(child.name)) {
                    collectRomDirectories(child, rootDir, scannedDirs, romFiles, now, depth + 1)
                }
            } else if (child.isFile) {
                fileCount++
                val ext = PlatformCatalog.fileExtension(child.name) ?: continue
                // Skip raw .bin CD tracks when sibling .cue/.m3u exists in the same folder
                if (ext == "bin" && hasCueOrM3u && platformHint in setOf("psx", "segacd", "saturn", "pcengine", "ps2")) {
                    continue
                }
                if (PlatformCatalog.isSupportedRomFile(child, platformHint)) {
                    val platform = PlatformCatalog.detectPlatformFromPath(child, rootDir)
                    romFiles += DiscoveredRom(file = child, platform = platform)
                }
            }
        }

        scannedDirs += DirectoryStateEntity(
            dirPath = dir.absolutePath,
            lastModifiedAt = dir.lastModified(),
            fileCount = fileCount,
            lastScannedAt = now,
        )
    }

    private fun loadMetadataFromDirectory(
        dir: File,
        rootDir: File,
        index: MetadataIndex,
        depth: Int,
        maxDepth: Int,
    ) {
        if (depth > maxDepth) return
        val children = dir.listFiles() ?: return
        val platformHint = inferPlatformFromMetadataDir(dir, rootDir)
        val inLaunchBoxPlatformsDir = dir.name.equals("platforms", ignoreCase = true) &&
            dir.parentFile?.name.equals("data", ignoreCase = true)

        for (child in children) {
            if (child.isDirectory) {
                if (!child.name.startsWith(".")) {
                    loadMetadataFromDirectory(child, rootDir, index, depth + 1, maxDepth)
                }
            } else if (child.isFile) {
                val lowerName = child.name.lowercase()
                when {
                    lowerName == "gamelist.xml" || lowerName.endsWith("_gamelist.xml") -> {
                        val content = runCatching { child.readText() }.getOrNull() ?: continue
                        val parsed = runCatching {
                            GamelistXmlParser.parse(content, platformHint, sourceLabel = child.name)
                        }.getOrDefault(emptyList())
                        parsed.forEach { index.add(it, child.parentFile) }
                    }
                    inLaunchBoxPlatformsDir && lowerName.endsWith(".xml") -> {
                        val content = runCatching { child.readText() }.getOrNull() ?: continue
                        val filePlatformHint = PlatformCatalog.findBySlugOrAlias(child.nameWithoutExtension)?.slug
                            ?: platformHint
                        val parsed = runCatching {
                            GamelistXmlParser.parse(
                                xmlContent = content,
                                platformHint = filePlatformHint,
                                sourceLabel = "launchbox:${child.name}",
                            )
                        }.getOrDefault(emptyList())
                        parsed.forEach { index.add(it, child.parentFile) }
                    }
                    lowerName == "metadata.pegasus.txt" || lowerName == "metadata.txt" -> {
                        val content = runCatching { child.readText() }.getOrNull() ?: continue
                        val parsed = runCatching {
                            PegasusMetadataParser.parse(content, platformHint, sourceLabel = child.name)
                        }.getOrDefault(emptyList())
                        parsed.forEach { index.add(it, child.parentFile) }
                    }
                    lowerName.endsWith(".json") && !lowerName.endsWith(".lpl") -> {
                        val content = runCatching { child.readText() }.getOrNull() ?: continue
                        val parsed = JsonMetadataParser.parse(
                            content = content,
                            platformHint = platformHint,
                            sourceLabel = child.name,
                        )
                        parsed.forEach { index.add(it, child.parentFile) }
                    }
                }
            }
        }
    }

    private fun inferPlatformFromMetadataDir(dir: File, rootDir: File): String? {
        val relative = runCatching { dir.relativeTo(rootDir) }.getOrNull() ?: return null
        for (segment in relative.path.split(File.separatorChar)) {
            PlatformCatalog.findBySlugOrAlias(segment)?.let { return it.slug }
        }
        return null
    }

    private fun loadRetroArchPlaylists(playlistDir: File): List<PlaylistEntry> {
        if (!playlistDir.exists() || !playlistDir.isDirectory) return emptyList()
        val files = playlistDir.listFiles { file ->
            file.isFile && file.extension.equals("lpl", ignoreCase = true)
        } ?: return emptyList()

        return files.flatMap { file ->
            val text = runCatching { file.readText() }.getOrNull() ?: return@flatMap emptyList()
            RetroArchPlaylistParser.parse(text, file.name)
        }
    }

    private fun resolveRelativeAsset(
        rawPath: String?,
        romFile: File,
        assetRoots: List<File>,
        platform: String,
        defaultSubdirs: List<String>,
        extensions: List<String>,
        isManual: Boolean,
    ): String? {
        if (!rawPath.isNullOrBlank()) {
            val direct = File(rawPath)
            if (direct.isAbsolute && direct.exists()) return direct.absolutePath

            val cleaned = rawPath.removePrefix("./")
            val directCandidates = buildList {
                romFile.parentFile?.let { add(File(it, cleaned)) }
                for (root in assetRoots) {
                    add(File(root, "$platform/$cleaned"))
                    add(File(root, cleaned))
                }
            }
            directCandidates.firstOrNull { it.exists() && it.isFile }?.let { return it.absolutePath }
        }

        val stem = RomFilenameNormalizer.stripExtension(romFile.name)
        val cleanStem = RomFilenameNormalizer.cleanDisplayTitle(romFile.name)
        val stemCandidates = listOf(stem, cleanStem, "$stem-01", "$cleanStem-01").distinct()

        // 1. ES-DE downloaded_media/<platform>/{covers,3dboxes,miximages,manuals,...}
        val esdeSubdirs = if (isManual) {
            listOf("manuals")
        } else {
            listOf("covers", "3dboxes", "miximages", "boxfront", "screenshots", "titlescreens")
        }
        for (root in assetRoots) {
            val esdeDir = File(root, "downloaded_media/$platform")
            if (esdeDir.isDirectory) {
                findMatchingAssetInSubdirs(esdeDir, esdeSubdirs, stemCandidates, extensions)?.let { return it }
            }
        }

        // 2. LaunchBox Images/<Platform>/{Box - Front,...} or Manuals/<Platform>
        val lbSubdirs = if (isManual) {
            emptyList()
        } else {
            listOf("Box - Front", "Box - 3D", "Clear Logo", "Screenshot - Gameplay")
        }
        val lbCategoryName = if (isManual) "Manuals" else "Images"
        for (root in assetRoots) {
            val lbBase = File(root, lbCategoryName)
            if (!lbBase.isDirectory) continue
            val platformFolders = lbBase.listFiles { f ->
                f.isDirectory && PlatformCatalog.findBySlugOrAlias(f.name)?.slug == platform
            }.orEmpty()
            for (platformFolder in platformFolders) {
                if (isManual) {
                    findMatchingAssetInDir(platformFolder, stemCandidates, extensions)?.let { return it }
                } else {
                    findMatchingAssetInSubdirs(platformFolder, lbSubdirs, stemCandidates, extensions)?.let { return it }
                }
            }
        }

        // 3. Pegasus per-game media layout (<romDir>/media/<gameName>/boxFront.*)
        val pegasusTargetNames = if (isManual) {
            listOf("manual")
        } else {
            listOf("boxfront", "cover", "poster", "screenshot", "tile")
        }
        romFile.parentFile?.let { romDir ->
            for (folderName in listOf(stem, cleanStem).distinct()) {
                val gameMediaDir = File(romDir, "media/$folderName")
                if (!gameMediaDir.isDirectory) continue
                val mediaFiles = gameMediaDir.listFiles { f -> f.isFile }.orEmpty()
                for (targetBase in pegasusTargetNames) {
                    mediaFiles.firstOrNull { f ->
                        f.nameWithoutExtension.equals(targetBase, ignoreCase = true) &&
                            extensions.any { ext -> f.extension.equals(ext, ignoreCase = true) }
                    }?.let { return it.absolutePath }
                }
            }
        }

        // 4. Conventional RetroHrai / sibling folder fallback
        val searchRoots = buildList {
            for (root in assetRoots) {
                add(File(root, platform))
                add(root)
            }
            romFile.parentFile?.let { add(it) }
        }
        for (base in searchRoots) {
            findMatchingAssetInSubdirs(base, defaultSubdirs, listOf(stem, cleanStem).distinct(), extensions)?.let {
                return it
            }
        }
        return null
    }

    private fun findMatchingAssetInSubdirs(
        baseDir: File,
        subdirs: List<String>,
        stems: List<String>,
        extensions: List<String>,
    ): String? {
        for (subdir in subdirs) {
            val folder = File(baseDir, subdir)
            if (!folder.isDirectory) continue
            findMatchingAssetInDir(folder, stems, extensions)?.let { return it }
            // Check 1-level region subfolders (e.g. LaunchBox Box - Front/North America/)
            folder.listFiles { f -> f.isDirectory && !f.name.startsWith(".") }?.forEach { regionDir ->
                findMatchingAssetInDir(regionDir, stems, extensions)?.let { return it }
            }
        }
        return null
    }

    private fun findMatchingAssetInDir(
        folder: File,
        stems: List<String>,
        extensions: List<String>,
    ): String? {
        for (candidateStem in stems) {
            for (ext in extensions) {
                val file = File(folder, "$candidateStem.$ext")
                if (file.exists() && file.isFile) return file.absolutePath
            }
        }
        return null
    }

    private data class DiscoveredRom(
        val file: File,
        val platform: String,
    )

    private class MetadataIndex {
        private val byExactPath = HashMap<String, ScrapedMetadata>()
        private val byFileNameAndPlatform = HashMap<Pair<String, String>, ScrapedMetadata>()
        private val byStemAndPlatform = HashMap<Pair<String, String>, ScrapedMetadata>()
        private val byNormalizedTitleAndPlatform = HashMap<Pair<String, String>, ScrapedMetadata>()
        private val byFileNameOnly = HashMap<String, ScrapedMetadata>()

        fun add(meta: ScrapedMetadata, baseDir: File?) {
            val platform = PlatformCatalog.normalizePlatform(meta.platform)
            val rawPath = meta.romPath
            if (!rawPath.isNullOrBlank()) {
                val resolved = if (File(rawPath).isAbsolute || baseDir == null) {
                    File(rawPath).absolutePath
                } else {
                    File(baseDir, rawPath.removePrefix("./")).absolutePath
                }
                byExactPath[resolved] = meta

                val fileName = File(rawPath).name.lowercase()
                val stem = RomFilenameNormalizer.stripExtension(fileName).lowercase()
                byFileNameOnly.putIfAbsent(fileName, meta)
                if (platform != "unknown") {
                    byFileNameAndPlatform[fileName to platform] = meta
                    byStemAndPlatform[stem to platform] = meta
                }
            }
            val titleNorm = meta.title?.let { RomFilenameNormalizer.normalizeForMatching(it) }
            if (!titleNorm.isNullOrBlank() && platform != "unknown") {
                byNormalizedTitleAndPlatform.putIfAbsent(titleNorm to platform, meta)
            }
        }

        fun findMatch(romFile: File, platform: String, romsRoot: File): ScrapedMetadata? {
            byExactPath[romFile.absolutePath]?.let { return it }
            val fileName = romFile.name.lowercase()
            byFileNameAndPlatform[fileName to platform]?.let { return it }

            val stem = RomFilenameNormalizer.stripExtension(fileName).lowercase()
            byStemAndPlatform[stem to platform]?.let { return it }

            val titleNorm = RomFilenameNormalizer.normalizeForMatching(romFile.name)
            byNormalizedTitleAndPlatform[titleNorm to platform]?.let { return it }

            val relative = runCatching { romFile.relativeTo(romsRoot).path }.getOrNull()
            if (relative != null) {
                byExactPath[relative]?.let { return it }
            }
            return byFileNameOnly[fileName]
        }
    }
}

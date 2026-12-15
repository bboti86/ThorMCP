package com.thormcp.app.indexer

import com.thormcp.app.data.db.DirectoryStateDao
import com.thormcp.app.data.db.DirectoryStateEntity
import com.thormcp.app.data.db.ExistingRomInfo
import com.thormcp.app.data.db.GameDao
import com.thormcp.app.data.db.GameEntity
import com.thormcp.app.data.prefs.AppSettings
import com.thormcp.app.data.prefs.SettingsProvider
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
    private val settingsRepository: SettingsProvider,
    private val saveStateScanner: SaveStateScanner,
    private val runtimeState: ServerRuntimeState,
    private val defaultRetroArchRoot: String = "/storage/emulated/0/RetroArch",
) {
    private val indexMutex = Mutex()
    private val json = Json { encodeDefaults = false }

    suspend fun indexLibrary(forceFull: Boolean = false): IndexSummary = indexMutex.withLock {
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
        val playlistDirs = resolveRetroArchPlaylistDirs(settings.savesRootPath, defaultRetroArchRoot)

        val romFiles = mutableListOf<DiscoveredRom>()
        val scannedDirs = mutableListOf<DirectoryStateEntity>()
        val now = System.currentTimeMillis()

        if (romsRoot.exists() && romsRoot.isDirectory) {
            collectRomDirectories(romsRoot, romsRoot, scannedDirs, romFiles, now)
        }
        collectAssetDirectoryStates(assetRoots, scannedDirs, now)
        collectPlaylistDirectoryStates(playlistDirs, scannedDirs, now)
        scannedDirs += DirectoryStateEntity(
            dirPath = META_STATE_KEY,
            lastModifiedAt = computeSettingsFingerprint(settings),
            fileCount = INDEXER_VERSION,
            lastScannedAt = now,
        )

        val existingRecords = gameDao.getAllExistingRomInfo().associateBy { it.romPath }
        val previousDirs = directoryStateDao.getAll().associateBy { it.dirPath }

        // Fast-path incremental check when ROM/asset/playlist mtimes, settings/indexer version, and saves are untouched
        val saveIndex = saveStateScanner.scanSaveFiles(settings.savesRootPath, settings.romsRootPath)
        val lastScanMs = previousDirs[META_STATE_KEY]?.lastScannedAt
            ?: previousDirs.values.minOfOrNull { it.lastScannedAt }
            ?: 0L

        if (!forceFull &&
            existingRecords.isNotEmpty() &&
            scannedDirs.size == previousDirs.size &&
            scannedDirs.all { dir ->
                val prev = previousDirs[dir.dirPath]
                prev != null && prev.lastModifiedAt == dir.lastModifiedAt && prev.fileCount == dir.fileCount
            } &&
            !hasSaveChangesSince(saveIndex, lastScanMs)
        ) {
            // Check that every discovered ROM and any unchanged external playlist ROMs remain identical on disk
            val discoveredPaths = romFiles.mapTo(HashSet()) { it.file.absolutePath }
            val allDiscoveredUnchanged = romFiles.all { rom ->
                val existing = existingRecords[rom.file.absolutePath]
                existing != null &&
                    existing.fileModifiedAt == rom.modifiedAt &&
                    existing.fileSizeBytes == rom.sizeBytes
            }
            val extraExisting = existingRecords.values.filter { it.romPath !in discoveredPaths }
            val allExternalPlaylistRomsUnchanged = extraExisting.isEmpty() || (
                playlistDirs.isNotEmpty() &&
                    extraExisting.all { rec ->
                        val f = File(rec.romPath)
                        f.exists() && f.isFile && f.lastModified() == rec.fileModifiedAt
                    }
                )
            if (allDiscoveredUnchanged && allExternalPlaylistRomsUnchanged) {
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
        val playlistEntries = loadRetroArchPlaylists(playlistDirs)

        // Include playlist entries whose ROM file exists even if outside romsRootPath
        val seenRomPaths = romFiles.mapTo(HashSet()) { it.file.absolutePath }
        val seenBundleDirs = romFiles.mapNotNullTo(HashSet()) { it.bundleRootDir?.absolutePath }
        for (entry in playlistEntries) {
            val file = File(entry.romPath)
            if (file.exists() && file.isFile && seenRomPaths.add(file.absolutePath)) {
                val parentPath = file.parentFile?.absolutePath
                if (parentPath != null && parentPath in seenBundleDirs) continue
                val platform = entry.platformHint ?: PlatformCatalog.detectPlatformFromPath(file, romsRoot)
                romFiles += DiscoveredRom(
                    file = file,
                    platform = platform,
                    sizeBytes = computeRomSizeBytes(file),
                    modifiedAt = file.lastModified(),
                )
            }
        }

        val assetFileIndex = AssetFileIndex.build(assetRoots)
        val playlistByPath = playlistEntries.associateBy { it.romPath }
        val upserts = mutableListOf<GameEntity>()

        for (rom in romFiles) {
            val existing: ExistingRomInfo? = existingRecords[rom.file.absolutePath]
            val meta = metadataIndex.findMatch(
                romFile = rom.file,
                platform = rom.platform,
                romsRoot = romsRoot,
                bundleRootDir = rom.bundleRootDir,
                titleOverride = rom.titleOverride,
            )
            val playlistMeta = playlistByPath[rom.file.absolutePath]

            val displayTitle = meta?.title?.takeIf { it.isNotBlank() }
                ?: playlistMeta?.label?.let { RomFilenameNormalizer.cleanDisplayTitle(it) }
                ?: rom.titleOverride?.takeIf { it.isNotBlank() }
                ?: RomFilenameNormalizer.cleanDisplayTitle(
                    rom.bundleRootDir?.name ?: rom.file.name,
                )

            val normalizedTitle = RomFilenameNormalizer.normalizeForMatching(displayTitle)
            val matchedSaves = findMatchedSaves(rom, saveIndex)

            val coverArtPath = resolveRelativeAsset(
                rawPath = meta?.coverArtPath,
                romFile = rom.file,
                bundleRootDir = rom.bundleRootDir,
                titleOverride = rom.titleOverride,
                assetRoots = assetRoots,
                assetFileIndex = assetFileIndex,
                platform = rom.platform,
                isManual = false,
            )
            val manualPdfPath = resolveRelativeAsset(
                rawPath = meta?.manualPdfPath,
                romFile = rom.file,
                bundleRootDir = rom.bundleRootDir,
                titleOverride = rom.titleOverride,
                assetRoots = assetRoots,
                assetFileIndex = assetFileIndex,
                platform = rom.platform,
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
                fileSizeBytes = rom.sizeBytes,
                fileModifiedAt = rom.modifiedAt,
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

    private fun findMatchedSaves(
        rom: DiscoveredRom,
        saveIndex: Map<String, List<SaveFileInfo>>,
    ): List<SaveFileInfo> {
        val candidateKeys = buildList {
            add(RomFilenameNormalizer.normalizeSaveKey(rom.file.name))
            rom.bundleRootDir?.name?.let { add(RomFilenameNormalizer.normalizeForMatching(it)) }
            rom.titleOverride?.let { add(RomFilenameNormalizer.normalizeForMatching(it)) }
        }.filter { it.isNotBlank() }.distinct()

        for (key in candidateKeys) {
            val found = saveIndex[key]
            if (!found.isNullOrEmpty()) return found
        }
        return emptyList()
    }

    private fun hasSaveChangesSince(saveIndex: Map<String, List<SaveFileInfo>>, lastScanMs: Long): Boolean {
        if (lastScanMs <= 0L) return true
        return saveIndex.values.any { list -> list.any { it.modifiedAt > lastScanMs } }
    }

    private fun computeSettingsFingerprint(settings: AppSettings): Long {
        val payload = "${settings.romsRootPath}|${settings.retroHraiAssetsPath}|${settings.savesRootPath}"
        var hash = -3750763034362895579L // FNV-1a 64-bit offset basis
        for (ch in payload) {
            hash = hash xor ch.code.toLong()
            hash *= 1099511628211L
        }
        return hash
    }

    private fun collectAssetDirectoryStates(
        assetRoots: List<File>,
        scannedDirs: MutableList<DirectoryStateEntity>,
        now: Long,
        depth: Int = 0,
    ) {
        if (depth == 0) {
            for (root in assetRoots) {
                collectAssetDirectoryStates(listOf(root), scannedDirs, now, depth = 1)
            }
            return
        }
        if (depth > 5) return
        val dir = assetRoots.firstOrNull() ?: return
        val children = dir.listFiles() ?: return
        var maxModified = dir.lastModified()
        var fileCount = 0
        for (child in children) {
            if (child.isDirectory) {
                if (!child.name.startsWith(".") && child.name.lowercase() !in IGNORED_ASSET_WALK_DIRS) {
                    collectAssetDirectoryStates(listOf(child), scannedDirs, now, depth + 1)
                }
            } else if (child.isFile) {
                fileCount++
                val mtime = child.lastModified()
                if (mtime > maxModified) maxModified = mtime
            }
        }
        scannedDirs += DirectoryStateEntity(
            dirPath = "$ASSET_STATE_PREFIX${dir.absolutePath}",
            lastModifiedAt = maxModified,
            fileCount = fileCount,
            lastScannedAt = now,
        )
    }

    private fun collectPlaylistDirectoryStates(
        playlistDirs: List<File>,
        scannedDirs: MutableList<DirectoryStateEntity>,
        now: Long,
    ) {
        for (dir in playlistDirs) {
            if (!dir.isDirectory) continue
            val lplFiles = dir.listFiles { f -> f.isFile && f.extension.equals("lpl", ignoreCase = true) }.orEmpty()
            var maxModified = dir.lastModified()
            for (file in lplFiles) {
                val mtime = file.lastModified()
                if (mtime > maxModified) maxModified = mtime
            }
            scannedDirs += DirectoryStateEntity(
                dirPath = "$PLAYLIST_STATE_PREFIX${dir.absolutePath}",
                lastModifiedAt = maxModified,
                fileCount = lplFiles.size,
                lastScannedAt = now,
            )
        }
    }

    internal fun resolveRetroArchPlaylistDirs(
        savesRootPath: String,
        defaultRetroArchDir: String = defaultRetroArchRoot,
    ): List<File> {
        val candidates = linkedSetOf<String>()
        val trimmedSaves = savesRootPath.trim()
        if (trimmedSaves.isNotEmpty()) {
            val savesDir = File(trimmedSaves)
            candidates += File(savesDir, "playlists").absolutePath
            savesDir.parentFile?.takeIf { it.parentFile != null }?.let { parent ->
                candidates += File(parent, "playlists").absolutePath
            }
        }
        val trimmedDefault = defaultRetroArchDir.trim()
        if (trimmedDefault.isNotEmpty()) {
            candidates += File(trimmedDefault, "playlists").absolutePath
        }
        val seenCanonical = HashSet<String>()
        return candidates.map { File(it) }.filter { dir ->
            dir.exists() && dir.isDirectory && seenCanonical.add(
                runCatching { dir.canonicalPath }.getOrElse { dir.absolutePath },
            )
        }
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
                if (PlatformCatalog.isMediaOrSupportFolder(child.name)) continue

                val childPlatform = PlatformCatalog.detectPlatformFromPath(File(child, "dummy"), rootDir)
                when (val outcome = detectGameBundle(child, childPlatform, depth = depth + 1)) {
                    is GameBundleOutcome.Bundle -> {
                        romFiles += outcome.rom
                        scannedDirs += DirectoryStateEntity(
                            dirPath = child.absolutePath,
                            lastModifiedAt = outcome.rom.modifiedAt,
                            fileCount = 1,
                            lastScannedAt = now,
                        )
                    }
                    GameBundleOutcome.SkipUpdateOrDlc -> {
                        scannedDirs += DirectoryStateEntity(
                            dirPath = child.absolutePath,
                            lastModifiedAt = maxTreeModified(child),
                            fileCount = 0,
                            lastScannedAt = now,
                        )
                    }
                    GameBundleOutcome.NotABundle -> {
                        collectRomDirectories(child, rootDir, scannedDirs, romFiles, now, depth + 1)
                    }
                }
            } else if (child.isFile) {
                fileCount++
                val ext = PlatformCatalog.fileExtension(child.name) ?: continue
                // Skip raw .bin CD tracks when sibling .cue/.m3u exists in the same folder
                if (ext == "bin" && hasCueOrM3u &&
                    platformHint in setOf("psx", "segacd", "saturn", "pcengine", "pcenginecd", "ps2")
                ) {
                    continue
                }
                // Ignore loose non-platform-specific files (e.g. ROMs/mw.zip) in ROMs root
                if (dir == rootDir && PlatformCatalog.inferPlatformFromExtension(child.name) == null) {
                    continue
                }
                if (PlatformCatalog.isSupportedRomFile(child, platformHint)) {
                    val platform = PlatformCatalog.detectPlatformFromPath(child, rootDir)
                    if (platform == "switch" && SwitchFileFilter.isUpdateOrDlc(child.name)) {
                        continue
                    }
                    val titleOverride = if (platform == "ps3" && ext == "pkg") {
                        Ps3PkgParser.extractTitle(child)
                    } else {
                        null
                    }
                    romFiles += DiscoveredRom(
                        file = child,
                        platform = platform,
                        titleOverride = titleOverride,
                        sizeBytes = computeRomSizeBytes(child),
                        modifiedAt = child.lastModified(),
                    )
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

    private fun detectGameBundle(
        dir: File,
        platform: String,
        depth: Int,
    ): GameBundleOutcome {
        return when (platform) {
            "wiiu" -> {
                val codeDir = findChildDirCaseInsensitive(dir, "code") ?: return GameBundleOutcome.NotABundle
                val hasSiblingStructure = findChildDirCaseInsensitive(dir, "content") != null ||
                    findChildDirCaseInsensitive(dir, "meta") != null
                if (!hasSiblingStructure) return GameBundleOutcome.NotABundle

                val rpxFile = codeDir.listFiles { f -> f.isFile && f.extension.equals("rpx", ignoreCase = true) }
                    ?.maxByOrNull { it.length() }
                    ?: return GameBundleOutcome.NotABundle

                val metaXml = findChildDirCaseInsensitive(dir, "meta")
                    ?.let { findChildFileCaseInsensitive(it, "meta.xml") }

                if (WiiUMetaXmlParser.isUpdateOrDlcFolder(dir.name, metaXml)) {
                    return GameBundleOutcome.SkipUpdateOrDlc
                }

                val title = metaXml?.let { WiiUMetaXmlParser.parseTitle(it) }
                    ?: RomFilenameNormalizer.cleanDisplayTitle(dir.name)
                GameBundleOutcome.Bundle(
                    DiscoveredRom(
                        file = rpxFile,
                        platform = "wiiu",
                        bundleRootDir = dir,
                        titleOverride = title,
                        sizeBytes = computeDirectorySize(dir),
                        modifiedAt = maxTreeModified(dir),
                    ),
                )
            }

            "vita" -> {
                val ebootFile = findChildFileCaseInsensitive(dir, "eboot.bin")
                val sceSysDir = findChildDirCaseInsensitive(dir, "sce_sys")
                if (ebootFile == null && sceSysDir == null) return GameBundleOutcome.NotABundle

                val paramSfo = sceSysDir?.let { findChildFileCaseInsensitive(it, "param.sfo") }
                val primaryFile = ebootFile ?: paramSfo ?: return GameBundleOutcome.SkipUpdateOrDlc
                val title = paramSfo?.let { ParamSfoParser.parseTitle(it) }
                    ?: RomFilenameNormalizer.cleanDisplayTitle(dir.name)
                GameBundleOutcome.Bundle(
                    DiscoveredRom(
                        file = primaryFile,
                        platform = "vita",
                        bundleRootDir = dir,
                        titleOverride = title,
                        sizeBytes = computeDirectorySize(dir),
                        modifiedAt = maxTreeModified(dir),
                    ),
                )
            }

            "openmw" -> {
                val dataFilesDir = findChildDirCaseInsensitive(dir, "Data Files")
                val isTopLevelOpenMwFolder = depth == 1 && PlatformCatalog.findBySlugOrAlias(dir.name)?.slug == "openmw"
                val searchDir = dataFilesDir ?: if (!isTopLevelOpenMwFolder) dir else return GameBundleOutcome.NotABundle

                val masterFiles = searchDir.listFiles { f ->
                    f.isFile && (f.extension.equals("omwgame", ignoreCase = true) ||
                        f.extension.equals("esm", ignoreCase = true))
                }.orEmpty()
                if (masterFiles.isEmpty()) return GameBundleOutcome.NotABundle

                val primaryFile = masterFiles.firstOrNull { it.extension.equals("omwgame", ignoreCase = true) }
                    ?: masterFiles.firstOrNull { it.name.equals("morrowind.esm", ignoreCase = true) }
                    ?: masterFiles.maxByOrNull { it.length() }!!

                val title = if (dir.name.equals(primaryFile.nameWithoutExtension, ignoreCase = true) &&
                    dir.name == dir.name.lowercase()
                ) {
                    RomFilenameNormalizer.cleanDisplayTitle(primaryFile.name)
                } else {
                    RomFilenameNormalizer.cleanDisplayTitle(dir.name)
                }

                GameBundleOutcome.Bundle(
                    DiscoveredRom(
                        file = primaryFile,
                        platform = "openmw",
                        bundleRootDir = dir,
                        titleOverride = title,
                        sizeBytes = computeDirectorySize(dir),
                        modifiedAt = maxTreeModified(dir),
                    ),
                )
            }

            "ps3" -> {
                val ps3GameDir = findChildDirCaseInsensitive(dir, "PS3_GAME")
                val discSfb = findChildFileCaseInsensitive(dir, "PS3_DISC.SFB")
                val directSfo = findChildFileCaseInsensitive(dir, "PARAM.SFO")
                val directUsrDir = findChildDirCaseInsensitive(dir, "USRDIR")
                if (ps3GameDir == null && discSfb == null && (directSfo == null || directUsrDir == null)) {
                    return GameBundleOutcome.NotABundle
                }

                val paramSfo = ps3GameDir?.let { findChildFileCaseInsensitive(it, "PARAM.SFO") } ?: directSfo
                val usrDir = ps3GameDir?.let { findChildDirCaseInsensitive(it, "USRDIR") } ?: directUsrDir
                val ebootFile = usrDir?.let { findChildFileCaseInsensitive(it, "EBOOT.BIN") }
                val primaryFile = ebootFile ?: discSfb ?: paramSfo ?: return GameBundleOutcome.SkipUpdateOrDlc

                val title = paramSfo?.let { ParamSfoParser.parseTitle(it) }
                    ?: RomFilenameNormalizer.cleanDisplayTitle(dir.name)
                GameBundleOutcome.Bundle(
                    DiscoveredRom(
                        file = primaryFile,
                        platform = "ps3",
                        bundleRootDir = dir,
                        titleOverride = title,
                        sizeBytes = computeDirectorySize(dir),
                        modifiedAt = maxTreeModified(dir),
                    ),
                )
            }

            else -> GameBundleOutcome.NotABundle
        }
    }

    private fun findChildDirCaseInsensitive(parent: File, name: String): File? =
        parent.listFiles { f -> f.isDirectory && f.name.equals(name, ignoreCase = true) }?.firstOrNull()

    private fun findChildFileCaseInsensitive(parent: File, name: String): File? =
        parent.listFiles { f -> f.isFile && f.name.equals(name, ignoreCase = true) }?.firstOrNull()

    private fun computeDirectorySize(dir: File): Long {
        var total = 0L
        dir.walkTopDown().forEach { file ->
            if (file.isFile) {
                total += file.length()
            }
        }
        return total
    }

    private fun maxTreeModified(dir: File): Long {
        var maxMtime = dir.lastModified()
        dir.walkTopDown().forEach { entry ->
            val mtime = entry.lastModified()
            if (mtime > maxMtime) maxMtime = mtime
        }
        return maxMtime
    }

    internal fun computeRomSizeBytes(file: File, visited: MutableSet<String> = HashSet()): Long {
        if (!file.exists() || !file.isFile) return 0L
        val canonical = runCatching { file.canonicalPath }.getOrElse { file.absolutePath }
        if (!visited.add(canonical)) return 0L

        val ext = file.extension.lowercase()
        if (ext == "cue") {
            var total = file.length()
            val text = runCatching { file.readText() }.getOrNull().orEmpty()
            val parentDir = file.parentFile ?: return total
            val seenTargets = HashSet<String>()
            CUE_FILE_LINE_REGEX.findAll(text).forEach { match ->
                val rawRef = (match.groupValues[1].ifEmpty { match.groupValues[2] })
                    .replace('\\', '/')
                    .trim()
                if (rawRef.isNotEmpty() && seenTargets.add(rawRef.lowercase())) {
                    val target = File(parentDir, rawRef)
                    val targetCanonical = runCatching { target.canonicalPath }.getOrElse { target.absolutePath }
                    if (target.exists() && target.isFile && visited.add(targetCanonical)) {
                        total += target.length()
                    }
                }
            }
            return total
        }

        if (ext == "m3u") {
            var total = file.length()
            val text = runCatching { file.readText() }.getOrNull().orEmpty()
            val parentDir = file.parentFile ?: return total
            for (line in text.lineSequence()) {
                val trimmed = line.trim().replace('\\', '/')
                if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
                val target = File(parentDir, trimmed)
                if (target.exists() && target.isFile) {
                    total += computeRomSizeBytes(target, visited)
                }
            }
            return total
        }

        return file.length()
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
                if (!child.name.startsWith(".") && child.name.lowercase() !in IGNORED_ASSET_WALK_DIRS) {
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

    private fun loadRetroArchPlaylists(playlistDirs: List<File>): List<PlaylistEntry> {
        val entries = mutableListOf<PlaylistEntry>()
        for (playlistDir in playlistDirs) {
            if (!playlistDir.exists() || !playlistDir.isDirectory) continue
            val files = playlistDir.listFiles { file ->
                file.isFile && file.extension.equals("lpl", ignoreCase = true)
            }.orEmpty()
            for (file in files) {
                val text = runCatching { file.readText() }.getOrNull() ?: continue
                entries += RetroArchPlaylistParser.parse(text, file.name)
            }
        }
        return entries
    }

    private fun resolveRelativeAsset(
        rawPath: String?,
        romFile: File,
        bundleRootDir: File?,
        titleOverride: String?,
        assetRoots: List<File>,
        assetFileIndex: AssetFileIndex,
        platform: String,
        isManual: Boolean,
    ): String? {
        val extensions = if (isManual) MANUAL_EXTENSIONS else COVER_EXTENSIONS

        if (!rawPath.isNullOrBlank()) {
            val direct = File(rawPath)
            if (direct.isAbsolute && direct.exists() && direct.isFile) return direct.absolutePath

            val cleaned = rawPath.removePrefix("./").replace('\\', '/')
            val directCandidates = buildList {
                bundleRootDir?.let { add(File(it, cleaned)) }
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
        val bundleStem = bundleRootDir?.name
        val cleanBundleStem = bundleStem?.let { RomFilenameNormalizer.cleanDisplayTitle(it) }

        val stemCandidates = buildList {
            add(stem)
            if (bundleStem != null) add(bundleStem)
            if (!titleOverride.isNullOrBlank()) add(titleOverride)
            add(cleanStem)
            if (cleanBundleStem != null) add(cleanBundleStem)
            add("$stem-01")
            add("$cleanStem-01")
            if (isManual) {
                add("$stem-manual")
                add("$cleanStem-manual")
            } else {
                add("$stem-image")
                add("$cleanStem-image")
                add("$stem-cover")
                add("$cleanStem-cover")
                add("$stem-boxart")
                add("$cleanStem-boxart")
                add("$stem-thumb")
                add("$cleanStem-thumb")
            }
        }.filter { it.isNotBlank() }.distinct()

        // 1. Check indexed asset directories under configured frontend asset roots (supports RetroHrai!, ES-DE, LaunchBox, Pegasus, category-first, and alias folders)
        assetFileIndex.findAsset(platform, isManual, stemCandidates, extensions)?.let { return it }

        // 2. Pegasus per-game media layout (<romDir>/media/<gameName>/boxFront.* or manual.*)
        val pegasusTargetNames = if (isManual) {
            listOf("manual")
        } else {
            listOf("boxfront", "cover", "poster", "screenshot", "tile")
        }
        val baseDir = bundleRootDir?.parentFile ?: romFile.parentFile
        baseDir?.let { romDir ->
            for (folderName in listOfNotNull(stem, bundleStem, cleanStem, cleanBundleStem, titleOverride).distinct()) {
                val gameMediaDir = File(romDir, "media/$folderName")
                if (!gameMediaDir.isDirectory) continue
                val mediaFiles = assetFileIndex.listDirFiles(gameMediaDir)
                for (targetBase in pegasusTargetNames) {
                    for (ext in extensions) {
                        mediaFiles["$targetBase.$ext"]?.let { return it }
                    }
                }
            }

            // 3. Sibling covers/boxart/images/media/manuals inside the ROM directory itself
            val siblingSubdirs = if (isManual) listOf("manuals", "docs") else listOf("covers", "boxart", "images", "media")
            for (subdir in siblingSubdirs) {
                val folder = File(romDir, subdir)
                if (!folder.isDirectory) continue
                assetFileIndex.findInDir(folder, stemCandidates, extensions)?.let { return it }
            }
        }

        return null
    }

    private sealed interface GameBundleOutcome {
        data object NotABundle : GameBundleOutcome
        data object SkipUpdateOrDlc : GameBundleOutcome
        data class Bundle(val rom: DiscoveredRom) : GameBundleOutcome
    }

    private data class DiscoveredRom(
        val file: File,
        val platform: String,
        val bundleRootDir: File? = null,
        val titleOverride: String? = null,
        val sizeBytes: Long,
        val modifiedAt: Long,
    )

    private class AssetFileIndex(
        private val bucketsByPlatformAndType: Map<Pair<String, Boolean>, List<IndexedAssetDir>>,
    ) {
        private val cachedDirListings = HashMap<String, Map<String, String>>()

        fun findAsset(
            platform: String,
            isManual: Boolean,
            stems: List<String>,
            extensions: List<String>,
        ): String? {
            val dirs = bucketsByPlatformAndType[platform to isManual].orEmpty()
            for (assetDir in dirs) {
                for (cand in stems) {
                    val lowerCand = cand.lowercase()
                    for (ext in extensions) {
                        assetDir.filesByLowerName["$lowerCand.$ext"]?.let { return it }
                    }
                }
            }
            return null
        }

        fun findInDir(
            dir: File,
            stems: List<String>,
            extensions: List<String>,
        ): String? {
            val files = listDirFiles(dir)
            for (cand in stems) {
                val lowerCand = cand.lowercase()
                for (ext in extensions) {
                    files["$lowerCand.$ext"]?.let { return it }
                }
            }
            return null
        }

        fun listDirFiles(dir: File): Map<String, String> {
            val key = dir.absolutePath
            return cachedDirListings.getOrPut(key) {
                dir.listFiles { f -> f.isFile }
                    ?.associate { it.name.lowercase() to it.absolutePath }
                    ?: emptyMap()
            }
        }

        data class IndexedAssetDir(
            val priority: Int,
            val depth: Int,
            val filesByLowerName: Map<String, String>,
        )

        companion object {
            private val MANUAL_DIR_NAMES = setOf("manuals", "manual", "docs")
            private val HIGH_PRIORITY_COVER_NAMES = setOf(
                "covers", "cover", "box - front", "boxfront", "boxart", "box front", "front",
            )
            private val MED_PRIORITY_COVER_NAMES = setOf(
                "box - 3d", "3dboxes", "miximages",
            )
            private val LOW_PRIORITY_COVER_NAMES = setOf(
                "images", "image", "posters", "poster", "thumbnails", "media", "named_boxarts",
            )
            private val FALLBACK_COVER_NAMES = setOf(
                "clear logo", "titlescreens", "screenshots", "screenshot - gameplay", "named_titles", "named_snaps",
            )
            private val NON_COVER_MEDIA_NAMES = setOf("videos", "video", "music", "audio", "wheels", "wheel")

            fun build(assetRoots: List<File>): AssetFileIndex {
                val grouped = HashMap<Pair<String, Boolean>, MutableList<IndexedAssetDir>>()

                for (root in assetRoots) {
                    scanRoot(root, root, depth = 0, maxDepth = 4, out = grouped)
                }

                for ((_, list) in grouped) {
                    list.sortWith(compareBy<IndexedAssetDir> { it.priority }.thenBy { it.depth })
                }
                return AssetFileIndex(grouped)
            }

            private fun scanRoot(
                dir: File,
                root: File,
                depth: Int,
                maxDepth: Int,
                out: MutableMap<Pair<String, Boolean>, MutableList<IndexedAssetDir>>,
            ) {
                if (depth > maxDepth) return
                val children = dir.listFiles() ?: return

                val imageFiles = HashMap<String, String>()
                val manualFiles = HashMap<String, String>()
                for (child in children) {
                    if (child.isDirectory) {
                        if (!child.name.startsWith(".") && child.name.lowercase() !in IGNORED_ASSET_WALK_DIRS) {
                            scanRoot(child, root, depth + 1, maxDepth, out)
                        }
                    } else if (child.isFile) {
                        val ext = child.extension.lowercase()
                        if (ext in COVER_EXTENSIONS) {
                            imageFiles[child.name.lowercase()] = child.absolutePath
                        } else if (ext == "pdf") {
                            manualFiles[child.name.lowercase()] = child.absolutePath
                        }
                    }
                }

                if (imageFiles.isEmpty() && manualFiles.isEmpty()) return

                val relSegments = runCatching { dir.relativeTo(root).path }
                    .getOrNull()
                    ?.split(File.separatorChar)
                    ?.filter { it.isNotEmpty() && it != "." }
                    .orEmpty()

                val platformSlug = relSegments.firstNotNullOfOrNull { seg ->
                    PlatformCatalog.findBySlugOrAlias(seg)?.slug
                } ?: return

                val lowerSegments = relSegments.map { it.lowercase() }
                val isManualDir = lowerSegments.any { it in MANUAL_DIR_NAMES }
                val hasNonCoverDir = lowerSegments.any { it in NON_COVER_MEDIA_NAMES }

                if (manualFiles.isNotEmpty() && (isManualDir || lowerSegments.lastOrNull()?.let { PlatformCatalog.findBySlugOrAlias(it) != null } == true)) {
                    val priority = if (isManualDir) 0 else 2
                    out.getOrPut(platformSlug to true) { mutableListOf() } += IndexedAssetDir(
                        priority = priority,
                        depth = depth,
                        filesByLowerName = manualFiles,
                    )
                }

                if (imageFiles.isNotEmpty() && !hasNonCoverDir && !isManualDir) {
                    val priority = when {
                        lowerSegments.any { it in HIGH_PRIORITY_COVER_NAMES } -> 0
                        lowerSegments.any { it in MED_PRIORITY_COVER_NAMES } -> 1
                        lowerSegments.any { it in LOW_PRIORITY_COVER_NAMES } -> 2
                        lowerSegments.any { it in FALLBACK_COVER_NAMES } -> 3
                        else -> 4
                    }
                    out.getOrPut(platformSlug to false) { mutableListOf() } += IndexedAssetDir(
                        priority = priority,
                        depth = depth,
                        filesByLowerName = imageFiles,
                    )
                }
            }
        }
    }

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
                if (fileName !in GENERIC_BUNDLE_FILENAMES) {
                    byFileNameOnly.putIfAbsent(fileName, meta)
                }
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

        fun findMatch(
            romFile: File,
            platform: String,
            romsRoot: File,
            bundleRootDir: File? = null,
            titleOverride: String? = null,
        ): ScrapedMetadata? {
            byExactPath[romFile.absolutePath]?.let { return it }
            if (bundleRootDir != null) {
                byExactPath[bundleRootDir.absolutePath]?.let { return it }
            }

            val fileName = romFile.name.lowercase()
            if (fileName !in GENERIC_BUNDLE_FILENAMES) {
                byFileNameAndPlatform[fileName to platform]?.let { return it }
                val stem = RomFilenameNormalizer.stripExtension(fileName).lowercase()
                byStemAndPlatform[stem to platform]?.let { return it }
            }

            if (bundleRootDir != null) {
                val bundleFileName = bundleRootDir.name.lowercase()
                byFileNameAndPlatform[bundleFileName to platform]?.let { return it }
                byStemAndPlatform[bundleFileName to platform]?.let { return it }
                val bundleNorm = RomFilenameNormalizer.normalizeForMatching(bundleRootDir.name)
                byNormalizedTitleAndPlatform[bundleNorm to platform]?.let { return it }
            }

            if (!titleOverride.isNullOrBlank()) {
                val overrideNorm = RomFilenameNormalizer.normalizeForMatching(titleOverride)
                byNormalizedTitleAndPlatform[overrideNorm to platform]?.let { return it }
            }

            val titleNorm = RomFilenameNormalizer.normalizeForMatching(romFile.name)
            byNormalizedTitleAndPlatform[titleNorm to platform]?.let { return it }

            val relative = runCatching { romFile.relativeTo(romsRoot).path }.getOrNull()
            if (relative != null) {
                byExactPath[relative]?.let { return it }
            }
            if (fileName !in GENERIC_BUNDLE_FILENAMES) {
                return byFileNameOnly[fileName]
            }
            return null
        }

        companion object {
            private val GENERIC_BUNDLE_FILENAMES = setOf(
                "eboot.bin",
                "param.sfo",
                "ps3_disc.sfb",
                "gambit.rpx",
                "morrowind.esm",
            )
        }
    }

    companion object {
        internal const val INDEXER_VERSION = 3
        internal const val META_STATE_KEY = "__thormcp_index_meta__"
        private const val ASSET_STATE_PREFIX = "asset:"
        private const val PLAYLIST_STATE_PREFIX = "playlist:"

        private val COVER_EXTENSIONS = listOf("png", "jpg", "jpeg", "webp")
        private val MANUAL_EXTENSIONS = listOf("pdf")
        private val CUE_FILE_LINE_REGEX = Regex(
            pattern = """^\s*FILE\s+(?:"([^"]+)"|(\S+))""",
            options = setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE),
        )
        private val IGNORED_ASSET_WALK_DIRS = setOf(
            "saves",
            "states",
            "backup",
            "savestates",
            "cheats",
            "shaders",
            "overlays",
            "remaps",
            "cores",
            "info",
        )
    }
}

package com.thormcp.app.emulators

import android.content.Context
import android.content.pm.PackageManager
import com.thormcp.app.data.prefs.SettingsProvider
import com.thormcp.app.data.prefs.SettingsRepository
import com.thormcp.app.indexer.PlatformCatalog
import com.thormcp.app.indexer.RetroArchPlaylistParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File

@Serializable
data class InstalledEmulator(
    val packageName: String,
    val displayName: String,
    val versionName: String,
    val versionCode: Long,
    val category: String,
    val supportedPlatforms: List<String>,
    val isCustom: Boolean = false,
)

@Serializable
data class DetectedRetroArchCore(
    val coreName: String,
    val fileName: String,
    val path: String,
    val source: String,
    val supportedPlatforms: List<String>,
)

@Serializable
data class EmulatorSnapshot(
    val installedEmulators: List<InstalledEmulator>,
    val retroArchCores: List<DetectedRetroArchCore>,
    val retroArchBasePath: String?,
    val scannedAt: Long,
)

interface EmulatorLookup {
    suspend fun getSnapshot(platformFilter: String? = null): EmulatorSnapshot
    suspend fun findCompatibleEmulators(platform: String): List<InstalledEmulator>
    suspend fun findBestRetroArchCore(platform: String): DetectedRetroArchCore?
}

data class InstalledPackageMetadata(
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val appLabel: String?,
)

interface PackageInspector {
    fun getPackageMetadata(packageName: String): InstalledPackageMetadata?
}

class AndroidPackageInspector(private val context: Context) : PackageInspector {
    override fun getPackageMetadata(packageName: String): InstalledPackageMetadata? {
        val pm = context.packageManager
        val info = runCatching {
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
        }.getOrNull() ?: return null
        val appLabel = info.applicationInfo
            ?.let { runCatching { pm.getApplicationLabel(it).toString() }.getOrNull() }
            ?.takeIf { it.isNotBlank() }
        return InstalledPackageMetadata(
            packageName = packageName,
            versionName = info.versionName ?: "unknown",
            versionCode = info.longVersionCode,
            appLabel = appLabel,
        )
    }
}

class EmulatorDetector(
    private val packageInspector: PackageInspector,
    private val settingsRepository: SettingsProvider,
    private val defaultRetroArchRoot: String = DEFAULT_RETROARCH_ROOT,
) : EmulatorLookup {

    constructor(
        context: Context,
        settingsRepository: SettingsRepository,
    ) : this(
        packageInspector = AndroidPackageInspector(context),
        settingsRepository = settingsRepository,
    )

    override suspend fun getSnapshot(platformFilter: String?): EmulatorSnapshot = withContext(Dispatchers.IO) {
        val settings = settingsRepository.getCurrentSettings()
        val normalizedPlatform = platformFilter?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { PlatformCatalog.normalizePlatform(it) }

        val customPkgs = settings.customEmulatorPackageList
        val candidatePackages = linkedMapOf<String, Boolean>()
        for (descriptor in EmulatorCatalog.knownEmulators) {
            candidatePackages[descriptor.packageName] = false
        }
        for (pkg in customPkgs) {
            candidatePackages.putIfAbsent(pkg, true)
        }

        val retroArchRoots = resolveRetroArchRoots(settings.savesRootPath, defaultRetroArchRoot)
        val existingRetroArchRoot = pickPrimaryRetroArchBasePath(retroArchRoots)
        val allCores = detectRetroArchCores(retroArchRoots, settings.savesRootPath)
        val retroArchCorePlatforms = allCores.flatMapTo(HashSet()) { it.supportedPlatforms }

        val installed = mutableListOf<InstalledEmulator>()
        for ((pkg, isCustom) in candidatePackages) {
            val info = packageInspector.getPackageMetadata(pkg) ?: continue
            val descriptor = EmulatorCatalog.findDescriptor(pkg)
            val category = descriptor?.category ?: if (isCustom) "custom" else "standalone"
            val supported = descriptor?.supportedPlatforms?.toList().orEmpty()

            if (normalizedPlatform != null) {
                if (category == "launcher") continue
                val matchesStatic = normalizedPlatform in supported
                val matchesCore = category == "retroarch" && normalizedPlatform in retroArchCorePlatforms
                val matchesCustom = isCustom && supported.isEmpty()
                if (!matchesStatic && !matchesCore && !matchesCustom) {
                    continue
                }
            }

            installed += InstalledEmulator(
                packageName = pkg,
                displayName = descriptor?.displayName ?: info.appLabel ?: pkg,
                versionName = info.versionName,
                versionCode = info.versionCode,
                category = category,
                supportedPlatforms = supported.sorted(),
                isCustom = isCustom,
            )
        }

        val filteredCores = if (normalizedPlatform == null) {
            allCores
        } else {
            allCores.filter { core -> normalizedPlatform in core.supportedPlatforms }
        }

        EmulatorSnapshot(
            installedEmulators = installed.sortedWith(
                compareBy<InstalledEmulator> { it.category == "launcher" }
                    .thenBy { it.displayName.lowercase() },
            ),
            retroArchCores = filteredCores.sortedBy { it.coreName.lowercase() },
            retroArchBasePath = existingRetroArchRoot,
            scannedAt = System.currentTimeMillis(),
        )
    }

    override suspend fun findCompatibleEmulators(platform: String): List<InstalledEmulator> {
        val normalized = PlatformCatalog.normalizePlatform(platform)
        val snapshot = getSnapshot(platformFilter = normalized)
        return snapshot.installedEmulators.filter { emulator ->
            emulator.category != "launcher"
        }.sortedBy { emulator ->
            // Prefer dedicated standalone emulators over RetroArch when available
            when (emulator.category) {
                "standalone" -> 0
                "retroarch" -> 1
                else -> 2
            }
        }
    }

    override suspend fun findBestRetroArchCore(platform: String): DetectedRetroArchCore? {
        val normalized = PlatformCatalog.normalizePlatform(platform)
        val snapshot = getSnapshot(platformFilter = normalized)
        return snapshot.retroArchCores.firstOrNull { normalized in it.supportedPlatforms }
    }

    internal fun resolveRetroArchRoots(savesRootPath: String, defaultRoot: String = DEFAULT_RETROARCH_ROOT): List<String> {
        val candidates = linkedSetOf<String>()
        if (defaultRoot.isNotBlank()) {
            candidates += defaultRoot
        }
        val trimmedSaves = savesRootPath.trim()
        if (trimmedSaves.isNotEmpty()) {
            val savesDir = File(trimmedSaves)
            savesDir.parentFile?.let { parent ->
                if (parent.parentFile != null && parent.absolutePath.isNotEmpty()) {
                    candidates += parent.absolutePath
                }
            }
            candidates += trimmedSaves
        }
        return candidates.toList()
    }

    internal fun pickPrimaryRetroArchBasePath(candidateRoots: List<String>): String? {
        var bestPath: String? = null
        var bestScore = -1
        var firstExisting: String? = null

        for (path in candidateRoots) {
            val dir = File(path)
            if (!dir.isDirectory) continue
            if (firstExisting == null) firstExisting = dir.absolutePath

            var score = 0
            if (File(dir, "cores").isDirectory) score += 4
            if (File(dir, "config").isDirectory) score += 3
            if (File(dir, "playlists").isDirectory) score += 3
            if (File(dir, "retroarch.cfg").isFile) score += 3
            if (File(dir, "info").isDirectory) score += 2
            if (
                File(dir, "saves").isDirectory ||
                File(dir, "Saves").isDirectory ||
                File(dir, "states").isDirectory ||
                File(dir, "States").isDirectory
            ) {
                score += 1
            }

            if (score > bestScore) {
                bestScore = score
                bestPath = dir.absolutePath
            }
        }
        return if (bestScore > 0) bestPath else firstExisting
    }

    private fun detectRetroArchCores(
        roots: List<String>,
        savesRootPath: String,
    ): List<DetectedRetroArchCore> {
        val coresByName = LinkedHashMap<String, DetectedRetroArchCore>()

        for (rootPath in roots) {
            val root = File(rootPath)
            if (!root.isDirectory) continue

            // 1. Direct .so cores under <RetroArch>/cores/
            val coresDir = File(root, "cores")
            coresDir.listFiles { f -> f.isFile && f.extension.equals("so", ignoreCase = true) }
                ?.forEach { file ->
                    val name = file.nameWithoutExtension.removeSuffix("_libretro_android")
                    coresByName[name.lowercase()] = DetectedRetroArchCore(
                        coreName = name,
                        fileName = file.name,
                        path = file.absolutePath,
                        source = "cores_dir",
                        supportedPlatforms = EmulatorCatalog.inferPlatformsForCore(name).sorted(),
                    )
                }

            // 2. Playlist references in <RetroArch>/playlists/*.lpl
            val playlistsDir = File(root, "playlists")
            playlistsDir.listFiles { f -> f.isFile && f.extension.equals("lpl", ignoreCase = true) }
                ?.forEach { lpl ->
                    val text = runCatching { lpl.readText() }.getOrNull() ?: return@forEach
                    val entries = RetroArchPlaylistParser.parse(text, lpl.name)
                    for (entry in entries) {
                        val corePath = entry.corePath ?: continue
                        val fileName = File(corePath).name
                        val coreName = entry.coreName ?: fileName.removeSuffix(".so").removeSuffix("_libretro_android")
                        val platforms = linkedSetOf<String>()
                        platforms += EmulatorCatalog.inferPlatformsForCore(coreName)
                        entry.platformHint?.let { platforms += it }
                        coresByName.putIfAbsent(
                            coreName.lowercase(),
                            DetectedRetroArchCore(
                                coreName = coreName,
                                fileName = fileName,
                                path = corePath,
                                source = "playlist:${lpl.name}",
                                supportedPlatforms = platforms.sorted(),
                            ),
                        )
                    }
                }

            // 3. Config folders in <RetroArch>/config/<CoreDisplayName>/ (created for used cores)
            val configDir = File(root, "config")
            configDir.listFiles { f -> f.isDirectory && !f.name.startsWith(".") }
                ?.forEach { dir ->
                    val key = dir.name.lowercase()
                    if (key !in coresByName && key !in IGNORED_CORE_DIR_NAMES) {
                        coresByName.putIfAbsent(
                            key,
                            DetectedRetroArchCore(
                                coreName = dir.name,
                                fileName = EmulatorCatalog.inferCoreSoFileName(dir.name),
                                path = dir.absolutePath,
                                source = "config_dir",
                                supportedPlatforms = EmulatorCatalog.inferPlatformsForCore(dir.name).sorted(),
                            ),
                        )
                    }
                }
        }

        // 3b. Save/state core subdirectories (e.g. RetroArch/Saves/Geargrafx/ or RetroArch/states/Snes9x/)
        val saveParentCandidates = linkedSetOf<File>()
        if (savesRootPath.isNotBlank()) {
            saveParentCandidates += File(savesRootPath.trim())
        }
        for (rootPath in roots) {
            val root = File(rootPath)
            saveParentCandidates += File(root, "saves")
            saveParentCandidates += File(root, "Saves")
            saveParentCandidates += File(root, "states")
            saveParentCandidates += File(root, "States")
        }
        val visitedSaveParents = HashSet<String>()
        for (parent in saveParentCandidates) {
            if (!parent.isDirectory) continue
            val canonical = runCatching { parent.canonicalPath }.getOrElse { parent.absolutePath }
            if (!visitedSaveParents.add(canonical)) continue
            parent.listFiles { f -> f.isDirectory && !f.name.startsWith(".") }
                ?.forEach { dir ->
                    val key = dir.name.lowercase()
                    if (key in coresByName || key in IGNORED_CORE_DIR_NAMES) return@forEach
                    val knownPlatforms = EmulatorCatalog.inferPlatformsForKnownCore(dir.name)
                    if (knownPlatforms.isNotEmpty()) {
                        coresByName.putIfAbsent(
                            key,
                            DetectedRetroArchCore(
                                coreName = dir.name,
                                fileName = EmulatorCatalog.inferCoreSoFileName(dir.name),
                                path = dir.absolutePath,
                                source = "saves_dir",
                                supportedPlatforms = knownPlatforms.sorted(),
                            ),
                        )
                    }
                }
        }

        // 4. .info files in <RetroArch>/info/ if earlier sources didn't list any cores
        if (coresByName.isEmpty()) {
            for (rootPath in roots) {
                val infoDir = File(rootPath, "info")
                if (!infoDir.isDirectory) continue
                infoDir.listFiles { f -> f.isFile && f.extension.equals("info", ignoreCase = true) }
                    ?.take(60)
                    ?.forEach { infoFile ->
                        val coreId = infoFile.nameWithoutExtension.removeSuffix("_libretro")
                        coresByName.putIfAbsent(
                            coreId.lowercase(),
                            DetectedRetroArchCore(
                                coreName = coreId,
                                fileName = "${coreId}_libretro_android.so",
                                path = infoFile.absolutePath,
                                source = "info_dir",
                                supportedPlatforms = EmulatorCatalog.inferPlatformsForCore(coreId).sorted(),
                            ),
                        )
                    }
            }
        }

        return coresByName.values.toList()
    }

    companion object {
        const val DEFAULT_RETROARCH_ROOT = "/storage/emulated/0/RetroArch"
        private val IGNORED_CORE_DIR_NAMES = setOf(
            "remaps",
            "overlays",
            "shaders",
            "saves",
            "states",
            "backup",
            "savestates",
        )
    }
}

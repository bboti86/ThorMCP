package com.thormcp.app.emulators

import android.content.Context
import android.content.pm.PackageManager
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

class EmulatorDetector(
    private val context: Context,
    private val settingsRepository: SettingsRepository,
) {
    suspend fun getSnapshot(platformFilter: String? = null): EmulatorSnapshot = withContext(Dispatchers.IO) {
        val settings = settingsRepository.getCurrentSettings()
        val pm = context.packageManager
        val normalizedPlatform = platformFilter?.let { PlatformCatalog.normalizePlatform(it) }

        val customPkgs = settings.customEmulatorPackageList
        val candidatePackages = linkedMapOf<String, Boolean>()
        for (descriptor in EmulatorCatalog.knownEmulators) {
            candidatePackages[descriptor.packageName] = false
        }
        for (pkg in customPkgs) {
            candidatePackages.putIfAbsent(pkg, true)
        }

        val installed = mutableListOf<InstalledEmulator>()
        for ((pkg, isCustom) in candidatePackages) {
            val info = getPackageInfoOrNull(pm, pkg) ?: continue
            val descriptor = EmulatorCatalog.findDescriptor(pkg)
            val appLabel = info.applicationInfo
                ?.let { runCatching { pm.getApplicationLabel(it).toString() }.getOrNull() }
                ?.takeIf { it.isNotBlank() }

            val supported = descriptor?.supportedPlatforms?.toList().orEmpty()
            if (normalizedPlatform != null && supported.isNotEmpty() && normalizedPlatform !in supported) {
                continue
            }

            installed += InstalledEmulator(
                packageName = pkg,
                displayName = descriptor?.displayName ?: appLabel ?: pkg,
                versionName = info.versionName ?: "unknown",
                versionCode = info.longVersionCode,
                category = descriptor?.category ?: if (isCustom) "custom" else "standalone",
                supportedPlatforms = supported.sorted(),
                isCustom = isCustom,
            )
        }

        val retroArchRoots = linkedSetOf(
            settings.savesRootPath,
            "/storage/emulated/0/RetroArch",
        ).filter { it.isNotBlank() }

        val existingRetroArchRoot = retroArchRoots.firstOrNull { File(it).isDirectory }
        val allCores = detectRetroArchCores(retroArchRoots)
        val filteredCores = if (normalizedPlatform == null) {
            allCores
        } else {
            allCores.filter { core ->
                core.supportedPlatforms.isEmpty() || normalizedPlatform in core.supportedPlatforms
            }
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

    suspend fun findCompatibleEmulators(platform: String): List<InstalledEmulator> {
        val normalized = PlatformCatalog.normalizePlatform(platform)
        val snapshot = getSnapshot(platformFilter = null)
        return snapshot.installedEmulators.filter { emulator ->
            emulator.category != "launcher" &&
                (normalized in emulator.supportedPlatforms || emulator.isCustom)
        }.sortedBy { emulator ->
            // Prefer dedicated standalone emulators over RetroArch when available
            when (emulator.category) {
                "standalone" -> 0
                "retroarch" -> 1
                else -> 2
            }
        }
    }

    suspend fun findBestRetroArchCore(platform: String): DetectedRetroArchCore? {
        val normalized = PlatformCatalog.normalizePlatform(platform)
        val snapshot = getSnapshot(platformFilter = normalized)
        return snapshot.retroArchCores.firstOrNull { normalized in it.supportedPlatforms }
    }

    private fun getPackageInfoOrNull(pm: PackageManager, packageName: String) =
        runCatching {
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
        }.getOrNull()

    private fun detectRetroArchCores(roots: List<String>): List<DetectedRetroArchCore> {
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
                    if (key !in coresByName && key !in setOf("remaps", "overlays", "shaders")) {
                        coresByName.putIfAbsent(
                            key,
                            DetectedRetroArchCore(
                                coreName = dir.name,
                                fileName = "${key.replace(' ', '_')}_libretro_android.so",
                                path = dir.absolutePath,
                                source = "config_dir",
                                supportedPlatforms = EmulatorCatalog.inferPlatformsForCore(dir.name).sorted(),
                            ),
                        )
                    }
                }

            // 4. .info files in <RetroArch>/info/ if cores_dir/playlists didn't already list any
            val infoDir = File(root, "info")
            if (coresByName.isEmpty() && infoDir.isDirectory) {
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
}

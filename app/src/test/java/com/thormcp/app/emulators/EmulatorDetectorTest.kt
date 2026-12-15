package com.thormcp.app.emulators

import com.thormcp.app.data.prefs.AppSettings
import com.thormcp.app.data.prefs.SettingsProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class EmulatorDetectorTest {

    private lateinit var tempRoot: File

    @Before
    fun setUp() {
        tempRoot = Files.createTempDirectory("thormcp_emudetect_test").toFile()
    }

    @After
    fun tearDown() {
        tempRoot.deleteRecursively()
    }

    private class FakeSettingsProvider(private val settings: AppSettings) : SettingsProvider {
        override suspend fun getCurrentSettings(): AppSettings = settings
    }

    private class FakePackageInspector(
        private val installed: Map<String, InstalledPackageMetadata>,
    ) : PackageInspector {
        override fun getPackageMetadata(packageName: String): InstalledPackageMetadata? = installed[packageName]
    }

    @Test
    fun `platform filter excludes launchers and resolves new Atari and pcenginecd platforms`() = runBlocking {
        val packages = mapOf(
            "com.nendo.argosy" to InstalledPackageMetadata("com.nendo.argosy", "1.0", 1L, "Argosy"),
            "com.retrohrai.launcher" to InstalledPackageMetadata("com.retrohrai.launcher", "1.0", 2L, "RetroHrai!"),
            "dev.nxnative.android.peanuts" to InstalledPackageMetadata("dev.nxnative.android.peanuts", "0.2.1", 3L, "Peanuts Native"),
            "aenu.aps3e" to InstalledPackageMetadata("aenu.aps3e", "1.2", 4L, "aPS3e"),
            "com.retroarch.aarch64" to InstalledPackageMetadata("com.retroarch.aarch64", "1.19.1", 5L, "RetroArch (AArch64)"),
        )
        val detector = EmulatorDetector(
            packageInspector = FakePackageInspector(packages),
            settingsRepository = FakeSettingsProvider(AppSettings(savesRootPath = tempRoot.absolutePath)),
            defaultRetroArchRoot = File(tempRoot, "RetroArch").absolutePath,
        )

        // Unfiltered includes launchers alongside emulators
        val allSnapshot = detector.getSnapshot(platformFilter = null)
        assertEquals(5, allSnapshot.installedEmulators.size)
        assertEquals(2, allSnapshot.installedEmulators.count { it.category == "launcher" })

        // Filtered excludes launchers cleanly
        val switchSnapshot = detector.getSnapshot(platformFilter = "switch")
        assertEquals(listOf("dev.nxnative.android.peanuts"), switchSnapshot.installedEmulators.map { it.packageName })
        assertFalse(switchSnapshot.installedEmulators.any { it.category == "launcher" })

        val ps3Snapshot = detector.getSnapshot(platformFilter = "ps3")
        assertEquals(listOf("aenu.aps3e"), ps3Snapshot.installedEmulators.map { it.packageName })

        val atariSnapshot = detector.getSnapshot(platformFilter = "atari2600")
        assertEquals(listOf("com.retroarch.aarch64"), atariSnapshot.installedEmulators.map { it.packageName })

        val pceCdCompatible = detector.findCompatibleEmulators("pcenginecd")
        assertEquals(listOf("com.retroarch.aarch64"), pceCdCompatible.map { it.packageName })
    }

    @Test
    fun `retroArchBasePath prefers root with config and playlists and detects Geargrafx from saves dir`() = runBlocking {
        val defaultRa = File(tempRoot, "RetroArch").apply {
            mkdirs()
            File(this, "config/Snes9x").mkdirs()
            File(this, "playlists").mkdirs()
        }
        val customSaves = File(tempRoot, "Systems/Assets/RetroArch/Saves").apply {
            mkdirs()
            File(this, "Geargrafx").mkdirs()
            File(this, "snes").mkdirs() // platform-named save folder should NOT be detected as a core
        }

        val detector = EmulatorDetector(
            packageInspector = FakePackageInspector(
                mapOf(
                    "com.retroarch.aarch64" to InstalledPackageMetadata("com.retroarch.aarch64", "1.19.1", 5L, "RetroArch"),
                ),
            ),
            settingsRepository = FakeSettingsProvider(AppSettings(savesRootPath = customSaves.absolutePath)),
            defaultRetroArchRoot = defaultRa.absolutePath,
        )

        val snapshot = detector.getSnapshot()
        assertEquals(defaultRa.absolutePath, snapshot.retroArchBasePath)

        val coreNames = snapshot.retroArchCores.map { it.coreName }
        assertTrue(coreNames.contains("Snes9x"))
        assertTrue(coreNames.contains("Geargrafx"))
        assertFalse(coreNames.contains("snes"))

        val pceCdSnapshot = detector.getSnapshot(platformFilter = "pcenginecd")
        val geargrafx = pceCdSnapshot.retroArchCores.firstOrNull { it.coreName == "Geargrafx" }
        assertEquals("geargrafx_libretro_android.so", geargrafx?.fileName)
        assertEquals("saves_dir", geargrafx?.source)
        assertEquals(listOf("pcengine", "pcenginecd"), geargrafx?.supportedPlatforms)
    }
}

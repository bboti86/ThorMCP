package com.thormcp.app.emulators

import com.thormcp.app.data.db.GameEntity
import com.thormcp.app.data.prefs.AppSettings
import com.thormcp.app.data.prefs.SettingsProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class GameLauncherTest {

    private lateinit var tempRoot: File

    @Before
    fun setUp() {
        tempRoot = Files.createTempDirectory("thormcp_launcher_test").toFile()
    }

    @After
    fun tearDown() {
        tempRoot.deleteRecursively()
    }

    private class FakeSettingsProvider(private var current: AppSettings) : SettingsProvider {
        override suspend fun getCurrentSettings(): AppSettings = current
    }

    private class FakePackageInspector(
        private val installed: Map<String, InstalledPackageMetadata>,
    ) : PackageInspector {
        override fun getPackageMetadata(packageName: String): InstalledPackageMetadata? = installed[packageName]
    }

    private class RecordingLaunchBridge(
        var allowDirectLaunch: Boolean = true,
        var resolvableRetroArch: Boolean = true,
        var resolvableView: Boolean = true,
        var resolvableMain: Boolean = true,
        var notificationPostSuccess: Boolean = true,
    ) : LaunchPlatformBridge {
        var startedRetroArchSpec: RetroArchLaunchSpec? = null
        var startedViewCount = 0
        var startedMainCount = 0
        var postedRetroArchNotification: RetroArchLaunchSpec? = null
        var postedViewNotificationCount = 0
        var postedMainNotificationCount = 0

        override fun canStartActivityDirectly(): Boolean = allowDirectLaunch

        override fun canResolveRetroArch(packageName: String): Boolean = resolvableRetroArch

        override fun startRetroArch(packageName: String, spec: RetroArchLaunchSpec): Boolean {
            startedRetroArchSpec = spec
            return true
        }

        override fun postRetroArchNotification(
            game: GameEntity,
            emulatorName: String,
            packageName: String,
            spec: RetroArchLaunchSpec,
        ): Boolean {
            postedRetroArchNotification = spec
            return notificationPostSuccess
        }

        override fun canResolveView(packageName: String, romFile: File): Boolean = resolvableView

        override fun startView(packageName: String, romFile: File): Boolean {
            startedViewCount++
            return true
        }

        override fun postViewNotification(
            game: GameEntity,
            emulatorName: String,
            packageName: String,
            romFile: File,
        ): Boolean {
            postedViewNotificationCount++
            return notificationPostSuccess
        }

        override fun canResolveMain(packageName: String): Boolean = resolvableMain

        override fun startMain(packageName: String, romPath: String): Boolean {
            startedMainCount++
            return true
        }

        override fun postMainNotification(
            game: GameEntity,
            emulatorName: String,
            packageName: String,
            romPath: String,
        ): Boolean {
            postedMainNotificationCount++
            return notificationPostSuccess
        }
    }

    @Test
    fun `background BAL block posts notification_prompt and never reports launched true`() = runBlocking {
        val romFile = File(tempRoot, "ROMs/snes/Super Mario World (USA).sfc").apply {
            parentFile!!.mkdirs()
            writeBytes(ByteArray(128))
        }
        val raRoot = File(tempRoot, "RetroArch").apply { mkdirs() }
        val customSaves = File(tempRoot, "Systems/Assets/RetroArch/Saves").apply { mkdirs() }

        val detector = EmulatorDetector(
            packageInspector = FakePackageInspector(
                mapOf(
                    "com.retroarch.aarch64" to InstalledPackageMetadata("com.retroarch.aarch64", "1.19.1", 100L, "RetroArch"),
                ),
            ),
            settingsRepository = FakeSettingsProvider(AppSettings(savesRootPath = customSaves.absolutePath)),
            defaultRetroArchRoot = raRoot.absolutePath,
        )
        val bridge = RecordingLaunchBridge(allowDirectLaunch = false)
        val launcher = GameLauncher(
            emulatorDetector = detector,
            settingsRepository = FakeSettingsProvider(AppSettings(savesRootPath = customSaves.absolutePath)),
            bridge = bridge,
            defaultRetroArchDir = raRoot.absolutePath,
        )

        val game = GameEntity(
            id = 2852L,
            title = "Super Mario World",
            normalizedTitle = "super mario world",
            platform = "snes",
            romPath = romFile.absolutePath,
            fileSizeBytes = 128L,
        )

        val result = launcher.launchGame(game)

        assertFalse(result.launched)
        assertEquals("notification_prompt", result.launchMethod)
        assertEquals("com.retroarch.aarch64", result.emulatorPackage)
        assertNotNull(bridge.postedRetroArchNotification)
        assertEquals(null, bridge.startedRetroArchSpec)
        assertEquals(0, bridge.startedViewCount)
        assertTrue(result.message.contains("Tap to launch Super Mario World"))
        assertTrue(result.message.contains("Overlay"))
    }

    @Test
    fun `foreground or overlay launch uses detected core fileName and resolves RetroArch config path`() = runBlocking {
        val gbRom = File(tempRoot, "ROMs/gb/Link's Awakening.gb").apply {
            parentFile!!.mkdirs()
            writeBytes(ByteArray(256))
        }
        val raRoot = File(tempRoot, "RetroArch").apply {
            mkdirs()
            File(this, "config/Gambatte").mkdirs()
            File(this, "retroarch.cfg").writeText("video_driver = \"vulkan\"")
        }
        val customSaves = File(tempRoot, "Systems/Assets/RetroArch/Saves").apply { mkdirs() }
        val settingsProvider = FakeSettingsProvider(AppSettings(savesRootPath = customSaves.absolutePath))

        val detector = EmulatorDetector(
            packageInspector = FakePackageInspector(
                mapOf(
                    "com.retroarch.aarch64" to InstalledPackageMetadata("com.retroarch.aarch64", "1.19.1", 100L, "RetroArch"),
                ),
            ),
            settingsRepository = settingsProvider,
            defaultRetroArchRoot = raRoot.absolutePath,
        )
        val bridge = RecordingLaunchBridge(allowDirectLaunch = true)
        val launcher = GameLauncher(
            emulatorDetector = detector,
            settingsRepository = settingsProvider,
            bridge = bridge,
            defaultRetroArchDir = raRoot.absolutePath,
        )

        val result = launcher.launchGame(
            GameEntity(
                id = 679L,
                title = "Legend of Zelda, The - Link's Awakening",
                normalizedTitle = "legend of zelda link s awakening",
                platform = "gb",
                romPath = gbRom.absolutePath,
                fileSizeBytes = 256L,
            ),
        )

        assertTrue(result.launched)
        assertEquals("RetroActivityFuture", result.launchMethod)
        val spec = bridge.startedRetroArchSpec!!
        assertEquals(
            "/data/data/com.retroarch.aarch64/cores/gambatte_libretro_android.so",
            spec.corePath,
        )
        assertEquals(File(raRoot, "retroarch.cfg").absolutePath, spec.configFilePath)
    }

    @Test
    fun `resolveRetroArchConfigPath checks savesRoot parent defaultDir then package fallback`() {
        val customRoot = File(tempRoot, "Systems/Assets/RetroArch").apply { mkdirs() }
        val savesDir = File(customRoot, "Saves").apply { mkdirs() }
        val defaultRa = File(tempRoot, "RetroArch").apply { mkdirs() }

        // 4. Fallback when none exist
        assertEquals(
            "/storage/emulated/0/Android/data/com.retroarch.aarch64/files/retroarch.cfg",
            resolveRetroArchConfigPath(savesDir.absolutePath, "com.retroarch.aarch64", defaultRa.absolutePath),
        )

        // 3. Default RetroArch root
        val defaultCfg = File(defaultRa, "retroarch.cfg").apply { writeText("# default") }
        assertEquals(
            defaultCfg.absolutePath,
            resolveRetroArchConfigPath(savesDir.absolutePath, "com.retroarch.aarch64", defaultRa.absolutePath),
        )

        // 2. Parent of savesRootPath
        val parentCfg = File(customRoot, "retroarch.cfg").apply { writeText("# parent") }
        assertEquals(
            parentCfg.absolutePath,
            resolveRetroArchConfigPath(savesDir.absolutePath, "com.retroarch.aarch64", defaultRa.absolutePath),
        )

        // 1. Direct savesRootPath
        val directCfg = File(savesDir, "retroarch.cfg").apply { writeText("# direct") }
        assertEquals(
            directCfg.absolutePath,
            resolveRetroArchConfigPath(savesDir.absolutePath, "com.retroarch.aarch64", defaultRa.absolutePath),
        )
    }

    @Test
    fun `resolveRetroArchCorePath prefers so path then detected fileName then platform default`() {
        val directSoCore = DetectedRetroArchCore(
            coreName = "gambatte",
            fileName = "gambatte_libretro_android.so",
            path = "/custom/cores/gambatte_libretro_android.so",
            source = "cores_dir",
            supportedPlatforms = listOf("gb", "gbc"),
        )
        assertEquals(
            "/custom/cores/gambatte_libretro_android.so",
            resolveRetroArchCorePath("com.retroarch.aarch64", "gb", directSoCore),
        )

        val saveDirCore = DetectedRetroArchCore(
            coreName = "Geargrafx",
            fileName = "geargrafx_libretro_android.so",
            path = "/storage/emulated/0/Systems/Assets/RetroArch/Saves/Geargrafx",
            source = "saves_dir",
            supportedPlatforms = listOf("pcengine", "pcenginecd"),
        )
        assertEquals(
            "/data/data/com.retroarch.aarch64/cores/geargrafx_libretro_android.so",
            resolveRetroArchCorePath("com.retroarch.aarch64", "pcenginecd", saveDirCore),
        )

        assertEquals(
            "/data/data/com.retroarch.aarch64/cores/mednafen_pce_fast_libretro_android.so",
            resolveRetroArchCorePath("com.retroarch.aarch64", "pcenginecd", null),
        )
    }
}

package com.thormcp.app.emulators

import com.thormcp.app.indexer.PlatformCatalog

data class EmulatorDescriptor(
    val packageName: String,
    val displayName: String,
    val supportedPlatforms: Set<String>,
    val category: String,
    val launchActivity: String? = null,
)

object EmulatorCatalog {

    val knownEmulators: List<EmulatorDescriptor> = listOf(
        EmulatorDescriptor(
            packageName = "com.retrohrai.launcher",
            displayName = "RetroHrai!",
            supportedPlatforms = emptySet(),
            category = "launcher",
        ),
        EmulatorDescriptor(
            packageName = "org.es_de.frontend",
            displayName = "ES-DE",
            supportedPlatforms = emptySet(),
            category = "launcher",
        ),
        EmulatorDescriptor(
            packageName = "org.es_de.frontend.galaxy",
            displayName = "ES-DE (Galaxy Store)",
            supportedPlatforms = emptySet(),
            category = "launcher",
        ),
        EmulatorDescriptor(
            packageName = "com.magneticchen.daijishou",
            displayName = "Daijishō",
            supportedPlatforms = emptySet(),
            category = "launcher",
        ),
        EmulatorDescriptor(
            packageName = "com.radikal.gamelauncher",
            displayName = "Beacon Game Launcher",
            supportedPlatforms = emptySet(),
            category = "launcher",
        ),
        EmulatorDescriptor(
            packageName = "com.unbrokensoftware.launchbox",
            displayName = "LaunchBox",
            supportedPlatforms = emptySet(),
            category = "launcher",
        ),
        EmulatorDescriptor(
            packageName = "org.pegasus_frontend.android",
            displayName = "Pegasus Frontend",
            supportedPlatforms = emptySet(),
            category = "launcher",
        ),
        EmulatorDescriptor(
            packageName = "com.retroloungelab.resetcollection",
            displayName = "RESET Collection",
            supportedPlatforms = emptySet(),
            category = "launcher",
        ),
        EmulatorDescriptor(
            packageName = "net.floatingpoint.android.arcturus",
            displayName = "ARC Browser",
            supportedPlatforms = emptySet(),
            category = "launcher",
        ),
        EmulatorDescriptor(
            packageName = "com.nendo.argosy",
            displayName = "Argosy Launcher",
            supportedPlatforms = emptySet(),
            category = "launcher",
        ),
        EmulatorDescriptor(
            packageName = "com.droiddeck.launcher",
            displayName = "DroidDeck",
            supportedPlatforms = emptySet(),
            category = "launcher",
        ),
        EmulatorDescriptor(
            packageName = "rip.moth.cocoonshell",
            displayName = "Cocoon FE",
            supportedPlatforms = emptySet(),
            category = "launcher",
        ),
        EmulatorDescriptor(
            packageName = "com.iisulauncher",
            displayName = "iiSU",
            supportedPlatforms = emptySet(),
            category = "launcher",
        ),
        EmulatorDescriptor(
            packageName = "com.k2.consolelauncher",
            displayName = "Console Launcher",
            supportedPlatforms = emptySet(),
            category = "launcher",
        ),
        EmulatorDescriptor(
            packageName = "dev.cannoli.scorza",
            displayName = "Cannoli",
            supportedPlatforms = emptySet(),
            category = "launcher",
        ),
        EmulatorDescriptor(
            packageName = "com.neogamelab.neostation",
            displayName = "NeoStation",
            supportedPlatforms = emptySet(),
            category = "launcher",
        ),
        EmulatorDescriptor(
            packageName = "com.quiverlauncher.app",
            displayName = "Quiver Launcher",
            supportedPlatforms = emptySet(),
            category = "launcher",
        ),
        EmulatorDescriptor(
            packageName = "com.ruby.wavelauncher",
            displayName = "Wave Launcher",
            supportedPlatforms = emptySet(),
            category = "launcher",
        ),
        EmulatorDescriptor(
            packageName = "fyi.slot.konkr",
            displayName = "SLOT.",
            supportedPlatforms = emptySet(),
            category = "launcher",
        ),
        EmulatorDescriptor(
            packageName = "com.zneko.launcher",
            displayName = "ZNeko Launcher",
            supportedPlatforms = emptySet(),
            category = "launcher",
        ),
        EmulatorDescriptor(
            packageName = "org.retroshelf.app",
            displayName = "RetroShelf",
            supportedPlatforms = emptySet(),
            category = "launcher",
        ),
        EmulatorDescriptor(
            packageName = "com.retroarch",
            displayName = "RetroArch",
            supportedPlatforms = setOf(
                "nes", "snes", "gb", "gbc", "gba", "nds", "n64", "psx",
                "genesis", "sms", "gamegear", "segacd", "saturn", "dreamcast",
                "arcade", "neogeo", "pcengine", "pcenginecd",
                "atari2600", "atari5200", "atari7800", "scummvm", "dos", "pico8",
            ),
            category = "retroarch",
            launchActivity = "com.retroarch.browser.retroactivity.RetroActivityFuture",
        ),
        EmulatorDescriptor(
            packageName = "com.retroarch.aarch64",
            displayName = "RetroArch (AArch64)",
            supportedPlatforms = setOf(
                "nes", "snes", "gb", "gbc", "gba", "nds", "n64", "psx",
                "genesis", "sms", "gamegear", "segacd", "saturn", "dreamcast",
                "arcade", "neogeo", "pcengine", "pcenginecd",
                "atari2600", "atari5200", "atari7800", "scummvm", "dos", "pico8",
            ),
            category = "retroarch",
            launchActivity = "com.retroarch.browser.retroactivity.RetroActivityFuture",
        ),
        EmulatorDescriptor(
            packageName = "com.retroarch.ra32",
            displayName = "RetroArch (32-bit)",
            supportedPlatforms = setOf(
                "nes", "snes", "gb", "gbc", "gba", "nds", "n64", "psx",
                "genesis", "sms", "gamegear", "segacd", "arcade", "neogeo",
                "pcengine", "pcenginecd", "atari2600", "atari5200", "atari7800",
            ),
            category = "retroarch",
            launchActivity = "com.retroarch.browser.retroactivity.RetroActivityFuture",
        ),
        EmulatorDescriptor(
            packageName = "org.ppsspp.ppsspp",
            displayName = "PPSSPP",
            supportedPlatforms = setOf("psp"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "org.ppsspp.ppssppgold",
            displayName = "PPSSPP Gold",
            supportedPlatforms = setOf("psp"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "xyz.aethersx2.android",
            displayName = "AetherSX2 / NetherSX2",
            supportedPlatforms = setOf("ps2"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "xyz.nethersx2.android",
            displayName = "NetherSX2",
            supportedPlatforms = setOf("ps2"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "xyz.aethersx2.tturnip",
            displayName = "NetherSX2 Turnip",
            supportedPlatforms = setOf("ps2"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "com.armsx2",
            displayName = "ARMSX2",
            supportedPlatforms = setOf("ps2"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "com.armsx2.android",
            displayName = "ARMSX2",
            supportedPlatforms = setOf("ps2"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "aenu.aps3e",
            displayName = "aPS3e",
            supportedPlatforms = setOf("ps3"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "aenu.aps3e.premium",
            displayName = "aPS3e Premium",
            supportedPlatforms = setOf("ps3"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "com.armsx3",
            displayName = "ARMSX3",
            supportedPlatforms = setOf("ps3"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "net.rpcsx",
            displayName = "RPCSX",
            supportedPlatforms = setOf("ps3"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "org.azahar_emu.azahar",
            displayName = "Azahar 3DS",
            supportedPlatforms = setOf("3ds"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "org.azahar.emu",
            displayName = "Azahar 3DS",
            supportedPlatforms = setOf("3ds"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "io.github.azahar_emu.azahar",
            displayName = "Azahar 3DS",
            supportedPlatforms = setOf("3ds"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "io.github.lime3ds.android",
            displayName = "Lime3DS",
            supportedPlatforms = setOf("3ds"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "org.citra.citra_emu",
            displayName = "Citra",
            supportedPlatforms = setOf("3ds"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "com.dsemu.drastic",
            displayName = "DraStic",
            supportedPlatforms = setOf("nds"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "me.magnum.melonds",
            displayName = "melonDS",
            supportedPlatforms = setOf("nds"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "me.magnum.melonds.nightly",
            displayName = "melonDS Nightly",
            supportedPlatforms = setOf("nds"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "me.magnum.melondualds",
            displayName = "WatermelonDS",
            supportedPlatforms = setOf("nds"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "org.vita3k.emulator",
            displayName = "Vita3K",
            supportedPlatforms = setOf("vita"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "is.xyz.omw",
            displayName = "OpenMW",
            supportedPlatforms = setOf("openmw"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "is.xyz.omw_nightly",
            displayName = "OpenMW Nightly",
            supportedPlatforms = setOf("openmw"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "org.openmw.ds",
            displayName = "OpenMW-DS",
            supportedPlatforms = setOf("openmw"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "com.alpha3.launcher",
            displayName = "OpenMW-DS (Legacy)",
            supportedPlatforms = setOf("openmw"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "org.scummvm.scummvm",
            displayName = "ScummVM",
            supportedPlatforms = setOf("scummvm"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "dev.nxnative.android.peanuts",
            displayName = "Peanuts Native",
            supportedPlatforms = setOf("switch"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "dev.eden.eden_emulator",
            displayName = "Eden",
            supportedPlatforms = setOf("switch"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "org.eden.emulator",
            displayName = "Eden",
            supportedPlatforms = setOf("switch"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "dev.igawa6.edenduo",
            displayName = "Eden Duo",
            supportedPlatforms = setOf("switch"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "org.sudachi.sudachi_emu",
            displayName = "Sudachi",
            supportedPlatforms = setOf("switch"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "org.citron.citron_emu",
            displayName = "Citron",
            supportedPlatforms = setOf("switch"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "org.yuzu.yuzu_emu",
            displayName = "Yuzu",
            supportedPlatforms = setOf("switch"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "org.dolphinemu.dolphinemu",
            displayName = "Dolphin",
            supportedPlatforms = setOf("gc", "wii"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "info.cemu.cemu",
            displayName = "Cemu",
            supportedPlatforms = setOf("wiiu"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "com.github.stenzek.duckstation",
            displayName = "DuckStation",
            supportedPlatforms = setOf("psx"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "com.nanodata.armsx",
            displayName = "ARMSX1",
            supportedPlatforms = setOf("psx"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "org.mupen64plusae.v3.fzurita",
            displayName = "M64Plus FZ",
            supportedPlatforms = setOf("n64"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "org.mupen64plusae.v3.fzurita.pro",
            displayName = "M64Plus FZ Pro",
            supportedPlatforms = setOf("n64"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "com.flycast.emulator",
            displayName = "Flycast",
            supportedPlatforms = setOf("dreamcast", "arcade"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "io.recompiled.redream",
            displayName = "Redream",
            supportedPlatforms = setOf("dreamcast"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "com.rfandango.haku_x",
            displayName = "HakuX",
            supportedPlatforms = setOf("xbox"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "com.izzy2lost.x1box",
            displayName = "Xemu Android",
            supportedPlatforms = setOf("xbox"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "xendroid.compose",
            displayName = "Xendroid",
            supportedPlatforms = setOf("xbox360"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "io.wip.pico8",
            displayName = "PICO-8",
            supportedPlatforms = setOf("pico8"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "app.gamenative",
            displayName = "GameNative",
            supportedPlatforms = setOf("windows"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "org.force9.starboard",
            displayName = "Starboard",
            supportedPlatforms = setOf("ports"),
            category = "standalone",
        ),
        EmulatorDescriptor(
            packageName = "io.navivani.swiff",
            displayName = "Swiff",
            supportedPlatforms = setOf("flash"),
            category = "standalone",
        ),
    )

    private val byPackage: Map<String, EmulatorDescriptor> = knownEmulators.associateBy { it.packageName }

    fun findDescriptor(packageName: String): EmulatorDescriptor? = byPackage[packageName]

    private val corePrefixToPlatforms: List<Pair<String, Set<String>>> = listOf(
        "fceumm" to setOf("nes"),
        "nestopia" to setOf("nes"),
        "mesen" to setOf("nes", "snes", "gb", "gbc", "pcengine", "pcenginecd"),
        "snes9x" to setOf("snes"),
        "bsnes" to setOf("snes"),
        "gambatte" to setOf("gb", "gbc"),
        "sameboy" to setOf("gb", "gbc"),
        "mgba" to setOf("gb", "gbc", "gba"),
        "vba" to setOf("gba"),
        "gpsp" to setOf("gba"),
        "melonds" to setOf("nds"),
        "desmume" to setOf("nds"),
        "citra" to setOf("3ds"),
        "azahar" to setOf("3ds"),
        "mupen64plus" to setOf("n64"),
        "parallel_n64" to setOf("n64"),
        "dolphin" to setOf("gc", "wii"),
        "swanstation" to setOf("psx"),
        "beetle_psx" to setOf("psx"),
        "mednafen_psx" to setOf("psx"),
        "pcsx_rearmed" to setOf("psx"),
        "pcsx2" to setOf("ps2"),
        "lrps2" to setOf("ps2"),
        "ppsspp" to setOf("psp"),
        "genesis_plus_gx" to setOf("genesis", "sms", "gamegear", "segacd"),
        "picodrive" to setOf("genesis", "sms", "segacd"),
        "beetle_saturn" to setOf("saturn"),
        "mednafen_saturn" to setOf("saturn"),
        "yabause" to setOf("saturn"),
        "yabasanshiro" to setOf("saturn"),
        "kronos" to setOf("saturn"),
        "flycast" to setOf("dreamcast", "arcade"),
        "fbneo" to setOf("arcade", "neogeo"),
        "mame" to setOf("arcade"),
        "neocd" to setOf("neogeo"),
        "beetle_ngp" to setOf("neogeo"),
        "geargrafx" to setOf("pcengine", "pcenginecd"),
        "beetle_pce" to setOf("pcengine", "pcenginecd"),
        "mednafen_pce" to setOf("pcengine", "pcenginecd"),
        "stella" to setOf("atari2600"),
        "atari800" to setOf("atari5200"),
        "a5200" to setOf("atari5200"),
        "prosystem" to setOf("atari7800"),
        "scummvm" to setOf("scummvm"),
        "dosbox" to setOf("dos"),
        "fake08" to setOf("pico8"),
    )

    fun inferPlatformsForKnownCore(coreNameOrFile: String): Set<String> {
        val normalized = coreNameOrFile.lowercase().replace(' ', '_').replace('-', '_')
        val matched = LinkedHashSet<String>()
        for ((prefix, platforms) in corePrefixToPlatforms) {
            if (prefix in normalized) {
                matched += platforms
            }
        }
        return matched
    }

    fun inferPlatformsForCore(coreNameOrFile: String): Set<String> {
        val matched = LinkedHashSet<String>()
        matched += inferPlatformsForKnownCore(coreNameOrFile)
        if (matched.isNotEmpty()) return matched
        PlatformCatalog.findBySlugOrAlias(coreNameOrFile.lowercase())?.let { matched += it.slug }
        return matched
    }

    fun inferCoreSoFileName(coreName: String): String {
        val normalized = coreName.trim().lowercase().replace(Regex("[\\s-]+"), "_")
        return when {
            normalized == "beetle_pce_fast" || normalized == "mednafen_pce_fast" ->
                "mednafen_pce_fast_libretro_android.so"
            normalized == "beetle_pce" || normalized == "mednafen_pce" ->
                "mednafen_pce_libretro_android.so"
            normalized == "beetle_psx_hw" || normalized == "mednafen_psx_hw" ->
                "mednafen_psx_hw_libretro_android.so"
            normalized == "beetle_psx" || normalized == "mednafen_psx" ->
                "mednafen_psx_libretro_android.so"
            normalized == "beetle_saturn" || normalized == "mednafen_saturn" ->
                "mednafen_saturn_libretro_android.so"
            normalized.startsWith("mupen64plus") ->
                "mupen64plus_next_gles3_libretro_android.so"
            normalized == "melonds_ds" || normalized == "melondsds" ->
                "melondsds_libretro_android.so"
            normalized == "geargrafx" -> "geargrafx_libretro_android.so"
            normalized == "gambatte" -> "gambatte_libretro_android.so"
            normalized == "mgba" -> "mgba_libretro_android.so"
            normalized == "snes9x" -> "snes9x_libretro_android.so"
            normalized.endsWith("_libretro_android") -> "$normalized.so"
            else -> "${normalized}_libretro_android.so"
        }
    }

    fun preferredCoreSoForPlatform(platform: String): String? = when (PlatformCatalog.normalizePlatform(platform)) {
        "nes" -> "fceumm_libretro_android.so"
        "snes" -> "snes9x_libretro_android.so"
        "gb", "gbc", "gba" -> "mgba_libretro_android.so"
        "nds" -> "melondsds_libretro_android.so"
        "n64" -> "mupen64plus_next_gles3_libretro_android.so"
        "psx" -> "swanstation_libretro_android.so"
        "psp" -> "ppsspp_libretro_android.so"
        "genesis", "sms", "gamegear", "segacd" -> "genesis_plus_gx_libretro_android.so"
        "saturn" -> "yabasanshiro_libretro_android.so"
        "dreamcast" -> "flycast_libretro_android.so"
        "arcade" -> "fbneo_libretro_android.so"
        "neogeo" -> "fbneo_libretro_android.so"
        "pcengine", "pcenginecd" -> "mednafen_pce_fast_libretro_android.so"
        "atari2600" -> "stella_libretro_android.so"
        "atari5200" -> "a5200_libretro_android.so"
        "atari7800" -> "prosystem_libretro_android.so"
        "scummvm" -> "scummvm_libretro_android.so"
        "dos" -> "dosbox_pure_libretro_android.so"
        else -> null
    }
}

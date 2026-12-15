package com.thormcp.app.indexer

import java.io.File

data class PlatformInfo(
    val slug: String,
    val displayName: String,
    val aliases: Set<String>,
    val igdbPlatformIds: List<Int>,
    val extensions: Set<String>,
)

object PlatformCatalog {

    val platforms: List<PlatformInfo> = listOf(
        PlatformInfo(
            slug = "nes",
            displayName = "NES / Famicom",
            aliases = setOf("nes", "fc", "famicom", "fds", "nintendo", "nintendo entertainment system"),
            igdbPlatformIds = listOf(18, 99),
            extensions = setOf("nes", "fds", "unf", "unif", "zip", "7z"),
        ),
        PlatformInfo(
            slug = "snes",
            displayName = "Super Nintendo",
            aliases = setOf(
                "snes",
                "sfc",
                "superfamicom",
                "super nintendo",
                "super nes",
                "super nintendo entertainment system",
            ),
            igdbPlatformIds = listOf(19, 58),
            extensions = setOf("sfc", "smc", "fig", "swc", "bs", "zip", "7z"),
        ),
        PlatformInfo(
            slug = "gb",
            displayName = "Game Boy",
            aliases = setOf("gb", "gameboy", "game boy", "dmg"),
            igdbPlatformIds = listOf(33),
            extensions = setOf("gb", "zip", "7z"),
        ),
        PlatformInfo(
            slug = "gbc",
            displayName = "Game Boy Color",
            aliases = setOf("gbc", "gameboycolor", "game boy color"),
            igdbPlatformIds = listOf(22),
            extensions = setOf("gbc", "gb", "zip", "7z"),
        ),
        PlatformInfo(
            slug = "gba",
            displayName = "Game Boy Advance",
            aliases = setOf("gba", "gameboyadvance", "game boy advance"),
            igdbPlatformIds = listOf(24),
            extensions = setOf("gba", "zip", "7z"),
        ),
        PlatformInfo(
            slug = "nds",
            displayName = "Nintendo DS",
            aliases = setOf("nds", "ds", "nintendods", "nintendo ds", "dsi"),
            igdbPlatformIds = listOf(20, 159),
            extensions = setOf("nds", "dsi", "ids", "zip", "7z"),
        ),
        PlatformInfo(
            slug = "3ds",
            displayName = "Nintendo 3DS",
            aliases = setOf("3ds", "n3ds", "nintendo3ds", "nintendo 3ds", "citra", "azahar"),
            igdbPlatformIds = listOf(37, 137),
            extensions = setOf("3ds", "3dsx", "cia", "cci", "cxi", "app", "zcci", "zip", "7z"),
        ),
        PlatformInfo(
            slug = "n64",
            displayName = "Nintendo 64",
            aliases = setOf("n64", "nintendo64", "nintendo 64", "64dd"),
            igdbPlatformIds = listOf(4),
            extensions = setOf("n64", "z64", "v64", "ndd", "zip", "7z"),
        ),
        PlatformInfo(
            slug = "gc",
            displayName = "GameCube",
            aliases = setOf("gc", "ngc", "gamecube", "nintendo gamecube"),
            igdbPlatformIds = listOf(21),
            extensions = setOf("iso", "rvz", "gcz", "ciso", "gcm", "dol", "elf", "nkit.iso", "nkit.gcz"),
        ),
        PlatformInfo(
            slug = "wii",
            displayName = "Wii",
            aliases = setOf("wii", "nintendo wii"),
            igdbPlatformIds = listOf(5),
            extensions = setOf("iso", "rvz", "wbfs", "gcz", "ciso", "wad", "dol", "elf", "nkit.iso"),
        ),
        PlatformInfo(
            slug = "wiiu",
            displayName = "Wii U",
            aliases = setOf("wiiu", "wii u", "cemu"),
            igdbPlatformIds = listOf(41),
            extensions = setOf("wua", "wux", "wud", "rpx", "wuhb"),
        ),
        PlatformInfo(
            slug = "switch",
            displayName = "Nintendo Switch",
            aliases = setOf("switch", "ns", "nx", "nintendo switch"),
            igdbPlatformIds = listOf(130),
            extensions = setOf("nsp", "xci", "nca", "nro", "nsz", "xcz"),
        ),
        PlatformInfo(
            slug = "psx",
            displayName = "PlayStation",
            aliases = setOf("psx", "ps1", "psone", "playstation", "ps"),
            igdbPlatformIds = listOf(7),
            extensions = setOf("chd", "cue", "bin", "pbp", "iso", "img", "mdf", "m3u", "ccd"),
        ),
        PlatformInfo(
            slug = "ps2",
            displayName = "PlayStation 2",
            aliases = setOf("ps2", "playstation2", "playstation 2", "pcsx2", "aethersx2"),
            igdbPlatformIds = listOf(8),
            extensions = setOf("chd", "iso", "cso", "bin", "gz", "mdf", "nrg", "m3u"),
        ),
        PlatformInfo(
            slug = "psp",
            displayName = "PlayStation Portable",
            aliases = setOf("psp", "playstation portable", "ppsspp"),
            igdbPlatformIds = listOf(38),
            extensions = setOf("iso", "cso", "chd", "pbp", "elf", "prx"),
        ),
        PlatformInfo(
            slug = "vita",
            displayName = "PlayStation Vita",
            aliases = setOf("vita", "psvita", "ps vita", "playstation vita", "vita3k"),
            igdbPlatformIds = listOf(46),
            extensions = setOf("vpk", "zip"),
        ),
        PlatformInfo(
            slug = "genesis",
            displayName = "Sega Genesis / Mega Drive",
            aliases = setOf("genesis", "megadrive", "md", "sega genesis", "sega mega drive"),
            igdbPlatformIds = listOf(29),
            extensions = setOf("md", "gen", "smd", "bin", "68k", "zip", "7z"),
        ),
        PlatformInfo(
            slug = "sms",
            displayName = "Sega Master System",
            aliases = setOf("sms", "mastersystem", "master system", "sega master system"),
            igdbPlatformIds = listOf(64),
            extensions = setOf("sms", "sg", "zip", "7z"),
        ),
        PlatformInfo(
            slug = "gamegear",
            displayName = "Game Gear",
            aliases = setOf("gg", "gamegear", "game gear"),
            igdbPlatformIds = listOf(35),
            extensions = setOf("gg", "zip", "7z"),
        ),
        PlatformInfo(
            slug = "segacd",
            displayName = "Sega CD / Mega-CD",
            aliases = setOf("segacd", "sega-cd", "megacd", "mega-cd"),
            igdbPlatformIds = listOf(78),
            extensions = setOf("chd", "cue", "bin", "iso", "m3u"),
        ),
        PlatformInfo(
            slug = "saturn",
            displayName = "Sega Saturn",
            aliases = setOf("saturn", "sega saturn"),
            igdbPlatformIds = listOf(32),
            extensions = setOf("chd", "cue", "bin", "iso", "mdf", "m3u"),
        ),
        PlatformInfo(
            slug = "dreamcast",
            displayName = "Dreamcast",
            aliases = setOf("dc", "dreamcast", "sega dreamcast"),
            igdbPlatformIds = listOf(23),
            extensions = setOf("chd", "cdi", "gdi", "cue", "m3u"),
        ),
        PlatformInfo(
            slug = "arcade",
            displayName = "Arcade / MAME / FBNeo",
            aliases = setOf("arcade", "mame", "fbneo", "fba", "cps1", "cps2", "cps3", "naomi", "atomiswave"),
            igdbPlatformIds = listOf(52),
            extensions = setOf("zip", "7z", "chd"),
        ),
        PlatformInfo(
            slug = "neogeo",
            displayName = "Neo Geo",
            aliases = setOf("neogeo", "neo-geo", "neo geo", "aes", "mvs", "ngp", "ngpc"),
            igdbPlatformIds = listOf(80, 79, 136),
            extensions = setOf("zip", "7z", "ngp", "ngc"),
        ),
        PlatformInfo(
            slug = "pcengine",
            displayName = "PC Engine / TurboGrafx-16",
            aliases = setOf("pcengine", "pce", "tg16", "turbografx", "turbografx-16"),
            igdbPlatformIds = listOf(86),
            extensions = setOf("pce", "sgx", "zip", "7z"),
        ),
        PlatformInfo(
            slug = "pcenginecd",
            displayName = "PC Engine CD / TurboGrafx-CD",
            aliases = setOf(
                "pcenginecd",
                "pcecd",
                "pce-cd",
                "tg16cd",
                "tgcd",
                "turbografx-cd",
                "turbografxcd",
                "pc engine cd",
                "supergrafx",
            ),
            igdbPlatformIds = listOf(150),
            extensions = setOf("chd", "cue", "bin", "ccd", "m3u", "iso", "zip", "7z"),
        ),
        PlatformInfo(
            slug = "atari2600",
            displayName = "Atari 2600",
            aliases = setOf("atari2600", "atari 2600", "a2600", "2600", "vcs", "atari vcs"),
            igdbPlatformIds = listOf(59),
            extensions = setOf("a26", "bin", "rom", "zip", "7z"),
        ),
        PlatformInfo(
            slug = "atari5200",
            displayName = "Atari 5200",
            aliases = setOf("atari5200", "atari 5200", "a5200", "5200"),
            igdbPlatformIds = listOf(66),
            extensions = setOf("a52", "bin", "car", "rom", "xfd", "atr", "zip", "7z"),
        ),
        PlatformInfo(
            slug = "atari7800",
            displayName = "Atari 7800",
            aliases = setOf("atari7800", "atari 7800", "a7800", "7800"),
            igdbPlatformIds = listOf(60),
            extensions = setOf("a78", "bin", "cdf", "zip", "7z"),
        ),
        PlatformInfo(
            slug = "scummvm",
            displayName = "ScummVM",
            aliases = setOf("scummvm", "scumm"),
            igdbPlatformIds = listOf(6, 13, 16),
            extensions = setOf("scummvm", "svm", "zip"),
        ),
        PlatformInfo(
            slug = "dos",
            displayName = "MS-DOS",
            aliases = setOf("dos", "dosbox", "ms-dos", "pcdos"),
            igdbPlatformIds = listOf(13, 6),
            extensions = setOf("exe", "com", "bat", "dosz", "conf", "zip"),
        ),
        PlatformInfo(
            slug = "openmw",
            displayName = "OpenMW / Morrowind",
            aliases = setOf("openmw", "omw", "morrowind"),
            igdbPlatformIds = listOf(6),
            extensions = setOf("omwgame", "esm"),
        ),
        PlatformInfo(
            slug = "pico8",
            displayName = "PICO-8",
            aliases = setOf("pico8", "pico-8"),
            igdbPlatformIds = listOf(382),
            extensions = setOf("p8", "p8.png"),
        ),
        PlatformInfo(
            slug = "ps3",
            displayName = "PlayStation 3",
            aliases = setOf("ps3", "playstation3", "playstation 3", "rpcs3", "rpcsx", "aps3e", "armsx3"),
            igdbPlatformIds = listOf(9),
            extensions = setOf("iso", "pkg", "ps3", "ps3dir", "sfb"),
        ),
        PlatformInfo(
            slug = "xbox",
            displayName = "Xbox",
            aliases = setOf("xbox", "ogxbox", "og xbox", "xbox classic", "xemu", "hakux"),
            igdbPlatformIds = listOf(11),
            extensions = setOf("xiso", "iso", "xbe", "cci"),
        ),
        PlatformInfo(
            slug = "xbox360",
            displayName = "Xbox 360",
            aliases = setOf("xbox360", "xbox 360", "x360", "360", "xenia", "xendroid"),
            igdbPlatformIds = listOf(12, 36),
            extensions = setOf("iso", "xex", "god", "zar", "xbla"),
        ),
        PlatformInfo(
            slug = "windows",
            displayName = "PC / Windows",
            aliases = setOf("windows", "win", "pc", "steam", "gamenative", "winlator"),
            igdbPlatformIds = listOf(6),
            extensions = setOf("exe", "bat", "lnk", "steam", "desktop", "gamenative"),
        ),
        PlatformInfo(
            slug = "ports",
            displayName = "Ports / PortMaster",
            aliases = setOf("ports", "port", "portmaster", "starboard", "linux"),
            igdbPlatformIds = listOf(3, 6),
            extensions = setOf("port", "sh", "zip"),
        ),
        PlatformInfo(
            slug = "flash",
            displayName = "Flash / J2ME / Scratch",
            aliases = setOf("flash", "swf", "swiff", "ruffle", "j2me", "scratch"),
            igdbPlatformIds = listOf(82),
            extensions = setOf("swf", "jar", "jad", "sb3", "sb2"),
        ),
    )

    private val aliasMap: Map<String, PlatformInfo> = buildMap {
        for (platform in platforms) {
            put(platform.slug, platform)
            for (alias in platform.aliases) {
                put(alias.lowercase(), platform)
            }
        }
    }

    private val igdbIdToSlugs: Map<Int, Set<String>> = buildMap<Int, LinkedHashSet<String>> {
        for (platform in platforms) {
            for (id in platform.igdbPlatformIds) {
                getOrPut(id) { linkedSetOf() }.add(platform.slug)
            }
        }
    }

    val allRomExtensions: Set<String> = platforms.flatMapTo(linkedSetOf()) { it.extensions }

    private val excludedSystemFolders = setOf(
        "media",
        "images",
        "covers",
        "boxart",
        "screenshots",
        "videos",
        "manuals",
        "gamelists",
        "saves",
        "states",
        "bios",
        "system",
        "themes",
        "shaders",
        "cheats",
    )

    private val vendorPrefixes = listOf(
        "nintendo ",
        "sony ",
        "sega ",
        "microsoft ",
        "atari ",
        "nec ",
        "snk ",
    )

    fun findBySlugOrAlias(raw: String?): PlatformInfo? {
        val cleaned = raw?.trim()?.lowercase()?.replace('_', ' ') ?: return null
        if (cleaned.isEmpty()) return null
        aliasMap[cleaned]?.let { return it }
        val compact = cleaned.replace(" ", "").replace("-", "")
        aliasMap[compact]?.let { return it }

        for (prefix in vendorPrefixes) {
            if (cleaned.startsWith(prefix)) {
                val stripped = cleaned.removePrefix(prefix).trimStart('-', ' ').trim()
                if (stripped.isNotEmpty()) {
                    aliasMap[stripped]?.let { return it }
                    val strippedCompact = stripped.replace(" ", "").replace("-", "")
                    aliasMap[strippedCompact]?.let { return it }
                }
            }
        }
        return null
    }

    fun normalizePlatform(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return "unknown"
        return findBySlugOrAlias(trimmed)?.slug ?: trimmed.lowercase()
    }

    fun igdbPlatformIdsFor(raw: String?): List<Int> =
        findBySlugOrAlias(raw)?.igdbPlatformIds.orEmpty()

    fun normalizeIgdbPlatforms(platformIds: List<Int>, platformNames: List<String>): Set<String> {
        val result = linkedSetOf<String>()
        if (platformIds.isNotEmpty() && platformIds.size == platformNames.size) {
            for (i in platformIds.indices) {
                val idMapped = igdbIdToSlugs[platformIds[i]]
                if (!idMapped.isNullOrEmpty()) {
                    result += idMapped
                } else {
                    val name = platformNames[i].trim()
                    if (name.isNotEmpty()) {
                        val slug = findBySlugOrAlias(name)?.slug
                        result += slug ?: "external:${name.lowercase()}"
                    }
                }
            }
            return result
        }

        for (id in platformIds) {
            igdbIdToSlugs[id]?.let { result += it }
        }
        val hadUnmappedId = platformIds.any { igdbIdToSlugs[it].isNullOrEmpty() }
        for (rawName in platformNames) {
            val name = rawName.trim()
            if (name.isEmpty()) continue
            val slug = findBySlugOrAlias(name)?.slug
            if (slug != null) {
                result += slug
            } else if (platformIds.isEmpty() || (hadUnmappedId && result.isEmpty())) {
                result += "external:${name.lowercase()}"
            }
        }
        return result
    }

    fun isMediaOrSupportFolder(folderName: String): Boolean {
        val lower = folderName.lowercase()
        return lower.startsWith(".") || lower in excludedSystemFolders
    }

    fun detectPlatformFromPath(romFile: File, rootDir: File): String {
        val relative = runCatching { romFile.relativeTo(rootDir) }.getOrNull()
        val segments = relative?.path?.split(File.separatorChar)?.dropLast(1).orEmpty()
        for (segment in segments) {
            findBySlugOrAlias(segment)?.let { return it.slug }
        }
        val firstSegment = segments.firstOrNull { !isMediaOrSupportFolder(it) }
        if (!firstSegment.isNullOrBlank()) {
            return normalizePlatform(firstSegment)
        }
        return inferPlatformFromExtension(romFile.name) ?: "unknown"
    }

    fun inferPlatformFromExtension(fileName: String): String? {
        val ext = fileExtension(fileName) ?: return null
        return when (ext) {
            "nes", "fds", "unf", "unif" -> "nes"
            "sfc", "smc", "fig", "swc", "bs" -> "snes"
            "gb" -> "gb"
            "gbc" -> "gbc"
            "gba" -> "gba"
            "nds", "dsi", "ids" -> "nds"
            "3ds", "3dsx", "cia", "cci", "cxi", "zcci" -> "3ds"
            "n64", "z64", "v64", "ndd" -> "n64"
            "rvz", "gcz", "gcm", "nkit.iso", "nkit.gcz" -> "gc"
            "wbfs", "wad" -> "wii"
            "wua", "wux", "wud", "rpx", "wuhb" -> "wiiu"
            "nsp", "xci", "nsz", "xcz" -> "switch"
            "vpk" -> "vita"
            "md", "gen", "smd" -> "genesis"
            "sms" -> "sms"
            "gg" -> "gamegear"
            "cdi", "gdi" -> "dreamcast"
            "pce", "sgx" -> "pcengine"
            "a26" -> "atari2600"
            "a52" -> "atari5200"
            "a78" -> "atari7800"
            "scummvm", "svm" -> "scummvm"
            "p8", "p8.png" -> "pico8"
            "pkg", "ps3", "ps3dir", "sfb" -> "ps3"
            "xiso", "xbe" -> "xbox"
            "xex", "god", "zar", "xbla" -> "xbox360"
            "steam", "gamenative" -> "windows"
            "port" -> "ports"
            "swf", "jar", "jad", "sb3", "sb2" -> "flash"
            else -> null
        }
    }

    fun fileExtension(fileName: String): String? {
        val lower = fileName.lowercase()
        return when {
            lower.endsWith(".nkit.iso") -> "nkit.iso"
            lower.endsWith(".nkit.gcz") -> "nkit.gcz"
            lower.endsWith(".p8.png") -> "p8.png"
            else -> lower.substringAfterLast('.', "").takeIf { it.isNotEmpty() && it != lower }
        }
    }

    fun isSupportedRomFile(file: File, platformHint: String? = null): Boolean {
        val ext = fileExtension(file.name) ?: return false
        if (platformHint != null) {
            val info = findBySlugOrAlias(platformHint)
            if (info != null) {
                return ext in info.extensions
            }
        }
        return ext in allRomExtensions
    }
}

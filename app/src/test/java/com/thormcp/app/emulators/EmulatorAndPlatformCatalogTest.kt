package com.thormcp.app.emulators

import com.thormcp.app.indexer.PlatformCatalog
import com.thormcp.app.ui.buildMcpClientConfigJson
import com.thormcp.app.ui.formatVersionTag
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmulatorAndPlatformCatalogTest {

    @Test
    fun `knownEmulators contains no duplicate package names`() {
        val packages = EmulatorCatalog.knownEmulators.map { it.packageName }
        assertEquals(packages.distinct().size, packages.size)
    }

    @Test
    fun `all newly added emulator, native runner, and frontend package IDs map to expected platforms`() {
        val expectedPackages = mapOf(
            "dev.nxnative.android.peanuts" to setOf("switch"),
            "aenu.aps3e" to setOf("ps3"),
            "aenu.aps3e.premium" to setOf("ps3"),
            "com.nanodata.armsx" to setOf("psx"),
            "com.armsx2" to setOf("ps2"),
            "com.armsx3" to setOf("ps3"),
            "net.rpcsx" to setOf("ps3"),
            "org.azahar_emu.azahar" to setOf("3ds"),
            "org.mupen64plusae.v3.fzurita.pro" to setOf("n64"),
            "me.magnum.melondualds" to setOf("nds"),
            "org.openmw.ds" to setOf("openmw"),
            "com.rfandango.haku_x" to setOf("xbox"),
            "xendroid.compose" to setOf("xbox360"),
            "io.wip.pico8" to setOf("pico8"),
            "app.gamenative" to setOf("windows"),
            "org.force9.starboard" to setOf("ports"),
            "io.navivani.swiff" to setOf("flash"),
            "dev.igawa6.edenduo" to setOf("switch"),
            "com.nendo.argosy" to emptySet(),
            "org.es_de.frontend" to emptySet(),
            "org.es_de.frontend.galaxy" to emptySet(),
            "com.magneticchen.daijishou" to emptySet(),
            "com.radikal.gamelauncher" to emptySet(),
            "com.unbrokensoftware.launchbox" to emptySet(),
            "org.pegasus_frontend.android" to emptySet(),
            "com.retroloungelab.resetcollection" to emptySet(),
            "net.floatingpoint.android.arcturus" to emptySet(),
            "rip.moth.cocoonshell" to emptySet(),
            "com.iisulauncher" to emptySet(),
            "com.k2.consolelauncher" to emptySet(),
            "dev.cannoli.scorza" to emptySet(),
            "com.neogamelab.neostation" to emptySet(),
            "com.quiverlauncher.app" to emptySet(),
            "com.ruby.wavelauncher" to emptySet(),
            "fyi.slot.konkr" to emptySet(),
            "com.zneko.launcher" to emptySet(),
            "org.retroshelf.app" to emptySet(),
        )

        for ((packageName, expectedPlatforms) in expectedPackages) {
            val descriptor = EmulatorCatalog.findDescriptor(packageName)
            assertNotNull("Expected descriptor for $packageName", descriptor)
            assertEquals(expectedPlatforms, descriptor!!.supportedPlatforms)
        }
    }

    @Test
    fun `new platforms and vendor-prefixed names normalize aliases, map IGDB IDs, and infer from extensions`() {
        assertEquals("ps3", PlatformCatalog.normalizePlatform("PlayStation 3"))
        assertEquals("xbox", PlatformCatalog.normalizePlatform("OG Xbox"))
        assertEquals("xbox360", PlatformCatalog.normalizePlatform("Xbox 360"))
        assertEquals("windows", PlatformCatalog.normalizePlatform("pc"))
        assertEquals("dos", PlatformCatalog.normalizePlatform("dosbox"))
        assertEquals("ports", PlatformCatalog.normalizePlatform("PortMaster"))
        assertEquals("flash", PlatformCatalog.normalizePlatform("Swiff"))

        assertEquals("ps2", PlatformCatalog.normalizePlatform("Sony PlayStation 2"))
        assertEquals("xbox360", PlatformCatalog.normalizePlatform("Microsoft Xbox 360"))
        assertEquals("gc", PlatformCatalog.normalizePlatform("Nintendo GameCube"))
        assertEquals("snes", PlatformCatalog.normalizePlatform("Super Nintendo Entertainment System"))

        assertEquals(listOf(9), PlatformCatalog.igdbPlatformIdsFor("ps3"))
        assertEquals(listOf(11), PlatformCatalog.igdbPlatformIdsFor("xbox"))
        assertEquals(listOf(12, 36), PlatformCatalog.igdbPlatformIdsFor("xbox360"))
        assertEquals(listOf(6), PlatformCatalog.igdbPlatformIdsFor("windows"))
        assertEquals(listOf(3, 6), PlatformCatalog.igdbPlatformIdsFor("ports"))
        assertEquals(listOf(82), PlatformCatalog.igdbPlatformIdsFor("flash"))

        assertEquals("ps3", PlatformCatalog.inferPlatformFromExtension("Demon's Souls.pkg"))
        assertEquals("xbox", PlatformCatalog.inferPlatformFromExtension("Halo.xiso"))
        assertEquals("xbox360", PlatformCatalog.inferPlatformFromExtension("Lost Odyssey.xex"))
        assertEquals("windows", PlatformCatalog.inferPlatformFromExtension("Hollow Knight.gamenative"))
        assertEquals("ports", PlatformCatalog.inferPlatformFromExtension("Celeste.port"))
        assertEquals("flash", PlatformCatalog.inferPlatformFromExtension("Alien Hominid.swf"))
    }

    @Test
    fun `formatVersionTag prevents double v prefix and hides unknown`() {
        assertEquals("v2.2n-4248", formatVersionTag("v2.2n-4248"))
        assertEquals("v3.0.3", formatVersionTag("3.0.3"))
        assertEquals("", formatVersionTag("unknown"))
        assertEquals("", formatVersionTag("  "))
    }

    @Test
    fun `buildMcpClientConfigJson formats valid pretty JSON with and without bearer token`() {
        val withAuth = buildMcpClientConfigJson("http://10.0.0.97:8765/mcp", "  my-secret-token  ")
        val withAuthLines = withAuth.lines()
        assertEquals("{", withAuthLines.first())
        assertTrue(withAuthLines.drop(1).all { line ->
            val indent = line.takeWhile { it == ' ' }.length
            indent % 4 == 0
        })
        val parsedWithAuth = Json.parseToJsonElement(withAuth).jsonObject
        val thormcpAuth = parsedWithAuth["mcpServers"]!!.jsonObject["thormcp"]!!.jsonObject
        assertEquals("http", thormcpAuth["type"]?.jsonPrimitive?.content)
        assertEquals("http://10.0.0.97:8765/mcp", thormcpAuth["url"]?.jsonPrimitive?.content)
        assertEquals(
            "Bearer my-secret-token",
            thormcpAuth["headers"]!!.jsonObject["Authorization"]?.jsonPrimitive?.content,
        )

        val withoutAuth = buildMcpClientConfigJson("http://127.0.0.1:8765/mcp", "   ")
        assertEquals("{", withoutAuth.lines().first())
        assertFalse(withoutAuth.contains("headers"))
        val parsedNoAuth = Json.parseToJsonElement(withoutAuth).jsonObject
        val thormcpNoAuth = parsedNoAuth["mcpServers"]!!.jsonObject["thormcp"]!!.jsonObject
        assertEquals("http://127.0.0.1:8765/mcp", thormcpNoAuth["url"]?.jsonPrimitive?.content)
        assertNull(thormcpNoAuth["headers"])
    }
}

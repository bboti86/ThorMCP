package com.thormcp.app.indexer

import org.junit.Assert.assertEquals
import org.junit.Test

class RetroArchPlaylistParserTest {

    @Test
    fun `parse handles modern JSON lpl playlists`() {
        val lplJson = """
            {
              "version": "1.5",
              "items": [
                {
                  "path": "/storage/emulated/0/ROMs/snes/EarthBound (USA).sfc",
                  "label": "EarthBound (USA)",
                  "core_path": "/data/data/com.retroarch.aarch64/cores/snes9x_libretro_android.so",
                  "core_name": "Nintendo - SNES / SFC (Snes9x)",
                  "db_name": "Nintendo - Super Nintendo Entertainment System.lpl"
                }
              ]
            }
        """.trimIndent()

        val entries = RetroArchPlaylistParser.parse(lplJson, "Nintendo - Super Nintendo Entertainment System.lpl")
        assertEquals(1, entries.size)
        assertEquals("/storage/emulated/0/ROMs/snes/EarthBound (USA).sfc", entries[0].romPath)
        assertEquals("EarthBound (USA)", entries[0].label)
        assertEquals("snes", entries[0].platformHint)
        assertEquals("/data/data/com.retroarch.aarch64/cores/snes9x_libretro_android.so", entries[0].corePath)
    }

    @Test
    fun `parse handles legacy 6-line lpl playlists`() {
        val legacy = """
            /storage/emulated/0/ROMs/gba/Mother 3.gba
            Mother 3
            DETECT
            DETECT
            00000000|crc
            Nintendo - Game Boy Advance.lpl
        """.trimIndent()

        val entries = RetroArchPlaylistParser.parse(legacy, "Nintendo - Game Boy Advance.lpl")
        assertEquals(1, entries.size)
        assertEquals("Mother 3", entries[0].label)
        assertEquals("gba", entries[0].platformHint)
        assertEquals(null, entries[0].corePath)
    }
}

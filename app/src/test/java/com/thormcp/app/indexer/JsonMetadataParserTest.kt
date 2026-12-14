package com.thormcp.app.indexer

import org.junit.Assert.assertEquals
import org.junit.Test

class JsonMetadataParserTest {

    @Test
    fun `parse handles games wrapper array and map formats`() {
        val wrappedJson = """
            {
              "games": [
                {
                  "romPath": "/storage/emulated/0/ROMs/gba/Metroid Fusion (USA).gba",
                  "title": "Metroid Fusion",
                  "platform": "Game Boy Advance",
                  "genre": ["Action", "Adventure"],
                  "developer": "Nintendo R&D1",
                  "releaseDate": "2002-11-18",
                  "manual": "./manuals/fusion.pdf"
                }
              ]
            }
        """.trimIndent()

        val parsed = JsonMetadataParser.parse(wrappedJson, sourceLabel = "retrohrai.json")
        assertEquals(1, parsed.size)
        val item = parsed[0]
        assertEquals("Metroid Fusion", item.title)
        assertEquals("gba", item.platform)
        assertEquals("Action, Adventure", item.genre)
        assertEquals("Nintendo R&D1", item.developer)
        assertEquals("./manuals/fusion.pdf", item.manualPdfPath)

        val keyedMapJson = """
            {
              "Castlevania - Aria of Sorrow (USA).gba": {
                "name": "Castlevania: Aria of Sorrow",
                "genre": "Action RPG"
              }
            }
        """.trimIndent()
        val parsedMap = JsonMetadataParser.parse(keyedMapJson, platformHint = "gba")
        assertEquals(1, parsedMap.size)
        assertEquals("Castlevania - Aria of Sorrow (USA).gba", parsedMap[0].romPath)
        assertEquals("Castlevania: Aria of Sorrow", parsedMap[0].title)
        assertEquals("gba", parsedMap[0].platform)
    }
}

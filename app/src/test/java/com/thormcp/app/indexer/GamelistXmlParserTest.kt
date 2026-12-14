package com.thormcp.app.indexer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class GamelistXmlParserTest {

    @Test
    fun `parse extracts full EmulationStation gamelist entries`() {
        val xml = """
            <?xml version="1.0"?>
            <gameList>
              <game>
                <path>./Chrono Trigger (USA).sfc</path>
                <name>Chrono Trigger</name>
                <desc>A time-traveling RPG classic.</desc>
                <image>./covers/Chrono Trigger (USA).png</image>
                <manual>./manuals/Chrono Trigger.pdf</manual>
                <rating>0.95</rating>
                <releasedate>19950311T000000</releasedate>
                <developer>Square</developer>
                <publisher>Square</publisher>
                <genre>Role-Playing</genre>
                <players>1</players>
                <lastplayed>20261201T213000</lastplayed>
              </game>
              <game>
                <path>./Super Metroid.sfc</path>
                <name>Super Metroid</name>
                <genre>Action</genre>
              </game>
            </gameList>
        """.trimIndent()

        val parsed = GamelistXmlParser.parse(xml, platformHint = "snes")
        assertEquals(2, parsed.size)

        val first = parsed[0]
        assertEquals("./Chrono Trigger (USA).sfc", first.romPath)
        assertEquals("Chrono Trigger", first.title)
        assertEquals("snes", first.platform)
        assertEquals("A time-traveling RPG classic.", first.description)
        assertEquals("./covers/Chrono Trigger (USA).png", first.coverArtPath)
        assertEquals("./manuals/Chrono Trigger.pdf", first.manualPdfPath)
        assertEquals("1995-03-11", first.releaseDate)
        assertEquals("Square", first.developer)
        assertEquals("Role-Playing", first.genre)
        assertEquals(0.95f, first.rating)
        assertNotNull(first.lastPlayedTimestamp)
    }
}

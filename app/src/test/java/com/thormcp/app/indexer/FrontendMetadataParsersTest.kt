package com.thormcp.app.indexer

import com.thormcp.app.data.prefs.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FrontendMetadataParsersTest {

    @Test
    fun `PegasusMetadataParser extracts collection platform, multiline descriptions, ratings, and artwork`() {
        val sample = """
            # Pegasus collection sample
            collection: Super Nintendo
            shortname: snes

            game: Chrono Trigger
            file: Chrono Trigger (USA).sfc
            developer: Square
            publisher: Square
            genre: Role-Playing
            release: 1995-03-11
            players: 1
            rating: 95%
            description: Travel across eras to save the world.
              .
              Features multiple endings.
            assets.screenshot: ./media/Chrono Trigger/screenshot.png
            assets.boxFront: ./media/Chrono Trigger/boxFront.png
            assets.manual: ./manuals/Chrono Trigger.pdf

            game: Super Metroid
            files:
              ./Super Metroid (Japan, USA).sfc
              ./Super Metroid (Europe).sfc
            genres: Action
              Adventure
            rating: 0.92
        """.trimIndent()

        val parsed = PegasusMetadataParser.parse(sample)
        assertEquals(2, parsed.size)

        val ct = parsed[0]
        assertEquals("Chrono Trigger", ct.title)
        assertEquals("snes", ct.platform)
        assertEquals("Chrono Trigger (USA).sfc", ct.romPath)
        assertEquals("Square", ct.developer)
        assertEquals("Role-Playing", ct.genre)
        assertEquals("1995-03-11", ct.releaseDate)
        assertEquals("1", ct.players)
        assertEquals(0.95f, ct.rating)
        assertTrue(ct.description!!.contains("Travel across eras to save the world."))
        assertTrue(ct.description.contains("Features multiple endings."))
        assertEquals("./media/Chrono Trigger/boxFront.png", ct.coverArtPath)
        assertEquals("./manuals/Chrono Trigger.pdf", ct.manualPdfPath)

        val sm = parsed[1]
        assertEquals("Super Metroid", sm.title)
        assertEquals("snes", sm.platform)
        assertEquals("./Super Metroid (Japan, USA).sfc", sm.romPath)
        assertEquals("Action, Adventure", sm.genre)
        assertEquals(0.92f, sm.rating)
    }

    @Test
    fun `GamelistXmlParser handles LaunchBox XML with entities, backslashes, ISO dates, and platform tags`() {
        val launchBoxXml = """
            <?xml version="1.0" standalone="yes"?>
            <LaunchBox>
              <Game>
                <Title>Jak &amp; Daxter: The Precursor Legacy</Title>
                <ApplicationPath>Games\Sony PlayStation 2\Jak &amp; Daxter.chd</ApplicationPath>
                <Platform>Sony PlayStation 2</Platform>
                <Developer>Naughty Dog</Developer>
                <Publisher>Sony Computer Entertainment</Publisher>
                <Genre>Platform</Genre>
                <Notes>Classic PS2 action platformer &amp; collectathon.</Notes>
                <ReleaseDate>2001-12-03T00:00:00-08:00</ReleaseDate>
                <MaxPlayers>1</MaxPlayers>
                <CommunityStarRating>4.6</CommunityStarRating>
                <LastPlayedDate>2026-12-01T21:30:00Z</LastPlayedDate>
              </Game>
            </LaunchBox>
        """.trimIndent()

        val parsed = GamelistXmlParser.parse(launchBoxXml, sourceLabel = "launchbox:Sony PlayStation 2.xml")
        assertEquals(1, parsed.size)

        val game = parsed[0]
        assertEquals("Jak & Daxter: The Precursor Legacy", game.title)
        assertEquals("Games/Sony PlayStation 2/Jak & Daxter.chd", game.romPath)
        assertEquals("ps2", game.platform)
        assertEquals("Naughty Dog", game.developer)
        assertEquals("Classic PS2 action platformer & collectathon.", game.description)
        assertEquals("2001-12-03", game.releaseDate)
        assertEquals("1", game.players)
        assertEquals(4.6f, game.rating)
        assertEquals("launchbox:Sony PlayStation 2.xml", game.source)
        assertNotNull(game.lastPlayedTimestamp)
    }

    @Test
    fun `AppSettings frontendAssetsPathList parses multiple unique frontend folders cleanly`() {
        val settings = AppSettings(
            retroHraiAssetsPath = "/storage/emulated/0/RetroHrai, /storage/emulated/0/ES-DE ; /storage/emulated/0/LaunchBox\n/storage/emulated/0/ES-DE",
        )
        assertEquals(
            listOf(
                "/storage/emulated/0/RetroHrai",
                "/storage/emulated/0/ES-DE",
                "/storage/emulated/0/LaunchBox",
            ),
            settings.frontendAssetsPathList,
        )
    }
}

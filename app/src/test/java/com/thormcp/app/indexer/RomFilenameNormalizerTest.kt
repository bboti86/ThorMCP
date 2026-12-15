package com.thormcp.app.indexer

import org.junit.Assert.assertEquals
import org.junit.Test

class RomFilenameNormalizerTest {

    @Test
    fun `cleanDisplayTitle strips No-Intro and Redump tags and underscores`() {
        assertEquals(
            "Chrono Trigger",
            RomFilenameNormalizer.cleanDisplayTitle("Chrono Trigger (USA) [!].sfc"),
        )
        assertEquals(
            "Final Fantasy VII",
            RomFilenameNormalizer.cleanDisplayTitle("Final_Fantasy_VII_(USA)_(Disc 1)_[SCUS-94163].chd"),
        )
        assertEquals(
            "The Legend of Zelda - The Wind Waker",
            RomFilenameNormalizer.cleanDisplayTitle("The Legend of Zelda - The Wind Waker (USA) (Rev 1).nkit.iso"),
        )
    }

    @Test
    fun `normalizeForMatching removes articles and punctuation`() {
        assertEquals(
            "legend of zelda a link to the past",
            RomFilenameNormalizer.normalizeForMatching("The Legend of Zelda: A Link to the Past (USA).sfc"),
        )
        assertEquals(
            "super metroid",
            RomFilenameNormalizer.normalizeForMatching("Super Metroid (Japan, USA) (En,Ja).sfc"),
        )
    }

    @Test
    fun `normalizeSaveKey aligns ROMs with retroarch and emulator saves`() {
        val romKey = RomFilenameNormalizer.normalizeSaveKey("Super Mario World (USA).sfc")
        val srmKey = RomFilenameNormalizer.normalizeSaveKey("Super Mario World (USA).srm")
        val stateKey = RomFilenameNormalizer.normalizeSaveKey("Super Mario World (USA).state2")
        val autoBakKey = RomFilenameNormalizer.normalizeSaveKey("Super Mario World (USA).srm.bak")

        assertEquals("super mario world", romKey)
        assertEquals(romKey, srmKey)
        assertEquals(romKey, stateKey)
        assertEquals(romKey, autoBakKey)
    }

    @Test
    fun `cleanDisplayTitle strips -decrypted suffixes from 3DS and Vita filenames`() {
        assertEquals(
            "Pokemon X",
            RomFilenameNormalizer.cleanDisplayTitle("Pokemon X (USA)-decrypted.3ds"),
        )
        assertEquals(
            "Fire Emblem Awakening",
            RomFilenameNormalizer.cleanDisplayTitle("Fire Emblem Awakening-decrypted (USA).3ds"),
        )
        assertEquals(
            "Mario Kart 7",
            RomFilenameNormalizer.cleanDisplayTitle("Mario Kart 7 - Decrypted.cci"),
        )
    }
}

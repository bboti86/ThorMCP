package com.thormcp.app.indexer

import com.thormcp.app.data.db.DirectoryStateDao
import com.thormcp.app.data.db.DirectoryStateEntity
import com.thormcp.app.data.db.ExistingRomInfo
import com.thormcp.app.data.db.GameDao
import com.thormcp.app.data.db.GameEntity
import com.thormcp.app.data.db.OwnedTitleInfo
import com.thormcp.app.data.db.PlatformStatRow
import com.thormcp.app.data.prefs.AppSettings
import com.thormcp.app.data.prefs.SettingsProvider
import com.thormcp.app.mcp.ServerRuntimeState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files

class LibraryIndexerTest {

    private lateinit var tempRoot: File

    @Before
    fun setUp() {
        tempRoot = Files.createTempDirectory("thormcp_indexer_test").toFile()
    }

    @After
    fun tearDown() {
        tempRoot.deleteRecursively()
    }

    private class MutableSettingsProvider(var current: AppSettings) : SettingsProvider {
        override suspend fun getCurrentSettings(): AppSettings = current
    }

    private class InMemoryGameDao : GameDao {
        private var nextId = 1L
        val gamesByPath = LinkedHashMap<String, GameEntity>()

        override suspend fun searchFts(
            ftsQuery: String,
            platform: String?,
            genre: String?,
            hasSaveData: Boolean?,
            limit: Int,
            sortBy: String,
        ): List<GameEntity> = gamesByPath.values.toList()

        override suspend fun searchFiltered(
            likeQuery: String?,
            platform: String?,
            genre: String?,
            hasSaveData: Boolean?,
            limit: Int,
            sortBy: String,
        ): List<GameEntity> = gamesByPath.values.toList()

        override suspend fun getById(id: Long): GameEntity? =
            gamesByPath.values.firstOrNull { it.id == id }

        override suspend fun findByExactTitleOrNormalized(title: String, normalizedTitle: String): GameEntity? =
            gamesByPath.values.firstOrNull {
                it.title.equals(title, ignoreCase = true) || it.normalizedTitle == normalizedTitle
            }

        override suspend fun findByTitleLike(title: String): GameEntity? =
            gamesByPath.values.firstOrNull { it.title.contains(title, ignoreCase = true) }

        override suspend fun getAllExistingRomInfo(): List<ExistingRomInfo> =
            gamesByPath.values.map {
                ExistingRomInfo(it.id, it.romPath, it.fileModifiedAt, it.fileSizeBytes)
            }

        override suspend fun getAllOwnedTitles(): List<OwnedTitleInfo> =
            gamesByPath.values.map { OwnedTitleInfo(it.normalizedTitle, it.platform) }

        override suspend fun getAllGames(): List<GameEntity> =
            gamesByPath.values.toList()

        override suspend fun getPlatformStats(): List<PlatformStatRow> =
            gamesByPath.values.groupBy { it.platform }.map { (plat, rows) ->
                PlatformStatRow(
                    platform = plat,
                    gameCount = rows.size,
                    playedCount = rows.count { it.hasSaveData },
                    totalBytes = rows.sumOf { it.fileSizeBytes },
                )
            }

        override fun observePlatformStats(): Flow<List<PlatformStatRow>> = MutableStateFlow(emptyList())
        override suspend fun getTotalCount(): Int = gamesByPath.size
        override fun observeTotalCount(): Flow<Int> = MutableStateFlow(gamesByPath.size)
        override suspend fun getTotalPlayedCount(): Int = gamesByPath.values.count { it.hasSaveData }
        override fun observePlayedCount(): Flow<Int> = MutableStateFlow(0)
        override suspend fun getTotalStorageBytes(): Long = gamesByPath.values.sumOf { it.fileSizeBytes }
        override fun observeTotalStorageBytes(): Flow<Long> = MutableStateFlow(0L)
        override fun observeRecentOrAll(limit: Int): Flow<List<GameEntity>> = MutableStateFlow(gamesByPath.values.toList())

        override suspend fun upsertAll(games: List<GameEntity>) {
            for (g in games) {
                val id = if (g.id > 0L) g.id else gamesByPath[g.romPath]?.id ?: nextId++
                gamesByPath[g.romPath] = g.copy(id = id)
            }
        }

        override suspend fun deleteByRomPaths(romPaths: List<String>) {
            romPaths.forEach { gamesByPath.remove(it) }
        }

        override suspend fun clearAll() {
            gamesByPath.clear()
        }
    }

    private class InMemoryDirectoryStateDao : DirectoryStateDao {
        val entries = LinkedHashMap<String, DirectoryStateEntity>()

        override suspend fun getAll(): List<DirectoryStateEntity> = entries.values.toList()

        override suspend fun upsertAll(entries: List<DirectoryStateEntity>) {
            entries.forEach { this.entries[it.dirPath] = it }
        }

        override suspend fun deleteByPaths(dirPaths: List<String>) {
            dirPaths.forEach { entries.remove(it) }
        }

        override suspend fun clearAll() {
            entries.clear()
        }
    }

    private fun buildSfoBytes(title: String): ByteArray {
        val keyBytes = "TITLE\u0000".toByteArray(Charsets.US_ASCII)
        val valBytes = title.toByteArray(Charsets.UTF_8) + byteArrayOf(0, 0, 0, 0)
        val keyTableOffset = 20 + 16
        val dataTableOffset = keyTableOffset + ((keyBytes.size + 3) and 3.inv())
        val totalSize = dataTableOffset + valBytes.size

        val buf = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(0x46535000) // \0PSF
        buf.putInt(0x00000101) // v1.1
        buf.putInt(keyTableOffset)
        buf.putInt(dataTableOffset)
        buf.putInt(1) // 1 entry

        // Index entry
        buf.putShort(0) // keyOffset
        buf.putShort(0x0204) // UTF8
        buf.putInt(valBytes.size)
        buf.putInt(valBytes.size)
        buf.putInt(0) // dataOffset

        System.arraycopy(keyBytes, 0, buf.array(), keyTableOffset, keyBytes.size)
        System.arraycopy(valBytes, 0, buf.array(), dataTableOffset, valBytes.size)
        return buf.array()
    }

    private fun buildPs3PkgBytes(contentId: String, embeddedSfoTitle: String? = null): ByteArray {
        val sfoBytes = embeddedSfoTitle?.let { buildSfoBytes(it) } ?: ByteArray(0)
        val buf = ByteArray(0x120 + sfoBytes.size)
        // \x7FPKG magic
        buf[0] = 0x7F
        buf[1] = 'P'.code.toByte()
        buf[2] = 'K'.code.toByte()
        buf[3] = 'G'.code.toByte()
        val cidBytes = contentId.toByteArray(Charsets.US_ASCII)
        System.arraycopy(cidBytes, 0, buf, 0x30, minOf(cidBytes.size, 36))
        if (sfoBytes.isNotEmpty()) {
            System.arraycopy(sfoBytes, 0, buf, 0x100, sfoBytes.size)
        }
        return buf
    }

    @Test
    fun `collapses WiiU Vita OpenMW PS3 bundles, skips Switch updates, ignores loose root zip, and sums cue sizes`() = runBlocking {
        val romsRoot = File(tempRoot, "Systems/ROMs").apply { mkdirs() }
        val savesRoot = File(tempRoot, "Systems/Assets/RetroArch/Saves").apply { mkdirs() }
        val assetsRoot = File(tempRoot, "Systems/Assets/RetroHrai").apply { mkdirs() }
        val raRoot = File(tempRoot, "RetroArch").apply { mkdirs() }

        // Loose root file (unknown platform) must be ignored
        File(romsRoot, "mw.zip").writeBytes(ByteArray(2048))

        // Wii U base game bundle + separate update folder
        val splatoonBase = File(romsRoot, "wiiu/Splatoon [Game] [0005000010176900]").apply { mkdirs() }
        File(splatoonBase, "code/Gambit.rpx").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(500)) }
        File(splatoonBase, "content/ink/KP_01.7z").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(1200)) }
        val metaXml = File(splatoonBase, "meta/meta.xml").apply {
            parentFile!!.mkdirs()
            writeText("<menu><longname_en>Splatoon</longname_en><title_id>0005000010176900</title_id></menu>")
        }
        val splatoonUpdate = File(romsRoot, "wiiu/Splatoon [Update] [0005000E10176900]").apply { mkdirs() }
        File(splatoonUpdate, "code/Gambit.rpx").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(400)) }
        File(splatoonUpdate, "meta/meta.xml").apply {
            parentFile!!.mkdirs()
            writeText("<menu><longname_en>Splatoon Update</longname_en><title_id>0005000E10176900</title_id></menu>")
        }

        // PS Vita extracted folder bundle
        val vitaDir = File(romsRoot, "vita/PCSE00547").apply { mkdirs() }
        File(vitaDir, "eboot.bin").writeBytes(ByteArray(400))
        val sfoData = buildSfoBytes("Shovel Knight")
        File(vitaDir, "sce_sys/param.sfo").apply { parentFile!!.mkdirs(); writeBytes(sfoData) }
        File(vitaDir, "sce_sys/icon0.png").writeBytes(ByteArray(200))
        File(vitaDir, "sce_sys/package/work.bin").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(300)) }

        // OpenMW bundle
        val morrowindDir = File(romsRoot, "openmw/morrowind").apply { mkdirs() }
        File(morrowindDir, "Data Files/Morrowind.esm").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(1000)) }
        File(morrowindDir, "Data Files/AreaEffectArrows.esp").writeBytes(ByteArray(300))
        File(morrowindDir, "tmp/BigOK.png").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(200)) }

        // Switch base vs update vs DLC NSPs
        val switchDir = File(romsRoot, "switch").apply { mkdirs() }
        File(switchDir, "13 Sentinels Aegis Rim [01003FC01670C000][v0].nsp").writeBytes(ByteArray(600))
        File(switchDir, "13 Sentinels Aegis Rim [01003FC01670C800][v65536].nsp").writeBytes(ByteArray(150))
        File(switchDir, "13 Sentinels Aegis Rim [01003FC01670C001][v0].nsp").writeBytes(ByteArray(50))

        // PS3 opaque CDN PKG (embedded plaintext SFO)
        val ps3Dir = File(romsRoot, "ps3").apply { mkdirs() }
        File(ps3Dir, "61kG89J3KlaABCDEF0123456789ABCDEF0123456789ABCD.pkg").writeBytes(
            buildPs3PkgBytes("UP9000-NPUB30493_00-JOURNEYPS3000001", embeddedSfoTitle = "Journey"),
        )

        // PC Engine CD cue + bin size summing
        val pceCdDir = File(romsRoot, "pcenginecd").apply { mkdirs() }
        val cueText = """
            FILE "Puyo Puyo CD Tsuu (Japan) (Track 01).bin" BINARY
              TRACK 01 MODE1/2352
                INDEX 01 00:00:00
        """.trimIndent()
        val pceCue = File(pceCdDir, "Puyo Puyo CD Tsuu (Japan).cue").apply { writeText(cueText) }
        File(pceCdDir, "Puyo Puyo CD Tsuu (Japan) (Track 01).bin").writeBytes(ByteArray(2048))

        // 3DS -decrypted cleanup
        File(romsRoot, "3ds/Pokemon X (USA)-decrypted.3ds").apply {
            parentFile!!.mkdirs()
            writeBytes(ByteArray(512))
        }

        // PICO-8 bare .png ignored vs .p8.png indexed
        File(romsRoot, "pico8/cover.png").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(100)) }
        File(romsRoot, "pico8/Celeste.p8.png").writeBytes(ByteArray(256))

        val gameDao = InMemoryGameDao()
        val dirDao = InMemoryDirectoryStateDao()
        val settingsProvider = MutableSettingsProvider(
            AppSettings(
                romsRootPath = romsRoot.absolutePath,
                savesRootPath = savesRoot.absolutePath,
                retroHraiAssetsPath = assetsRoot.absolutePath,
            ),
        )
        val indexer = LibraryIndexer(
            gameDao = gameDao,
            directoryStateDao = dirDao,
            settingsRepository = settingsProvider,
            saveStateScanner = SaveStateScanner(defaultExtraRoots = emptyList()),
            runtimeState = ServerRuntimeState(),
            defaultRetroArchRoot = raRoot.absolutePath,
        )

        val summary = indexer.indexLibrary(forceFull = false)
        assertFalse(summary.incrementalShortCircuit)
        val games = gameDao.gamesByPath.values.toList()

        // No unknown platform
        assertTrue(games.none { it.platform == "unknown" })

        // Wii U: 1 game titled "Splatoon", size equals full bundle folder
        val wiiuGames = games.filter { it.platform == "wiiu" }
        assertEquals(1, wiiuGames.size)
        assertEquals("Splatoon", wiiuGames.single().title)
        assertEquals(500L + 1200L + metaXml.length(), wiiuGames.single().fileSizeBytes)

        // Vita: 1 game titled "Shovel Knight", size equals full PCSE00547 bundle
        val vitaGames = games.filter { it.platform == "vita" }
        assertEquals(1, vitaGames.size)
        assertEquals("Shovel Knight", vitaGames.single().title)
        assertEquals(400L + sfoData.size + 200L + 300L, vitaGames.single().fileSizeBytes)

        // OpenMW: 1 game titled "Morrowind", size equals full morrowind bundle
        val omwGames = games.filter { it.platform == "openmw" }
        assertEquals(1, omwGames.size)
        assertEquals("Morrowind", omwGames.single().title)
        assertEquals(1000L + 300L + 200L, omwGames.single().fileSizeBytes)

        // Switch: only base [v0] 000 NSP
        val switchGames = games.filter { it.platform == "switch" }
        assertEquals(1, switchGames.size)
        assertEquals("13 Sentinels Aegis Rim", switchGames.single().title)

        // PS3: opaque PKG parsed via embedded SFO title
        val ps3Games = games.filter { it.platform == "ps3" }
        assertEquals(1, ps3Games.size)
        assertEquals("Journey", ps3Games.single().title)

        // PC Engine CD: 1 game whose size includes .bin track bytes
        val pceCdGames = games.filter { it.platform == "pcenginecd" }
        assertEquals(1, pceCdGames.size)
        assertEquals(pceCue.length() + 2048L, pceCdGames.single().fileSizeBytes)

        // 3DS: stripped -decrypted
        val n3dsGames = games.filter { it.platform == "3ds" }
        assertEquals(1, n3dsGames.size)
        assertEquals("Pokemon X", n3dsGames.single().title)

        // PICO-8: bare .png ignored, .p8.png kept
        val picoGames = games.filter { it.platform == "pico8" }
        assertEquals(1, picoGames.size)
        assertEquals("Celeste", picoGames.single().title)
    }

    @Test
    fun `ps3 pkg falls back cleanly to PKG Content ID when SFO is encrypted`() {
        val pkgFile = File(tempRoot, "61kG89J3KlaABCDEF0123456789ABCDEF0123456789ABCD.pkg")
        pkgFile.writeBytes(buildPs3PkgBytes("UP9000-NPUB30493_00-JOURNEYPS3000001", embeddedSfoTitle = null))

        assertEquals("JOURNEYPS3 [NPUB30493]", Ps3PkgParser.extractTitle(pkgFile))
    }

    @Test
    fun `incremental cache invalidates on asset changes or asset root updates and finds category-first artwork and playlists`() = runBlocking {
        val romsRoot = File(tempRoot, "Systems/ROMs").apply { mkdirs() }
        val savesRoot = File(tempRoot, "Systems/Assets/RetroArch/Saves").apply { mkdirs() }
        val assetsRoot = File(tempRoot, "Systems/Assets").apply { mkdirs() }
        val raRoot = File(tempRoot, "RetroArch").apply { mkdirs() }

        val smwRom = File(romsRoot, "snes/Super Mario World (USA).sfc").apply {
            parentFile!!.mkdirs()
            writeBytes(ByteArray(1024))
        }
        val cadashRom = File(romsRoot, "pcengine/Cadash (USA).pce").apply {
            parentFile!!.mkdirs()
            writeBytes(ByteArray(512))
        }

        // Extra Atari 2600 ROM added via RetroArch playlist under defaultRetroArchRoot/playlists
        val externalAtariDir = File(tempRoot, "External/Atari").apply { mkdirs() }
        val pitfall = File(externalAtariDir, "Pitfall! (USA).a26").apply { writeBytes(ByteArray(256)) }
        File(raRoot, "playlists").mkdirs()
        File(raRoot, "playlists/Atari - 2600.lpl").writeText(
            """
            {
              "items": [
                {
                  "path": "${pitfall.absolutePath.replace("\\", "\\\\")}",
                  "label": "Pitfall!",
                  "core_path": "/data/data/com.retroarch.aarch64/cores/stella_libretro_android.so",
                  "db_name": "Atari - 2600.lpl"
                }
              ]
            }
            """.trimIndent(),
        )

        val gameDao = InMemoryGameDao()
        val dirDao = InMemoryDirectoryStateDao()
        val settingsProvider = MutableSettingsProvider(
            AppSettings(
                romsRootPath = romsRoot.absolutePath,
                savesRootPath = savesRoot.absolutePath,
                retroHraiAssetsPath = assetsRoot.absolutePath,
            ),
        )
        val indexer = LibraryIndexer(
            gameDao = gameDao,
            directoryStateDao = dirDao,
            settingsRepository = settingsProvider,
            saveStateScanner = SaveStateScanner(defaultExtraRoots = emptyList()),
            runtimeState = ServerRuntimeState(),
            defaultRetroArchRoot = raRoot.absolutePath,
        )

        // 1. Initial scan
        val first = indexer.indexLibrary(forceFull = false)
        assertFalse(first.incrementalShortCircuit)
        assertEquals(3, first.totalGames)
        assertNotNull(gameDao.gamesByPath[pitfall.absolutePath])
        assertEquals("atari2600", gameDao.gamesByPath[pitfall.absolutePath]?.platform)

        // 2. Immediately repeating non-forced index short-circuits cleanly
        val second = indexer.indexLibrary(forceFull = false)
        assertTrue(second.incrementalShortCircuit)

        // 3. Adding gamelist.xml and category-first/alias cover art automatically invalidates cache
        val snesGamelist = File(assetsRoot, "snes/gamelist.xml").apply {
            parentFile!!.mkdirs()
            writeText(
                """
                <gameList>
                  <game>
                    <path>Super Mario World (USA).sfc</path>
                    <name>Super Mario World</name>
                    <desc>Classic SNES platformer starring Mario and Yoshi.</desc>
                    <genre>Platform</genre>
                    <developer>Nintendo</developer>
                  </game>
                </gameList>
                """.trimIndent(),
            )
        }
        val cadashCover = File(assetsRoot, "covers/tg16/Cadash (USA).png").apply {
            parentFile!!.mkdirs()
            writeBytes(ByteArray(64))
        }
        // Ensure mtime shifts noticeably if filesystem granularity is coarse
        snesGamelist.setLastModified(System.currentTimeMillis() + 2_000L)
        cadashCover.setLastModified(System.currentTimeMillis() + 2_000L)

        val third = indexer.indexLibrary(forceFull = false)
        assertFalse(third.incrementalShortCircuit)

        val smwEntity = gameDao.gamesByPath[smwRom.absolutePath]!!
        assertEquals("gamelist.xml", smwEntity.metadataSource)
        assertEquals("Classic SNES platformer starring Mario and Yoshi.", smwEntity.description)

        val cadashEntity = gameDao.gamesByPath[cadashRom.absolutePath]!!
        assertEquals(cadashCover.absolutePath, cadashEntity.coverArtPath)

        // 4. Changing settings asset roots automatically invalidates cache without forceFull
        val altAssetsRoot = File(tempRoot, "AltAssets").apply { mkdirs() }
        settingsProvider.current = settingsProvider.current.copy(retroHraiAssetsPath = altAssetsRoot.absolutePath)
        val fourth = indexer.indexLibrary(forceFull = false)
        assertFalse(fourth.incrementalShortCircuit)
    }
}

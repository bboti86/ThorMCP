package com.thormcp.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

data class PlatformStatRow(
    val platform: String,
    val gameCount: Int,
    val playedCount: Int,
    val totalBytes: Long,
)

data class ExistingRomInfo(
    val id: Long,
    val romPath: String,
    val fileModifiedAt: Long,
    val fileSizeBytes: Long,
)

data class OwnedTitleInfo(
    val normalizedTitle: String,
    val platform: String,
)

@Dao
interface GameDao {

    @Query(
        """
        SELECT games.* FROM games
        JOIN games_fts ON games.id = games_fts.rowid
        WHERE games_fts MATCH :ftsQuery
          AND (:platform IS NULL OR LOWER(games.platform) = LOWER(:platform))
          AND (:genre IS NULL OR LOWER(COALESCE(games.genre, '')) LIKE '%' || LOWER(:genre) || '%')
          AND (:hasSaveData IS NULL OR games.hasSaveData = :hasSaveData)
        ORDER BY
          CASE WHEN :sortBy = 'size_desc' THEN games.fileSizeBytes END DESC,
          CASE WHEN :sortBy = 'size_asc' THEN games.fileSizeBytes END ASC,
          CASE WHEN :sortBy = 'title' THEN LOWER(games.title) END ASC,
          CASE WHEN :sortBy = 'last_played' THEN COALESCE(games.lastPlayedTimestamp, 0) END DESC,
          games.hasSaveData DESC,
          COALESCE(games.lastPlayedTimestamp, 0) DESC,
          games.title ASC
        LIMIT :limit
        """,
    )
    suspend fun searchFts(
        ftsQuery: String,
        platform: String?,
        genre: String?,
        hasSaveData: Boolean?,
        limit: Int,
        sortBy: String = "default",
    ): List<GameEntity>

    @Query(
        """
        SELECT * FROM games
        WHERE (:likeQuery IS NULL OR LOWER(title) LIKE '%' || LOWER(:likeQuery) || '%'
               OR LOWER(COALESCE(description, '')) LIKE '%' || LOWER(:likeQuery) || '%'
               OR LOWER(COALESCE(genre, '')) LIKE '%' || LOWER(:likeQuery) || '%')
          AND (:platform IS NULL OR LOWER(platform) = LOWER(:platform))
          AND (:genre IS NULL OR LOWER(COALESCE(genre, '')) LIKE '%' || LOWER(:genre) || '%')
          AND (:hasSaveData IS NULL OR hasSaveData = :hasSaveData)
        ORDER BY
          CASE WHEN :sortBy = 'size_desc' THEN fileSizeBytes END DESC,
          CASE WHEN :sortBy = 'size_asc' THEN fileSizeBytes END ASC,
          CASE WHEN :sortBy = 'title' THEN LOWER(title) END ASC,
          CASE WHEN :sortBy = 'last_played' THEN COALESCE(lastPlayedTimestamp, 0) END DESC,
          hasSaveData DESC,
          COALESCE(lastPlayedTimestamp, 0) DESC,
          title ASC
        LIMIT :limit
        """,
    )
    suspend fun searchFiltered(
        likeQuery: String?,
        platform: String?,
        genre: String?,
        hasSaveData: Boolean?,
        limit: Int,
        sortBy: String = "default",
    ): List<GameEntity>

    @Query("SELECT * FROM games WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): GameEntity?

    @Query(
        """
        SELECT * FROM games
        WHERE LOWER(title) = LOWER(:title) OR normalizedTitle = :normalizedTitle
        LIMIT 1
        """,
    )
    suspend fun findByExactTitleOrNormalized(title: String, normalizedTitle: String): GameEntity?

    @Query(
        """
        SELECT * FROM games
        WHERE LOWER(title) LIKE '%' || LOWER(:title) || '%'
        ORDER BY LENGTH(title) ASC
        LIMIT 1
        """,
    )
    suspend fun findByTitleLike(title: String): GameEntity?

    @Query("SELECT id, romPath, fileModifiedAt, fileSizeBytes FROM games")
    suspend fun getAllExistingRomInfo(): List<ExistingRomInfo>

    @Query("SELECT normalizedTitle, platform FROM games")
    suspend fun getAllOwnedTitles(): List<OwnedTitleInfo>

    @Query("SELECT * FROM games ORDER BY platform ASC, title ASC")
    suspend fun getAllGames(): List<GameEntity>

    @Query(
        """
        SELECT platform,
               COUNT(*) AS gameCount,
               SUM(CASE WHEN hasSaveData = 1 THEN 1 ELSE 0 END) AS playedCount,
               COALESCE(SUM(fileSizeBytes), 0) AS totalBytes
        FROM games
        GROUP BY platform
        ORDER BY gameCount DESC, platform ASC
        """,
    )
    suspend fun getPlatformStats(): List<PlatformStatRow>

    @Query(
        """
        SELECT platform,
               COUNT(*) AS gameCount,
               SUM(CASE WHEN hasSaveData = 1 THEN 1 ELSE 0 END) AS playedCount,
               COALESCE(SUM(fileSizeBytes), 0) AS totalBytes
        FROM games
        GROUP BY platform
        ORDER BY gameCount DESC, platform ASC
        """,
    )
    fun observePlatformStats(): Flow<List<PlatformStatRow>>

    @Query("SELECT COUNT(*) FROM games")
    suspend fun getTotalCount(): Int

    @Query("SELECT COUNT(*) FROM games")
    fun observeTotalCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM games WHERE hasSaveData = 1")
    suspend fun getTotalPlayedCount(): Int

    @Query("SELECT COUNT(*) FROM games WHERE hasSaveData = 1")
    fun observePlayedCount(): Flow<Int>

    @Query("SELECT COALESCE(SUM(fileSizeBytes), 0) FROM games")
    suspend fun getTotalStorageBytes(): Long

    @Query("SELECT COALESCE(SUM(fileSizeBytes), 0) FROM games")
    fun observeTotalStorageBytes(): Flow<Long>

    @Query("SELECT * FROM games ORDER BY hasSaveData DESC, title ASC LIMIT :limit")
    fun observeRecentOrAll(limit: Int = 500): Flow<List<GameEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(games: List<GameEntity>)

    @Query("DELETE FROM games WHERE romPath IN (:romPaths)")
    suspend fun deleteByRomPaths(romPaths: List<String>)

    @Query("DELETE FROM games")
    suspend fun clearAll()

    @Transaction
    suspend fun applyIncrementalChanges(
        upserts: List<GameEntity>,
        deletedPaths: List<String>,
    ) {
        deletedPaths.chunked(500).forEach { chunk ->
            deleteByRomPaths(chunk)
        }
        upserts.chunked(250).forEach { chunk ->
            upsertAll(chunk)
        }
    }
}

@Dao
interface DirectoryStateDao {
    @Query("SELECT * FROM directory_state")
    suspend fun getAll(): List<DirectoryStateEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<DirectoryStateEntity>)

    @Query("DELETE FROM directory_state WHERE dirPath IN (:dirPaths)")
    suspend fun deleteByPaths(dirPaths: List<String>)

    @Query("DELETE FROM directory_state")
    suspend fun clearAll()
}

package com.thormcp.app.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "games",
    indices = [
        Index(value = ["romPath"], unique = true),
        Index(value = ["platform"]),
        Index(value = ["normalizedTitle"]),
    ],
)
data class GameEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val title: String,
    val normalizedTitle: String,
    val platform: String,
    val romPath: String,
    val fileSizeBytes: Long = 0L,
    val fileModifiedAt: Long = 0L,
    val description: String? = null,
    val genre: String? = null,
    val releaseDate: String? = null,
    val developer: String? = null,
    val publisher: String? = null,
    val players: String? = null,
    val rating: Float? = null,
    val coverArtPath: String? = null,
    val manualPdfPath: String? = null,
    val hasSaveData: Boolean = false,
    val saveFilesJson: String = "[]",
    val lastPlayedTimestamp: Long? = null,
    val metadataSource: String = "filename",
    val indexedAt: Long = 0L,
)

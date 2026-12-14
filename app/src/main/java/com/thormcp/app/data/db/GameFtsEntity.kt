package com.thormcp.app.data.db

import androidx.room.Entity
import androidx.room.Fts4

@Fts4(contentEntity = GameEntity::class)
@Entity(tableName = "games_fts")
data class GameFtsEntity(
    val title: String,
    val platform: String,
    val genre: String?,
    val description: String?,
    val developer: String?,
    val publisher: String?,
)

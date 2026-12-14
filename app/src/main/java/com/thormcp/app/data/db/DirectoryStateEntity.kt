package com.thormcp.app.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "directory_state")
data class DirectoryStateEntity(
    @PrimaryKey
    val dirPath: String,
    val lastModifiedAt: Long,
    val fileCount: Int,
    val lastScannedAt: Long,
)

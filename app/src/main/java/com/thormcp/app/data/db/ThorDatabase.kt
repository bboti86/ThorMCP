package com.thormcp.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        GameEntity::class,
        GameFtsEntity::class,
        DirectoryStateEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class ThorDatabase : RoomDatabase() {
    abstract fun gameDao(): GameDao
    abstract fun directoryStateDao(): DirectoryStateDao

    companion object {
        fun create(context: Context): ThorDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                ThorDatabase::class.java,
                "thormcp_library.db",
            )
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
    }
}

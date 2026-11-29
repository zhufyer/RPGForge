package com.rpgforge.app.core.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "games")
data class GameEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val rootPath: String,
    val entryFile: String,
    val engineType: EngineType,
    val coverImagePath: String? = null,
    val playtimeSeconds: Long = 0L,
    val lastPlayedAt: Long = 0L,
    val addedAt: Long = System.currentTimeMillis(),
    val customFontPath: String? = null,
    val encoding: String = "auto",
    val forceCanvasRenderer: Boolean = false
)

enum class LibraryViewMode {
    LIST,
    GRID_2,
    GRID_COMPACT_3,
    GRID_5
}

enum class LibrarySortMode {
    RECENT,
    NAME_ASC
}

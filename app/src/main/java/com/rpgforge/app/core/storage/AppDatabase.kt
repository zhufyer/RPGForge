package com.rpgforge.app.core.storage

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Update
import com.rpgforge.app.core.model.EngineType
import com.rpgforge.app.core.model.GameEntry
import kotlinx.coroutines.flow.Flow

class EngineTypeConverters {
    @TypeConverter
    fun fromEngineType(value: EngineType): String = value.name

    @TypeConverter
    fun toEngineType(value: String): EngineType = EngineType.valueOf(value)
}

@Dao
interface GameDao {
    @Query("SELECT * FROM games ORDER BY lastPlayedAt DESC, addedAt DESC")
    fun observeAllByRecent(): Flow<List<GameEntry>>

    @Query("SELECT * FROM games ORDER BY title COLLATE NOCASE ASC")
    fun observeAllByName(): Flow<List<GameEntry>>

    @Query("SELECT * FROM games WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): GameEntry?

    @Query("SELECT * FROM games WHERE rootPath = :rootPath LIMIT 1")
    suspend fun findByPath(rootPath: String): GameEntry?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(game: GameEntry): Long

    @Update
    suspend fun update(game: GameEntry)

    @Delete
    suspend fun delete(game: GameEntry)

    @Query("UPDATE games SET lastPlayedAt = :timestamp, playtimeSeconds = playtimeSeconds + :deltaSeconds WHERE id = :id")
    suspend fun recordSession(id: Long, timestamp: Long, deltaSeconds: Long)
}

@Database(entities = [GameEntry::class], version = 1, exportSchema = false)
@TypeConverters(EngineTypeConverters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun gameDao(): GameDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "rpgforge.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}

package com.example.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "history")
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val url: String,
    val title: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val url: String,
    val title: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Dao
interface WebLauncherDao {
    @Query("SELECT * FROM history ORDER BY timestamp DESC")
    fun getAllHistory(): Flow<List<HistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(history: HistoryEntity)

    @Query("DELETE FROM history WHERE id = :id")
    suspend fun deleteHistoryById(id: Int)

    @Query("DELETE FROM history")
    suspend fun clearHistory()

    @Query("SELECT * FROM favorites ORDER BY timestamp DESC")
    fun getAllFavorites(): Flow<List<FavoriteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFavorite(favorite: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE url = :url")
    suspend fun deleteFavoriteByUrl(url: String)

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE url = :url LIMIT 1)")
    suspend fun isFavorite(url: String): Boolean
}

@Database(entities = [HistoryEntity::class, FavoriteEntity::class], version = 1, exportSchema = false)
abstract class WebLauncherDatabase : RoomDatabase() {
    abstract fun dao(): WebLauncherDao

    companion object {
        @Volatile
        private var INSTANCE: WebLauncherDatabase? = null

        fun getDatabase(context: Context): WebLauncherDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    WebLauncherDatabase::class.java,
                    "weblauncher_database"
                ).build()
                INSTANCE = instance
                instance
            }
        }
    }
}

class WebLauncherRepository(private val dao: WebLauncherDao) {
    val allHistory: Flow<List<HistoryEntity>> = dao.getAllHistory()
    val allFavorites: Flow<List<FavoriteEntity>> = dao.getAllFavorites()

    suspend fun insertHistory(url: String, title: String) {
        dao.insertHistory(HistoryEntity(url = url, title = title))
    }

    suspend fun deleteHistory(id: Int) {
        dao.deleteHistoryById(id)
    }

    suspend fun clearHistory() {
        dao.clearHistory()
    }

    suspend fun insertFavorite(url: String, title: String) {
        dao.insertFavorite(FavoriteEntity(url = url, title = title))
    }

    suspend fun deleteFavorite(url: String) {
        dao.deleteFavoriteByUrl(url)
    }

    suspend fun isFavorite(url: String): Boolean {
        return dao.isFavorite(url)
    }
}

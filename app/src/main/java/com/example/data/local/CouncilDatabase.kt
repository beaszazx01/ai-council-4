package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "council_sessions")
data class CouncilSessionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val prompt: String,
    val roundCount: Int,
    val chairProviderId: String,
    val chairModelId: String,
    val consensusContent: String,
    val fallbackNotice: String?,
    val payloadJson: String,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Dao
interface CouncilSessionDao {
    @Query("SELECT * FROM council_sessions ORDER BY createdAtMillis DESC")
    fun observeAllSessions(): Flow<List<CouncilSessionEntity>>

    @Query("SELECT * FROM council_sessions WHERE id = :id LIMIT 1")
    suspend fun getSessionById(id: Long): CouncilSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: CouncilSessionEntity): Long

    @Query("DELETE FROM council_sessions WHERE id = :id")
    suspend fun deleteSessionById(id: Long)

    @Query("DELETE FROM council_sessions")
    suspend fun deleteAllSessions()
}

@Database(entities = [CouncilSessionEntity::class], version = 1, exportSchema = false)
abstract class CouncilDatabase : RoomDatabase() {
    abstract fun councilSessionDao(): CouncilSessionDao

    companion object {
        @Volatile
        private var INSTANCE: CouncilDatabase? = null

        fun getInstance(context: Context): CouncilDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    CouncilDatabase::class.java,
                    "ai_council_4.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}

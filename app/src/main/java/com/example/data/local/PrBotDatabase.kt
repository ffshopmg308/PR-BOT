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

@Entity(tableName = "task_history")
data class TaskHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long,
    val taskTitle: String,
    val targetHandle: String,
    val resultStatus: String,
    val durationMs: Long,
    val failureReason: String? = null,
    val confirmationProof: String? = null,
    val domain: String = ""
)

@Entity(tableName = "verification_records")
data class VerificationRecordEntity(
    @PrimaryKey val normalizedHandle: String,
    val lastVerifiedState: String,
    val confirmedAtMs: Long,
    val source: String
)

@Entity(tableName = "bot_logs")
data class BotLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long,
    val level: String,
    val category: String,
    val message: String,
    val confidence: Float? = null
)

@Dao
interface TaskHistoryDao {
    @Query("SELECT * FROM task_history ORDER BY timestampMs DESC LIMIT 300")
    fun observeHistory(): Flow<List<TaskHistoryEntity>>

    @Query("SELECT COUNT(*) FROM task_history WHERE resultStatus = 'CONFIRMED'")
    fun observeTotalConfirmedCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: TaskHistoryEntity)

    @Query("DELETE FROM task_history")
    suspend fun clearAll()
}

@Dao
interface VerificationDao {
    @Query("SELECT * FROM verification_records ORDER BY confirmedAtMs DESC")
    fun observeAll(): Flow<List<VerificationRecordEntity>>

    @Query("SELECT normalizedHandle FROM verification_records WHERE lastVerifiedState = 'CONFIRMED' OR lastVerifiedState = 'ALREADY_SUBSCRIBED'")
    suspend fun getConfirmedHandles(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(record: VerificationRecordEntity)
}

@Dao
interface BotLogDao {
    @Query("SELECT * FROM bot_logs ORDER BY timestampMs DESC LIMIT 400")
    fun observeLogs(): Flow<List<BotLogEntity>>

    @Insert
    suspend fun insert(log: BotLogEntity)

    @Query("DELETE FROM bot_logs WHERE id NOT IN (SELECT id FROM bot_logs ORDER BY timestampMs DESC LIMIT 400)")
    suspend fun pruneOld()

    @Query("DELETE FROM bot_logs")
    suspend fun clearAll()
}

@Database(
    entities = [TaskHistoryEntity::class, VerificationRecordEntity::class, BotLogEntity::class],
    version = 1,
    exportSchema = false
)
abstract class PrBotDatabase : RoomDatabase() {
    abstract fun taskHistoryDao(): TaskHistoryDao
    abstract fun verificationDao(): VerificationDao
    abstract fun botLogDao(): BotLogDao

    companion object {
        @Volatile
        private var instance: PrBotDatabase? = null

        fun getInstance(context: Context): PrBotDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    PrBotDatabase::class.java,
                    "prbot_local.db"
                ).build().also { instance = it }
            }
        }
    }
}

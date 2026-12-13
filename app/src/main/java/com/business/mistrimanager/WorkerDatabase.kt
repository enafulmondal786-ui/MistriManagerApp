package com.business.mistrimanager

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

enum class CallStatus {
    PENDING,
    CONNECTED,
    NO_ANSWER
}

enum class TradeCategory(val bnTitle: String, val enTitle: String) {
    UNASSIGNED("অনির্ধারিত", "Unassigned"),
    RAJ_MISTRI("রাজমিস্ত্রি", "Mason"),
    ROD_MISTRI("রড মিস্ত্রি", "Rod Mistri"),
    KATH_MISTRI("কাঠমিস্ত্রি", "Carpenter"),
    ELECTRICIAN("ইলেকট্রিশিয়ান", "Electrician"),
    PLUMBER("প্লাম্বার", "Plumber"),
    PAINTER("পেইন্টার", "Painter"),
    LABORER("লেবার", "Laborer")
}

@Entity(tableName = "workers")
data class WorkerEntity(
    @PrimaryKey val phone: String,
    val name: String? = null,
    val location: String? = null,
    val category: TradeCategory = TradeCategory.UNASSIGNED,
    val isTeamLeader: Boolean = false,
    val mistriCount: Int = 0,
    val laborCount: Int = 0,
    val teamGroupName: String? = null,
    val dailyWage: String? = null,
    val availability: String? = null,
    val notes: String? = null,
    val callStatus: CallStatus = CallStatus.PENDING,
    val followUpMillis: Long? = null,
    val followUpText: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
) {
    val totalTeamSize: Int
        get() = if (isTeamLeader) (mistriCount + laborCount) else 1
}

@Dao
interface WorkerDao {
    @Query("SELECT * FROM workers ORDER BY updatedAt DESC")
    fun getAllWorkers(): Flow<List<WorkerEntity>>

    @Query("SELECT * FROM workers WHERE phone = :phone LIMIT 1")
    suspend fun getWorkerByPhone(phone: String): WorkerEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnoreDuplicates(workers: List<WorkerEntity>): List<Long>

    @Update
    suspend fun updateWorker(worker: WorkerEntity)

    @Query("SELECT * FROM workers WHERE followUpMillis IS NOT NULL AND followUpMillis > 0 ORDER BY followUpMillis ASC")
    fun getScheduledFollowUps(): Flow<List<WorkerEntity>>
}

@Database(entities = [WorkerEntity::class], version = 1)
abstract class AppDatabase : RoomDatabase() {
    abstract fun workerDao(): WorkerDao

    companion object {
        @Volatile private var INSTANCE: AppDatabase? = null
        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "mistri_offline_db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}

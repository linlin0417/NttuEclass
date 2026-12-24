package tw.edu.irika.nttueclass.data.local.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import tw.edu.irika.nttueclass.data.local.db.entity.TaskEntity

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks ORDER BY dueDateTime ASC")
    fun getAllTasks(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks ORDER BY dueDateTime ASC")
    suspend fun getAllTasksList(): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE isManual = 1 ORDER BY dueDateTime ASC")
    suspend fun getManualTasksList(): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): TaskEntity?

    @Query("UPDATE tasks SET content = :content, attachmentsJson = :attachmentsJson WHERE id = :id")
    suspend fun updateDetail(id: String, content: String, attachmentsJson: String)

    @Query("UPDATE tasks SET isIgnored = :isIgnored WHERE id = :id")
    suspend fun setIgnored(id: String, isIgnored: Boolean)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTask(task: TaskEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(tasks: List<TaskEntity>)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM tasks WHERE isManual = 0")
    suspend fun deleteSyncedOnly()

    @Query("DELETE FROM tasks")
    suspend fun deleteAll()
}

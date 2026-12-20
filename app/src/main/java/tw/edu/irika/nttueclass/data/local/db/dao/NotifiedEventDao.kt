package tw.edu.irika.nttueclass.data.local.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import tw.edu.irika.nttueclass.data.local.db.entity.NotifiedEventEntity

@Dao
interface NotifiedEventDao {
    @Query("SELECT EXISTS(SELECT 1 FROM notified_events WHERE eventKey = :eventKey)")
    suspend fun exists(eventKey: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(event: NotifiedEventEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(events: List<NotifiedEventEntity>)

    @Query("DELETE FROM notified_events WHERE notifiedAtMillis < :cutoffMillis")
    suspend fun deleteOlderThan(cutoffMillis: Long)

    @Query("DELETE FROM notified_events WHERE eventKey LIKE :prefix || '%'")
    suspend fun deleteByPrefix(prefix: String)

    @Query("DELETE FROM notified_events")
    suspend fun deleteAll()
}

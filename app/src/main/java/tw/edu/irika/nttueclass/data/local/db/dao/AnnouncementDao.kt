package tw.edu.irika.nttueclass.data.local.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import tw.edu.irika.nttueclass.data.local.db.entity.AnnouncementEntity

@Dao
interface AnnouncementDao {
    @Query("SELECT * FROM announcements ORDER BY date DESC")
    fun getAllAnnouncements(): Flow<List<AnnouncementEntity>>

    @Query("SELECT * FROM announcements ORDER BY date DESC")
    suspend fun getAllAnnouncementsList(): List<AnnouncementEntity>

    @Query("SELECT * FROM announcements WHERE courseId = :courseId ORDER BY date DESC")
    fun getAnnouncementsByCourse(courseId: String): Flow<List<AnnouncementEntity>>

    @Query("SELECT * FROM announcements WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): AnnouncementEntity?

    @Query("SELECT id FROM announcements WHERE isRead = 1")
    suspend fun getReadIds(): List<String>

    @Query("UPDATE announcements SET isRead = 1, isUnread = 0 WHERE id = :id")
    suspend fun markAsRead(id: String)

    @Query("UPDATE announcements SET content = :content, attachmentsJson = :attachmentsJson WHERE id = :id")
    suspend fun updateDetail(id: String, content: String, attachmentsJson: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(announcements: List<AnnouncementEntity>)

    @Query("DELETE FROM announcements WHERE courseId = :courseId")
    suspend fun deleteByCourseId(courseId: String)

    @Query("DELETE FROM announcements")
    suspend fun deleteAll()
}

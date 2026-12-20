package tw.edu.irika.nttueclass.data.local.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import tw.edu.irika.nttueclass.domain.model.Announcement
import tw.edu.irika.nttueclass.domain.model.decodeAttachments
import tw.edu.irika.nttueclass.domain.model.encodeAttachments

@Entity(
    tableName = "announcements",
    indices = [
        Index(value = ["courseId"]),
        Index(value = ["date"])
    ]
)
data class AnnouncementEntity(
    @PrimaryKey val id: String,
    val courseId: String,
    val courseName: String,
    val title: String,
    val date: String,
    val author: String,
    val contentSummary: String,
    val isUnread: Boolean,
    val hasAttachment: Boolean,
    val url: String = "",
    val content: String = "",
    val attachmentsJson: String = "[]",
    val isRead: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun toDomain(): Announcement = Announcement(
        id = id,
        courseId = courseId,
        courseName = courseName,
        title = title,
        date = date,
        author = author,
        contentSummary = contentSummary,
        isUnread = isUnread,
        hasAttachment = hasAttachment,
        url = url,
        content = content,
        attachments = decodeAttachments(attachmentsJson),
        isRead = isRead
    )

    companion object {
        fun fromDomain(domain: Announcement): AnnouncementEntity = AnnouncementEntity(
            id = domain.id,
            courseId = domain.courseId,
            courseName = domain.courseName,
            title = domain.title,
            date = domain.date,
            author = domain.author,
            contentSummary = domain.contentSummary,
            isUnread = domain.isUnread,
            hasAttachment = domain.hasAttachment,
            url = domain.url,
            content = domain.content,
            attachmentsJson = encodeAttachments(domain.attachments),
            isRead = domain.isRead
        )
    }
}

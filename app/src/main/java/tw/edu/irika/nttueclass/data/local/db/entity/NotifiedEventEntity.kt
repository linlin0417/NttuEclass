package tw.edu.irika.nttueclass.data.local.db.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "notified_events")
data class NotifiedEventEntity(
    @PrimaryKey val eventKey: String,
    val eventType: String,
    val notifiedAtMillis: Long
)

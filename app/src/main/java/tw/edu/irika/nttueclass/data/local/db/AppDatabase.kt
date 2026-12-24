package tw.edu.irika.nttueclass.data.local.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import tw.edu.irika.nttueclass.data.local.db.dao.AnnouncementDao
import tw.edu.irika.nttueclass.data.local.db.dao.CourseDao
import tw.edu.irika.nttueclass.data.local.db.dao.CourseMaterialDao
import tw.edu.irika.nttueclass.data.local.db.dao.NotifiedEventDao
import tw.edu.irika.nttueclass.data.local.db.dao.TaskDao
import tw.edu.irika.nttueclass.data.local.db.dao.TimetableDao
import tw.edu.irika.nttueclass.data.local.db.entity.AnnouncementEntity
import tw.edu.irika.nttueclass.data.local.db.entity.CourseEntity
import tw.edu.irika.nttueclass.data.local.db.entity.CourseMaterialEntity
import tw.edu.irika.nttueclass.data.local.db.entity.NotifiedEventEntity
import tw.edu.irika.nttueclass.data.local.db.entity.TaskEntity
import tw.edu.irika.nttueclass.data.local.db.entity.TimetableSlotEntity

@Database(
    entities = [
        CourseEntity::class,
        TimetableSlotEntity::class,
        AnnouncementEntity::class,
        TaskEntity::class,
        CourseMaterialEntity::class,
        NotifiedEventEntity::class
    ],
    version = 9,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun courseDao(): CourseDao
    abstract fun timetableDao(): TimetableDao
    abstract fun announcementDao(): AnnouncementDao
    abstract fun taskDao(): TaskDao
    abstract fun courseMaterialDao(): CourseMaterialDao
    abstract fun notifiedEventDao(): NotifiedEventDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_announcements_courseId` ON `announcements` (`courseId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_announcements_date` ON `announcements` (`date`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_roll_call_records_sessionId_studentId` ON `roll_call_records` (`sessionId`, `studentId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_tasks_dueDateTime` ON `tasks` (`dueDateTime`)")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS `roll_call_records`")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `notified_events` (
                        `eventKey` TEXT NOT NULL,
                        `eventType` TEXT NOT NULL,
                        `notifiedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`eventKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL("ALTER TABLE `courses` ADD COLUMN `isManual` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `timetable_slots` ADD COLUMN `isManual` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `announcements` ADD COLUMN `url` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `announcements` ADD COLUMN `content` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `announcements` ADD COLUMN `attachmentsJson` TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("ALTER TABLE `announcements` ADD COLUMN `isRead` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `content` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `attachmentsJson` TEXT NOT NULL DEFAULT '[]'")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `isIgnored` INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `isManual` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `startTime` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `endTime` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `location` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `reminderOffsetsCsv` TEXT NOT NULL DEFAULT ''")
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "nttu_eclass.db"
                )
                    .addMigrations(MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}

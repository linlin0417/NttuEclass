package tw.edu.irika.nttueclass.notification

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationChannelGroup
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import tw.edu.irika.nttueclass.MainActivity
import tw.edu.irika.nttueclass.R
import tw.edu.irika.nttueclass.domain.model.Announcement
import tw.edu.irika.nttueclass.domain.model.TaskItem
import tw.edu.irika.nttueclass.domain.model.TimetableSlot
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
open class NotificationHelper @Inject constructor(
    @param:ApplicationContext private val context: Context
) {

    fun createNotificationChannels() {
        val notificationManager = context.getSystemService(NotificationManager::class.java) ?: return

        val academicGroup = NotificationChannelGroup(
            GROUP_ACADEMIC,
            context.getString(R.string.notif_group_academic)
        )
        val accountGroup = NotificationChannelGroup(
            GROUP_ACCOUNT,
            context.getString(R.string.notif_group_account)
        )
        notificationManager.createNotificationChannelGroups(listOf(academicGroup, accountGroup))

        val classChannel = NotificationChannel(
            CHANNEL_CLASS_REMINDER,
            context.getString(R.string.notif_channel_class_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.notif_channel_class_desc)
            group = GROUP_ACADEMIC
            enableVibration(true)
            enableLights(true)
        }

        val taskChannel = NotificationChannel(
            CHANNEL_TASK_ALERT,
            context.getString(R.string.notif_channel_task_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.notif_channel_task_desc)
            group = GROUP_ACADEMIC
            enableVibration(true)
            enableLights(true)
        }

        val announcementChannel = NotificationChannel(
            CHANNEL_ANNOUNCEMENT,
            context.getString(R.string.notif_channel_announcement_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.notif_channel_announcement_desc)
            group = GROUP_ACADEMIC
            enableVibration(false)
        }

        val authChannel = NotificationChannel(
            CHANNEL_AUTH_ALERT,
            context.getString(R.string.notif_channel_auth_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.notif_channel_auth_desc)
            group = GROUP_ACCOUNT
            enableVibration(true)
            enableLights(true)
        }

        notificationManager.createNotificationChannels(
            listOf(classChannel, taskChannel, announcementChannel, authChannel)
        )
    }

    open fun showClassReminderNotification(
        slot: TimetableSlot,
        startTime: String,
        leadMinutes: Int
    ) {
        try {
            val notificationId = classReminderId(slot.dayOfWeek, slot.periodNumber)
            val pendingIntent = createContentIntent(
                requestCode = notificationId,
                route = ROUTE_TIMETABLE,
                courseId = slot.courseId.takeIf { it.isNotBlank() }
            )

            val classroomText = slot.classroom.ifBlank { "未指定教室" }
            val instructorText = slot.instructor.ifBlank { "未指定教師" }
            val leadText = "${leadMinutes} 分鐘後開始"

            val notification = NotificationCompat.Builder(context, CHANNEL_CLASS_REMINDER)
                .setSmallIcon(R.drawable.ic_stat_notification)
                .setColor(ContextCompat.getColor(context, R.color.notification_accent))
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setContentTitle("下一堂課提醒：${slot.courseName}")
                .setContentText("$leadText｜$startTime 於 $classroomText ($instructorText)")
                .setStyle(
                    NotificationCompat.BigTextStyle().bigText(
                        "課程：${slot.courseName}\n開始時間：$startTime（$leadText）\n上課教室：$classroomText\n授課教師：$instructorText"
                    )
                )
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .build()

            notifySafe(notificationId, notification)
        } catch (_: Exception) {
        }
    }

    fun showTaskAlertNotification(
        task: TaskItem,
        milestoneHours: Int
    ) {
        try {
            val notificationId = taskAlertId(task.id, milestoneHours)
            val pendingIntent = createContentIntent(
                requestCode = notificationId,
                route = ROUTE_TASKS,
                courseId = task.courseId.takeIf { it.isNotBlank() }
            )

            val isUrgent = milestoneHours <= 3 || task.remainingHours <= 3L
            val prefix = if (isUrgent) "【即將截止預警】" else "【作業繳交提醒】"
            val remainingText = if (task.remainingHours <= 0L) {
                "剩餘不到 1 小時"
            } else {
                "剩餘約 ${task.remainingHours} 小時"
            }

            val notification = NotificationCompat.Builder(context, CHANNEL_TASK_ALERT)
                .setSmallIcon(R.drawable.ic_stat_notification)
                .setColor(ContextCompat.getColor(context, R.color.notification_accent))
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setContentTitle("$prefix${task.courseName}")
                .setContentText("${task.title}（$remainingText）")
                .setStyle(
                    NotificationCompat.BigTextStyle().bigText(
                        "項目：${task.title}\n課程：${task.courseName}\n截止時間：${task.dueDateTime}\n狀態：$remainingText，請及早繳交以確保成績權益！"
                    )
                )
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .build()

            notifySafe(notificationId, notification)
        } catch (_: Exception) {
        }
    }

    fun showAnnouncementNotification(announcement: Announcement) {
        try {
            val notificationId = announcementId(announcement.id)
            val isNumericCourseId = announcement.courseId.isNotBlank() &&
                announcement.courseId.all { it.isDigit() }
            val route = if (isNumericCourseId) {
                "course_detail/${announcement.courseId}"
            } else {
                ROUTE_COURSES
            }
            val pendingIntent = createContentIntent(
                requestCode = notificationId,
                route = route,
                courseId = announcement.courseId.takeIf { it.isNotBlank() },
                initialTab = 1
            )

            val notification = NotificationCompat.Builder(context, CHANNEL_ANNOUNCEMENT)
                .setSmallIcon(R.drawable.ic_stat_notification)
                .setColor(ContextCompat.getColor(context, R.color.notification_accent))
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setContentTitle("新公告：${announcement.courseName}")
                .setContentText(announcement.title)
                .setStyle(
                    NotificationCompat.BigTextStyle().bigText(
                        announcement.contentSummary.ifBlank { announcement.title }
                    )
                )
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .build()

            notifySafe(notificationId, notification)
        } catch (_: Exception) {
        }
    }

    fun showAnnouncementSummaryNotification(count: Int, latestTitle: String) {
        try {
            val notificationId = ANNOUNCEMENT_SUMMARY_NOTIFICATION_ID
            val pendingIntent = createContentIntent(
                requestCode = notificationId,
                route = ROUTE_COURSES,
                initialTab = 1
            )

            val contentText = if (latestTitle.isNotBlank()) {
                "共有 $count 則新公告，最新：$latestTitle"
            } else {
                "共有 $count 則未讀新公告"
            }

            val notification = NotificationCompat.Builder(context, CHANNEL_ANNOUNCEMENT)
                .setSmallIcon(R.drawable.ic_stat_notification)
                .setColor(ContextCompat.getColor(context, R.color.notification_accent))
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setContentTitle("課程新公告 ($count)")
                .setContentText(contentText)
                .setStyle(NotificationCompat.BigTextStyle().bigText(contentText))
                .setNumber(count)
                .setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .build()

            notifySafe(notificationId, notification)
        } catch (_: Exception) {
        }
    }

    fun showAuthReauthNotification() {
        try {
            val notificationId = AUTH_ALERT_NOTIFICATION_ID
            val pendingIntent = createContentIntent(
                requestCode = notificationId,
                route = ROUTE_DASHBOARD
            )

            val notification = NotificationCompat.Builder(context, CHANNEL_AUTH_ALERT)
                .setSmallIcon(R.drawable.ic_stat_notification)
                .setColor(ContextCompat.getColor(context, R.color.notification_accent))
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setContentTitle("學園登入已失效")
                .setContentText("學園登入已失效，請開啟 App 重新登入")
                .setStyle(
                    NotificationCompat.BigTextStyle().bigText(
                        "學園登入已失效，請開啟 App 重新登入以恢復課程資料同步與提醒。"
                    )
                )
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .build()

            notifySafe(notificationId, notification)
        } catch (_: Exception) {
        }
    }

    open fun cancelAllNotifications() {
        try {
            NotificationManagerCompat.from(context).cancelAll()
        } catch (_: Exception) {
        }
    }

    private fun createContentIntent(
        requestCode: Int,
        route: String,
        courseId: String? = null,
        initialTab: Int? = null
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_NAV_ROUTE, route)
            if (courseId != null) {
                putExtra(EXTRA_COURSE_ID, courseId)
            }
            if (initialTab != null) {
                putExtra(EXTRA_INITIAL_TAB, initialTab)
            }
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun notifySafe(id: Int, notification: Notification) {
        try {
            val hasPermission = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasPermission) return

            val manager = NotificationManagerCompat.from(context)
            if (manager.areNotificationsEnabled()) {
                manager.notify(id, notification)
            }
        } catch (_: SecurityException) {
        }
    }

    companion object {
        const val GROUP_ACADEMIC = "group_academic"
        const val GROUP_ACCOUNT = "group_account"

        const val CHANNEL_CLASS_REMINDER = "channel_class_reminder"
        const val CHANNEL_TASK_ALERT = "channel_task_alert"
        const val CHANNEL_ANNOUNCEMENT = "channel_announcement"
        const val CHANNEL_AUTH_ALERT = "channel_auth_alert"

        const val EXTRA_NAV_ROUTE = "extra_nav_route"
        const val EXTRA_COURSE_ID = "extra_course_id"
        const val EXTRA_INITIAL_TAB = "extra_initial_tab"

        const val ROUTE_DASHBOARD = "dashboard"
        const val ROUTE_TIMETABLE = "timetable"
        const val ROUTE_COURSES = "courses"
        const val ROUTE_TASKS = "tasks"

        const val ANNOUNCEMENT_SUMMARY_NOTIFICATION_ID = 80001
        const val AUTH_ALERT_NOTIFICATION_ID = 90001

        fun classReminderId(dayOfWeek: Int, periodNumber: Int): Int =
            10000 + dayOfWeek * 100 + periodNumber

        fun announcementId(announcementId: String): Int =
            30000 + (announcementId.hashCode() and 0x7FFF)

        fun taskAlertId(taskId: String, milestoneHours: Int): Int =
            50000 + ("${taskId}_$milestoneHours".hashCode() and 0x7FFF)
    }
}

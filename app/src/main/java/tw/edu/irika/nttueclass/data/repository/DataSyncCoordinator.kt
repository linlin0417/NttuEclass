package tw.edu.irika.nttueclass.data.repository

import android.content.Context
import android.os.Environment
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import tw.edu.irika.nttueclass.data.local.db.dao.AnnouncementDao
import tw.edu.irika.nttueclass.data.local.db.dao.CourseDao
import tw.edu.irika.nttueclass.data.local.db.dao.CourseMaterialDao
import tw.edu.irika.nttueclass.data.local.db.dao.TaskDao
import tw.edu.irika.nttueclass.data.local.db.dao.TimetableDao
import tw.edu.irika.nttueclass.data.local.preferences.AppPreferencesRepository
import tw.edu.irika.nttueclass.data.local.security.SecureCredentialStorage
import tw.edu.irika.nttueclass.di.DispatcherProvider
import tw.edu.irika.nttueclass.domain.repository.IAnnouncementRepository
import tw.edu.irika.nttueclass.domain.repository.ICourseRepository
import tw.edu.irika.nttueclass.domain.repository.IDataSyncCoordinator
import tw.edu.irika.nttueclass.domain.repository.ITaskRepository
import tw.edu.irika.nttueclass.domain.repository.ITimetableRepository
import tw.edu.irika.nttueclass.domain.repository.SyncSummary
import tw.edu.irika.nttueclass.notification.ClassReminderScheduler
import tw.edu.irika.nttueclass.notification.ExamReminderScheduler
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DataSyncCoordinator private constructor(
    private val context: Context,
    private val timetableRepository: ITimetableRepository,
    private val courseRepository: ICourseRepository,
    private val announcementRepository: IAnnouncementRepository,
    private val taskRepository: ITaskRepository,
    private val timetableDao: TimetableDao,
    private val courseDao: CourseDao,
    private val announcementDao: AnnouncementDao,
    private val taskDao: TaskDao,
    private val courseMaterialDao: CourseMaterialDao,
    private val storage: SecureCredentialStorage,
    private val classReminderScheduler: ClassReminderScheduler?,
    private val examReminderScheduler: ExamReminderScheduler?,
    private val appPreferencesRepository: AppPreferencesRepository?,
    private val dispatchers: DispatcherProvider,
    private val onRescheduleReminders: (suspend (List<tw.edu.irika.nttueclass.domain.model.TimetableSlot>) -> Unit)?,
    private val onCancelReminders: (() -> Unit)?
) : IDataSyncCoordinator {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        timetableRepository: ITimetableRepository,
        courseRepository: ICourseRepository,
        announcementRepository: IAnnouncementRepository,
        taskRepository: ITaskRepository,
        timetableDao: TimetableDao,
        courseDao: CourseDao,
        announcementDao: AnnouncementDao,
        taskDao: TaskDao,
        courseMaterialDao: CourseMaterialDao,
        storage: SecureCredentialStorage,
        classReminderScheduler: ClassReminderScheduler,
        examReminderScheduler: ExamReminderScheduler,
        appPreferencesRepository: AppPreferencesRepository,
        dispatchers: DispatcherProvider
    ) : this(
        context = context,
        timetableRepository = timetableRepository,
        courseRepository = courseRepository,
        announcementRepository = announcementRepository,
        taskRepository = taskRepository,
        timetableDao = timetableDao,
        courseDao = courseDao,
        announcementDao = announcementDao,
        taskDao = taskDao,
        courseMaterialDao = courseMaterialDao,
        storage = storage,
        classReminderScheduler = classReminderScheduler,
        examReminderScheduler = examReminderScheduler,
        appPreferencesRepository = appPreferencesRepository,
        dispatchers = dispatchers,
        onRescheduleReminders = null,
        onCancelReminders = null
    )

    internal constructor(
        context: Context,
        timetableRepository: ITimetableRepository,
        courseRepository: ICourseRepository,
        announcementRepository: IAnnouncementRepository,
        taskRepository: ITaskRepository,
        timetableDao: TimetableDao,
        courseDao: CourseDao,
        announcementDao: AnnouncementDao,
        taskDao: TaskDao,
        courseMaterialDao: CourseMaterialDao,
        storage: SecureCredentialStorage,
        dispatchers: DispatcherProvider,
        onRescheduleReminders: suspend (List<tw.edu.irika.nttueclass.domain.model.TimetableSlot>) -> Unit = {},
        onCancelReminders: () -> Unit = {}
    ) : this(
        context = context,
        timetableRepository = timetableRepository,
        courseRepository = courseRepository,
        announcementRepository = announcementRepository,
        taskRepository = taskRepository,
        timetableDao = timetableDao,
        courseDao = courseDao,
        announcementDao = announcementDao,
        taskDao = taskDao,
        courseMaterialDao = courseMaterialDao,
        storage = storage,
        classReminderScheduler = null,
        examReminderScheduler = null,
        appPreferencesRepository = null,
        dispatchers = dispatchers,
        onRescheduleReminders = onRescheduleReminders,
        onCancelReminders = onCancelReminders
    )

    private val activeSyncJob = AtomicReference<Job?>(null)

    override fun cancelActiveSync() {
        activeSyncJob.getAndSet(null)?.cancel()
    }

    override suspend fun syncAllData(): Result<SyncSummary> = withContext(dispatchers.io) {
        val currentJob = coroutineContext.job
        activeSyncJob.getAndSet(currentJob)?.cancel()

        val succeeded = mutableListOf<String>()
        val failed = linkedMapOf<String, String>()
        var authError: Throwable? = null
        var timetableSuccess = false

        try {
            // 1 & 2. 並行同步課表與課程以充分利用多核心與降低網路往返等待時間
            val (timetableOutcome, courseOutcome) = coroutineScope {
                val timetableJob = async {
                    runModule(LABEL_TIMETABLE) { timetableRepository.syncTimetable() }
                }
                val courseJob = async {
                    runModule(LABEL_COURSES) { courseRepository.syncCourses() }
                }
                Pair(timetableJob.await(), courseJob.await())
            }

            when (timetableOutcome) {
                ModuleOutcome.Success -> {
                    timetableSuccess = true
                    succeeded.add(LABEL_TIMETABLE)
                }
                is ModuleOutcome.AuthFailure -> {
                    authError = timetableOutcome.error
                    failed[LABEL_TIMETABLE] = timetableOutcome.error.message ?: "登入已逾期"
                }
                is ModuleOutcome.Failure -> failed[LABEL_TIMETABLE] = timetableOutcome.reason
            }

            when (courseOutcome) {
                ModuleOutcome.Success -> succeeded.add(LABEL_COURSES)
                is ModuleOutcome.AuthFailure -> {
                    if (authError == null) authError = courseOutcome.error
                    failed[LABEL_COURSES] = courseOutcome.error.message ?: "登入已逾期"
                }
                is ModuleOutcome.Failure -> failed[LABEL_COURSES] = courseOutcome.reason
            }

            // 3. 課表與課程雙向互補
            runNonCritical { courseRepository.crossEnrichCoursesAndTimetable() }

            // 4. 並行同步公告與作業
            if (authError == null) {
                val (annOutcome, taskOutcome) = coroutineScope {
                    val annJob = async {
                        runModule(LABEL_ANNOUNCEMENTS) { announcementRepository.syncAnnouncements() }
                    }
                    val taskJob = async {
                        runModule(LABEL_TASKS) { taskRepository.syncTasks() }
                    }
                    Pair(annJob.await(), taskJob.await())
                }

                when (annOutcome) {
                    ModuleOutcome.Success -> succeeded.add(LABEL_ANNOUNCEMENTS)
                    is ModuleOutcome.AuthFailure -> {
                        authError = annOutcome.error
                        failed[LABEL_ANNOUNCEMENTS] = annOutcome.error.message ?: "登入已逾期"
                    }
                    is ModuleOutcome.Failure -> failed[LABEL_ANNOUNCEMENTS] = annOutcome.reason
                }

                when (taskOutcome) {
                    ModuleOutcome.Success -> succeeded.add(LABEL_TASKS)
                    is ModuleOutcome.AuthFailure -> {
                        if (authError == null) authError = taskOutcome.error
                        failed[LABEL_TASKS] = taskOutcome.error.message ?: "登入已逾期"
                    }
                    is ModuleOutcome.Failure -> failed[LABEL_TASKS] = taskOutcome.reason
                }
            } else {
                val msg = authError.message ?: "登入已逾期"
                failed[LABEL_ANNOUNCEMENTS] = msg
                failed[LABEL_TASKS] = msg
            }

            runNonCritical { courseRepository.updateCourseCounters() }

            // 5. 若課表同步成功，透過注入的 ClassReminderScheduler 重新排程課前提醒
            if (timetableSuccess) {
                runNonCritical {
                    val slots = timetableDao.getAllSlotsList().map { it.toDomain() }
                    if (onRescheduleReminders != null) {
                        onRescheduleReminders.invoke(slots)
                    } else {
                        classReminderScheduler?.rescheduleAll(slots)
                    }
                }
            }

            val summary = SyncSummary(
                succeeded = succeeded.toList(),
                failed = failed.toMap(),
                authError = authError,
                refreshedTimetable = timetableSuccess
            )

            // 6. 若整體遭遇 auth failure 且無任何成功，或全部失敗，明確回傳失敗
            if (authError != null && !summary.hasAnySuccess) {
                return@withContext Result.failure(authError)
            }
            if (!summary.hasAnySuccess) {
                return@withContext Result.failure(
                    IOException("無法從學校伺服器取得最新資料，請檢查網路連線")
                )
            }

            val now = System.currentTimeMillis()
            storage.saveLastSyncTimestamp(now)
            runNonCritical { appPreferencesRepository?.setLastSyncTimestamp(now) }

            Result.success(summary)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            activeSyncJob.compareAndSet(currentJob, null)
        }
    }

    private sealed interface ModuleOutcome {
        data object Success : ModuleOutcome
        data class AuthFailure(val error: SessionExpiredException) : ModuleOutcome
        data class Failure(val reason: String) : ModuleOutcome
    }

    private suspend fun runModule(name: String, block: suspend () -> Boolean): ModuleOutcome {
        return try {
            if (block()) ModuleOutcome.Success else ModuleOutcome.Failure("未取得${name}資料")
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: SessionExpiredException) {
            ModuleOutcome.AuthFailure(e)
        } catch (e: Exception) {
            ModuleOutcome.Failure(e.message ?: "${name}同步失敗")
        }
    }

    private inline fun runNonCritical(block: () -> Unit) {
        try {
            block()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
        }
    }

    override suspend fun clearAllData(clearManualData: Boolean) = withContext(dispatchers.io) {
        cancelActiveSync()
        timetableDao.deleteAll()
        courseDao.deleteAll()
        announcementDao.deleteAll()
        if (clearManualData) {
            runNonCritical { examReminderScheduler?.cancelAllExamRemindersFromDb() }
            taskDao.deleteAll()
        } else {
            taskDao.deleteSyncedOnly()
        }
        courseMaterialDao.deleteAll()
        runCatching {
            val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
            File(baseDir, "materials").deleteRecursively()
        }
        runNonCritical {
            if (onCancelReminders != null) {
                onCancelReminders.invoke()
            } else {
                classReminderScheduler?.cancelAllReminders()
            }
        }
        Unit
    }

    companion object {
        const val LABEL_TIMETABLE = "課表"
        const val LABEL_COURSES = "課程"
        const val LABEL_ANNOUNCEMENTS = "公告"
        const val LABEL_TASKS = "作業"
    }
}

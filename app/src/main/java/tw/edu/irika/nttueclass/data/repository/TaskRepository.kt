package tw.edu.irika.nttueclass.data.repository

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import tw.edu.irika.nttueclass.data.local.db.dao.CourseDao
import tw.edu.irika.nttueclass.data.local.db.dao.TaskDao
import tw.edu.irika.nttueclass.data.local.db.entity.TaskEntity
import tw.edu.irika.nttueclass.data.local.security.SecureCredentialStorage
import tw.edu.irika.nttueclass.data.remote.client.NttuHttpClient
import tw.edu.irika.nttueclass.data.remote.parser.ItemDetailHtmlParser
import tw.edu.irika.nttueclass.data.remote.parser.TaskHtmlParser
import tw.edu.irika.nttueclass.di.DispatcherProvider
import tw.edu.irika.nttueclass.domain.model.TaskItem
import tw.edu.irika.nttueclass.domain.model.TaskType
import tw.edu.irika.nttueclass.domain.model.encodeAttachments
import tw.edu.irika.nttueclass.domain.repository.ICourseRepository
import tw.edu.irika.nttueclass.domain.repository.ITaskRepository
import tw.edu.irika.nttueclass.notification.ExamReminderScheduler
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

@Singleton
class TaskRepository private constructor(
    private val taskDao: TaskDao,
    private val courseDao: CourseDao,
    private val sessionManager: SessionManager,
    private val storage: SecureCredentialStorage,
    private val courseRepositoryProvider: Provider<ICourseRepository>,
    private val examReminderScheduler: ExamReminderScheduler?,
    private val dispatchers: DispatcherProvider
) : ITaskRepository {

    @Inject
    constructor(
        taskDao: TaskDao,
        courseDao: CourseDao,
        sessionManager: SessionManager,
        storage: SecureCredentialStorage,
        courseRepositoryProvider: Provider<ICourseRepository>,
        dispatchers: DispatcherProvider,
        examReminderScheduler: ExamReminderScheduler
    ) : this(
        taskDao,
        courseDao,
        sessionManager,
        storage,
        courseRepositoryProvider,
        examReminderScheduler,
        dispatchers
    )

    internal constructor(
        taskDao: TaskDao,
        courseDao: CourseDao,
        sessionManager: SessionManager,
        storage: SecureCredentialStorage,
        courseRepositoryProvider: Provider<ICourseRepository>,
        dispatchers: DispatcherProvider
    ) : this(
        taskDao,
        courseDao,
        sessionManager,
        storage,
        courseRepositoryProvider,
        null,
        dispatchers
    )

    override fun getTasksStream(): Flow<List<TaskItem>> {
        return taskDao.getAllTasks()
            .map { list ->
                val domainList = list.map { it.toDomain() }
                if (!storage.isLoggedIn()) domainList.filter { it.isManual } else domainList
            }
            .flowOn(dispatchers.io)
    }

    override suspend fun syncTasks(): Boolean = withContext(dispatchers.io) {
        val courses = courseDao.getAllCoursesList()
        val validCourses = courses.filter { it.id.isNotBlank() && !it.id.startsWith("c_") && it.id.all { ch -> ch.isDigit() } }
        if (validCourses.isEmpty()) return@withContext false

        val existingById = taskDao.getAllTasksList().associateBy { it.id }
        val semaphore = Semaphore(3)

        val allTasks = coroutineScope {
            validCourses.flatMap { course ->
                listOf(
                    TaskType.ASSIGNMENT to "${NttuHttpClient.BASE_URL}/course/homeworkList/${course.id}",
                    TaskType.QUIZ to "${NttuHttpClient.BASE_URL}/course/examList/${course.id}",
                    TaskType.QUESTIONNAIRE to "${NttuHttpClient.BASE_URL}/course/questionnaireList/${course.id}"
                ).map { (type, url) ->
                    async {
                        semaphore.withPermit {
                            try {
                                val html = sessionManager.fetchHtmlWithAuth(url)
                                withContext(dispatchers.default) {
                                    TaskHtmlParser.parse(
                                        html,
                                        defaultCourseId = course.id,
                                        defaultCourseName = course.name,
                                        defaultType = type
                                    )
                                }
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (e: SessionExpiredException) {
                                // Propagate auth errors so caller can prompt re-login
                                throw e
                            } catch (_: Exception) {
                                emptyList()
                            }
                        }
                    }
                }
            }.awaitAll().flatten()
        }

        if (allTasks.isNotEmpty()) {
            val manualIds = existingById.values
                .filter { it.isManual }
                .map { it.id }
                .toSet()
            val merged = mergePreservingDetails(allTasks.filterNot { it.id in manualIds }, existingById)
            taskDao.deleteSyncedOnly()
            if (merged.isNotEmpty()) {
                taskDao.insertAll(merged)
            }
            return@withContext true
        }
        false
    }

    override suspend fun syncCourseTasks(courseId: String, courseName: String): Result<List<TaskItem>> =
        withContext(dispatchers.io) {
            if (courseId.isBlank() || courseId.startsWith("c_") || !courseId.all { it.isDigit() }) {
                return@withContext Result.success(emptyList())
            }

            try {
                val existingById = taskDao.getAllTasksList().associateBy { it.id }
                val resolvedCourseName = courseName.ifBlank {
                    courseDao.getCourseById(courseId)?.name.orEmpty()
                }

                val urls = listOf(
                    TaskType.ASSIGNMENT to "${NttuHttpClient.BASE_URL}/course/homeworkList/$courseId",
                    TaskType.QUIZ to "${NttuHttpClient.BASE_URL}/course/examList/$courseId",
                    TaskType.QUESTIONNAIRE to "${NttuHttpClient.BASE_URL}/course/questionnaireList/$courseId"
                )

                val courseAllTasks = coroutineScope {
                    urls.map { (type, url) ->
                        async {
                            try {
                                val html = sessionManager.fetchHtmlWithAuth(url)
                                withContext(dispatchers.default) {
                                    TaskHtmlParser.parse(
                                        html,
                                        defaultCourseId = courseId,
                                        defaultCourseName = resolvedCourseName,
                                        defaultType = type
                                    )
                                }
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (e: SessionExpiredException) {
                                throw e
                            } catch (_: Exception) {
                                emptyList()
                            }
                        }
                    }.awaitAll().flatten()
                }

                if (courseAllTasks.isNotEmpty()) {
                    taskDao.insertAll(mergePreservingDetails(courseAllTasks, existingById))
                    courseRepositoryProvider.get().updateCourseCounters()
                }
                Result.success(courseAllTasks)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    override suspend fun fetchTaskDetail(id: String): Result<TaskItem> = withContext(dispatchers.io) {
        try {
            val entity = taskDao.getById(id)
                ?: return@withContext Result.failure(NoSuchElementException("找不到任務：$id"))
            if (entity.url.isBlank()) {
                return@withContext Result.success(entity.toDomain())
            }
            val html = sessionManager.fetchHtmlWithAuth(entity.url)
            if (html.isBlank()) {
                return@withContext Result.failure(IOException("無法取得任務詳情內容"))
            }
            val detail = withContext(dispatchers.default) {
                ItemDetailHtmlParser.parse(html, entity.url)
            }
            val attachmentsJson = encodeAttachments(detail.attachments)
            taskDao.updateDetail(id, detail.content, attachmentsJson)
            Result.success(entity.copy(content = detail.content, attachmentsJson = attachmentsJson).toDomain())
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun setTaskIgnored(id: String, ignored: Boolean) = withContext(dispatchers.io) {
        taskDao.setIgnored(id, ignored)
        runCatching {
            val updated = taskDao.getById(id)?.toDomain()
            if (updated != null && updated.isManual && updated.type == TaskType.EXAM) {
                if (ignored) {
                    examReminderScheduler?.cancelExamReminders(id)
                } else {
                    examReminderScheduler?.scheduleExamReminders(updated)
                }
            }
        }
        runCatching { courseRepositoryProvider.get().updateCourseCounters() }
        Unit
    }

    override suspend fun upsertManualExam(exam: TaskItem) = withContext(dispatchers.io) {
        val resolvedId = exam.id.ifBlank { "manual_exam_${UUID.randomUUID()}" }
        val normalizedDue = TaskItem.normalizeDueDate(exam.dueDateTime.trim())
        val calcTarget = if (exam.startTime.isNotBlank() && normalizedDue.isNotBlank() && !normalizedDue.contains(":")) {
            "$normalizedDue ${exam.startTime.trim()}"
        } else {
            normalizedDue
        }
        val (hours, status) = TaskItem.calculateRemainingHoursAndStatus(calcTarget, isSubmitted = false)
        val savedExam = exam.copy(
            id = resolvedId,
            type = TaskType.EXAM,
            isManual = true,
            isSubmitted = false,
            dueDateTime = normalizedDue,
            startTime = exam.startTime.trim(),
            endTime = exam.endTime.trim(),
            location = exam.location.trim(),
            remainingHours = hours,
            status = status,
            reminderOffsetsMinutes = exam.reminderOffsetsMinutes.filter { it > 0 }.distinct().sortedDescending()
        )
        taskDao.upsertTask(TaskEntity.fromDomain(savedExam))
        runCatching { examReminderScheduler?.scheduleExamReminders(savedExam) }
        runCatching { courseRepositoryProvider.get().updateCourseCounters() }
        Unit
    }

    override suspend fun deleteManualExam(id: String) = withContext(dispatchers.io) {
        runCatching { examReminderScheduler?.cancelExamReminders(id) }
        taskDao.deleteById(id)
        runCatching { courseRepositoryProvider.get().updateCourseCounters() }
        Unit
    }

    private fun mergePreservingDetails(
        incoming: List<TaskItem>,
        existingById: Map<String, TaskEntity>
    ): List<TaskEntity> {
        return incoming.map { task ->
            val entity = TaskEntity.fromDomain(task)
            val existing = existingById[task.id]
            if (existing != null) {
                entity.copy(
                    content = entity.content.ifBlank { existing.content },
                    attachmentsJson = if (entity.attachmentsJson == "[]" && existing.attachmentsJson != "[]") {
                        existing.attachmentsJson
                    } else {
                        entity.attachmentsJson
                    },
                    url = entity.url.ifBlank { existing.url },
                    isIgnored = existing.isIgnored
                )
            } else {
                entity
            }
        }
    }
}

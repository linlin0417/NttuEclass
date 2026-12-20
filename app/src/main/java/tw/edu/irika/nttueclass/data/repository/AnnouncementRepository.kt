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
import tw.edu.irika.nttueclass.data.local.db.dao.AnnouncementDao
import tw.edu.irika.nttueclass.data.local.db.dao.CourseDao
import tw.edu.irika.nttueclass.data.local.db.entity.AnnouncementEntity
import tw.edu.irika.nttueclass.data.local.security.SecureCredentialStorage
import tw.edu.irika.nttueclass.data.remote.client.NttuHttpClient
import tw.edu.irika.nttueclass.data.remote.parser.AnnouncementHtmlParser
import tw.edu.irika.nttueclass.data.remote.parser.ItemDetailHtmlParser
import tw.edu.irika.nttueclass.di.DispatcherProvider
import tw.edu.irika.nttueclass.domain.model.Announcement
import tw.edu.irika.nttueclass.domain.model.encodeAttachments
import tw.edu.irika.nttueclass.domain.repository.IAnnouncementRepository
import tw.edu.irika.nttueclass.domain.repository.ICourseRepository
import java.io.IOException
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

@Singleton
class AnnouncementRepository @Inject constructor(
    private val announcementDao: AnnouncementDao,
    private val courseDao: CourseDao,
    private val sessionManager: SessionManager,
    private val storage: SecureCredentialStorage,
    private val courseRepositoryProvider: Provider<ICourseRepository>,
    private val dispatchers: DispatcherProvider
) : IAnnouncementRepository {

    override fun getAnnouncementsStream(): Flow<List<Announcement>> {
        return announcementDao.getAllAnnouncements()
            .map { list ->
                if (!storage.isLoggedIn()) emptyList() else list.map { it.toDomain() }
            }
            .flowOn(dispatchers.io)
    }

    override suspend fun syncAnnouncements(): Boolean = withContext(dispatchers.io) {
        var anySuccess = false
        val existingById = announcementDao.getAllAnnouncementsList().associateBy { it.id }

        val courses = courseDao.getAllCoursesList()
        val validCourses = courses.filter { it.id.isNotBlank() && !it.id.startsWith("c_") && it.id.all { ch -> ch.isDigit() } }

        if (validCourses.isNotEmpty()) {
            val semaphore = Semaphore(3)
            val perCourseResults = coroutineScope {
                validCourses.map { course ->
                    async {
                        semaphore.withPermit {
                            try {
                                val url = "${NttuHttpClient.BASE_URL}/course/bulletin/${course.id}"
                                val html = sessionManager.fetchHtmlWithAuth(url)
                                val announcements = withContext(dispatchers.default) {
                                    AnnouncementHtmlParser.parse(
                                        html,
                                        defaultCourseId = course.id,
                                        defaultCourseName = course.name
                                    )
                                }
                                if (announcements.isNotEmpty()) {
                                    val mergedEntities = mergePreservingLocalState(announcements, existingById)
                                    announcementDao.deleteByCourseId(course.id)
                                    announcementDao.insertAll(mergedEntities)
                                }
                                announcements
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (e: SessionExpiredException) {
                                // Propagate auth failures instead of swallowing!
                                throw e
                            } catch (_: Exception) {
                                emptyList()
                            }
                        }
                    }
                }.awaitAll()
            }
            if (perCourseResults.any { it.isNotEmpty() }) {
                anySuccess = true
            }
        }

        // 第二階段：全站公告總覽作為補充
        val globalUrls = listOf(
            "${NttuHttpClient.BASE_URL}/dashboard/latestBulletin",
            "${NttuHttpClient.BASE_URL}/bulletin",
            "${NttuHttpClient.BASE_URL}/app/bulletin/"
        )
        for (url in globalUrls) {
            try {
                val html = sessionManager.fetchHtmlWithAuth(url)
                if (html.isBlank()) continue
                val globalAnnouncements = withContext(dispatchers.default) {
                    AnnouncementHtmlParser.parse(html)
                }
                if (globalAnnouncements.isNotEmpty()) {
                    val mergedEntities = mergePreservingLocalState(globalAnnouncements, existingById)
                    announcementDao.insertAll(mergedEntities)
                    anySuccess = true
                    break
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: SessionExpiredException) {
                throw e
            } catch (_: Exception) {
            }
        }

        anySuccess
    }

    override suspend fun syncCourseAnnouncements(courseId: String, courseName: String): Result<List<Announcement>> =
        withContext(dispatchers.io) {
            if (courseId.isBlank() || courseId.startsWith("c_") || !courseId.all { it.isDigit() }) {
                return@withContext Result.success(emptyList())
            }

            try {
                val resolvedCourseName = courseName.ifBlank {
                    courseDao.getCourseById(courseId)?.name.orEmpty()
                }
                val existingById = announcementDao.getAllAnnouncementsList().associateBy { it.id }

                val url = "${NttuHttpClient.BASE_URL}/course/bulletin/$courseId"
                val html = sessionManager.fetchHtmlWithAuth(url)
                val announcements = withContext(dispatchers.default) {
                    AnnouncementHtmlParser.parse(
                        html,
                        defaultCourseId = courseId,
                        defaultCourseName = resolvedCourseName
                    )
                }

                if (announcements.isNotEmpty()) {
                    val mergedEntities = mergePreservingLocalState(announcements, existingById)
                    announcementDao.deleteByCourseId(courseId)
                    announcementDao.insertAll(mergedEntities)
                    courseRepositoryProvider.get().updateCourseCounters()
                }
                Result.success(announcements)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    override suspend fun markAsRead(id: String) = withContext(dispatchers.io) {
        announcementDao.markAsRead(id)
        courseRepositoryProvider.get().updateCourseCounters()
    }

    override suspend fun fetchAnnouncementDetail(id: String): Result<Announcement> = withContext(dispatchers.io) {
        try {
            val entity = announcementDao.getById(id)
                ?: return@withContext Result.failure(NoSuchElementException("找不到公告：$id"))
            if (entity.url.isBlank()) {
                return@withContext Result.success(entity.toDomain())
            }
            val html = sessionManager.fetchHtmlWithAuth(entity.url)
            if (html.isBlank()) {
                return@withContext Result.failure(IOException("無法取得公告詳情內容"))
            }
            val detail = withContext(dispatchers.default) {
                ItemDetailHtmlParser.parse(html, entity.url)
            }
            val attachmentsJson = encodeAttachments(detail.attachments)
            announcementDao.updateDetail(id, detail.content, attachmentsJson)
            val updated = entity.copy(
                content = detail.content,
                attachmentsJson = attachmentsJson,
                hasAttachment = entity.hasAttachment || detail.attachments.isNotEmpty()
            ).toDomain()
            Result.success(updated)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun mergePreservingLocalState(
        incoming: List<Announcement>,
        existingById: Map<String, AnnouncementEntity>
    ): List<AnnouncementEntity> {
        return incoming.map { ann ->
            val existing = existingById[ann.id]
            val entity = AnnouncementEntity.fromDomain(ann)
            if (existing != null) {
                val preservedIsRead = existing.isRead
                entity.copy(
                    isRead = preservedIsRead,
                    isUnread = if (preservedIsRead) false else ann.isUnread,
                    content = entity.content.ifBlank { existing.content },
                    attachmentsJson = if (entity.attachmentsJson == "[]" && existing.attachmentsJson != "[]") {
                        existing.attachmentsJson
                    } else {
                        entity.attachmentsJson
                    },
                    url = entity.url.ifBlank { existing.url }
                )
            } else {
                entity
            }
        }
    }
}

package tw.edu.irika.nttueclass.data.repository

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import tw.edu.irika.nttueclass.data.local.db.dao.CourseMaterialDao
import tw.edu.irika.nttueclass.data.local.db.entity.CourseMaterialEntity
import tw.edu.irika.nttueclass.data.local.security.SecureCredentialStorage
import tw.edu.irika.nttueclass.data.remote.client.CourseMaterialDownloader
import tw.edu.irika.nttueclass.data.remote.client.MaterialDownloadResult
import tw.edu.irika.nttueclass.data.remote.client.NttuHttpClient
import tw.edu.irika.nttueclass.data.remote.parser.CourseMaterialParser
import tw.edu.irika.nttueclass.di.DispatcherProvider
import tw.edu.irika.nttueclass.domain.model.CourseMaterial
import tw.edu.irika.nttueclass.domain.model.MaterialDownloadStatus
import tw.edu.irika.nttueclass.domain.model.checkMaterialFilePresent
import tw.edu.irika.nttueclass.domain.repository.ICourseMaterialRepository
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

class ExternalMaterialLinkException(val url: String) : IOException("此教材為外部連結：$url")

@Singleton
class CourseMaterialRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val courseMaterialDao: CourseMaterialDao,
    private val sessionManager: SessionManager,
    private val storage: SecureCredentialStorage,
    private val dispatchers: DispatcherProvider
) : ICourseMaterialRepository {

    override fun getMaterialsStream(courseId: String): Flow<List<CourseMaterial>> {
        return courseMaterialDao.getMaterialsByCourseId(courseId)
            .map { list ->
                if (!storage.isLoggedIn()) {
                    emptyList()
                } else {
                    list.map { entity ->
                        val domain = entity.toDomain()
                        val present = checkMaterialFilePresent(entity.localFilePath)
                        if (domain.downloadStatus == MaterialDownloadStatus.DOWNLOADED && !present) {
                            domain.copy(
                                downloadStatus = MaterialDownloadStatus.NOT_DOWNLOADED,
                                localFilePath = null,
                                isFilePresentOnDisk = false
                            )
                        } else {
                            domain.copy(isFilePresentOnDisk = present)
                        }
                    }
                }
            }
            .flowOn(dispatchers.io)
    }

    override suspend fun syncCourseMaterials(courseId: String): Result<List<CourseMaterial>> =
        withContext(dispatchers.io) {
            try {
                // FormosaSoft /course/material/{id} (removed nonexistent TronClass /api/courses/... endpoints)
                val url = "${NttuHttpClient.BASE_URL}/course/material/$courseId"
                val raw = sessionManager.fetchHtmlWithAuth(url)
                val parsedMaterials = if (raw.isNotBlank()) {
                    withContext(dispatchers.default) {
                        CourseMaterialParser.parse(courseId, raw)
                    }
                } else {
                    emptyList()
                }

                val existingMap = courseMaterialDao.getMaterialsByCourseIdList(courseId).associateBy { it.id }

                val merged = parsedMaterials.map { parsed ->
                    val local = existingMap[parsed.id]
                    if (local != null &&
                        local.downloadStatus == MaterialDownloadStatus.DOWNLOADED.ordinal &&
                        checkMaterialFilePresent(local.localFilePath)
                    ) {
                        parsed.copy(
                            localFilePath = local.localFilePath,
                            downloadStatus = MaterialDownloadStatus.DOWNLOADED,
                            isFilePresentOnDisk = true
                        )
                    } else {
                        parsed
                    }
                }

                if (merged.isNotEmpty()) {
                    courseMaterialDao.insertAll(merged.map { CourseMaterialEntity.fromDomain(it) })
                }

                Result.success(merged)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    override suspend fun downloadMaterial(
        material: CourseMaterial,
        onProgress: (Float) -> Unit
    ): Result<File> = withContext(dispatchers.io) {
        try {
            courseMaterialDao.updateDownloadStatus(
                material.id,
                MaterialDownloadStatus.DOWNLOADING.ordinal,
                null
            )

            when (
                val downloadResult = CourseMaterialDownloader.download(
                    context = context,
                    material = material,
                    sessionManager = sessionManager,
                    dispatchers = dispatchers,
                    onProgress = onProgress
                )
            ) {
                is MaterialDownloadResult.Success -> {
                    courseMaterialDao.updateDownloadStatus(
                        material.id,
                        MaterialDownloadStatus.DOWNLOADED.ordinal,
                        downloadResult.file.absolutePath
                    )
                    Result.success(downloadResult.file)
                }
                is MaterialDownloadResult.ExternalLink -> {
                    courseMaterialDao.updateDownloadStatus(
                        material.id,
                        MaterialDownloadStatus.NOT_DOWNLOADED.ordinal,
                        null
                    )
                    Result.failure(ExternalMaterialLinkException(downloadResult.url))
                }
                is MaterialDownloadResult.Error -> {
                    courseMaterialDao.updateDownloadStatus(
                        material.id,
                        MaterialDownloadStatus.FAILED.ordinal,
                        null
                    )
                    val ex = if (downloadResult.isAuthError) {
                        SessionExpiredException(downloadResult.message)
                    } else {
                        IOException(downloadResult.message)
                    }
                    Result.failure(ex)
                }
            }
        } catch (ce: CancellationException) {
            courseMaterialDao.updateDownloadStatus(
                material.id,
                MaterialDownloadStatus.NOT_DOWNLOADED.ordinal,
                null
            )
            throw ce
        } catch (e: Exception) {
            courseMaterialDao.updateDownloadStatus(
                material.id,
                MaterialDownloadStatus.FAILED.ordinal,
                null
            )
            Result.failure(e)
        }
    }

    override suspend fun deleteDownloadedMaterial(material: CourseMaterial) = withContext(dispatchers.io) {
        CourseMaterialDownloader.deleteLocalFile(material.localFilePath)
        courseMaterialDao.updateDownloadStatus(
            material.id,
            MaterialDownloadStatus.NOT_DOWNLOADED.ordinal,
            null
        )
    }

    override suspend fun addCustomMaterial(material: CourseMaterial) = withContext(dispatchers.io) {
        courseMaterialDao.insert(CourseMaterialEntity.fromDomain(material))
    }

    override suspend fun deleteMaterial(materialId: String) = withContext(dispatchers.io) {
        val existing = courseMaterialDao.getMaterialById(materialId)
        if (existing != null) {
            CourseMaterialDownloader.deleteLocalFile(existing.localFilePath)
            courseMaterialDao.deleteById(materialId)
        }
    }
}

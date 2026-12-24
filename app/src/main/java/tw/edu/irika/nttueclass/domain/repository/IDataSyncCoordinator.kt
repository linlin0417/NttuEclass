package tw.edu.irika.nttueclass.domain.repository

data class SyncSummary(
    val succeeded: List<String> = emptyList(),
    val failed: Map<String, String> = emptyMap(),
    val authError: Throwable? = null,
    val refreshedTimetable: Boolean = false
) {
    val hasAnySuccess: Boolean get() = succeeded.isNotEmpty()
    val isPartialFailure: Boolean get() = succeeded.isNotEmpty() && failed.isNotEmpty()
}

interface IDataSyncCoordinator {
    suspend fun syncAllData(): Result<SyncSummary>
    suspend fun clearAllData(clearManualData: Boolean = false)
    fun cancelActiveSync()
}

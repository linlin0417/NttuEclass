package tw.edu.irika.nttueclass.presentation.dashboard

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import tw.edu.irika.nttueclass.domain.auth.SessionState
import tw.edu.irika.nttueclass.domain.model.TaskStatus

@Immutable
data class DashboardClassCard(
    val dayOfWeek: Int,
    val periodNumber: Int,
    val periodLabel: String,
    val timeRange: String,
    val courseId: String,
    val courseName: String,
    val classroom: String,
    val instructor: String
)

@Immutable
data class DashboardTaskSummary(
    val id: String,
    val courseName: String,
    val title: String,
    val dueDateTime: String,
    val remainingHours: Long,
    val status: TaskStatus,
    val statusLabel: String
)

@Immutable
data class DashboardExamSummary(
    val id: String,
    val courseName: String,
    val title: String,
    val dueDateTime: String,
    val timeRange: String,
    val location: String,
    val daysRemaining: Long,
    val countdownLabel: String
)

@Immutable
data class DashboardNoticeSummary(
    val id: String,
    val courseName: String,
    val title: String,
    val date: String
)

@Immutable
sealed interface DashboardUiState {
    data object Loading : DashboardUiState

    @Immutable
    data class Success(
        val studentId: String? = null,
        val isLoggedIn: Boolean = false,
        val sessionState: SessionState = SessionState.LoggedOut,
        val greeting: String = "同學，你好！",
        val dateSubtitle: String = "",
        val nextClass: DashboardClassCard? = null,
        val todayClasses: ImmutableList<DashboardClassCard> = persistentListOf(),
        val isScheduleEmpty: Boolean = true,
        val urgentTask: DashboardTaskSummary? = null,
        val upcomingExams: ImmutableList<DashboardExamSummary> = persistentListOf(),
        val hasTasks: Boolean = false,
        val latestNotices: ImmutableList<DashboardNoticeSummary> = persistentListOf(),
        val isSyncing: Boolean = false
    ) : DashboardUiState

    @Immutable
    data class Error(val message: String, val canRetry: Boolean = true) : DashboardUiState
}

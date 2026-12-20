package tw.edu.irika.nttueclass.presentation.timetable

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import tw.edu.irika.nttueclass.domain.model.TimetableSlot

@Immutable
sealed interface SlotDialogState {
    data object Hidden : SlotDialogState
    data object Add : SlotDialogState

    @Immutable
    data class Edit(val slot: TimetableSlot) : SlotDialogState
}

@Immutable
sealed interface TimetableUiState {
    data object Loading : TimetableUiState

    @Immutable
    data class Success(
        val slots: ImmutableList<TimetableSlot> = persistentListOf(),
        val daySlots: ImmutableList<TimetableSlot> = persistentListOf(),
        val daySlotsByPeriod: ImmutableMap<Int, TimetableSlot> = persistentMapOf(),
        val weekSlotsByDay: ImmutableMap<Int, ImmutableMap<Int, TimetableSlot>> = persistentMapOf(),
        val visibleDays: ImmutableList<Int> = WEEKDAYS,
        val hasWeekendSlots: Boolean = false,
        val showWeekend: Boolean = false,
        val selectedDay: Int = 1,
        val isWeekView: Boolean = false,
        val currentDayOfWeek: Int = 1,
        val activePeriodNumber: Int? = null,
        val nextPeriodNumber: Int? = null,
        val selectedSlotForDetail: TimetableSlot? = null,
        val selectedSlotBuildingName: String = "",
        val slotDialogState: SlotDialogState = SlotDialogState.Hidden,
        val isSyncing: Boolean = false
    ) : TimetableUiState

    @Immutable
    data class Error(val message: String, val canRetry: Boolean = true) : TimetableUiState

    companion object {
        val WEEKDAYS: ImmutableList<Int> = persistentListOf(1, 2, 3, 4, 5)
        val ALL_DAYS: ImmutableList<Int> = persistentListOf(1, 2, 3, 4, 5, 6, 7)
    }
}

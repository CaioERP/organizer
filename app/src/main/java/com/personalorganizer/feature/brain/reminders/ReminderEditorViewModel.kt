package com.personalorganizer.feature.brain.reminders

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.core.reminders.ReminderScheduling
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.repo.BrainReminderRepository
import com.personalorganizer.domain.reminders.Repeat
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime

data class ReminderEditorUiState(
    val isEditing: Boolean = false,
    val title: String = "",
    val note: String = "",
    val date: LocalDate,
    val time: LocalTime? = null,
    val repeat: Repeat = Repeat.ONCE,
    val saving: Boolean = false,
) {
    val canSave: Boolean get() = !saving && title.isNotBlank()
}

class ReminderEditorViewModel(
    private val reminderId: Long?,
    initialEpochDay: Long?,
    private val repo: BrainReminderRepository,
    private val scheduler: ReminderScheduling,
    logicalDay: LogicalDay,
) : ViewModel() {
    private val initialDate = initialEpochDay?.let(LocalDate::ofEpochDay) ?: logicalDay.today()
    private val _state = MutableStateFlow(
        ReminderEditorUiState(
            isEditing = reminderId != null,
            date = initialDate,
        ),
    )
    val state: StateFlow<ReminderEditorUiState> = _state.asStateFlow()

    init {
        if (reminderId != null) {
            viewModelScope.launch {
                val existing = repo.getReminder(reminderId) ?: return@launch
                _state.update {
                    it.copy(
                        title = existing.title,
                        note = existing.note.orEmpty(),
                        date = LocalDate.ofEpochDay(existing.anchorEpochDay),
                        time = existing.minuteOfDay?.let { m -> LocalTime.of(m / 60, m % 60) },
                        repeat = existing.repeat,
                    )
                }
            }
        }
    }

    fun setTitle(value: String) = _state.update { it.copy(title = value) }
    fun setNote(value: String) = _state.update { it.copy(note = value) }
    fun setDate(value: LocalDate) = _state.update { it.copy(date = value) }
    fun setTime(value: LocalTime?) = _state.update { it.copy(time = value) }
    fun setRepeat(value: Repeat) = _state.update { it.copy(repeat = value) }

    fun save(onSaved: () -> Unit) {
        val snapshot = _state.value
        if (!snapshot.canSave) return
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            withContext(NonCancellable) {
                repo.saveReminder(
                    id = reminderId,
                    title = snapshot.title,
                    note = snapshot.note,
                    repeat = snapshot.repeat,
                    anchor = snapshot.date,
                    time = snapshot.time,
                )
                scheduler.rescheduleAll()
            }
            _state.update { it.copy(saving = false) }
            onSaved()
        }
    }

    fun delete(onDeleted: () -> Unit) {
        val id = reminderId ?: return
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            withContext(NonCancellable) {
                scheduler.cancelBrainReminder(id)
                repo.deleteReminder(id)
                scheduler.rescheduleAll()
            }
            _state.update { it.copy(saving = false) }
            onDeleted()
        }
    }
}

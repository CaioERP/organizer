package com.personalorganizer.feature.brain.reminders

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.R
import com.personalorganizer.core.reminders.ReminderScheduling
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.repo.BrainReminderRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.YearMonth

data class ImportantDateEditorUiState(
    val currentId: Long? = null,
    val title: String = "",
    val dayText: String = "",
    val monthText: String = "",
    val yearText: String = "",
    val note: String = "",
    val alerts: Set<Int> = setOf(0, 3),
    val saving: Boolean = false,
    val errorRes: Int? = null,
    val shouldClose: Boolean = false,
) {
    val month: Int?
        get() = monthText.toIntOrNull()?.takeIf { it in 1..12 }

    val day: Int?
        get() = dayText.toIntOrNull()?.takeIf { d ->
            month != null && d in 1..YearMonth.of(2024, month!!).lengthOfMonth()
        }

    val year: Int?
        get() = yearText.trim().takeIf { it.isNotEmpty() }?.toIntOrNull()

    val yearValid: Boolean
        get() = yearText.trim().isEmpty() || (year != null && year in 1900..2100)

    val canSave: Boolean
        get() = !saving && title.isNotBlank() && month != null && day != null && yearValid
}

/**
 * Estado e gravação da tela de data importante; sobrevive à recriação da tela (rotação). O que foi digitado e o id já
 * gravado vão também para [savedStateHandle], para resistir ao encerramento do processo.
 */
class ImportantDateEditorViewModel(
    initialId: Long?,
    private val repo: BrainReminderRepository,
    private val scheduler: ReminderScheduling,
    logicalDay: LogicalDay,
    private val appScope: CoroutineScope,
    private val savedStateHandle: SavedStateHandle = SavedStateHandle(),
) : ViewModel() {
    /** "Salvando" fica de fora: a gravação que o ligou não existe mais depois que o processo morre. */
    @Serializable
    private data class PersistedDraft(
        val currentId: Long?,
        val title: String,
        val dayText: String,
        val monthText: String,
        val yearText: String,
        val note: String,
        val alerts: Set<Int>,
    )

    private val draftKey = "important_date_draft_${initialId ?: "new"}"
    private val today = logicalDay.today()
    private val restored = restoreDraft()
    private val _state = MutableStateFlow(
        restored?.toUiState() ?: ImportantDateEditorUiState(
            currentId = initialId,
            dayText = today.dayOfMonth.toString(),
            monthText = today.monthValue.toString(),
        ),
    )
    val state: StateFlow<ImportantDateEditorUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            if (initialId != null && restored == null) {
                val existing = repo.getDate(initialId) ?: return@launch
                _state.update {
                    it.copy(
                        title = existing.title,
                        dayText = existing.day.toString(),
                        monthText = existing.month.toString(),
                        yearText = existing.year?.toString().orEmpty(),
                        note = existing.note.orEmpty(),
                        alerts = BrainReminderRepository.parseAlertDays(existing.alertDaysBeforeJson),
                    )
                }
            }
            // Só depois da leitura: antes dela, o rascunho seria um formulário vazio por cima da data.
            _state.map { it.toDraft() }.distinctUntilChanged().collect {
                savedStateHandle[draftKey] = Json.encodeToString(it)
            }
        }
    }

    private fun restoreDraft(): PersistedDraft? {
        val raw = savedStateHandle.get<String>(draftKey) ?: return null
        return runCatching { Json.decodeFromString<PersistedDraft>(raw) }.getOrNull()
    }

    private fun PersistedDraft.toUiState() =
        ImportantDateEditorUiState(currentId, title, dayText, monthText, yearText, note, alerts)

    private fun ImportantDateEditorUiState.toDraft() =
        PersistedDraft(currentId, title, dayText, monthText, yearText, note, alerts)

    fun setTitle(value: String) = _state.update { it.copy(title = value) }

    fun setDayText(value: String) = _state.update { it.copy(dayText = value.filter(Char::isDigit).take(2)) }

    fun setMonthText(value: String) = _state.update { it.copy(monthText = value.filter(Char::isDigit).take(2)) }

    fun setYearText(value: String) = _state.update { it.copy(yearText = value.filter(Char::isDigit).take(4)) }

    fun setNote(value: String) = _state.update { it.copy(note = value) }

    fun toggleAlert(daysBefore: Int) = _state.update {
        val next = if (daysBefore in it.alerts) it.alerts - daysBefore else it.alerts + daysBefore
        it.copy(alerts = next)
    }

    fun consumeClose() = _state.update { it.copy(shouldClose = false) }

    fun save() {
        var snapshot: ImportantDateEditorUiState? = null
        var validMonth = 0
        var validDay = 0
        _state.update { current ->
            val m = current.month
            val d = current.day
            if (!current.canSave || m == null || d == null) {
                current
            } else {
                snapshot = current
                validMonth = m
                validDay = d
                current.copy(saving = true, errorRes = null)
            }
        }
        val toSave = snapshot ?: return
        appScope.launch {
            val persistedId = try {
                repo.saveDate(
                    id = toSave.currentId,
                    title = toSave.title,
                    month = validMonth,
                    day = validDay,
                    year = toSave.year,
                    note = toSave.note,
                    alertDaysBefore = toSave.alerts,
                )
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                Log.e(TAG, "Falha ao salvar a data importante", t)
                _state.update { it.copy(saving = false, errorRes = R.string.date_save_failed) }
                return@launch
            }
            _state.update { it.copy(currentId = persistedId) }
            try {
                scheduler.rescheduleAll()
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                Log.e(TAG, "Falha ao atualizar os avisos após salvar a data importante", t)
                _state.update { it.copy(saving = false, errorRes = R.string.date_reschedule_failed) }
                return@launch
            }
            _state.update { it.copy(saving = false, shouldClose = true) }
        }
    }

    fun delete() {
        var targetId: Long? = null
        _state.update { current ->
            val id = current.currentId
            if (current.saving || id == null) {
                current
            } else {
                targetId = id
                current.copy(saving = true, errorRes = null)
            }
        }
        val idToDelete = targetId ?: return
        appScope.launch {
            try {
                repo.deleteDate(idToDelete)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                Log.e(TAG, "Falha ao apagar a data importante", t)
                _state.update { it.copy(saving = false, errorRes = R.string.date_delete_failed) }
                return@launch
            }
            // A linha já saiu do banco: se só o reagendamento falhar, o App.kt reagenda na
            // próxima abertura, e manter a tela aberta deixaria o usuário recriar ou tentar apagar de novo.
            try {
                scheduler.rescheduleAll()
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                Log.e(TAG, "Falha ao atualizar os avisos após apagar a data importante", t)
            }
            _state.update { it.copy(saving = false, shouldClose = true) }
        }
    }

    private companion object {
        const val TAG = "ImportantDateEditor"
    }
}

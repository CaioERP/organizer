package com.personalorganizer.feature.checkin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.data.repo.CheckInRepository
import com.personalorganizer.data.repo.OutsideCheckInWindow
import com.personalorganizer.domain.model.Answer
import com.personalorganizer.domain.model.AnswerType
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.Category
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

data class CheckInUiState(
    val day: LocalDate,
    val questions: List<Category> = emptyList(),
    val index: Int = 0,
    val answers: Map<Long, Answer> = emptyMap(),
    val finished: Boolean = false,
)

class CheckInViewModel(
    private val day: LocalDate,
    private val repo: CheckInRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(CheckInUiState(day = day))
    val state: StateFlow<CheckInUiState> = _state.asStateFlow()

    private var initialized = false
    private var dayCompleted = false

    init {
        viewModelScope.launch {
            repo.observeDay(day).collect { dayState ->
                dayCompleted = dayState.completed
                _state.update { current ->
                    val nextIndex = if (!initialized && dayState.categories.isNotEmpty()) {
                        initialized = true
                        val firstUnanswered = dayState.categories.indexOfFirst { cat ->
                            val a = dayState.answers[cat.id]
                            a == null || (!a.skipped && a.value == null)
                        }
                        if (firstUnanswered >= 0) firstUnanswered else 0
                    } else {
                        current.index.coerceIn(0, (dayState.categories.size - 1).coerceAtLeast(0))
                    }
                    current.copy(
                        questions = dayState.categories,
                        index = nextIndex,
                        answers = dayState.answers,
                    )
                }
            }
        }
    }

    fun answer(value: AnswerValue) {
        val current = _state.value
        val category = current.questions.getOrNull(current.index) ?: return
        val shouldAutoAdvance = category.type == AnswerType.SCALE && current.index < current.questions.lastIndex
        viewModelScope.launch {
            repo.answer(day, category.id, value)
            if (shouldAutoAdvance) {
                _state.update { s ->
                    s.copy(index = (s.index + 1).coerceAtMost((s.questions.size - 1).coerceAtLeast(0)))
                }
            }
        }
    }

    fun skip() {
        val current = _state.value
        val category = current.questions.getOrNull(current.index) ?: return
        val canAdvance = current.index < current.questions.lastIndex
        viewModelScope.launch {
            repo.skip(day, category.id)
            if (canAdvance) {
                _state.update { s ->
                    s.copy(index = (s.index + 1).coerceAtMost((s.questions.size - 1).coerceAtLeast(0)))
                }
            }
        }
    }

    fun next() {
        _state.update { s ->
            val maxIdx = (s.questions.size - 1).coerceAtLeast(0)
            s.copy(index = (s.index + 1).coerceAtMost(maxIdx))
        }
    }

    fun back() {
        _state.update { s ->
            s.copy(index = (s.index - 1).coerceAtLeast(0))
        }
    }

    fun complete() {
        viewModelScope.launch {
            try {
                repo.complete(day)
                _state.update { it.copy(finished = true) }
            } catch (e: OutsideCheckInWindow) {
                if (dayCompleted) {
                    _state.update { it.copy(finished = true) }
                } else {
                    throw e
                }
            }
        }
    }
}

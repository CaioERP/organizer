package com.personalorganizer.feature.checkin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.data.repo.CheckInRepository
import com.personalorganizer.data.repo.DayState
import com.personalorganizer.data.repo.OutsideCheckInWindow
import com.personalorganizer.data.repo.StreakRepository
import com.personalorganizer.domain.model.Answer
import com.personalorganizer.domain.model.AnswerType
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.Category
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.domain.model.isAnswered
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

/** Resumo mostrado na tela final do check-in. */
data class CheckInDoneSummary(val answered: Int, val total: Int, val streakDays: Int)

data class CheckInUiState(
    val day: LocalDate,
    val questions: List<Category> = emptyList(),
    val index: Int = 0,
    val answers: Map<Long, Answer> = emptyMap(),
    val finished: Boolean = false,
    /** Últimos valores de dias anteriores, por categoria de número. */
    val recentNumbers: Map<Long, List<Double>> = emptyMap(),
    val doneSummary: CheckInDoneSummary? = null,
)

class CheckInViewModel(
    private val day: LocalDate,
    private val repo: CheckInRepository,
    private val streaks: StreakRepository? = null,
) : ViewModel() {
    private val _state = MutableStateFlow(CheckInUiState(day = day))
    val state: StateFlow<CheckInUiState> = _state.asStateFlow()

    private var initialized = false
    private var dayCompleted = false
    private var recentLoaded = false
    private var lastDayState: DayState? = null

    // As gravações da pergunta rodam na ordem em que foram pedidas: digitar, apagar e digitar de novo
    // rapidamente tem de terminar no último estado, não no da gravação que acabou por último.
    private val writes = Mutex()

    init {
        viewModelScope.launch {
            repo.observeDay(day).collect { dayState ->
                dayCompleted = dayState.completed
                lastDayState = dayState
                if (!recentLoaded && dayState.categories.isNotEmpty()) {
                    recentLoaded = true
                    val recent = dayState.categories
                        .filter { it.config is CategoryConfig.Number }
                        .associate { it.id to repo.recentNumbers(it.id, before = day) }
                        .filterValues { it.isNotEmpty() }
                    _state.update { it.copy(recentNumbers = recent) }
                }
                _state.update { current ->
                    val nextIndex = if (!initialized && dayState.categories.isNotEmpty()) {
                        initialized = true
                        val firstUnanswered = dayState.categories.indexOfFirst { cat ->
                            !dayState.answers[cat.id].isAnswered()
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

    /** `categoryId` é o da pergunta que emitiu o evento, que pode não ser mais a visível. */
    fun answer(categoryId: Long, value: AnswerValue) {
        val category = _state.value.questions.firstOrNull { it.id == categoryId } ?: return
        viewModelScope.launch {
            writes.withLock { repo.answer(day, categoryId, value) }
            if (category.type == AnswerType.SCALE) {
                // Conferido só agora: se a pergunta já não é a atual (outro toque avançou, ou a resposta
                // veio da página que estava saindo), não avança de novo.
                _state.update { s ->
                    if (s.questions.getOrNull(s.index)?.id != categoryId) {
                        s
                    } else {
                        s.copy(index = (s.index + 1).coerceAtMost(s.questions.lastIndex))
                    }
                }
            }
        }
    }

    /** O texto do número deixou de ser válido: apaga a resposta da pergunta que emitiu o evento. */
    fun clearAnswer(categoryId: Long) {
        viewModelScope.launch {
            writes.withLock { repo.clearAnswer(day, categoryId) }
        }
    }

    fun skip() {
        val current = _state.value
        val category = current.questions.getOrNull(current.index) ?: return
        val canAdvance = current.index < current.questions.lastIndex
        viewModelScope.launch {
            writes.withLock { repo.skip(day, category.id) }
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
                finish()
            } catch (e: OutsideCheckInWindow) {
                if (dayCompleted) {
                    finish()
                } else {
                    throw e
                }
            }
        }
    }

    private suspend fun finish() {
        val dayState = lastDayState
        val summary = CheckInDoneSummary(
            answered = dayState?.answeredCount ?: 0,
            total = dayState?.categories?.size ?: 0,
            streakDays = streaks?.summary()?.checkIn?.current ?: 0,
        )
        _state.update { it.copy(finished = true, doneSummary = summary) }
    }
}

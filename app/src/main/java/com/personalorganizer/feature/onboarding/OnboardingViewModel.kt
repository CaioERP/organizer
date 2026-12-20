package com.personalorganizer.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.core.reminders.ReminderScheduling
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.catalog.Catalog
import com.personalorganizer.data.repo.CategoryRepository
import com.personalorganizer.data.settings.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalTime

data class OnboardingState(
    val step: Int = 0,
    val selected: Set<String> = Catalog.defaultSelection,
    val reminderTime: LocalTime = LocalTime.of(21, 30),
    val reminderDays: Set<DayOfWeek> = DayOfWeek.entries.toSet(),
)

class OnboardingViewModel(
    private val categories: CategoryRepository,
    private val settings: SettingsRepository,
    private val logicalDay: LogicalDay,
    private val scheduler: ReminderScheduling,
) : ViewModel() {
    private val _state = MutableStateFlow(OnboardingState())
    val state: StateFlow<OnboardingState> = _state.asStateFlow()

    fun toggle(key: String) {
        _state.update { current ->
            val nextSelected = if (key in current.selected) {
                current.selected - key
            } else {
                current.selected + key
            }
            current.copy(selected = nextSelected)
        }
    }

    fun next() {
        _state.update { it.copy(step = (it.step + 1).coerceAtMost(2)) }
    }

    fun back() {
        _state.update { it.copy(step = (it.step - 1).coerceAtLeast(0)) }
    }

    fun setReminder(time: LocalTime, days: Set<DayOfWeek>) {
        _state.update { it.copy(reminderTime = time, reminderDays = days) }
    }

    fun finish(onDone: () -> Unit) {
        val current = _state.value
        viewModelScope.launch {
            // completeOnboarding swaps the nav graph, which clears this ViewModel: the setup and
            // the alarm scheduling must finish anyway.
            withContext(NonCancellable) {
                categories.activateFromCatalog(current.selected)
                settings.setReminder(current.reminderTime, current.reminderDays)
                settings.completeOnboarding(logicalDay.today())
                scheduler.rescheduleAll()
            }
            onDone()
        }
    }
}

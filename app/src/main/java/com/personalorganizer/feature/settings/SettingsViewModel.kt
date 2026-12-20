package com.personalorganizer.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.core.reminders.ReminderPlanner
import com.personalorganizer.core.reminders.ReminderScheduling
import com.personalorganizer.data.repo.CategoryRepository
import com.personalorganizer.data.settings.Settings
import com.personalorganizer.data.settings.SettingsRepository
import com.personalorganizer.data.settings.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalTime

data class SettingsUiState(
    val settings: Settings = Settings(),
    val activeCategoryCount: Int = 0,
    val rescueSuppressed: Boolean = false,
    val exactAlarmAllowed: Boolean = true,
    val notificationsAllowed: Boolean = true,
)

class SettingsViewModel(
    private val settingsRepo: SettingsRepository,
    private val categories: CategoryRepository,
    private val scheduler: ReminderScheduling,
    private val notificationsAllowed: () -> Boolean,
) : ViewModel() {
    private val permissionTick = MutableStateFlow(0)

    val state: StateFlow<SettingsUiState> = combine(
        settingsRepo.settings,
        categories.observeAll(),
        permissionTick,
    ) { currentSettings, allCategories, _ ->
        val suppressed = currentSettings.rescueEnabled &&
            currentSettings.reminderDays.isNotEmpty() &&
            ReminderPlanner.isRescueSuppressed(
                currentSettings.reminderTime,
                currentSettings.rescueTime,
            )
        SettingsUiState(
            settings = currentSettings,
            activeCategoryCount = allCategories.count { !it.isArchived },
            rescueSuppressed = suppressed,
            exactAlarmAllowed = scheduler.canScheduleExact(),
            notificationsAllowed = notificationsAllowed(),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = SettingsUiState(
            exactAlarmAllowed = scheduler.canScheduleExact(),
            notificationsAllowed = notificationsAllowed(),
        ),
    )

    fun refreshPermissions() {
        permissionTick.update { it + 1 }
    }

    fun setReminder(time: LocalTime, days: Set<DayOfWeek>) {
        viewModelScope.launch {
            settingsRepo.setReminder(time, days)
            scheduler.rescheduleAll()
        }
    }

    fun setRescue(enabled: Boolean, time: LocalTime) {
        viewModelScope.launch {
            settingsRepo.setRescue(enabled, time)
            scheduler.rescheduleAll()
        }
    }

    fun setTheme(mode: ThemeMode) {
        viewModelScope.launch {
            settingsRepo.setTheme(mode)
            scheduler.rescheduleAll()
        }
    }
}

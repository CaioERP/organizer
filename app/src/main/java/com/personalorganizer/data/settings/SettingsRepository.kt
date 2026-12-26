package com.personalorganizer.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Como avisar que o descanso acabou. */
enum class WorkoutAlert { SOUND, VIBRATION, BOTH }

data class Settings(
    val onboardingDone: Boolean = false,
    val firstDay: LocalDate? = null,
    val reminderTime: LocalTime = LocalTime.of(21, 30),
    val reminderDays: Set<DayOfWeek> = DayOfWeek.entries.toSet(),
    val rescueEnabled: Boolean = true,
    val rescueTime: LocalTime = LocalTime.of(22, 30),
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val lastUpdateCheckAt: Long? = null,
    val userName: String? = null,
    val workoutAlert: WorkoutAlert = WorkoutAlert.BOTH,
    val barGrams: Int = DEFAULT_BAR_GRAMS,
    val workoutKeepScreenOn: Boolean = false,
    val workoutNotificationAsked: Boolean = false,
    val workoutNotificationBannerDismissed: Boolean = false,
)

const val USER_NAME_MAX_CHARS = 40
const val DEFAULT_BAR_GRAMS = 20_000
const val MAX_BAR_GRAMS = 50_000

class SettingsRepository(private val dataStore: DataStore<Preferences>) {
    private object Keys {
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val FIRST_DAY_EPOCH = longPreferencesKey("first_day_epoch")
        val REMINDER_MINUTES = intPreferencesKey("reminder_minutes")
        val REMINDER_DAYS = stringSetPreferencesKey("reminder_days")
        val RESCUE_ENABLED = booleanPreferencesKey("rescue_enabled")
        val RESCUE_MINUTES = intPreferencesKey("rescue_minutes")
        val THEME = stringPreferencesKey("theme")
        val LAST_UPDATE_CHECK_AT = longPreferencesKey("last_update_check_at")
        val USER_NAME = stringPreferencesKey("user_name")
        val WORKOUT_ALERT = stringPreferencesKey("workout_alert")
        val BAR_GRAMS = intPreferencesKey("bar_grams")
        val WORKOUT_KEEP_SCREEN_ON = booleanPreferencesKey("workout_keep_screen_on")
        val WORKOUT_NOTIFICATION_ASKED = booleanPreferencesKey("workout_notification_asked")
        val WORKOUT_NOTIFICATION_BANNER_DISMISSED = booleanPreferencesKey("workout_notification_banner_dismissed")
    }

    val settings: Flow<Settings> = dataStore.data.map { prefs ->
        val onboardingDone = prefs[Keys.ONBOARDING_DONE] ?: false
        val firstDay = prefs[Keys.FIRST_DAY_EPOCH]?.let { LocalDate.ofEpochDay(it) }
        val reminderMinutes = prefs[Keys.REMINDER_MINUTES] ?: (21 * 60 + 30)
        val reminderDays = prefs[Keys.REMINDER_DAYS]
            ?.mapNotNull { runCatching { DayOfWeek.of(it.toInt()) }.getOrNull() }
            ?.toSet()
            ?: DayOfWeek.entries.toSet()
        val rescueEnabled = prefs[Keys.RESCUE_ENABLED] ?: true
        val rescueMinutes = prefs[Keys.RESCUE_MINUTES] ?: (22 * 60 + 30)
        val theme = prefs[Keys.THEME]
            ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
            ?: ThemeMode.SYSTEM
        val lastUpdateCheckAt = prefs[Keys.LAST_UPDATE_CHECK_AT]
        val userName = prefs[Keys.USER_NAME]?.trim()?.takeIf { it.isNotEmpty() }
        val workoutAlert = prefs[Keys.WORKOUT_ALERT]
            ?.let { runCatching { WorkoutAlert.valueOf(it) }.getOrNull() }
            ?: WorkoutAlert.BOTH
        val barGrams = prefs[Keys.BAR_GRAMS] ?: DEFAULT_BAR_GRAMS
        val workoutKeepScreenOn = prefs[Keys.WORKOUT_KEEP_SCREEN_ON] ?: false
        val workoutNotificationAsked = prefs[Keys.WORKOUT_NOTIFICATION_ASKED] ?: false
        val workoutNotificationBannerDismissed = prefs[Keys.WORKOUT_NOTIFICATION_BANNER_DISMISSED] ?: false

        Settings(
            onboardingDone = onboardingDone,
            firstDay = firstDay,
            reminderTime = LocalTime.of(reminderMinutes / 60, reminderMinutes % 60),
            reminderDays = reminderDays,
            rescueEnabled = rescueEnabled,
            rescueTime = LocalTime.of(rescueMinutes / 60, rescueMinutes % 60),
            theme = theme,
            lastUpdateCheckAt = lastUpdateCheckAt,
            userName = userName,
            workoutAlert = workoutAlert,
            barGrams = barGrams,
            workoutKeepScreenOn = workoutKeepScreenOn,
            workoutNotificationAsked = workoutNotificationAsked,
            workoutNotificationBannerDismissed = workoutNotificationBannerDismissed,
        )
    }

    suspend fun completeOnboarding(firstDay: LocalDate) {
        dataStore.edit { prefs ->
            prefs[Keys.ONBOARDING_DONE] = true
            if (prefs[Keys.FIRST_DAY_EPOCH] == null) {
                prefs[Keys.FIRST_DAY_EPOCH] = firstDay.toEpochDay()
            }
        }
    }

    suspend fun setReminder(time: LocalTime, days: Set<DayOfWeek>) {
        dataStore.edit { prefs ->
            prefs[Keys.REMINDER_MINUTES] = time.hour * 60 + time.minute
            prefs[Keys.REMINDER_DAYS] = days.map { it.value.toString() }.toSet()
        }
    }

    suspend fun setRescue(enabled: Boolean, time: LocalTime) {
        dataStore.edit { prefs ->
            prefs[Keys.RESCUE_ENABLED] = enabled
            prefs[Keys.RESCUE_MINUTES] = time.hour * 60 + time.minute
        }
    }

    suspend fun setTheme(mode: ThemeMode) {
        dataStore.edit { prefs ->
            prefs[Keys.THEME] = mode.name
        }
    }

    suspend fun setWorkoutAlert(alert: WorkoutAlert) {
        dataStore.edit { prefs ->
            prefs[Keys.WORKOUT_ALERT] = alert.name
        }
    }

    suspend fun setBarGrams(grams: Int) {
        dataStore.edit { prefs ->
            prefs[Keys.BAR_GRAMS] = grams.coerceIn(0, MAX_BAR_GRAMS)
        }
    }

    suspend fun setWorkoutKeepScreenOn(on: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.WORKOUT_KEEP_SCREEN_ON] = on
        }
    }

    suspend fun markWorkoutNotificationAsked() {
        dataStore.edit { prefs ->
            prefs[Keys.WORKOUT_NOTIFICATION_ASKED] = true
        }
    }

    suspend fun dismissWorkoutNotificationBanner() {
        dataStore.edit { prefs ->
            prefs[Keys.WORKOUT_NOTIFICATION_BANNER_DISMISSED] = true
        }
    }

    suspend fun setLastUpdateCheckAt(epochMillis: Long) {
        dataStore.edit { prefs ->
            prefs[Keys.LAST_UPDATE_CHECK_AT] = epochMillis
        }
    }

    /** Recomeça a contagem dos dias: o primeiro dia passa a ser [today]. Não mexe no resto dos ajustes. */
    suspend fun restartDays(today: LocalDate) {
        dataStore.edit { prefs ->
            prefs[Keys.FIRST_DAY_EPOCH] = today.toEpochDay()
        }
    }

    /** Volta à configuração inicial: remove todas as chaves, menos a data da última checagem de atualização. */
    suspend fun clearAllExceptUpdateCheck() {
        dataStore.edit { prefs ->
            val lastUpdateCheck = prefs[Keys.LAST_UPDATE_CHECK_AT]
            prefs.clear()
            if (lastUpdateCheck != null) {
                prefs[Keys.LAST_UPDATE_CHECK_AT] = lastUpdateCheck
            }
        }
    }

    suspend fun setUserName(name: String) {
        val cleaned = name.trim().take(USER_NAME_MAX_CHARS).trim()
        dataStore.edit { prefs ->
            if (cleaned.isEmpty()) {
                prefs.remove(Keys.USER_NAME)
            } else {
                prefs[Keys.USER_NAME] = cleaned
            }
        }
    }
}

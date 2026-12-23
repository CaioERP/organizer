package com.personalorganizer.feature.settings

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import com.personalorganizer.data.settings.USER_NAME_MAX_CHARS
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalorganizer.AppContainer
import com.personalorganizer.BuildConfig
import com.personalorganizer.R
import com.personalorganizer.core.reminders.NotificationHelper
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.feature.update.UpdateSettingsSection
import com.personalorganizer.ui.theme.OrganizerTextStyles
import java.time.DayOfWeek
import java.time.LocalTime
import java.util.Locale

private val weekDaysSundayFirst: List<Pair<DayOfWeek, String>> = listOf(
    DayOfWeek.SUNDAY to "D",
    DayOfWeek.MONDAY to "S",
    DayOfWeek.TUESDAY to "T",
    DayOfWeek.WEDNESDAY to "Q",
    DayOfWeek.THURSDAY to "Q",
    DayOfWeek.FRIDAY to "S",
    DayOfWeek.SATURDAY to "S",
)

@Composable
fun SettingsScreen(
    container: AppContainer,
    onBack: (() -> Unit)?,
    onOpenCategories: () -> Unit,
    updatesSection: (@Composable () -> Unit)? = null,
) {
    val context = LocalContext.current
    // The ViewModel outlives the Activity (rotation): give it only the application context.
    val appContext = context.applicationContext
    val vm: SettingsViewModel = viewModel(
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return SettingsViewModel(
                    settingsRepo = container.settings,
                    categories = container.categories,
                    scheduler = container.reminders,
                    notificationsAllowed = { NotificationHelper.hasNotificationPermission(appContext) },
                ) as T
            }
        },
    )
    val state by vm.state.collectAsState()

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        vm.refreshPermissions()
    }

    SettingsContent(
        state = state,
        versionName = BuildConfig.VERSION_NAME,
        onBack = onBack,
        onSetUserName = vm::setUserName,
        onOpenCategories = onOpenCategories,
        onSetReminder = vm::setReminder,
        onSetRescue = vm::setRescue,
        onSetTheme = vm::setTheme,
        onOpenNotificationSettings = {
            val intent = Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(AndroidSettings.EXTRA_APP_PACKAGE, context.packageName)
            }
            try {
                context.startActivity(intent)
            } catch (_: Exception) {
                // System settings unavailable
            }
        },
        onOpenExactAlarmSettings = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val intent = Intent(AndroidSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                    data = Uri.parse("package:${context.packageName}")
                }
                try {
                    context.startActivity(intent)
                } catch (_: Exception) {
                    // System settings unavailable
                }
            }
        },
        updatesSection = updatesSection ?: { UpdateSettingsSection(container = container) },
    )
}

@Composable
fun SettingsContent(
    state: SettingsUiState,
    versionName: String,
    onBack: (() -> Unit)?,
    onOpenCategories: () -> Unit,
    onSetReminder: (LocalTime, Set<DayOfWeek>) -> Unit,
    onSetRescue: (Boolean, LocalTime) -> Unit,
    onSetTheme: (ThemeMode) -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenExactAlarmSettings: () -> Unit,
    updatesSection: (@Composable () -> Unit)? = null,
    onSetUserName: (String) -> Unit = {},
) {
    var editingDailyTime by remember { mutableStateOf(false) }
    var editingRescueTime by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (onBack != null) {
                Text(
                    text = "←",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .clickable(onClick = onBack)
                        .padding(4.dp),
                )
            }
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        val savedName = state.settings.userName
        var name by remember { mutableStateOf(savedName.orEmpty()) }
        var nameTouched by remember { mutableStateOf(false) }
        LaunchedEffect(savedName) {
            if (!nameTouched && name != savedName.orEmpty()) name = savedName.orEmpty()
        }
        OutlinedTextField(
            value = name,
            onValueChange = { raw ->
                nameTouched = true
                val limited = raw.take(USER_NAME_MAX_CHARS)
                name = limited
                onSetUserName(limited)
            },
            label = { Text(stringResource(R.string.settings_name_label)) },
            supportingText = { Text(stringResource(R.string.settings_name_hint)) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(modifier = Modifier.height(18.dp))

        // Reminders
        SectionLabel(stringResource(R.string.settings_section_reminders))
        Spacer(modifier = Modifier.height(8.dp))

        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                if (!state.notificationsAllowed) {
                    Text(
                        text = stringResource(R.string.settings_notif_permission_missing),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = onOpenNotificationSettings,
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Text(stringResource(R.string.settings_notif_permission_action))
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    Spacer(modifier = Modifier.height(12.dp))
                }

                // Daily reminder
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { editingDailyTime = true }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_daily_reminder),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        if (state.settings.reminderDays.isEmpty()) {
                            Text(
                                text = stringResource(R.string.settings_daily_reminder_off),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Text(
                        text = formatTime(state.settings.reminderTime),
                        style = MaterialTheme.typography.titleMedium.merge(OrganizerTextStyles.numeric),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    weekDaysSundayFirst.forEach { (dayOfWeek, label) ->
                        val selected = dayOfWeek in state.settings.reminderDays
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                )
                                .border(
                                    width = 1.5.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                    shape = CircleShape,
                                )
                                .clickable {
                                    val updated = if (selected) {
                                        state.settings.reminderDays - dayOfWeek
                                    } else {
                                        state.settings.reminderDays + dayOfWeek
                                    }
                                    onSetReminder(state.settings.reminderTime, updated)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onBackground
                                },
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                Spacer(modifier = Modifier.height(12.dp))

                // Rescue reminder
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_rescue_reminder),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = stringResource(R.string.settings_rescue_reminder_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = state.settings.rescueEnabled,
                        onCheckedChange = { enabled ->
                            onSetRescue(enabled, state.settings.rescueTime)
                        },
                    )
                }

                if (state.settings.rescueEnabled) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { editingRescueTime = true }
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.settings_rescue_time),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = formatTime(state.settings.rescueTime),
                            style = MaterialTheme.typography.titleMedium.merge(OrganizerTextStyles.numeric),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (state.rescueSuppressed) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.settings_rescue_suppressed),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (!state.exactAlarmAllowed) {
                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.settings_exact_alarm_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = onOpenExactAlarmSettings) {
                        Text(stringResource(R.string.settings_exact_alarm_action))
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // Categories
        SectionLabel(stringResource(R.string.settings_section_categories))
        Spacer(modifier = Modifier.height(8.dp))
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenCategories),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_manage_categories),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = if (state.activeCategoryCount == 1) {
                            stringResource(R.string.settings_active_categories_count_one)
                        } else {
                            stringResource(R.string.settings_active_categories_count, state.activeCategoryCount)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = "→",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // Appearance
        SectionLabel(stringResource(R.string.settings_section_appearance))
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ThemeOption(
                label = stringResource(R.string.settings_theme_system),
                selected = state.settings.theme == ThemeMode.SYSTEM,
                onClick = { onSetTheme(ThemeMode.SYSTEM) },
                modifier = Modifier.weight(1f),
            )
            ThemeOption(
                label = stringResource(R.string.settings_theme_light),
                selected = state.settings.theme == ThemeMode.LIGHT,
                onClick = { onSetTheme(ThemeMode.LIGHT) },
                modifier = Modifier.weight(1f),
            )
            ThemeOption(
                label = stringResource(R.string.settings_theme_dark),
                selected = state.settings.theme == ThemeMode.DARK,
                onClick = { onSetTheme(ThemeMode.DARK) },
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        // Updates
        SectionLabel(stringResource(R.string.settings_section_updates))
        Spacer(modifier = Modifier.height(8.dp))
        if (updatesSection != null) {
            updatesSection()
        } else {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.settings_updates_coming_soon),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // About
        SectionLabel(stringResource(R.string.settings_section_about))
        Spacer(modifier = Modifier.height(8.dp))
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.settings_version_value, versionName),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.settings_about_offline),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }

    if (editingDailyTime) {
        TimePickerDialog(
            title = stringResource(R.string.settings_daily_reminder),
            initial = state.settings.reminderTime,
            onDismiss = { editingDailyTime = false },
            onConfirm = { newTime ->
                editingDailyTime = false
                onSetReminder(newTime, state.settings.reminderDays)
            },
        )
    }

    if (editingRescueTime) {
        TimePickerDialog(
            title = stringResource(R.string.settings_rescue_time),
            initial = state.settings.rescueTime,
            onDismiss = { editingRescueTime = false },
            onConfirm = { newTime ->
                editingRescueTime = false
                onSetRescue(state.settings.rescueEnabled, newTime)
            },
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun ThemeOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        border = BorderStroke(
            width = 1.5.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        ),
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier.padding(vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onBackground
                },
            )
        }
    }
}

@Composable
fun TimePickerDialog(
    title: String,
    initial: LocalTime,
    onDismiss: () -> Unit,
    onConfirm: (LocalTime) -> Unit,
) {
    var hour by remember { mutableStateOf(initial.hour) }
    var minute by remember { mutableStateOf(initial.minute) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TimeStepperColumn(
                    value = hour,
                    prevValue = (hour + 23) % 24,
                    nextValue = (hour + 1) % 24,
                    onPrev = { hour = (hour + 23) % 24 },
                    onNext = { hour = (hour + 1) % 24 },
                )
                Text(
                    text = ":",
                    style = MaterialTheme.typography.displayLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
                TimeStepperColumn(
                    value = minute,
                    prevValue = (minute + 55) % 60,
                    nextValue = (minute + 5) % 60,
                    onPrev = { minute = (minute + 55) % 60 },
                    onNext = { minute = (minute + 5) % 60 },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(LocalTime.of(hour, minute)) }) {
                Text(stringResource(R.string.categories_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        },
    )
}

@Composable
private fun TimeStepperColumn(
    value: Int,
    prevValue: Int,
    nextValue: Int,
    onPrev: () -> Unit,
    onNext: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = String.format(Locale.ROOT, "%02d", prevValue),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
            modifier = Modifier
                .clickable(onClick = onPrev)
                .padding(horizontal = 12.dp, vertical = 2.dp),
        )
        Text(
            text = String.format(Locale.ROOT, "%02d", value),
            style = MaterialTheme.typography.displayLarge,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = String.format(Locale.ROOT, "%02d", nextValue),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
            modifier = Modifier
                .clickable(onClick = onNext)
                .padding(horizontal = 12.dp, vertical = 2.dp),
        )
    }
}

private fun formatTime(time: LocalTime): String =
    String.format(Locale.ROOT, "%02d:%02d", time.hour, time.minute)

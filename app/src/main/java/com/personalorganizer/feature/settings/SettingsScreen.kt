package com.personalorganizer.feature.settings

import androidx.compose.runtime.saveable.rememberSaveable
import com.personalorganizer.ui.common.OrganizerOutlinedButton
import com.personalorganizer.ui.common.ScreenTitle
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.personalorganizer.feature.update.ResetDataSection
import com.personalorganizer.feature.update.UpdateTokenSection
import com.personalorganizer.ui.common.ListItemRow
import com.personalorganizer.ui.common.SectionTitle
import com.personalorganizer.ui.common.SegmentedControl
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.organizerColors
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import com.personalorganizer.data.settings.WorkoutAlert
import com.personalorganizer.feature.update.UpdateSettingsSection
import com.personalorganizer.ui.theme.OrganizerTextStyles
import java.time.DayOfWeek
import java.time.LocalTime
import java.util.Locale
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.common.OrganizerIconButton

private val weekDaysSundayFirst: List<Triple<DayOfWeek, String, Int>> = listOf(
    Triple(DayOfWeek.SUNDAY, "D", R.string.settings_weekday_sun),
    Triple(DayOfWeek.MONDAY, "S", R.string.settings_weekday_mon),
    Triple(DayOfWeek.TUESDAY, "T", R.string.settings_weekday_tue),
    Triple(DayOfWeek.WEDNESDAY, "Q", R.string.settings_weekday_wed),
    Triple(DayOfWeek.THURSDAY, "Q", R.string.settings_weekday_thu),
    Triple(DayOfWeek.FRIDAY, "S", R.string.settings_weekday_fri),
    Triple(DayOfWeek.SATURDAY, "S", R.string.settings_weekday_sat),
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
        onSetWorkoutAlert = vm::setWorkoutAlert,
        onSetWorkoutKeepScreenOn = vm::setWorkoutKeepScreenOn,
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
        privacySection = { PrivacySection(container = container) },
        backupSection = { BackupSection(container = container) },
        updatesSection = updatesSection ?: { UpdateSettingsSection(container = container) },
        advancedSection = {
            Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
                UpdateTokenSection(container = container)
                ResetDataSection(container = container)
            }
        },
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
    onSetWorkoutAlert: (WorkoutAlert) -> Unit,
    onSetWorkoutKeepScreenOn: (Boolean) -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenExactAlarmSettings: () -> Unit,
    updatesSection: (@Composable () -> Unit)? = null,
    advancedSection: (@Composable () -> Unit)? = null,
    privacySection: (@Composable () -> Unit)? = null,
    backupSection: (@Composable () -> Unit)? = null,
    onSetUserName: (String) -> Unit = {},
) {
    var editingDailyTime by rememberSaveable { mutableStateOf(false) }
    var editingRescueTime by rememberSaveable { mutableStateOf(false) }
    var advancedExpanded by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.organizerColors

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Space.screen, vertical = Space.l),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            if (onBack != null) {
                OrganizerIconButton(
                    icon = OrganizerIcons.Back,
                    contentDescription = stringResource(R.string.action_back),
                    onClick = onBack,
                )
            }
            ScreenTitle(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.headlineMedium,
            )
        }

        Spacer(modifier = Modifier.height(Space.l))

        val savedName = state.settings.userName
        var name by rememberSaveable { mutableStateOf(savedName.orEmpty()) }
        var nameTouched by rememberSaveable { mutableStateOf(false) }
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
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(modifier = Modifier.height(Space.xl))

        // Reminders
        SectionTitle(stringResource(R.string.settings_section_reminders))

        if (!state.notificationsAllowed) {
            Text(
                text = stringResource(R.string.settings_notif_permission_missing),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(modifier = Modifier.height(Space.s))
            OrganizerOutlinedButton(
                onClick = onOpenNotificationSettings,
            ) {
                Text(stringResource(R.string.settings_notif_permission_action))
            }
            Spacer(modifier = Modifier.height(Space.m))
        }

        // Daily reminder: the whole row opens the time picker.
        ListItemRow(
            icon = OrganizerIcons.Reminder,
            title = stringResource(R.string.settings_daily_reminder),
            supporting = if (state.settings.reminderDays.isEmpty()) {
                stringResource(R.string.settings_daily_reminder_off)
            } else {
                null
            },
            onClick = { editingDailyTime = true },
            trailing = { TimeChip(state.settings.reminderTime) },
        )

        Spacer(modifier = Modifier.height(Space.s))

        WeekdayToggles(
            selectedDays = state.settings.reminderDays,
            onToggle = { dayOfWeek, selected ->
                val updated = if (selected) {
                    state.settings.reminderDays - dayOfWeek
                } else {
                    state.settings.reminderDays + dayOfWeek
                }
                onSetReminder(state.settings.reminderTime, updated)
            },
        )

        Spacer(modifier = Modifier.height(Space.s))
        HorizontalDivider(color = colors.line)

        // Second notice (formerly "rescue reminder")
        ListItemRow(
            icon = OrganizerIcons.Reminder,
            title = stringResource(R.string.settings_rescue_reminder),
            supporting = stringResource(
                R.string.settings_rescue_reminder_desc,
                formatTime(state.settings.rescueTime),
            ),
            trailing = {
                Switch(
                    checked = state.settings.rescueEnabled,
                    onCheckedChange = { enabled ->
                        onSetRescue(enabled, state.settings.rescueTime)
                    },
                )
            },
        )

        if (state.settings.rescueEnabled) {
            ListItemRow(
                icon = OrganizerIcons.Clock,
                title = stringResource(R.string.settings_rescue_time),
                onClick = { editingRescueTime = true },
                trailing = { TimeChip(state.settings.rescueTime) },
            )
            if (state.rescueSuppressed) {
                Text(
                    text = stringResource(R.string.settings_rescue_suppressed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.soft,
                    modifier = Modifier.padding(bottom = Space.s),
                )
            }
        }

        if (!state.exactAlarmAllowed) {
            HorizontalDivider(color = colors.line)
            Spacer(modifier = Modifier.height(Space.m))
            Text(
                text = stringResource(R.string.settings_exact_alarm_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.soft,
            )
            TextButton(onClick = onOpenExactAlarmSettings) {
                Text(stringResource(R.string.settings_exact_alarm_action))
            }
        }

        Spacer(modifier = Modifier.height(Space.xl))

        // Workout
        SectionTitle(stringResource(R.string.settings_section_workout))
        ListItemRow(
            icon = OrganizerIcons.Stopwatch,
            title = stringResource(R.string.settings_workout_alert),
        )
        val alertLabels = mapOf(
            WorkoutAlert.SOUND to stringResource(R.string.settings_workout_alert_sound),
            WorkoutAlert.VIBRATION to stringResource(R.string.settings_workout_alert_vibration),
            WorkoutAlert.BOTH to stringResource(R.string.settings_workout_alert_both),
        )
        SegmentedControl(
            options = WorkoutAlert.entries,
            selected = state.settings.workoutAlert,
            label = { alertLabels.getValue(it) },
            onSelect = onSetWorkoutAlert,
        )
        Spacer(modifier = Modifier.height(Space.s))
        ListItemRow(
            icon = OrganizerIcons.Dumbbell,
            title = stringResource(R.string.settings_workout_keep_screen_on),
            supporting = stringResource(R.string.settings_workout_keep_screen_on_desc),
            modifier = Modifier.toggleable(
                value = state.settings.workoutKeepScreenOn,
                role = Role.Switch,
                onValueChange = onSetWorkoutKeepScreenOn,
            ),
            trailing = { Switch(checked = state.settings.workoutKeepScreenOn, onCheckedChange = null) },
        )

        Spacer(modifier = Modifier.height(Space.xl))

        // Categories
        SectionTitle(stringResource(R.string.settings_section_categories))
        ListItemRow(
            icon = OrganizerIcons.List,
            title = stringResource(R.string.settings_manage_categories),
            supporting = if (state.activeCategoryCount == 1) {
                stringResource(R.string.settings_active_categories_count_one)
            } else {
                stringResource(R.string.settings_active_categories_count, state.activeCategoryCount)
            },
            onClick = onOpenCategories,
            trailing = {
                Icon(
                    imageVector = OrganizerIcons.Next,
                    contentDescription = null,
                    tint = colors.soft,
                    modifier = Modifier.size(24.dp),
                )
            },
        )

        Spacer(modifier = Modifier.height(Space.xl))

        // Appearance
        SectionTitle(stringResource(R.string.settings_section_appearance))
        val themeLabels = mapOf(
            ThemeMode.SYSTEM to stringResource(R.string.settings_theme_system),
            ThemeMode.LIGHT to stringResource(R.string.settings_theme_light),
            ThemeMode.DARK to stringResource(R.string.settings_theme_dark),
        )
        SegmentedControl(
            options = listOf(ThemeMode.SYSTEM, ThemeMode.LIGHT, ThemeMode.DARK),
            selected = state.settings.theme,
            label = { themeLabels.getValue(it) },
            onSelect = onSetTheme,
        )

        Spacer(modifier = Modifier.height(Space.xl))

        // Privacy
        if (privacySection != null) {
            privacySection()
            Spacer(modifier = Modifier.height(Space.xl))
        }

        // Backup
        if (backupSection != null) {
            SectionTitle(stringResource(R.string.settings_section_backup))
            backupSection()
            Spacer(modifier = Modifier.height(Space.xl))
        }

        // Updates
        SectionTitle(stringResource(R.string.settings_section_updates))
        if (updatesSection != null) {
            updatesSection()
        } else {
            Text(
                text = stringResource(R.string.settings_updates_coming_soon),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.soft,
            )
        }

        Spacer(modifier = Modifier.height(Space.xl))

        // About
        SectionTitle(stringResource(R.string.settings_section_about))
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = stringResource(R.string.settings_about_offline),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.soft,
        )

        Spacer(modifier = Modifier.height(Space.xl))

        // Advanced (collapsed): version and GitHub token
        ListItemRow(
            icon = OrganizerIcons.Settings,
            title = stringResource(R.string.settings_advanced),
            onClick = { advancedExpanded = !advancedExpanded },
            trailing = {
                Icon(
                    imageVector = if (advancedExpanded) OrganizerIcons.ExpandMore else OrganizerIcons.ChevronRight,
                    contentDescription = null,
                    tint = colors.soft,
                    modifier = Modifier.size(24.dp),
                )
            },
        )
        if (advancedExpanded) {
            Text(
                text = stringResource(R.string.settings_version_value, versionName),
                style = MaterialTheme.typography.bodyMedium.merge(OrganizerTextStyles.numeric),
                color = colors.soft,
                modifier = Modifier.padding(vertical = Space.s),
            )
            advancedSection?.invoke()
        }

        Spacer(modifier = Modifier.height(Space.xl))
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

/** Horário num chip: dá a ideia de que dá para tocar. A linha inteira é que abre o seletor. */
@Composable
private fun TimeChip(time: LocalTime) {
    val colors = MaterialTheme.organizerColors
    Row(
        modifier = Modifier
            .clip(MaterialTheme.shapes.small)
            .background(colors.surfaceHigh)
            .padding(horizontal = Space.m, vertical = Space.s),
        horizontalArrangement = Arrangement.spacedBy(Space.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = OrganizerIcons.Clock,
            contentDescription = null,
            tint = colors.soft,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = formatTime(time),
            style = MaterialTheme.typography.titleMedium.merge(OrganizerTextStyles.numeric),
            color = colors.ink,
        )
    }
}

/** Dias da semana: 40 dp visíveis dentro de um alvo de 48 dp. */
@Composable
private fun WeekdayToggles(
    selectedDays: Set<DayOfWeek>,
    onToggle: (DayOfWeek, Boolean) -> Unit,
) {
    val colors = MaterialTheme.organizerColors
    val names = weekDaysSundayFirst.map { (_, _, nameRes) -> stringResource(nameRes) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // Sete alvos de 48 dp pedem 336 dp: a fileira avança 8 dp sobre a margem de cada lado.
            .layout { measurable, constraints ->
                val extra = 8.dp.roundToPx() * 2
                val width = constraints.maxWidth + extra
                val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                layout(constraints.maxWidth, placeable.height) { placeable.place(-extra / 2, 0) }
            },
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        weekDaysSundayFirst.forEachIndexed { index, (dayOfWeek, letter, _) ->
            val selected = dayOfWeek in selectedDays
            val shape = MaterialTheme.shapes.small
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .semantics { contentDescription = names[index] }
                    .toggleable(
                        value = selected,
                        role = Role.Checkbox,
                        onValueChange = { onToggle(dayOfWeek, selected) },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(shape)
                        .background(if (selected) colors.action.copy(alpha = 0.16f) else Color.Transparent)
                        .border(1.dp, if (selected) colors.action else colors.outline, shape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = letter,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) colors.action else colors.ink,
                    )
                }
            }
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
    var hour by rememberSaveable { mutableStateOf(initial.hour) }
    var minute by rememberSaveable { mutableStateOf(initial.minute) }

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
                    prevDescription = stringResource(R.string.settings_time_hour_less),
                    nextDescription = stringResource(R.string.settings_time_hour_more),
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
                    prevDescription = stringResource(R.string.settings_time_minute_less),
                    nextDescription = stringResource(R.string.settings_time_minute_more),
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
    prevDescription: String,
    nextDescription: String,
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
            textAlign = TextAlign.Center,
            modifier = Modifier
                .semantics { contentDescription = prevDescription }
                .clickable(role = Role.Button, onClick = onPrev)
                .heightIn(min = 48.dp)
                .widthIn(min = 48.dp)
                .wrapContentSize(Alignment.Center),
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
            textAlign = TextAlign.Center,
            modifier = Modifier
                .semantics { contentDescription = nextDescription }
                .clickable(role = Role.Button, onClick = onNext)
                .heightIn(min = 48.dp)
                .widthIn(min = 48.dp)
                .wrapContentSize(Alignment.Center),
        )
    }
}

private fun formatTime(time: LocalTime): String =
    String.format(Locale.ROOT, "%02d:%02d", time.hour, time.minute)

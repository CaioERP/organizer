package com.personalorganizer.feature.progress

import com.personalorganizer.ui.common.ScreenTitle
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalorganizer.AppContainer
import com.personalorganizer.R
import com.personalorganizer.data.repo.CalendarDay
import com.personalorganizer.domain.streak.DayMark
import com.personalorganizer.domain.streak.Streak
import com.personalorganizer.feature.days.CalendarWeekdayHeaders
import com.personalorganizer.feature.days.MoodLegend
import com.personalorganizer.feature.days.calendarDayDescription
import com.personalorganizer.ui.common.SectionTitle
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.contentColorOn
import com.personalorganizer.domain.streak.StreakUnit
import com.personalorganizer.ui.theme.OrganizerTextStyles
import com.personalorganizer.ui.theme.organizerColors
import com.personalorganizer.ui.common.EmptyState
import com.personalorganizer.ui.theme.Space
import java.time.LocalDate
import java.time.Month

@Composable
fun ProgressScreen(container: AppContainer) {
    val vm: ProgressViewModel = viewModel(
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ProgressViewModel(
                    logicalDay = container.logicalDay,
                    streaks = container.streaks,
                    dayOverview = container.dayOverview,
                ) as T
            }
        },
    )
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        vm.refresh()
    }
    val state by vm.state.collectAsState()
    ProgressContent(state = state)
}

@Composable
fun ProgressContent(state: ProgressUiState) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Space.screen, vertical = Space.l),
    ) {
        ScreenTitle(text = stringResource(R.string.progress_title))

        Spacer(modifier = Modifier.height(Space.l))

        StreakBlock(streak = state.checkIn)

        if (state.moodStrip.isNotEmpty()) {
            Spacer(modifier = Modifier.height(Space.xl))
            SectionTitle(text = stringResource(R.string.progress_mood_5_weeks))
            MoodCalendar(today = state.today, levels = state.moodStrip)
            Spacer(modifier = Modifier.height(Space.m))
            MoodLegend()
        }

        Spacer(modifier = Modifier.height(Space.xl))

        SectionTitle(text = stringResource(R.string.progress_habits_14_days))

        if (state.habits.isEmpty()) {
            EmptyState(
                icon = OrganizerIcons.Progress,
                message = stringResource(R.string.progress_no_habits),
            )
        } else {
            state.habits.forEachIndexed { index, row ->
                HabitProgressRow(row = row)
                if (index < state.habits.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.organizerColors.line)
                }
            }
        }
    }
}

/** Sequência de check-in e recorde num bloco só: o número grande e uma linha de apoio. */
@Composable
private fun StreakBlock(streak: Streak) {
    val colors = MaterialTheme.organizerColors
    val days = streak.current
    val text = pluralStringResource(R.plurals.streak_days_in_a_row, days, days)
    val number = days.toString()
    val headline = buildAnnotatedString {
        if (text.startsWith(number)) {
            withStyle(OrganizerTextStyles.numericLarge.toSpanStyle()) { append(number) }
            withStyle(MaterialTheme.typography.titleMedium.toSpanStyle()) {
                append(text.removePrefix(number))
            }
        } else {
            append(text)
        }
    }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = colors.surface,
        border = BorderStroke(1.dp, colors.line),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(Space.l),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(colors.highlight),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = OrganizerIcons.Flame,
                    contentDescription = null,
                    tint = contentColorOn(colors.highlight),
                    modifier = Modifier.size(28.dp),
                )
            }
            Column {
                Text(
                    text = headline,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.progress_streak_best, streak.best),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.soft,
                )
            }
        }
    }
}

/** Calendário de humor: [MOOD_WEEKS] semanas (domingo a sábado), uma por linha, com o mês à esquerda. */
@Composable
private fun MoodCalendar(today: LocalDate, levels: List<Int?>) {
    val colors = MaterialTheme.organizerColors
    val gridStart = moodGridStart(today)
    Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Space.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(modifier = Modifier.width(32.dp))
            CalendarWeekdayHeaders()
        }
        for (week in 0 until MOOD_WEEKS) {
            val weekFirst = gridStart.plusWeeks(week.toLong())
            val label = monthLabel(weekFirst, isFirstRow = week == 0)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Space.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.soft,
                    modifier = Modifier.width(32.dp),
                )
                for (col in 0 until 7) {
                    val day = weekFirst.plusDays(col.toLong())
                    val level = levels.getOrNull(week * 7 + col)
                    val isFuture = day.isAfter(today)
                    val desc = calendarDayDescription(
                        date = day,
                        day = CalendarDay(
                            date = day,
                            moodLevel = if (isFuture) null else level,
                            checkInDone = false,
                            allHabitsDone = false,
                            paused = false,
                            hasMarkers = false,
                            isFuture = isFuture,
                        ),
                        isToday = day == today,
                    )
                    val cellModifier = Modifier
                        .weight(1f)
                        .height(32.dp)
                        .testTag("mood_cell")
                        .clip(MaterialTheme.shapes.small)
                        // Dia futuro é só espaço: sem descrição, o TalkBack não para num quadrado vazio.
                        .then(if (isFuture) Modifier else Modifier.semantics { contentDescription = desc })
                    when {
                        isFuture -> Box(cellModifier)
                        level != null -> Box(
                            cellModifier.background(colors.mood[(level - 1).coerceIn(0, colors.mood.lastIndex)]),
                        )
                        else -> Box(cellModifier.border(1.dp, colors.line, MaterialTheme.shapes.small))
                    }
                }
            }
        }
    }
}

/** Mês abreviado na primeira linha e na linha que contém o dia 1; as demais ficam sem rótulo. */
private fun monthLabel(weekFirst: LocalDate, isFirstRow: Boolean): String? {
    val firstOfMonth = (0L..6L).map { weekFirst.plusDays(it) }.firstOrNull { it.dayOfMonth == 1 }
    val month = when {
        firstOfMonth != null -> firstOfMonth.month
        isFirstRow -> weekFirst.month
        else -> return null
    }
    return when (month) {
        Month.JANUARY -> "jan"
        Month.FEBRUARY -> "fev"
        Month.MARCH -> "mar"
        Month.APRIL -> "abr"
        Month.MAY -> "mai"
        Month.JUNE -> "jun"
        Month.JULY -> "jul"
        Month.AUGUST -> "ago"
        Month.SEPTEMBER -> "set"
        Month.OCTOBER -> "out"
        Month.NOVEMBER -> "nov"
        Month.DECEMBER -> "dez"
    }
}

@Composable
private fun HabitProgressRow(row: HabitRow) {
    val colors = MaterialTheme.organizerColors
    val categoryColor = colors.category[row.category.colorIndex.coerceIn(0, colors.category.lastIndex)]
    val weekDone = row.streak.weekDone
    val weekTarget = row.streak.weekTarget
    val isWeekly = row.streak.unit == StreakUnit.WEEKS &&
        weekDone != null &&
        weekTarget != null

    val rightText = when {
        isWeekly -> AnnotatedString(
            stringResource(R.string.progress_week_count, weekDone, weekTarget),
        )
        row.streak.current > 0 -> AnnotatedString(
            pluralStringResource(R.plurals.streak_days_in_a_row, row.streak.current, row.streak.current),
        )
        else -> AnnotatedString(stringResource(R.string.progress_record, row.streak.best))
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = Space.m),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Space.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .testTag("habit_dot_${row.category.id}")
                    .clip(CircleShape)
                    .background(categoryColor),
            )
            Text(
                text = "${row.category.emoji} ${row.category.name}",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = rightText,
                style = MaterialTheme.typography.bodyMedium.merge(OrganizerTextStyles.numeric),
                color = colors.soft,
            )
        }

        Spacer(modifier = Modifier.height(Space.s))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Space.xs),
        ) {
            row.last14.forEach { mark ->
                val shape = MaterialTheme.shapes.small
                val base = Modifier
                    .weight(1f)
                    .height(16.dp)
                    .clip(shape)
                val cell = when (mark) {
                    DayMark.DONE -> base
                        .testTag("habit_cell_done")
                        .background(colors.action)
                    DayMark.MISSED -> base
                        .testTag("habit_cell_missed")
                        .background(colors.line)
                    DayMark.SKIP -> base
                        .testTag("habit_cell_skip")
                        .border(1.dp, colors.line, shape)
                }
                Box(modifier = cell)
            }
        }
    }
}

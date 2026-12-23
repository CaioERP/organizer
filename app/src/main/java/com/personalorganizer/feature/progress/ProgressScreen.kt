package com.personalorganizer.feature.progress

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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalorganizer.AppContainer
import com.personalorganizer.R
import com.personalorganizer.domain.streak.DayMark
import com.personalorganizer.domain.streak.StreakUnit
import com.personalorganizer.ui.theme.OrganizerTextStyles
import com.personalorganizer.ui.theme.numericText
import com.personalorganizer.ui.theme.organizerColors
import com.personalorganizer.ui.theme.Space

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
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Text(
            text = stringResource(R.string.progress_title),
            style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.onBackground,
        )

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Space.s),
        ) {
            HeroStatCard(
                value = "🔥 ${state.checkIn.current}",
                label = stringResource(R.string.progress_checkin_streak_label),
                modifier = Modifier.weight(1f),
            )
            HeroStatCard(
                value = state.checkIn.best.toString(),
                label = stringResource(R.string.progress_best_streak_label),
                modifier = Modifier.weight(1f),
            )
        }

        if (state.moodStrip.isNotEmpty()) {
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = stringResource(R.string.progress_mood_30_days),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                state.moodStrip.forEach { level ->
                    val bg = if (level != null) {
                        MaterialTheme.organizerColors.mood[(level - 1).coerceIn(0, 4)]
                    } else {
                        MaterialTheme.colorScheme.outline
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(18.dp)
                            .clip(MaterialTheme.shapes.small)
                            .background(bg),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = stringResource(R.string.progress_habits_14_days),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(modifier = Modifier.height(6.dp))

        if (state.habits.isEmpty()) {
            Text(
                text = stringResource(R.string.progress_no_habits),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        } else {
            state.habits.forEachIndexed { index, row ->
                HabitProgressRow(row = row)
                if (index < state.habits.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                }
            }
        }
    }
}

@Composable
private fun HeroStatCard(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(Space.l)) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineLarge.merge(OrganizerTextStyles.numeric),
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun HabitProgressRow(row: HabitRow) {
    val categoryColor = MaterialTheme.organizerColors.category[row.category.colorIndex.coerceIn(0, MaterialTheme.organizerColors.category.lastIndex)]
    val weekDone = row.streak.weekDone
    val weekTarget = row.streak.weekTarget
    val isWeekly = row.streak.unit == StreakUnit.WEEKS &&
        weekDone != null &&
        weekTarget != null

    val rightText = when {
        isWeekly -> AnnotatedString(
            stringResource(
                R.string.progress_week_count,
                weekDone,
                weekTarget,
            ),
        )
        row.streak.current > 0 -> numericText("🔥 ", "${row.streak.current}")
        else -> AnnotatedString(stringResource(R.string.progress_record, row.streak.best))
    }

    val rightColor = if (!isWeekly && row.streak.current > 0) {
        MaterialTheme.colorScheme.onBackground
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${row.category.emoji} ${row.category.name}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = rightText,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                color = rightColor,
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            row.last14.forEach { mark ->
                val shape = MaterialTheme.shapes.small
                val boxModifier = when (mark) {
                    DayMark.DONE -> Modifier
                        .weight(1f)
                        .height(14.dp)
                        .clip(shape)
                        .background(categoryColor)
                    DayMark.MISSED -> Modifier
                        .weight(1f)
                        .height(14.dp)
                        .clip(shape)
                        .background(MaterialTheme.colorScheme.outline)
                    DayMark.SKIP -> Modifier
                        .weight(1f)
                        .height(14.dp)
                        .clip(shape)
                        .background(Color.Transparent)
                        .border(1.dp, MaterialTheme.colorScheme.outline, shape)
                }
                Box(modifier = boxModifier)
            }
        }
    }
}

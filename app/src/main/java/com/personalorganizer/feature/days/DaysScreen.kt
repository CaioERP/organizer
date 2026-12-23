package com.personalorganizer.feature.days

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalorganizer.AppContainer
import com.personalorganizer.R
import com.personalorganizer.ui.theme.organizerColors
import java.time.LocalDate
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.common.OrganizerIconButton

@Composable
fun DaysScreen(
    container: AppContainer,
    onOpenDay: (LocalDate) -> Unit,
) {
    val vm: DaysViewModel = viewModel(
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return DaysViewModel(
                    logicalDay = container.logicalDay,
                    dayOverview = container.dayOverview,
                    summaryFor = { date -> daySummaryFlow(container, date) },
                ) as T
            }
        },
    )
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        vm.refresh()
    }
    val state by vm.state.collectAsState()

    DaysContent(
        state = state,
        onPreviousMonth = vm::previousMonth,
        onNextMonth = vm::nextMonth,
        onDayTap = { date -> if (vm.onDayTap(date)) onOpenDay(date) },
        onOpenSelected = { state.selected?.let(onOpenDay) },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DaysContent(
    state: DaysUiState,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onDayTap: (LocalDate) -> Unit,
    onOpenSelected: () -> Unit,
) {
    val prevCd = stringResource(R.string.days_prev_month_cd)
    val nextCd = stringResource(R.string.days_next_month_cd)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Space.screen, vertical = Space.l),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OrganizerIconButton(
                icon = OrganizerIcons.Previous,
                contentDescription = prevCd,
                onClick = onPreviousMonth,
            )
            Text(
                text = formatMonthYear(state.month),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            OrganizerIconButton(
                icon = OrganizerIcons.Next,
                contentDescription = nextCd,
                onClick = onNextMonth,
            )
        }

        Spacer(modifier = Modifier.height(Space.l))

        MonthGrid(
            month = state.month,
            days = state.days,
            today = state.today,
            onDayClick = onDayTap,
            selected = state.selected,
        )

        Spacer(modifier = Modifier.height(Space.l))

        val moodColors = MaterialTheme.organizerColors.mood
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Space.m),
            verticalArrangement = Arrangement.spacedBy(Space.s),
        ) {
            LegendSwatch(color = moodColors[0], label = stringResource(R.string.days_legend_terrible))
            LegendSwatch(color = moodColors[1], label = stringResource(R.string.days_legend_bad))
            LegendSwatch(color = moodColors[2], label = stringResource(R.string.days_legend_normal))
            LegendSwatch(color = moodColors[3], label = stringResource(R.string.days_legend_good))
            LegendSwatch(color = moodColors[4], label = stringResource(R.string.days_legend_great))
            LegendDot(label = stringResource(R.string.days_legend_all_habits))
            LegendPause(label = stringResource(R.string.days_legend_pause))
        }

        state.summary?.let { summary ->
            Spacer(modifier = Modifier.height(Space.l))
            DaySummaryCard(summary = summary, today = state.today, onOpen = onOpenSelected)
        }
    }
}

@Composable
private fun LegendSwatch(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(MaterialTheme.shapes.small)
                .background(color),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LegendDot(label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.onBackground),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LegendPause(label: String) {
    val strokeColor = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        Canvas(modifier = Modifier.size(11.dp)) {
            val strokePx = 1.2.dp.toPx()
            val inset = strokePx / 2f
            drawRoundRect(
                color = strokeColor,
                topLeft = Offset(inset, inset),
                size = Size(size.width - strokePx, size.height - strokePx),
                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                style = Stroke(
                    width = strokePx,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 3f), 0f),
                ),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

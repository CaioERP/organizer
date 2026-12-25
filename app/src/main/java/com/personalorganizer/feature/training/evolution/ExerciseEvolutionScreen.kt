package com.personalorganizer.feature.training.evolution

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalorganizer.AppContainer
import com.personalorganizer.R
import com.personalorganizer.domain.workout.ChartMeasure
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.feature.training.session.SetRow
import com.personalorganizer.feature.training.session.numericDigits
import com.personalorganizer.ui.common.AxisScale
import com.personalorganizer.ui.common.EmptyState
import com.personalorganizer.ui.common.LineChart
import com.personalorganizer.ui.common.OrganizerIconButton
import com.personalorganizer.ui.common.ScreenTitle
import com.personalorganizer.ui.common.SectionTitle
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.OrganizerTextStyles
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.organizerColors

@Composable
fun ExerciseEvolutionScreen(
    exerciseId: Long,
    container: AppContainer,
    onBack: () -> Unit,
    onOpenSession: ((Long) -> Unit)? = null,
) {
    val vm: ExerciseEvolutionViewModel = viewModel(
        key = "exercise_evolution_$exerciseId",
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                ExerciseEvolutionViewModel(
                    exerciseId = exerciseId,
                    history = container.history,
                    exercises = container.exercises,
                    logicalDay = container.logicalDay,
                ) as T
        },
    )
    val state by vm.state.collectAsState()
    ExerciseEvolutionContent(
        state = state,
        onBack = onBack,
        onOpenSession = onOpenSession,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExerciseEvolutionContent(
    state: ExerciseEvolutionUiState,
    onBack: () -> Unit,
    onOpenSession: ((Long) -> Unit)? = null,
) {
    val colors = MaterialTheme.organizerColors

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(innerPadding),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Space.s, vertical = Space.s),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.xs),
            ) {
                OrganizerIconButton(
                    icon = OrganizerIcons.Back,
                    contentDescription = stringResource(R.string.common_back),
                    onClick = onBack,
                )
                ScreenTitle(
                    text = state.exerciseName ?: stringResource(R.string.evolution_title),
                    modifier = Modifier.weight(1f),
                )
            }

            if (!state.loaded) {
                Box(modifier = Modifier.fillMaxSize())
            } else if (state.sessions.isEmpty()) {
                EmptyState(
                    icon = OrganizerIcons.Progress,
                    message = stringResource(R.string.evolution_exercise_empty),
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = Space.screen),
                )
            } else {
                val type = checkNotNull(state.type)
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(
                        start = Space.screen,
                        end = Space.screen,
                        top = Space.xs,
                        bottom = Space.xxxl,
                    ),
                    verticalArrangement = Arrangement.spacedBy(Space.m),
                ) {
                    if (state.records.isNotEmpty()) {
                        item(key = "records") {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(Space.xl),
                                verticalArrangement = Arrangement.spacedBy(Space.s),
                            ) {
                                state.records.forEach { record ->
                                    RecordSummary(record)
                                }
                            }
                        }
                    }

                    items(state.charts, key = { "chart_${it.measure.name}" }) { chart ->
                        val formatValue = remember(chart.measure) { formatChartMeasureValue(chart.measure) }
                        LineChart(
                            title = stringResource(chart.measure.titleRes),
                            points = chart.points,
                            recordIndex = chart.recordIndex,
                            formatValue = formatValue,
                            description = chart.description,
                            singlePointHint = stringResource(R.string.evolution_single_point_hint),
                            axisScale = if (chart.measure == ChartMeasure.TIME) {
                                AxisScale.TIME_SECONDS
                            } else {
                                AxisScale.NUMERIC
                            },
                        )
                    }

                    state.estimatedMaxText?.let { estimate ->
                        item(key = "estimated_max") {
                            EstimatedMaxCard(estimate)
                        }
                    }

                    item(key = "sessions_header") {
                        SectionTitle(
                            text = stringResource(R.string.evolution_sessions_header),
                            modifier = Modifier.padding(top = Space.s),
                        )
                    }

                    items(state.sessions, key = { "session_${it.sessionId}" }) { session ->
                        ExerciseSessionCard(
                            session = session,
                            type = type,
                            onOpenSession = onOpenSession,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecordSummary(record: ExerciseRecordUi) {
    val colors = MaterialTheme.organizerColors
    Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        Text(
            text = stringResource(record.labelRes),
            style = MaterialTheme.typography.labelLarge,
            color = colors.soft,
        )
        Text(
            text = record.valueText,
            style = MaterialTheme.typography.headlineLarge.merge(OrganizerTextStyles.numeric),
            color = colors.ink,
        )
        Text(
            text = numericDigits(record.dateText),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.soft,
        )
    }
}

@Composable
private fun EstimatedMaxCard(valueText: String) {
    val colors = MaterialTheme.organizerColors
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = colors.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(Space.l),
            verticalArrangement = Arrangement.spacedBy(Space.xs),
        ) {
            Text(
                text = stringResource(R.string.evolution_estimated_max_title),
                style = MaterialTheme.typography.titleSmall,
                color = colors.ink,
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.headlineMedium.merge(OrganizerTextStyles.numeric),
                color = colors.ink,
            )
            Text(
                text = stringResource(R.string.evolution_estimated_max_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.soft,
            )
        }
    }
}

@Composable
private fun ExerciseSessionCard(
    session: ExerciseSessionUi,
    type: ExerciseType,
    onOpenSession: ((Long) -> Unit)?,
) {
    val colors = MaterialTheme.organizerColors
    val clickModifier = if (onOpenSession != null) {
        Modifier.clickable(
            role = Role.Button,
            onClickLabel = stringResource(R.string.evolution_open_session_cd, session.dateText),
        ) {
            onOpenSession(session.sessionId)
        }
    } else {
        Modifier
    }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = colors.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().then(clickModifier),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .padding(start = Space.l, end = Space.m, top = Space.m, bottom = Space.s),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.s),
            ) {
                Text(
                    text = numericDigits(session.dateText),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                    modifier = Modifier.weight(1f),
                )
                if (onOpenSession != null) {
                    Icon(
                        imageVector = OrganizerIcons.ChevronRight,
                        contentDescription = null,
                        tint = colors.soft,
                    )
                }
            }

            session.sets.forEachIndexed { index, set ->
                if (index > 0) HorizontalDivider(color = colors.line)
                val label = if (set.warmup) {
                    stringResource(R.string.session_warmup_short, set.number)
                } else {
                    set.number.toString()
                }
                val spokenLabel = stringResource(
                    if (set.warmup) R.string.session_warmup_spoken else R.string.session_set_spoken,
                    set.number,
                )
                SetRow(
                    label = label,
                    spokenLabel = spokenLabel,
                    type = type,
                    values = set.values,
                    confirmed = true,
                    record = null,
                )
            }
        }
    }
}

private val ChartMeasure.titleRes: Int
    get() = when (this) {
        ChartMeasure.LOAD -> R.string.evolution_chart_title_load
        ChartMeasure.EXTRA_LOAD -> R.string.evolution_chart_title_extra_load
        ChartMeasure.REPS -> R.string.evolution_chart_title_reps
        ChartMeasure.TIME -> R.string.evolution_chart_title_time
        ChartMeasure.DISTANCE -> R.string.evolution_chart_title_distance
    }

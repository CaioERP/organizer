package com.personalorganizer.feature.training.evolution

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalorganizer.AppContainer
import com.personalorganizer.R
import com.personalorganizer.feature.training.labelRes
import com.personalorganizer.feature.training.session.numericDigits
import com.personalorganizer.feature.training.session.setText
import com.personalorganizer.ui.common.ListItemRow
import com.personalorganizer.ui.common.OrganizerIconButton
import com.personalorganizer.ui.common.ScreenTitle
import com.personalorganizer.ui.common.SectionTitle
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.OrganizerTextStyles
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.organizerColors

private val MuscleBarThickness = 8.dp

@Composable
fun EvolutionScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenExercise: (Long) -> Unit,
) {
    val vm: EvolutionViewModel = viewModel(
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                EvolutionViewModel(container.history, container.logicalDay) as T
        },
    )
    val state by vm.state.collectAsState()
    EvolutionContent(
        state = state,
        onBack = onBack,
        onOpenExercise = onOpenExercise,
    )
}

@Composable
fun EvolutionContent(
    state: EvolutionUiState,
    onBack: () -> Unit,
    onOpenExercise: (Long) -> Unit,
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
                    text = stringResource(R.string.evolution_title),
                    modifier = Modifier.weight(1f),
                )
            }

            if (!state.loaded) {
                Box(modifier = Modifier.fillMaxSize())
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(
                        start = Space.screen,
                        end = Space.screen,
                        top = Space.xs,
                        bottom = Space.xxxl,
                    ),
                ) {
                    item(key = "week_header") {
                        SectionTitle(text = stringResource(R.string.evolution_week_muscles_header))
                    }

                    if (state.weekSets.isEmpty()) {
                        item(key = "week_empty") {
                            Text(
                                text = stringResource(R.string.evolution_week_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.soft,
                                modifier = Modifier.padding(bottom = Space.l),
                            )
                        }
                    } else {
                        items(state.weekSets, key = { "week_${it.muscle.name}" }) { item ->
                            MuscleWeekBarRow(
                                muscleName = stringResource(item.muscle.labelRes),
                                sets = item.sets,
                                maxSets = state.maxWeekSets,
                            )
                        }
                    }

                    item(key = "exercises_header") {
                        SectionTitle(
                            text = stringResource(R.string.evolution_exercises_header),
                            modifier = Modifier.padding(top = Space.l),
                        )
                    }

                    if (state.exercises.isEmpty()) {
                        item(key = "exercises_empty") {
                            Text(
                                text = stringResource(R.string.evolution_exercises_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.soft,
                            )
                        }
                    } else {
                        itemsIndexed(state.exercises, key = { _, row -> "ex_${row.exerciseId}" }) { index, row ->
                            if (index > 0) HorizontalDivider(color = colors.line)
                            val lastText = stringResource(
                                R.string.evolution_last_done,
                                formatEvolutionDate(row.lastDay, state.today),
                            )
                            val supporting = row.record?.let { record ->
                                stringResource(
                                    R.string.evolution_row_supporting,
                                    setText(row.type, record),
                                    lastText,
                                )
                            } ?: lastText
                            ListItemRow(
                                icon = OrganizerIcons.Dumbbell,
                                title = row.name,
                                supportingAnnotated = numericDigits(supporting),
                                onClick = { onOpenExercise(row.exerciseId) },
                                trailing = {
                                    Icon(
                                        imageVector = OrganizerIcons.ChevronRight,
                                        contentDescription = null,
                                        tint = colors.soft,
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MuscleWeekBarRow(
    muscleName: String,
    sets: Int,
    maxSets: Int,
) {
    val colors = MaterialTheme.organizerColors
    val spoken = pluralStringResource(R.plurals.evolution_muscle_sets_cd, sets, muscleName, sets)
    val fraction = (sets.toFloat() / maxSets.coerceAtLeast(1)).coerceIn(0f, 1f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = Space.s)
            .semantics(mergeDescendants = true) { contentDescription = spoken },
        verticalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = muscleName,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.ink,
                modifier = Modifier.weight(1f).padding(end = Space.s),
            )
            Text(
                text = sets.toString(),
                style = MaterialTheme.typography.titleMedium.merge(OrganizerTextStyles.numeric),
                color = colors.ink,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(MuscleBarThickness)
                .clip(MaterialTheme.shapes.small)
                .background(colors.surfaceHigh),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .clip(MaterialTheme.shapes.small)
                    .background(colors.action),
            )
        }
    }
}

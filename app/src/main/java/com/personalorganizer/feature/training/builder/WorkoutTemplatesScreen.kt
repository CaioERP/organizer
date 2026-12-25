package com.personalorganizer.feature.training.builder

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalorganizer.AppContainer
import com.personalorganizer.R
import com.personalorganizer.data.catalog.ExerciseCatalog
import com.personalorganizer.data.catalog.WorkoutTemplate
import com.personalorganizer.data.catalog.WorkoutTemplates
import com.personalorganizer.ui.common.OrganizerIconButton
import com.personalorganizer.ui.common.ScreenTitle
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.organizerColors

@Composable
fun WorkoutTemplatesScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onCreated: () -> Unit,
) {
    val vm: WorkoutTemplatesViewModel = viewModel(
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                WorkoutTemplatesViewModel(container.workouts) as T
        },
    )
    val busy by vm.busy.collectAsState()

    WorkoutTemplatesContent(
        templates = WorkoutTemplates.all,
        busy = busy,
        onBack = onBack,
        onUseTemplate = { template -> vm.useTemplate(template, onCreated) },
    )
}

@Composable
fun WorkoutTemplatesContent(
    templates: List<WorkoutTemplate>,
    busy: Boolean,
    onBack: () -> Unit,
    onUseTemplate: (WorkoutTemplate) -> Unit,
) {
    val colors = MaterialTheme.organizerColors
    val catalogNames = ExerciseCatalog.all.associate { it.key to it.name }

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
                    text = stringResource(R.string.workout_templates_title),
                    modifier = Modifier.weight(1f),
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = Space.screen, vertical = Space.s),
                verticalArrangement = Arrangement.spacedBy(Space.m),
            ) {
                items(templates, key = { it.key }) { template ->
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(Space.l),
                            verticalArrangement = Arrangement.spacedBy(Space.m),
                        ) {
                            Text(
                                text = template.name,
                                style = MaterialTheme.typography.titleLarge,
                                color = colors.ink,
                            )
                            template.days.forEach { day ->
                                Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                                    if (template.days.size > 1) {
                                        Text(
                                            text = day.name,
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = colors.ink,
                                        )
                                    }
                                    val names = day.items.map { catalogNames[it.exerciseKey] ?: it.exerciseKey }
                                    Text(
                                        text = names.joinToString(", "),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.soft,
                                    )
                                }
                            }
                            Button(
                                onClick = { onUseTemplate(template) },
                                enabled = !busy,
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp),
                            ) {
                                Text(stringResource(R.string.workout_use_template))
                            }
                        }
                    }
                }
            }
        }
    }
}

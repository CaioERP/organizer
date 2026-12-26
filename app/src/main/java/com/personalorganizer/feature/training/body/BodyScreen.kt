package com.personalorganizer.feature.training.body

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalorganizer.AppContainer
import com.personalorganizer.R
import com.personalorganizer.data.repo.Measurement
import com.personalorganizer.domain.workout.BodyMetric
import com.personalorganizer.domain.workout.formatMeasurement
import com.personalorganizer.feature.training.labelRes
import com.personalorganizer.ui.common.EmptyState
import com.personalorganizer.ui.common.LineChart
import com.personalorganizer.ui.common.ListItemRow
import com.personalorganizer.ui.common.OrganizerIconButton
import com.personalorganizer.ui.common.ScreenTitle
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.organizerColors
import java.time.LocalDate

@Composable
fun BodyScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenMetric: (BodyMetric) -> Unit,
    onOpenPhotos: () -> Unit,
) {
    val vm: BodyViewModel = viewModel(
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                BodyViewModel(container.body, container.logicalDay, container.appScope) as T
        },
    )
    val state by vm.state.collectAsState()
    var registering by rememberSaveable { mutableStateOf(false) }

    BodyContent(
        state = state,
        onBack = onBack,
        onOpenMetric = onOpenMetric,
        onRegister = { registering = true },
        onOpenPhotos = onOpenPhotos,
    )

    if (registering) {
        val today = container.logicalDay.today()
        MeasurementSheet(
            today = today,
            initialDay = today,
            loadDay = vm::loadDay,
            onSave = vm::save,
            onDismiss = { registering = false },
        )
    }
}

@Composable
fun BodyContent(
    state: BodyUiState,
    onBack: () -> Unit,
    onOpenMetric: (BodyMetric) -> Unit,
    onRegister: () -> Unit,
    onOpenPhotos: () -> Unit = {},
) {
    BodyScaffold(title = stringResource(R.string.body_title), onBack = onBack) {
        if (!state.loaded) return@BodyScaffold
        val empty = state.latest.isEmpty()
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Space.screen),
        ) {
            if (empty) {
                EmptyState(
                    icon = OrganizerIcons.Measure,
                    message = stringResource(R.string.body_empty),
                    action = { RegisterButton(onRegister) },
                )
            } else {
                Measurements(state, onOpenMetric)
            }
            HorizontalDivider(color = MaterialTheme.organizerColors.line)
            ProgressPhotosRow(
                photoCount = state.photoCount,
                latestDay = state.latestPhotoDay,
                today = state.today,
                onClick = onOpenPhotos,
            )
        }
        if (!empty) {
            RegisterButton(onRegister, Modifier.padding(horizontal = Space.screen, vertical = Space.m))
        }
    }
}

@Composable
private fun ProgressPhotosRow(
    photoCount: Int,
    latestDay: LocalDate?,
    today: LocalDate,
    onClick: () -> Unit,
) {
    val resources = LocalResources.current
    val supporting = if (photoCount > 0 && latestDay != null) {
        val countText = resources.getQuantityString(R.plurals.progress_photos_count, photoCount, photoCount)
        stringResource(R.string.progress_photos_summary, countText, formatRowDate(latestDay, today))
    } else {
        null
    }
    ListItemRow(
        icon = OrganizerIcons.Photo,
        title = stringResource(R.string.progress_photos_title),
        supporting = supporting,
        onClick = onClick,
        trailing = {
            Icon(OrganizerIcons.ChevronRight, contentDescription = null, tint = MaterialTheme.organizerColors.soft)
        },
    )
}

@Composable
private fun Measurements(state: BodyUiState, onOpenMetric: (BodyMetric) -> Unit) {
    state.latest[BodyMetric.WEIGHT]?.let { latest ->
        LatestRow(latest, state.today, onOpenMetric)
        if (state.weight.isNotEmpty()) {
            MetricChart(BodyMetric.WEIGHT, state.weight, state.today, Modifier.padding(bottom = Space.m))
        }
    }
    BodyMetric.entries.filter { it != BodyMetric.WEIGHT }.mapNotNull { state.latest[it] }.forEach { latest ->
        HorizontalDivider(color = MaterialTheme.organizerColors.line)
        LatestRow(latest, state.today, onOpenMetric)
    }
}

@Composable
private fun LatestRow(latest: Measurement, today: LocalDate, onOpenMetric: (BodyMetric) -> Unit) {
    ListItemRow(
        icon = OrganizerIcons.Measure,
        title = stringResource(latest.metric.labelRes),
        supporting = stringResource(
            R.string.body_value_date,
            formatMeasurement(latest.metric, latest.value),
            formatRowDate(latest.day, today),
        ),
        onClick = { onOpenMetric(latest.metric) },
        trailing = {
            Icon(OrganizerIcons.ChevronRight, contentDescription = null, tint = MaterialTheme.organizerColors.soft)
        },
    )
}

@Composable
internal fun MetricChart(
    metric: BodyMetric,
    measurements: List<Measurement>,
    today: LocalDate,
    modifier: Modifier = Modifier,
) {
    val resources = LocalResources.current
    LineChart(
        title = resources.metricWithUnit(metric),
        points = remember(measurements) { chartPoints(measurements) },
        recordIndex = null,
        formatValue = remember(metric) { { value: Float -> formatChartValue(metric, value) } },
        description = resources.chartDescription(metric, measurements, today),
        modifier = modifier,
        singlePointHint = stringResource(R.string.body_single_hint),
    )
}

@Composable
internal fun RegisterButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(onClick = onClick, modifier = modifier.fillMaxWidth().heightIn(min = 56.dp)) {
        Text(stringResource(R.string.body_register))
    }
}

/** Cabeçalho com "Voltar" das telas de medidas. */
@Composable
internal fun BodyScaffold(
    title: String,
    onBack: () -> Unit,
    snackbarHostState: SnackbarHostState? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = {
            if (snackbarHostState != null) SnackbarHost(snackbarHostState, Modifier.navigationBarsPadding())
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { inner ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(inner),
        ) {
            Row(
                modifier = Modifier.padding(Space.s),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.xs),
            ) {
                OrganizerIconButton(
                    icon = OrganizerIcons.Back,
                    contentDescription = stringResource(R.string.common_back),
                    onClick = onBack,
                )
                ScreenTitle(text = title, modifier = Modifier.weight(1f))
            }
            content()
        }
    }
}

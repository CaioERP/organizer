package com.personalorganizer.feature.training.body

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalorganizer.AppContainer
import com.personalorganizer.R
import com.personalorganizer.domain.workout.BodyMetric
import com.personalorganizer.domain.workout.formatMeasurement
import com.personalorganizer.feature.training.labelRes
import com.personalorganizer.ui.common.EmptyState
import com.personalorganizer.ui.common.ListItemRow
import com.personalorganizer.ui.common.OrganizerIconButton
import com.personalorganizer.ui.common.rememberUndoAnnouncer
import com.personalorganizer.ui.common.rememberUndoWindow
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.organizerColors
import java.time.LocalDate

/** Uma medida ao longo do tempo: gráfico e lista, da mais recente para a mais antiga. */
@Composable
fun MeasurementHistoryScreen(container: AppContainer, metric: BodyMetric, onBack: () -> Unit) {
    val vm: MeasurementHistoryViewModel = viewModel(
        key = "measurement_history_${metric.name}",
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                MeasurementHistoryViewModel(container.body, metric, container.logicalDay, container.appScope) as T
        },
    )
    val state by vm.state.collectAsState()
    val undoWindow = rememberUndoWindow()
    val snackbarHostState = remember { SnackbarHostState() }
    val undoAnnouncer = rememberUndoAnnouncer(snackbarHostState)
    var openDay by rememberSaveable { mutableStateOf<Long?>(null) }

    fun open(day: LocalDate) {
        // Abrir a folha grava a exclusão pendente: o "Desfazer" não teria mais o que fazer.
        undoAnnouncer.dismiss()
        openDay = day.toEpochDay()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        vm.flushPending()
    }
    DisposableEffect(vm) {
        onDispose { vm.flushPending() }
    }

    BodyScaffold(
        title = stringResource(metric.labelRes),
        onBack = onBack,
        snackbarHostState = snackbarHostState,
    ) {
        if (!state.loaded) return@BodyScaffold
        if (state.measurements.isEmpty()) {
            EmptyState(
                icon = OrganizerIcons.Measure,
                message = stringResource(R.string.body_empty),
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Space.screen),
                action = { RegisterButton({ open(container.logicalDay.today()) }) },
            )
            return@BodyScaffold
        }
        val newestFirst = remember(state.measurements) { state.measurements.asReversed() }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = Space.screen, end = Space.screen, bottom = Space.xxxl),
        ) {
            item(key = "chart") {
                MetricChart(metric, state.measurements, state.today, Modifier.padding(bottom = Space.m))
            }
            itemsIndexed(newestFirst, key = { _, item -> item.day.toEpochDay() }) { index, item ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.organizerColors.line)
                val date = formatRowDate(item.day, state.today)
                ListItemRow(
                    icon = OrganizerIcons.Measure,
                    title = formatMeasurement(metric, item.value),
                    supporting = date,
                    onClick = { open(item.day) },
                    trailing = {
                        RowMenu(
                            date = date,
                            onDelete = {
                                vm.delete(item.day, undoWindow())
                                undoAnnouncer.announce(R.string.body_deleted_message) { vm.undoDelete() }
                            },
                        )
                    },
                )
            }
        }
    }

    openDay?.let { epochDay ->
        MeasurementSheet(
            today = container.logicalDay.today(),
            initialDay = LocalDate.ofEpochDay(epochDay),
            loadDay = vm::loadDay,
            onSave = vm::save,
            onDismiss = { openDay = null },
        )
    }
}

@Composable
private fun RowMenu(date: String, onDelete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OrganizerIconButton(
            icon = OrganizerIcons.More,
            contentDescription = stringResource(R.string.body_row_menu_cd, date),
            onClick = { open = true },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.body_delete)) },
                onClick = {
                    open = false
                    onDelete()
                },
            )
        }
    }
}

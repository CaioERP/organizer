package com.personalorganizer.feature.training.session

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.personalorganizer.R
import com.personalorganizer.data.settings.MAX_BAR_GRAMS
import com.personalorganizer.domain.workout.PlateResult
import com.personalorganizer.domain.workout.formatKg
import com.personalorganizer.domain.workout.platesFor
import com.personalorganizer.ui.common.NumberStepper
import com.personalorganizer.ui.common.OrganizerOutlinedButton
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.organizerColors

private const val BAR_STEP_GRAMS = 500

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlatesSheet(
    exerciseName: String,
    loadGrams: Int?,
    barGrams: Int,
    onBarGramsChange: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.organizerColors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Space.screen, vertical = Space.s),
            verticalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                Text(
                    text = stringResource(R.string.plates_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.ink,
                )
                val subtitle = if (loadGrams != null) "$exerciseName, ${formatKg(loadGrams)}" else exerciseName
                Text(
                    text = numericDigits(subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.soft,
                )
            }

            if (loadGrams == null) {
                Text(
                    text = stringResource(R.string.plates_missing_load),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.soft,
                )
            } else {
                val result = platesFor(loadGrams, barGrams)
                val spoken = platesSpokenSentence(result)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics(mergeDescendants = true) { contentDescription = spoken },
                    verticalArrangement = Arrangement.spacedBy(Space.xs),
                ) {
                    val mainText = if (result.perSide.isEmpty()) {
                        stringResource(R.string.plates_only_bar)
                    } else {
                        stringResource(R.string.plates_each_side, platesListText(result.perSide))
                    }
                    Text(
                        text = numericDigits(mainText),
                        style = MaterialTheme.typography.headlineSmall,
                        color = colors.ink,
                    )
                    if (!result.exact) {
                        Text(
                            text = numericDigits(stringResource(R.string.plates_nearest, formatKg(result.totalGrams))),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.soft,
                        )
                    }
                }
            }

            NumberStepper(
                label = stringResource(R.string.plates_bar_label),
                valueText = formatKg(barGrams),
                onDecrease = { onBarGramsChange((barGrams - BAR_STEP_GRAMS).coerceAtLeast(0)) },
                onIncrease = { onBarGramsChange((barGrams + BAR_STEP_GRAMS).coerceAtMost(MAX_BAR_GRAMS)) },
                canDecrease = barGrams > 0,
                canIncrease = barGrams < MAX_BAR_GRAMS,
                buttonSize = 56.dp,
            )

            OrganizerOutlinedButton(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = Space.m)
                    .heightIn(min = 56.dp),
            ) {
                Text(stringResource(R.string.plates_close))
            }
        }
    }
}

private fun platesListText(perSide: List<Int>): String =
    perSide.joinToString(" + ") { formatKg(it).removeSuffix(" kg") } + " kg"

internal fun platesSpokenSentence(result: PlateResult): String {
    val base = if (result.perSide.isEmpty()) {
        "Só a barra"
    } else {
        val values = result.perSide.map { formatKg(it).removeSuffix(" kg") }
        val joined = when (values.size) {
            1 -> values.single()
            else -> values.dropLast(1).joinToString(", ") + " e " + values.last()
        }
        val unit = if (result.perSide.size == 1 && result.perSide.single() == 1_000) "quilo" else "quilos"
        "Cada lado: $joined $unit"
    }
    return if (result.exact) {
        base
    } else {
        val totalNumber = formatKg(result.totalGrams).removeSuffix(" kg")
        val unit = if (totalNumber == "1") "quilo" else "quilos"
        "$base, o mais próximo é $totalNumber $unit"
    }
}

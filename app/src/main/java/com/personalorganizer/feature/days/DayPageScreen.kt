package com.personalorganizer.feature.days

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.personalorganizer.R
import com.personalorganizer.domain.model.Answer
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.Category
import com.personalorganizer.feature.today.formatLongDate
import com.personalorganizer.ui.theme.organizerColors
import java.time.LocalDate
import com.personalorganizer.ui.theme.Space

@Composable
fun DayPageScreen(
    viewModel: DayPageViewModel,
    onEditCheckIn: (LocalDate) -> Unit,
    onNavigateDay: (LocalDate) -> Unit,
    onBack: () -> Unit = {},
    extraSections: @Composable ColumnScope.(LocalDate) -> Unit = {},
) {
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refresh()
    }
    val state by viewModel.state.collectAsState()
    DayPageContent(
        state = state,
        onEditCheckIn = onEditCheckIn,
        onNavigateDay = onNavigateDay,
        onSetPaused = viewModel::setPaused,
        onBack = onBack,
        extraSections = extraSections,
    )
}

@Composable
fun DayPageContent(
    state: DayPageUiState,
    onEditCheckIn: (LocalDate) -> Unit,
    onNavigateDay: (LocalDate) -> Unit,
    onSetPaused: (Boolean) -> Unit,
    onBack: () -> Unit = {},
    extraSections: @Composable ColumnScope.(LocalDate) -> Unit = {},
) {
    val longDate = formatLongDate(state.day, includeYear = state.day.year != state.today.year)
    val dateParts = longDate.split(", ", limit = 2)
    val weekdayLabel = dateParts.getOrElse(0) { longDate }
    val dayMonthLabel = dateParts.getOrElse(1) { "" }

    val backCd = stringResource(R.string.checkin_back)
    val prevDayCd = stringResource(R.string.day_page_prev_day_cd)
    val nextDayCd = stringResource(R.string.day_page_next_day_cd)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = Space.l),
    ) {
        Text(
            text = "←",
            fontSize = 22.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .semantics { contentDescription = backCd }
                .clickable(onClick = onBack)
                .padding(end = Space.m, bottom = Space.s),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "‹",
                fontSize = 28.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .semantics { contentDescription = prevDayCd }
                    .clickable { onNavigateDay(state.day.minusDays(1)) }
                    .padding(horizontal = Space.s, vertical = Space.xs),
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = weekdayLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (dayMonthLabel.isNotEmpty()) {
                    Text(
                        text = dayMonthLabel,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }
            Text(
                text = "›",
                fontSize = 28.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .semantics { contentDescription = nextDayCd }
                    .clickable { onNavigateDay(state.day.plusDays(1)) }
                    .padding(horizontal = Space.s, vertical = Space.xs),
            )
        }

        if (!state.isFuture) {
            Spacer(modifier = Modifier.height(18.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.day_page_checkin_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                if (state.canEdit) {
                    TextButton(onClick = { onEditCheckIn(state.day) }) {
                        Text(
                            text = if (state.completed) {
                                stringResource(R.string.day_page_edit)
                            } else {
                                stringResource(R.string.day_page_fill)
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            if (state.paused) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = Space.s, bottom = Space.s),
                ) {
                    Text(
                        text = stringResource(R.string.day_page_paused_label),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = Space.l, vertical = Space.s),
                    )
                }
            }

            val summaryEntry = state.rows.firstOrNull { (cat, ans) ->
                cat.catalogKey == "resumo" &&
                    ans != null &&
                    !ans.skipped &&
                    (ans.value as? AnswerValue.Text)?.text?.isNotBlank() == true
            }
            val summaryText = (summaryEntry?.second?.value as? AnswerValue.Text)?.text?.trim()
            val gridRows = if (summaryEntry != null) {
                state.rows.filterNot { (cat, _) -> cat.id == summaryEntry.first.id }
            } else {
                state.rows
            }

            if (gridRows.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    gridRows.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            pair.forEach { (category, answer) ->
                                AnswerTile(
                                    category = category,
                                    answer = answer,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (pair.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            } else if (summaryText == null && !state.paused) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.day_page_no_checkin),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (summaryText != null) {
                Spacer(modifier = Modifier.height(12.dp))
                SummaryQuote(text = summaryText)
            }

            if (state.canPause) {
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedButton(
                    onClick = { onSetPaused(!state.paused) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp),
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Text(
                        text = if (state.paused) {
                            stringResource(R.string.day_page_unpause)
                        } else {
                            stringResource(R.string.day_page_mark_pause)
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        extraSections(state.day)
    }
}

@Composable
private fun AnswerTile(
    category: Category,
    answer: Answer?,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(horizontal = Space.m, vertical = Space.s)) {
            Text(
                text = category.name,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = formatAnswer(category, answer),
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onBackground,
            )
            val note = formatAnswerNote(answer)
            if (note != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SummaryQuote(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight()
                .clip(MaterialTheme.shapes.small)
                .background(MaterialTheme.organizerColors.mood[3]),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(vertical = 2.dp),
        )
    }
}

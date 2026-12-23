package com.personalorganizer.feature.checkin

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalorganizer.AppContainer
import com.personalorganizer.R
import com.personalorganizer.data.catalog.Catalog
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.feature.checkin.questions.ChoiceQuestion
import com.personalorganizer.feature.checkin.questions.NumberQuestion
import com.personalorganizer.feature.checkin.questions.ScaleQuestion
import com.personalorganizer.feature.checkin.questions.TextQuestion
import com.personalorganizer.feature.checkin.questions.YesDetailQuestion
import com.personalorganizer.feature.checkin.questions.YesNoQuestion
import com.personalorganizer.ui.theme.organizerColors
import java.time.LocalDate
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.common.OrganizerIconButton

@Composable
fun CheckInScreen(
    day: LocalDate,
    container: AppContainer,
    onClose: () -> Unit,
) {
    val vm: CheckInViewModel = viewModel(
        key = "checkin_${day.toEpochDay()}",
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return CheckInViewModel(day = day, repo = container.checkIns) as T
            }
        },
    )
    val state by vm.state.collectAsState()

    LaunchedEffect(state.finished) {
        if (state.finished) {
            onClose()
        }
    }

    CheckInContent(
        state = state,
        onAnswer = vm::answer,
        onSkip = vm::skip,
        onNext = vm::next,
        onBack = vm::back,
        onClose = onClose,
        onComplete = vm::complete,
    )
}

@Composable
fun CheckInContent(
    state: CheckInUiState,
    onAnswer: (AnswerValue) -> Unit,
    onSkip: () -> Unit,
    onNext: () -> Unit,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onComplete: () -> Unit,
) {
    val category = state.questions.getOrNull(state.index)
    val total = state.questions.size
    val isLast = total > 0 && state.index == total - 1

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        // Top bar: ✕ on first question, ← on others, segmented progress bar, "N de M"
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OrganizerIconButton(
                icon = if (state.index == 0) OrganizerIcons.Close else OrganizerIcons.Back,
                contentDescription = stringResource(if (state.index == 0) R.string.checkin_close else R.string.checkin_back),
                onClick = if (state.index == 0) onClose else onBack,
            )
            if (total > 0) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    repeat(total) { i ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(5.dp)
                                .clip(MaterialTheme.shapes.small)
                                .background(
                                    if (i <= state.index) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outline,
                                ),
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.step_of, state.index + 1, total),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (category == null) {
            Spacer(modifier = Modifier.weight(1f))
            return@Column
        }

        Spacer(modifier = Modifier.height(22.dp))

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                text = category.prompt,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(modifier = Modifier.height(20.dp))

            val accent = MaterialTheme.organizerColors.category[category.colorIndex.coerceIn(0, MaterialTheme.organizerColors.category.lastIndex)]
            val answer = state.answers[category.id]
            val value = answer?.value

            when (val config = category.config) {
                CategoryConfig.YesNo -> YesNoQuestion(
                    emoji = category.emoji,
                    accentColor = accent,
                    currentValue = value as? AnswerValue.YesNo,
                    onAnswer = onAnswer,
                    categoryId = category.id,
                    noteLabel = Catalog.noteLabelFor(category.catalogKey),
                )
                is CategoryConfig.Number -> NumberQuestion(
                    categoryId = category.id,
                    config = config,
                    accentColor = accent,
                    currentValue = value as? AnswerValue.Number,
                    onAnswer = onAnswer,
                )
                is CategoryConfig.Scale -> ScaleQuestion(
                    config = config,
                    currentValue = value as? AnswerValue.Scale,
                    onAnswer = onAnswer,
                )
                is CategoryConfig.Text -> TextQuestion(
                    categoryId = category.id,
                    config = config,
                    currentValue = value as? AnswerValue.Text,
                    onAnswer = onAnswer,
                )
                is CategoryConfig.Choice -> ChoiceQuestion(
                    config = config,
                    accentColor = accent,
                    currentValue = value as? AnswerValue.Choice,
                    onAnswer = onAnswer,
                )
                is CategoryConfig.YesDetail -> YesDetailQuestion(
                    config = config,
                    accentColor = accent,
                    currentValue = value as? AnswerValue.YesDetail,
                    onAnswer = onAnswer,
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Space.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = onSkip,
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp),
                shape = RoundedCornerShape(16.dp),
            ) {
                Text(
                    text = stringResource(R.string.checkin_skip),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (isLast) {
                Button(
                    onClick = onComplete,
                    modifier = Modifier
                        .weight(2f)
                        .height(50.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) {
                    Text(
                        text = stringResource(R.string.checkin_complete),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            } else if (category.config !is CategoryConfig.Scale) {
                Button(
                    onClick = onNext,
                    modifier = Modifier
                        .weight(2f)
                        .height(50.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) {
                    Text(
                        text = stringResource(R.string.checkin_next),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

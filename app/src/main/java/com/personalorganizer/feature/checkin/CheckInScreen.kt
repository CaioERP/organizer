package com.personalorganizer.feature.checkin

import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import com.personalorganizer.ui.common.ScreenTitle
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalorganizer.AppContainer
import com.personalorganizer.R
import com.personalorganizer.data.catalog.Catalog
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.Category
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.domain.model.isAnswered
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
import com.personalorganizer.ui.common.rememberConfirmHaptic
import com.personalorganizer.ui.theme.Motion

@Composable
fun CheckInScreen(
    day: LocalDate,
    container: AppContainer,
    onClose: () -> Unit,
    onAddNote: () -> Unit = onClose,
) {
    val vm: CheckInViewModel = viewModel(
        key = "checkin_${day.toEpochDay()}",
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return CheckInViewModel(day = day, repo = container.checkIns, streaks = container.streaks) as T
            }
        },
    )
    val state by vm.state.collectAsState()

    val summary = state.doneSummary
    if (summary != null) {
        CheckInDoneContent(summary = summary, onAddNote = onAddNote, onClose = onClose, dayKey = day.toEpochDay())
    } else {
        CheckInContent(
            state = state,
            onAnswer = vm::answer,
            onClearAnswer = vm::clearAnswer,
            onSkip = vm::skip,
            onNext = vm::next,
            onBack = vm::back,
            onClose = onClose,
            onComplete = vm::complete,
        )
    }
}

@Composable
fun CheckInContent(
    state: CheckInUiState,
    onAnswer: (Long, AnswerValue) -> Unit,
    onClearAnswer: (Long) -> Unit,
    onSkip: () -> Unit,
    onNext: () -> Unit,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onComplete: () -> Unit,
) {
    val category = state.questions.getOrNull(state.index)
    val total = state.questions.size
    val isLast = total > 0 && state.index == total - 1
    val confirmHaptic = rememberConfirmHaptic()

    BackHandler(enabled = state.index > 0, onBack = onBack)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = Space.screen, vertical = Space.l),
    ) {
        // Top bar: Close on first question, Back on others, segmented progress bar (N de M só na semântica)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            OrganizerIconButton(
                icon = if (state.index == 0) OrganizerIcons.Close else OrganizerIcons.Back,
                contentDescription = stringResource(if (state.index == 0) R.string.checkin_close else R.string.checkin_back),
                onClick = if (state.index == 0) onClose else onBack,
            )
            if (total > 0) {
                val progressDescription = stringResource(R.string.checkin_progress_cd, state.index + 1, total)
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .semantics { contentDescription = progressDescription },
                    horizontalArrangement = Arrangement.spacedBy(Space.xs),
                ) {
                    repeat(total) { i ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(Space.xs)
                                .clip(MaterialTheme.shapes.small)
                                .background(
                                    if (i <= state.index) MaterialTheme.organizerColors.action
                                    else MaterialTheme.organizerColors.line,
                                ),
                        )
                    }
                }
            }
        }

        if (category == null) {
            Spacer(modifier = Modifier.weight(1f))
            return@Column
        }

        Spacer(modifier = Modifier.height(Space.xl))

        val slidePx = with(LocalDensity.current) { Space.xl.roundToPx() }
        AnimatedContent(
            targetState = state.index,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            transitionSpec = {
                val direction = if (targetState >= initialState) 1 else -1
                (
                    slideInHorizontally(Motion.tween(Motion.MEDIUM)) { direction * slidePx } +
                        fadeIn(Motion.tween(Motion.MEDIUM))
                    ) togetherWith (
                    slideOutHorizontally(Motion.tween(Motion.MEDIUM)) { -direction * slidePx } +
                        fadeOut(Motion.tween(Motion.MEDIUM))
                    )
            },
            label = "checkinStep",
        ) { stepIndex ->
            val step = state.questions.getOrNull(stepIndex)
            if (step != null) {
                CheckInStep(category = step, state = state, onAnswer = onAnswer, onClearAnswer = onClearAnswer)
            }
        }

        Spacer(modifier = Modifier.height(Space.l))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Space.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                onClick = onSkip,
                modifier = Modifier
                    .weight(1f)
                    .height(56.dp),
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.5.dp, MaterialTheme.organizerColors.outline),
            ) {
                Text(
                    text = stringResource(R.string.checkin_skip),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }

            if (isLast) {
                Button(
                    onClick = {
                        confirmHaptic()
                        onComplete()
                    },
                    modifier = Modifier
                        .weight(2f)
                        .height(56.dp),
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.organizerColors.action,
                        contentColor = MaterialTheme.organizerColors.onAction,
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
                    enabled = state.answers[category.id].isAnswered(),
                    modifier = Modifier
                        .weight(2f)
                        .height(56.dp),
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.organizerColors.action,
                        contentColor = MaterialTheme.organizerColors.onAction,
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

@Composable
private fun CheckInStep(
    category: Category,
    state: CheckInUiState,
    onAnswer: (Long, AnswerValue) -> Unit,
    onClearAnswer: (Long) -> Unit,
) {
    // Presos à pergunta desta página: durante a animação a que está saindo ainda pode emitir eventos,
    // e eles não podem cair na pergunta seguinte.
    val answerThis: (AnswerValue) -> Unit = { onAnswer(category.id, it) }
    val clearThis: () -> Unit = { onClearAnswer(category.id) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
            if (category.emoji.isNotBlank()) {
                Text(text = category.emoji, fontSize = 32.sp)
                Spacer(modifier = Modifier.height(Space.s))
            }
            ScreenTitle(
                text = category.prompt,
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            Spacer(modifier = Modifier.height(Space.xl))

            val accent = MaterialTheme.organizerColors.category[category.colorIndex.coerceIn(0, MaterialTheme.organizerColors.category.lastIndex)]
            val answer = state.answers[category.id]
            val value = answer?.value

            when (val config = category.config) {
                CategoryConfig.YesNo -> YesNoQuestion(
                    currentValue = value as? AnswerValue.YesNo,
                    onAnswer = answerThis,
                    categoryId = category.id,
                    noteLabel = Catalog.noteLabelFor(category.catalogKey),
                )
                is CategoryConfig.Number -> NumberQuestion(
                    categoryId = category.id,
                    question = category.prompt,
                    config = config,
                    currentValue = value as? AnswerValue.Number,
                    onAnswer = answerThis,
                    onClear = clearThis,
                    recentValues = state.recentNumbers[category.id].orEmpty(),
                )
                is CategoryConfig.Scale -> ScaleQuestion(
                    config = config,
                    currentValue = value as? AnswerValue.Scale,
                    onAnswer = answerThis,
                )
                is CategoryConfig.Text -> TextQuestion(
                    categoryId = category.id,
                    config = config,
                    currentValue = value as? AnswerValue.Text,
                    onAnswer = answerThis,
                )
                is CategoryConfig.Choice -> ChoiceQuestion(
                    config = config,
                    accentColor = accent,
                    currentValue = value as? AnswerValue.Choice,
                    onAnswer = answerThis,
                )
                is CategoryConfig.YesDetail -> YesDetailQuestion(
                    config = config,
                    accentColor = accent,
                    currentValue = value as? AnswerValue.YesDetail,
                    onAnswer = answerThis,
                )
            }
    }
}

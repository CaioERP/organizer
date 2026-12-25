package com.personalorganizer.feature.training.session

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.personalorganizer.R
import com.personalorganizer.core.workout.RestTimer
import com.personalorganizer.core.workout.TimerKind
import com.personalorganizer.core.workout.TimerRun
import com.personalorganizer.core.workout.TimerState
import com.personalorganizer.core.workout.currentRun
import com.personalorganizer.domain.workout.RecordKind
import com.personalorganizer.ui.common.OrganizerOutlinedButton
import com.personalorganizer.ui.common.StepButton
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.Motion
import com.personalorganizer.ui.theme.OrganizerTextStyles
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.organizerColors
import kotlinx.coroutines.delay

/**
 * Série por tempo (prancha). Antes de começar, permite ajustar o alvo de 5 em 5 s e iniciar a contagem ou marcar
 * "Já fiz"; durante a contagem, mostra o tempo em `numericLarge` (lido pelo TalkBack só ao focar) e "Parar".
 */
@Composable
internal fun TimedSetEditor(
    setId: Long,
    sessionId: Long,
    title: String,
    targetSeconds: Int,
    confirmed: Boolean,
    record: RecordKind?,
    timer: RestTimer,
    actions: SessionActions,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.organizerColors
    val timerState by timer.state.collectAsState()
    val activeRun = timerState.currentRun
        ?.takeIf { it.sessionId == sessionId && it.kind == TimerKind.SET && it.setId == setId && !confirmed }
    val reduceMotion = rememberReduceMotion()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.selectedBg)
            .padding(horizontal = Space.s, vertical = Space.m),
        verticalArrangement = Arrangement.spacedBy(Space.s),
    ) {
        SetEditorHeader(
            title = title,
            record = record,
            onRemove = { actions.onRemove(setId) },
        )

        AnimatedContent(
            targetState = activeRun,
            contentKey = { it?.token },
            transitionSpec = {
                if (reduceMotion) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    fadeIn(Motion.tween(Motion.SHORT)) togetherWith fadeOut(Motion.tween(Motion.SHORT))
                }
            },
            label = "timed_set_editor",
        ) { run ->
            if (run != null) {
                CountingContent(
                    timer = timer,
                    run = run,
                    onStop = { actions.onStopTimedSet(setId) },
                )
            } else {
                IdleContent(
                    targetSeconds = targetSeconds,
                    confirmed = confirmed,
                    onStep = { up -> actions.onStepTime(setId, up) },
                    onStart = { actions.onStartTimedSet(setId) },
                    onAlreadyDone = { actions.onConfirm(setId) },
                    onDoneEditing = { actions.onDone(setId) },
                )
            }
        }
    }
}

@Composable
private fun CountingContent(
    timer: RestTimer,
    run: TimerRun,
    onStop: () -> Unit,
) {
    val colors = MaterialTheme.organizerColors
    val owner = LocalLifecycleOwner.current
    var remainingMs by remember(run) { mutableLongStateOf(timer.remainingMs(run)) }
    LaunchedEffect(run, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                remainingMs = timer.remainingMs(run)
                if (remainingMs <= 0) break
                delay((remainingMs - 1) % 1_000 + 1)
            }
        }
    }
    val seconds = ((remainingMs + 999) / 1_000).toInt()
    val display = if (seconds >= 3_600) stopwatchClockText(seconds) else clockText(seconds)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Space.m),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = Space.s)
                .focusable()
                .semantics { contentDescription = spokenDuration(seconds) },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = display,
                style = OrganizerTextStyles.numericLarge.copy(color = colors.ink, textAlign = TextAlign.Center),
            )
        }
        Button(
            onClick = onStop,
            shape = MaterialTheme.shapes.medium,
            colors = ButtonDefaults.buttonColors(containerColor = colors.action, contentColor = colors.onAction),
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        ) {
            Text(stringResource(R.string.rest_timer_stop))
        }
    }
}

@Composable
private fun IdleContent(
    targetSeconds: Int,
    confirmed: Boolean,
    onStep: (up: Boolean) -> Unit,
    onStart: () -> Unit,
    onAlreadyDone: () -> Unit,
    onDoneEditing: () -> Unit,
) {
    val colors = MaterialTheme.organizerColors
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Space.s),
    ) {
        TargetRow(
            seconds = targetSeconds,
            onStep = onStep,
        )
        if (confirmed) {
            Button(
                onClick = onDoneEditing,
                shape = MaterialTheme.shapes.medium,
                colors = ButtonDefaults.buttonColors(containerColor = colors.action, contentColor = colors.onAction),
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) {
                Text(stringResource(R.string.session_done_editing))
            }
        } else {
            Button(
                onClick = onStart,
                shape = MaterialTheme.shapes.medium,
                colors = ButtonDefaults.buttonColors(containerColor = colors.action, contentColor = colors.onAction),
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) {
                Text(numericDigits(stringResource(R.string.session_start_timed, timedTargetText(targetSeconds))))
            }
            OrganizerOutlinedButton(
                onClick = onAlreadyDone,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) {
                Text(stringResource(R.string.session_already_done))
            }
        }
    }
}

@Composable
internal fun TimedTargetRow(
    seconds: Int,
    onStep: (up: Boolean) -> Unit,
    spokenNameOverride: String? = null,
    enabled: Boolean = true,
) {
    TargetRow(seconds = seconds, onStep = onStep, spokenNameOverride = spokenNameOverride, enabled = enabled)
}

@Composable
private fun TargetRow(
    seconds: Int,
    onStep: (up: Boolean) -> Unit,
    spokenNameOverride: String? = null,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.organizerColors
    val fontScale = LocalDensity.current.fontScale
    val numberStyle = if (fontScale >= 1.5f) {
        MaterialTheme.typography.headlineLarge
    } else {
        MaterialTheme.typography.displayMedium
    }.merge(OrganizerTextStyles.numeric).copy(color = colors.ink, textAlign = TextAlign.Center)
    val label = stringResource(R.string.session_time_label)
    val spokenName = spokenNameOverride ?: stringResource(R.string.session_time_spoken)
    var announce by remember { mutableStateOf(false) }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val labelAbove = fontScale >= 1.3f || maxWidth < 300.dp
        val labelText = @Composable { mod: Modifier ->
            Text(text = label, style = MaterialTheme.typography.labelLarge, color = colors.ink, modifier = mod)
        }
        Column {
            if (labelAbove) labelText(Modifier.padding(horizontal = Space.s))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (!labelAbove) labelText(Modifier.padding(start = Space.s).widthIn(min = 48.dp))
                StepButton(
                    icon = OrganizerIcons.Minus,
                    description = stringResource(R.string.stepper_decrease, spokenName),
                    onClick = {
                        announce = true
                        onStep(false)
                    },
                    enabled = enabled && seconds > MIN_TIME_SECONDS,
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp)
                        .padding(horizontal = Space.xs)
                        .semantics {
                            contentDescription = "$spokenName, ${spokenDuration(seconds)}"
                            if (announce) liveRegion = LiveRegionMode.Polite
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = numericDigits(timedTargetText(seconds)),
                        style = numberStyle,
                    )
                }
                StepButton(
                    icon = OrganizerIcons.Add,
                    description = stringResource(R.string.stepper_increase, spokenName),
                    onClick = {
                        announce = true
                        onStep(true)
                    },
                    enabled = enabled && seconds < MAX_TIME_SECONDS,
                )
            }
        }
    }
}

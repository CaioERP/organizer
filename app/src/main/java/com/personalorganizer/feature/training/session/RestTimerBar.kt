package com.personalorganizer.feature.training.session

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.personalorganizer.R
import com.personalorganizer.core.workout.ENDED_STALE_MS
import com.personalorganizer.core.workout.RestTimer
import com.personalorganizer.core.workout.TimerKind
import com.personalorganizer.core.workout.TimerRun
import com.personalorganizer.core.workout.TimerState
import com.personalorganizer.core.workout.currentRun
import com.personalorganizer.ui.theme.OrganizerTextStyles
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.contentColorOn
import com.personalorganizer.ui.theme.organizerColors
import kotlinx.coroutines.delay

/**
 * A barra do descanso deste treino. Some quando não há descanso; o anúncio para o TalkBack (início e fim, nunca
 * a contagem) continua composto, senão a troca de texto não é lida.
 */
@Composable
fun RestTimerBar(
    timer: RestTimer,
    sessionId: Long,
    imeVisible: Boolean,
    modifier: Modifier = Modifier,
) {
    val state by timer.state.collectAsState()
    val run = state.currentRun?.takeIf { it.sessionId == sessionId && it.kind == TimerKind.REST }
    val ended = run != null && state is TimerState.Ended
    val owner = LocalLifecycleOwner.current

    LaunchedEffect(run, ended, owner) {
        if (!ended) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val left = (ENDED_STALE_MS - timer.overdueMs(run)).coerceAtLeast(0L)
            if (left > 0) delay(left)
            if (timer.state.value.currentRun?.token == run.token) timer.clear()
        }
    }

    // Só o começo de cada contagem: "+15 s" não anuncia de novo.
    val startSeconds = remember(run?.token) { run?.totalSeconds }
    val announcement = when {
        ended -> stringResource(R.string.rest_timer_next_set)
        startSeconds != null && run != null -> stringResource(R.string.rest_timer_started, spokenRest(startSeconds))
        else -> ""
    }

    Column(modifier.fillMaxWidth()) {
        Box(
            Modifier
                .size(1.dp)
                .semantics {
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = announcement
                },
        )
        if (run != null) {
            Bar(timer = timer, run = run, ended = ended, imeVisible = imeVisible)
        }
    }
}

@Composable
private fun Bar(timer: RestTimer, run: TimerRun, ended: Boolean, imeVisible: Boolean) {
    val highlight = MaterialTheme.organizerColors.highlight
    val content = contentColorOn(highlight)
    val fontScale = LocalDensity.current.fontScale

    Surface(
        color = highlight,
        contentColor = content,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().padding(Space.s),
    ) {
        BoxWithConstraints(Modifier.padding(Space.s)) {
            val stacked = !imeVisible && (fontScale >= 1.3f || maxWidth < 320.dp)
            val title: @Composable (Modifier) -> Unit = { modifier ->
                if (ended) {
                    Text(
                        text = stringResource(R.string.rest_timer_next_set),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = modifier.padding(horizontal = Space.s),
                    )
                } else {
                    Countdown(timer, run, showLabel = !imeVisible, modifier = modifier.padding(horizontal = Space.s))
                }
            }
            val buttons: @Composable (Modifier) -> Unit = { modifier ->
                if (ended) {
                    BarButton(stringResource(R.string.rest_timer_close), timer::clear, modifier)
                } else {
                    if (!imeVisible) {
                        BarButton(stringResource(R.string.rest_timer_add), { timer.addSeconds(15) }, modifier)
                    }
                    BarButton(stringResource(R.string.rest_timer_skip), timer::clear, modifier)
                }
            }
            if (stacked) {
                Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                    title(Modifier)
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) { buttons(Modifier.weight(1f)) }
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Space.s),
                ) {
                    title(Modifier.weight(1f))
                    buttons(Modifier)
                }
            }
        }
    }
}

/** O tempo que falta, tirado do prazo do [timer] a cada segundo enquanto a tela está visível. */
@Composable
private fun Countdown(timer: RestTimer, run: TimerRun, showLabel: Boolean, modifier: Modifier = Modifier) {
    val owner = LocalLifecycleOwner.current
    var remainingMs by remember(run) { mutableLongStateOf(timer.remainingMs(run)) }
    LaunchedEffect(run, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                remainingMs = timer.remainingMs(run)
                if (remainingMs <= 0) break
                // Até a próxima virada de segundo.
                delay((remainingMs - 1) % 1_000 + 1)
            }
        }
    }
    val seconds = ((remainingMs + 999) / 1_000).toInt()
    val label = stringResource(R.string.rest_timer_rest)
    val spoken = "$label, ${spokenDuration(seconds)}"

    Column(modifier.semantics(mergeDescendants = true) { contentDescription = spoken }) {
        if (showLabel) Text(text = label, style = MaterialTheme.typography.labelLarge)
        Text(
            text = clockText(seconds),
            style = MaterialTheme.typography.headlineLarge.merge(OrganizerTextStyles.numeric),
        )
    }
}

@Composable
private fun BarButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val content = contentColorOn(MaterialTheme.organizerColors.highlight)
    OutlinedButton(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = content),
        border = BorderStroke(1.5.dp, content),
        modifier = modifier.heightIn(min = 56.dp),
    ) {
        Text(text)
    }
}

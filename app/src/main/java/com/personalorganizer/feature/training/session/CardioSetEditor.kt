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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.personalorganizer.R
import com.personalorganizer.domain.workout.MAX_STOPWATCH_SECONDS
import com.personalorganizer.domain.workout.RecordKind
import com.personalorganizer.domain.workout.stopwatchElapsedSeconds
import com.personalorganizer.ui.common.OrganizerOutlinedButton
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.Motion
import com.personalorganizer.ui.theme.OrganizerTextStyles
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.organizerColors
import kotlinx.coroutines.delay

internal data class CardioEditorValues(
    val minutes: String,
    val seconds: String,
    val distance: String,
)

/**
 * Série de cardio: minutos e segundos separados, distância em km (vírgula ou ponto, até 2 casas) e cronômetro
 * progressivo guardado no banco sem serviço nem notificação.
 */
@Composable
internal fun CardioSetEditor(
    setId: Long,
    title: String,
    values: CardioEditorValues,
    stopwatchStartedAt: Long?,
    nowMillis: () -> Long,
    confirmed: Boolean,
    record: RecordKind?,
    error: FieldErrorKind?,
    focus: FieldErrorKind?,
    actions: SessionActions,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.organizerColors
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
            targetState = stopwatchStartedAt,
            transitionSpec = {
                if (reduceMotion) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    fadeIn(Motion.tween(Motion.SHORT)) togetherWith fadeOut(Motion.tween(Motion.SHORT))
                }
            },
            label = "cardio_stopwatch",
        ) { startedAt ->
            if (startedAt != null) {
                StopwatchSection(
                    startedAt = startedAt,
                    nowMillis = nowMillis,
                    onStop = { actions.onStopStopwatch(setId) },
                )
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(Space.s),
                ) {
                    CardioTimeFields(
                        minutes = values.minutes,
                        seconds = values.seconds,
                        error = error,
                        focus = focus,
                        minutesTag = "session-cardio-minutes",
                        secondsTag = "session-cardio-seconds",
                        onFocusHandled = actions.onFocusHandled,
                        onMinutesChange = { actions.onMinutesChange(setId, it) },
                        onSecondsChange = { actions.onSecondsChange(setId, it) },
                        onBlur = { actions.onCommit(setId) },
                    )

                    if (!confirmed) {
                        OrganizerOutlinedButton(
                            onClick = { actions.onStartStopwatch(setId) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                        ) {
                            Icon(OrganizerIcons.Stopwatch, contentDescription = null)
                            Spacer(Modifier.width(Space.s))
                            Text(stringResource(R.string.session_cardio_use_stopwatch))
                        }
                    }
                }
            }
        }

        CardioDistanceField(
            distance = values.distance,
            error = error,
            focus = focus,
            testTag = "session-cardio-distance",
            onFocusHandled = actions.onFocusHandled,
            onDistanceChange = { actions.onDistanceChange(setId, it) },
            onBlur = { actions.onCommit(setId) },
        )

        if (error != null) {
            Text(
                text = errorText(error),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.alert,
                modifier = Modifier.padding(horizontal = Space.s).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }

        Button(
            onClick = { if (confirmed) actions.onDone(setId) else actions.onConfirm(setId) },
            shape = MaterialTheme.shapes.medium,
            colors = ButtonDefaults.buttonColors(containerColor = colors.action, contentColor = colors.onAction),
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        ) {
            Text(stringResource(if (confirmed) R.string.session_done_editing else R.string.session_cardio_confirm))
        }
    }
}

@Composable
private fun StopwatchSection(
    startedAt: Long,
    nowMillis: () -> Long,
    onStop: () -> Unit,
) {
    val colors = MaterialTheme.organizerColors
    val owner = LocalLifecycleOwner.current
    var elapsedSeconds by remember(startedAt) {
        mutableIntStateOf(stopwatchElapsedSeconds(startedAt, nowMillis()))
    }
    LaunchedEffect(startedAt, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val rawMs = (nowMillis() - startedAt).coerceAtLeast(0L)
                elapsedSeconds = stopwatchElapsedSeconds(startedAt, nowMillis())
                if (elapsedSeconds >= MAX_STOPWATCH_SECONDS) break
                delay(1_000 - rawMs % 1_000)
            }
        }
    }
    val clock = stopwatchClockText(elapsedSeconds)
    val fontScale = LocalDensity.current.fontScale
    val clockStyle = if (fontScale >= 1.5f && clock.length > 5) {
        MaterialTheme.typography.headlineLarge
    } else {
        OrganizerTextStyles.numericLarge
    }.merge(OrganizerTextStyles.numeric).copy(color = colors.ink)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Space.s),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val cd = stringResource(R.string.session_cardio_stopwatch_cd, spokenDuration(elapsedSeconds))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = Space.xs)
                .focusable()
                .semantics(mergeDescendants = true) { contentDescription = cd },
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(OrganizerIcons.Stopwatch, contentDescription = null, tint = colors.ink)
            Spacer(Modifier.width(Space.s))
            Text(text = clock, style = clockStyle)
        }
        OrganizerOutlinedButton(
            onClick = onStop,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        ) {
            Text(stringResource(R.string.rest_timer_stop))
        }
    }
}

@Composable
internal fun CardioTimeFields(
    minutes: String,
    seconds: String,
    error: FieldErrorKind?,
    focus: FieldErrorKind?,
    minutesTag: String,
    secondsTag: String,
    onFocusHandled: () -> Unit,
    onMinutesChange: (String) -> Unit,
    onSecondsChange: (String) -> Unit,
    onBlur: () -> Unit,
    enabled: Boolean = true,
) {
    val fontScale = LocalDensity.current.fontScale
    val minutesField = @Composable { fieldMod: Modifier ->
        CardioField(
            text = minutes,
            label = stringResource(R.string.session_cardio_minutes),
            description = minutesFieldDescription(minutes),
            isError = error == FieldErrorKind.MISSING_CARDIO || error == FieldErrorKind.CARDIO_TIME_RANGE,
            maxLength = CARDIO_MINUTES_LENGTH,
            keyboardType = KeyboardType.Number,
            imeAction = ImeAction.Next,
            allowed = Char::isDigit,
            testTag = minutesTag,
            focus = focus == FieldErrorKind.MISSING_CARDIO || focus == FieldErrorKind.CARDIO_TIME_RANGE,
            onFocused = onFocusHandled,
            onChange = onMinutesChange,
            onBlur = onBlur,
            placeholder = if (minutes.isNotEmpty()) "00" else null,
            modifier = fieldMod,
            enabled = enabled,
        )
    }
    val secondsField = @Composable { fieldMod: Modifier ->
        CardioField(
            text = seconds,
            label = stringResource(R.string.session_cardio_seconds),
            description = secondsFieldDescription(seconds),
            isError = error == FieldErrorKind.MISSING_CARDIO || error == FieldErrorKind.CARDIO_SECONDS_RANGE,
            maxLength = CARDIO_SECONDS_LENGTH,
            keyboardType = KeyboardType.Number,
            imeAction = ImeAction.Next,
            allowed = Char::isDigit,
            testTag = secondsTag,
            focus = focus == FieldErrorKind.CARDIO_SECONDS_RANGE,
            onFocused = onFocusHandled,
            onChange = onSecondsChange,
            onBlur = onBlur,
            placeholder = if (minutes.isNotEmpty()) "00" else null,
            modifier = fieldMod,
            enabled = enabled,
        )
    }
    if (fontScale >= 1.5f) {
        minutesField(Modifier.fillMaxWidth())
        secondsField(Modifier.fillMaxWidth())
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Space.s),
        ) {
            minutesField(Modifier.weight(1f))
            secondsField(Modifier.weight(1f))
        }
    }
}

@Composable
internal fun CardioDistanceField(
    distance: String,
    error: FieldErrorKind?,
    focus: FieldErrorKind?,
    testTag: String,
    onFocusHandled: () -> Unit,
    onDistanceChange: (String) -> Unit,
    onBlur: () -> Unit,
    enabled: Boolean = true,
) {
    CardioField(
        text = distance,
        label = stringResource(R.string.session_cardio_distance),
        description = distanceFieldDescription(distance),
        isError = error == FieldErrorKind.MISSING_CARDIO || error == FieldErrorKind.DISTANCE_RANGE,
        errorMessage = error
            ?.takeIf { it == FieldErrorKind.MISSING_CARDIO || it == FieldErrorKind.DISTANCE_RANGE }
            ?.let { errorText(it) },
        maxLength = DISTANCE_LENGTH,
        keyboardType = KeyboardType.Decimal,
        imeAction = ImeAction.Done,
        allowed = { it.isDigit() || it == ',' || it == '.' },
        transform = ::filterDistanceInput,
        testTag = testTag,
        focus = focus == FieldErrorKind.DISTANCE_RANGE,
        onFocused = onFocusHandled,
        onChange = onDistanceChange,
        onBlur = onBlur,
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
    )
}

@Composable
private fun CardioField(
    text: String,
    label: String,
    description: String,
    isError: Boolean,
    maxLength: Int,
    keyboardType: KeyboardType,
    imeAction: ImeAction,
    allowed: (Char) -> Boolean,
    testTag: String,
    focus: Boolean,
    onFocused: () -> Unit,
    onChange: (String) -> Unit,
    onBlur: () -> Unit,
    modifier: Modifier = Modifier,
    errorMessage: String? = null,
    placeholder: String? = null,
    transform: ((String) -> String)? = null,
    enabled: Boolean = true,
) {
    val focusManager = LocalFocusManager.current
    val requester = remember { FocusRequester() }
    var value by remember { mutableStateOf(TextFieldValue(text)) }
    var seen by remember { mutableStateOf(text) }
    var focused by remember { mutableStateOf(false) }

    if (text != seen) {
        seen = text
        if (text != value.text) {
            value = TextFieldValue(
                text = text,
                selection = if (focused) TextRange(0, text.length) else TextRange(text.length),
            )
        }
    }
    LaunchedEffect(focused) {
        if (focused) value = value.copy(selection = TextRange(0, value.text.length))
    }
    LaunchedEffect(focus) {
        if (focus) {
            requester.requestFocus()
            onFocused()
        }
    }

    OutlinedTextField(
        value = value,
        onValueChange = onValueChange@{ new ->
            val filtered = transform?.invoke(new.text) ?: new.text.filter(allowed)
            if (filtered.length > maxLength && filtered.length > value.text.length) return@onValueChange
            val changed = filtered != value.text
            value = if (filtered == new.text) new else TextFieldValue(filtered, TextRange(filtered.length))
            if (changed) onChange(filtered)
        },
        enabled = enabled,
        label = { Text(label) },
        placeholder = placeholder?.let { hint -> { Text(hint, color = MaterialTheme.organizerColors.soft) } },
        textStyle = MaterialTheme.typography.titleLarge.merge(OrganizerTextStyles.numeric),
        singleLine = true,
        isError = isError,
        shape = MaterialTheme.shapes.medium,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        modifier = modifier
            .heightIn(min = 56.dp)
            .testTag(testTag)
            .focusRequester(requester)
            .onFocusChanged {
                if (focused && !it.isFocused) onBlur()
                focused = it.isFocused
            }
            .semantics {
                contentDescription = description
                if (errorMessage != null) error(errorMessage)
            },
    )
}

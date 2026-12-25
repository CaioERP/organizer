package com.personalorganizer.feature.training.session

import android.animation.ValueAnimator
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.personalorganizer.R
import com.personalorganizer.domain.workout.RecordKind
import com.personalorganizer.ui.common.OrganizerIconButton
import com.personalorganizer.ui.common.StepButton
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.OrganizerTextStyles
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.organizerColors

/** Os valores que a série aberta mostra: o que está sendo digitado ou o que está no banco. */
internal data class EditorValues(
    /** Null quando o exercício não mostra o campo de carga (peso do corpo sem carga). */
    val load: String?,
    val reps: String,
)

/**
 * A série aberta, para usar em pé e com uma mão. Cada tipo de exercício monta a sua área entre o título e o
 * botão; o tempo e o cardio entram aqui.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ActiveSetEditor(
    setId: Long,
    sessionExerciseId: Long,
    title: String,
    values: EditorValues,
    confirmed: Boolean,
    record: RecordKind?,
    error: FieldErrorKind?,
    focus: FieldErrorKind?,
    actions: SessionActions,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.organizerColors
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

        if (values.load != null) {
            ValueRow(
                label = stringResource(R.string.session_load),
                spokenName = stringResource(R.string.session_load_spoken),
                text = values.load,
                unit = stringResource(R.string.session_kg),
                description = loadFieldDescription(values.load),
                errorMessage = error
                    ?.takeIf { it == FieldErrorKind.MISSING_LOAD || it == FieldErrorKind.LOAD_RANGE }
                    ?.let { errorText(it) },
                maxLength = LOAD_LENGTH,
                keyboardType = KeyboardType.Decimal,
                allowed = { it.isDigit() || it == ',' || it == '.' },
                testTag = "session-load",
                focus = focus == FieldErrorKind.MISSING_LOAD || focus == FieldErrorKind.LOAD_RANGE,
                onFocused = actions.onFocusHandled,
                onChange = { actions.onLoadChange(setId, it) },
                onStep = { actions.onStepLoad(setId, it) },
                onBlur = { actions.onCommit(setId) },
            )
        }
        ValueRow(
            label = stringResource(R.string.session_reps),
            spokenName = stringResource(R.string.session_reps_spoken),
            text = values.reps,
            unit = null,
            description = repsFieldDescription(values.reps),
            errorMessage = error?.takeIf { it == FieldErrorKind.MISSING_REPS }?.let { errorText(it) },
            maxLength = REPS_LENGTH,
            keyboardType = KeyboardType.Number,
            allowed = Char::isDigit,
            testTag = "session-reps",
            focus = focus == FieldErrorKind.MISSING_REPS,
            onFocused = actions.onFocusHandled,
            onChange = { actions.onRepsChange(setId, it) },
            onStep = { actions.onStepReps(setId, it) },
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
        if (values.load == null) {
            TextButton(onClick = { actions.onShowLoad(sessionExerciseId) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.session_add_load))
            }
        }

        Button(
            onClick = { if (confirmed) actions.onDone(setId) else actions.onConfirm(setId) },
            shape = MaterialTheme.shapes.medium,
            colors = ButtonDefaults.buttonColors(containerColor = colors.action, contentColor = colors.onAction),
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        ) {
            Text(stringResource(if (confirmed) R.string.session_done_editing else R.string.session_confirm))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SetEditorHeader(
    title: String,
    record: RecordKind?,
    onRemove: () -> Unit,
    /** Só o editor do histórico diz a qual exercício e série o botão pertence; o treino em andamento mantém o texto fixo. */
    removeDescription: String? = null,
    titleAsHeading: Boolean = false,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.organizerColors
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = Space.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s),
    ) {
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(Space.s),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.ink,
                modifier = if (titleAsHeading) Modifier.semantics { heading() } else Modifier,
            )
            if (record != null) RecordBadge()
        }
        OrganizerIconButton(
            icon = OrganizerIcons.Delete,
            contentDescription = removeDescription ?: stringResource(R.string.session_remove_set),
            onClick = onRemove,
            enabled = enabled,
            size = 56.dp,
            tint = colors.soft,
        )
    }
}

@Composable
internal fun rememberReduceMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        val scale = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        scale == 0f || !ValueAnimator.areAnimatorsEnabled()
    }
}

@Composable
internal fun errorText(kind: FieldErrorKind): String = stringResource(
    when (kind) {
        FieldErrorKind.MISSING_LOAD -> R.string.session_error_load
        FieldErrorKind.MISSING_REPS -> R.string.session_error_reps
        FieldErrorKind.MISSING_TIME -> R.string.session_error_time
        FieldErrorKind.MISSING_CARDIO -> R.string.session_error_cardio
        FieldErrorKind.CARDIO_SECONDS_RANGE -> R.string.session_error_cardio_seconds
        FieldErrorKind.CARDIO_TIME_RANGE -> R.string.session_error_cardio_time
        FieldErrorKind.DISTANCE_RANGE -> R.string.session_error_distance_range
        FieldErrorKind.LOAD_RANGE -> R.string.session_error_load_range
    },
)

/** "Carga ( − ) 40 kg ( + )". Com fonte grande ou tela estreita, o rótulo vai para cima. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ValueRow(
    label: String,
    spokenName: String,
    text: String,
    unit: String?,
    description: String,
    errorMessage: String?,
    maxLength: Int,
    keyboardType: KeyboardType,
    allowed: (Char) -> Boolean,
    testTag: String,
    focus: Boolean,
    onFocused: () -> Unit,
    onChange: (String) -> Unit,
    onStep: (up: Boolean) -> Unit,
    onBlur: () -> Unit,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.organizerColors
    val fontScale = LocalDensity.current.fontScale
    val numberStyle = if (fontScale >= 1.5f) {
        MaterialTheme.typography.headlineLarge
    } else {
        MaterialTheme.typography.displayMedium
    }.merge(OrganizerTextStyles.numeric).copy(color = colors.ink, textAlign = TextAlign.Center)
    // Região viva só para o que muda pelos botões; na digitação o leitor de tela já ecoa as teclas.
    var announce by remember { mutableStateOf(false) }
    val step = { up: Boolean ->
        announce = true
        onStep(up)
    }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val labelAbove = fontScale >= 1.3f || maxWidth < 300.dp
        val labelText = @Composable { modifier: Modifier ->
            Text(text = label, style = MaterialTheme.typography.labelLarge, color = colors.ink, modifier = modifier)
        }
        Column {
            if (labelAbove) labelText(Modifier.padding(horizontal = Space.s))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (!labelAbove) labelText(Modifier.padding(start = Space.s).widthIn(min = 48.dp))
                StepButton(
                    icon = OrganizerIcons.Minus,
                    description = stringResource(R.string.stepper_decrease, spokenName),
                    onClick = { step(false) },
                    enabled = enabled,
                )
                FlowRow(
                    modifier = Modifier.weight(1f).padding(horizontal = Space.xs),
                    horizontalArrangement = Arrangement.spacedBy(Space.xs, Alignment.CenterHorizontally),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    NumberField(
                        text = text,
                        style = numberStyle,
                        description = description,
                        errorMessage = errorMessage,
                        announce = announce,
                        maxLength = maxLength,
                        keyboardType = keyboardType,
                        allowed = allowed,
                        testTag = testTag,
                        focus = focus,
                        onFocused = onFocused,
                        onChange = {
                            announce = false
                            onChange(it)
                        },
                        onBlur = onBlur,
                        enabled = enabled,
                    )
                    if (unit != null) {
                        Text(text = unit, style = MaterialTheme.typography.titleLarge, color = colors.ink)
                    }
                }
                StepButton(
                    icon = OrganizerIcons.Add,
                    description = stringResource(R.string.stepper_increase, spokenName),
                    onClick = { step(true) },
                    enabled = enabled,
                )
            }
        }
    }
}

/** O número tocável para digitar. O valor de fora só entra quando muda, para não atropelar a digitação. */
@Composable
private fun NumberField(
    text: String,
    style: TextStyle,
    /** O leitor de tela fala isto no lugar do texto do campo: leva também o valor. */
    description: String,
    errorMessage: String?,
    announce: Boolean,
    maxLength: Int,
    keyboardType: KeyboardType,
    allowed: (Char) -> Boolean,
    testTag: String,
    focus: Boolean,
    onFocused: () -> Unit,
    onChange: (String) -> Unit,
    onBlur: () -> Unit,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.organizerColors
    val focusManager = LocalFocusManager.current
    val requester = remember { FocusRequester() }
    var value by remember { mutableStateOf(TextFieldValue(text)) }
    var seen by remember { mutableStateOf(text) }
    var focused by remember { mutableStateOf(false) }

    if (text != seen) {
        seen = text
        if (text != value.text) value = TextFieldValue(text, TextRange(text.length))
    }
    // Digitar por cima do valor é o caso comum.
    LaunchedEffect(focused) {
        if (focused) value = value.copy(selection = TextRange(0, value.text.length))
    }
    LaunchedEffect(focus) {
        if (focus) {
            requester.requestFocus()
            onFocused()
        }
    }

    BasicTextField(
        value = value,
        onValueChange = onValueChange@{ new ->
            val filtered = new.text.filter(allowed)
            // O que passa do limite é recusado aqui: o campo nunca mostra o que não vai ser gravado.
            if (filtered.length > maxLength && filtered.length > value.text.length) return@onValueChange
            val changed = filtered != value.text
            value = if (filtered == new.text) new else TextFieldValue(filtered, TextRange(filtered.length))
            if (changed) onChange(filtered)
        },
        textStyle = style,
        enabled = enabled,
        singleLine = true,
        cursorBrush = SolidColor(colors.action),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        modifier = Modifier
            .width(IntrinsicSize.Min)
            .widthIn(min = 56.dp)
            .heightIn(min = 56.dp)
            .testTag(testTag)
            .focusRequester(requester)
            .onFocusChanged {
                if (focused && !it.isFocused) onBlur()
                focused = it.isFocused
            }
            .semantics {
                contentDescription = description
                if (announce) liveRegion = LiveRegionMode.Polite
                if (errorMessage != null) error(errorMessage)
            },
        decorationBox = { field ->
            Box(Modifier.heightIn(min = 56.dp), contentAlignment = Alignment.Center) {
                // O traço sai quando o campo tem o cursor: os dois cruzados parecem um sinal de somar.
                if (value.text.isEmpty() && !focused) Text(text = "–", style = style, color = colors.soft)
                field()
            }
        },
    )
}

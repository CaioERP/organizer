package com.personalorganizer.ui.common

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import com.personalorganizer.R
import com.personalorganizer.ui.theme.Motion

/**
 * "N dias seguidos" com o número rolando na vertical (320 ms) uma vez por dia.
 * [dayKey] identifica o dia; o último dia animado fica em `rememberSaveable` (não persiste).
 * Sem confete: só o número muda de N-1 para N.
 */
@Composable
fun StreakCountText(
    days: Int,
    dayKey: Long,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    var lastAnimatedDay by rememberSaveable { mutableLongStateOf(Long.MIN_VALUE) }
    var shown by remember { mutableIntStateOf(if (days > 0 && lastAnimatedDay != dayKey) days - 1 else days) }
    LaunchedEffect(days, dayKey) {
        lastAnimatedDay = dayKey
        shown = days
    }
    val full = pluralStringResource(R.plurals.streak_days_in_a_row, days, days)
    val suffix = full.removePrefix(days.toString())
    Row(
        modifier = modifier.clearAndSetSemantics { text = AnnotatedString(full) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AnimatedContent(
            targetState = shown,
            transitionSpec = {
                (slideInVertically(Motion.tween(Motion.LONG)) { it } + fadeIn(Motion.tween(Motion.LONG))) togetherWith
                    (slideOutVertically(Motion.tween(Motion.LONG)) { -it } + fadeOut(Motion.tween(Motion.LONG)))
            },
            label = "streakNumber",
        ) { n ->
            Text(text = n.toString(), style = style, color = color)
        }
        Text(text = suffix, style = style, color = color)
    }
}

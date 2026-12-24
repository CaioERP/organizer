package com.personalorganizer.feature.days

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personalorganizer.R
import com.personalorganizer.data.repo.CalendarDay
import com.personalorganizer.feature.today.monthPtBr
import com.personalorganizer.ui.theme.LightOrganizerColors
import com.personalorganizer.ui.theme.OrganizerColors
import com.personalorganizer.ui.theme.OrganizerTextStyles
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.contentColorOn
import com.personalorganizer.ui.theme.organizerColors
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth

fun monthCells(month: YearMonth): List<LocalDate?> {
    val firstDay = month.atDay(1)
    val leadingNulls = firstDay.dayOfWeek.value % 7 // Sunday = 0 .. Saturday = 6
    val totalDays = month.lengthOfMonth()
    val rawCount = leadingNulls + totalDays
    val totalCells = ((rawCount + 6) / 7) * 7
    val trailingNulls = totalCells - rawCount

    return buildList(totalCells) {
        repeat(leadingNulls) { add(null) }
        for (day in 1..totalDays) {
            add(month.atDay(day))
        }
        repeat(trailingNulls) { add(null) }
    }
}

fun formatMonthYear(month: YearMonth): String {
    val m: Month = month.month
    val monthName = when (m) {
        Month.JANUARY -> "Janeiro"
        Month.FEBRUARY -> "Fevereiro"
        Month.MARCH -> "Março"
        Month.APRIL -> "Abril"
        Month.MAY -> "Maio"
        Month.JUNE -> "Junho"
        Month.JULY -> "Julho"
        Month.AUGUST -> "Agosto"
        Month.SEPTEMBER -> "Setembro"
        Month.OCTOBER -> "Outubro"
        Month.NOVEMBER -> "Novembro"
        Month.DECEMBER -> "Dezembro"
    }
    return "$monthName ${month.year}"
}

private val weekdayHeaders = listOf(
    "D" to R.string.settings_weekday_sun,
    "S" to R.string.settings_weekday_mon,
    "T" to R.string.settings_weekday_tue,
    "Q" to R.string.settings_weekday_wed,
    "Q" to R.string.settings_weekday_thu,
    "S" to R.string.settings_weekday_fri,
    "S" to R.string.settings_weekday_sat,
)

@Composable
internal fun RowScope.CalendarWeekdayHeaders() {
    weekdayHeaders.forEach { (header, fullNameRes) ->
        val fullName = stringResource(fullNameRes)
        Text(
            text = header,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .weight(1f)
                .semantics { contentDescription = fullName },
        )
    }
}

@Composable
internal fun calendarDayDescription(
    date: LocalDate,
    day: CalendarDay?,
    isToday: Boolean,
): String {
    val parts = mutableListOf("${date.dayOfMonth} de ${monthPtBr(date.month)}")
    if (isToday) {
        parts += stringResource(R.string.days_cd_today)
    }
    when {
        day?.moodLevel != null -> {
            val moodText = stringResource(moodLabelRes(day.moodLevel))
            parts += stringResource(R.string.days_cd_mood, moodText)
        }
        day?.checkInDone == true -> {
            parts += stringResource(R.string.days_cd_checkin_done)
        }
    }
    if (day?.allHabitsDone == true) {
        parts += stringResource(R.string.days_cd_all_habits)
    }
    if (day?.paused == true) {
        parts += stringResource(R.string.days_cd_pause)
    }
    if (day?.hasMarkers == true) {
        parts += stringResource(R.string.days_cd_has_marker)
    }
    val hasRecord = day != null && (
        day.moodLevel != null ||
            day.checkInDone ||
            day.allHabitsDone ||
            day.paused ||
            day.hasMarkers
        )
    if (day?.isFuture != true && !hasRecord) {
        parts += stringResource(R.string.days_cd_no_record)
    }
    return parts.joinToString(", ")
}

@Composable
fun MonthGrid(
    month: YearMonth,
    days: List<CalendarDay>,
    today: LocalDate,
    onDayClick: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    selected: LocalDate? = null,
) {
    val daysByDate = days.associateBy { it.date }
    val cells = monthCells(month)
    val weeks = cells.chunked(7)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Space.xs),
        ) {
            CalendarWeekdayHeaders()
        }

        Spacer(modifier = Modifier.height(2.dp))

        weeks.forEach { week ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Space.xs),
            ) {
                week.forEach { date ->
                    if (date == null) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f),
                        )
                    } else {
                        val calDay = daysByDate[date]
                        CalendarDayCell(
                            date = date,
                            calendarDay = calDay,
                            isToday = date == today,
                            isSelected = date == selected,
                            onClick = { onDayClick(date) },
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f),
                        )
                    }
                }
            }
        }
    }
}

internal enum class DayBorderKind {
    NONE,
    EMPTY_OUTLINE,
    CHECKIN_OUTLINE,
    PAUSED_DASHED,
    SELECTED_SOLID,
    SELECTED_PAUSED_DASHED,
}

/** Espessura da borda da pílula de hoje. */
internal val TODAY_PILL_BORDER = 1.dp

/**
 * Borda da pílula de hoje (texto `paper` sobre fundo `ink`). No tema escuro, `ink` sobre `mood[3]`
 * dá só 1,56:1; a borda em `paper` mantém a pílula visível sobre qualquer humor.
 */
internal fun todayPillBorderColor(colors: OrganizerColors): Color = colors.paper

internal fun dayIndicatorColor(
    moodLevel: Int?,
    onBackground: Color,
    moodColors: List<Color> = LightOrganizerColors.mood,
): Color = when {
    moodLevel != null -> contentColorOn(moodColors[(moodLevel - 1).coerceIn(0, moodColors.lastIndex)])
    else -> onBackground
}

/**
 * Contorno do dia. Seleção e pausa têm prioridade; sem humor, o dia com check-in usa um contorno
 * mais forte (`outline`) que o do dia vazio, porque o preenchimento `surfaceHigh` quase não se
 * distingue do fundo.
 */
internal fun dayBorderKind(
    selected: Boolean,
    paused: Boolean,
    hasFill: Boolean,
    checkInDone: Boolean = false,
): DayBorderKind = when {
    selected && paused -> DayBorderKind.SELECTED_PAUSED_DASHED
    selected -> DayBorderKind.SELECTED_SOLID
    paused -> DayBorderKind.PAUSED_DASHED
    !hasFill && checkInDone -> DayBorderKind.CHECKIN_OUTLINE
    !hasFill -> DayBorderKind.EMPTY_OUTLINE
    else -> DayBorderKind.NONE
}

@Composable
private fun CalendarDayCell(
    date: LocalDate,
    calendarDay: CalendarDay?,
    isToday: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val moodLevel = calendarDay?.moodLevel
    val checkInDone = calendarDay?.checkInDone == true
    val paused = calendarDay?.paused == true
    val allHabitsDone = calendarDay?.allHabitsDone == true
    val hasMarkers = calendarDay?.hasMarkers == true
    val isFuture = calendarDay?.isFuture == true

    val colors = MaterialTheme.organizerColors
    val fillColor = when {
        moodLevel != null -> colors.mood[(moodLevel - 1).coerceIn(0, 4)]
        checkInDone -> colors.surfaceHigh
        else -> Color.Transparent
    }

    val textColor = when {
        moodLevel != null -> contentColorOn(fillColor)
        isFuture -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onBackground
    }

    val outlineColor = MaterialTheme.colorScheme.outlineVariant
    val checkInOutlineColor = MaterialTheme.colorScheme.outline
    val selectedStrokeColor = colors.ink
    // Sobre o preenchimento do humor, o tracejado usa a cor de conteúdo dele para não sumir.
    val pausedStrokeColor = if (moodLevel != null) {
        contentColorOn(fillColor)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val selectedPausedStrokeColor = if (moodLevel != null) contentColorOn(fillColor) else selectedStrokeColor
    val indicatorColor = dayIndicatorColor(moodLevel, MaterialTheme.colorScheme.onBackground, colors.mood)
    val borderKind = dayBorderKind(
        selected = isSelected,
        paused = paused,
        hasFill = moodLevel != null,
        checkInDone = checkInDone,
    )
    val description = calendarDayDescription(date = date, day = calendarDay, isToday = isToday)

    Box(
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .clickable(
                enabled = !isFuture || hasMarkers,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics {
                contentDescription = description
                selected = isSelected
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
            if (fillColor != Color.Transparent) {
                drawRoundRect(
                    color = fillColor,
                    cornerRadius = radius,
                )
            }
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
            when (borderKind) {
                DayBorderKind.NONE -> Unit
                DayBorderKind.EMPTY_OUTLINE -> {
                    val strokePx = 1.dp.toPx()
                    val inset = strokePx / 2f
                    drawRoundRect(
                        color = outlineColor,
                        topLeft = Offset(inset, inset),
                        size = Size(size.width - strokePx, size.height - strokePx),
                        cornerRadius = radius,
                        style = Stroke(width = strokePx),
                    )
                }
                DayBorderKind.CHECKIN_OUTLINE -> {
                    val strokePx = 1.dp.toPx()
                    val inset = strokePx / 2f
                    drawRoundRect(
                        color = checkInOutlineColor,
                        topLeft = Offset(inset, inset),
                        size = Size(size.width - strokePx, size.height - strokePx),
                        cornerRadius = radius,
                        style = Stroke(width = strokePx),
                    )
                }
                DayBorderKind.PAUSED_DASHED -> {
                    val strokePx = 1.5.dp.toPx()
                    val inset = strokePx / 2f
                    drawRoundRect(
                        color = pausedStrokeColor,
                        topLeft = Offset(inset, inset),
                        size = Size(size.width - strokePx, size.height - strokePx),
                        cornerRadius = radius,
                        style = Stroke(width = strokePx, pathEffect = dashEffect),
                    )
                }
                DayBorderKind.SELECTED_SOLID -> {
                    val strokePx = 2.dp.toPx()
                    val inset = strokePx / 2f
                    drawRoundRect(
                        color = selectedStrokeColor,
                        topLeft = Offset(inset, inset),
                        size = Size(size.width - strokePx, size.height - strokePx),
                        cornerRadius = radius,
                        style = Stroke(width = strokePx),
                    )
                }
                DayBorderKind.SELECTED_PAUSED_DASHED -> {
                    val strokePx = 2.dp.toPx()
                    val inset = strokePx / 2f
                    drawRoundRect(
                        color = selectedPausedStrokeColor,
                        topLeft = Offset(inset, inset),
                        size = Size(size.width - strokePx, size.height - strokePx),
                        cornerRadius = radius,
                        style = Stroke(width = strokePx, pathEffect = dashEffect),
                    )
                }
            }
        }

        Text(
            text = date.dayOfMonth.toString(),
            style = OrganizerTextStyles.numeric.copy(fontSize = 13.sp),
            fontWeight = if (isToday) FontWeight.Bold else null,
            color = if (isToday) colors.paper else textColor,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = Space.xs, top = 2.dp)
                .clearAndSetSemantics {}
                .then(
                    if (isToday) {
                        Modifier
                            .clip(MaterialTheme.shapes.small)
                            .background(colors.ink)
                            .then(
                                Modifier.border(
                                    TODAY_PILL_BORDER,
                                    todayPillBorderColor(colors),
                                    MaterialTheme.shapes.small,
                                ),
                            )
                            .padding(horizontal = Space.xs, vertical = 1.dp)
                    } else {
                        Modifier
                    },
                ),
        )

        if (allHabitsDone || hasMarkers) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 4.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (hasMarkers) {
                    Canvas(modifier = Modifier.size(6.dp)) {
                        val halfW = size.width / 2f
                        val halfH = size.height / 2f
                        val diamond = Path().apply {
                            moveTo(halfW, 0f)
                            lineTo(size.width, halfH)
                            lineTo(halfW, size.height)
                            lineTo(0f, halfH)
                            close()
                        }
                        drawPath(diamond, color = indicatorColor)
                    }
                }
                if (allHabitsDone) {
                    Canvas(modifier = Modifier.size(5.dp)) {
                        drawCircle(color = indicatorColor)
                    }
                }
            }
        }
    }
}

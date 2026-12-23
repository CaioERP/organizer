package com.personalorganizer.feature.brain.reminders

import java.time.LocalDate
import java.time.LocalDateTime

private val WEEKDAYS = listOf("Seg", "Ter", "Qua", "Qui", "Sex", "Sáb", "Dom")
private val MONTHS = listOf("jan", "fev", "mar", "abr", "mai", "jun", "jul", "ago", "set", "out", "nov", "dez")

/** "Hoje, 9h", "Amanhã, 14h30" ou "Dom, 20 dez, 9h"; os minutos só aparecem quando não são zero. */
fun formatReminderWhen(dateTime: LocalDateTime, today: LocalDate): String =
    formatReminderWhen(dateTime.toLocalDate(), dateTime.hour * 60 + dateTime.minute, today)

/** Igual a [formatReminderWhen], mas aceita lembretes sem horário (só o dia). */
fun formatReminderWhen(date: LocalDate, minuteOfDay: Int?, today: LocalDate): String {
    val day = when (date) {
        today -> "Hoje"
        today.plusDays(1) -> "Amanhã"
        else -> "${WEEKDAYS[date.dayOfWeek.value - 1]}, ${date.dayOfMonth} ${MONTHS[date.monthValue - 1]}"
    }
    if (minuteOfDay == null) return day
    val hour = minuteOfDay / 60
    val minute = minuteOfDay % 60
    val time = if (minute == 0) "${hour}h" else "${hour}h${minute.toString().padStart(2, '0')}"
    return "$day, $time"
}

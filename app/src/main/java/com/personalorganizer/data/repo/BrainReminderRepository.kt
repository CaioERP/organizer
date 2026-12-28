package com.personalorganizer.data.repo

import androidx.room.withTransaction
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.ImportantDateEntity
import com.personalorganizer.data.db.ReminderAction
import com.personalorganizer.data.db.ReminderEntity
import com.personalorganizer.data.db.ReminderLogEntity
import com.personalorganizer.data.db.ReminderLogWithTitle
import com.personalorganizer.domain.reminders.ImportantDates
import com.personalorganizer.domain.reminders.Recurrence
import com.personalorganizer.domain.reminders.RecurrenceRule
import com.personalorganizer.domain.reminders.Repeat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

data class DueReminder(
    val id: Long,
    val title: String,
    val note: String?,
    val due: LocalDate,
    val time: LocalTime?,
    val overdueDays: Int,
)

data class UpcomingDate(
    val id: Long,
    val title: String,
    val month: Int,
    val day: Int,
    val year: Int?,
    val note: String?,
    val alertDaysBefore: Set<Int>,
    val occurrence: LocalDate,
    val daysUntil: Int,
    val age: Int?,
)

class BrainReminderRepository(
    private val db: AppDatabase,
    private val logicalDay: LogicalDay,
) {
    private val reminderDao = db.brainReminders()
    private val dateDao = db.importantDates()

    fun observeReminders(): Flow<List<ReminderEntity>> = reminderDao.observeAll()

    suspend fun getAllReminders(): List<ReminderEntity> = reminderDao.getAll()

    suspend fun getReminder(id: Long): ReminderEntity? = reminderDao.get(id)

    fun observeDueOrOverdue(today: LocalDate): Flow<List<DueReminder>> =
        reminderDao.observeDueOrOverdue(today.toEpochDay()).map { list ->
            list.mapNotNull { entity ->
                val dueEpoch = entity.nextDueEpochDay ?: return@mapNotNull null
                val due = LocalDate.ofEpochDay(dueEpoch)
                val time = entity.minuteOfDay?.let { LocalTime.of(it / 60, it % 60) }
                val overdueDays = ChronoUnit.DAYS.between(due, today).toInt().coerceAtLeast(0)
                DueReminder(
                    id = entity.id,
                    title = entity.title,
                    note = entity.note,
                    due = due,
                    time = time,
                    overdueDays = overdueDays,
                )
            }
        }

    fun observeDates(): Flow<List<UpcomingDate>> =
        dateDao.observeAll().map { list ->
            val today = logicalDay.today()
            list.map { it.toUpcoming(today) }.sortedWith(compareBy<UpcomingDate> { it.daysUntil }.thenBy { it.title })
        }

    fun observeDatesOn(today: LocalDate): Flow<List<UpcomingDate>> =
        dateDao.observeAll().map { list ->
            list.map { it.toUpcoming(today) }.sortedWith(compareBy<UpcomingDate> { it.daysUntil }.thenBy { it.title })
        }

    fun observeDatesInAlertWindow(today: LocalDate): Flow<List<UpcomingDate>> =
        observeDatesOn(today).map { list ->
            list.filter { ImportantDates.isInAlertWindow(it.month, it.day, it.alertDaysBefore, today) }
        }

    suspend fun getDate(id: Long): ImportantDateEntity? = dateDao.get(id)

    suspend fun getAllDates(): List<ImportantDateEntity> = dateDao.getAll()

    /**
     * Ao editar, o vencimento só é recalculado se a data, a repetição ou o horário mudarem: mexer no título
     * ou na nota não pode sumir com uma ocorrência atrasada nem trazer de volta uma já resolvida.
     */
    suspend fun saveReminder(
        id: Long?,
        title: String,
        note: String?,
        repeat: Repeat,
        anchor: LocalDate,
        time: LocalTime?,
    ): Long {
        val trimmedTitle = title.trim()
        require(trimmedTitle.isNotEmpty()) { "Título obrigatório" }
        val trimmedNote = note?.trim()?.takeIf { it.isNotEmpty() }
        val minuteOfDay = time?.let { it.hour * 60 + it.minute }
        val today = logicalDay.today()
        val nextDue = Recurrence.occurrenceOnOrAfter(RecurrenceRule(repeat, anchor), today)
        val existing = id?.let { reminderDao.get(it) }
        return if (existing == null) {
            reminderDao.insert(
                ReminderEntity(
                    title = trimmedTitle,
                    note = trimmedNote,
                    repeat = repeat,
                    anchorEpochDay = anchor.toEpochDay(),
                    minuteOfDay = minuteOfDay,
                    nextDueEpochDay = nextDue?.toEpochDay(),
                    createdAt = logicalDay.nowMillis(),
                ),
            )
        } else {
            val sameSchedule = existing.repeat == repeat &&
                existing.anchorEpochDay == anchor.toEpochDay() &&
                existing.minuteOfDay == minuteOfDay
            reminderDao.update(
                existing.copy(
                    title = trimmedTitle,
                    note = trimmedNote,
                    repeat = repeat,
                    anchorEpochDay = anchor.toEpochDay(),
                    minuteOfDay = minuteOfDay,
                    nextDueEpochDay = if (sameSchedule) existing.nextDueEpochDay else nextDue?.toEpochDay(),
                ),
            )
            existing.id
        }
    }

    /**
     * [expectedDueEpochDay] é o vencimento da ocorrência que a pessoa viu ao agir; se o lembrete já
     * não está nele, nada acontece. `null` só para notificações antigas, que não informam o dia.
     */
    suspend fun markDone(id: Long, expectedDueEpochDay: Long?) {
        recordAction(id, ReminderAction.DONE, expectedDueEpochDay)
    }

    suspend fun skip(id: Long, expectedDueEpochDay: Long?) {
        recordAction(id, ReminderAction.SKIPPED, expectedDueEpochDay)
    }

    private suspend fun recordAction(id: Long, action: ReminderAction, expectedDueEpochDay: Long?) {
        db.withTransaction {
            val entity = reminderDao.get(id) ?: return@withTransaction
            val dueEpoch = entity.nextDueEpochDay ?: return@withTransaction
            // A ocorrência que a pessoa viu já foi resolvida por outro caminho (Hoje, Cérebro ou
            // notificação): agir de novo registraria duas vezes e pularia a seguinte.
            if (expectedDueEpochDay != null && expectedDueEpochDay != dueEpoch) return@withTransaction
            val today = logicalDay.today()
            val due = LocalDate.ofEpochDay(dueEpoch)
            reminderDao.insertLog(
                ReminderLogEntity(
                    reminderId = entity.id,
                    dueEpochDay = dueEpoch,
                    action = action,
                    actionEpochDay = today.toEpochDay(),
                    at = logicalDay.nowMillis(),
                ),
            )
            val nextDue = Recurrence.advanceFromToday(
                rule = RecurrenceRule(entity.repeat, LocalDate.ofEpochDay(entity.anchorEpochDay)),
                due = due,
                today = today,
            )
            reminderDao.update(entity.copy(nextDueEpochDay = nextDue?.toEpochDay()))
        }
    }

    suspend fun deleteReminder(id: Long) {
        reminderDao.get(id)?.let { reminderDao.delete(it) }
    }

    suspend fun saveDate(
        id: Long?,
        title: String,
        month: Int,
        day: Int,
        year: Int?,
        note: String?,
        alertDaysBefore: Set<Int>,
    ): Long {
        val trimmedTitle = title.trim()
        require(trimmedTitle.isNotEmpty()) { "Título obrigatório" }
        val trimmedNote = note?.trim()?.takeIf { it.isNotEmpty() }
        val json = Json.encodeToString(alertDaysBefore.sorted())
        val existing = id?.let { dateDao.get(it) }
        return if (existing == null) {
            dateDao.insert(
                ImportantDateEntity(
                    title = trimmedTitle,
                    month = month,
                    day = day,
                    year = year,
                    note = trimmedNote,
                    alertDaysBeforeJson = json,
                ),
            )
        } else {
            dateDao.update(
                existing.copy(
                    title = trimmedTitle,
                    month = month,
                    day = day,
                    year = year,
                    note = trimmedNote,
                    alertDaysBeforeJson = json,
                ),
            )
            existing.id
        }
    }

    suspend fun deleteDate(id: Long) {
        dateDao.get(id)?.let { dateDao.delete(it) }
    }

    suspend fun logsOn(day: LocalDate): List<Pair<ReminderLogEntity, String>> =
        reminderDao.logsWithTitleOn(day.toEpochDay()).map { it.toPair() }

    fun observeLogsOn(day: LocalDate): Flow<List<Pair<ReminderLogEntity, String>>> =
        reminderDao.observeLogsWithTitleOn(day.toEpochDay()).map { list -> list.map { it.toPair() } }

    fun observeDueOn(day: LocalDate): Flow<List<ReminderEntity>> =
        reminderDao.observeAll().map { list -> list.filter { isDueOn(it, day) } }

    suspend fun dueOn(day: LocalDate): List<ReminderEntity> =
        reminderDao.getAll().filter { isDueOn(it, day) }

    private fun isDueOn(entity: ReminderEntity, day: LocalDate): Boolean {
        if (entity.nextDueEpochDay == null) return false
        val due = LocalDate.ofEpochDay(entity.nextDueEpochDay)
        if (day == due) return true
        val rule = RecurrenceRule(entity.repeat, LocalDate.ofEpochDay(entity.anchorEpochDay))
        return !day.isBefore(due) && Recurrence.occurrencesBetween(rule, day, day).isNotEmpty()
    }

    suspend fun hasUntimedOrImportantDates(): Boolean =
        reminderDao.countActiveUntimed() > 0 || dateDao.countAll() > 0

    companion object {
        fun parseAlertDays(json: String): Set<Int> =
            runCatching { Json.decodeFromString<List<Int>>(json).toSet() }
                .getOrDefault(setOf(0, 3))
    }
}

private fun ReminderLogWithTitle.toPair(): Pair<ReminderLogEntity, String> =
    ReminderLogEntity(
        id = id,
        reminderId = reminderId,
        dueEpochDay = dueEpochDay,
        action = action,
        actionEpochDay = actionEpochDay,
        at = at,
    ) to title

private fun ImportantDateEntity.toUpcoming(today: LocalDate): UpcomingDate {
    val occurrence = ImportantDates.nextOccurrence(month, day, today)
    val daysUntil = ImportantDates.daysUntil(month, day, today)
    val age = ImportantDates.ageOn(year, occurrence)
    return UpcomingDate(
        id = id,
        title = title,
        month = month,
        day = day,
        year = year,
        note = note,
        alertDaysBefore = BrainReminderRepository.parseAlertDays(alertDaysBeforeJson),
        occurrence = occurrence,
        daysUntil = daysUntil,
        age = age,
    )
}

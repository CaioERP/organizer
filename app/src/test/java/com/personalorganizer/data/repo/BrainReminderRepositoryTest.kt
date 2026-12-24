package com.personalorganizer.data.repo

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.ReminderAction
import com.personalorganizer.domain.reminders.Repeat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class BrainReminderRepositoryTest {
    private val sp = ZoneId.of("America/Sao_Paulo")
    private var currentNow = LocalDateTime.of(2026, 12, 20, 12, 0).atZone(sp).toInstant()
    private lateinit var db: AppDatabase
    private lateinit var logicalDay: LogicalDay
    private lateinit var repo: BrainReminderRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val clock = object : Clock() {
            override fun getZone(): ZoneId = sp
            override fun withZone(zone: ZoneId): Clock = this
            override fun instant() = currentNow
        }
        logicalDay = LogicalDay(clock) { sp }
        repo = BrainReminderRepository(db, logicalDay)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun save_setsNextDueOnOrAfterToday() = runBlocking {
        val id = repo.saveReminder(
            id = null,
            title = "Água nas plantas",
            note = null,
            repeat = Repeat.WEEKLY,
            anchor = LocalDate.of(2026, 12, 10),
            time = LocalTime.of(9, 0),
        )
        val saved = repo.observeReminders().first().single { it.id == id }
        assertEquals(LocalDate.of(2026, 12, 24).toEpochDay(), saved.nextDueEpochDay)
    }

    @Test
    fun markDone_logsOnLogicalDayAndAdvances() = runBlocking {
        val id = repo.saveReminder(
            id = null,
            title = "Tomar vitamina",
            note = null,
            repeat = Repeat.DAILY,
            anchor = LocalDate.of(2026, 12, 20),
            time = null,
        )
        repo.markDone(id, LocalDate.of(2026, 12, 20).toEpochDay())

        val today = LocalDate.of(2026, 12, 20)
        val logs = repo.logsOn(today)
        assertEquals(1, logs.size)
        assertEquals(ReminderAction.DONE, logs.single().first.action)
        assertEquals("Tomar vitamina", logs.single().second)

        val updated = repo.observeReminders().first().single { it.id == id }
        assertEquals(LocalDate.of(2026, 12, 21).toEpochDay(), updated.nextDueEpochDay)
    }

    @Test
    fun skip_logsSkippedAndAdvances() = runBlocking {
        val id = repo.saveReminder(
            id = null,
            title = "Alongar",
            note = null,
            repeat = Repeat.DAILY,
            anchor = LocalDate.of(2026, 12, 20),
            time = null,
        )
        repo.skip(id, LocalDate.of(2026, 12, 20).toEpochDay())

        val logs = repo.logsOn(LocalDate.of(2026, 12, 20))
        assertEquals(1, logs.size)
        assertEquals(ReminderAction.SKIPPED, logs.single().first.action)
        val updated = repo.observeReminders().first().single { it.id == id }
        assertEquals(LocalDate.of(2026, 12, 21).toEpochDay(), updated.nextDueEpochDay)
    }

    @Test
    fun sameOccurrenceActedOnTwice_logsAndAdvancesOnce() = runBlocking {
        val day = LocalDate.of(2026, 12, 20)
        val id = repo.saveReminder(null, "Remédio", null, Repeat.DAILY, day, null)

        repo.markDone(id, day.toEpochDay())
        repo.markDone(id, day.toEpochDay())
        repo.skip(id, day.toEpochDay())

        assertEquals(listOf(ReminderAction.DONE), repo.logsOn(day).map { it.first.action })
        assertEquals(day.plusDays(1).toEpochDay(), repo.getReminder(id)!!.nextDueEpochDay)
    }

    @Test
    fun nextOccurrence_isCompletedNormally() = runBlocking {
        val day = LocalDate.of(2026, 12, 20)
        val id = repo.saveReminder(null, "Remédio", null, Repeat.DAILY, day, null)

        repo.markDone(id, day.toEpochDay())
        repo.markDone(id, day.plusDays(1).toEpochDay())

        assertEquals(2, repo.logsOn(day).size)
        assertEquals(day.plusDays(2).toEpochDay(), repo.getReminder(id)!!.nextDueEpochDay)
    }

    @Test
    fun unknownOccurrence_actsOnWhateverIsDue() = runBlocking {
        // Notificação publicada por uma versão antiga, que não carrega o dia do vencimento.
        val day = LocalDate.of(2026, 12, 20)
        val id = repo.saveReminder(null, "Remédio", null, Repeat.DAILY, day, null)

        repo.markDone(id, null)

        assertEquals(1, repo.logsOn(day).size)
        assertEquals(day.plusDays(1).toEpochDay(), repo.getReminder(id)!!.nextDueEpochDay)
    }

    @Test
    fun once_markDone_closes() = runBlocking {
        val id = repo.saveReminder(
            id = null,
            title = "Ligar para dentista",
            note = null,
            repeat = Repeat.ONCE,
            anchor = LocalDate.of(2026, 12, 20),
            time = null,
        )
        repo.markDone(id, LocalDate.of(2026, 12, 20).toEpochDay())

        val updated = repo.observeReminders().first().single { it.id == id }
        assertNull(updated.nextDueEpochDay)
        assertTrue(repo.observeDueOrOverdue(LocalDate.of(2026, 12, 20)).first().isEmpty())
    }

    @Test
    fun overdueShownOnce() = runBlocking {
        // Save on Dec 15, then advance clock to Dec 20
        currentNow = LocalDateTime.of(2026, 12, 15, 12, 0).atZone(sp).toInstant()
        repo.saveReminder(
            id = null,
            title = "Diário atrasado",
            note = null,
            repeat = Repeat.DAILY,
            anchor = LocalDate.of(2026, 12, 15),
            time = null,
        )
        currentNow = LocalDateTime.of(2026, 12, 20, 12, 0).atZone(sp).toInstant()
        val due = repo.observeDueOrOverdue(LocalDate.of(2026, 12, 20)).first()
        assertEquals(1, due.size)
        assertEquals(5, due.single().overdueDays)
    }

    @Test
    fun datesInAlertWindow() = runBlocking {
        repo.saveDate(
            id = null,
            title = "Aniversário da mãe",
            month = 12,
            day = 23,
            year = 1968,
            note = null,
            alertDaysBefore = setOf(0, 3),
        )
        val inWindow = repo.observeDatesInAlertWindow(LocalDate.of(2026, 12, 20)).first()
        assertEquals(1, inWindow.size)
        assertEquals(3, inWindow.single().daysUntil)
        assertEquals(58, inWindow.single().age)
        assertTrue(repo.observeDatesInAlertWindow(LocalDate.of(2026, 12, 21)).first().isEmpty())
    }

    @Test
    fun observeDueOn_emitsUpdatesForFutureDay() = runBlocking {
        val futureDay = LocalDate.of(2026, 12, 25)
        assertTrue(repo.observeDueOn(futureDay).first().isEmpty())

        val id = repo.saveReminder(
            id = null,
            title = "Lembrete de Natal",
            note = null,
            repeat = Repeat.ONCE,
            anchor = futureDay,
            time = null,
        )
        val afterAdd = repo.observeDueOn(futureDay).first()
        assertEquals(1, afterAdd.size)
        assertEquals("Lembrete de Natal", afterAdd.single().title)

        repo.deleteReminder(id)
        assertTrue(repo.observeDueOn(futureDay).first().isEmpty())
    }
}

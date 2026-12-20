package com.personalorganizer.data.repo

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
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
import java.time.ZoneId
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class BrainMarkerSourceTest {
    private val sp = ZoneId.of("America/Sao_Paulo")
    private lateinit var db: AppDatabase
    private lateinit var repo: BrainReminderRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val clock = Clock.fixed(LocalDateTime.of(2026, 12, 1, 12, 0).atZone(sp).toInstant(), sp)
        repo = BrainReminderRepository(db, LogicalDay(clock) { sp })
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun markers_includeFutureReminderOccurrences() = runBlocking {
        repo.saveReminder(null, "Semanal", null, Repeat.WEEKLY, LocalDate.of(2026, 12, 6), null)
        val source = brainReminderMarkerSource(repo)
        val markers = source.observeDaysWithMarkers(
            LocalDate.of(2026, 12, 1),
            LocalDate.of(2026, 12, 31),
        ).first()

        assertTrue(LocalDate.of(2026, 12, 6) in markers)
        assertTrue(LocalDate.of(2026, 12, 13) in markers)
        assertTrue(LocalDate.of(2026, 12, 20) in markers)
        assertTrue(LocalDate.of(2026, 12, 27) in markers)
    }

    @Test
    fun markers_includeImportantDates() = runBlocking {
        repo.saveDate(null, "Natal", 12, 25, null, null, setOf(0))
        val source = brainReminderMarkerSource(repo)
        val markers = source.observeDaysWithMarkers(
            LocalDate.of(2026, 12, 1),
            LocalDate.of(2026, 12, 31),
        ).first()

        assertTrue(LocalDate.of(2026, 12, 25) in markers)
    }
}

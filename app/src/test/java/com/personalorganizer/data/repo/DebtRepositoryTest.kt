package com.personalorganizer.data.repo

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.domain.debts.DebtDirection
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
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class DebtRepositoryTest {
    private val sp = ZoneId.of("America/Sao_Paulo")
    private val today = LocalDate.of(2026, 12, 20)
    private lateinit var db: AppDatabase
    private lateinit var repo: DebtRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val clock = Clock.fixed(LocalDateTime.of(2026, 12, 20, 12, 0).atZone(sp).toInstant(), sp)
        repo = DebtRepository(db, LogicalDay(clock) { sp })
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun summary_netsByPerson() = runBlocking {
        repo.save(null, DebtDirection.OWED_TO_ME, "Pedro", 5000L, "Almoço", today)
        repo.save(null, DebtDirection.I_OWE, "Pedro", 2000L, "Café", today)

        val summary = repo.observeSummary().first()
        assertEquals(3000L, summary.toReceiveCents)
        assertEquals(0L, summary.toPayCents)
        assertEquals(1, summary.byPerson.size)
        assertEquals(3000L, summary.byPerson.single().netCents)
    }

    @Test
    fun personKey_ignoresCaseAndSpaces() = runBlocking {
        repo.save(null, DebtDirection.OWED_TO_ME, "Ana", 1000L, null, today)
        repo.save(null, DebtDirection.OWED_TO_ME, "ana ", 2000L, null, today)
        repo.save(null, DebtDirection.OWED_TO_ME, "Anna", 500L, null, today)

        val summary = repo.observeSummary().first()
        assertEquals(2, summary.byPerson.size)
        assertEquals(3000L, summary.byPerson[0].netCents)
        assertEquals("ana", summary.byPerson[0].person)
        assertEquals(500L, summary.byPerson[1].netCents)
    }

    @Test
    fun markPaid_recordsDayAndLeavesSummary() = runBlocking {
        val id = repo.save(null, DebtDirection.OWED_TO_ME, "Maria", 4000L, null, today.minusDays(2))
        repo.markPaid(id)

        val summary = repo.observeSummary().first()
        assertTrue(summary.byPerson.isEmpty())
        assertTrue(repo.observeOpen().first().isEmpty())
        val paid = repo.observePaid().first().single()
        assertEquals(today.toEpochDay(), paid.paidEpochDay)
    }

    @Test
    fun observeOn_createdOrPaid() = runBlocking {
        val createdToday = repo.save(null, DebtDirection.I_OWE, "João", 1500L, null, today)
        val paidToday = repo.save(null, DebtDirection.OWED_TO_ME, "Ana", 2500L, null, today.minusDays(5))
        repo.markPaid(paidToday)

        val onToday = repo.observeOn(today).first().map { it.id }.toSet()
        assertEquals(setOf(createdToday, paidToday), onToday)
    }

    @Test
    fun observeByPerson_groupsByKey() = runBlocking {
        repo.save(null, DebtDirection.OWED_TO_ME, "Ana", 3000L, "Almoço", today)
        repo.save(null, DebtDirection.OWED_TO_ME, "ana ", 2000L, "Cinema", today)
        repo.save(null, DebtDirection.OWED_TO_ME, "Leo", 5000L, null, today)
        repo.save(null, DebtDirection.I_OWE, "Leo", 5000L, null, today)
        repo.save(null, DebtDirection.I_OWE, "Zé", 100L, null, today)

        val groups = repo.observeByPerson().first()

        assertEquals(listOf("ana", "ze", "leo"), groups.map { it.personKey })
        val ana = groups.first { it.personKey == "ana" }
        assertEquals(2, ana.items.size)
        assertEquals(5000L, ana.netCents)
        assertEquals("ana", ana.person)
        val leo = groups.first { it.personKey == "leo" }
        assertEquals(0L, leo.netCents)
        assertEquals(2, leo.items.size)
        assertEquals(-100L, groups.first { it.personKey == "ze" }.netCents)
    }

    @Test
    fun observeByPerson_leavesPaidItemsOut() = runBlocking {
        val id = repo.save(null, DebtDirection.OWED_TO_ME, "Ana", 3000L, null, today)
        repo.save(null, DebtDirection.OWED_TO_ME, "Ana", 1000L, null, today)
        repo.markPaid(id)

        val group = repo.observeByPerson().first().single()
        assertEquals(1, group.items.size)
        assertEquals(1000L, group.netCents)
    }

    @Test
    fun settleAll_onlyThatPerson_andReopenAllUndoes() = runBlocking {
        repo.save(null, DebtDirection.OWED_TO_ME, "Ana", 3000L, null, today)
        repo.save(null, DebtDirection.OWED_TO_ME, "ana", 2000L, null, today)
        repo.save(null, DebtDirection.OWED_TO_ME, "Leo", 1000L, null, today)

        val ids = repo.settleAll("ana")

        assertEquals(2, ids.size)
        assertEquals(listOf("leo"), repo.observeByPerson().first().map { it.personKey })
        assertEquals(2, repo.observePaid().first().size)

        repo.reopenAll(ids)

        assertEquals(setOf("ana", "leo"), repo.observeByPerson().first().map { it.personKey }.toSet())
        assertTrue(repo.observePaid().first().isEmpty())
    }
}

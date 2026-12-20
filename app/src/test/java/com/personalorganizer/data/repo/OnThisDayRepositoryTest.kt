package com.personalorganizer.data.repo

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.DayEntity
import com.personalorganizer.data.db.LinkEntity
import com.personalorganizer.data.db.LinkStatus
import com.personalorganizer.data.db.NoteEntity
import com.personalorganizer.data.settings.SettingsRepository
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.feature.today.formatExtraCounts
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
class OnThisDayRepositoryTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val sp = ZoneId.of("America/Sao_Paulo")
    private var currentLocal = LocalDateTime.of(2026, 12, 19, 12, 0)
    private lateinit var db: AppDatabase
    private lateinit var logicalDay: LogicalDay
    private lateinit var categories: CategoryRepository
    private val counters = mutableListOf<OnThisDayCounter>()
    private lateinit var repo: OnThisDayRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val clock = object : Clock() {
            override fun getZone(): ZoneId = sp
            override fun withZone(zone: ZoneId): Clock = this
            override fun instant() = currentLocal.atZone(sp).toInstant()
        }
        logicalDay = LogicalDay(clock) { sp }
        categories = CategoryRepository(db, logicalDay)
        counters.clear()
        repo = OnThisDayRepository(db) { counters }
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun setupCheckIns(
        scope: kotlinx.coroutines.CoroutineScope,
        firstDay: LocalDate = LocalDate.of(2025, 1, 1),
    ): CheckInRepository {
        val ds = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { File(tempFolder.newFolder(), "settings.preferences_pb") },
        )
        val settings = SettingsRepository(ds).also { it.completeOnboarding(firstDay) }
        return CheckInRepository(db, logicalDay, categories, settings)
    }

    @Test
    fun exactlyBefore_march31_oneMonth_isNull() {
        assertNull(exactlyBefore(LocalDate.of(2026, 3, 31), OnThisDayKind.ONE_MONTH))
    }

    @Test
    fun exactlyBefore_leapDay_oneYear_isNull() {
        assertNull(exactlyBefore(LocalDate.of(2028, 2, 29), OnThisDayKind.ONE_YEAR))
    }

    @Test
    fun exactlyBefore_normal() {
        val today = LocalDate.of(2026, 12, 19)
        assertEquals(LocalDate.of(2026, 11, 19), exactlyBefore(today, OnThisDayKind.ONE_MONTH))
        assertEquals(LocalDate.of(2025, 12, 19), exactlyBefore(today, OnThisDayKind.ONE_YEAR))
    }

    @Test
    fun find_prefersOneYear() = runTest {
        val today = LocalDate.of(2026, 12, 19)
        val oneMonthAgo = LocalDate.of(2026, 11, 19)
        val oneYearAgo = LocalDate.of(2025, 12, 19)

        db.days().upsert(DayEntity(oneMonthAgo.toEpochDay(), checkInCompletedAt = 100L, paused = false))
        db.days().upsert(DayEntity(oneYearAgo.toEpochDay(), checkInCompletedAt = 100L, paused = false))

        val result = repo.find(today)
        assertNotNull(result)
        assertEquals(OnThisDayKind.ONE_YEAR, result.kind)
        assertEquals(oneYearAgo, result.day)
    }

    @Test
    fun find_nullWhenNothingRecorded() = runTest {
        val today = LocalDate.of(2026, 12, 19)
        assertNull(repo.find(today))
    }

    @Test
    fun find_includesSummaryAndMood() = runTest {
        val oneMonthAgo = LocalDate.of(2026, 11, 19)
        currentLocal = LocalDateTime.of(2026, 11, 19, 12, 0)
        val checkIns = setupCheckIns(backgroundScope)
        categories.activateFromCatalog(listOf("humor", "resumo"))
        val all = categories.observeAll().first()
        val humor = all.first { it.catalogKey == "humor" }
        val resumo = all.first { it.catalogKey == "resumo" }

        checkIns.answer(oneMonthAgo, humor.id, AnswerValue.Scale(4))
        checkIns.answer(oneMonthAgo, resumo.id, AnswerValue.Text("Dia muito bom!"))
        checkIns.complete(oneMonthAgo)

        val result = repo.find(LocalDate.of(2026, 12, 19))
        assertNotNull(result)
        assertEquals(OnThisDayKind.ONE_MONTH, result.kind)
        assertEquals(4, result.moodLevel)
        assertEquals("Bem", result.moodLabel)
        assertEquals("Dia muito bom!", result.summary)
    }

    @Test
    fun find_usesCounters() = runTest {
        val oneMonthAgo = LocalDate.of(2026, 11, 19)
        counters.add(OnThisDayCounter { day ->
            flowOf(
                if (day == oneMonthAgo) {
                    listOf(
                        OnThisDayCount("nota", "notas", 2),
                        OnThisDayCount("link", "links", 1),
                    )
                } else {
                    emptyList()
                },
            )
        })

        val result = repo.find(LocalDate.of(2026, 12, 19))
        assertNotNull(result)
        assertEquals(OnThisDayKind.ONE_MONTH, result.kind)
        assertEquals(
            listOf(
                OnThisDayCount("nota", "notas", 2),
                OnThisDayCount("link", "links", 1),
            ),
            result.extraCounts,
        )
    }

    @Test
    fun counts_notesAndLinks() = runTest {
        val oneMonthAgo = LocalDate.of(2026, 11, 19)
        counters.add(brainOnThisDayCounter(db))

        db.notes().insert(NoteEntity(epochDay = oneMonthAgo.toEpochDay(), title = "N1", body = "B1", createdAt = 1L, updatedAt = 1L))
        db.links().insert(
            LinkEntity(
                epochDay = oneMonthAgo.toEpochDay(),
                url = "https://a.com",
                title = "L1",
                description = "",
                status = LinkStatus.TO_READ,
                createdAt = 1L,
                updatedAt = 1L,
            ),
        )
        db.links().insert(
            LinkEntity(
                epochDay = oneMonthAgo.toEpochDay(),
                url = "https://b.com",
                title = "L2",
                description = "",
                status = LinkStatus.READ,
                createdAt = 2L,
                updatedAt = 2L,
            ),
        )

        val result = repo.find(LocalDate.of(2026, 12, 19))
        assertNotNull(result)
        assertEquals(
            listOf(
                OnThisDayCount("nota", "notas", 1),
                OnThisDayCount("link", "links", 2),
            ),
            result.extraCounts,
        )
        assertEquals("1 nota · 2 links", formatExtraCounts(result.extraCounts))
    }

    @Test
    fun observe_reEmitsLiveWhenNotesAndLinksChange() = runTest {
        val today = LocalDate.of(2026, 12, 19)
        val oneMonthAgo = LocalDate.of(2026, 11, 19)
        counters.add(brainOnThisDayCounter(db))

        val latest = MutableStateFlow<OnThisDay?>(null)
        val job = backgroundScope.launch {
            repo.observe(today).collect { latest.value = it }
        }

        assertNull(repo.observe(today).first())

        db.notes().insert(
            NoteEntity(epochDay = oneMonthAgo.toEpochDay(), title = "N1", body = "B1", createdAt = 1L, updatedAt = 1L),
        )
        val afterNote = latest.first { it != null && it.extraCounts.size == 1 }
        assertEquals("1 nota", formatExtraCounts(afterNote!!.extraCounts))

        db.links().insert(
            LinkEntity(
                epochDay = oneMonthAgo.toEpochDay(),
                url = "https://a.com",
                title = "L1",
                description = "",
                status = LinkStatus.TO_READ,
                createdAt = 1L,
                updatedAt = 1L,
            ),
        )
        val afterLink = latest.first { it != null && it.extraCounts.size == 2 }
        assertEquals("1 nota · 1 link", formatExtraCounts(afterLink!!.extraCounts))
        job.cancel()
    }

    @Test
    fun pluralization() {
        assertEquals(
            "1 nota · 2 links",
            formatExtraCounts(
                listOf(
                    OnThisDayCount("nota", "notas", 1),
                    OnThisDayCount("link", "links", 2),
                ),
            ),
        )
        assertEquals(
            "2 notas · 1 link",
            formatExtraCounts(
                listOf(
                    OnThisDayCount("nota", "notas", 2),
                    OnThisDayCount("link", "links", 1),
                ),
            ),
        )
        assertEquals(
            "1 tarefa · 2 tarefas · 1 item · 2 itens",
            formatExtraCounts(
                listOf(
                    OnThisDayCount("tarefa", "tarefas", 1),
                    OnThisDayCount("tarefa", "tarefas", 2),
                    OnThisDayCount("item", "itens", 1),
                    OnThisDayCount("item", "itens", 2),
                ),
            ),
        )
        assertEquals(
            "1 nota",
            formatExtraCounts(
                listOf(
                    OnThisDayCount("nota", "notas", 1),
                    OnThisDayCount("link", "links", 0),
                ),
            ),
        )
    }
}

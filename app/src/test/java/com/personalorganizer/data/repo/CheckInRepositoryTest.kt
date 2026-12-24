package com.personalorganizer.data.repo

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.settings.SettingsRepository
import com.personalorganizer.domain.model.Answer
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.domain.model.Frequency
import com.personalorganizer.domain.model.GoalDirection
import com.personalorganizer.domain.model.HabitRule
import com.personalorganizer.domain.model.appJson
import com.personalorganizer.domain.model.isAnswered
import kotlinx.coroutines.flow.first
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
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class CheckInRepositoryTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val sp = ZoneId.of("America/Sao_Paulo")
    private var currentLocal = LocalDateTime.of(2026, 12, 19, 12, 0)
    private lateinit var db: AppDatabase
    private lateinit var logicalDay: LogicalDay
    private lateinit var categories: CategoryRepository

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
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun createSettings(scope: kotlinx.coroutines.CoroutineScope): SettingsRepository {
        val ds = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { File(tempFolder.newFolder(), "settings.preferences_pb") },
        )
        return SettingsRepository(ds)
    }

    @Test
    fun answer_snapshotsCurrentRule() = runTest {
        val settings = createSettings(backgroundScope)
        settings.completeOnboarding(LocalDate.of(2026, 12, 10))
        val checkIns = CheckInRepository(db, logicalDay, categories, settings)

        currentLocal = LocalDateTime.of(2026, 12, 18, 12, 0)
        categories.activateFromCatalog(listOf("agua"))
        val agua = categories.observeAll().first().single()
        checkIns.answer(LocalDate.of(2026, 12, 18), agua.id, AnswerValue.Number(2000.0))

        categories.update(
            agua.id,
            CategoryDraft(
                name = agua.name,
                emoji = agua.emoji,
                colorIndex = agua.colorIndex,
                prompt = agua.prompt,
                config = CategoryConfig.Number("ml", 2500.0, GoalDirection.AT_LEAST, listOf(250.0, 500.0)),
                frequency = Frequency.Daily,
            ),
        )

        val entry = assertNotNull(db.entries().get(LocalDate.of(2026, 12, 18).toEpochDay(), agua.id))
        val savedRule = appJson.decodeFromString<HabitRule>(entry.ruleJson)
        assertEquals(2000.0, savedRule.goal)
    }

    @Test
    fun skip_marksSkipped() = runTest {
        val settings = createSettings(backgroundScope)
        val checkIns = CheckInRepository(db, logicalDay, categories, settings)
        categories.activateFromCatalog(listOf("agua"))
        val agua = categories.observeAll().first().single()
        val today = LocalDate.of(2026, 12, 19)

        checkIns.skip(today, agua.id)
        val state = checkIns.observeDay(today).first()
        val answer = assertNotNull(state.answers[agua.id])
        assertTrue(answer.skipped)
        assertNull(answer.value)
        assertEquals(1, state.answeredCount)
    }

    @Test
    fun clearAnswer_removesTheAnswerOfThatCategoryAndDayOnly() = runTest {
        val settings = createSettings(backgroundScope)
        val checkIns = CheckInRepository(db, logicalDay, categories, settings)
        categories.activateFromCatalog(listOf("agua", "sono"))
        val (agua, sono) = categories.observeAll().first()
        val today = LocalDate.of(2026, 12, 19)
        val yesterday = today.minusDays(1)
        checkIns.answer(today, agua.id, AnswerValue.Number(7.0))
        checkIns.answer(today, sono.id, AnswerValue.Number(8.0))
        checkIns.answer(yesterday, agua.id, AnswerValue.Number(3.0))

        checkIns.clearAnswer(today, agua.id)

        val state = checkIns.observeDay(today).first()
        assertNull(state.answers[agua.id])
        assertEquals(AnswerValue.Number(8.0), state.answers[sono.id]?.value)
        assertEquals(1, state.answeredCount)
        assertEquals(AnswerValue.Number(3.0), checkIns.observeDay(yesterday).first().answers[agua.id]?.value)
    }

    @Test
    fun clearAnswer_thenAnswerAgain_savesTheNewValue() = runTest {
        val settings = createSettings(backgroundScope)
        val checkIns = CheckInRepository(db, logicalDay, categories, settings)
        categories.activateFromCatalog(listOf("agua"))
        val agua = categories.observeAll().first().single()
        val today = LocalDate.of(2026, 12, 19)

        checkIns.answer(today, agua.id, AnswerValue.Number(7.0))
        checkIns.clearAnswer(today, agua.id)
        checkIns.answer(today, agua.id, AnswerValue.Number(9.0))

        assertEquals(AnswerValue.Number(9.0), checkIns.observeDay(today).first().answers[agua.id]?.value)
    }

    @Test
    fun clearAnswer_followsTheSameEditRuleAsAnswer() = runTest {
        val settings = createSettings(backgroundScope)
        val checkIns = CheckInRepository(db, logicalDay, categories, settings)
        categories.activateFromCatalog(listOf("agua"))
        val agua = categories.observeAll().first().single()
        val oldDay = LocalDate.of(2026, 12, 10)

        // Dia antigo ainda aberto para edição: o check-in foi concluído.
        currentLocal = LocalDateTime.of(2026, 12, 10, 12, 0)
        checkIns.answer(oldDay, agua.id, AnswerValue.Number(7.0))
        currentLocal = LocalDateTime.of(2026, 12, 19, 12, 0)
        assertFailsWith<OutsideCheckInWindow> { checkIns.clearAnswer(oldDay, agua.id) }
        assertEquals(AnswerValue.Number(7.0), checkIns.observeDay(oldDay).first().answers[agua.id]?.value)

        currentLocal = LocalDateTime.of(2026, 12, 10, 12, 0)
        checkIns.complete(oldDay)
        currentLocal = LocalDateTime.of(2026, 12, 19, 12, 0)
        checkIns.clearAnswer(oldDay, agua.id)
        assertNull(checkIns.observeDay(oldDay).first().answers[agua.id])
    }

    @Test
    fun answeredCount_usesTheSharedAnsweredCriterion() {
        assertTrue(Answer(AnswerValue.Number(1.0), skipped = false).isAnswered())
        assertTrue(Answer(null, skipped = true).isAnswered())
        assertFalse(Answer(null, skipped = false).isAnswered())
        assertFalse((null as Answer?).isAnswered())
    }

    @Test
    fun addToNumber_accumulates() = runTest {
        val settings = createSettings(backgroundScope)
        val checkIns = CheckInRepository(db, logicalDay, categories, settings)
        categories.activateFromCatalog(listOf("agua"))
        val agua = categories.observeAll().first().single()

        checkIns.addToNumber(agua.id, 250.0)
        checkIns.addToNumber(agua.id, 500.0)
        val state = checkIns.observeDay(LocalDate.of(2026, 12, 19)).first()
        assertEquals(AnswerValue.Number(750.0), state.answers[agua.id]?.value)
    }

    @Test
    fun addToNumber_afterSkip_startsFromZero() = runTest {
        val settings = createSettings(backgroundScope)
        val checkIns = CheckInRepository(db, logicalDay, categories, settings)
        categories.activateFromCatalog(listOf("agua"))
        val agua = categories.observeAll().first().single()
        val today = LocalDate.of(2026, 12, 19)

        checkIns.skip(today, agua.id)
        checkIns.addToNumber(agua.id, 250.0)
        val state = checkIns.observeDay(today).first()
        assertEquals(AnswerValue.Number(250.0), state.answers[agua.id]?.value)
        assertFalse(state.answers[agua.id]!!.skipped)
    }

    @Test
    fun complete_outsideWindow_throws() = runTest {
        val settings = createSettings(backgroundScope)
        val checkIns = CheckInRepository(db, logicalDay, categories, settings)
        assertFailsWith<OutsideCheckInWindow> {
            checkIns.complete(LocalDate.of(2026, 12, 15))
        }
    }

    @Test
    fun complete_insideWindow_ok() = runTest {
        val settings = createSettings(backgroundScope)
        val checkIns = CheckInRepository(db, logicalDay, categories, settings)
        val day = LocalDate.of(2026, 12, 16)
        checkIns.complete(day)
        assertTrue(checkIns.observeDay(day).first().completed)
    }

    @Test
    fun setPaused_outsideWindow_throws() = runTest {
        val settings = createSettings(backgroundScope)
        val checkIns = CheckInRepository(db, logicalDay, categories, settings)
        assertFailsWith<OutsideCheckInWindow> {
            checkIns.setPaused(LocalDate.of(2026, 12, 15), true)
        }
    }

    @Test
    fun canEditAnswers_oldCompletedDay_true() = runTest {
        val settings = createSettings(backgroundScope)
        val checkIns = CheckInRepository(db, logicalDay, categories, settings)
        currentLocal = LocalDateTime.of(2026, 12, 10, 12, 0)
        checkIns.complete(LocalDate.of(2026, 12, 10))

        currentLocal = LocalDateTime.of(2026, 12, 19, 12, 0)
        assertTrue(checkIns.canEditAnswers(LocalDate.of(2026, 12, 10)))
    }

    @Test
    fun canEditAnswers_oldNeverCompleted_false() = runTest {
        val settings = createSettings(backgroundScope)
        val checkIns = CheckInRepository(db, logicalDay, categories, settings)
        assertFalse(checkIns.canEditAnswers(LocalDate.of(2026, 12, 10)))
    }

    @Test
    fun missedDays_listsUpToThreeBack() = runTest {
        val settings = createSettings(backgroundScope)
        settings.completeOnboarding(LocalDate.of(2026, 12, 10))
        val checkIns = CheckInRepository(db, logicalDay, categories, settings)

        checkIns.setPaused(LocalDate.of(2026, 12, 17), true)
        val missed = checkIns.observeMissedDays().first()
        assertEquals(listOf(LocalDate.of(2026, 12, 18), LocalDate.of(2026, 12, 16)), missed)
    }

    @Test
    fun missedDays_respectsFirstDay() = runTest {
        val settings = createSettings(backgroundScope)
        settings.completeOnboarding(LocalDate.of(2026, 12, 18))
        val checkIns = CheckInRepository(db, logicalDay, categories, settings)

        val missed = checkIns.observeMissedDays().first()
        assertEquals(listOf(LocalDate.of(2026, 12, 18)), missed)
    }


    @Test
    fun toggleYesNo_preservesNote() = runTest {
        val settings = createSettings(backgroundScope)
        val checkIns = CheckInRepository(db, logicalDay, categories, settings)
        categories.activateFromCatalog(listOf("alimentacao"))
        val cat = categories.observeAll().first().single()
        val today = LocalDate.of(2026, 12, 19)
        checkIns.answer(today, cat.id, AnswerValue.YesNo(true, "salada"))

        assertTrue(checkIns.toggleYesNo(cat.id))

        val state = checkIns.observeDay(today).first()
        assertEquals(AnswerValue.YesNo(false, "salada"), state.answers[cat.id]?.value)
    }


    @Test
    fun observeDay_putsDaySummaryLast() = runTest {
        val settings = createSettings(backgroundScope)
        val checkIns = CheckInRepository(db, logicalDay, categories, settings)
        categories.activateFromCatalog(listOf("resumo"))
        categories.activateFromCatalog(listOf("agua"))
        categories.activateFromCatalog(listOf("humor"))

        val state = checkIns.observeDay(LocalDate.of(2026, 12, 19)).first()

        assertEquals(listOf("agua", "humor", "resumo"), state.categories.map { it.catalogKey })
    }
}

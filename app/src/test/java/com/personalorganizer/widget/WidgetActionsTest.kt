package com.personalorganizer.widget

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.repo.CategoryDraft
import com.personalorganizer.data.repo.CategoryRepository
import com.personalorganizer.data.repo.CheckInRepository
import com.personalorganizer.data.settings.SettingsRepository
import com.personalorganizer.domain.habit.isFulfilled
import com.personalorganizer.domain.model.Answer
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.domain.model.Frequency
import com.personalorganizer.domain.model.HabitRule
import com.personalorganizer.domain.model.appJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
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
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class WidgetActionsTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val sp = ZoneId.of("America/Sao_Paulo")
    private var currentLocal = LocalDateTime.of(2026, 12, 20, 12, 0)
    private lateinit var db: AppDatabase
    private lateinit var logicalDay: LogicalDay
    private lateinit var categories: CategoryRepository
    private lateinit var checkIns: CheckInRepository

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
        val ds = PreferenceDataStoreFactory.create(
            produceFile = { File(tempFolder.newFolder(), "settings.preferences_pb") },
        )
        checkIns = CheckInRepository(db, logicalDay, categories, SettingsRepository(ds))
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun rapidAdds_allCounted() = runTest {
        categories.activateFromCatalog(listOf("agua"))
        val agua = categories.observeAll().first().single()

        val jobs = (1..3).map {
            async(Dispatchers.IO) {
                checkIns.addToNumber(agua.id, 250.0)
            }
        }
        jobs.awaitAll()

        val entry = assertNotNull(db.entries().get(LocalDate.of(2026, 12, 20).toEpochDay(), agua.id))
        val value = appJson.decodeFromString<AnswerValue>(entry.valueJson!!) as AnswerValue.Number
        assertEquals(750.0, value.value)
        val rule = appJson.decodeFromString<HabitRule>(entry.ruleJson)
        assertEquals(2000.0, rule.goal)
    }

    @Test
    fun toggle_noneToTrue() = runTest {
        val id = categories.create(
            CategoryDraft(
                name = "Vitaminas",
                emoji = "💊",
                colorIndex = 2,
                prompt = "Tomou?",
                config = CategoryConfig.YesNo,
                frequency = Frequency.Daily,
            ),
        )

        checkIns.toggleYesNo(id)

        val today = LocalDate.of(2026, 12, 20)
        val state = checkIns.observeDay(today).first()
        assertEquals(AnswerValue.YesNo(true), state.answers[id]?.value)
    }

    @Test
    fun toggle_trueToFalse() = runTest {
        val id = categories.create(
            CategoryDraft(
                name = "Vitaminas",
                emoji = "💊",
                colorIndex = 2,
                prompt = "Tomou?",
                config = CategoryConfig.YesNo,
                frequency = Frequency.Daily,
            ),
        )
        val cat = assertNotNull(categories.get(id))

        checkIns.toggleYesNo(id)
        val today = LocalDate.of(2026, 12, 20)
        assertEquals(true, isFulfilled(cat.type, checkIns.observeDay(today).first().answers[id], cat.rule()))

        checkIns.toggleYesNo(id)
        val after = checkIns.observeDay(today).first().answers[id]
        assertEquals(AnswerValue.YesNo(false), after?.value)
        assertEquals(false, isFulfilled(cat.type, after, cat.rule()))
    }

    @Test
    fun actions_useLogicalToday() = runTest {
        currentLocal = LocalDateTime.of(2026, 12, 20, 2, 0)
        categories.activateFromCatalog(listOf("agua"))
        val agua = categories.observeAll().first().single()

        checkIns.addToNumber(agua.id, 250.0)

        val dec19 = LocalDate.of(2026, 12, 19).toEpochDay()
        val dec20 = LocalDate.of(2026, 12, 20).toEpochDay()
        assertNotNull(db.entries().get(dec19, agua.id))
        assertEquals(null, db.entries().get(dec20, agua.id))
    }

    @Test
    fun addToNumber_refusesArchivedCategory() = runTest {
        categories.activateFromCatalog(listOf("agua"))
        val agua = categories.observeAll().first().single()
        categories.archive(agua.id)

        val wrote = checkIns.addToNumber(agua.id, 250.0)

        assertFalse(wrote)
        assertEquals(null, db.entries().get(LocalDate.of(2026, 12, 20).toEpochDay(), agua.id))
    }

    @Test
    fun addToNumber_refusesMismatchedType() = runTest {
        val yesNoId = categories.create(
            CategoryDraft(
                name = "Vitaminas",
                emoji = "💊",
                colorIndex = 2,
                prompt = "Tomou?",
                config = CategoryConfig.YesNo,
                frequency = Frequency.Daily,
            ),
        )

        val wrote = checkIns.addToNumber(yesNoId, 1.0)

        assertFalse(wrote)
        assertEquals(null, db.entries().get(LocalDate.of(2026, 12, 20).toEpochDay(), yesNoId))
    }

    @Test
    fun toggleYesNo_refusesArchivedCategory() = runTest {
        val id = categories.create(
            CategoryDraft(
                name = "Vitaminas",
                emoji = "💊",
                colorIndex = 2,
                prompt = "Tomou?",
                config = CategoryConfig.YesNo,
                frequency = Frequency.Daily,
            ),
        )
        categories.archive(id)

        val wrote = checkIns.toggleYesNo(id)

        assertFalse(wrote)
        assertEquals(null, db.entries().get(LocalDate.of(2026, 12, 20).toEpochDay(), id))
    }

    @Test
    fun toggleYesNo_refusesMismatchedType() = runTest {
        categories.activateFromCatalog(listOf("agua"))
        val agua = categories.observeAll().first().single()

        val wrote = checkIns.toggleYesNo(agua.id)

        assertFalse(wrote)
        assertEquals(null, db.entries().get(LocalDate.of(2026, 12, 20).toEpochDay(), agua.id))
    }
}

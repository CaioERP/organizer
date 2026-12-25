package com.personalorganizer.feature.training.history

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.AppContainer
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.WorkoutSessionEntity
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.ui.theme.OrganizerTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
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

@RunWith(RobolectricTestRunner::class)
class WorkoutDaySectionTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val composeRule = createComposeRule()

    private val sp = ZoneId.of("America/Sao_Paulo")
    private val today = LocalDate.of(2026, 12, 19)
    private val clock = Clock.fixed(LocalDateTime.of(2026, 12, 19, 12, 0).atZone(sp).toInstant(), sp)
    private lateinit var db: AppDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var container: AppContainer

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { File(tempFolder.newFolder(), "workout_day_test.preferences_pb") },
        )
        container = AppContainer(
            context = context,
            clock = clock,
            zone = { sp },
            db = db,
            dataStore = dataStore,
            appScope = scope,
        )
    }

    @After
    fun tearDown() {
        db.close()
        scope.cancel()
    }

    private suspend fun insertSession(
        day: LocalDate,
        name: String,
        startHour: Int,
        startMinute: Int,
        durationSeconds: Long,
        finished: Boolean = true,
    ): Long {
        val start = day.atTime(startHour, startMinute).atZone(sp).toInstant().toEpochMilli()
        val end = if (finished) start + durationSeconds * 1_000L else null
        return db.sessions().insertSession(
            WorkoutSessionEntity(
                workoutId = null,
                name = name,
                epochDay = day.toEpochDay(),
                startedAt = start,
                endedAt = end,
                lastActivityAt = end ?: start,
            ),
        )
    }

    @Test
    fun daySection_twoWorkouts_listedByStart() {
        val day = LocalDate.of(2026, 12, 18)
        val opened = mutableListOf<Long>()
        val (secondId, firstId) = runBlocking {
            val second = insertSession(day, "Treino avulso", 18, 40, 51 * 60 + 40L)
            val first = insertSession(day, "Treino A", 7, 15, 20L)
            insertSession(day, "Em andamento", 20, 0, 0L, finished = false)
            second to first
        }

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                WorkoutDaySection(day = day, container = container, onOpenSession = { opened += it })
            }
        }

        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Treinos").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Treinos").assertIsDisplayed()
        composeRule.onNodeWithText("2").assertIsDisplayed()
        composeRule.onNodeWithText("Treino A").assertIsDisplayed()
        composeRule.onNodeWithText("07:15, 1 min").assertIsDisplayed()
        composeRule.onNodeWithText("Treino avulso").assertIsDisplayed()
        composeRule.onNodeWithText("18:40, 52 min").assertIsDisplayed()
        composeRule.onNodeWithText("Em andamento").assertDoesNotExist()

        composeRule.onNodeWithText("Treino A").performClick()
        composeRule.onNodeWithText("Treino avulso").performClick()
        assertEquals(listOf(firstId, secondId), opened)
    }

    @Test
    fun daySection_without_isAbsent() {
        val day = LocalDate.of(2026, 12, 18)
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                WorkoutDaySection(day = day, container = container, onOpenSession = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Treinos").assertDoesNotExist()
    }

    @Test
    fun daySection_futureDay_isAbsent() {
        val future = today.plusDays(3)
        runBlocking {
            insertSession(future, "Treino futuro", 10, 0, 45 * 60L)
        }
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                WorkoutDaySection(day = future, container = container, onOpenSession = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Treinos").assertDoesNotExist()
        composeRule.onNodeWithText("Treino futuro").assertDoesNotExist()
    }
}

package com.personalorganizer.feature.training.history

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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
import com.personalorganizer.testing.CloseAfterUiRule
import com.personalorganizer.testing.waitForText
import com.personalorganizer.ui.theme.OrganizerTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
import java.util.concurrent.Executors
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class WorkoutDaySectionTest {
    @get:Rule(order = 0)
    val cleanup = CloseAfterUiRule()

    @get:Rule(order = 1)
    val tempFolder = TemporaryFolder()

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val sp = ZoneId.of("America/Sao_Paulo")
    private val today = LocalDate.of(2026, 12, 19)
    private val clock = Clock.fixed(LocalDateTime.of(2026, 12, 19, 12, 0).atZone(sp).toInstant(), sp)
    private lateinit var db: AppDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var container: AppContainer

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val queryExecutor = Executors.newSingleThreadExecutor()
        cleanup.onClose { queryExecutor.shutdownNow() }
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor(queryExecutor)
            .build()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { File(tempFolder.newFolder(), "workout_day_test.preferences_pb") },
        )
        cleanup.onClose { scope.cancel() }
        container = cleanup.register(
            AppContainer(
                context = context,
                clock = clock,
                zone = { sp },
                db = db,
                dataStore = dataStore,
                appScope = scope,
            ),
        )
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

        composeRule.waitForText("Treinos")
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
        val controlDay = today.minusDays(2)
        val day = LocalDate.of(2026, 12, 18)
        runBlocking {
            insertSession(controlDay, "Treino controle", 9, 0, 30 * 60L)
        }
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                Column {
                    WorkoutDaySection(day = day, container = container, onOpenSession = {})
                    WorkoutDaySection(day = controlDay, container = container, onOpenSession = {})
                }
            }
        }
        composeRule.waitForText("Treino controle")
        runBlocking { container.history.observeOn(day).first() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Treino controle").assertIsDisplayed()
        composeRule.onAllNodesWithText("Treinos").assertCountEquals(1)
    }

    @Test
    fun daySection_futureDay_isAbsent() {
        val controlDay = today.minusDays(2)
        val future = today.plusDays(3)
        runBlocking {
            insertSession(controlDay, "Treino controle", 9, 0, 30 * 60L)
            insertSession(future, "Treino futuro", 10, 0, 45 * 60L)
        }
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                Column {
                    WorkoutDaySection(day = future, container = container, onOpenSession = {})
                    WorkoutDaySection(day = controlDay, container = container, onOpenSession = {})
                }
            }
        }
        composeRule.waitForText("Treino controle")
        // Com o executor sequencial do Room, compor `future` antes de `controlDay` e concluir uma consulta
        // após ele garante que qualquer consulta pendente do dia futuro já respondeu antes da asserção.
        runBlocking { container.history.observeOn(future).first() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Treino controle").assertIsDisplayed()
        composeRule.onAllNodesWithText("Treinos").assertCountEquals(1)
        composeRule.onNodeWithText("Treino futuro").assertDoesNotExist()
    }
}

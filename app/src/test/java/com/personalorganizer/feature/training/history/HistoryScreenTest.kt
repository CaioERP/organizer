package com.personalorganizer.feature.training.history

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.compose.runtime.CompositionLocalProvider
import com.personalorganizer.ui.common.OrganizerIconButton
import com.personalorganizer.ui.icons.OrganizerIcons
import org.robolectric.annotation.GraphicsMode
import androidx.compose.ui.platform.AccessibilityManager
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.AppContainer
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.repo.ExerciseDraft
import com.personalorganizer.data.repo.HistoryEntry
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.domain.workout.SetValues
import com.personalorganizer.domain.workout.StartResult
import com.personalorganizer.testing.CloseAfterUiRule
import com.personalorganizer.testing.waitForText
import com.personalorganizer.testing.waitUntilIdle
import com.personalorganizer.ui.theme.OrganizerTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class HistoryScreenTest {
    @get:Rule(order = 0)
    val cleanup = CloseAfterUiRule()

    @get:Rule(order = 1)
    val tempFolder = TemporaryFolder()

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val sp = ZoneId.of("America/Sao_Paulo")
    private val today = LocalDate.of(2026, 12, 24)
    private var now: Instant = LocalDateTime.of(2026, 12, 24, 21, 0).atZone(sp).toInstant()

    private val clock = object : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = this
        override fun instant(): Instant = now
    }

    private val container: AppContainer by lazy {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val file = File(tempFolder.newFolder(), "history_test.preferences_pb")
        cleanup.onClose { scope.cancel() }
        cleanup.register(
            AppContainer(
                context = context,
                clock = clock,
                zone = { sp },
                db = db,
                dataStore = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file }),
                appScope = scope,
            ),
        )
    }

    private fun instant(year: Int, month: Int, day: Int, hour: Int, minute: Int = 0): Instant =
        LocalDateTime.of(year, month, day, hour, minute).atZone(sp).toInstant()

    private suspend fun own(
        name: String,
        type: ExerciseType = ExerciseType.LOAD_REPS,
        muscle: MuscleGroup = MuscleGroup.CHEST,
    ): Long = container.exercises.create(
        ExerciseDraft(
            name = name,
            muscle = muscle,
            type = type,
            equipment = if (type == ExerciseType.LOAD_REPS) Equipment.BARBELL else null,
            loadStepGrams = 2_500,
            note = null,
            defaultRestSeconds = 90,
        ),
    )

    private suspend fun doneWorkout(
        name: String?,
        start: Instant,
        end: Instant,
        exerciseId: Long,
        values: SetValues,
    ): Long {
        now = start
        val workoutId = name?.let { n ->
            container.workouts.create(n).also { w ->
                container.workouts.addExercises(w, listOf(exerciseId))
            }
        }
        val sessionId = (container.sessions.start(workoutId) as StartResult.Started).id
        if (workoutId == null) {
            container.sessions.addExercises(sessionId, listOf(exerciseId))
        }
        val setId = container.sessions.observeSession(sessionId).first()!!.exercises.first().sets.first().id
        container.sessions.updateValues(setId, values)
        container.sessions.confirm(setId)
        now = end
        assertTrue(container.sessions.finish(sessionId, endedAt = end.toEpochMilli()))
        return sessionId
    }

    @Test
    fun history_loading_isNotEmpty() {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                HistoryContent(
                    state = HistoryUiState(loaded = false, today = today),
                    onBack = {},
                    onOpenSession = {},
                )
            }
        }

        composeRule.onNodeWithText("Histórico").assertIsDisplayed()
        composeRule.onNodeWithText("Os treinos que você finalizar aparecem aqui.").assertDoesNotExist()
    }

    @Test
    fun history_groupsByMonth_yearOnlyWhenDifferent() {
        val decStart = instant(2026, 12, 24, 19, 10)
        val decEnd = instant(2026, 12, 24, 20, 2)
        val oldStart = instant(2025, 11, 5, 18, 0)
        val oldEnd = instant(2025, 11, 5, 18, 45)
        val state = HistoryUiState(
            loaded = true,
            today = today,
            groups = listOf(
                HistoryMonthGroup(
                    month = YearMonth.of(2026, 12),
                    entries = listOf(
                        HistoryEntry(1L, "Treino A", LocalDate.of(2026, 12, 24), decStart.toEpochMilli(), decEnd.toEpochMilli()),
                    ),
                ),
                HistoryMonthGroup(
                    month = YearMonth.of(2025, 11),
                    entries = listOf(
                        HistoryEntry(2L, "Treino B", LocalDate.of(2025, 11, 5), oldStart.toEpochMilli(), oldEnd.toEpochMilli()),
                    ),
                ),
            ),
        )

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                HistoryContent(state = state, onBack = {}, onOpenSession = {})
            }
        }

        composeRule.onNodeWithText("dezembro").assertIsDisplayed()
        composeRule.onNodeWithText("dezembro de 2026").assertDoesNotExist()
        composeRule.onNodeWithText("novembro de 2025").assertIsDisplayed()
        composeRule.onNodeWithText("Treino A").assertIsDisplayed()
        composeRule.onNodeWithText("qui., 24/12, 52 min").assertIsDisplayed()
    }

    @Test
    fun history_row_isOneNode() {
        val start = instant(2026, 12, 24, 19, 10)
        val end = instant(2026, 12, 24, 20, 2)
        val state = HistoryUiState(
            loaded = true,
            today = today,
            groups = listOf(
                HistoryMonthGroup(
                    month = YearMonth.of(2026, 12),
                    entries = listOf(
                        HistoryEntry(1L, "Treino A", LocalDate.of(2026, 12, 24), start.toEpochMilli(), end.toEpochMilli()),
                    ),
                ),
            ),
        )

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                HistoryContent(state = state, onBack = {}, onOpenSession = {})
            }
        }

        val node = composeRule.onNode(
            hasText("Treino A") and hasText("qui., 24/12, 52 min") and hasClickAction(),
        )
        node.assertIsDisplayed()
        assertTrue(node.fetchSemanticsNode().children.isEmpty())
    }

    @Test
    fun detail_showsRecordsOfThatDay() {
        val id = runBlocking {
            val bench = own("Supino")
            doneWorkout("Treino A", instant(2026, 12, 20, 10), instant(2026, 12, 20, 11), bench, SetValues(loadGrams = 40_000, reps = 10))
            val middle = doneWorkout("Treino A", instant(2026, 12, 21, 19, 10), instant(2026, 12, 21, 20, 2), bench, SetValues(loadGrams = 45_000, reps = 10))
            doneWorkout("Treino A", instant(2026, 12, 23, 10), instant(2026, 12, 23, 11), bench, SetValues(loadGrams = 60_000, reps = 10))
            middle
        }

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                SessionDetailScreen(
                    sessionId = id,
                    container = container,
                    onBack = {},
                    onEdit = {},
                    onOpenExercise = null,
                )
            }
        }

        composeRule.waitForText("Supino")
        composeRule.onNodeWithText("19:10 às 20:02").assertIsDisplayed()
        composeRule.onNodeWithText("52 min").assertIsDisplayed()
        composeRule.onNodeWithText("450 kg").assertIsDisplayed()
        composeRule.onNodeWithText("Recorde").assertIsDisplayed()
        // SetRow é somente leitura: sem checkbox nem menu/ação de clique na série.
        composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState)).assertCountEquals(0)
        composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions)).assertCountEquals(0)
    }

    @Test
    fun detail_zeroVolume_isOmitted() {
        val id = runBlocking {
            val plank = own("Prancha", ExerciseType.TIME, MuscleGroup.ABS)
            doneWorkout("Core", instant(2026, 12, 24, 19, 10), instant(2026, 12, 24, 20, 2), plank, SetValues(seconds = 60))
        }

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                SessionDetailScreen(
                    sessionId = id,
                    container = container,
                    onBack = {},
                    onEdit = {},
                )
            }
        }

        composeRule.waitForText("Prancha")
        composeRule.onNodeWithText("52 min").assertIsDisplayed()
        composeRule.onNodeWithText("Volume", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("0 kg").assertDoesNotExist()
    }

    @Test
    fun detail_ofDeletedSession_closes() {
        val id = runBlocking {
            val bench = own("Supino")
            doneWorkout("Treino A", instant(2026, 12, 24, 19, 10), instant(2026, 12, 24, 20, 2), bench, SetValues(loadGrams = 40_000, reps = 10))
        }
        var closed = 0

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                SessionDetailScreen(
                    sessionId = id,
                    container = container,
                    onBack = { closed++ },
                    onEdit = {},
                )
            }
        }

        composeRule.waitForText("Supino")
        runBlocking { container.history.delete(id) }

        composeRule.waitUntilIdle { closed == 1 }
    }

    @Test
    fun delete_undo_restores() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            runBlocking {
                val bench = own("Supino")
                val id = doneWorkout("Treino A", instant(2026, 12, 24, 19, 10), instant(2026, 12, 24, 20, 2), bench, SetValues(loadGrams = 40_000, reps = 10))
                val logicalDay = LogicalDay(clock) { sp }
                val vm = HistoryViewModel(container.history, logicalDay, appScope = container.appScope)
                val job = launch { vm.state.collect {} }
                withTimeout(5_000) { vm.state.first { it.loaded && it.groups.size == 1 } }

                vm.deleteSession(id, windowMs = Long.MAX_VALUE)
                withTimeout(5_000) { vm.state.first { it.groups.isEmpty() } }

                vm.undoDelete()
                val restored = withTimeout(5_000) { vm.state.first { it.groups.size == 1 } }
                assertEquals(listOf(id), restored.groups.single().entries.map { it.id })
                assertEquals(1, container.history.observeEntries().first().size)
                job.cancel()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun delete_leavingScreen_writes() {
        val id = runBlocking {
            val bench = own("Supino")
            doneWorkout("Treino A", instant(2026, 12, 24, 19, 10), instant(2026, 12, 24, 20, 2), bench, SetValues(loadGrams = 40_000, reps = 10))
        }
        var show by mutableStateOf(true)
        val neverExpire = object : AccessibilityManager {
            override fun calculateRecommendedTimeoutMillis(
                originalTimeoutMillis: Long,
                containsIcons: Boolean,
                containsText: Boolean,
                containsControls: Boolean,
            ): Long = Long.MAX_VALUE
        }
        composeRule.setContent {
            CompositionLocalProvider(LocalAccessibilityManager provides neverExpire) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    if (show) {
                        HistoryScreen(container = container, onBack = {}, onOpenSession = {}, deletedSessionId = id)
                    }
                }
            }
        }
        composeRule.waitForText("Treino apagado")
        assertTrue(runBlocking { container.history.observeEntries().first() }.isNotEmpty())

        // A tela sai de verdade (a composição é descartada); o temporizador tem prazo infinito e não dispara.
        composeRule.runOnUiThread { show = false }
        composeRule.waitForIdle()

        composeRule.waitUntilIdle(timeoutMillis = 3_000) {
            runBlocking { container.history.observeEntries().first() }.isEmpty()
        }
    }

    @Test
    fun delete_activityStopped_writes() {
        val id = runBlocking {
            val bench = own("Supino")
            doneWorkout("Treino A", instant(2026, 12, 24, 19, 10), instant(2026, 12, 24, 20, 2), bench, SetValues(loadGrams = 40_000, reps = 10))
        }
        val neverExpire = object : AccessibilityManager {
            override fun calculateRecommendedTimeoutMillis(
                originalTimeoutMillis: Long,
                containsIcons: Boolean,
                containsText: Boolean,
                containsControls: Boolean,
            ): Long = Long.MAX_VALUE
        }
        composeRule.setContent {
            CompositionLocalProvider(LocalAccessibilityManager provides neverExpire) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    HistoryScreen(container = container, onBack = {}, onOpenSession = {}, deletedSessionId = id)
                }
            }
        }
        composeRule.waitForText("Treino apagado")
        assertTrue(runBlocking { container.history.observeEntries().first() }.isNotEmpty())

        // O app vai para o fundo com a tela ainda composta: só o ON_STOP pode gravar.
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)

        composeRule.waitUntilIdle(timeoutMillis = 3_000) {
            runBlocking { container.history.observeEntries().first() }.isEmpty()
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun detail_font2_at360dp_noClipping() {
        val id = runBlocking {
            val bench = own("Supino reto com barra longa e pegada aberta")
            doneWorkout("Treino A completo", instant(2026, 12, 24, 19, 10), instant(2026, 12, 24, 20, 2), bench, SetValues(loadGrams = 40_000, reps = 10))
        }

        composeRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, 2f)) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    SessionDetailScreen(
                        sessionId = id,
                        container = container,
                        onBack = {},
                        onEdit = {},
                    )
                }
            }
        }

        composeRule.waitForText("19:10 às 20:02")
        val editBtn = composeRule.onNodeWithText("Editar").assertIsDisplayed().getBoundsInRoot()
        assertTrue(editBtn.right <= 360.dp, "Editar clipped: $editBtn")
        val moreBtn = composeRule.onNodeWithContentDescription("Mais opções").assertIsDisplayed().getBoundsInRoot()
        assertTrue(moreBtn.right <= 360.dp, "More clipped: $moreBtn")
    }

    @Test
    fun history_andDetail_roundDurationSameAsCheckIn() {
        val start51m40s = instant(2026, 12, 24, 19, 0)
        val end51m40s = start51m40s.plusSeconds(51 * 60 + 40)
        val start20s = instant(2026, 12, 23, 18, 0)
        val end20s = start20s.plusSeconds(20)
        val state = HistoryUiState(
            loaded = true,
            today = today,
            groups = listOf(
                HistoryMonthGroup(
                    month = YearMonth.of(2026, 12),
                    entries = listOf(
                        HistoryEntry(1L, "Treino A", LocalDate.of(2026, 12, 24), start51m40s.toEpochMilli(), end51m40s.toEpochMilli()),
                        HistoryEntry(2L, "Treino B", LocalDate.of(2026, 12, 23), start20s.toEpochMilli(), end20s.toEpochMilli()),
                    ),
                ),
            ),
        )

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                HistoryContent(state = state, onBack = {}, onOpenSession = {})
            }
        }

        composeRule.onNodeWithText("qui., 24/12, 52 min").assertIsDisplayed()
        composeRule.onNodeWithText("qua., 23/12, 1 min").assertIsDisplayed()
    }

    @Test
    fun detail_confirmDelete_survivesRotation_doubleTapDeletesOnce_andFailureDoesNotCrash() {
        val id = runBlocking {
            val bench = own("Supino")
            doneWorkout("Treino A", instant(2026, 12, 24, 19, 10), instant(2026, 12, 24, 20, 2), bench, SetValues(loadGrams = 40_000, reps = 10))
        }
        val restoration = StateRestorationTester(composeRule)
        var deletedCalls = 0
        var backCalls = 0

        restoration.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                SessionDetailScreen(
                    sessionId = id,
                    container = container,
                    onBack = { backCalls++ },
                    onEdit = {},
                    onDeleted = { deletedCalls++ },
                    confirmDelete = { true },
                )
            }
        }

        composeRule.waitForText("Supino")
        composeRule.onNodeWithContentDescription("Mais opções").performClick()
        composeRule.onNodeWithText("Apagar").performClick()
        composeRule.waitForText("Apagar treino?")

        restoration.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithText("Apagar treino?").assertIsDisplayed()

        composeRule.mainClock.autoAdvance = false
        val confirm = composeRule.onNodeWithText("Apagar")
        confirm.performClick()
        confirm.performClick()
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        assertEquals(1, deletedCalls)
        assertEquals(0, backCalls)
    }

    @Test
    fun detail_confirmDeleteFailure_doesNotCrash() {
        val id = runBlocking {
            val bench = own("Supino")
            doneWorkout("Treino A", instant(2026, 12, 24, 19, 10), instant(2026, 12, 24, 20, 2), bench, SetValues(loadGrams = 40_000, reps = 10))
        }
        container.db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_delete BEFORE DELETE ON workout_sessions BEGIN SELECT RAISE(ABORT, 'falha'); END",
        )
        var backCalls = 0
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                SessionDetailScreen(
                    sessionId = id,
                    container = container,
                    onBack = { backCalls++ },
                    onEdit = {},
                    onDeleted = null,
                    confirmDelete = { true },
                )
            }
        }

        composeRule.waitForText("Supino")
        composeRule.onNodeWithContentDescription("Mais opções").performClick()
        composeRule.onNodeWithText("Apagar").performClick()
        composeRule.waitForText("Apagar treino?")
        composeRule.onNodeWithText("Apagar").performClick()
        composeRule.waitForText("Não foi possível apagar")

        assertEquals(0, backCalls)
        assertEquals(1, runBlocking { container.history.observeEntries().first().size })
    }

    @Test
    fun history_deleteFailure_showsSnackbarAndRestoresRow() {
        val id = runBlocking {
            val bench = own("Supino")
            doneWorkout("Treino A", instant(2026, 12, 24, 19, 10), instant(2026, 12, 24, 20, 2), bench, SetValues(loadGrams = 40_000, reps = 10))
        }
        container.db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_delete BEFORE DELETE ON workout_sessions BEGIN SELECT RAISE(ABORT, 'falha'); END",
        )
        var show by mutableStateOf(true)
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                if (show) {
                    HistoryScreen(container = container, onBack = {}, onOpenSession = {}, deletedSessionId = id)
                }
            }
        }
        composeRule.waitForText("Treino apagado")

        composeRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)

        composeRule.waitForText("Não foi possível apagar")
        composeRule.waitForText("Treino A")
        assertEquals(1, runBlocking { container.history.observeEntries().first().size })
    }

    @Test
    fun delete_rotation_doesNotWrite() {
        val id = runBlocking {
            val bench = own("Supino")
            doneWorkout("Treino A", instant(2026, 12, 24, 19, 10), instant(2026, 12, 24, 20, 2), bench, SetValues(loadGrams = 40_000, reps = 10))
        }
        val neverExpire = object : AccessibilityManager {
            override fun calculateRecommendedTimeoutMillis(
                originalTimeoutMillis: Long,
                containsIcons: Boolean,
                containsText: Boolean,
                containsControls: Boolean,
            ): Long = Long.MAX_VALUE
        }
        composeRule.setContent {
            CompositionLocalProvider(LocalAccessibilityManager provides neverExpire) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    HistoryScreen(container = container, onBack = {}, onOpenSession = {}, deletedSessionId = id)
                }
            }
        }
        composeRule.waitForText("Treino apagado")

        composeRule.activityRule.scenario.recreate()
        composeRule.waitForIdle()

        assertEquals(1, runBlocking { container.history.observeEntries().first().size })
    }

    @Test
    fun delete_afterRecreation_undoRemainsAvailableAndRestores() {
        val id = runBlocking {
            val bench = own("Supino")
            doneWorkout("Treino A", instant(2026, 12, 24, 19, 10), instant(2026, 12, 24, 20, 2), bench, SetValues(loadGrams = 40_000, reps = 10))
        }
        val store = ViewModelStore()
        val owner = object : ViewModelStoreOwner {
            override val viewModelStore: ViewModelStore = store
        }
        val vm = androidx.lifecycle.ViewModelProvider(
            owner,
            object : androidx.lifecycle.ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T =
                    HistoryViewModel(container.history, LogicalDay(clock) { sp }, appScope = container.appScope) as T
            },
        )[HistoryViewModel::class.java]
        vm.deleteSession(id, windowMs = Long.MAX_VALUE)

        composeRule.setContent {
            CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    HistoryScreen(container = container, onBack = {}, onOpenSession = {})
                }
            }
        }

        composeRule.waitForText("Treino apagado")
        composeRule.onNodeWithText("Desfazer").assertIsDisplayed().performClick()
        composeRule.waitForText("Treino A")
        assertEquals(1, runBlocking { container.history.observeEntries().first().size })
        store.clear()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun history_exportIcon_isNotArrowUp() {
        val start = instant(2026, 12, 24, 19, 10)
        val end = instant(2026, 12, 24, 20, 2)
        val state = HistoryUiState(
            loaded = true,
            today = today,
            groups = listOf(
                HistoryMonthGroup(
                    month = YearMonth.of(2026, 12),
                    entries = listOf(HistoryEntry(1L, "Treino A", LocalDate.of(2026, 12, 24), start.toEpochMilli(), end.toEpochMilli())),
                ),
            ),
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                Column(modifier = androidx.compose.ui.Modifier.background(MaterialTheme.colorScheme.background)) {
                    Box(modifier = androidx.compose.ui.Modifier.background(MaterialTheme.colorScheme.background)) {
                        OrganizerIconButton(
                            icon = OrganizerIcons.ArrowUp,
                            contentDescription = "Seta de referência",
                            onClick = {},
                        )
                    }
                    HistoryContent(state = state, onBack = {}, onOpenSession = {})
                }
            }
        }

        val refBmp = composeRule.onNodeWithContentDescription("Seta de referência").captureToImage().asAndroidBitmap()
        val exportBmp = composeRule.onNodeWithContentDescription("Exportar para planilha").captureToImage().asAndroidBitmap()
        val refPixels = IntArray(refBmp.width * refBmp.height).also {
            refBmp.getPixels(it, 0, refBmp.width, 0, 0, refBmp.width, refBmp.height)
        }
        val exportPixels = IntArray(exportBmp.width * exportBmp.height).also {
            exportBmp.getPixels(it, 0, exportBmp.width, 0, 0, exportBmp.width, exportBmp.height)
        }
        assertTrue(!refPixels.contentEquals(exportPixels), "Exportar não pode usar a seta para cima")
    }
}

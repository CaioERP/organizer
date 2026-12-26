package com.personalorganizer.feature.training.history

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityOptionsCompat
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.AppContainer
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.repo.ExerciseDraft
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.workout.ConfirmResult
import com.personalorganizer.domain.workout.CsvRow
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
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.OutputStream
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class HistoryExportTest {
    @get:Rule(order = 0)
    val cleanup = CloseAfterUiRule()

    @get:Rule(order = 1)
    val tempFolder = TemporaryFolder()

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val sp = ZoneId.of("America/Sao_Paulo")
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
        val file = File(tempFolder.newFolder(), "export_test.preferences_pb")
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

    private lateinit var provider: FakeExportDocumentsProvider
    private lateinit var registry: TestCreateDocumentRegistry
    private val registryOwner by lazy {
        object : ActivityResultRegistryOwner {
            override val activityResultRegistry: ActivityResultRegistry get() = registry
        }
    }

    @Before
    fun setUp() {
        at(24, 12)
        provider = FakeExportDocumentsProvider.install(tempFolder.newFolder("export_docs"))
        registry = TestCreateDocumentRegistry()
    }

    private fun at(day: Int, hour: Int, minute: Int = 0) {
        now = LocalDateTime.of(2026, 12, day, hour, minute).atZone(sp).toInstant()
    }

    private fun muscleLabel(muscle: MuscleGroup): String = when (muscle) {
        MuscleGroup.CHEST -> "Peito"
        MuscleGroup.BACK -> "Costas"
        MuscleGroup.ABS -> "Abdômen"
        else -> muscle.name
    }

    private fun typeLabel(type: ExerciseType): String = when (type) {
        ExerciseType.LOAD_REPS -> "Carga e repetições"
        ExerciseType.BODYWEIGHT -> "Peso do corpo"
        ExerciseType.TIME -> "Tempo"
        ExerciseType.CARDIO -> "Cardio"
    }

    private suspend fun own(
        name: String,
        muscle: MuscleGroup = MuscleGroup.CHEST,
        type: ExerciseType = ExerciseType.LOAD_REPS,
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

    private suspend fun finishWorkout(
        workoutName: String? = null,
        exerciseId: Long,
        values: SetValues = SetValues(loadGrams = 40_000, reps = 10),
    ): Long {
        val workoutId = workoutName?.let { name ->
            container.workouts.create(name).also { w ->
                container.workouts.addExercises(w, listOf(exerciseId))
            }
        }
        val sessionId = assertIs<StartResult.Started>(container.sessions.start(workoutId)).id
        if (workoutId == null) {
            container.sessions.addExercises(sessionId, listOf(exerciseId))
        }
        val setId = container.sessions.observeSession(sessionId).first()!!.exercises.single().sets.first().id
        container.sessions.updateValues(setId, values)
        assertIs<ConfirmResult.Confirmed>(container.sessions.confirm(setId))
        now = now.plusSeconds(3_600)
        assertTrue(container.sessions.finish(sessionId, endedAt = now.toEpochMilli()))
        return sessionId
    }

    @Test
    fun export_ignoresRunningWorkout() = runBlocking {
        val supino = own("Supino")
        finishWorkout(exerciseId = supino, values = SetValues(loadGrams = 40_000, reps = 10))

        at(24, 18)
        val runningId = assertIs<StartResult.Started>(container.sessions.start(null)).id
        container.sessions.addExercises(runningId, listOf(supino))
        val runningSet = container.sessions.observeSession(runningId).first()!!.exercises.single().sets.first().id
        container.sessions.updateValues(runningSet, SetValues(loadGrams = 80_000, reps = 5))
        assertIs<ConfirmResult.Confirmed>(container.sessions.confirm(runningSet))

        val rows = container.history.exportRows(::muscleLabel, ::typeLabel)

        assertEquals(
            listOf(
                CsvRow(
                    day = LocalDate.of(2026, 12, 24),
                    workout = "Treino avulso",
                    exercise = "Supino",
                    muscle = "Peito",
                    type = "Carga e repetições",
                    setNumber = 1,
                    warmup = false,
                    values = SetValues(loadGrams = 40_000, reps = 10),
                ),
            ),
            rows,
        )
    }

    @Test
    fun export_oldestFirst_andSetNumberStartsAtOnePerTypeAndExercise() = runBlocking {
        val supino = own("Supino", MuscleGroup.CHEST, ExerciseType.LOAD_REPS)
        val remada = own("Remada", MuscleGroup.BACK, ExerciseType.LOAD_REPS)
        val workoutA = container.workouts.create("Treino A")
        container.workouts.addExercises(workoutA, listOf(supino, remada))

        at(24, 18)
        val newerId = assertIs<StartResult.Started>(container.sessions.start(workoutA)).id
        val newerSession = container.sessions.observeSession(newerId).first()!!
        container.sessions.updateValues(newerSession.exercises[0].sets[0].id, SetValues(50_000, 8))
        container.sessions.confirm(newerSession.exercises[0].sets[0].id)
        container.sessions.finish(newerId, endedAt = now.plusSeconds(1_800).toEpochMilli())

        at(22, 9)
        val olderId = assertIs<StartResult.Started>(container.sessions.start(workoutA)).id
        var s = container.sessions.observeSession(olderId).first()!!
        container.sessions.addSet(s.exercises[0].id, warmup = true)
        container.sessions.addSet(s.exercises[0].id, warmup = true)
        container.sessions.addSet(s.exercises[0].id, warmup = false)
        s = container.sessions.observeSession(olderId).first()!!
        val s0Warmup1 = s.exercises[0].sets[0].id
        val s0Warmup2 = s.exercises[0].sets[1].id
        val s0Work1 = s.exercises[0].sets[2].id
        val s0Work2 = s.exercises[0].sets[3].id
        val s1Work = s.exercises[1].sets[0].id
        container.sessions.updateValues(s0Warmup1, SetValues(20_000, 12))
        container.sessions.confirm(s0Warmup1)
        container.sessions.updateValues(s0Warmup2, SetValues(25_000, 8))
        container.sessions.confirm(s0Warmup2)
        container.sessions.updateValues(s0Work1, SetValues(40_000, 10))
        container.sessions.confirm(s0Work1)
        container.sessions.updateValues(s0Work2, SetValues(42_500, 8))
        container.sessions.confirm(s0Work2)
        container.sessions.updateValues(s1Work, SetValues(30_000, 10))
        container.sessions.confirm(s1Work)
        container.sessions.finish(olderId, endedAt = now.plusSeconds(2_400).toEpochMilli())

        val rows = container.history.exportRows(::muscleLabel, ::typeLabel)

        assertEquals(
            listOf(
                CsvRow(LocalDate.of(2026, 12, 22), "Treino A", "Supino", "Peito", "Carga e repetições", 1, true, SetValues(20_000, 12)),
                CsvRow(LocalDate.of(2026, 12, 22), "Treino A", "Supino", "Peito", "Carga e repetições", 2, true, SetValues(25_000, 8)),
                CsvRow(LocalDate.of(2026, 12, 22), "Treino A", "Supino", "Peito", "Carga e repetições", 1, false, SetValues(40_000, 10)),
                CsvRow(LocalDate.of(2026, 12, 22), "Treino A", "Supino", "Peito", "Carga e repetições", 2, false, SetValues(42_500, 8)),
                CsvRow(LocalDate.of(2026, 12, 22), "Treino A", "Remada", "Costas", "Carga e repetições", 1, false, SetValues(30_000, 10)),
                CsvRow(LocalDate.of(2026, 12, 24), "Treino A", "Supino", "Peito", "Carga e repetições", 1, false, SetValues(50_000, 8)),
            ),
            rows,
        )
    }

    @Test
    fun export_usesRecordedNameMuscleAndTypeNotCurrentExercise() = runBlocking {
        val id = own("Prancha", MuscleGroup.ABS, ExerciseType.TIME)
        finishWorkout(exerciseId = id, values = SetValues(seconds = 45))

        val current = container.db.exercises().get(id)!!
        container.db.exercises().update(
            current.copy(
                name = "Prancha alterada",
                muscle = MuscleGroup.BACK,
                type = ExerciseType.BODYWEIGHT,
            ),
        )

        val row = container.history.exportRows(::muscleLabel, ::typeLabel).single()

        assertEquals("Prancha", row.exercise)
        assertEquals("Abdômen", row.muscle)
        assertEquals("Tempo", row.type)
    }

    @Test
    fun export_hiddenWithoutHistory() {
        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    HistoryScreen(container = container, onBack = {}, onOpenSession = {})
                }
            }
        }

        composeRule.waitForText("Os treinos que você finalizar aparecem aqui.")
        composeRule.onNodeWithContentDescription("Exportar para planilha").assertDoesNotExist()
    }

    @Test
    fun export_cancelledPicker_doesNothing() {
        runBlocking { finishWorkout(workoutName = "Treino A", exerciseId = own("Supino")) }
        registry.autoCompleteWith = { null }

        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    HistoryScreen(container = container, onBack = {}, onOpenSession = {})
                }
            }
        }

        composeRule.waitForText("Treino A")
        composeRule.onNodeWithContentDescription("Exportar para planilha").performClick()
        composeRule.waitForIdle()

        assertEquals(listOf("treinos-2026-12-24.csv"), registry.launchedNames)
        assertEquals(listOf("text/csv"), registry.launchedMimeTypes)
        assertTrue(provider.openedModes.isEmpty())
        composeRule.onNodeWithText("Histórico exportado").assertDoesNotExist()
        composeRule.onNodeWithText("Não foi possível exportar").assertDoesNotExist()
    }

    @Test
    fun export_success_writesWtOffMainThreadAndShowsMessage() {
        runBlocking { finishWorkout(workoutName = "Treino A", exerciseId = own("Supino")) }
        val (uri, file) = provider.prepareDocument("treinos.csv")
        registry.autoCompleteWith = { uri }

        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    HistoryScreen(container = container, onBack = {}, onOpenSession = {})
                }
            }
        }

        composeRule.waitForText("Treino A")
        composeRule.onNodeWithContentDescription("Exportar para planilha").performClick()
        composeRule.waitForText("Histórico exportado")

        assertEquals(listOf("wt"), provider.openedModes)
        assertTrue(provider.openedOnBackgroundThread.single())
        val content = file.readBytes().toString(Charsets.UTF_8)
        assertTrue(content.startsWith("\uFEFFdata;treino;exercício;"))
        assertTrue(content.contains("24/12/2026;Treino A;Supino;Peito;Carga e repetições;1;não;40;10;;\r\n"))
    }

    @Test
    fun export_failure_showsMessage() {
        runBlocking { finishWorkout(workoutName = "Treino A", exerciseId = own("Supino")) }
        val (uri, file) = provider.prepareDocument("falha.csv")
        provider.failOpen = true
        registry.autoCompleteWith = { uri }

        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    HistoryScreen(container = container, onBack = {}, onOpenSession = {})
                }
            }
        }

        composeRule.waitForText("Treino A")
        composeRule.onNodeWithContentDescription("Exportar para planilha").performClick()
        composeRule.waitForText("Não foi possível exportar")

        // Documento recém-criado e vazio (0 bytes) é apagado mesmo quando falha na abertura.
        assertFalse(file.exists(), "Documento vazio deveria ser apagado quando o provedor deixa")
        composeRule.onNodeWithContentDescription("Exportar para planilha").assertIsEnabled()

        // Depois de falhar, o botão continua liberado para tentar de novo com sucesso.
        provider.failOpen = false
        val (okUri, okFile) = provider.prepareDocument("ok.csv")
        registry.autoCompleteWith = { okUri }
        composeRule.onNodeWithContentDescription("Exportar para planilha").performClick()
        composeRule.waitForText("Histórico exportado")
        assertTrue(okFile.exists())
    }

    @Test
    fun export_failureBeforeWrite_existingNonEmptyFile_keepsFileAndShowsMessage() {
        runBlocking { finishWorkout(workoutName = "Treino A", exerciseId = own("Supino")) }
        val previousBytes = "data;treino\r\n23/12/2026;Antigo\r\n".toByteArray(Charsets.UTF_8)
        val (uri, file) = provider.prepareDocument("existente.csv", previousBytes)
        provider.failOpen = true
        registry.autoCompleteWith = { uri }

        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    HistoryScreen(container = container, onBack = {}, onOpenSession = {})
                }
            }
        }

        composeRule.waitForText("Treino A")
        composeRule.onNodeWithContentDescription("Exportar para planilha").performClick()
        composeRule.waitForText("Não foi possível exportar")

        assertTrue(file.exists(), "Arquivo existente com conteúdo não pode ser apagado antes da gravação")
        assertEquals(previousBytes.toList(), file.readBytes().toList())
        assertTrue(provider.deleteAttemptedIds.isEmpty())
        assertTrue(provider.queriedSizeOnBackgroundThread.all { it })
        composeRule.onNodeWithContentDescription("Exportar para planilha").assertIsEnabled()
    }

    @Test
    fun export_failureBeforeWrite_emptyFile_deletesFile() {
        runBlocking { finishWorkout(workoutName = "Treino A", exerciseId = own("Supino")) }
        val (uri, file) = provider.prepareDocument("vazio.csv")
        provider.failOpen = true
        registry.autoCompleteWith = { uri }

        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    HistoryScreen(container = container, onBack = {}, onOpenSession = {})
                }
            }
        }

        composeRule.waitForText("Treino A")
        composeRule.onNodeWithContentDescription("Exportar para planilha").performClick()
        composeRule.waitForText("Não foi possível exportar")

        assertFalse(file.exists())
        assertTrue(provider.queriedSizeOnBackgroundThread.all { it })
    }

    @Test
    fun export_failureBeforeWrite_unknownSize_keepsFile() {
        runBlocking { finishWorkout(workoutName = "Treino A", exerciseId = own("Supino")) }
        val (uri, file) = provider.prepareDocument("desconhecido.csv")
        provider.failOpen = true
        provider.unknownSize = true
        registry.autoCompleteWith = { uri }

        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    HistoryScreen(container = container, onBack = {}, onOpenSession = {})
                }
            }
        }

        composeRule.waitForText("Treino A")
        composeRule.onNodeWithContentDescription("Exportar para planilha").performClick()
        composeRule.waitForText("Não foi possível exportar")

        assertTrue(file.exists(), "Tamanho desconhecido não pode ser apagado quando falha antes da escrita")
        assertTrue(provider.deleteAttemptedIds.isEmpty())
    }

    @Test
    fun export_dbFailure_existingNonEmptyFile_keepsFile() {
        runBlocking { finishWorkout(workoutName = "Treino A", exerciseId = own("Supino")) }
        val previousBytes = "conteudo anterior".toByteArray(Charsets.UTF_8)
        val (uri, file) = provider.prepareDocument("db_erro.csv", previousBytes)
        registry.autoCompleteWith = { uri }

        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    HistoryScreen(container = container, onBack = {}, onOpenSession = {})
                }
            }
        }

        composeRule.waitForText("Treino A")
        // Faz a consulta ao banco em exportRows falhar mantendo observeSessions intacta na tela.
        container.db.openHelper.writableDatabase.execSQL("DROP TABLE workout_sets")

        composeRule.onNodeWithContentDescription("Exportar para planilha").performClick()
        composeRule.waitForText("Não foi possível exportar")

        assertTrue(provider.openedModes.isEmpty())
        assertTrue(file.exists())
        assertEquals(previousBytes.toList(), file.readBytes().toList())
        assertTrue(provider.deleteAttemptedIds.isEmpty())
    }

    @Test
    fun export_failureMidWrite_deletesIncompleteFile() {
        runBlocking { finishWorkout(workoutName = "Treino A", exerciseId = own("Supino")) }
        val (uri, file) = provider.prepareDocument("meio.csv", "conteudo anterior".toByteArray(Charsets.UTF_8))
        // Mesmo com tamanho desconhecido na consulta, a abertura ocorreu e começou a escrever -> apaga.
        provider.unknownSize = true
        var bytesWritten = 0
        val context = ApplicationProvider.getApplicationContext<Context>()
        shadowOf(context.contentResolver).registerOutputStream(
            uri,
            object : OutputStream() {
                private val backing = file.outputStream()

                override fun write(b: Int) {
                    if (bytesWritten >= 10) throw IOException("mid-write failure")
                    backing.write(b)
                    bytesWritten++
                }

                override fun write(b: ByteArray, off: Int, len: Int) {
                    val allowed = (10 - bytesWritten).coerceAtLeast(0)
                    if (allowed > 0) {
                        val toWrite = minOf(len, allowed)
                        backing.write(b, off, toWrite)
                        bytesWritten += toWrite
                    }
                    if (len > allowed) throw IOException("mid-write failure")
                }

                override fun flush() {
                    backing.flush()
                    if (bytesWritten > 0) throw IOException("mid-write flush failure")
                }

                override fun close() {
                    backing.close()
                }
            },
        )
        registry.autoCompleteWith = { uri }

        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    HistoryScreen(container = container, onBack = {}, onOpenSession = {})
                }
            }
        }

        composeRule.waitForText("Treino A")
        composeRule.onNodeWithContentDescription("Exportar para planilha").performClick()
        composeRule.waitForText("Não foi possível exportar")

        assertTrue(bytesWritten > 0)
        assertFalse(file.exists(), "Arquivo incompleto aberto e gravado em parte deve ser apagado")
    }

    @Test
    fun export_doubleTap_exportsOnce() {
        runBlocking { finishWorkout(workoutName = "Treino A", exerciseId = own("Supino")) }
        val (uri, _) = provider.prepareDocument("double.csv")
        val openStarted = CountDownLatch(1)
        val allowFinish = CountDownLatch(1)
        provider.onOpenGate = {
            openStarted.countDown()
            allowFinish.await(5, TimeUnit.SECONDS)
        }
        registry.autoCompleteWith = { uri }

        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    HistoryScreen(container = container, onBack = {}, onOpenSession = {})
                }
            }
        }

        composeRule.waitForText("Treino A")
        composeRule.onNodeWithContentDescription("Exportar para planilha").performClick()
        assertTrue(openStarted.await(5, TimeUnit.SECONDS))
        composeRule.onNodeWithContentDescription("Exportar para planilha").performClick()

        allowFinish.countDown()
        composeRule.waitForText("Histórico exportado")
        assertEquals(1, registry.launchedNames.size)
        assertEquals(1, provider.openedModes.size)
    }

    @Test
    fun export_rotation_keepsWritingAndShowsMessage() {
        runBlocking { finishWorkout(workoutName = "Treino A", exerciseId = own("Supino")) }
        val (uri, file) = provider.prepareDocument("rotate.csv")
        val openStarted = CountDownLatch(1)
        val allowFinish = CountDownLatch(1)
        provider.onOpenGate = {
            openStarted.countDown()
            allowFinish.await(5, TimeUnit.SECONDS)
        }
        registry.autoCompleteWith = { uri }
        val restoration = StateRestorationTester(composeRule)
        var store: ViewModelStore? = null

        restoration.setContent {
            store = LocalViewModelStoreOwner.current!!.viewModelStore
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    HistoryScreen(container = container, onBack = {}, onOpenSession = {})
                }
            }
        }

        composeRule.waitForText("Treino A")
        composeRule.onNodeWithContentDescription("Exportar para planilha").performClick()
        assertTrue(openStarted.await(5, TimeUnit.SECONDS))

        // Em rotação de tela, o ViewModelStore sobrevive enquanto a composição é recriada.
        assertTrue(store != null)
        restoration.emulateSavedInstanceStateRestore()
        composeRule.waitForText("Treino A")

        allowFinish.countDown()
        composeRule.waitForText("Histórico exportado")
        assertTrue(file.readBytes().toString(Charsets.UTF_8).contains("Treino A"))
    }

    @Test
    fun export_failure_whenDeleteDenied_stillShowsMessage() {
        runBlocking { finishWorkout(workoutName = "Treino A", exerciseId = own("Supino")) }
        val (uri, file) = provider.prepareDocument("locked.csv")
        provider.failOpen = true
        provider.failDelete = true
        registry.autoCompleteWith = { uri }

        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    HistoryScreen(container = container, onBack = {}, onOpenSession = {})
                }
            }
        }

        composeRule.waitForText("Treino A")
        composeRule.onNodeWithContentDescription("Exportar para planilha").performClick()
        composeRule.waitForText("Não foi possível exportar")

        assertTrue(file.exists())
        assertEquals(listOf("locked.csv"), provider.deleteAttemptedIds)
        composeRule.onNodeWithContentDescription("Exportar para planilha").assertIsEnabled()
    }

    @Test
    @org.robolectric.annotation.Config(qualifiers = "w360dp-h740dp-xhdpi", fontScale = 2f)
    fun history_exportIcon_font2_at360dp_noClipping() {
        runBlocking { finishWorkout(workoutName = "Treino A", exerciseId = own("Supino")) }

        composeRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(
                LocalActivityResultRegistryOwner provides registryOwner,
                LocalDensity provides Density(base.density, 2f),
            ) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    HistoryScreen(container = container, onBack = {}, onOpenSession = {})
                }
            }
        }

        composeRule.waitForText("Treino A")
        val exportBtn = composeRule.onNodeWithContentDescription("Exportar para planilha")
            .assertIsDisplayed()
            .getBoundsInRoot()
        assertTrue(exportBtn.right <= 360.dp, "Export icon clipped: $exportBtn")
    }

    @Test
    fun export_cancelledMidWrite_deletesIncompleteFile() {
        val file = cancelExport(blockInClose = false)
        assertFalse(file.exists(), "Arquivo incompleto deveria ser apagado ao cancelar a exportação")
    }

    @Test
    fun export_cancelledAfterFullyWritten_keepsFile() {
        val file = cancelExport(blockInClose = true)
        assertTrue(file.exists(), "Arquivo escrito e fechado por inteiro não pode ser apagado")
        assertTrue(file.length() > 0)
    }

    /** Cancela a exportação travada na gravação ou no fechamento do arquivo e devolve o documento. */
    private fun cancelExport(blockInClose: Boolean): java.io.File {
        runBlocking { finishWorkout(workoutName = "Treino A", exerciseId = own("Supino")) }
        val (uri, file) = provider.prepareDocument("cancelado.csv")
        val writeStarted = CountDownLatch(1)
        val allowFinish = CountDownLatch(1)
        val context = ApplicationProvider.getApplicationContext<Context>()
        shadowOf(context.contentResolver).registerOutputStream(
            uri,
            object : OutputStream() {
                private val backing = file.outputStream()

                override fun write(b: Int) {
                    backing.write(b)
                }

                override fun write(b: ByteArray, off: Int, len: Int) {
                    backing.write(b, off, len)
                    backing.flush()
                    if (!blockInClose) {
                        writeStarted.countDown()
                        allowFinish.await(5, java.util.concurrent.TimeUnit.SECONDS)
                        // A gravação interrompida pelo cancelamento não chega ao fim.
                        throw kotlinx.coroutines.CancellationException("cancelado")
                    }
                }

                override fun close() {
                    backing.close()
                    if (blockInClose) {
                        writeStarted.countDown()
                        allowFinish.await(5, java.util.concurrent.TimeUnit.SECONDS)
                    }
                }
            },
        )
        registry.autoCompleteWith = { uri }

        val store = ViewModelStore()
        var show by androidx.compose.runtime.mutableStateOf(true)
        composeRule.setContent {
            CompositionLocalProvider(
                LocalActivityResultRegistryOwner provides registryOwner,
                LocalViewModelStoreOwner provides object : androidx.lifecycle.ViewModelStoreOwner {
                    override val viewModelStore: ViewModelStore = store
                },
            ) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    if (show) {
                        HistoryScreen(container = container, onBack = {}, onOpenSession = {})
                    }
                }
            }
        }

        composeRule.waitForText("Treino A")
        composeRule.onNodeWithContentDescription("Exportar para planilha").performClick()
        assertTrue(writeStarted.await(5, java.util.concurrent.TimeUnit.SECONDS))

        composeRule.runOnUiThread {
            show = false
            store.clear()
        }
        allowFinish.countDown()
        // Deixa a limpeza do cancelamento terminar antes de olhar o arquivo.
        if (blockInClose) {
            repeat(20) {
                Thread.sleep(25)
                composeRule.waitForIdle()
            }
        } else {
            composeRule.waitUntilIdle(timeoutMillis = 3_000) { !file.exists() }
        }
        return file
    }
}

private class TestCreateDocumentRegistry : ActivityResultRegistry() {
    val launchedNames = mutableListOf<String>()
    val launchedMimeTypes = mutableListOf<String>()
    var autoCompleteWith: (() -> Uri?)? = null

    override fun <I, O> onLaunch(
        requestCode: Int,
        contract: ActivityResultContract<I, O>,
        input: I,
        options: ActivityOptionsCompat?,
    ) {
        if (contract is ActivityResultContracts.CreateDocument) {
            val mimeField = ActivityResultContracts.CreateDocument::class.java.getDeclaredField("mimeType").apply {
                isAccessible = true
            }
            launchedMimeTypes += mimeField.get(contract) as String
            launchedNames += input as String
            autoCompleteWith?.let { provider ->
                dispatchResult(requestCode, provider())
            }
        }
    }
}

private class FakeExportDocumentsProvider : ContentProvider() {
    private lateinit var rootDir: File
    val openedModes = mutableListOf<String>()
    val openedOnBackgroundThread = mutableListOf<Boolean>()
    val queriedSizeOnBackgroundThread = mutableListOf<Boolean>()
    val deleteAttemptedIds = mutableListOf<String>()
    var failOpen = false
    var failDelete = false
    var unknownSize = false
    var onOpenGate: (() -> Unit)? = null

    fun prepareDocument(name: String, initialContent: ByteArray = ByteArray(0)): Pair<Uri, File> {
        val file = File(rootDir, name).apply { writeBytes(initialContent) }
        val uri = DocumentsContract.buildDocumentUri(AUTHORITY, name)
        return uri to file
    }

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        queriedSizeOnBackgroundThread += Looper.myLooper() != Looper.getMainLooper()
        if (unknownSize) {
            return MatrixCursor(arrayOf(OpenableColumns.SIZE)).apply { addRow(arrayOf<Any?>(null)) }
        }
        val file = File(rootDir, DocumentsContract.getDocumentId(uri))
        val size = if (file.exists()) file.length() else null
        return MatrixCursor(arrayOf(OpenableColumns.SIZE)).apply { addRow(arrayOf<Any?>(size)) }
    }

    override fun getType(uri: Uri): String = "text/csv"

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        openedModes += mode
        openedOnBackgroundThread += Looper.myLooper() != Looper.getMainLooper()
        onOpenGate?.invoke()
        if (failOpen) throw IOException("simulated write failure")
        val documentId = DocumentsContract.getDocumentId(uri)
        val file = File(rootDir, documentId)
        val pfdMode = when {
            mode.contains("w") && mode.contains("t") ->
                ParcelFileDescriptor.MODE_WRITE_ONLY or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE
            mode.contains("w") ->
                ParcelFileDescriptor.MODE_WRITE_ONLY or ParcelFileDescriptor.MODE_CREATE
            else -> ParcelFileDescriptor.MODE_READ_ONLY
        }
        return ParcelFileDescriptor.open(file, pfdMode)
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method == "android:deleteDocument") {
            @Suppress("DEPRECATION")
            val uri = extras?.getParcelable<Uri>("uri")
                ?: throw IllegalArgumentException("missing uri")
            val documentId = DocumentsContract.getDocumentId(uri)
            deleteAttemptedIds += documentId
            if (failDelete) throw SecurityException("delete denied")
            val file = File(rootDir, documentId)
            if (!file.delete()) throw FileNotFoundException(uri.toString())
            return Bundle()
        }
        return super.call(method, arg, extras)
    }

    companion object {
        private const val AUTHORITY = "com.personalorganizer.test.export"

        fun install(dir: File): FakeExportDocumentsProvider =
            Robolectric.setupContentProvider(FakeExportDocumentsProvider::class.java, AUTHORITY).apply {
                rootDir = dir
            }
    }
}

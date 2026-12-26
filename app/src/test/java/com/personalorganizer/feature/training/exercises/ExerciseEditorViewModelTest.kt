package com.personalorganizer.feature.training.exercises

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.R
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.repo.ExerciseDraft
import com.personalorganizer.data.repo.ExerciseRepository
import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.ExerciseMediaKind
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ExerciseEditorViewModelTest {
    private val sp = ZoneId.of("America/Sao_Paulo")
    private val clock = Clock.fixed(LocalDateTime.of(2026, 12, 24, 12, 0).atZone(sp).toInstant(), sp)
    private lateinit var db: AppDatabase
    private lateinit var repo: ExerciseRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = ExerciseRepository(db, clock)
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun new_blankName_showsErrorAndDoesNotSave() = runBlocking {
        val vm = ExerciseEditorViewModel(exerciseId = null, prefillName = "   ", repo = repo)
        var done = false

        vm.save { done = true }

        assertFalse(done)
        assertEquals(R.string.exercise_error_name_required, vm.state.value.nameErrorRes)
        assertTrue(repo.observeVisible().first().none { !it.isReady })
    }

    @Test
    fun equipmentChange_updatesUntouchedStep() = runBlocking {
        val vm = ExerciseEditorViewModel(exerciseId = null, repo = repo)
        assertEquals(2_500, vm.state.value.loadStepGrams)

        vm.setEquipment(Equipment.DUMBBELL)
        assertEquals(2_000, vm.state.value.loadStepGrams)

        vm.setEquipment(Equipment.MACHINE)
        assertEquals(2_500, vm.state.value.loadStepGrams)
    }

    @Test
    fun equipmentChange_keepsCustomStep() = runBlocking {
        val vm = ExerciseEditorViewModel(exerciseId = null, repo = repo)
        vm.stepLoadGrams(500) // 3_000
        assertEquals(3_000, vm.state.value.loadStepGrams)

        vm.setEquipment(Equipment.DUMBBELL)
        assertEquals(3_000, vm.state.value.loadStepGrams)
    }

    @Test
    fun typeWithHistory_isLocked() = runBlocking {
        val id = repo.create(
            ExerciseDraft("Meu", MuscleGroup.CHEST, ExerciseType.LOAD_REPS, Equipment.BARBELL, 2_500, null),
        )
        db.openHelper.writableDatabase.execSQL("INSERT INTO workouts (name, sortOrder, createdAt) VALUES ('T', 0, 0)")
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO workout_sessions (workoutId, name, epochDay, startedAt, endedAt, lastActivityAt) " +
                "VALUES (1, 'T', 20811, 1, 2, 2)",
        )
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO workout_session_exercises (sessionId, exerciseId, position, name, muscle, type, " +
                "targetRepsMin, targetRepsMax, targetSeconds, restSeconds, supersetWithNext) " +
                "VALUES (1, $id, 0, 'Meu', 'CHEST', 'LOAD_REPS', 8, 12, NULL, 90, 0)",
        )

        val vm = ExerciseEditorViewModel(exerciseId = id, repo = repo)
        withTimeout(5_000) { vm.state.first { it.loaded } }
        assertTrue(vm.state.value.hasHistory)

        vm.setType(ExerciseType.TIME)
        assertEquals(ExerciseType.LOAD_REPS, vm.state.value.type)
    }

    @Test
    fun edit_keepsMedia() = runBlocking {
        repo.ensureCatalog()
        val supino = repo.observeVisible().first().first { it.catalogKey == "supino_reto" }
        db.openHelper.writableDatabase.execSQL(
            "UPDATE exercises SET mediaKind = 'LINK', mediaValue = 'https://exemplo.test/v' WHERE id = ${supino.id}",
        )
        val vm = ExerciseEditorViewModel(exerciseId = supino.id, repo = repo)
        withTimeout(5_000) { vm.state.first { it.loaded } }
        vm.setName("Supino novo")
        var done = false
        vm.save { done = true }
        withTimeout(5_000) { while (!done) kotlinx.coroutines.yield() }

        val updated = repo.get(supino.id)!!
        assertEquals("Supino novo", updated.name)
        assertEquals(ExerciseMediaKind.LINK, updated.mediaKind)
        assertEquals("https://exemplo.test/v", updated.mediaValue)
    }

    @Test
    fun delete_own_callsRepository() = runBlocking {
        val id = repo.create(
            ExerciseDraft("Meu", MuscleGroup.ABS, ExerciseType.BODYWEIGHT, null, 2_500, null),
        )
        val vm = ExerciseEditorViewModel(exerciseId = id, repo = repo)
        withTimeout(5_000) { vm.state.first { it.loaded } }

        var done = false
        vm.delete { done = true }
        withTimeout(5_000) { while (!done) kotlinx.coroutines.yield() }

        assertNull(repo.get(id))
    }

    @Test
    fun hide_ready_closes() = runBlocking {
        repo.ensureCatalog()
        val supino = repo.observeVisible().first().first { it.catalogKey == "supino_reto" }
        val vm = ExerciseEditorViewModel(exerciseId = supino.id, repo = repo)
        withTimeout(5_000) { vm.state.first { it.loaded } }

        var done = false
        vm.toggleHidden { done = true }
        withTimeout(5_000) { while (!done) kotlinx.coroutines.yield() }

        assertTrue(repo.get(supino.id)!!.archived)
    }

    @Test
    fun save_doubleTap_createsOne() = runBlocking {
        val vm = ExerciseEditorViewModel(exerciseId = null, prefillName = "Único", repo = repo)
        var doneCount = 0

        vm.save { doneCount++ }
        vm.save { doneCount++ }

        withTimeout(5_000) { while (doneCount == 0) kotlinx.coroutines.yield() }
        val own = repo.observeVisible().first().filter { !it.isReady }
        assertEquals(listOf("Único"), own.map { it.name })
    }

    @Test
    fun save_tapAfterDone_savesOnce() = runBlocking {
        val vm = ExerciseEditorViewModel(exerciseId = null, prefillName = "Único", repo = repo)
        var doneCount = 0

        vm.save { doneCount++ }
        withTimeout(5_000) { while (doneCount == 0) kotlinx.coroutines.yield() }
        vm.save { doneCount++ }
        kotlinx.coroutines.delay(500)

        assertEquals(1, doneCount)
        assertEquals(1, repo.observeVisible().first().count { !it.isReady })
    }

    @Test
    fun delete_tapAfterDone_closesOnce() = runBlocking {
        val id = repo.create(
            ExerciseDraft("Meu", MuscleGroup.ABS, ExerciseType.BODYWEIGHT, null, 2_500, null),
        )
        val vm = ExerciseEditorViewModel(exerciseId = id, repo = repo)
        withTimeout(5_000) { vm.state.first { it.loaded } }
        var doneCount = 0

        vm.delete { doneCount++ }
        withTimeout(5_000) { while (doneCount == 0) kotlinx.coroutines.yield() }
        vm.delete { doneCount++ }
        kotlinx.coroutines.delay(500)

        assertEquals(1, doneCount)
    }

    @Test
    fun hide_tapAfterDone_closesOnce() = runBlocking {
        repo.ensureCatalog()
        val supino = repo.observeVisible().first().first { it.catalogKey == "supino_reto" }
        val vm = ExerciseEditorViewModel(exerciseId = supino.id, repo = repo)
        withTimeout(5_000) { vm.state.first { it.loaded } }
        var doneCount = 0

        vm.toggleHidden { doneCount++ }
        withTimeout(5_000) { while (doneCount == 0) kotlinx.coroutines.yield() }
        vm.toggleHidden { doneCount++ }
        kotlinx.coroutines.delay(500)

        assertEquals(1, doneCount)
    }

    @Test
    fun typeRoundTrip_keepsEquipmentAndStep() = runBlocking {
        val vm = ExerciseEditorViewModel(exerciseId = null, repo = repo)
        vm.setEquipment(Equipment.DUMBBELL)

        vm.setType(ExerciseType.TIME)
        vm.setType(ExerciseType.LOAD_REPS)

        assertEquals(Equipment.DUMBBELL, vm.state.value.equipment)
        assertEquals(2_000, vm.state.value.loadStepGrams)
    }

    @Test
    fun unknownId_isReportedAsNotFound() = runBlocking {
        val vm = ExerciseEditorViewModel(exerciseId = 999_999, repo = repo)

        val state = withTimeout(5_000) { vm.state.first { it.loaded } }

        assertTrue(state.notFound)
    }

    @Test
    fun saveFailure_keepsTypedDataAndShowsError() = runBlocking {
        val vm = ExerciseEditorViewModel(exerciseId = null, repo = repo)
        vm.setName("Meu exercício")
        vm.setNote("Cotovelos para dentro")
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_insert BEFORE INSERT ON exercises BEGIN SELECT RAISE(ABORT, 'falha'); END",
        )
        var done = 0

        vm.save { done++ }
        withTimeout(5_000) { vm.state.first { it.actionErrorRes != null } }

        assertEquals(0, done)
        assertFalse(vm.state.value.saving)
        assertEquals("Meu exercício", vm.state.value.name)
        assertEquals("Cotovelos para dentro", vm.state.value.note)
        assertEquals(R.string.session_save_failed, vm.state.value.actionErrorRes)
    }

    @Test
    fun hideFailure_showsErrorWithoutClosing() = runBlocking {
        repo.ensureCatalog()
        val supino = repo.observeVisible().first().first { it.catalogKey == "supino_reto" }
        val vm = ExerciseEditorViewModel(exerciseId = supino.id, repo = repo)
        withTimeout(5_000) { vm.state.first { it.loaded } }
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_hide BEFORE UPDATE ON exercises BEGIN SELECT RAISE(ABORT, 'falha'); END",
        )
        var done = 0

        vm.toggleHidden { done++ }
        withTimeout(5_000) { vm.state.first { it.actionErrorRes != null } }

        assertEquals(0, done)
        assertEquals(R.string.session_save_failed, vm.state.value.actionErrorRes)
        assertFalse(repo.get(supino.id)!!.archived)
    }

    @Test
    fun deleteFailure_showsErrorWithoutClosing() = runBlocking {
        val id = repo.create(
            ExerciseDraft("Meu", MuscleGroup.ABS, ExerciseType.BODYWEIGHT, null, 2_500, null),
        )
        val vm = ExerciseEditorViewModel(exerciseId = id, repo = repo)
        withTimeout(5_000) { vm.state.first { it.loaded } }
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_del BEFORE DELETE ON exercises BEGIN SELECT RAISE(ABORT, 'falha'); END",
        )
        var done = 0

        vm.delete { done++ }
        withTimeout(5_000) { vm.state.first { it.actionErrorRes != null } }

        assertEquals(0, done)
        assertEquals(R.string.history_delete_failed, vm.state.value.actionErrorRes)
        assertTrue(repo.get(id) != null)
    }

    @Test
    fun loadFailure_showsErrorInsteadOfCrashing() = runBlocking {
        val id = repo.create(
            ExerciseDraft("Meu", MuscleGroup.ABS, ExerciseType.BODYWEIGHT, null, 2_500, null),
        )
        db.openHelper.writableDatabase.execSQL("DROP TABLE workout_session_exercises")

        val vm = ExerciseEditorViewModel(exerciseId = id, repo = repo)
        val state = withTimeout(5_000) { vm.state.first { it.actionErrorRes != null } }

        assertEquals(R.string.exercise_load_failed, state.actionErrorRes)
        assertFalse(state.loaded)
    }

    @Test
    fun new_processDeath_restoresTypedFields() = runBlocking {
        val handle = SavedStateHandle()
        val vm = ExerciseEditorViewModel(exerciseId = null, repo = repo, savedStateHandle = handle)
        vm.setName("Rosca martelo")
        vm.setMuscle(MuscleGroup.BICEPS)
        vm.setEquipment(Equipment.DUMBBELL)
        vm.stepLoadGrams(500)
        vm.setNote("Cotovelos fixos")
        vm.stepRestSeconds(-15)

        val restored = ExerciseEditorViewModel(exerciseId = null, repo = repo, savedStateHandle = handle)
        val state = restored.state.value
        assertEquals("Rosca martelo", state.name)
        assertEquals(MuscleGroup.BICEPS, state.muscle)
        assertEquals(Equipment.DUMBBELL, state.equipment)
        assertEquals(2_500, state.loadStepGrams)
        assertEquals("Cotovelos fixos", state.note)
        assertEquals(75, state.defaultRestSeconds)
        assertTrue(state.dirty)
    }

    @Test
    fun edit_processDeath_restoresTypedFieldsAndDirty() = runBlocking {
        val id = repo.create(
            ExerciseDraft("Supino", MuscleGroup.CHEST, ExerciseType.LOAD_REPS, Equipment.BARBELL, 2_500, "Original", 90),
        )
        val handle = SavedStateHandle()
        val vm = ExerciseEditorViewModel(exerciseId = id, repo = repo, savedStateHandle = handle)
        withTimeout(5_000) { vm.state.first { it.loaded } }
        vm.setName("Supino inclinado")
        vm.setNote("Pegada fechada")

        val restored = ExerciseEditorViewModel(exerciseId = id, repo = repo, savedStateHandle = handle)
        val state = withTimeout(5_000) { restored.state.first { it.loaded } }
        assertEquals("Supino inclinado", state.name)
        assertEquals("Pegada fechada", state.note)
        assertTrue(state.dirty)

        restored.setName("Supino")
        restored.setNote("Original")
        assertFalse(restored.state.value.dirty)
    }
}

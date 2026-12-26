package com.personalorganizer.feature.training.session

import androidx.lifecycle.ViewModelStore
import androidx.room.withTransaction
import com.personalorganizer.core.workout.TimerState
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.SetValues
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import com.personalorganizer.core.workout.TimerKind
import com.personalorganizer.core.workout.currentRun
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SessionViewModelTest {
    private lateinit var fixture: SessionFixture
    private val store = ViewModelStore()
    private var elapsed = 1_000_000L

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        fixture = SessionFixture()
    }

    @After
    fun tearDown() {
        store.clear()
        fixture.close()
        Dispatchers.resetMain()
    }

    private val sessions get() = fixture.container.sessions

    private suspend fun open(sessionId: Long): SessionViewModel {
        val vm = SessionViewModel(
            sessionId = sessionId,
            sessions = sessions,
            exercises = fixture.container.exercises,
            runner = fixture.container.workoutRunner,
            appScope = fixture.container.appScope,
            elapsedRealtime = { elapsed },
        )
        store.put("session", vm)
        vm.await { loaded }
        return vm
    }

    private suspend fun SessionViewModel.await(condition: SessionUiState.() -> Boolean): SessionUiState =
        withTimeout(5_000) { state.first { it.condition() } }

    private suspend fun confirmedCount(sessionId: Long): Int =
        fixture.session(sessionId).exercises.flatMap { it.sets }.count { it.confirmedAt != null }

    /** Um treino novo, com as três séries já preenchidas pela última vez (40 kg × 10). */
    private suspend fun prefilled(): Long {
        val bench = fixture.own("Supino")
        fixture.past(bench, *Array(3) { SetValues(loadGrams = 40_000, reps = 10) })
        return fixture.start(bench)
    }

    @Test
    fun confirm_oneTap_usesPrefilledValues() = runBlocking {
        val id = prefilled()
        val vm = open(id)
        val first = fixture.set(id, 0)

        vm.confirmOpen(first.id)

        vm.await { confirmed }
        val saved = fixture.set(id, 0)
        assertNotNull(saved.confirmedAt)
        assertEquals(SetValues(loadGrams = 40_000, reps = 10), saved.values)
    }

    @Test
    fun confirm_doubleTap_confirmsOnce() = runBlocking {
        val id = prefilled()
        val vm = open(id)
        val first = fixture.set(id, 0).id
        val second = fixture.set(id, 1).id

        vm.confirmOpen(first)
        vm.confirmOpen(first)
        vm.await { openSetId == second }
        // O segundo toque chega depois de a tela já mostrar a próxima série.
        elapsed += 100
        vm.confirmOpen(second)
        delay(200)

        assertEquals(1, confirmedCount(id))
        elapsed += 1_000
        vm.confirmOpen(second)
        fixture.await { confirmedCount(id) == 2 }
    }

    @Test
    fun confirm_opensNextSet() = runBlocking<Unit> {
        val id = prefilled()
        val vm = open(id)
        assertEquals(fixture.set(id, 0).id, vm.state.value.openSetId)

        vm.confirmOpen(fixture.set(id, 0).id)

        val second = fixture.set(id, 1).id
        vm.await { confirmed && openSetId == second }
    }

    @Test
    fun confirm_missingLoad_showsErrorAndFocuses() = runBlocking {
        val id = fixture.start(fixture.own("Supino"))
        val vm = open(id)
        val first = fixture.set(id, 0).id

        vm.confirmOpen(first)

        val state = vm.await { error != null }
        assertEquals(FieldError(first, FieldErrorKind.MISSING_LOAD), state.error)
        assertEquals(FieldError(first, FieldErrorKind.MISSING_LOAD), state.focus)
        assertEquals(first, state.openSetId)
        assertEquals(0, confirmedCount(id))
    }

    @Test
    fun typing_isNotOverwrittenByDatabase() = runBlocking {
        val id = fixture.start(fixture.own("Supino"))
        val vm = open(id)
        val first = fixture.set(id, 0).id

        vm.typeLoad(first, "42,")
        sessions.updateValues(first, SetValues(loadGrams = 50_000, reps = 8))

        val state = vm.await { session!!.exercises[0].sets[0].values.loadGrams == 50_000 }
        assertEquals("42,", state.drafts[first]?.load)
    }

    @Test
    fun typing_isSavedOnStop() = runBlocking {
        val id = fixture.start(fixture.own("Supino"))
        val vm = open(id)
        val first = fixture.set(id, 0).id

        vm.typeLoad(first, "42.5")
        vm.typeReps(first, "6")
        assertNull(fixture.set(id, 0).values.loadGrams)
        vm.flush()

        fixture.await { fixture.set(id, 0).values == SetValues(loadGrams = 42_500, reps = 6) }
        vm.await { drafts.isEmpty() }
        Unit
    }

    @Test
    fun editConfirmed_keepsConfirmation() = runBlocking {
        val id = prefilled()
        val vm = open(id)
        val first = fixture.set(id, 0).id
        vm.confirmOpen(first)
        vm.await { confirmed }

        vm.open(first)
        vm.typeReps(first, "12")
        vm.commit(first)

        fixture.await { fixture.set(id, 0).values.reps == 12 }
        assertNotNull(fixture.set(id, 0).confirmedAt)

        vm.typeLoad(first, "")
        vm.commit(first)

        val state = vm.await { error != null }
        assertEquals(FieldError(first, FieldErrorKind.MISSING_LOAD), state.error)
        assertEquals("", state.drafts[first]?.load)
        assertEquals(40_000, fixture.set(id, 0).values.loadGrams)
    }

    @Test
    fun saveFailure_keepsValuesAndRetries() = runBlocking {
        val id = fixture.start(fixture.own("Supino"))
        val vm = open(id)
        val first = fixture.set(id, 0).id
        val sql = fixture.db.openHelper.writableDatabase
        sql.execSQL("CREATE TRIGGER fail_sets BEFORE UPDATE ON workout_sets BEGIN SELECT RAISE(ABORT, 'x'); END")

        vm.typeLoad(first, "45")
        vm.commit(first)

        val failed = vm.await { saveFailed }
        assertEquals("45", failed.drafts[first]?.load)

        sql.execSQL("DROP TRIGGER fail_sets")
        vm.retry()

        fixture.await { fixture.set(id, 0).values.loadGrams == 45_000 }
        vm.await { !saveFailed && drafts.isEmpty() }
        Unit
    }

    private fun sql(statement: String) = fixture.db.openHelper.writableDatabase.execSQL(statement)

    private fun failOn(operation: String) =
        sql("CREATE TRIGGER fail_sets BEFORE $operation ON workout_sets BEGIN SELECT RAISE(ABORT, 'x'); END")

    private fun stopFailing() = sql("DROP TRIGGER fail_sets")

    private suspend fun setCount(sessionId: Long) = fixture.session(sessionId).exercises[0].sets.size

    @Test
    fun retry_doesNotRepeatATapAlreadyRedone() = runBlocking {
        val id = prefilled()
        val vm = open(id)
        val first = fixture.set(id, 0).id
        failOn("UPDATE")
        vm.confirmOpen(first)
        vm.await { saveFailed }

        stopFailing()
        vm.confirmOpen(first)
        fixture.await { confirmedCount(id) == 1 }
        vm.await { !saveFailed }
        vm.toggle(first, checked = false)
        fixture.await { confirmedCount(id) == 0 }

        vm.retry()
        delay(200)

        assertEquals(0, confirmedCount(id))
    }

    @Test
    fun retry_doesNotAddASecondSet() = runBlocking {
        val id = fixture.start(fixture.own("Supino"))
        val vm = open(id)
        val exercise = fixture.session(id).exercises[0].id
        failOn("INSERT")
        vm.addSet(exercise)
        vm.await { saveFailed }

        stopFailing()
        vm.addSet(exercise)
        vm.await { !saveFailed }
        vm.retry()
        delay(200)

        assertEquals(4, setCount(id))
    }

    @Test
    fun retry_doesNotRemoveASetConfirmedAfterTheFailedRemoval() = runBlocking {
        val id = prefilled()
        val vm = open(id)
        val first = fixture.set(id, 0).id
        failOn("DELETE")
        vm.removeSet(first, windowMs = 0)
        vm.await { saveFailed }

        stopFailing()
        vm.confirmOpen(first)
        vm.await { !saveFailed }
        vm.retry()
        delay(200)

        assertEquals(3, setCount(id))
    }

    @Test
    fun anotherSuccess_keepsThePendingFailure() = runBlocking {
        val id = prefilled()
        val vm = open(id)
        val first = fixture.set(id, 0).id
        val exercise = fixture.session(id).exercises[0].id
        failOn("UPDATE")
        vm.confirmOpen(first)
        vm.await { saveFailed }

        vm.addSet(exercise)
        fixture.await { setCount(id) == 4 }
        assertTrue(vm.state.value.saveFailed)

        stopFailing()
        vm.retry()
        fixture.await { confirmedCount(id) == 1 }
        vm.await { !saveFailed }
        Unit
    }

    @Test
    fun closedSession_closesScreen() = runBlocking {
        val id = fixture.start(fixture.own("Supino"))
        val vm = open(id)

        sessions.discard(id)

        assertTrue(vm.await { closed }.closed)
    }

    @Test
    fun stepButtons_walkByTheLoadStepWithinLimits() = runBlocking {
        val id = fixture.start(fixture.own("Supino"))
        val vm = open(id)
        val first = fixture.set(id, 0).id

        vm.stepLoad(first, up = true)
        fixture.await { fixture.set(id, 0).values.loadGrams == 2_500 }
        vm.stepLoad(first, up = true)
        vm.stepLoad(first, up = true)
        fixture.await { fixture.set(id, 0).values.loadGrams == 7_500 }
        repeat(5) { vm.stepLoad(first, up = false) }
        fixture.await { fixture.set(id, 0).values.loadGrams == 0 }

        vm.typeLoad(first, "999")
        vm.stepLoad(first, up = true)
        fixture.await { fixture.set(id, 0).values.loadGrams == 1_000_000 }

        vm.typeReps(first, "1")
        vm.stepReps(first, up = false)
        fixture.await { fixture.set(id, 0).values.reps == 1 }
    }

    @Test
    fun loadOutOfRange_isKeptAndNotSaved() = runBlocking {
        val id = fixture.start(fixture.own("Supino"))
        val vm = open(id)
        val first = fixture.set(id, 0).id

        vm.typeLoad(first, "1500")
        vm.commit(first)

        val state = vm.await { error != null }
        assertEquals(FieldError(first, FieldErrorKind.LOAD_RANGE), state.error)
        assertEquals("1500", state.drafts[first]?.load)
        assertNull(fixture.set(id, 0).values.loadGrams)
    }

    @Test
    fun checkingAnotherSet_keepsTheOpenOne() = runBlocking {
        val id = prefilled()
        val vm = open(id)
        val first = fixture.set(id, 0).id

        vm.toggle(fixture.set(id, 2).id, checked = true)

        vm.await { confirmed }
        assertEquals(first, vm.state.value.openSetId)
    }

    @Test
    fun checkingBodyweightWithoutReps_opensIt() = runBlocking {
        val id = fixture.start(fixture.own("Barra fixa", ExerciseType.BODYWEIGHT))
        val vm = open(id)
        val second = fixture.set(id, 1).id
        sessions.updateValues(second, SetValues())

        vm.toggle(second, checked = true)

        val state = vm.await { error != null }
        assertEquals(second, state.openSetId)
        assertEquals(FieldError(second, FieldErrorKind.MISSING_REPS), state.error)
    }

    @Test
    fun suggestion_apply_changesOnlyPendingWorkSets() = runBlocking {
        val bench = fixture.own("Supino")
        fixture.past(bench, SetValues(40_000, 12), SetValues(40_000, 12), SetValues(40_000, 12))
        val id = fixture.start(bench)
        val vm = open(id)
        val exId = fixture.session(id).exercises[0].id
        vm.addSet(exId, warmup = true)
        fixture.await { fixture.session(id).exercises[0].sets.size == 4 }
        val warmupId = fixture.session(id).exercises[0].sets.first { it.warmup }.id
        sessions.updateValues(warmupId, SetValues(loadGrams = 20_000, reps = 15))
        val firstWorkId = fixture.session(id).exercises[0].sets.first { !it.warmup }.id
        vm.confirmOpen(firstWorkId)
        fixture.await { confirmedCount(id) == 1 }

        vm.applySuggestedLoad(exId)

        fixture.await {
            fixture.session(id).exercises[0].sets.map { it.values.loadGrams } == listOf(20_000, 40_000, 42_500, 42_500)
        }
        Unit
    }

    @Test
    fun suggestion_disappearsAfterApply() = runBlocking {
        val bench = fixture.own("Supino")
        fixture.past(bench, SetValues(40_000, 12), SetValues(42_500, 12), SetValues(42_500, 12))
        val id = fixture.start(bench)
        val vm = open(id)
        val ex = vm.state.value.session!!.exercises[0]
        assertEquals(45_000, com.personalorganizer.domain.workout.suggestedLoadGrams(ex))

        vm.applySuggestedLoad(ex.id)

        val updated = vm.await {
            session!!.exercises[0].sets.map { it.values.loadGrams } == listOf(42_500, 45_000, 45_000)
        }
        assertNull(com.personalorganizer.domain.workout.suggestedLoadGrams(updated.session!!.exercises[0]))
    }

    @Test
    fun note_isSavedOnTheExercise() = runBlocking {
        val bench = fixture.own("Supino")
        val id = fixture.start(bench)
        val vm = open(id)

        vm.setNote(bench, "Descer até o peito")

        val state = vm.await { session!!.exercises[0].note == "Descer até o peito" }
        assertEquals("Descer até o peito", state.session!!.exercises[0].note)
        assertEquals("Descer até o peito", fixture.container.exercises.get(bench)!!.note)
    }

    @Test
    fun removeSet_undo_restores() = runBlocking {
        val id = prefilled()
        val vm = open(id)
        val first = fixture.set(id, 0).id
        val second = fixture.set(id, 1).id

        vm.removeSet(first, windowMs = 5_000)
        val hidden = vm.await { session!!.exercises[0].sets.size == 2 }
        assertEquals(second, hidden.openSetId)

        assertTrue(vm.undoRemoveSet())
        val restored = vm.await { session!!.exercises[0].sets.size == 3 }
        assertEquals(first, restored.openSetId)
        assertEquals(3, setCount(id))
    }

    @Test
    fun removeSet_sameExerciseWrite_commitsImmediately() = runBlocking {
        val id = prefilled()
        val vm = open(id)
        val exId = fixture.session(id).exercises[0].id
        val first = fixture.set(id, 0).id

        vm.removeSet(first, windowMs = 5_000)
        vm.await { session!!.exercises[0].sets.size == 2 }
        // Escrita no mesmo exercício força a remoção permanente bem antes do timer de 5 s.
        vm.addSet(exId)

        withTimeout(1_000) {
            fixture.await {
                val sets = fixture.session(id).exercises[0].sets
                sets.size == 3 && sets.none { it.id == first }
            }
        }
    }

    @Test
    fun removeSet_otherExerciseWrite_keepsPendingRemoval() = runBlocking {
        val a = fixture.own("Supino")
        val b = fixture.own("Remada")
        val id = fixture.start(a, b)
        val vm = open(id)
        val firstA = fixture.set(id, 0, exercise = 0).id
        val firstB = fixture.set(id, 0, exercise = 1).id

        vm.removeSet(firstA, windowMs = 5_000)
        vm.await { session!!.exercises[0].sets.size == 2 }

        vm.stepLoad(firstB, up = true)
        fixture.await { fixture.set(id, 0, exercise = 1).values.loadGrams == 2_500 }

        assertEquals(3, fixture.session(id).exercises[0].sets.size)
        assertTrue(vm.undoRemoveSet())
        vm.await { session!!.exercises[0].sets.size == 3 }
        Unit
    }

    @Test
    fun addSet_flushesTypedDraftFirst() = runBlocking {
        val id = fixture.start(fixture.own("Supino"))
        val vm = open(id)
        val exId = fixture.session(id).exercises[0].id
        val last = fixture.set(id, 2).id

        vm.typeLoad(last, "52,5")
        vm.addSet(exId)

        fixture.await {
            val sets = fixture.session(id).exercises[0].sets
            sets.size == 4 && sets[2].values.loadGrams == 52_500 && sets[3].values.loadGrams == 52_500
        }
    }

    @Test
    fun retry_dropsSupersededRemovalAfterFailedConfirm() = runBlocking {
        val id = prefilled()
        val vm = open(id)
        val first = fixture.set(id, 0).id

        failOn("UPDATE")
        vm.confirmOpen(first)
        vm.await { saveFailed }
        stopFailing()

        failOn("DELETE")
        vm.removeSet(first, windowMs = 0)
        fixture.await { !vm.state.value.hasPendingRemoval }
        vm.await { saveFailed }

        stopFailing()
        vm.retry()

        fixture.await { setCount(id) == 2 }
        assertEquals(TimerState.Idle, fixture.container.restTimer.state.value)
        assertEquals(0, confirmedCount(id))
    }

    @Test
    fun retry_dropsSupersededConfirmAfterFailedRemoval() = runBlocking {
        val id = prefilled()
        val vm = open(id)
        val first = fixture.set(id, 0).id

        failOn("DELETE")
        vm.removeSet(first, windowMs = 0)
        fixture.await { !vm.state.value.hasPendingRemoval }
        vm.await { saveFailed }
        stopFailing()

        failOn("UPDATE")
        vm.confirmOpen(first)
        vm.await { saveFailed }

        stopFailing()
        vm.retry()

        fixture.await { confirmedCount(id) == 1 }
        delay(100)
        assertEquals(3, setCount(id))
    }

    @Test
    fun doneEditing_doubleTap_ignoresSecondTap() = runBlocking {
        val id = prefilled()
        val vm = open(id)
        val first = fixture.set(id, 0).id
        val second = fixture.set(id, 1).id
        vm.confirmOpen(first)
        vm.await { confirmed && openSetId == second }
        elapsed += 1_000

        vm.open(first)
        vm.await { openSetId == first }

        vm.done(first)
        vm.await { openSetId == second }
        elapsed += 100
        vm.confirmOpen(second)
        delay(200)

        assertEquals(1, confirmedCount(id))
    }

    @Test
    fun removeExercise_clearsPendingRetriesOfItsSets() = runBlocking {
        val a = fixture.own("Supino")
        val b = fixture.own("Remada")
        val id = fixture.start(a, b)
        val vm = open(id)
        val exA = fixture.session(id).exercises[0].id
        val setA = fixture.set(id, 0, exercise = 0).id

        failOn("UPDATE")
        vm.typeLoad(setA, "50")
        vm.commit(setA)
        vm.await { saveFailed }
        stopFailing()

        vm.removeExercise(exA)

        vm.await { !saveFailed && session!!.exercises.size == 1 }
        assertEquals("Remada", vm.state.value.session!!.exercises.single().name)
    }

    @Test
    fun removeOpenSet_doubleTap_removesOnceAndUndoRestores_thenAfterWindowRemovesNext() = runBlocking {
        val id = prefilled()
        val vm = open(id)
        val first = fixture.set(id, 0).id
        val second = fixture.set(id, 1).id

        vm.removeSet(first, windowMs = 5_000)
        elapsed += 100
        // Segundo toque na mesma janela é ignorado e não substitui o Desfazer.
        vm.removeSet(second, windowMs = 5_000)
        val afterDouble = vm.await { session!!.exercises[0].sets.size <= 2 }
        assertEquals(2, afterDouble.session!!.exercises[0].sets.size)
        assertEquals(second, afterDouble.openSetId)

        assertTrue(vm.undoRemoveSet())
        val restored = vm.await { session!!.exercises[0].sets.size == 3 }
        assertEquals(first, restored.openSetId)

        elapsed += DOUBLE_TAP_MS
        vm.removeSet(first, windowMs = 5_000)
        val removedAgain = vm.await { session!!.exercises[0].sets.size == 2 }
        assertEquals(second, removedAgain.openSetId)

        // Depois da janela, o próximo toque remove normalmente.
        elapsed += DOUBLE_TAP_MS
        vm.removeSet(second, windowMs = 5_000)
        vm.await { session!!.exercises[0].sets.size == 1 }
        Unit
    }

    @Test
    fun removeNonOpenSet_doesNotOpenDoubleTapWindow() = runBlocking {
        val id = prefilled()
        val vm = open(id)
        val first = fixture.set(id, 0).id
        val second = fixture.set(id, 1).id

        vm.removeSet(second, windowMs = 5_000)
        elapsed += 100
        vm.confirmOpen(first)

        fixture.await { confirmedCount(id) == 1 }
    }

    @Test
    fun superset_removeLastPartnerSet_thenConfirm_startsRestAndOpensNextBlock() = runBlocking {
        val id = runBlocking {
            val skipped = fixture.own("Puxada")
            val a = fixture.own("Supino")
            val b = fixture.own("Remada")
            val next = fixture.own("Tríceps")
            fixture.past(a, SetValues(40_000, 10))
            fixture.past(b, SetValues(30_000, 10))
            val workout = fixture.container.workouts.create("Bi-set")
            fixture.container.workouts.addExercises(workout, listOf(skipped, a, b, next))
            val items = fixture.container.workouts.observeWorkout(workout).first()!!.items
            check(fixture.container.workouts.joinWithNext(items[1].id))
            (fixture.container.sessions.start(workout) as com.personalorganizer.domain.workout.StartResult.Started).id
        }
        val vm = open(id)
        // Confirma as duas primeiras rodadas de A/B, deixando A3, B3 e os exercícios Puxada (pulado) e Tríceps (próximo).
        for (round in 0..1) {
            sessions.confirm(fixture.set(id, round, exercise = 1).id)
            sessions.confirm(fixture.set(id, round, exercise = 2).id)
        }
        val a3 = fixture.set(id, 2, exercise = 1).id
        val b3 = fixture.set(id, 2, exercise = 2).id
        val nextSet = fixture.set(id, 0, exercise = 3).id
        vm.open(a3)
        vm.await { openSetId == a3 }

        vm.removeSet(b3, windowMs = 5_000)
        vm.await { session!!.exercises[2].sets.size == 2 }
        vm.confirmOpen(a3)

        withTimeout(1_000) {
            fixture.await {
                fixture.session(id).exercises[2].sets.size == 2 &&
                    confirmedCount(id) == 5 &&
                    fixture.container.restTimer.state.value is TimerState.Running
            }
        }
        val state = vm.await { !hasPendingRemoval && openSetId == nextSet }
        assertEquals(nextSet, state.openSetId)
    }

    private suspend fun withHeldWrites(
        vm: SessionViewModel,
        heldSetId: Long,
        awaitDrained: suspend () -> Unit = {},
        block: suspend () -> Unit,
    ) {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val txJob = fixture.container.appScope.launch(Dispatchers.IO) {
            fixture.db.withTransaction {
                entered.complete(Unit)
                release.await()
            }
        }
        entered.await()
        // Prende o mutex `writes` de verdade numa escrita de outro exercício antes dos toques sob teste.
        vm.stepReps(heldSetId, up = true)
        try {
            block()
        } finally {
            release.complete(Unit)
            txJob.join()
        }
        // Garante que a fila FIFO `writes` drenou antes das asserções finais.
        vm.stepReps(heldSetId, up = true)
        awaitDrained()
    }

    @Test
    fun pendingRemoval_thenDraftAndAddSet_copiesTypedValueInOrder() = runBlocking {
        val bench = fixture.own("Supino")
        val hold = fixture.own("Agachamento")
        val id = fixture.start(bench, hold)
        val vm = open(id)
        val exId = fixture.session(id).exercises[0].id
        val s2 = fixture.set(id, 1, exercise = 0).id
        val s3 = fixture.set(id, 2, exercise = 0).id
        val holdSet = fixture.set(id, 0, exercise = 1).id

        vm.removeSet(s3, windowMs = 5_000)
        vm.await { session!!.exercises[0].sets.size == 2 }

        withHeldWrites(
            vm = vm,
            heldSetId = holdSet,
            awaitDrained = { fixture.await { fixture.set(id, 0, exercise = 1).values.reps == 10 } },
        ) {
            vm.typeLoad(s2, "52,5")
            vm.addSet(exId)
        }

        withTimeout(1_000) {
            fixture.await {
                val sets = fixture.session(id).exercises[0].sets
                sets.size == 3 && sets.none { it.id == s3 } &&
                    sets[1].values.loadGrams == 52_500 && sets[2].values.loadGrams == 52_500
            }
        }
        assertFalse(vm.await { !hasPendingRemoval }.hasPendingRemoval)
    }

    @Test
    fun pendingRemoval_thenDraftAndApplySuggestion_preservesOrder() = runBlocking {
        val bench = fixture.own("Supino")
        val hold = fixture.own("Agachamento")
        fixture.past(bench, SetValues(40_000, 12), SetValues(40_000, 12), SetValues(40_000, 12))
        val id = fixture.start(bench, hold)
        val vm = open(id)
        val exId = fixture.session(id).exercises[0].id
        val s2 = fixture.set(id, 1, exercise = 0).id
        val s3 = fixture.set(id, 2, exercise = 0).id
        val holdSet = fixture.set(id, 0, exercise = 1).id

        vm.removeSet(s3, windowMs = 5_000)
        vm.await { session!!.exercises[0].sets.size == 2 }

        withHeldWrites(
            vm = vm,
            heldSetId = holdSet,
            awaitDrained = { fixture.await { fixture.set(id, 0, exercise = 1).values.reps == 10 } },
        ) {
            vm.typeLoad(s2, "35")
            vm.applySuggestedLoad(exId)
        }

        withTimeout(1_000) {
            fixture.await {
                val sets = fixture.session(id).exercises[0].sets
                sets.size == 2 && sets[0].values.loadGrams == 40_000 && sets[1].values.loadGrams == 35_000
            }
        }
    }

    @Test
    fun pendingRemoval_thenQuickToggleCheckAndUncheck_endsUnchecked() = runBlocking {
        val bench = fixture.own("Supino")
        val hold = fixture.own("Agachamento")
        fixture.past(bench, SetValues(40_000, 10))
        val id = fixture.start(bench, hold)
        val vm = open(id)
        val s1 = fixture.set(id, 0, exercise = 0).id
        val s3 = fixture.set(id, 2, exercise = 0).id
        val holdSet = fixture.set(id, 0, exercise = 1).id

        vm.removeSet(s3, windowMs = 5_000)
        vm.await { session!!.exercises[0].sets.size == 2 }

        withHeldWrites(
            vm = vm,
            heldSetId = holdSet,
            awaitDrained = { fixture.await { fixture.set(id, 0, exercise = 1).values.reps == 10 } },
        ) {
            vm.toggle(s1, checked = true)
            vm.toggle(s1, checked = false)
        }

        withTimeout(1_000) {
            fixture.await { fixture.session(id).exercises[0].sets.size == 2 }
        }
        assertNull(fixture.set(id, 0, exercise = 0).confirmedAt)
    }

    @Test
    fun pendingRemoval_thenQuickToggleUncheckAndCheck_endsChecked() = runBlocking<Unit> {
        val bench = fixture.own("Supino")
        val hold = fixture.own("Agachamento")
        fixture.past(bench, SetValues(40_000, 10))
        val id = fixture.start(bench, hold)
        val vm = open(id)
        val s1 = fixture.set(id, 0, exercise = 0).id
        val s3 = fixture.set(id, 2, exercise = 0).id
        val holdSet = fixture.set(id, 0, exercise = 1).id
        sessions.confirm(s1)
        fixture.await { confirmedCount(id) == 1 }

        vm.removeSet(s3, windowMs = 5_000)
        vm.await { session!!.exercises[0].sets.size == 2 }

        withHeldWrites(
            vm = vm,
            heldSetId = holdSet,
            awaitDrained = { fixture.await { fixture.set(id, 0, exercise = 1).values.reps == 10 } },
        ) {
            vm.toggle(s1, checked = false)
            vm.toggle(s1, checked = true)
        }

        withTimeout(1_000) {
            fixture.await { fixture.session(id).exercises[0].sets.size == 2 }
        }
        assertNotNull(fixture.set(id, 0, exercise = 0).confirmedAt)
    }

    @Test
    fun failingPendingRemoval_thenAddSet_restoresLineShowsErrorAndSavesNewSet() = runBlocking {
        val bench = fixture.own("Supino")
        val hold = fixture.own("Agachamento")
        val id = fixture.start(bench, hold)
        val vm = open(id)
        val exId = fixture.session(id).exercises[0].id
        val s1 = fixture.set(id, 0, exercise = 0).id
        val s3 = fixture.set(id, 2, exercise = 0).id
        val holdSet = fixture.set(id, 0, exercise = 1).id

        failOn("DELETE")
        vm.removeSet(s1, windowMs = 5_000)
        vm.await { session!!.exercises[0].sets.size == 2 }

        withHeldWrites(
            vm = vm,
            heldSetId = holdSet,
            awaitDrained = { fixture.await { fixture.set(id, 0, exercise = 1).values.reps == 10 } },
        ) {
            vm.typeLoad(s3, "52,5")
            vm.addSet(exId)
        }

        val recovered = withTimeout(1_000) {
            vm.await { saveFailed && !hasPendingRemoval && session!!.exercises[0].sets.size == 4 }
        }
        assertTrue(recovered.session!!.exercises[0].sets.any { it.id == s1 })
        assertEquals(52_500, fixture.set(id, 2, exercise = 0).values.loadGrams)
        assertEquals(52_500, fixture.set(id, 3, exercise = 0).values.loadGrams)
        stopFailing()
    }

    @Test
    fun failingPendingRemoval_thenToggle_restoresLineShowsErrorAndSavesToggle() = runBlocking {
        val bench = fixture.own("Supino")
        val hold = fixture.own("Agachamento")
        fixture.past(bench, SetValues(40_000, 10))
        val id = fixture.start(bench, hold)
        val vm = open(id)
        val s1 = fixture.set(id, 0, exercise = 0).id
        val s3 = fixture.set(id, 2, exercise = 0).id
        val holdSet = fixture.set(id, 0, exercise = 1).id

        failOn("DELETE")
        vm.removeSet(s3, windowMs = 5_000)
        vm.await { session!!.exercises[0].sets.size == 2 }

        withHeldWrites(
            vm = vm,
            heldSetId = holdSet,
            awaitDrained = { fixture.await { fixture.set(id, 0, exercise = 1).values.reps == 10 } },
        ) {
            vm.toggle(s1, checked = true)
            vm.toggle(s1, checked = false)
        }

        val recovered = withTimeout(1_000) {
            vm.await { saveFailed && !hasPendingRemoval && session!!.exercises[0].sets.size == 3 }
        }
        assertNull(recovered.session!!.exercises[0].sets[0].confirmedAt)
        stopFailing()
    }

    private fun failSessionsOn(operation: String) =
        sql("CREATE TRIGGER fail_sessions BEFORE $operation ON workout_sessions BEGIN SELECT RAISE(ABORT, 'x'); END")

    private fun stopFailingSessions() = sql("DROP TRIGGER fail_sessions")

    private suspend fun sessionExists(id: Long) = sessions.observeSession(id).first() != null

    /** Treino sem carga em nenhuma série, com a última já confirmada: sobram duas pendentes. */
    private suspend fun emptyWithLastConfirmed(): Long {
        val id = fixture.start(fixture.own("Supino"))
        val last = fixture.set(id, 2).id
        sessions.updateValues(last, SetValues(loadGrams = 40_000, reps = 10))
        sessions.confirm(last)
        return id
    }

    @Test
    fun finish_afterMissingLoadError_isNotBlocked() = runBlocking<Unit> {
        val id = emptyWithLastConfirmed()
        val vm = open(id)
        vm.confirmOpen(fixture.set(id, 0).id)
        vm.await { error?.kind == FieldErrorKind.MISSING_LOAD }

        vm.requestFinish()

        val prompted = vm.await { finishPrompt != null }
        assertEquals(FinishPrompt.PendingSets(2), prompted.finishPrompt)
        assertNull(prompted.error)
        vm.finishWithoutPending()
        vm.await { finishSummary != null }
        assertNotNull(fixture.session(id).endedAt)
    }

    @Test
    fun discard_afterMissingLoadError_works() = runBlocking<Unit> {
        val id = fixture.start(fixture.own("Supino"))
        val vm = open(id)
        vm.confirmOpen(fixture.set(id, 0).id)
        vm.await { error?.kind == FieldErrorKind.MISSING_LOAD }

        vm.discardSession()

        vm.await { discarded }
        assertFalse(sessionExists(id))
    }

    @Test
    fun finish_withInvalidTypedValue_opensThatSetAndDoesNotFinish() = runBlocking<Unit> {
        val id = emptyWithLastConfirmed()
        val vm = open(id)
        val first = fixture.set(id, 0).id
        val second = fixture.set(id, 1).id
        vm.typeLoad(first, "1500")
        vm.open(second)
        vm.await { openSetId == second }

        vm.requestFinish()

        val shown = vm.await { openSetId == first && focus?.kind == FieldErrorKind.LOAD_RANGE }
        assertNull(shown.finishPrompt)
        assertFalse(shown.finishing)
        assertNull(fixture.session(id).endedAt)
    }

    private fun giveUps(): List<Pair<String, (SessionViewModel) -> Unit>> = listOf(
        "dismiss prompt" to { vm -> vm.dismissFinishPrompt() },
        "dismiss stale" to { vm -> vm.dismissStaleForVisit() },
        "back" to { vm -> vm.cancelPendingFinish() },
    )

    @Test
    fun retry_afterGivingUpDiscard_doesNotDiscard() = runBlocking<Unit> {
        for ((name, giveUp) in giveUps()) {
            val id = prefilled()
            val vm = open(id)
            failSessionsOn("DELETE")
            vm.discardSession()
            vm.await { saveFailed && !finishing }
            stopFailingSessions()

            giveUp(vm)
            vm.await { !saveFailed }
            vm.retry()
            delay(200)

            assertTrue(sessionExists(id), name)
            assertFalse(vm.state.value.discarded, name)
            sessions.discard(id)
        }
    }

    @Test
    fun newFinish_replacesAFailedDiscard() = runBlocking<Unit> {
        val id = prefilled()
        val vm = open(id)
        failSessionsOn("DELETE")
        vm.discardSession()
        vm.await { saveFailed && !finishing }
        vm.confirmOpen(fixture.set(id, 0).id)
        fixture.await { confirmedCount(id) == 1 }
        stopFailingSessions()

        vm.requestFinish()
        vm.await { finishPrompt != null }
        vm.finishWithoutPending()

        vm.await { finishSummary != null }
        assertFalse(vm.state.value.saveFailed)
        assertFalse(vm.state.value.discarded)
        assertNotNull(fixture.session(id).endedAt)
    }

    @Test
    fun discard_failure_thenNewDiscard_works() = runBlocking<Unit> {
        val id = prefilled()
        val vm = open(id)
        failSessionsOn("DELETE")
        vm.discardSession()
        vm.await { saveFailed && !finishing }
        stopFailingSessions()

        vm.discardSession()

        vm.await { discarded }
        assertFalse(sessionExists(id))
        assertFalse(vm.state.value.saveFailed)
    }

    @Test
    fun retryOfFinish_isFinishingUntilTheSummary() = runBlocking<Unit> {
        val id = prefilled()
        sessions.observeSession(id).first()!!.exercises.flatMap { it.sets }.forEach { sessions.confirm(it.id) }
        val vm = open(id)
        failSessionsOn("UPDATE")
        vm.requestFinish()
        vm.await { saveFailed && !finishing }
        stopFailingSessions()

        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val tx = fixture.container.appScope.launch(Dispatchers.IO) {
            fixture.db.withTransaction {
                entered.complete(Unit)
                release.await()
            }
        }
        entered.await()
        vm.retry()
        // Com o banco preso, o fim do treino está no meio: a tela não pode tomar isso por "encerrado".
        assertTrue(vm.state.value.finishing)
        release.complete(Unit)
        tx.join()

        val done = vm.await { finishSummary != null }
        assertEquals(id to 0, done.finishSummary)
        vm.await { !finishing }
    }

    @Test
    fun finish_whenReloadFails_showsFailureAndReleasesTheButton() = runBlocking<Unit> {
        val id = prefilled()
        val vm = open(id)
        sql("DROP TABLE workout_sets")

        vm.requestFinish()

        val failed = vm.await { saveFailed && !finishing }
        assertNull(failed.finishSummary)
        assertNull(failed.finishPrompt)
    }

    @Test
    fun finishStale_whenFinishIsRefused_isAFailureNotASuccess() = runBlocking<Unit> {
        val id = prefilled()
        val set = fixture.set(id, 0).id
        sessions.confirm(set)
        val vm = open(id)
        sql("UPDATE workout_sets SET confirmedAt = NULL")

        vm.finishStale(endedAt = fixture.now.toEpochMilli())

        val shown = vm.await { saveFailed && !finishing }
        assertNull(shown.finishSummary)
        assertNull(fixture.session(id).endedAt)
    }

    private suspend fun failDiscard(vm: SessionViewModel) {
        failSessionsOn("DELETE")
        vm.discardSession()
        vm.await { saveFailed && !finishing }
        stopFailingSessions()
    }

    @Test
    fun retry_afterAFailedDiscardAndAnAddedExercise_asksAgainInsteadOfDiscarding() = runBlocking<Unit> {
        val id = prefilled()
        val vm = open(id)
        failDiscard(vm)
        sessions.addExercises(id, listOf(fixture.own("Remada")))

        vm.retry()

        val ui = vm.await { finishPrompt != null }
        assertTrue(ui.finishPrompt is FinishPrompt.Discard)
        assertTrue(sessionExists(id))
        assertEquals(2, fixture.session(id).exercises.size)
        vm.discardSession()
        vm.await { discarded }
        assertFalse(sessionExists(id))
    }

    @Test
    fun retry_afterAFailedFinishAndAnAddedExercise_asksAboutPendingSets() = runBlocking<Unit> {
        val id = prefilled()
        sessions.observeSession(id).first()!!.exercises.flatMap { it.sets }.forEach { sessions.confirm(it.id) }
        val vm = open(id)
        failSessionsOn("UPDATE")
        vm.requestFinish()
        vm.await { saveFailed && !finishing }
        stopFailingSessions()
        sessions.addExercises(id, listOf(fixture.own("Remada")))

        vm.retry()

        val ui = vm.await { finishPrompt != null }
        assertTrue(ui.finishPrompt is FinishPrompt.PendingSets)
        assertNull(fixture.session(id).endedAt)
    }

    @Test
    fun retry_afterAFailedDiscardWithARemovalOpen_keepsTheWorkout() = runBlocking<Unit> {
        val id = prefilled()
        val vm = open(id)
        failDiscard(vm)
        vm.removeSet(fixture.set(id, 0).id, windowMs = 60_000)

        vm.retry()

        vm.await { finishPrompt != null }
        assertTrue(sessionExists(id))
        assertEquals(3, fixture.session(id).exercises[0].sets.size)
    }

    @Test
    fun retry_afterAFailedDiscardAndUndoRemoval_keepsTheWorkoutAndTheSet() = runBlocking<Unit> {
        val id = prefilled()
        val vm = open(id)
        failDiscard(vm)
        vm.removeSet(fixture.set(id, 0).id, windowMs = 60_000)
        assertTrue(vm.undoRemoveSet())

        vm.retry()

        vm.await { finishPrompt != null }
        assertTrue(sessionExists(id))
        assertEquals(3, fixture.session(id).exercises[0].sets.size)
    }

    @Test
    fun retry_afterAFailedFinishWithARemovalOpen_doesNotKeepTheRemovedSet() = runBlocking<Unit> {
        val id = prefilled()
        sessions.observeSession(id).first()!!.exercises.flatMap { it.sets }.forEach { sessions.confirm(it.id) }
        val vm = open(id)
        failSessionsOn("UPDATE")
        vm.requestFinish()
        vm.await { saveFailed && !finishing }
        stopFailingSessions()
        vm.removeSet(fixture.set(id, 0).id, windowMs = 60_000)

        vm.retry()

        vm.await { finishSummary != null }
        assertEquals(2, fixture.session(id).exercises[0].sets.size)
    }

    @Test
    fun retryStale_afterAFailedStaleFinish_endsAtTheChosenTime() = runBlocking<Unit> {
        val id = prefilled()
        sessions.confirm(fixture.set(id, 0).id)
        // O horário escolhido não é o do relógio: repetir com o relógio daria outro resultado.
        val chosen = fixture.now.minusSeconds(3_600).toEpochMilli()
        val vm = open(id)
        failSessionsOn("UPDATE")
        vm.finishStale(chosen)
        vm.await { saveFailed && !finishing }
        stopFailingSessions()

        vm.retryStale()

        vm.await { finishSummary != null }
        assertEquals(chosen, fixture.session(id).endedAt)
    }

    private suspend fun giveUpAndKeepWorking(vm: SessionViewModel, id: Long) {
        // O descarte falhou e a pessoa seguiu treinando: ela mexeu no treino, então o descarte não vale mais.
        vm.typeLoad(fixture.set(id, 1).id, "50")
        vm.commit(fixture.set(id, 1).id)
        fixture.await { fixture.set(id, 1).values.loadGrams == 50_000 }
    }

    @Test
    fun retry_afterAFailedDiscardAndAnEdit_keepsTheWorkoutAndTheEdit() = runBlocking<Unit> {
        val id = prefilled()
        val vm = open(id)
        failSessionsOn("DELETE")
        vm.discardSession()
        vm.await { saveFailed && !finishing }
        stopFailingSessions()

        giveUpAndKeepWorking(vm, id)

        assertFalse(vm.state.value.saveFailed)
        vm.retry()
        delay(300)
        assertTrue(sessionExists(id))
        assertFalse(vm.state.value.discarded)
        assertEquals(50_000, fixture.set(id, 1).values.loadGrams)
    }

    @Test
    fun retry_afterAFailedDiscard_andALaterFailedEdit_repeatsOnlyTheEdit() = runBlocking<Unit> {
        val id = prefilled()
        val vm = open(id)
        failSessionsOn("DELETE")
        vm.discardSession()
        vm.await { saveFailed && !finishing }
        stopFailingSessions()
        failOn("UPDATE")
        vm.typeLoad(fixture.set(id, 1).id, "50")
        vm.commit(fixture.set(id, 1).id)
        vm.await { saveFailed }
        stopFailing()

        vm.retry()

        fixture.await { fixture.set(id, 1).values.loadGrams == 50_000 }
        delay(300)
        assertTrue(sessionExists(id))
        assertFalse(vm.state.value.discarded)
    }

    @Test
    fun retry_afterAFailedFinishAndAnEdit_doesNotFinish() = runBlocking<Unit> {
        val id = prefilled()
        sessions.observeSession(id).first()!!.exercises.flatMap { it.sets }.forEach { sessions.confirm(it.id) }
        val vm = open(id)
        failSessionsOn("UPDATE")
        vm.requestFinish()
        vm.await { saveFailed && !finishing }
        stopFailingSessions()

        giveUpAndKeepWorking(vm, id)

        assertFalse(vm.state.value.saveFailed)
        vm.retry()
        delay(300)
        assertNull(fixture.session(id).endedAt)
        assertNull(vm.state.value.finishSummary)
        assertEquals(50_000, fixture.set(id, 1).values.loadGrams)
    }

    @Test
    fun retry_afterAFailedDiscardAndAnAddedSet_keepsTheWorkout() = runBlocking<Unit> {
        val id = prefilled()
        val vm = open(id)
        failSessionsOn("DELETE")
        vm.discardSession()
        vm.await { saveFailed && !finishing }
        stopFailingSessions()

        vm.addSet(fixture.session(id).exercises[0].id)
        fixture.await { fixture.session(id).exercises[0].sets.size == 4 }

        vm.retry()
        delay(300)
        assertTrue(sessionExists(id))
    }

    @Test
    fun typingAfterAFailedDiscard_cancelsTheDiscardBeforeAnyWrite() = runBlocking<Unit> {
        val id = prefilled()
        val vm = open(id)
        failSessionsOn("DELETE")
        vm.discardSession()
        vm.await { saveFailed && !finishing }
        stopFailingSessions()

        vm.typeLoad(fixture.set(id, 1).id, "5")

        vm.await { !saveFailed }
        vm.retry()
        delay(300)
        assertTrue(sessionExists(id))
    }

    @Test
    fun failedDiscard_doesNotForgetAnEarlierFailedWrite() = runBlocking<Unit> {
        val id = prefilled()
        val vm = open(id)
        failOn("UPDATE")
        vm.typeLoad(fixture.set(id, 1).id, "50")
        vm.commit(fixture.set(id, 1).id)
        vm.await { saveFailed }
        failSessionsOn("DELETE")

        vm.discardSession()
        vm.await { !finishing }
        stopFailing()
        stopFailingSessions()

        // Desistir do descarte mantém o aviso da gravação da série que ainda não foi salva.
        vm.dismissFinishPrompt()
        assertTrue(vm.state.value.saveFailed)
        vm.retry()
        fixture.await { fixture.set(id, 1).values.loadGrams == 50_000 }
        assertTrue(sessionExists(id))
    }

    @Test
    fun step_startsFromTheValueJustSaved_evenIfTheShownStateIsStale() = runBlocking<Unit> {
        // A tela só enxerga o estado combinado depois do despacho: com o principal parado, ele fica para trás.
        val scheduler = kotlinx.coroutines.test.TestCoroutineScheduler()
        Dispatchers.setMain(kotlinx.coroutines.test.StandardTestDispatcher(scheduler))
        val id = fixture.start(fixture.own("Supino"))
        val vm = SessionViewModel(
            sessionId = id,
            sessions = sessions,
            exercises = fixture.container.exercises,
            runner = fixture.container.workoutRunner,
            appScope = fixture.container.appScope,
            elapsedRealtime = { elapsed },
        )
        store.put("session", vm)
        withTimeout(5_000) { while (!vm.state.value.loaded) { scheduler.runCurrent(); delay(10) } }
        val set = fixture.set(id, 0).id
        vm.typeLoad(set, "40")
        vm.commit(set)
        fixture.await { fixture.set(id, 0).values.loadGrams == 40_000 }
        delay(150)

        vm.stepLoad(set, up = true)

        fixture.await { fixture.set(id, 0).values.loadGrams == 42_500 }
        vm.typeReps(set, "8")
        vm.commit(set)
        fixture.await { fixture.set(id, 0).values.reps == 8 }
        delay(150)
        vm.stepReps(set, up = true)
        fixture.await { fixture.set(id, 0).values.reps == 9 }
    }

    @Test
    fun finishActions_afterTheSummary_areIgnored() = runBlocking<Unit> {
        val id = prefilled()
        sessions.observeSession(id).first()!!.exercises.flatMap { it.sets }.forEach { sessions.confirm(it.id) }
        val vm = open(id)
        vm.requestFinish()
        vm.await { finishSummary != null && !finishing }

        vm.finishWithoutPending()
        vm.confirmAllAndFinish()
        vm.discardSession()
        delay(200)

        val after = vm.state.value
        assertNull(after.finishPrompt)
        assertFalse(after.finishing)
        assertFalse(after.discarded)
        assertEquals(id to 0, after.finishSummary)
    }

    private suspend fun SessionViewModel.settle() {
        delay(300)
    }

    @Test
    fun retry_afterTwoFailedAdditions_repeatsTheWarmupAndTheWorkSet() = runBlocking<Unit> {
        val id = prefilled()
        val vm = open(id)
        val exerciseId = fixture.session(id).exercises[0].id
        failOn("INSERT")

        vm.addSet(exerciseId)
        vm.addSet(exerciseId, warmup = true)
        vm.await { saveFailed }
        vm.settle()
        stopFailing()
        vm.retry()

        fixture.await { fixture.session(id).exercises[0].sets.size == 5 }
        assertEquals(1, fixture.session(id).exercises[0].sets.count { it.warmup })
    }

    @Test
    fun undoRemoval_afterAnEarlierFailedRemoval_retryDoesNotDeleteTheRestoredSet() = runBlocking<Unit> {
        val id = prefilled()
        val vm = open(id)
        val last = fixture.set(id, 2).id
        failOn("DELETE")
        vm.removeSet(last, windowMs = 50)
        vm.await { saveFailed && !hasPendingRemoval && session!!.exercises[0].sets.size == 3 }
        stopFailing()

        vm.removeSet(last, windowMs = 60_000)
        assertTrue(vm.undoRemoveSet())

        vm.await { !saveFailed }
        vm.retry()
        vm.settle()
        assertEquals(3, fixture.session(id).exercises[0].sets.size)
    }

    @Test
    fun retry_ofAConfirmation_writesThePendingRemovalFirst() = runBlocking<Unit> {
        val id = prefilled()
        val vm = open(id)
        val first = fixture.set(id, 0).id
        val last = fixture.set(id, 2).id
        failOn("UPDATE")
        vm.confirmOpen(first)
        vm.await { saveFailed }
        stopFailing()
        vm.removeSet(last, windowMs = 60_000)

        vm.retry()

        fixture.await { fixture.session(id).exercises[0].sets.size == 2 }
        fixture.await { fixture.set(id, 0).confirmedAt != null }
    }

    private suspend fun twoTimedSets(): Triple<Long, Long, Long> {
        val plank = fixture.own("Prancha", ExerciseType.TIME)
        val id = fixture.start(plank)
        val a = fixture.set(id, 0).id
        val b = fixture.set(id, 1).id
        sessions.updateValues(a, SetValues(seconds = 60))
        sessions.updateValues(b, SetValues(seconds = 60))
        return Triple(id, a, b)
    }

    private fun runningTimedSet(): Long? =
        fixture.container.workoutRunner.timerState.value.currentRun?.takeIf { it.kind == TimerKind.SET }?.setId

    @Test
    fun retry_ofAFailedTimedStart_doesNotReplaceAnotherSetAlreadyStarted() = runBlocking<Unit> {
        val (id, a, b) = twoTimedSets()
        val vm = open(id)
        failOn("UPDATE")
        vm.stepTime(a, up = true)
        vm.startTimedSet(a)
        vm.await { saveFailed }
        vm.settle()
        stopFailing()
        elapsed += 1_000

        vm.startTimedSet(b)
        fixture.await { runningTimedSet() == b }
        vm.retry()
        vm.settle()

        assertEquals(b, runningTimedSet())
    }

    @Test
    fun retry_ofAFailedTimedStop_recordsTheTimeOfTheOriginalTap() = runBlocking<Unit> {
        val (id, a, _) = twoTimedSets()
        val vm = open(id)
        vm.startTimedSet(a)
        fixture.await { runningTimedSet() == a }
        ShadowSystemClock.advanceBy(Duration.ofSeconds(20))
        elapsed += 1_000
        failOn("UPDATE")
        vm.stopTimedSet(a)
        vm.await { saveFailed }
        stopFailing()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(30))

        vm.retry()

        fixture.await { fixture.set(id, 0).confirmedAt != null }
        assertEquals(20, fixture.set(id, 0).values.seconds)
    }

    @Test
    fun staleDialog_doesNotInheritAFinishThatFailedBefore() = runBlocking<Unit> {
        val id = prefilled()
        sessions.observeSession(id).first()!!.exercises.flatMap { it.sets }.forEach { sessions.confirm(it.id) }
        val vm = open(id)
        failSessionsOn("UPDATE")
        vm.requestFinish()
        vm.await { saveFailed && !finishing }
        stopFailingSessions()

        vm.staleDialogShown()

        vm.await { !saveFailed }
        vm.retryStale()
        vm.settle()
        assertNull(fixture.session(id).endedAt)
        assertNull(vm.state.value.finishSummary)
    }

    @Test
    fun staleDialog_keepsItsOwnFailedFinish_afterBeingShownAgain() = runBlocking<Unit> {
        val id = prefilled()
        sessions.confirm(fixture.set(id, 0).id)
        val chosen = fixture.now.minusSeconds(3_600).toEpochMilli()
        val vm = open(id)
        vm.staleDialogShown()
        failSessionsOn("UPDATE")
        vm.finishStale(chosen)
        vm.await { saveFailed && !finishing }
        stopFailingSessions()

        // Girar a tela mostra o aviso de novo, mas a escolha dele continua valendo.
        vm.staleDialogShown()
        vm.retryStale()

        vm.await { finishSummary != null }
        assertEquals(chosen, fixture.session(id).endedAt)
    }

    @Test
    fun retry_afterAFailedConfirmAllAndFinish_andAnAddedExercise_asksAboutPendingSets() = runBlocking<Unit> {
        val id = prefilled()
        sessions.confirm(fixture.set(id, 0).id)
        val vm = open(id)
        // Só o encerramento falha: confirmar tudo, que também toca o treino, passa.
        sql("CREATE TRIGGER fail_sessions BEFORE UPDATE OF endedAt ON workout_sessions BEGIN SELECT RAISE(ABORT, 'x'); END")
        vm.confirmAllAndFinish()
        vm.await { saveFailed && !finishing }
        stopFailingSessions()
        sessions.addExercises(id, listOf(fixture.own("Remada")))

        vm.retry()

        val ui = vm.await { finishPrompt != null }
        assertTrue(ui.finishPrompt is FinishPrompt.PendingSets)
        assertNull(fixture.session(id).endedAt)
    }

    @Test
    fun retry_afterAFailedFinishWithoutPending_andAnAddedExercise_asksAboutPendingSets() = runBlocking<Unit> {
        val id = prefilled()
        sessions.confirm(fixture.set(id, 0).id)
        val vm = open(id)
        failSessionsOn("UPDATE")
        vm.finishWithoutPending()
        vm.await { saveFailed && !finishing }
        stopFailingSessions()
        sessions.addExercises(id, listOf(fixture.own("Remada")))

        vm.retry()

        val ui = vm.await { finishPrompt != null }
        assertTrue(ui.finishPrompt is FinishPrompt.PendingSets)
        assertNull(fixture.session(id).endedAt)
    }

    @Test
    fun retry_whenACommonWriteFailsAgain_keepsTheFailedDiscardForTheNextTry() = runBlocking<Unit> {
        val id = prefilled()
        val vm = open(id)
        val second = fixture.set(id, 1).id
        failOn("UPDATE")
        vm.typeLoad(second, "50")
        vm.commit(second)
        vm.await { saveFailed }
        failSessionsOn("DELETE")
        vm.discardSession()
        vm.await { !finishing }
        vm.settle()

        // A gravação comum falha de novo: o descarte volta para a lista e ainda não é pedido.
        vm.retry()
        vm.settle()
        assertTrue(vm.hasPendingFinish)
        assertNull(vm.state.value.finishPrompt)
        assertTrue(sessionExists(id))

        stopFailing()
        stopFailingSessions()
        vm.retry()

        val ui = vm.await { finishPrompt != null }
        assertTrue(ui.finishPrompt is FinishPrompt.Discard)
        fixture.await { fixture.set(id, 1).values.loadGrams == 50_000 }
        assertTrue(sessionExists(id))
    }

    @Test
    fun requestDiscard_usesTheCurrentState_evenIfTheShownStateIsStale() = runBlocking<Unit> {
        val scheduler = kotlinx.coroutines.test.TestCoroutineScheduler()
        Dispatchers.setMain(kotlinx.coroutines.test.StandardTestDispatcher(scheduler))
        val id = prefilled()
        val vm = SessionViewModel(
            sessionId = id,
            sessions = sessions,
            exercises = fixture.container.exercises,
            runner = fixture.container.workoutRunner,
            appScope = fixture.container.appScope,
            elapsedRealtime = { elapsed },
        )
        store.put("session", vm)
        withTimeout(5_000) { while (!vm.state.value.loaded) { scheduler.runCurrent(); delay(10) } }
        vm.confirmOpen(fixture.set(id, 0).id)
        fixture.await { fixture.set(id, 0).confirmedAt != null }
        delay(150)

        vm.requestDiscard()
        scheduler.runCurrent()

        assertEquals(FinishPrompt.Discard(nothingConfirmed = false), vm.state.value.finishPrompt)
    }

    @Test
    fun undoRemoval_keepsOtherFailedWritesOnSameSet() = runBlocking<Unit> {
        val id = prefilled()
        val vm = open(id)
        val first = fixture.set(id, 0).id
        failOn("UPDATE")
        vm.confirmOpen(first)
        vm.await { saveFailed }
        stopFailing()

        vm.removeSet(first, windowMs = 60_000)
        vm.await { hasPendingRemoval }
        assertTrue(vm.undoRemoveSet())
        vm.await { !hasPendingRemoval }

        assertTrue(vm.state.value.saveFailed)
        vm.retry()

        fixture.await { confirmedCount(id) == 1 }
        vm.await { !saveFailed }
    }

    @Test
    fun retry_withCommonFailureFailedDiscardAndPendingRemoval_flushesRemovalAndRepeatsDiscard() = runBlocking<Unit> {
        val id = prefilled()
        val vm = open(id)
        val first = fixture.set(id, 0).id
        val second = fixture.set(id, 1).id
        failOn("UPDATE")
        vm.typeLoad(second, "55")
        vm.commit(second)
        vm.await { saveFailed }
        failSessionsOn("DELETE")
        vm.discardSession()
        vm.await { !finishing }
        vm.settle()
        stopFailing()
        stopFailingSessions()
        vm.removeSet(first, windowMs = 60_000)
        vm.await { hasPendingRemoval }

        vm.retry()

        val ui = vm.await { finishPrompt != null }
        assertTrue(ui.finishPrompt is FinishPrompt.Discard)
        fixture.await { setCount(id) == 2 && fixture.set(id, 0).values.loadGrams == 55_000 }
    }

    @Test
    fun retry_ofAFailedTimedStop_recordsMeasuredTimeEvenAfterAnotherTimedSetStarted() = runBlocking<Unit> {
        val (id, a, b) = twoTimedSets()
        val vm = open(id)
        vm.startTimedSet(a)
        fixture.await { runningTimedSet() == a }
        ShadowSystemClock.advanceBy(Duration.ofSeconds(20))
        elapsed += 1_000
        failOn("UPDATE")
        vm.stopTimedSet(a)
        vm.await { saveFailed }
        stopFailing()

        vm.startTimedSet(b)
        fixture.await { runningTimedSet() == b }
        vm.retry()

        fixture.await { fixture.set(id, 0).confirmedAt != null }
        assertEquals(20, fixture.set(id, 0).values.seconds)
        assertEquals(b, runningTimedSet())
    }

    @Test
    fun failedTimedStop_alarmDoesNotOverwriteWithTarget() = runBlocking<Unit> {
        val (id, a, _) = twoTimedSets()
        val vm = open(id)
        vm.startTimedSet(a)
        fixture.await { runningTimedSet() == a }
        val runA = fixture.container.workoutRunner.timerState.value.currentRun!!
        ShadowSystemClock.advanceBy(Duration.ofSeconds(15))
        elapsed += 15_000
        failOn("UPDATE")
        vm.stopTimedSet(a)
        vm.await { saveFailed }
        stopFailing()

        ShadowSystemClock.advanceBy(Duration.ofSeconds(50))
        elapsed += 50_000
        fixture.container.workoutRunner.onDeadline(runA.token, fromBackup = true)
        vm.settle()
        assertNull(fixture.set(id, 0).confirmedAt)

        vm.retry()
        fixture.await { fixture.set(id, 0).confirmedAt != null }
        assertEquals(15, fixture.set(id, 0).values.seconds)
    }

    @Test
    fun retry_ofAFailedTimedStart_doesNotReplaceARunningRest() = runBlocking<Unit> {
        val bench = fixture.own("Supino")
        val plank = fixture.own("Prancha", ExerciseType.TIME)
        fixture.past(bench, SetValues(40_000, 10))
        val id = fixture.start(bench, plank)
        val vm = open(id)
        val benchSet = fixture.set(id, 0, exercise = 0).id
        val plankSet = fixture.set(id, 0, exercise = 1).id
        failOn("UPDATE")
        vm.stepTime(plankSet, up = true)
        vm.startTimedSet(plankSet)
        vm.await { saveFailed }
        vm.settle()
        stopFailing()

        vm.confirmOpen(benchSet)
        fixture.await {
            val run = fixture.container.restTimer.state.value.currentRun
            run?.kind == TimerKind.REST && run.setId == benchSet
        }
        vm.retry()
        vm.settle()

        val run = fixture.container.restTimer.state.value.currentRun
        assertEquals(TimerKind.REST, run?.kind)
        assertEquals(benchSet, run?.setId)
    }

    @Test
    fun retry_afterAddSetSavesAndReloadFails_doesNotDuplicateSet() = runBlocking<Unit> {
        val id = prefilled()
        val vm = open(id)
        val exerciseId = fixture.session(id).exercises[0].id
        sql("ALTER TABLE exercises RENAME TO exercises_off")

        vm.addSet(exerciseId)
        vm.await { saveFailed }
        sql("ALTER TABLE exercises_off RENAME TO exercises")

        vm.retry()
        vm.await { !saveFailed }
        vm.settle()

        assertEquals(4, setCount(id))
    }

    @Test
    fun staleFinish_whenStoppedAtInvalidField_resetsStaleChoiceMade() = runBlocking<Unit> {
        val id = prefilled()
        sessions.confirm(fixture.set(id, 0).id)
        val second = fixture.set(id, 1).id
        val vm = open(id)
        vm.staleDialogShown()
        vm.typeLoad(second, "2000")
        vm.finishStale(fixture.now.minusSeconds(3_600).toEpochMilli())
        vm.await { focus?.kind == FieldErrorKind.LOAD_RANGE && staleDismissed }

        vm.typeLoad(second, "50")
        vm.commit(second)
        fixture.await { fixture.set(id, 1).values.loadGrams == 50_000 }

        failSessionsOn("DELETE")
        vm.discardSession()
        vm.await { saveFailed && !finishing }
        stopFailingSessions()

        vm.clearStaleDismissal()
        vm.staleDialogShown()

        vm.await { !saveFailed }
        assertFalse(vm.hasPendingFinish)
    }
}

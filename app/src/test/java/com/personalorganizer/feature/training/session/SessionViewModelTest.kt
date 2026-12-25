package com.personalorganizer.feature.training.session

import androidx.lifecycle.ViewModelStore
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.SetValues
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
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
        vm.removeSet(first)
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
}

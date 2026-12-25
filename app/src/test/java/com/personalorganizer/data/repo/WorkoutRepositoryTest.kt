package com.personalorganizer.data.repo

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.data.catalog.WorkoutTemplates
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.domain.workout.WorkoutTarget
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class WorkoutRepositoryTest {
    private val sp = ZoneId.of("America/Sao_Paulo")
    private val clock = Clock.fixed(LocalDateTime.of(2026, 12, 24, 12, 0).atZone(sp).toInstant(), sp)
    private lateinit var db: AppDatabase
    private lateinit var exercises: ExerciseRepository
    private lateinit var repo: WorkoutRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        exercises = ExerciseRepository(db, clock)
        repo = WorkoutRepository(db, clock, exercises)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun own(
        name: String,
        type: ExerciseType = ExerciseType.LOAD_REPS,
        rest: Int = 90,
    ): Long = exercises.create(
        ExerciseDraft(
            name = name,
            muscle = MuscleGroup.CHEST,
            type = type,
            equipment = if (type == ExerciseType.LOAD_REPS) Equipment.BARBELL else null,
            loadStepGrams = 2_500,
            note = null,
            defaultRestSeconds = rest,
        ),
    )

    @Test
    fun create_goesToTheEnd() = runBlocking {
        val a = repo.create("  A  ")
        val b = repo.create("B")
        val c = repo.create("C")

        assertEquals(listOf(a to "A", b to "B", c to "C"), repo.observeSummaries().first().map { it.id to it.name })
    }

    @Test
    fun addExercises_keepsOrderAndUsesDefaults() = runBlocking {
        val w = repo.create("Treino")
        val e1 = own("Supino", ExerciseType.LOAD_REPS, rest = 120)
        val e2 = own("Prancha", ExerciseType.TIME, rest = 45)
        val e3 = own("Corrida", ExerciseType.CARDIO, rest = 0)

        repo.addExercises(w, listOf(e3, e1, e2))

        val items = repo.observeWorkout(w).first()!!.items
        assertEquals(listOf(e3, e1, e2), items.map { it.exercise.id })
        assertEquals(
            WorkoutTarget(sets = 1, warmupSets = 0, repsMin = null, repsMax = null, seconds = 1_200, restSeconds = 0),
            items[0].target,
        )
        assertEquals(
            WorkoutTarget(sets = 3, warmupSets = 0, repsMin = 8, repsMax = 12, seconds = null, restSeconds = 120),
            items[1].target,
        )
        assertEquals(
            WorkoutTarget(sets = 3, warmupSets = 0, repsMin = null, repsMax = null, seconds = 30, restSeconds = 45),
            items[2].target,
        )
    }

    @Test
    fun addExercises_sameExerciseTwice_isAllowed() = runBlocking {
        val w = repo.create("Treino")
        val e = own("Supino")

        repo.addExercises(w, listOf(e, e))

        val items = repo.observeWorkout(w).first()!!.items
        assertEquals(2, items.size)
        assertEquals(listOf(e, e), items.map { it.exercise.id })
    }

    @Test
    fun moveBlock_singleItemJumpsOverPair() = runBlocking {
        val w = repo.create("Treino")
        val a = own("A")
        val b = own("B")
        val c = own("C")
        repo.addExercises(w, listOf(a, b, c))
        val initial = repo.observeWorkout(w).first()!!.items
        assertTrue(repo.joinWithNext(initial[1].id))

        repo.moveBlock(initial[0].id, +1)

        val moved = repo.observeWorkout(w).first()!!.items
        assertEquals(listOf("B", "C", "A"), moved.map { it.exercise.name })
        assertEquals(listOf(true, false, false), moved.map { it.supersetWithNext })
    }

    @Test
    fun moveBlock_pairMovesTogether() = runBlocking {
        val w = repo.create("Treino")
        val a = own("A")
        val b = own("B")
        val c = own("C")
        repo.addExercises(w, listOf(a, b, c))
        val initial = repo.observeWorkout(w).first()!!.items
        assertTrue(repo.joinWithNext(initial[1].id))

        repo.moveBlock(initial[2].id, -1) // move a partir do segundo do par

        val moved = repo.observeWorkout(w).first()!!.items
        assertEquals(listOf("B", "C", "A"), moved.map { it.exercise.name })
        assertEquals(listOf(true, false, false), moved.map { it.supersetWithNext })
    }

    @Test
    fun moveBlock_beyondEdge_changesNothing() = runBlocking {
        val w = repo.create("Treino")
        val a = own("A")
        val b = own("B")
        repo.addExercises(w, listOf(a, b))
        val initial = repo.observeWorkout(w).first()!!.items

        repo.moveBlock(initial[0].id, -1)
        assertEquals(listOf("A", "B"), repo.observeWorkout(w).first()!!.items.map { it.exercise.name })
        repo.moveBlock(initial[1].id, +1)
        assertEquals(listOf("A", "B"), repo.observeWorkout(w).first()!!.items.map { it.exercise.name })
    }

    @Test
    fun joinWithNext_last_returnsFalse() = runBlocking {
        val w = repo.create("Treino")
        repo.addExercises(w, listOf(own("A"), own("B")))
        val items = repo.observeWorkout(w).first()!!.items

        assertFalse(repo.joinWithNext(items.last().id))
        assertEquals(listOf(false, false), repo.observeWorkout(w).first()!!.items.map { it.supersetWithNext })
    }

    @Test
    fun joinWithNext_nextAlreadyPaired_returnsFalse() = runBlocking {
        val w = repo.create("Treino")
        repo.addExercises(w, listOf(own("A"), own("B"), own("C")))
        val items = repo.observeWorkout(w).first()!!.items
        assertTrue(repo.joinWithNext(items[1].id))

        assertFalse(repo.joinWithNext(items[0].id))
        assertEquals(listOf(false, true, false), repo.observeWorkout(w).first()!!.items.map { it.supersetWithNext })
    }

    @Test
    fun split_fromSecondItem_breaksPair() = runBlocking {
        val w = repo.create("Treino")
        repo.addExercises(w, listOf(own("A"), own("B")))
        val items = repo.observeWorkout(w).first()!!.items
        assertTrue(repo.joinWithNext(items[0].id))

        repo.split(items[1].id)

        assertEquals(listOf(false, false), repo.observeWorkout(w).first()!!.items.map { it.supersetWithNext })
    }

    @Test
    fun removeItem_halfOfPair_breaksPairAndReindexes() = runBlocking {
        val w = repo.create("Treino")
        repo.addExercises(w, listOf(own("A"), own("B"), own("C")))
        val items = repo.observeWorkout(w).first()!!.items
        assertTrue(repo.joinWithNext(items[0].id))

        repo.removeItem(items[0].id)

        val remaining = repo.observeWorkout(w).first()!!.items
        assertEquals(listOf("B", "C"), remaining.map { it.exercise.name })
        assertEquals(listOf(false, false), remaining.map { it.supersetWithNext })
        db.query("SELECT position FROM workout_items WHERE workoutId = $w ORDER BY position", null).use { cursor ->
            val positions = buildList { while (cursor.moveToNext()) add(cursor.getInt(0)) }
            assertEquals(listOf(0, 1), positions)
        }
    }

    @Test
    fun duplicate_copiesItemsAndPairs() = runBlocking {
        val w1 = repo.create("A")
        val w2 = repo.create("B")
        val e1 = own("Supino")
        val e2 = own("Crucifixo")
        repo.addExercises(w1, listOf(e1, e2))
        val firstItems = repo.observeWorkout(w1).first()!!.items
        repo.updateTarget(firstItems[0].id, WorkoutTarget(4, 1, 6, 8, null, 120))
        assertTrue(repo.joinWithNext(firstItems[0].id))

        val copyId = assertNotNull(repo.duplicate(w1, " (cópia)"))

        assertEquals(listOf(w1, copyId, w2), repo.observeSummaries().first().map { it.id })
        val copy = repo.observeWorkout(copyId).first()!!
        assertEquals("A (cópia)", copy.name)
        assertEquals(listOf(e1, e2), copy.items.map { it.exercise.id })
        assertEquals(WorkoutTarget(4, 1, 6, 8, null, 120), copy.items[0].target)
        assertEquals(listOf(true, false), copy.items.map { it.supersetWithNext })

        // editar a cópia não altera o original
        repo.rename(copyId, "A alterado")
        repo.removeItem(copy.items[0].id)
        assertEquals("A", repo.observeWorkout(w1).first()!!.name)
        assertEquals(2, repo.observeWorkout(w1).first()!!.items.size)
    }

    @Test
    fun delete_keepsFinishedSessions() = runBlocking {
        val w = repo.create("Treino A")
        val day = LocalDate.of(2026, 12, 20).toEpochDay()
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO workout_sessions (workoutId, name, epochDay, startedAt, endedAt, lastActivityAt) " +
                "VALUES ($w, 'Treino A', $day, 1, 2, 2)",
        )
        val exercise = own("Supino")
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO workout_session_exercises (id, sessionId, exerciseId, position, name, muscle, type, " +
                "restSeconds, supersetWithNext) " +
                "SELECT 1, id, $exercise, 0, 'Supino', 'CHEST', 'LOAD_REPS', 90, 0 FROM workout_sessions",
        )
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO workout_sets (sessionExerciseId, position, warmup, loadGrams, reps, confirmedAt) " +
                "VALUES (1, 0, 0, 40000, 8, 2)",
        )

        repo.delete(w)

        assertNull(repo.observeWorkout(w).first())
        db.query("SELECT workoutId, name FROM workout_sessions", null).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertTrue(cursor.isNull(0))
            assertEquals("Treino A", cursor.getString(1))
        }
        db.query("SELECT name, exerciseId FROM workout_session_exercises", null).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("Supino", cursor.getString(0))
            assertEquals(exercise, cursor.getLong(1))
        }
        db.query("SELECT loadGrams, reps FROM workout_sets", null).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(40_000, cursor.getInt(0))
            assertEquals(8, cursor.getInt(1))
        }
    }

    @Test
    fun createFromTemplate_abc_createsThreeEditableWorkouts() = runBlocking {
        val abc = WorkoutTemplates.all.single { it.key == "abc" }

        val ids = repo.createFromTemplate(abc)

        assertEquals(3, ids.size)
        val first = repo.observeWorkout(ids[0]).first()!!
        assertEquals("Treino A: peito e tríceps", first.name)
        assertEquals(5, first.items.size)
        assertEquals("supino_reto", first.items[0].exercise.catalogKey)
        assertEquals(WorkoutTarget(4, 0, 8, 10, null, 90), first.items[0].target)
        repo.rename(ids[0], "Meu A")
        assertEquals("Meu A", repo.observeWorkout(ids[0]).first()!!.name)
    }

    @Test
    fun createFromTemplate_hiddenExercise_isUsedAndStaysHidden() = runBlocking {
        exercises.ensureCatalog()
        val supino = exercises.observeVisible().first().first { it.catalogKey == "supino_reto" }
        exercises.setHidden(supino.id, true)
        val full = WorkoutTemplates.all.single { it.key == "corpo_inteiro" }

        val id = repo.createFromTemplate(full).single()

        val workout = repo.observeWorkout(id).first()!!
        assertTrue(workout.items.any { it.exercise.id == supino.id })
        assertTrue(exercises.observeVisible().first().none { it.id == supino.id })
        assertTrue(exercises.observeHiddenReady().first().any { it.id == supino.id })
    }

    @Test
    fun createFromTemplate_exerciseWithAnotherType_getsDefaultTargetKeepingSets() = runBlocking {
        exercises.ensureCatalog()
        db.openHelper.writableDatabase.execSQL(
            "UPDATE exercises SET type = 'TIME' WHERE catalogKey = 'supino_reto'",
        )
        val template = WorkoutTemplates.all.single { it.key == "corpo_inteiro" }
        val templateItem = template.days.first().items.first { it.exerciseKey == "supino_reto" }

        val id = repo.createFromTemplate(template).first()

        val item = repo.observeWorkout(id).first()!!.items.first { it.exercise.catalogKey == "supino_reto" }
        assertEquals(templateItem.sets, item.target.sets)
        assertNull(item.target.repsMin)
        assertNull(item.target.repsMax)
        assertEquals(30, item.target.seconds)
    }

    @Test
    fun addExercises_skipsArchived() = runBlocking {
        exercises.ensureCatalog()
        val supino = exercises.observeVisible().first().first { it.catalogKey == "supino_reto" }
        exercises.setHidden(supino.id, true)
        val w = repo.create("Treino")
        val other = own("Meu")

        repo.addExercises(w, listOf(supino.id, other))

        val items = repo.observeWorkout(w).first()!!.items
        assertEquals(listOf(other), items.map { it.exercise.id })
        assertEquals(0, db.workouts().getItems(w).single().position)
    }

    @Test
    fun summaries_lastDoneUsesOnlyFinishedSessions() = runBlocking {
        val w = repo.create("A")
        repo.addExercises(w, listOf(own("Supino")))
        val finishedDay = LocalDate.of(2026, 12, 18)
        val openDay = LocalDate.of(2026, 12, 24)
        insertSession(w, finishedDay.toEpochDay(), endedAt = 100L)
        insertSession(w, openDay.toEpochDay(), endedAt = null)

        val summary = repo.observeSummaries().first().single()
        assertEquals(finishedDay, summary.lastDoneDay)
    }

    @Test
    fun summaries_marksOnlyOneSuggested() = runBlocking {
        val empty = repo.create("Vazio")
        val a = repo.create("A")
        val b = repo.create("B")
        val c = repo.create("C")
        val e = own("Supino")
        repo.addExercises(a, listOf(e))
        repo.addExercises(b, listOf(e))
        repo.addExercises(c, listOf(e))
        insertSession(a, LocalDate.of(2026, 12, 20).toEpochDay(), endedAt = 10L)
        insertSession(b, LocalDate.of(2026, 12, 15).toEpochDay(), endedAt = 10L)
        insertSession(c, LocalDate.of(2026, 12, 15).toEpochDay(), endedAt = 10L)

        val summaries = repo.observeSummaries().first()
        assertEquals(empty, summaries[0].id)
        assertEquals(listOf(b), summaries.filter { it.suggested }.map { it.id })
    }

    private fun manualOrder(): List<Long> {
        val cursor = db.openHelper.readableDatabase.query("SELECT id FROM workouts ORDER BY sortOrder, id")
        return cursor.use { c -> generateSequence { if (c.moveToNext()) c.getLong(0) else null }.toList() }
    }

    @Test
    fun swapWorkouts_exchangesOnlyTheTwoAndKeepsTheRestOfTheOrder() = runBlocking<Unit> {
        val a = repo.create("A")
        val b = repo.create("B")
        val c = repo.create("C")
        val d = repo.create("D")
        assertEquals(listOf(a, b, c, d), manualOrder())

        // A e C estão lado a lado para quem vê a lista sem o sugerido (B): trocam, e B não sai do lugar.
        repo.swapWorkouts(c, a)

        assertEquals(listOf(c, b, a, d), manualOrder())
    }

    @Test
    fun swapWorkouts_withUnknownOrSameId_changesNothing() = runBlocking<Unit> {
        val a = repo.create("A")
        val b = repo.create("B")

        repo.swapWorkouts(a, a)
        repo.swapWorkouts(a, 999L)

        assertEquals(listOf(a, b), manualOrder())
    }

    private fun insertSession(workoutId: Long, epochDay: Long, endedAt: Long?) {
        val ended = endedAt?.toString() ?: "NULL"
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO workout_sessions (workoutId, name, epochDay, startedAt, endedAt, lastActivityAt) " +
                "VALUES ($workoutId, 'Treino', $epochDay, 1, $ended, 1)",
        )
    }
}

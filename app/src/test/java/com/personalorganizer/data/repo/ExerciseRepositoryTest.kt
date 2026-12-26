package com.personalorganizer.data.repo

import android.content.Context
import android.database.Cursor
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.data.catalog.ExerciseCatalog
import com.personalorganizer.data.catalog.ExerciseTemplate
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.media.WorkoutMediaStore
import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.ExerciseMediaKind
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import kotlinx.coroutines.flow.first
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
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class ExerciseRepositoryTest {
    @get:Rule
    val temp = TemporaryFolder()

    private lateinit var media: WorkoutMediaStore
    private val sp = ZoneId.of("America/Sao_Paulo")
    private val clock = Clock.fixed(LocalDateTime.of(2026, 12, 24, 12, 0).atZone(sp).toInstant(), sp)
    private lateinit var db: AppDatabase
    private lateinit var repo: ExerciseRepository

    private val supino = ExerciseTemplate(
        "supino_reto", "Supino reto", MuscleGroup.CHEST, ExerciseType.LOAD_REPS, Equipment.BARBELL,
    )
    private val rosca = ExerciseTemplate(
        "rosca_alternada", "Rosca alternada", MuscleGroup.BICEPS, ExerciseType.LOAD_REPS, Equipment.DUMBBELL,
    )
    private val prancha = ExerciseTemplate("prancha", "Prancha", MuscleGroup.ABS, ExerciseType.TIME)

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        media = WorkoutMediaStore(temp.newFolder("files"), temp.newFolder("cache"))
        repo = ExerciseRepository(db, clock, media = media)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun observeVisible_firstRead_insertsWholeCatalog() = runBlocking {
        val visible = repo.observeVisible().first()

        assertEquals(ExerciseCatalog.all.map { it.key }.toSet(), visible.map { it.catalogKey }.toSet())
        assertEquals(ExerciseCatalog.all.size, visible.size)
        assertTrue(visible.all { it.isReady && !it.archived })
        val dumbbell = visible.first { it.catalogKey == "rosca_alternada" }
        assertEquals("Rosca alternada", dumbbell.name)
        assertEquals(MuscleGroup.BICEPS, dumbbell.muscle)
        assertEquals(ExerciseType.LOAD_REPS, dumbbell.type)
        assertEquals(Equipment.DUMBBELL, dumbbell.equipment)
        assertEquals(2_000, dumbbell.loadStepGrams)
        assertEquals(90, dumbbell.defaultRestSeconds)
        assertEquals(2_500, visible.first { it.catalogKey == "supino_reto" }.loadStepGrams)
    }

    @Test
    fun observeHiddenReady_firstRead_alsoInsertsTheCatalog() = runBlocking {
        assertTrue(repo.observeHiddenReady().first().isEmpty())

        assertEquals(ExerciseCatalog.all.size, count("exercises"))
    }

    /** "Apagar dados e recomeçar" limpa as tabelas com o app aberto: a próxima leitura repõe a lista. */
    @Test
    fun observeVisible_afterTablesCleared_insertsCatalogAgain() = runBlocking {
        repo.observeVisible().first()
        db.clearAllTables()

        assertEquals(ExerciseCatalog.all.size, repo.observeVisible().first().size)
    }

    @Test
    fun observeVisible_ordersByMuscleThenNameIgnoringAccentsAndCase() = runBlocking {
        val own = ExerciseRepository(db, clock, catalog = emptyList())
        own.create(draft(name = "Abc", muscle = MuscleGroup.BACK))
        own.create(draft(name = "Zebra", muscle = MuscleGroup.CHEST))
        own.create(draft(name = "banco", muscle = MuscleGroup.CHEST))
        own.create(draft(name = "Água", muscle = MuscleGroup.CHEST))

        assertEquals(listOf("Água", "banco", "Zebra", "Abc"), own.observeVisible().first().map { it.name })
    }

    @Test
    fun ensureCatalog_twice_doesNotDuplicate() = runBlocking {
        repo.ensureCatalog()
        repo.ensureCatalog()

        assertEquals(ExerciseCatalog.all.size, count("exercises"))
    }

    @Test
    fun ensureCatalog_biggerCatalog_addsOnlyNewAndKeepsUserChanges() = runBlocking {
        val old = ExerciseRepository(db, clock, listOf(supino, rosca))
        val before = old.observeVisible().first()
        val renamed = before.first { it.catalogKey == supino.key }
        val hidden = before.first { it.catalogKey == rosca.key }
        old.update(renamed.id, draft(name = "Meu supino", equipment = Equipment.BARBELL))
        old.setHidden(hidden.id, true)

        val updated = ExerciseRepository(db, clock, listOf(supino, rosca, prancha))
        val visible = updated.observeVisible().first()

        assertEquals(listOf("Meu supino", "Prancha"), visible.map { it.name })
        assertEquals(renamed.id, visible.first().id)
        assertEquals(listOf(hidden.id), updated.observeHiddenReady().first().map { it.id })
        assertEquals(3, count("exercises"))
    }

    @Test
    fun create_trimsNameAndHasNoCatalogKey() = runBlocking {
        val id = repo.create(
            draft(name = "  Remada na corda  ", muscle = MuscleGroup.BACK, note = "   ", restSeconds = 60),
        )

        val created = repo.get(id)!!
        assertEquals("Remada na corda", created.name)
        assertNull(created.catalogKey)
        assertFalse(created.isReady)
        assertFalse(created.archived)
        assertNull(created.note)
        assertEquals(60, created.defaultRestSeconds)
        assertNull(created.mediaKind)
        assertNull(created.mediaValue)
    }

    @Test
    fun create_blankName_throws() = runBlocking<Unit> {
        assertFailsWith<IllegalArgumentException> { repo.create(draft(name = "   ")) }
        assertEquals(0, count("exercises"))
    }

    @Test
    fun update_keepsMediaAndCatalogKey() = runBlocking {
        repo.ensureCatalog()
        val id = idOf("supino_reto")
        sql("UPDATE exercises SET mediaKind = 'LINK', mediaValue = 'https://exemplo.test/v' WHERE id = $id")

        repo.update(id, draft(name = " Supino pausado ", note = " 2s no peito ", equipment = Equipment.BARBELL))

        val updated = repo.get(id)!!
        assertEquals("Supino pausado", updated.name)
        assertEquals("2s no peito", updated.note)
        assertEquals("supino_reto", updated.catalogKey)
        assertEquals(ExerciseMediaKind.LINK, updated.mediaKind)
        assertEquals("https://exemplo.test/v", updated.mediaValue)
    }

    @Test
    fun update_typeChange_withHistory_throwsAndChangesNothing() = runBlocking {
        val id = repo.create(draft(name = "Remada", equipment = Equipment.MACHINE))
        val workout = insertWorkout()
        insertItem(workout, id, position = 0)
        insertHistory(workout, id)
        val exerciseBefore = repo.get(id)
        val itemsBefore = rows("workout_items")

        assertFailsWith<ExerciseTypeLocked> {
            repo.update(id, draft(name = "Outro nome", type = ExerciseType.TIME))
        }

        assertEquals(exerciseBefore, repo.get(id))
        assertEquals(itemsBefore, rows("workout_items"))
    }

    @Test
    fun update_sameType_withHistory_keepsBuiltItemsAndHistory() = runBlocking {
        val id = repo.create(draft(name = "Remada", equipment = Equipment.MACHINE))
        val workout = insertWorkout()
        insertItem(workout, id, position = 0)
        insertHistory(workout, id)
        val itemsBefore = rows("workout_items")
        val historyBefore = history()

        repo.update(id, draft(name = "Remada alta", muscle = MuscleGroup.SHOULDERS, equipment = Equipment.MACHINE))

        assertEquals("Remada alta", repo.get(id)!!.name)
        assertEquals(itemsBefore, rows("workout_items"))
        assertEquals(historyBefore, history())
    }

    @Test
    fun update_typeChange_withoutHistory_resetsBuiltItemsToDefaults() = runBlocking {
        val id = repo.create(draft(name = "Ponte", equipment = Equipment.OTHER))
        val other = repo.create(draft(name = "Outro", equipment = Equipment.OTHER))
        val workout = insertWorkout()
        insertItem(workout, id, position = 0, superset = true)
        insertItem(workout, other, position = 1)

        repo.update(id, draft(name = "Ponte", type = ExerciseType.TIME, restSeconds = 45))

        assertEquals(
            listOf(
                // exerciseId, position, sets, warmupSets, repsMin, repsMax, seconds, rest, superset
                listOf(id, 0L, 3L, 0L, null, null, 30L, 45L, 1L),
                listOf(other, 1L, 5L, 2L, 4L, 6L, null, 120L, 0L),
            ),
            items(),
        )
    }

    @Test
    fun update_nonLoadType_clearsEquipment() = runBlocking {
        val id = repo.create(draft(name = "Mergulho", equipment = Equipment.MACHINE))

        repo.update(id, draft(name = "Mergulho", type = ExerciseType.BODYWEIGHT, equipment = Equipment.MACHINE))

        assertNull(repo.get(id)!!.equipment)
    }

    @Test
    fun setHidden_ready_movesBetweenLists() = runBlocking {
        val own = ExerciseRepository(db, clock, listOf(supino, rosca))
        own.ensureCatalog()
        val id = idOf(supino.key)

        own.setHidden(id, true)

        assertEquals(listOf(rosca.key), own.observeVisible().first().map { it.catalogKey })
        val hidden = own.observeHiddenReady().first().single()
        assertEquals(id, hidden.id)
        assertTrue(hidden.archived)

        own.setHidden(id, false)

        assertEquals(listOf(supino.key, rosca.key), own.observeVisible().first().map { it.catalogKey })
        assertTrue(own.observeHiddenReady().first().isEmpty())
    }

    @Test
    fun setHidden_own_throws() = runBlocking<Unit> {
        val id = repo.create(draft(name = "Meu"))

        assertFailsWith<IllegalArgumentException> { repo.setHidden(id, true) }

        assertFalse(repo.get(id)!!.archived)
    }

    @Test
    fun delete_ownWithoutHistory_removesRow() = runBlocking {
        val id = repo.create(draft(name = "Meu"))
        insertItem(insertWorkout(), id, position = 0)
        assertFalse(repo.hasHistory(id))

        repo.delete(id)

        assertNull(repo.get(id))
        assertEquals(0, count("workout_items"))
    }

    @Test
    fun delete_ownWithHistory_archivesAndKeepsHistoryRows() = runBlocking {
        val id = repo.create(draft(name = "Meu"))
        val workout = insertWorkout()
        insertItem(workout, id, position = 0)
        insertHistory(workout, id)
        assertTrue(repo.hasHistory(id))
        val historyBefore = history()

        repo.delete(id)

        assertTrue(repo.get(id)!!.archived)
        assertTrue(repo.observeVisible().first().none { it.id == id })
        assertTrue(repo.observeHiddenReady().first().isEmpty())
        assertEquals(historyBefore, history())
        assertEquals(0, count("workout_items"))
    }

    @Test
    fun delete_ready_throws() = runBlocking<Unit> {
        repo.ensureCatalog()
        val id = idOf("supino_reto")
        insertItem(insertWorkout(), id, position = 0)

        assertFailsWith<IllegalArgumentException> { repo.delete(id) }

        assertFalse(repo.get(id)!!.archived)
        assertEquals(1, count("workout_items"))
    }

    @Test
    fun delete_halfOfSuperset_breaksPairAndReindexes() = runBlocking {
        val a = repo.create(draft(name = "A"))
        val b = repo.create(draft(name = "B"))
        val c = repo.create(draft(name = "C"))
        val workout = insertWorkout()
        insertItem(workout, a, position = 0, superset = true)
        insertItem(workout, b, position = 1)
        insertItem(workout, c, position = 2)

        repo.delete(a)

        assertEquals(listOf(listOf<Any?>(b, 0L, 0L), listOf<Any?>(c, 1L, 0L)), pairing())
    }

    /** Apagar o segundo do par: o primeiro não pode virar par do que vem depois. */
    @Test
    fun delete_secondHalfOfSuperset_doesNotPairWithTheFollowing() = runBlocking {
        val a = repo.create(draft(name = "A"))
        val b = repo.create(draft(name = "B"))
        val c = repo.create(draft(name = "C"))
        val workout = insertWorkout()
        insertItem(workout, a, position = 0, superset = true)
        insertItem(workout, b, position = 1)
        insertItem(workout, c, position = 2)

        repo.delete(b)

        assertEquals(listOf(listOf<Any?>(a, 0L, 0L), listOf<Any?>(c, 1L, 0L)), pairing())
    }

    @Test
    fun setMedia_writesAndClearsWithoutTouchingFiles() = runBlocking {
        val id = repo.create(draft(name = "Meu"))
        val file = mediaFile("a.mp4")

        repo.setMedia(id, ExerciseMediaKind.VIDEO, "a.mp4")

        assertEquals(ExerciseMediaKind.VIDEO, repo.get(id)!!.mediaKind)
        assertEquals("a.mp4", repo.get(id)!!.mediaValue)

        repo.setMedia(id, null, null)

        assertNull(repo.get(id)!!.mediaKind)
        assertNull(repo.get(id)!!.mediaValue)
        // Quem apaga o arquivo é quem trocou a mídia, depois de a transação dele terminar.
        assertTrue(file.exists())
    }

    /** Lançar faz o commit do arquivo desfazer: gravar em nada deixaria o arquivo órfão e apagaria o anterior. */
    @Test
    fun setMedia_withoutAnExerciseToHoldIt_throws() = runBlocking<Unit> {
        val deleted = repo.create(draft(name = "Meu"))
        insertHistory(insertWorkout(), deleted)
        repo.delete(deleted)

        assertFailsWith<IllegalArgumentException> { repo.setMedia(999, ExerciseMediaKind.VIDEO, "a.mp4") }
        assertFailsWith<IllegalArgumentException> { repo.setMedia(deleted, ExerciseMediaKind.VIDEO, "a.mp4") }

        assertNull(repo.get(deleted)!!.mediaValue)
    }

    @Test
    fun setMedia_kindAndValueGoTogether() = runBlocking<Unit> {
        val id = repo.create(draft(name = "Meu"))

        assertFailsWith<IllegalArgumentException> { repo.setMedia(id, ExerciseMediaKind.VIDEO, null) }
        assertFailsWith<IllegalArgumentException> { repo.setMedia(id, null, "a.mp4") }
        assertFailsWith<IllegalArgumentException> { repo.setMedia(id, ExerciseMediaKind.PHOTO, "../a.jpg") }
    }

    @Test
    fun delete_ownWithHistory_removesMediaKeepsHistory() = runBlocking {
        val id = repo.create(draft(name = "Meu"))
        insertHistory(insertWorkout(), id)
        val file = mediaFile("a.mp4")
        repo.setMedia(id, ExerciseMediaKind.VIDEO, "a.mp4")
        val historyBefore = history()

        repo.delete(id)

        assertFalse(file.exists())
        assertTrue(repo.get(id)!!.archived)
        assertNull(repo.get(id)!!.mediaKind)
        assertNull(repo.get(id)!!.mediaValue)
        assertEquals(historyBefore, history())
    }

    @Test
    fun delete_ownWithoutHistory_removesMediaFile() = runBlocking {
        val id = repo.create(draft(name = "Meu"))
        val file = mediaFile("a.jpg")
        val other = mediaFile("b.jpg")
        repo.setMedia(id, ExerciseMediaKind.PHOTO, "a.jpg")

        repo.delete(id)

        assertFalse(file.exists())
        assertTrue(other.exists())
    }

    @Test
    fun setHidden_keepsMedia() = runBlocking {
        repo.ensureCatalog()
        val id = idOf("supino_reto")
        val file = mediaFile("a.mp4")
        repo.setMedia(id, ExerciseMediaKind.VIDEO, "a.mp4")

        repo.setHidden(id, true)

        assertTrue(file.exists())
        assertEquals("a.mp4", repo.get(id)!!.mediaValue)
    }

    @Test
    fun delete_withLink_deletesNoFile() = runBlocking {
        val id = repo.create(draft(name = "Meu"))
        insertHistory(insertWorkout(), id)
        val file = mediaFile("a.mp4")
        repo.setMedia(id, ExerciseMediaKind.LINK, "https://exemplo.test/a.mp4")

        repo.delete(id)

        assertTrue(file.exists())
        assertNull(repo.get(id)!!.mediaValue)
    }

    @Test
    fun setNote_updatesAndClearsBlankNote() = runBlocking {
        val id = repo.create(draft(name = "Supino"))

        repo.setNote(id, "  Pegada média  ")
        assertEquals("Pegada média", repo.get(id)!!.note)

        repo.setNote(id, "   ")
        assertNull(repo.get(id)!!.note)
    }

    private fun mediaFile(name: String): File = media.exerciseFile(name).apply {
        parentFile!!.mkdirs()
        writeText("x")
    }

    private fun draft(
        name: String,
        muscle: MuscleGroup = MuscleGroup.CHEST,
        type: ExerciseType = ExerciseType.LOAD_REPS,
        equipment: Equipment? = null,
        note: String? = null,
        restSeconds: Int = 90,
    ) = ExerciseDraft(name, muscle, type, equipment, loadStepGrams = 2_500, note = note, defaultRestSeconds = restSeconds)

    private fun sql(statement: String) = db.openHelper.writableDatabase.execSQL(statement)

    private fun query(sql: String): List<List<Any?>> = db.query(sql, null).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(
                    List<Any?>(cursor.columnCount) {
                        when {
                            cursor.isNull(it) -> null
                            cursor.getType(it) == Cursor.FIELD_TYPE_INTEGER -> cursor.getLong(it)
                            else -> cursor.getString(it)
                        }
                    },
                )
            }
        }
    }

    private fun rows(table: String) = query("SELECT * FROM $table ORDER BY id")

    private fun count(table: String): Int = rows(table).size

    private fun history() = listOf(rows("workout_sessions"), rows("workout_session_exercises"), rows("workout_sets"))

    private fun items() = query(
        "SELECT exerciseId, position, sets, warmupSets, targetRepsMin, targetRepsMax, targetSeconds, restSeconds, " +
            "supersetWithNext FROM workout_items ORDER BY position",
    )

    private fun pairing() = query("SELECT exerciseId, position, supersetWithNext FROM workout_items ORDER BY position")

    private fun idOf(catalogKey: String): Long =
        query("SELECT id FROM exercises WHERE catalogKey = '$catalogKey'").single().single() as Long

    private fun lastId(table: String): Long = query("SELECT MAX(id) FROM $table").single().single() as Long

    private fun insertWorkout(): Long {
        sql("INSERT INTO workouts (name, sortOrder, createdAt) VALUES ('Treino A', 0, 0)")
        return lastId("workouts")
    }

    private fun insertItem(workoutId: Long, exerciseId: Long, position: Int, superset: Boolean = false) {
        sql(
            "INSERT INTO workout_items (workoutId, exerciseId, position, sets, warmupSets, targetRepsMin, " +
                "targetRepsMax, targetSeconds, restSeconds, supersetWithNext) " +
                "VALUES ($workoutId, $exerciseId, $position, 5, 2, 4, 6, NULL, 120, ${if (superset) 1 else 0})",
        )
    }

    private fun insertHistory(workoutId: Long, exerciseId: Long) {
        sql(
            "INSERT INTO workout_sessions (workoutId, name, epochDay, startedAt, endedAt, lastActivityAt) " +
                "VALUES ($workoutId, 'Treino A', 20811, 1, 2, 2)",
        )
        sql(
            "INSERT INTO workout_session_exercises (sessionId, exerciseId, position, name, muscle, type, " +
                "targetRepsMin, targetRepsMax, targetSeconds, restSeconds, supersetWithNext) " +
                "VALUES (${lastId("workout_sessions")}, $exerciseId, 0, 'Meu', 'CHEST', 'LOAD_REPS', 8, 12, NULL, 90, 0)",
        )
        sql(
            "INSERT INTO workout_sets (sessionExerciseId, position, warmup, loadGrams, reps, seconds, " +
                "distanceMeters, stopwatchStartedAt, confirmedAt) " +
                "VALUES (${lastId("workout_session_exercises")}, 0, 0, 20000, 10, NULL, NULL, NULL, 2)",
        )
    }
}

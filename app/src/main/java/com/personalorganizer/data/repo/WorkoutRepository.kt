package com.personalorganizer.data.repo

import com.personalorganizer.domain.workout.ExerciseType
import androidx.room.withTransaction
import com.personalorganizer.data.catalog.WorkoutTemplate
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.WorkoutEntity
import com.personalorganizer.data.db.WorkoutItemEntity
import com.personalorganizer.domain.workout.Workout
import com.personalorganizer.domain.workout.WorkoutItem
import com.personalorganizer.domain.workout.WorkoutSummary
import com.personalorganizer.domain.workout.WorkoutTarget
import com.personalorganizer.domain.workout.defaultTarget
import com.personalorganizer.domain.workout.joinWithNextItems
import com.personalorganizer.domain.workout.moveBlockItems
import com.personalorganizer.domain.workout.removeItemsKeepingBlocks
import com.personalorganizer.domain.workout.splitPairItems
import com.personalorganizer.domain.workout.suggestedWorkoutId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.Clock
import java.time.LocalDate

class WorkoutRepository(
    private val db: AppDatabase,
    private val clock: Clock,
    private val exercises: ExerciseRepository,
) {
    private val dao = db.workouts()

    fun observeSummaries(): Flow<List<WorkoutSummary>> =
        combine(
            dao.observeAllWorkouts(),
            dao.observeAllItems(),
            dao.observeLastDoneDays(),
        ) { workouts, items, lastDone ->
            val counts = items.groupingBy { it.workoutId }.eachCount()
            val lastByWorkout = lastDone.associate { it.workoutId to LocalDate.ofEpochDay(it.lastEpochDay) }
            val raw = workouts.map { workout ->
                WorkoutSummary(
                    id = workout.id,
                    name = workout.name,
                    exerciseCount = counts[workout.id] ?: 0,
                    lastDoneDay = lastByWorkout[workout.id],
                    suggested = false,
                )
            }
            val suggested = suggestedWorkoutId(raw)
            raw.map { it.copy(suggested = it.id == suggested) }
        }

    fun observeWorkout(id: Long): Flow<Workout?> =
        combine(
            dao.observeWorkout(id),
            dao.observeItems(id),
            dao.observeAllExercises(),
        ) { workout, items, allExercises ->
            if (workout == null) return@combine null
            val byId = allExercises.associateBy { it.id }
            Workout(
                id = workout.id,
                name = workout.name,
                items = items.mapNotNull { item ->
                    val exercise = byId[item.exerciseId] ?: return@mapNotNull null
                    WorkoutItem(
                        id = item.id,
                        exercise = exercise.toExercise(),
                        target = WorkoutTarget(
                            sets = item.sets,
                            warmupSets = item.warmupSets,
                            repsMin = item.targetRepsMin,
                            repsMax = item.targetRepsMax,
                            seconds = item.targetSeconds,
                            restSeconds = item.restSeconds,
                        ),
                        supersetWithNext = item.supersetWithNext,
                    )
                },
            )
        }

    suspend fun create(name: String): Long {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Nome obrigatório" }
        return db.withTransaction {
            val nextOrder = dao.getAllWorkouts().size
            dao.insertWorkout(WorkoutEntity(name = trimmed, sortOrder = nextOrder, createdAt = clock.millis()))
        }
    }

    suspend fun createFromTemplate(template: WorkoutTemplate): List<Long> {
        exercises.ensureCatalog()
        return db.withTransaction {
            val byKey = dao.getReadyExercises().associateBy { it.catalogKey }
            var nextOrder = dao.getAllWorkouts().size
            val now = clock.millis()
            template.days.map { day ->
                val workoutId = dao.insertWorkout(WorkoutEntity(name = day.name, sortOrder = nextOrder++, createdAt = now))
                val items = day.items.mapIndexedNotNull { index, item ->
                    val exercise = byKey[item.exerciseKey] ?: return@mapIndexedNotNull null
                    // O tipo do exercício pode ter mudado desde o modelo; alvo que não serve cai no padrão.
                    val usesReps = exercise.type == ExerciseType.LOAD_REPS || exercise.type == ExerciseType.BODYWEIGHT
                    val fits = if (usesReps) item.repsMin != null && item.repsMax != null else item.seconds != null
                    val fallback = defaultTarget(exercise.type, exercise.defaultRestSeconds)
                    WorkoutItemEntity(
                        workoutId = workoutId,
                        exerciseId = exercise.id,
                        position = index,
                        sets = item.sets,
                        warmupSets = 0,
                        targetRepsMin = if (fits) item.repsMin else fallback.repsMin,
                        targetRepsMax = if (fits) item.repsMax else fallback.repsMax,
                        targetSeconds = if (fits) item.seconds else fallback.seconds,
                        restSeconds = exercise.defaultRestSeconds,
                        supersetWithNext = false,
                    )
                }
                if (items.isNotEmpty()) dao.insertItems(items)
                workoutId
            }
        }
    }

    suspend fun rename(id: Long, name: String) {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Nome obrigatório" }
        db.withTransaction {
            val current = dao.getWorkout(id) ?: return@withTransaction
            dao.updateWorkout(current.copy(name = trimmed))
        }
    }

    suspend fun duplicate(id: Long, copySuffix: String): Long? = db.withTransaction {
        val all = dao.getAllWorkouts()
        val index = all.indexOfFirst { it.id == id }
        if (index < 0) return@withTransaction null
        val original = all[index]
        val items = dao.getItems(id)
        val copyId = dao.insertWorkout(
            WorkoutEntity(
                name = original.name + copySuffix,
                sortOrder = index + 1,
                createdAt = clock.millis(),
            ),
        )
        if (items.isNotEmpty()) {
            dao.insertItems(items.mapIndexed { pos, item -> item.copy(id = 0, workoutId = copyId, position = pos) })
        }
        val updates = all.mapIndexedNotNull { pos, workout ->
            val expected = if (pos <= index) pos else pos + 1
            if (workout.sortOrder != expected) workout.copy(sortOrder = expected) else null
        }
        if (updates.isNotEmpty()) dao.updateWorkouts(updates)
        copyId
    }

    suspend fun delete(id: Long) {
        db.withTransaction {
            val current = dao.getWorkout(id) ?: return@withTransaction
            dao.deleteWorkout(current)
            val remaining = dao.getAllWorkouts()
            val updates = remaining.mapIndexedNotNull { pos, workout ->
                if (workout.sortOrder != pos) workout.copy(sortOrder = pos) else null
            }
            if (updates.isNotEmpty()) dao.updateWorkouts(updates)
        }
    }

    suspend fun moveWorkout(id: Long, delta: Int) {
        if (delta == 0) return
        db.withTransaction {
            val all = dao.getAllWorkouts()
            val index = all.indexOfFirst { it.id == id }
            val target = index + delta
            if (index < 0 || target !in all.indices) return@withTransaction
            val reordered = all.toMutableList().apply { add(target, removeAt(index)) }
            dao.updateWorkouts(reordered.mapIndexed { pos, workout -> workout.copy(sortOrder = pos) })
        }
    }

    /** Troca de lugar com [otherId], o treino que a pessoa vê ao lado: o resto da ordem manual fica onde está. */
    suspend fun swapWorkouts(id: Long, otherId: Long) {
        if (id == otherId) return
        db.withTransaction {
            val all = dao.getAllWorkouts()
            val from = all.indexOfFirst { it.id == id }
            val to = all.indexOfFirst { it.id == otherId }
            if (from < 0 || to < 0) return@withTransaction
            val reordered = all.toMutableList().apply {
                val moved = this[from]
                this[from] = this[to]
                this[to] = moved
            }
            dao.updateWorkouts(reordered.mapIndexed { pos, workout -> workout.copy(sortOrder = pos) })
        }
    }

    suspend fun addExercises(workoutId: Long, exerciseIds: List<Long>) {
        if (exerciseIds.isEmpty()) return
        db.withTransaction {
            if (dao.getWorkout(workoutId) == null) return@withTransaction
            val byId = dao.getExercisesByIds(exerciseIds.distinct())
                .filter { it.archivedAt == null }
                .associateBy { it.id }
            var position = dao.getItems(workoutId).size
            val items = exerciseIds.mapNotNull { exerciseId ->
                val exercise = byId[exerciseId] ?: return@mapNotNull null
                val target = defaultTarget(exercise.type, exercise.defaultRestSeconds)
                WorkoutItemEntity(
                    workoutId = workoutId,
                    exerciseId = exercise.id,
                    position = position++,
                    sets = target.sets,
                    warmupSets = target.warmupSets,
                    targetRepsMin = target.repsMin,
                    targetRepsMax = target.repsMax,
                    targetSeconds = target.seconds,
                    restSeconds = target.restSeconds,
                    supersetWithNext = false,
                )
            }
            if (items.isNotEmpty()) dao.insertItems(items)
        }
    }

    suspend fun updateTarget(itemId: Long, target: WorkoutTarget) {
        db.withTransaction {
            val current = dao.getItem(itemId) ?: return@withTransaction
            dao.updateItems(
                listOf(
                    current.copy(
                        sets = target.sets,
                        warmupSets = target.warmupSets,
                        targetRepsMin = target.repsMin,
                        targetRepsMax = target.repsMax,
                        targetSeconds = target.seconds,
                        restSeconds = target.restSeconds,
                    ),
                ),
            )
        }
    }

    suspend fun removeItem(itemId: Long) {
        db.withTransaction {
            val item = dao.getItem(itemId) ?: return@withTransaction
            val items = dao.getItems(item.workoutId)
            dao.deleteItem(item)
            val kept = removeItemsKeepingBlocks(items) { it.id == itemId }
            if (kept.isNotEmpty()) dao.updateItems(kept)
        }
    }

    suspend fun moveBlock(itemId: Long, delta: Int) {
        if (delta == 0) return
        db.withTransaction {
            val item = dao.getItem(itemId) ?: return@withTransaction
            val updated = moveBlockItems(dao.getItems(item.workoutId), itemId, delta) ?: return@withTransaction
            dao.updateItems(updated)
        }
    }

    suspend fun joinWithNext(itemId: Long): Boolean = db.withTransaction {
        val item = dao.getItem(itemId) ?: return@withTransaction false
        val updated = joinWithNextItems(dao.getItems(item.workoutId), itemId) ?: return@withTransaction false
        dao.updateItems(updated)
        true
    }

    suspend fun split(itemId: Long) {
        db.withTransaction {
            val item = dao.getItem(itemId) ?: return@withTransaction
            dao.updateItems(splitPairItems(dao.getItems(item.workoutId), itemId))
        }
    }
}

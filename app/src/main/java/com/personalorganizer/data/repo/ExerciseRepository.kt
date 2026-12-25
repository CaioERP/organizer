package com.personalorganizer.data.repo

import androidx.room.withTransaction
import com.personalorganizer.core.text.normalizeKey
import com.personalorganizer.data.backup.BackupArchive
import com.personalorganizer.data.catalog.ExerciseCatalog
import com.personalorganizer.data.catalog.ExerciseTemplate
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.ExerciseEntity
import com.personalorganizer.data.media.WorkoutMediaStore
import com.personalorganizer.domain.workout.DEFAULT_REST_SECONDS
import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.ExerciseMediaKind
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.domain.workout.defaultLoadStepGrams
import com.personalorganizer.domain.workout.defaultTarget
import com.personalorganizer.domain.workout.removeItemsKeepingBlocks
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
import java.time.Clock

data class Exercise(
    val id: Long,
    val catalogKey: String?,
    val name: String,
    val muscle: MuscleGroup,
    val type: ExerciseType,
    val equipment: Equipment?,
    val loadStepGrams: Int,
    val note: String?,
    val defaultRestSeconds: Int,
    val mediaKind: ExerciseMediaKind?,
    val mediaValue: String?,
    val archived: Boolean,
) {
    val isReady: Boolean get() = catalogKey != null
}

/** Os campos que a pessoa edita. */
data class ExerciseDraft(
    val name: String,
    val muscle: MuscleGroup,
    val type: ExerciseType,
    val equipment: Equipment?,
    val loadStepGrams: Int,
    val note: String?,
    val defaultRestSeconds: Int = DEFAULT_REST_SECONDS,
)

/** O tipo não muda depois que o exercício tem histórico. */
class ExerciseTypeLocked : IllegalArgumentException()

class ExerciseRepository(
    private val db: AppDatabase,
    private val clock: Clock,
    private val catalog: List<ExerciseTemplate> = ExerciseCatalog.all,
    private val media: WorkoutMediaStore? = null,
) {
    private val dao = db.exercises()

    /**
     * Insere os exercícios prontos que faltam, sem tocar nos que já existem. Consulta o banco toda vez, porque
     * "apagar dados e recomeçar" limpa as tabelas com o app aberto.
     */
    suspend fun ensureCatalog() {
        db.withTransaction {
            val existing = dao.catalogKeys().toSet()
            val now = clock.millis()
            dao.insertMissing(catalog.filterNot { it.key in existing }.map { it.toEntity(now) })
        }
    }

    fun observeVisible(): Flow<List<Exercise>> = dao.observeVisible().asExercises()

    /** Só os prontos escondidos; um exercício próprio excluído não volta. */
    fun observeHiddenReady(): Flow<List<Exercise>> = dao.observeHiddenReady().asExercises()

    suspend fun get(id: Long): Exercise? = dao.get(id)?.toExercise()

    suspend fun hasHistory(id: Long): Boolean = dao.hasHistory(id)

    suspend fun create(draft: ExerciseDraft): Long {
        val blank = ExerciseEntity(
            catalogKey = null,
            name = "",
            muscle = draft.muscle,
            type = draft.type,
            equipment = null,
            loadStepGrams = draft.loadStepGrams,
            note = null,
            defaultRestSeconds = draft.defaultRestSeconds,
            mediaKind = null,
            mediaValue = null,
            archivedAt = null,
            createdAt = clock.millis(),
        )
        return dao.insert(blank.edited(draft))
    }

    suspend fun update(id: Long, draft: ExerciseDraft) {
        db.withTransaction {
            val current = dao.get(id) ?: return@withTransaction
            val updated = current.edited(draft)
            if (updated.type != current.type) {
                if (dao.hasHistory(id)) throw ExerciseTypeLocked()
                resetBuiltItems(updated)
            }
            dao.update(updated)
        }
    }

    suspend fun setHidden(id: Long, hidden: Boolean) {
        db.withTransaction {
            val current = dao.get(id) ?: return@withTransaction
            require(current.catalogKey != null) { "Só um exercício pronto pode ser escondido" }
            dao.update(current.copy(archivedAt = if (hidden) clock.millis() else null))
        }
    }

    suspend fun setNote(id: Long, note: String?) {
        db.withTransaction {
            val current = dao.get(id) ?: return@withTransaction
            val cleaned = note?.trim()?.takeIf { it.isNotEmpty() }
            if (current.note != cleaned) dao.update(current.copy(note = cleaned))
        }
    }

    /**
     * Grava ou, com os dois nulos, tira a mídia: um link em [value], ou o nome de um arquivo da pasta de mídia
     * dos exercícios. Só mexe no banco: o arquivo anterior sai pelo `replacing` de
     * [WorkoutMediaStore.commitExercise] ou por [WorkoutMediaStore.deleteExercise], depois de gravado.
     * Lança se não houver exercício para ficar com ela, o que faz o commit do arquivo se desfazer.
     */
    suspend fun setMedia(id: Long, kind: ExerciseMediaKind?, value: String?) {
        require((kind == null) == (value == null)) { "Tipo e conteúdo da mídia andam juntos" }
        if (value != null && kind != ExerciseMediaKind.LINK) {
            require(BackupArchive.isValidPhotoName(value)) { "Nome de arquivo inválido: $value" }
        }
        db.withTransaction {
            val current = requireNotNull(dao.get(id)) { "Exercício não encontrado" }
            val deleted = current.catalogKey == null && current.archivedAt != null
            require(kind == null || !deleted) { "O exercício foi apagado" }
            dao.update(current.copy(mediaKind = kind, mediaValue = value))
        }
    }

    /**
     * Sai dos treinos montados e leva a mídia junto. Com histórico, a linha fica arquivada para o histórico
     * continuar válido. O arquivo só sai depois de gravado.
     */
    suspend fun delete(id: Long) = withContext(NonCancellable) {
        val file = db.withTransaction {
            val current = dao.get(id) ?: return@withTransaction null
            require(current.catalogKey == null) { "Um exercício pronto não pode ser apagado, só escondido" }
            removeFromWorkouts(id)
            if (dao.hasHistory(id)) {
                dao.update(current.copy(archivedAt = clock.millis(), mediaKind = null, mediaValue = null))
            } else {
                dao.delete(current)
            }
            current.mediaValue.takeIf {
                current.mediaKind == ExerciseMediaKind.PHOTO || current.mediaKind == ExerciseMediaKind.VIDEO
            }
        }
        if (file != null) media?.deleteExercise(file)
    }

    private suspend fun resetBuiltItems(exercise: ExerciseEntity) {
        val target = defaultTarget(exercise.type, exercise.defaultRestSeconds)
        dao.updateItems(
            dao.itemsOfExercise(exercise.id).map {
                it.copy(
                    sets = target.sets,
                    warmupSets = target.warmupSets,
                    targetRepsMin = target.repsMin,
                    targetRepsMax = target.repsMax,
                    targetSeconds = target.seconds,
                    restSeconds = target.restSeconds,
                )
            },
        )
    }

    /** Tira o exercício dos treinos montados, desfaz o bi-set de que ele fazia parte e renumera as posições. */
    private suspend fun removeFromWorkouts(exerciseId: Long) {
        dao.itemsOfWorkoutsUsing(exerciseId).groupBy { it.workoutId }.values.forEach { items ->
            val removed = items.filter { it.exerciseId == exerciseId }
            val kept = removeItemsKeepingBlocks(items) { it.exerciseId == exerciseId }
            dao.deleteItems(removed)
            if (kept.isNotEmpty()) dao.updateItems(kept)
        }
    }

    private fun Flow<List<ExerciseEntity>>.asExercises(): Flow<List<Exercise>> =
        onStart { ensureCatalog() }.map { rows ->
            rows.map { it.toExercise() }
                .sortedWith(compareBy<Exercise> { it.muscle.ordinal }.thenBy { normalizeKey(it.name) })
        }
}

private fun ExerciseEntity.edited(draft: ExerciseDraft): ExerciseEntity {
    val name = draft.name.trim()
    require(name.isNotEmpty()) { "Nome obrigatório" }
    return copy(
        name = name,
        muscle = draft.muscle,
        type = draft.type,
        equipment = draft.equipment.takeIf { draft.type == ExerciseType.LOAD_REPS },
        loadStepGrams = draft.loadStepGrams,
        note = draft.note?.trim()?.takeIf { it.isNotEmpty() },
        defaultRestSeconds = draft.defaultRestSeconds,
    )
}

private fun ExerciseTemplate.toEntity(now: Long) = ExerciseEntity(
    catalogKey = key,
    name = name,
    muscle = muscle,
    type = type,
    equipment = equipment,
    loadStepGrams = defaultLoadStepGrams(equipment),
    note = null,
    defaultRestSeconds = DEFAULT_REST_SECONDS,
    mediaKind = null,
    mediaValue = null,
    archivedAt = null,
    createdAt = now,
)

internal fun ExerciseEntity.toExercise() = Exercise(
    id = id,
    catalogKey = catalogKey,
    name = name,
    muscle = muscle,
    type = type,
    equipment = equipment,
    loadStepGrams = loadStepGrams,
    note = note,
    defaultRestSeconds = defaultRestSeconds,
    mediaKind = mediaKind,
    mediaValue = mediaValue,
    archived = archivedAt != null,
)

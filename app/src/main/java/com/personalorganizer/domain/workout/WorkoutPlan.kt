package com.personalorganizer.domain.workout

import com.personalorganizer.data.db.WorkoutItemEntity
import com.personalorganizer.data.repo.Exercise
import java.time.LocalDate

/** Alvo de um exercício num treino montado. */
data class WorkoutTarget(
    val sets: Int,
    val warmupSets: Int,
    val repsMin: Int?,
    val repsMax: Int?,
    val seconds: Int?,
    val restSeconds: Int,
)

fun defaultTarget(type: ExerciseType, restSeconds: Int = DEFAULT_REST_SECONDS): WorkoutTarget = when (type) {
    ExerciseType.LOAD_REPS, ExerciseType.BODYWEIGHT ->
        WorkoutTarget(sets = 3, warmupSets = 0, repsMin = 8, repsMax = 12, seconds = null, restSeconds = restSeconds)
    ExerciseType.TIME ->
        WorkoutTarget(sets = 3, warmupSets = 0, repsMin = null, repsMax = null, seconds = 30, restSeconds = restSeconds)
    ExerciseType.CARDIO ->
        WorkoutTarget(sets = 1, warmupSets = 0, repsMin = null, repsMax = null, seconds = 20 * 60, restSeconds = restSeconds)
}

data class WorkoutItem(
    val id: Long,
    val exercise: Exercise,
    val target: WorkoutTarget,
    val supersetWithNext: Boolean,
)

data class Workout(
    val id: Long,
    val name: String,
    val items: List<WorkoutItem>,
)

data class WorkoutSummary(
    val id: Long,
    val name: String,
    val exerciseCount: Int,
    val lastDoneDay: LocalDate?,
    val suggested: Boolean,
)

/** Agrupa em blocos: um item sozinho ou um par de bi-set. Uma marca solta no último item é ignorada. */
fun <T> groupBlocks(items: List<T>, isPairedWithNext: (T) -> Boolean): List<List<T>> {
    val blocks = mutableListOf<List<T>>()
    var index = 0
    while (index < items.size) {
        val current = items[index]
        val next = items.getOrNull(index + 1)
        if (next != null && isPairedWithNext(current)) {
            blocks += listOf(current, next)
            index += 2
        } else {
            blocks += listOf(current)
            index += 1
        }
    }
    return blocks
}

/** Blocos na ordem: um item sozinho ou um par de bi-set. */
fun blocksOf(items: List<WorkoutItem>): List<List<WorkoutItem>> =
    groupBlocks(items) { it.supersetWithNext }

/** Mais antigo primeiro; nunca feitos antes de todos; empate pela ordem da lista; sem exercícios nunca é sugerido. */
fun suggestedWorkoutId(workouts: List<WorkoutSummary>): Long? =
    workouts.filter { it.exerciseCount > 0 }
        .minWithOrNull(compareBy { it.lastDoneDay ?: LocalDate.MIN })
        ?.id

/** Remove os itens que batem em [shouldRemove], desfaz qualquer par quebrado e renumera as posições. */
fun removeItemsKeepingBlocks(
    items: List<WorkoutItemEntity>,
    shouldRemove: (WorkoutItemEntity) -> Boolean,
): List<WorkoutItemEntity> {
    val kept = mutableListOf<WorkoutItemEntity>()
    groupBlocks(items) { it.supersetWithNext }.forEach { block ->
        val survivors = block.filterNot(shouldRemove)
        when (survivors.size) {
            2 -> {
                kept += survivors[0].copy(supersetWithNext = true)
                kept += survivors[1].copy(supersetWithNext = false)
            }
            1 -> kept += survivors[0].copy(supersetWithNext = false)
        }
    }
    return kept.mapIndexed { index, item -> item.copy(position = index) }
}

/** Move o bloco inteiro (em blocos, não em itens). Devolve null se o item não existe ou o destino está fora da lista. */
fun moveBlockItems(items: List<WorkoutItemEntity>, itemId: Long, delta: Int): List<WorkoutItemEntity>? {
    if (delta == 0) return null
    val blocks = groupBlocks(items) { it.supersetWithNext }.toMutableList()
    val index = blocks.indexOfFirst { block -> block.any { it.id == itemId } }
    val target = index + delta
    if (index < 0 || target !in blocks.indices) return null
    blocks.add(target, blocks.removeAt(index))
    return flattenBlocks(blocks)
}

/** Junta o bloco de [itemId] com o próximo. Devolve null se for o último ou se um dos dois já estiver num par. */
fun joinWithNextItems(items: List<WorkoutItemEntity>, itemId: Long): List<WorkoutItemEntity>? {
    val blocks = groupBlocks(items) { it.supersetWithNext }.toMutableList()
    val index = blocks.indexOfFirst { block -> block.any { it.id == itemId } }
    if (index < 0 || index >= blocks.lastIndex) return null
    if (blocks[index].size > 1 || blocks[index + 1].size > 1) return null
    val first = blocks[index].single().copy(supersetWithNext = true)
    val second = blocks[index + 1].single().copy(supersetWithNext = false)
    blocks[index] = listOf(first, second)
    blocks.removeAt(index + 1)
    return flattenBlocks(blocks)
}

/** Separa o par que contém [itemId] (vale para qualquer metade) e renumera as posições. */
fun splitPairItems(items: List<WorkoutItemEntity>, itemId: Long): List<WorkoutItemEntity> {
    val blocks = groupBlocks(items) { it.supersetWithNext }.flatMap { block ->
        if (block.any { it.id == itemId }) {
            block.map { listOf(it.copy(supersetWithNext = false)) }
        } else {
            listOf(block)
        }
    }
    return flattenBlocks(blocks)
}

private fun flattenBlocks(blocks: List<List<WorkoutItemEntity>>): List<WorkoutItemEntity> {
    val flat = mutableListOf<WorkoutItemEntity>()
    blocks.forEach { block ->
        if (block.size == 2) {
            flat += block[0].copy(supersetWithNext = true)
            flat += block[1].copy(supersetWithNext = false)
        } else if (block.size == 1) {
            flat += block[0].copy(supersetWithNext = false)
        }
    }
    return flat.mapIndexed { index, item -> item.copy(position = index) }
}

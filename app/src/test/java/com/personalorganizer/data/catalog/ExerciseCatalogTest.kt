package com.personalorganizer.data.catalog

import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ExerciseCatalogTest {
    private val all = ExerciseCatalog.all

    @Test
    fun catalog_hasUniqueKeysAndNames() {
        assertEquals(all.size, all.map { it.key }.toSet().size)
        assertEquals(all.size, all.map { it.name }.toSet().size)
    }

    @Test
    fun catalog_coversEveryMuscleGroup() {
        assertEquals(MuscleGroup.entries.toSet(), all.map { it.muscle }.toSet())
    }

    @Test
    fun catalog_hasAboutSeventyExercises() {
        assertTrue(all.size in 65..80, "tamanho: ${all.size}")
    }

    @Test
    fun catalog_onlyLoadExercisesHaveEquipment() {
        all.forEach { assertEquals(it.type == ExerciseType.LOAD_REPS, it.equipment != null, it.key) }
    }
}

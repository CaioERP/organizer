package com.personalorganizer.data.catalog

import com.personalorganizer.domain.workout.ExerciseType
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WorkoutTemplatesTest {
    private val catalogByKey = ExerciseCatalog.all.associateBy { it.key }

    @Test
    fun everyTemplateExercise_existsInCatalog() {
        assertTrue(WorkoutTemplates.all.isNotEmpty())
        WorkoutTemplates.all.forEach { template ->
            assertTrue(template.days.isNotEmpty(), template.key)
            template.days.forEach { day ->
                assertTrue(day.items.isNotEmpty(), day.name)
                day.items.forEach { item ->
                    assertNotNull(catalogByKey[item.exerciseKey], "${template.key}/${day.name}/${item.exerciseKey}")
                }
            }
        }
    }

    @Test
    fun everyTemplateItem_matchesExerciseType() {
        WorkoutTemplates.all.forEach { template ->
            template.days.forEach { day ->
                day.items.forEach { item ->
                    val exercise = catalogByKey.getValue(item.exerciseKey)
                    assertTrue(item.sets > 0, "${item.exerciseKey} sets")
                    when (exercise.type) {
                        ExerciseType.TIME, ExerciseType.CARDIO -> {
                            assertNotNull(item.seconds, "${item.exerciseKey} seconds")
                            assertTrue(item.seconds > 0, "${item.exerciseKey} seconds > 0")
                            assertNull(item.repsMin, "${item.exerciseKey} repsMin")
                            assertNull(item.repsMax, "${item.exerciseKey} repsMax")
                        }
                        ExerciseType.LOAD_REPS, ExerciseType.BODYWEIGHT -> {
                            assertNull(item.seconds, "${item.exerciseKey} seconds")
                            val min = assertNotNull(item.repsMin, "${item.exerciseKey} repsMin")
                            val max = assertNotNull(item.repsMax, "${item.exerciseKey} repsMax")
                            assertTrue(min in 1..max, "${item.exerciseKey} reps $min..$max")
                        }
                    }
                }
            }
        }
    }

    @Test
    fun templates_matchExpectedAbcAndFullBodyCounts() {
        val abc = WorkoutTemplates.all.single { it.key == "abc" }
        assertEquals(3, abc.days.size)
        val full = WorkoutTemplates.all.single { it.key == "corpo_inteiro" }
        assertEquals(1, full.days.size)
        assertEquals(6, full.days.single().items.size)
    }
}

package com.personalorganizer.data.db

import com.personalorganizer.domain.workout.BodyMetric
import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.ExerciseMediaKind
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import org.junit.Test
import kotlin.test.assertEquals

class ConvertersTest {
    private val converters = Converters()

    @Test
    fun everyWorkoutEnum_roundTrips() {
        MuscleGroup.entries.forEach { assertEquals(it, converters.toMuscleGroup(converters.fromMuscleGroup(it))) }
        ExerciseType.entries.forEach { assertEquals(it, converters.toExerciseType(converters.fromExerciseType(it))) }
        Equipment.entries.forEach { assertEquals(it, converters.toEquipment(converters.fromEquipment(it))) }
        ExerciseMediaKind.entries.forEach {
            assertEquals(it, converters.toExerciseMediaKind(converters.fromExerciseMediaKind(it)))
        }
        BodyMetric.entries.forEach { assertEquals(it, converters.toBodyMetric(converters.fromBodyMetric(it))) }
    }
}

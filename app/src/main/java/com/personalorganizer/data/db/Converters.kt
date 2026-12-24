package com.personalorganizer.data.db

import androidx.room.TypeConverter
import com.personalorganizer.domain.debts.DebtDirection
import com.personalorganizer.domain.model.AnswerType
import com.personalorganizer.domain.reminders.Repeat
import com.personalorganizer.domain.watch.WatchKind
import com.personalorganizer.domain.watch.WatchStatus
import com.personalorganizer.domain.workout.BodyMetric
import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.ExerciseMediaKind
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup

class Converters {
    @TypeConverter
    fun fromAnswerType(value: AnswerType): String = value.name

    @TypeConverter
    fun toAnswerType(value: String): AnswerType = AnswerType.valueOf(value)

    @TypeConverter
    fun fromLinkStatus(value: LinkStatus): String = value.name

    @TypeConverter
    fun toLinkStatus(value: String): LinkStatus = LinkStatus.valueOf(value)

    @TypeConverter
    fun fromTaggedType(value: TaggedType): String = value.name

    @TypeConverter
    fun toTaggedType(value: String): TaggedType = TaggedType.valueOf(value)

    @TypeConverter
    fun fromRepeat(value: Repeat): String = value.name

    @TypeConverter
    fun toRepeat(value: String): Repeat = Repeat.valueOf(value)

    @TypeConverter
    fun fromReminderAction(value: ReminderAction): String = value.name

    @TypeConverter
    fun toReminderAction(value: String): ReminderAction = ReminderAction.valueOf(value)

    @TypeConverter
    fun fromWatchKind(value: WatchKind): String = value.name

    @TypeConverter
    fun toWatchKind(value: String): WatchKind = WatchKind.valueOf(value)

    @TypeConverter
    fun fromWatchStatus(value: WatchStatus): String = value.name

    @TypeConverter
    fun toWatchStatus(value: String): WatchStatus = WatchStatus.valueOf(value)

    @TypeConverter
    fun fromDebtDirection(value: DebtDirection): String = value.name

    @TypeConverter
    fun toDebtDirection(value: String): DebtDirection = DebtDirection.valueOf(value)

    @TypeConverter
    fun fromMuscleGroup(value: MuscleGroup): String = value.name

    @TypeConverter
    fun toMuscleGroup(value: String): MuscleGroup = MuscleGroup.valueOf(value)

    @TypeConverter
    fun fromExerciseType(value: ExerciseType): String = value.name

    @TypeConverter
    fun toExerciseType(value: String): ExerciseType = ExerciseType.valueOf(value)

    @TypeConverter
    fun fromEquipment(value: Equipment): String = value.name

    @TypeConverter
    fun toEquipment(value: String): Equipment = Equipment.valueOf(value)

    @TypeConverter
    fun fromExerciseMediaKind(value: ExerciseMediaKind): String = value.name

    @TypeConverter
    fun toExerciseMediaKind(value: String): ExerciseMediaKind = ExerciseMediaKind.valueOf(value)

    @TypeConverter
    fun fromBodyMetric(value: BodyMetric): String = value.name

    @TypeConverter
    fun toBodyMetric(value: String): BodyMetric = BodyMetric.valueOf(value)
}

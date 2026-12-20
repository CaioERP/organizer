package com.personalorganizer.data.db

import androidx.room.TypeConverter
import com.personalorganizer.domain.model.AnswerType
import com.personalorganizer.domain.reminders.Repeat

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
}

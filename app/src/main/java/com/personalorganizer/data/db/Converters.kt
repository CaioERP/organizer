package com.personalorganizer.data.db

import androidx.room.TypeConverter
import com.personalorganizer.domain.debts.DebtDirection
import com.personalorganizer.domain.model.AnswerType
import com.personalorganizer.domain.reminders.Repeat
import com.personalorganizer.domain.watch.WatchKind
import com.personalorganizer.domain.watch.WatchStatus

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
}

package com.personalorganizer.data.db

import androidx.room.TypeConverter
import com.personalorganizer.domain.model.AnswerType

class Converters {
    @TypeConverter
    fun fromAnswerType(value: AnswerType): String = value.name

    @TypeConverter
    fun toAnswerType(value: String): AnswerType = AnswerType.valueOf(value)
}

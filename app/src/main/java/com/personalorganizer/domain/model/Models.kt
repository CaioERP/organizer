package com.personalorganizer.domain.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import java.time.LocalDate

enum class AnswerType { YES_NO, NUMBER, SCALE, TEXT, CHOICE, YES_DETAIL }

enum class GoalDirection { AT_LEAST, AT_MOST }

object LocalDateAsEpochDaySerializer : KSerializer<LocalDate> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("LocalDateAsEpochDay", PrimitiveKind.LONG)

    override fun serialize(encoder: Encoder, value: LocalDate) {
        encoder.encodeLong(value.toEpochDay())
    }

    override fun deserialize(decoder: Decoder): LocalDate {
        return LocalDate.ofEpochDay(decoder.decodeLong())
    }
}

@Serializable
sealed interface Frequency {
    @Serializable
    @SerialName("daily")
    data object Daily : Frequency

    @Serializable
    @SerialName("weekly")
    data class TimesPerWeek(val times: Int) : Frequency

    @Serializable
    @SerialName("days")
    data class SpecificDays(val isoDays: Set<Int>) : Frequency
}

@Serializable
sealed interface CategoryConfig {
    val type: AnswerType

    @Serializable
    @SerialName("yes_no")
    data object YesNo : CategoryConfig {
        override val type: AnswerType get() = AnswerType.YES_NO
    }

    @Serializable
    @SerialName("number")
    data class Number(
        val unit: String,
        val goal: Double?,
        val direction: GoalDirection = GoalDirection.AT_LEAST,
        val quickSteps: List<Double> = emptyList(),
    ) : CategoryConfig {
        override val type: AnswerType get() = AnswerType.NUMBER
    }

    @Serializable
    @SerialName("scale")
    data class Scale(val labels: List<String>) : CategoryConfig {
        override val type: AnswerType get() = AnswerType.SCALE
    }

    @Serializable
    @SerialName("text")
    data class Text(val maxChars: Int = 140) : CategoryConfig {
        override val type: AnswerType get() = AnswerType.TEXT
    }

    @Serializable
    @SerialName("choice")
    data class Choice(val options: List<String>) : CategoryConfig {
        override val type: AnswerType get() = AnswerType.CHOICE
    }

    @Serializable
    @SerialName("yes_detail")
    data class YesDetail(
        val optionsLabel: String?,
        val options: List<String>,
        val numberLabel: String?,
        val numberUnit: String?,
        val numberChoices: List<Int>,
    ) : CategoryConfig {
        override val type: AnswerType get() = AnswerType.YES_DETAIL
    }
}

@Serializable
sealed interface AnswerValue {
    @Serializable
    @SerialName("yes_no")
    data class YesNo(val yes: Boolean, val note: String? = null) : AnswerValue

    @Serializable
    @SerialName("number")
    data class Number(val value: Double) : AnswerValue

    @Serializable
    @SerialName("scale")
    data class Scale(val level: Int) : AnswerValue

    @Serializable
    @SerialName("text")
    data class Text(val text: String) : AnswerValue

    @Serializable
    @SerialName("choice")
    data class Choice(val option: String) : AnswerValue

    @Serializable
    @SerialName("yes_detail")
    data class YesDetail(
        val yes: Boolean,
        val option: String?,
        val number: Int?,
    ) : AnswerValue
}

@Serializable
data class HabitRule(
    val goal: Double?,
    val direction: GoalDirection?,
    val frequency: Frequency,
)

@Serializable
data class DayRange(
    @Serializable(with = LocalDateAsEpochDaySerializer::class)
    val start: LocalDate,
    @Serializable(with = LocalDateAsEpochDaySerializer::class)
    val end: LocalDate?,
)

data class Category(
    val id: Long,
    val catalogKey: String?,
    val name: String,
    val emoji: String,
    val colorIndex: Int,
    val prompt: String,
    val config: CategoryConfig,
    val frequency: Frequency,
    val sortOrder: Int,
    val createdDay: LocalDate,
    val archivedRanges: List<DayRange>,
) {
    val type: AnswerType get() = config.type

    val isArchived: Boolean
        get() = archivedRanges.isNotEmpty() && archivedRanges.last().end == null

    val isHabit: Boolean
        get() = type == AnswerType.YES_NO || type == AnswerType.NUMBER || type == AnswerType.YES_DETAIL

    fun rule(): HabitRule = when (config) {
        is CategoryConfig.Number -> HabitRule(config.goal, config.direction, frequency)
        else -> HabitRule(null, null, frequency)
    }

    fun appliesOn(day: LocalDate, frequencyOverride: Frequency = frequency): Boolean {
        if (day.isBefore(createdDay)) return false
        val inArchived = archivedRanges.any { range ->
            !day.isBefore(range.start) && (range.end == null || !day.isAfter(range.end))
        }
        if (inArchived) return false
        return when (frequencyOverride) {
            Frequency.Daily -> true
            is Frequency.TimesPerWeek -> true
            is Frequency.SpecificDays -> day.dayOfWeek.value in frequencyOverride.isoDays
        }
    }
}

data class Answer(val value: AnswerValue?, val skipped: Boolean)

/**
 * Critério único de "respondida": tem valor ou foi pulada. Vale para o progresso do Hoje, o "Próximo"
 * do check-in, a página do dia e a primeira pergunta sem resposta.
 */
fun Answer?.isAnswered(): Boolean = this != null && (skipped || value != null)

val appJson: Json = Json {
    ignoreUnknownKeys = true
    classDiscriminator = "t"
}

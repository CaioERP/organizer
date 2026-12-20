package com.personalorganizer.domain.habit

import com.personalorganizer.domain.model.Answer
import com.personalorganizer.domain.model.AnswerType
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.Frequency
import com.personalorganizer.domain.model.GoalDirection
import com.personalorganizer.domain.model.HabitRule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FulfillmentTest {
    private val dailyRule = HabitRule(goal = null, direction = null, frequency = Frequency.Daily)

    @Test
    fun yesNo_yes_isFulfilled() {
        assertEquals(
            true,
            isFulfilled(AnswerType.YES_NO, Answer(AnswerValue.YesNo(true), skipped = false), dailyRule),
        )
    }

    @Test
    fun yesNo_no_isNotFulfilled() {
        assertEquals(
            false,
            isFulfilled(AnswerType.YES_NO, Answer(AnswerValue.YesNo(false), skipped = false), dailyRule),
        )
    }

    @Test
    fun skipped_isNotFulfilled() {
        assertEquals(
            false,
            isFulfilled(AnswerType.YES_NO, Answer(null, skipped = true), dailyRule),
        )
    }

    @Test
    fun missingAnswer_isNotFulfilled() {
        assertEquals(false, isFulfilled(AnswerType.YES_NO, null, dailyRule))
        assertEquals(false, isFulfilled(AnswerType.NUMBER, null, dailyRule))
        assertEquals(false, isFulfilled(AnswerType.YES_DETAIL, null, dailyRule))
    }

    @Test
    fun number_atLeast_reachesGoal() {
        val rule = HabitRule(goal = 2000.0, direction = GoalDirection.AT_LEAST, frequency = Frequency.Daily)
        assertEquals(
            true,
            isFulfilled(AnswerType.NUMBER, Answer(AnswerValue.Number(2000.0), skipped = false), rule),
        )
        assertEquals(
            false,
            isFulfilled(AnswerType.NUMBER, Answer(AnswerValue.Number(1999.0), skipped = false), rule),
        )
    }

    @Test
    fun number_atMost_staysUnder() {
        val rule = HabitRule(goal = 3.0, direction = GoalDirection.AT_MOST, frequency = Frequency.Daily)
        assertEquals(
            true,
            isFulfilled(AnswerType.NUMBER, Answer(AnswerValue.Number(3.0), skipped = false), rule),
        )
        assertEquals(
            false,
            isFulfilled(AnswerType.NUMBER, Answer(AnswerValue.Number(3.5), skipped = false), rule),
        )
    }

    @Test
    fun number_withoutGoal_anyValue() {
        val rule = HabitRule(goal = null, direction = GoalDirection.AT_LEAST, frequency = Frequency.Daily)
        assertEquals(
            true,
            isFulfilled(AnswerType.NUMBER, Answer(AnswerValue.Number(0.0), skipped = false), rule),
        )
    }

    @Test
    fun yesDetail_usesYes() {
        assertEquals(
            true,
            isFulfilled(
                AnswerType.YES_DETAIL,
                Answer(AnswerValue.YesDetail(true, "Caminhada", 30), skipped = false),
                dailyRule,
            ),
        )
        assertEquals(
            false,
            isFulfilled(
                AnswerType.YES_DETAIL,
                Answer(AnswerValue.YesDetail(false, null, null), skipped = false),
                dailyRule,
            ),
        )
    }

    @Test
    fun scaleTextChoice_haveNoStreak() {
        assertNull(isFulfilled(AnswerType.SCALE, Answer(AnswerValue.Scale(4), skipped = false), dailyRule))
        assertNull(isFulfilled(AnswerType.TEXT, Answer(AnswerValue.Text("Bom dia"), skipped = false), dailyRule))
        assertNull(isFulfilled(AnswerType.CHOICE, Answer(AnswerValue.Choice("A"), skipped = false), dailyRule))
    }
}

package com.personalorganizer.domain.habit

import com.personalorganizer.domain.model.Answer
import com.personalorganizer.domain.model.AnswerType
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.GoalDirection
import com.personalorganizer.domain.model.HabitRule

fun isFulfilled(type: AnswerType, answer: Answer?, rule: HabitRule): Boolean? {
    return when (type) {
        AnswerType.SCALE, AnswerType.TEXT, AnswerType.CHOICE -> null
        AnswerType.YES_NO -> {
            if (answer == null || answer.skipped) return false
            (answer.value as? AnswerValue.YesNo)?.yes == true
        }
        AnswerType.YES_DETAIL -> {
            if (answer == null || answer.skipped) return false
            (answer.value as? AnswerValue.YesDetail)?.yes == true
        }
        AnswerType.NUMBER -> {
            if (answer == null || answer.skipped) return false
            val value = (answer.value as? AnswerValue.Number)?.value ?: return false
            val goal = rule.goal ?: return true
            when (rule.direction ?: GoalDirection.AT_LEAST) {
                GoalDirection.AT_LEAST -> value >= goal
                GoalDirection.AT_MOST -> value <= goal
            }
        }
    }
}

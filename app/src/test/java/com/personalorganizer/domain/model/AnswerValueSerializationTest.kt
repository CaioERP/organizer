package com.personalorganizer.domain.model

import kotlinx.serialization.encodeToString
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class AnswerValueSerializationTest {
    @Test
    fun oldYesNoJson_withoutNote_stillDecodes() {
        val value = appJson.decodeFromString<AnswerValue>("""{"t":"yes_no","yes":true}""")
        assertEquals(AnswerValue.YesNo(true, null), value)
    }

    @Test
    fun yesNoWithoutNote_isEncodedWithoutNoteKey() {
        val json = appJson.encodeToString<AnswerValue>(AnswerValue.YesNo(true))
        assertFalse(json.contains("\"note\""))
    }

    @Test
    fun yesNoWithNote_roundTrips() {
        val original = AnswerValue.YesNo(false, "arroz e feijão")
        val json = appJson.encodeToString<AnswerValue>(original)
        assertEquals(original, appJson.decodeFromString<AnswerValue>(json))
    }
}

package com.personalorganizer.core

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class BuildVersionTest {
    @Test
    fun versionCodeOf_validStandardVersion() {
        assertEquals(10203, versionCodeOf("1.2.3"))
    }

    @Test
    fun versionCodeOf_twoDigitMinor() {
        assertEquals(11000, versionCodeOf("1.10.0"))
    }

    @Test
    fun versionCodeOf_zeroMajor() {
        assertEquals(900, versionCodeOf("0.9.0"))
    }

    @Test
    fun versionCodeOf_missingPatch_throws() {
        assertFailsWith<IllegalArgumentException> {
            versionCodeOf("1.2")
        }
    }

    @Test
    fun versionCodeOf_invalidFormats_throw() {
        listOf("", "v1.2.3", "1.2.3-beta", "1.2.3.4", "a.b.c", "1.2.3 ").forEach { invalid ->
            assertFailsWith<IllegalArgumentException>("Expected failure for '$invalid'") {
                versionCodeOf(invalid)
            }
        }
    }
}

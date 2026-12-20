package com.personalorganizer.core

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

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

    @Test
    fun isNewer_numeric() {
        assertTrue(isNewer("1.10.0", "1.9.9"))
        assertTrue(isNewer("2.0.0", "1.99.99"))
        assertTrue(isNewer("1.2.4", "1.2.3"))
        assertFalse(isNewer("1.9.9", "1.10.0"))
    }

    @Test
    fun isNewer_equal_false() {
        assertFalse(isNewer("1.0.0", "1.0.0"))
        assertFalse(isNewer("1.10.2", "1.10.2"))
    }

    @Test
    fun isNewer_devAlwaysTrue() {
        assertTrue(isNewer("0.0.1", "0.0.0-dev"))
        assertTrue(isNewer("1.0.0", "0.0.0-dev"))
    }

    @Test
    fun isNewer_invalidCandidate_false() {
        listOf("", "v1.2.0", "1.2", "1.2.3-beta", "abc").forEach { invalid ->
            assertFalse(isNewer(invalid, "1.0.0"), "Expected false for '$invalid'")
            assertFalse(isNewer(invalid, "0.0.0-dev"), "Expected false for '$invalid' vs dev")
        }
    }
}

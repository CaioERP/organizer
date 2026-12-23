package com.personalorganizer.data.backup

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AutoBackupPolicyTest {
    private val hour = 60L * 60 * 1000
    private val day = 24 * hour

    @Test
    fun dueWhenNeverBackedUp() {
        assertTrue(isAutoBackupDue(null, 1_000_000L))
    }

    @Test
    fun notDueBeforeSevenDays() {
        val last = 10_000_000L
        assertFalse(isAutoBackupDue(last, last + 6 * day + 23 * hour))
    }

    @Test
    fun dueAtExactlySevenDays() {
        val last = 10_000_000L
        assertTrue(isAutoBackupDue(last, last + 7 * day))
    }

    @Test
    fun deletesOldestValidNamesAndIgnoresStrangeOnes() {
        val names = listOf(
            "organizer-backup-2026-12-01-0900.zip",
            "organizer-backup-2026-12-02-0900.zip",
            "foto-das-ferias.zip",
            "organizer-backup-2026-12-03-0900.zip",
            "organizer-backup-2026-12-04-0900.zip",
            "organizer-backup-2026-12-05-0900.zip",
            "organizer-backup-2026-12-06-0900.zip",
            "organizer-backup-2026-12-07-0900.zip",
        )
        assertEquals(
            listOf(
                "organizer-backup-2026-12-01-0900.zip",
                "organizer-backup-2026-12-02-0900.zip",
            ),
            backupsToDelete(names),
        )
    }

    @Test
    fun aDuplicateSuffixCountsAsNewerThanTheOriginal() {
        val names = listOf(
            "organizer-backup-2026-12-01-0900.zip",
            "organizer-backup-2026-12-02-0900 (1).zip",
            "organizer-backup-2026-12-02-0900.zip",
            "organizer-backup-2026-12-03-0900.zip",
        )
        // sobram os 2 mais novos: "12-03" e "12-02 (1)"; o original de 12-02 sai
        assertEquals(
            listOf("organizer-backup-2026-12-01-0900.zip", "organizer-backup-2026-12-02-0900.zip"),
            backupsToDelete(names, keep = 2),
        )
    }

    @Test
    fun deletesNothingWhenWithinTheLimit() {
        val names = listOf("organizer-backup-2026-12-01-0900.zip", "outro.txt")
        assertEquals(emptyList(), backupsToDelete(names))
    }

    @Test
    fun keepParameterIsHonoured() {
        val names = (1..5).map { "organizer-backup-2026-12-0$it-0900.zip" }
        assertEquals(names.take(3), backupsToDelete(names, keep = 2))
    }

    @Test
    fun fileNameUsesMinutePrecision() {
        val at = ZonedDateTime.of(2026, 12, 23, 21, 30, 59, 0, ZoneId.of("America/Sao_Paulo"))
        assertEquals("organizer-backup-2026-12-23-2130.zip", backupFileName(at))
    }
}

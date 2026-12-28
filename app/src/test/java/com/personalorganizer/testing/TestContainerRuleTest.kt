package com.personalorganizer.testing

import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Duration
import java.time.LocalDate
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TestContainerRuleTest {
    @get:Rule val app = TestContainerRule()

    @Test
    fun containerUsesTheClockAndTheRecordingReminders() = runBlocking {
        assertEquals(LocalDate.of(2026, 12, 19), app.container.logicalDay.today())
        app.clock.now = app.clock.now.plus(Duration.ofDays(1))
        assertEquals(LocalDate.of(2026, 12, 20), app.container.logicalDay.today())
        app.container.reminders.cancelBrainReminder(7)
        app.container.reminders.rescheduleAll()
        assertEquals(listOf(7L), app.reminders.cancelled)
        assertEquals(1, app.reminders.reschedules)
    }
}

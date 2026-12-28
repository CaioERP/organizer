package com.personalorganizer.core.reminders

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.data.db.ReminderAction
import com.personalorganizer.domain.reminders.Repeat
import com.personalorganizer.testing.TestContainerRule
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReminderChangesTest {
    @get:Rule val app = TestContainerRule()

    private val context: Application = ApplicationProvider.getApplicationContext()
    private val anchor = LocalDate.of(2026, 12, 19)
    private val due = anchor.toEpochDay()
    private val changes get() = app.container.reminderChanges
    private val repo get() = app.container.brainReminders

    @Before
    fun grantNotifications() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    private suspend fun create(title: String = "Water"): Long =
        repo.saveReminder(null, title, null, Repeat.DAILY, anchor, LocalTime.of(9, 0))

    private suspend fun post(id: Long) {
        val before = shown()
        NotificationHelper.showBrainTimedReminder(context, repo.getReminder(id)!!)
        assertEquals(before + 1, shown())
    }

    private fun shown(): Int =
        shadowOf(context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .allNotifications.size

    private suspend fun nextDue(id: Long): Long? = repo.getReminder(id)!!.nextDueEpochDay

    private fun failUpdates() {
        app.db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail BEFORE UPDATE ON reminders BEGIN SELECT RAISE(ABORT,'x'); END",
        )
    }

    @Test
    fun done_clearsTheNotificationAndReschedules() = runBlocking {
        val id = create()
        post(id)
        changes.done(id, due)
        assertEquals(0, shown())
        assertEquals(listOf(id), app.reminders.cancelled)
        assertEquals(1, app.reminders.reschedules)
        assertEquals(LocalDate.of(2026, 12, 20).toEpochDay(), nextDue(id))
    }

    @Test
    fun skip_clearsTheNotification() = runBlocking {
        val id = create()
        post(id)
        changes.skip(id, due)
        assertEquals(0, shown())
        assertEquals(listOf(id), app.reminders.cancelled)
        assertEquals(ReminderAction.SKIPPED, repo.observeLogsOn(anchor).first().single().first.action)
        assertEquals(1, app.reminders.reschedules)
    }

    @Test
    fun delete_clearsTheNotification() = runBlocking {
        val id = create()
        post(id)
        changes.delete(id)
        assertEquals(0, shown())
        assertNull(repo.getReminder(id))
        assertEquals(listOf(id), app.reminders.cancelled)
        assertEquals(1, app.reminders.reschedules)
    }

    @Test
    fun save_withANewTime_clearsTheNotification() = runBlocking {
        val id = create()
        post(id)
        changes.save(id, "Water", null, Repeat.DAILY, anchor, LocalTime.of(18, 0))
        assertEquals(0, shown())
    }

    @Test
    fun save_withANewDueDay_clearsTheNotification() = runBlocking {
        val id = create()
        post(id)
        changes.save(id, "Water", null, Repeat.DAILY, anchor.plusDays(3), LocalTime.of(9, 0))
        assertEquals(0, shown())
    }

    @Test
    fun save_withOnlyTheNoteChanged_keepsTheNotification() = runBlocking {
        val id = create()
        post(id)
        changes.save(id, "Water", "x", Repeat.DAILY, anchor, LocalTime.of(9, 0))
        assertEquals(1, shown())
        assertEquals(1, app.reminders.reschedules)
        assertEquals(emptyList(), app.reminders.cancelled)
    }

    @Test
    fun save_withOnlyTheNoteChanged_keepsAnOverdueOccurrence() = runBlocking {
        val id = create()
        post(id)
        app.clock.now = app.clock.now.plus(Duration.ofDays(2))
        changes.save(id, "Water", "x", Repeat.DAILY, anchor, LocalTime.of(9, 0))
        assertEquals("x", repo.getReminder(id)!!.note)
        assertEquals(due, nextDue(id))
        assertEquals(1, shown())
    }

    @Test
    fun save_withOnlyTheNoteChanged_keepsAnOverdueOneTimeReminderPending() = runBlocking {
        val id = repo.saveReminder(null, "Water", null, Repeat.ONCE, anchor, null)
        app.clock.now = app.clock.now.plus(Duration.ofDays(1))
        changes.save(id, "Water", "x", Repeat.ONCE, anchor, null)
        assertEquals(due, nextDue(id))
    }

    @Test
    fun save_withOnlyTheNoteChanged_doesNotBringBackAResolvedOccurrence() = runBlocking {
        val id = create()
        changes.done(id, due)
        changes.save(id, "Water", "x", Repeat.DAILY, anchor, LocalTime.of(9, 0))
        assertEquals(anchor.plusDays(1).toEpochDay(), nextDue(id))
    }

    @Test
    fun failedWrite_stillReschedulesAndKeepsTheNotification() = runBlocking {
        val id = create()
        post(id)
        failUpdates()
        assertFails { changes.done(id, due) }
        assertEquals(1, app.reminders.reschedules)
        assertEquals(1, shown())
    }

    @Test
    fun failedWriteAndReschedule_reportsTheWriteFailure() = runBlocking {
        val id = create()
        failUpdates()
        app.reminders.rescheduleFailure = IOException()
        val failure = assertFails { changes.done(id, due) }
        assertEquals(false, failure is RescheduleFailed)
        assertEquals(1, app.reminders.reschedules)
    }

    @Test
    fun failedReschedule_reportsTheSavedId() = runBlocking {
        app.reminders.rescheduleFailure = IOException()
        val failure = assertFailsWith<RescheduleFailed> {
            changes.save(null, "Water", null, Repeat.DAILY, anchor, null)
        }
        assertEquals(repo.getAllReminders().single().id, failure.id)
    }

    @Test
    fun cancelledCaller_stillFinishesTheChange() = runBlocking {
        val id = create()
        lateinit var caller: Job
        // Cancels the caller after the change started and before it is written.
        val cancelling = object : ReminderScheduling by app.reminders {
            override fun cancelBrainReminder(id: Long) {
                caller.cancel()
            }
        }
        val changes = ReminderChanges(repo, cancelling, clearNotification = {})
        caller = launch(start = CoroutineStart.LAZY) { changes.done(id, due) }
        caller.join()
        assertEquals(true, caller.isCancelled)
        assertEquals(1, app.reminders.reschedules)
        assertEquals(due + 1, nextDue(id))
    }

    @Test
    fun forgetAll_clearsEveryNotification() = runBlocking {
        val first = create()
        val second = create("Walk")
        post(first)
        post(second)
        changes.forgetAll()
        assertEquals(0, shown())
        assertEquals(setOf(first, second), app.reminders.cancelled.toSet())
        assertEquals(0, app.reminders.reschedules)
        assertEquals(due, nextDue(first))
    }
}

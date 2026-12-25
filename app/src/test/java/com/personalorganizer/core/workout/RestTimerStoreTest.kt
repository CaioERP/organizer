package com.personalorganizer.core.workout

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.App
import com.personalorganizer.data.backup.PendingRestore
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNull

@Suppress("DEPRECATION")
@RunWith(RobolectricTestRunner::class)
class RestTimerStoreTest {
    private val app: App = ApplicationProvider.getApplicationContext()
    private val notifications = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    @Test
    fun restoredBackup_startsIdleAndCancelsNotification() {
        app.container.restTimer.start(TimerKind.REST, sessionId = 1, setId = 2, seconds = 90)
        notifications.notify(RestNotification.ENDED_ID, Notification.Builder(app).build())
        File(app.filesDir, "restore_applied").writeText(System.currentTimeMillis().toString())

        app.onCreate()

        assertEquals(TimerState.Idle, app.container.restTimer.state.value)
        assertNull(RestTimerStore(app.noBackupFilesDir).read())
        assertNull(shadowOf(notifications).getNotification(RestNotification.ENDED_ID))
        // A marca só sai depois de o treino restaurado ser encerrado, fora da thread principal.
        val deadline = System.currentTimeMillis() + 10_000
        while (PendingRestore.appliedAt(app.filesDir) != null && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertNull(PendingRestore.appliedAt(app.filesDir))
    }
}

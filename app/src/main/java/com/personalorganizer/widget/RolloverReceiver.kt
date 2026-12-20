package com.personalorganizer.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.personalorganizer.App
import com.personalorganizer.core.reminders.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class RolloverReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult: PendingResult? = goAsync()
        val app = context.applicationContext as App
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                WidgetUpdater.updateAll(app)
                (app.container.reminders as? ReminderScheduler)?.scheduleRollover()
            } finally {
                pendingResult?.finish()
            }
        }
    }
}

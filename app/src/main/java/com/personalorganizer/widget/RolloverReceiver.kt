package com.personalorganizer.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.personalorganizer.App
import com.personalorganizer.core.reminders.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class RolloverReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult: PendingResult? = goAsync()
        val app = context.applicationContext as App
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                // Reagenda primeiro: uma falha ao atualizar os widgets (ex.: leitura do DataStore) não pode
                // quebrar a cadeia diária de viradas das 4h.
                (app.container.reminders as? ReminderScheduler)?.scheduleRollover()
                try {
                    WidgetUpdater.updateAll(app)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    Log.e("RolloverReceiver", "Falha ao atualizar os widgets na virada do dia", e)
                }
                try {
                    app.container.backups.runAutoBackupIfDue()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    Log.e("RolloverReceiver", "Falha no backup automático na virada do dia", e)
                }
            } finally {
                pendingResult?.finish()
            }
        }
    }
}

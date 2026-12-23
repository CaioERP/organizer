package com.personalorganizer

import android.app.Application
import android.util.Log
import com.personalorganizer.data.backup.PendingRestore
import com.personalorganizer.core.reminders.NotificationHelper
import com.personalorganizer.widget.WidgetUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class App : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        // Antes de o Room e o DataStore abrirem os arquivos: aplica uma restauração de backup pendente.
        PendingRestore.applyIfPresent(filesDir, getDatabasePath("organizer.db"))
        container = AppContainer(this)
        NotificationHelper.ensureChannels(this)
        appScope.launch {
            container.reminders.rescheduleAll()
            // Depois do reagendamento: uma falha do backup não pode atrapalhar os alarmes.
            try {
                container.backups.runAutoBackupIfDue()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.e("App", "Falha no backup automático", e)
            }
        }
        appScope.launch {
            com.personalorganizer.widget.widgetRefreshTriggers(container).collect {
                WidgetUpdater.updateAll(this@App)
            }
        }
    }
}

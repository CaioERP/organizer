package com.personalorganizer

import android.app.Application
import com.personalorganizer.core.reminders.NotificationHelper
import com.personalorganizer.widget.WidgetUpdater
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
        container = AppContainer(this)
        NotificationHelper.ensureChannels(this)
        appScope.launch {
            container.reminders.rescheduleAll()
        }
        appScope.launch {
            com.personalorganizer.widget.widgetRefreshTriggers(container).collect {
                WidgetUpdater.updateAll(this@App)
            }
        }
    }
}

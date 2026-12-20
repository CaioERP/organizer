package com.personalorganizer.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import com.personalorganizer.AppContainer
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import java.util.concurrent.atomic.AtomicBoolean

object WidgetUpdater {
    private val suppressNextTrigger = AtomicBoolean(false)

    internal fun markActionWrite() {
        suppressNextTrigger.set(true)
    }

    internal fun consumeSuppressedTrigger(): Boolean =
        suppressNextTrigger.getAndSet(false)

    internal fun clearSuppressedTrigger() {
        suppressNextTrigger.set(false)
    }

    suspend fun updateAll(context: Context) {
        CheckInWidget().updateAll(context)
        CounterWidget().updateAll(context)
        YesNoWidget().updateAll(context)
        QuickCaptureWidget().updateAll(context)
    }
}

@OptIn(FlowPreview::class)
fun widgetRefreshTriggers(container: AppContainer): Flow<Unit> {
    return merge(
        container.db.entries().observeAll().drop(1).map { },
        container.db.days().observeAll().drop(1).map { },
        container.db.categories().observeAll().drop(1).map { },
        container.settings.settings
            .map { it.onboardingDone to it.theme }
            .distinctUntilChanged()
            .drop(1)
            .map { },
    )
        .debounce(500)
        .filter { !WidgetUpdater.consumeSuppressedTrigger() }
}

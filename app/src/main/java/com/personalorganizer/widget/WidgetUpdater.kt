package com.personalorganizer.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import com.personalorganizer.AppContainer
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge

object WidgetUpdater {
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
        container.db.entries().observeAll().map { },
        container.db.days().observeAll().map { },
        container.db.categories().observeAll().map { },
    )
        .debounce(500)
        .drop(1)
}

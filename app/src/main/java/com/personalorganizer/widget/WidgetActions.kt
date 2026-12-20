package com.personalorganizer.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import com.personalorganizer.App
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object WidgetActionParams {
    val CATEGORY_ID = ActionParameters.Key<Long>("category_id")
    val DELTA = ActionParameters.Key<Double>("delta")
}

class AddToCounterAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val categoryId = parameters[WidgetActionParams.CATEGORY_ID] ?: return
        val delta = parameters[WidgetActionParams.DELTA] ?: return
        val container = (context.applicationContext as App).container
        withContext(Dispatchers.IO) {
            container.checkIns.addToNumber(categoryId, delta)
            WidgetUpdater.updateAll(context)
        }
    }
}

class ToggleYesNoAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val categoryId = parameters[WidgetActionParams.CATEGORY_ID] ?: return
        val container = (context.applicationContext as App).container
        withContext(Dispatchers.IO) {
            container.checkIns.toggleYesNo(categoryId)
            WidgetUpdater.updateAll(context)
        }
    }
}

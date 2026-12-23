package com.personalorganizer.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.Switch
import androidx.glance.appwidget.SwitchDefaults
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.personalorganizer.App
import com.personalorganizer.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

class YesNoWidget : GlanceAppWidget() {
    override val stateDefinition = PreferencesGlanceStateDefinition

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(
            DpSize(120.dp, 64.dp),
            DpSize(180.dp, 84.dp),
        ),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = (context.applicationContext as App).container
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val prefs = getAppWidgetState(context, PreferencesGlanceStateDefinition, id)
        val categoryId = prefs[WidgetPrefs.CATEGORY_ID]

        val (model, themeMode) = withContext(Dispatchers.IO) {
            val today = container.logicalDay.today()
            val settings = container.settings.settings.first()
            val category = categoryId?.let { container.categories.get(it) }
            val answer = if (category != null) {
                container.checkIns.observeDay(today).first().answers[category.id]
            } else {
                null
            }
            WidgetModels.yesNo(settings.onboardingDone, category, answer) to settings.theme
        }

        provideContent {
            WidgetTheme(mode = themeMode) {
                YesNoWidgetContent(model = model, appWidgetId = appWidgetId)
            }
        }
    }
}

@Composable
fun YesNoWidgetContent(
    model: YesNoWidgetModel,
    appWidgetId: Int,
    context: Context = LocalContext.current,
) {
    when (model) {
        YesNoWidgetModel.NeedsOnboarding -> NeedsOnboardingWidgetContent(context)
        YesNoWidgetModel.Archived -> ArchivedWidgetContent(appWidgetId = appWidgetId, context = context)
        is YesNoWidgetModel.Ready -> {
            val colors = WidgetColors.current
            Column(
                modifier = widgetContainerModifier(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${model.emoji} ${model.name}".trim(),
                    style = TextStyle(color = colors.soft, fontSize = 12.sp),
                    maxLines = 1,
                )
                Spacer(modifier = GlanceModifier.height(6.dp))
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (model.checked) {
                            context.getString(R.string.checkin_yes)
                        } else {
                            context.getString(R.string.checkin_no)
                        },
                        style = TextStyle(
                            color = colors.ink,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        modifier = GlanceModifier.defaultWeight(),
                        maxLines = 1,
                    )
                    Switch(
                        checked = model.checked,
                        onCheckedChange = actionRunCallback<ToggleYesNoAction>(
                            actionParametersOf(WidgetActionParams.CATEGORY_ID to model.categoryId),
                        ),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colors.onAction,
                            checkedTrackColor = colors.positive,
                            uncheckedThumbColor = colors.onAction,
                            uncheckedTrackColor = colors.soft,
                        ),
                    )
                }
            }
        }
    }
}

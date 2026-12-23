package com.personalorganizer.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.personalorganizer.App
import com.personalorganizer.R
import com.personalorganizer.domain.model.GoalDirection
import com.personalorganizer.ui.nav.AppDeepLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import com.personalorganizer.ui.theme.Space

class CounterWidget : GlanceAppWidget() {
    override val stateDefinition = PreferencesGlanceStateDefinition

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(
            DpSize(120.dp, 120.dp),
            DpSize(180.dp, 180.dp),
        ),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = (context.applicationContext as App).container
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val prefs = getAppWidgetState(context, PreferencesGlanceStateDefinition, id)
        val categoryId = prefs[WidgetPrefs.CATEGORY_ID]

        val (model, todayEpochDay, themeMode) = withContext(Dispatchers.IO) {
            val today = container.logicalDay.today()
            val settings = container.settings.settings.first()
            val category = categoryId?.let { container.categories.get(it) }
            val answer = if (category != null) {
                container.checkIns.observeDay(today).first().answers[category.id]
            } else {
                null
            }
            Triple(
                WidgetModels.counter(settings.onboardingDone, category, answer),
                today.toEpochDay(),
                settings.theme,
            )
        }

        provideContent {
            WidgetTheme(mode = themeMode) {
                CounterWidgetContent(
                    model = model,
                    appWidgetId = appWidgetId,
                    todayEpochDay = todayEpochDay,
                )
            }
        }
    }
}

@Composable
fun CounterWidgetContent(
    model: CounterWidgetModel,
    appWidgetId: Int,
    todayEpochDay: Long,
    context: Context = LocalContext.current,
) {
    when (model) {
        CounterWidgetModel.NeedsOnboarding -> NeedsOnboardingWidgetContent(context)
        CounterWidgetModel.Archived -> ArchivedWidgetContent(appWidgetId = appWidgetId, context = context)
        is CounterWidgetModel.Ready -> {
            val colors = WidgetColors.current
            val checkInIntent = AppDeepLink.toIntent(context, AppDeepLink.CheckIn(todayEpochDay))
            val goalText = model.goal?.let { goal ->
                val resId = when (goal.direction) {
                    GoalDirection.AT_LEAST -> R.string.widget_counter_goal_at_least
                    GoalDirection.AT_MOST -> R.string.widget_counter_goal_at_most
                }
                context.getString(resId, goal.valueWithUnit)
            }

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

                Column(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .defaultWeight()
                        .clickable(actionStartActivity(checkInIntent)),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = model.totalText,
                        style = TextStyle(
                            color = colors.action,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        maxLines = 1,
                    )
                    if (goalText != null) {
                        Text(
                            text = goalText,
                            style = TextStyle(color = colors.soft, fontSize = 12.sp),
                            maxLines = 1,
                        )
                    } else if (model.unit.isNotEmpty()) {
                        Text(
                            text = model.unit,
                            style = TextStyle(color = colors.soft, fontSize = 12.sp),
                            maxLines = 1,
                        )
                    }
                    if (model.progress != null) {
                        Spacer(modifier = GlanceModifier.height(4.dp))
                        LinearProgressIndicator(
                            progress = model.progress,
                            modifier = GlanceModifier.fillMaxWidth().height(6.dp),
                            color = colors.action,
                            backgroundColor = colors.wash,
                        )
                    }
                }

                Spacer(modifier = GlanceModifier.height(6.dp))

                Row(modifier = GlanceModifier.fillMaxWidth()) {
                    model.steps.forEachIndexed { index, (label, delta) ->
                        if (index > 0) {
                            Spacer(modifier = GlanceModifier.width(5.dp))
                        }
                        Box(
                            modifier = GlanceModifier
                                .defaultWeight()
                                .background(colors.wash)
                                .cornerRadius(WidgetInnerRadius)
                                .padding(vertical = Space.s)
                                .clickable(
                                    actionRunCallback<AddToCounterAction>(
                                        actionParametersOf(
                                            WidgetActionParams.CATEGORY_ID to model.categoryId,
                                            WidgetActionParams.DELTA to delta,
                                        ),
                                    ),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                style = TextStyle(
                                    color = colors.action,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

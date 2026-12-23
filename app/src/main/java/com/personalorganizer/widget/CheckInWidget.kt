package com.personalorganizer.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.personalorganizer.App
import com.personalorganizer.R
import com.personalorganizer.ui.nav.AppDeepLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import com.personalorganizer.ui.theme.Space

class CheckInWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(
            DpSize(250.dp, 64.dp),
            DpSize(320.dp, 84.dp),
        ),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = (context.applicationContext as App).container
        val (model, todayEpochDay, themeMode) = withContext(Dispatchers.IO) {
            val today = container.logicalDay.today()
            val settings = container.settings.settings.first()
            val dayState = container.checkIns.observeDay(today).first()
            val streak = container.streaks.summary().checkIn
            Triple(
                WidgetModels.checkIn(settings.onboardingDone, dayState, streak),
                today.toEpochDay(),
                settings.theme,
            )
        }

        provideContent {
            WidgetTheme(mode = themeMode) {
                CheckInWidgetContent(model = model, todayEpochDay = todayEpochDay)
            }
        }
    }
}

@Composable
fun CheckInWidgetContent(
    model: CheckInWidgetModel,
    todayEpochDay: Long,
    context: Context = LocalContext.current,
) {
    when (model) {
        CheckInWidgetModel.NeedsOnboarding -> NeedsOnboardingWidgetContent(context)
        is CheckInWidgetModel.Ready -> {
            val statusText = when {
                model.done -> context.getString(R.string.widget_checkin_done)
                model.paused -> context.getString(R.string.widget_checkin_paused)
                else -> context.getString(R.string.widget_checkin_pending)
            }
            val buttonLabel = if (model.done) {
                context.getString(R.string.widget_checkin_edit)
            } else {
                context.getString(R.string.widget_checkin_fill)
            }
            val colors = WidgetColors.current
            val checkInIntent = AppDeepLink.toIntent(context, AppDeepLink.CheckIn(todayEpochDay))

            Row(
                modifier = widgetContainerModifier(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = GlanceModifier.defaultWeight()) {
                    Text(
                        text = context.getString(R.string.widget_checkin_title),
                        style = TextStyle(color = colors.soft, fontSize = 12.sp),
                        maxLines = 1,
                    )
                    Text(
                        text = statusText,
                        style = TextStyle(
                            color = colors.ink,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        maxLines = 1,
                    )
                }

                Spacer(modifier = GlanceModifier.width(8.dp))

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            provider = ImageProvider(R.drawable.ic_widget_flame),
                            contentDescription = null,
                            modifier = GlanceModifier.size(20.dp),
                            colorFilter = ColorFilter.tint(colors.action),
                        )
                        Spacer(modifier = GlanceModifier.width(4.dp))
                        Text(
                            text = "${model.streak}",
                            style = TextStyle(
                                color = colors.action,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            maxLines = 1,
                        )
                    }
                    Text(
                        text = context.resources.getQuantityString(
                            R.plurals.widget_streak_days,
                            model.streak,
                            model.streak,
                        ),
                        style = TextStyle(color = colors.soft, fontSize = 12.sp),
                        maxLines = 1,
                    )
                }

                Spacer(modifier = GlanceModifier.width(12.dp))

                Box(
                    modifier = GlanceModifier
                        .background(colors.action)
                        .cornerRadius(WidgetInnerRadius)
                        .padding(horizontal = Space.m, vertical = Space.s)
                        .clickable(actionStartActivity(checkInIntent)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = buttonLabel,
                        style = TextStyle(
                            color = colors.onAction,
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

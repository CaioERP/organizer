package com.personalorganizer.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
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
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.personalorganizer.App
import com.personalorganizer.R
import com.personalorganizer.feature.training.history.formatClockHHmm
import com.personalorganizer.feature.training.lastDoneText
import com.personalorganizer.ui.nav.AppDeepLink
import com.personalorganizer.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

private val SMALL_WIDTH_THRESHOLD = 300.dp
private val NORMAL_VERTICAL_PADDING = 12.dp
private val COMPACT_VERTICAL_PADDING = Space.s
private const val LINE_HEIGHT_FACTOR = 1.35f
private const val SUBTITLE_SIZE_SP = 12f
private const val TITLE_SIZE_SP = 17f
private const val ACTION_SIZE_SP = 13f

internal fun subtitleFitsVertically(size: DpSize, fontScale: Float): Boolean {
    val availableDp = (size.height - NORMAL_VERTICAL_PADDING * 2).value
    val twoLinesDp = (SUBTITLE_SIZE_SP + TITLE_SIZE_SP) * fontScale * LINE_HEIGHT_FACTOR
    return twoLinesDp <= availableDp
}

private fun buttonVerticalPadding(size: DpSize, containerVerticalPadding: Dp, fontScale: Float): Dp {
    val availableDp = (size.height - containerVerticalPadding * 2).value
    val textHeightDp = ACTION_SIZE_SP * fontScale * 1.65f
    return when {
        textHeightDp + Space.s.value * 2 <= availableDp -> Space.s
        textHeightDp + Space.xs.value * 2 <= availableDp -> Space.xs
        else -> 2.dp
    }
}

class WorkoutWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(
            DpSize(250.dp, 64.dp),
            DpSize(320.dp, 84.dp),
        ),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = (context.applicationContext as App).container
        val (model, today, startTime, themeMode) = withContext(Dispatchers.IO) {
            val todayDate = container.logicalDay.today()
            val settings = container.settings.settings.first()
            val activeId = container.sessions.observeActiveId().first()
            val running = activeId?.let { container.sessions.observeSession(it).first() }
            val summaries = container.workouts.observeSummaries().first()
            val widgetModel = workoutWidgetModel(settings.onboardingDone, running, summaries)
            val started = (widgetModel as? WorkoutWidgetModel.Running)?.let {
                container.logicalDay.timeOf(Instant.ofEpochMilli(it.startedAt))
            }
            Quad(widgetModel, todayDate, started, settings.theme)
        }

        provideContent {
            WidgetTheme(mode = themeMode) {
                WorkoutWidgetContent(
                    model = model,
                    today = today,
                    startTime = startTime,
                )
            }
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

private data class WorkoutWidgetTexts(
    val displaySubtitle: String,
    val fullSubtitle: String,
    val title: String,
    val actionLabel: String,
)

@Composable
fun WorkoutWidgetContent(
    model: WorkoutWidgetModel,
    today: LocalDate,
    startTime: LocalTime?,
    context: Context = LocalContext.current,
) {
    if (model == WorkoutWidgetModel.NeedsOnboarding) {
        NeedsOnboardingWidgetContent(context)
        return
    }

    val colors = WidgetColors.current
    val small = LocalSize.current.width < SMALL_WIDTH_THRESHOLD
    val texts = when (model) {
        WorkoutWidgetModel.NeedsOnboarding -> WorkoutWidgetTexts("", "", "", "")
        is WorkoutWidgetModel.Running -> {
            val time = startTime?.let(::formatClockHHmm).orEmpty()
            val fullSub = if (time.isNotEmpty()) {
                context.getString(R.string.widget_workout_running_full, time)
            } else {
                context.getString(R.string.widget_workout_running_short)
            }
            val displaySub = if (small) context.getString(R.string.widget_workout_running_short) else fullSub
            WorkoutWidgetTexts(displaySub, fullSub, model.name, context.getString(R.string.widget_workout_continue))
        }
        is WorkoutWidgetModel.Suggested -> {
            val last = lastDoneText(context.resources, model.lastDoneDay, today)
            val fullSub = context.getString(R.string.widget_workout_next_full, last)
            val displaySub = if (small) context.getString(R.string.widget_workout_next_short) else fullSub
            WorkoutWidgetTexts(displaySub, fullSub, model.name, context.getString(R.string.widget_workout_start))
        }
        WorkoutWidgetModel.Empty -> {
            val emptyTitle = context.getString(R.string.widget_workout_empty_title)
            val emptySubtitle = context.getString(R.string.widget_workout_empty_subtitle)
            val open = context.getString(R.string.widget_workout_open)
            WorkoutWidgetTexts(emptyTitle, emptyTitle, emptySubtitle, open)
        }
    }

    val workoutIntent = AppDeepLink.toIntent(context, AppDeepLink.Workout())
    val size = LocalSize.current
    val fontScale = context.resources.configuration.fontScale
    val showSubtitle = subtitleFitsVertically(size, fontScale)
    val containerVerticalPadding = if (showSubtitle) NORMAL_VERTICAL_PADDING else COMPACT_VERTICAL_PADDING
    val actionVerticalPadding = buttonVerticalPadding(size, containerVerticalPadding, fontScale)

    if (showSubtitle) {
        Row(
            modifier = widgetContainerModifier(containerVerticalPadding).clickable(actionStartActivity(workoutIntent)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WorkoutIcon(colors)
            Spacer(modifier = GlanceModifier.width(10.dp))
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = texts.displaySubtitle,
                    style = TextStyle(color = colors.soft, fontSize = 12.sp),
                    maxLines = 1,
                )
                WorkoutTitle(texts.title, colors)
            }
            Spacer(modifier = GlanceModifier.width(12.dp))
            WorkoutActionButton(texts.actionLabel, colors, actionVerticalPadding)
        }
    } else {
        val titleSize = if (model == WorkoutWidgetModel.Empty) 12.sp else 17.sp
        val fullDescription = listOf(texts.title, texts.fullSubtitle, texts.actionLabel)
            .filter { it.isNotBlank() }
            .joinToString(", ")
        Row(
            modifier = widgetContainerModifier(containerVerticalPadding)
                .clickable(actionStartActivity(workoutIntent))
                .semantics { contentDescription = fullDescription },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (small) {
                WorkoutIcon(colors)
                Spacer(modifier = GlanceModifier.width(10.dp))
                WorkoutTitle(texts.title, colors, GlanceModifier.defaultWeight(), fontSize = titleSize)
            } else {
                WorkoutTitle(texts.title, colors, GlanceModifier.defaultWeight(), fontSize = titleSize)
                Spacer(modifier = GlanceModifier.width(12.dp))
                WorkoutActionButton(texts.actionLabel, colors, actionVerticalPadding)
            }
        }
    }
}

@Composable
private fun WorkoutIcon(colors: WidgetColorPalette) {
    Image(
        provider = ImageProvider(R.drawable.ic_widget_workout),
        contentDescription = null,
        modifier = GlanceModifier.size(20.dp),
        colorFilter = ColorFilter.tint(colors.action),
    )
}

@Composable
private fun WorkoutTitle(
    title: String,
    colors: WidgetColorPalette,
    modifier: GlanceModifier = GlanceModifier,
    fontSize: TextUnit = 17.sp,
) {
    Text(
        text = title,
        style = TextStyle(
            color = colors.ink,
            fontSize = fontSize,
            fontWeight = FontWeight.Bold,
        ),
        maxLines = 1,
        modifier = modifier,
    )
}

@Composable
private fun WorkoutActionButton(
    actionLabel: String,
    colors: WidgetColorPalette,
    verticalPadding: Dp,
) {
    Box(
        modifier = GlanceModifier
            .background(colors.action)
            .cornerRadius(WidgetInnerRadius)
            .padding(horizontal = Space.m, vertical = verticalPadding),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = actionLabel,
            style = TextStyle(
                color = colors.onAction,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
        )
    }
}

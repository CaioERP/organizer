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
private val CONTAINER_HORIZONTAL_PADDING = Space.m
private val ICON_SIZE = 20.dp
private val ICON_SPACER = 10.dp
private val BUTTON_SPACER = Space.m
private val BUTTON_HORIZONTAL_PADDING = Space.m
private const val LINE_HEIGHT_FACTOR = 1.35f
private const val SUBTITLE_SIZE_SP = 12f
private const val TITLE_SIZE_SP = 17f
private const val EMPTY_COMPACT_TITLE_SIZE_SP = 12f
private const val ACTION_SIZE_SP = 13f
private const val CHAR_WIDTH_FACTOR = 0.58f
private const val EMPTY_CHAR_WIDTH_FACTOR = 0.48f
private const val MIN_READABLE_TITLE_DP_AT_1X = 76f

internal data class WorkoutWidgetLayout(
    val showSubtitle: Boolean,
    val verticalPadding: Dp,
    val showIcon: Boolean,
    val showButton: Boolean,
    val titleFontSize: TextUnit,
)

internal fun workoutWidgetLayout(
    size: DpSize,
    fontScale: Float,
    title: String,
    actionLabel: String,
    isEmpty: Boolean,
): WorkoutWidgetLayout {
    val twoLinesDp = (SUBTITLE_SIZE_SP + TITLE_SIZE_SP) * fontScale * LINE_HEIGHT_FACTOR
    val normalAvailableDp = (size.height - NORMAL_VERTICAL_PADDING * 2).value
    val compactAvailableDp = (size.height - COMPACT_VERTICAL_PADDING * 2).value
    val (showSubtitle, verticalPadding) = when {
        twoLinesDp <= normalAvailableDp -> true to NORMAL_VERTICAL_PADDING
        twoLinesDp <= compactAvailableDp -> true to COMPACT_VERTICAL_PADDING
        else -> false to COMPACT_VERTICAL_PADDING
    }
    if (showSubtitle) {
        return WorkoutWidgetLayout(
            showSubtitle = true,
            verticalPadding = verticalPadding,
            showIcon = true,
            showButton = true,
            titleFontSize = TITLE_SIZE_SP.sp,
        )
    }

    val innerWidthDp = (size.width - CONTAINER_HORIZONTAL_PADDING * 2).value
    val iconBlockDp = ICON_SIZE.value + ICON_SPACER.value
    val buttonTextWidthDp = actionLabel.length * ACTION_SIZE_SP * fontScale * CHAR_WIDTH_FACTOR
    val buttonBlockDp = BUTTON_SPACER.value + BUTTON_HORIZONTAL_PADDING.value * 2 + buttonTextWidthDp
    val availableWithBothDp = innerWidthDp - iconBlockDp - buttonBlockDp
    val requiredTitleDp = if (isEmpty) {
        title.length * TITLE_SIZE_SP * fontScale * EMPTY_CHAR_WIDTH_FACTOR
    } else {
        MIN_READABLE_TITLE_DP_AT_1X * fontScale
    }
    val small = size.width < SMALL_WIDTH_THRESHOLD
    val fitsWithBoth = availableWithBothDp >= requiredTitleDp
    val showIcon = fitsWithBoth || small
    val showButton = fitsWithBoth || !small

    val availableTitleDp = innerWidthDp -
        (if (showIcon) iconBlockDp else 0f) -
        (if (showButton) buttonBlockDp else 0f)
    val titleFontSize = if (isEmpty && title.length * TITLE_SIZE_SP * fontScale * EMPTY_CHAR_WIDTH_FACTOR > availableTitleDp) {
        EMPTY_COMPACT_TITLE_SIZE_SP.sp
    } else {
        TITLE_SIZE_SP.sp
    }
    return WorkoutWidgetLayout(
        showSubtitle = false,
        verticalPadding = verticalPadding,
        showIcon = showIcon,
        showButton = showButton,
        titleFontSize = titleFontSize,
    )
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
    val displayTitle: String,
    val fullTitle: String,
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
        WorkoutWidgetModel.NeedsOnboarding -> WorkoutWidgetTexts("", "", "", "", "")
        is WorkoutWidgetModel.Running -> {
            val time = startTime?.let(::formatClockHHmm).orEmpty()
            val fullSub = if (time.isNotEmpty()) {
                context.getString(R.string.widget_workout_running_full, time)
            } else {
                context.getString(R.string.widget_workout_running_short)
            }
            val displaySub = if (small) context.getString(R.string.widget_workout_running_short) else fullSub
            WorkoutWidgetTexts(displaySub, fullSub, model.name, model.name, context.getString(R.string.widget_workout_continue))
        }
        is WorkoutWidgetModel.Suggested -> {
            val last = lastDoneText(context.resources, model.lastDoneDay, today)
            val fullSub = context.getString(R.string.widget_workout_next_full, last)
            val displaySub = if (small) context.getString(R.string.widget_workout_next_short) else fullSub
            WorkoutWidgetTexts(displaySub, fullSub, model.name, model.name, context.getString(R.string.widget_workout_start))
        }
        WorkoutWidgetModel.Empty -> {
            val emptyTitle = context.getString(R.string.widget_workout_empty_title)
            val fullEmptySubtitle = context.getString(R.string.widget_workout_empty_subtitle)
            val displayEmptyTitle = if (small) {
                context.getString(R.string.widget_workout_empty_short)
            } else {
                fullEmptySubtitle
            }
            val open = context.getString(R.string.widget_workout_open)
            WorkoutWidgetTexts(emptyTitle, emptyTitle, displayEmptyTitle, fullEmptySubtitle, open)
        }
    }

    val workoutIntent = AppDeepLink.toIntent(context, AppDeepLink.Workout())
    val size = LocalSize.current
    val fontScale = context.resources.configuration.fontScale
    val layout = workoutWidgetLayout(
        size = size,
        fontScale = fontScale,
        title = texts.displayTitle,
        actionLabel = texts.actionLabel,
        isEmpty = model == WorkoutWidgetModel.Empty,
    )
    val actionVerticalPadding = buttonVerticalPadding(size, layout.verticalPadding, fontScale)
    val fullDescription = listOf(texts.fullTitle, texts.fullSubtitle, texts.actionLabel)
        .filter { it.isNotBlank() }
        .joinToString(", ")

    if (layout.showSubtitle) {
        val needsSpokenFallback = texts.displayTitle != texts.fullTitle || texts.displaySubtitle != texts.fullSubtitle
        Row(
            modifier = widgetContainerModifier(layout.verticalPadding)
                .clickable(actionStartActivity(workoutIntent))
                .then(
                    if (needsSpokenFallback) GlanceModifier.semantics { contentDescription = fullDescription } else GlanceModifier,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WorkoutIcon(colors)
            Spacer(modifier = GlanceModifier.width(ICON_SPACER))
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = texts.displaySubtitle,
                    style = TextStyle(color = colors.soft, fontSize = SUBTITLE_SIZE_SP.sp),
                    maxLines = 1,
                )
                WorkoutTitle(texts.displayTitle, colors, fontSize = layout.titleFontSize)
            }
            Spacer(modifier = GlanceModifier.width(BUTTON_SPACER))
            WorkoutActionButton(texts.actionLabel, colors, actionVerticalPadding)
        }
    } else {
        Row(
            modifier = widgetContainerModifier(layout.verticalPadding)
                .clickable(actionStartActivity(workoutIntent))
                .semantics { contentDescription = fullDescription },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (layout.showIcon) {
                WorkoutIcon(colors)
                Spacer(modifier = GlanceModifier.width(ICON_SPACER))
            }
            WorkoutTitle(texts.displayTitle, colors, GlanceModifier.defaultWeight(), fontSize = layout.titleFontSize)
            if (layout.showButton) {
                Spacer(modifier = GlanceModifier.width(BUTTON_SPACER))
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

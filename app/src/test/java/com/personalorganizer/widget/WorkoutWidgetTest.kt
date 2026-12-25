package com.personalorganizer.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.glance.action.ActionModifier
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceRemoteViews
import androidx.glance.appwidget.action.StartActivityIntentAction
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.GlanceNodeMatcher
import androidx.glance.testing.unit.MappedNode
import androidx.glance.testing.unit.assertHasContentDescriptionEqualTo
import androidx.glance.testing.unit.hasClickAction
import androidx.glance.testing.unit.hasText
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.AppContainer
import com.personalorganizer.MainActivity
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.repo.ExerciseDraft
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.appJson
import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.domain.workout.SetValues
import com.personalorganizer.domain.workout.StartResult
import com.personalorganizer.ui.nav.AppDeepLink
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class WorkoutWidgetTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val today = LocalDate.of(2026, 12, 20)
    private val largeSize = DpSize(320.dp, 84.dp)
    private val smallSize = DpSize(250.dp, 64.dp)

    @Test
    fun running_showsStartTimeAndContinue() = runGlanceAppWidgetUnitTest {
        setContext(ApplicationProvider.getApplicationContext<Context>())
        setAppWidgetSize(largeSize)
        provideComposable {
            WorkoutWidgetContent(
                model = WorkoutWidgetModel.Running("Treino A", startedAt = 1L),
                today = today,
                startTime = LocalTime.of(18, 40),
            )
        }

        onNode(hasText("Treino em andamento, desde 18:40")).assertExists()
        onNode(hasText("Treino A")).assertExists()
        onNode(hasText("Continuar")).assertExists()
    }

    @Test
    fun suggested_showsDaysAgo() = runGlanceAppWidgetUnitTest {
        setContext(ApplicationProvider.getApplicationContext<Context>())
        setAppWidgetSize(largeSize)
        provideComposable {
            WorkoutWidgetContent(
                model = WorkoutWidgetModel.Suggested("Treino B", exerciseCount = 6, lastDoneDay = today.minusDays(6)),
                today = today,
                startTime = null,
            )
        }

        onNode(hasText("Próximo treino, último há 6 dias")).assertExists()
        onNode(hasText("Treino B")).assertExists()
        onNode(hasText("Começar")).assertExists()
    }

    @Test
    fun suggested_today_saysToday() = runGlanceAppWidgetUnitTest {
        setContext(ApplicationProvider.getApplicationContext<Context>())
        setAppWidgetSize(largeSize)
        provideComposable {
            WorkoutWidgetContent(
                model = WorkoutWidgetModel.Suggested("Treino B", exerciseCount = 6, lastDoneDay = today),
                today = today,
                startTime = null,
            )
        }

        onNode(hasText("Próximo treino, último hoje")).assertExists()
        onNode(hasText("Treino B")).assertExists()
        onNode(hasText("Começar")).assertExists()
    }

    @Test
    fun suggested_neverDone_saysNeverDone() = runGlanceAppWidgetUnitTest {
        setContext(ApplicationProvider.getApplicationContext<Context>())
        setAppWidgetSize(largeSize)
        provideComposable {
            WorkoutWidgetContent(
                model = WorkoutWidgetModel.Suggested("Treino A", exerciseCount = 5, lastDoneDay = null),
                today = today,
                startTime = null,
            )
        }

        onNode(hasText("Próximo treino, ainda não feito")).assertExists()
        onNode(hasText("Treino A")).assertExists()
        onNode(hasText("Começar")).assertExists()
    }

    @Test
    fun empty_invitesToBuild() = runGlanceAppWidgetUnitTest {
        setContext(ApplicationProvider.getApplicationContext<Context>())
        setAppWidgetSize(largeSize)
        provideComposable {
            WorkoutWidgetContent(
                model = WorkoutWidgetModel.Empty,
                today = today,
                startTime = null,
            )
        }

        onNode(hasText("Treino")).assertExists()
        onNode(hasText("Monte seu treino")).assertExists()
        onNode(hasText("Abrir")).assertExists()
    }

    private fun bundlesEqual(a: Bundle?, b: Bundle?): Boolean {
        if (a == null && b == null) return true
        if (a == null || b == null) return false
        if (a.keySet() != b.keySet()) return false
        return a.keySet().all { key ->
            @Suppress("DEPRECATION")
            a.get(key) == b.get(key)
        }
    }

    private fun hasWorkoutDeepLinkAction(context: Context): GlanceNodeMatcher<MappedNode> {
        val expected = AppDeepLink.toIntent(context, AppDeepLink.Workout())
        return GlanceNodeMatcher("has Workout deep link click action") { node ->
            node.value.emittable.modifier.any { element ->
                val action = (element as? ActionModifier)?.action as? StartActivityIntentAction
                    ?: return@any false
                val actual = action.intent
                actual.filterEquals(expected) &&
                    actual.flags == expected.flags &&
                    actual.component?.className == MainActivity::class.java.name &&
                    bundlesEqual(actual.extras, expected.extras) &&
                    AppDeepLink.fromIntent(actual) == AppDeepLink.Workout()
            }
        }
    }

    @Test
    fun tap_opensWorkoutDeepLink_inAllStates() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val models = listOf(
            WorkoutWidgetModel.Suggested("Treino B", exerciseCount = 6, lastDoneDay = today.minusDays(6)),
            WorkoutWidgetModel.Running("Treino A", startedAt = 1L),
            WorkoutWidgetModel.Empty,
        )
        for (model in models) {
            runGlanceAppWidgetUnitTest {
                setContext(context)
                setAppWidgetSize(largeSize)
                provideComposable {
                    WorkoutWidgetContent(
                        model = model,
                        today = today,
                        startTime = if (model is WorkoutWidgetModel.Running) LocalTime.of(18, 40) else null,
                    )
                }

                onNode(hasClickAction() and hasWorkoutDeepLinkAction(context)).assertExists()
            }
        }
    }

    @Test
    fun small_dropsSecondPart() = runGlanceAppWidgetUnitTest {
        setContext(ApplicationProvider.getApplicationContext<Context>())
        setAppWidgetSize(smallSize)
        provideComposable {
            WorkoutWidgetContent(
                model = WorkoutWidgetModel.Suggested("Treino B", exerciseCount = 6, lastDoneDay = today.minusDays(6)),
                today = today,
                startTime = null,
            )
        }

        onNode(hasText("Próximo treino")).assertExists()
        onNode(hasText("Próximo treino, último há 6 dias")).assertDoesNotExist()
        onNode(hasText("Treino B")).assertExists()
        onNode(hasText("Começar")).assertExists()
    }

    @Test
    fun small_running_dropsStartTime() = runGlanceAppWidgetUnitTest {
        setContext(ApplicationProvider.getApplicationContext<Context>())
        setAppWidgetSize(smallSize)
        provideComposable {
            WorkoutWidgetContent(
                model = WorkoutWidgetModel.Running("Treino A", startedAt = 1L),
                today = today,
                startTime = LocalTime.of(18, 40),
            )
        }

        onNode(hasText("Treino em andamento")).assertExists()
        onNode(hasText("Treino em andamento, desde 18:40")).assertDoesNotExist()
    }

    private fun contextWithFontScale(fontScale: Float): Context {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val config = Configuration(base.resources.configuration).apply {
            this.fontScale = fontScale
        }
        return base.createConfigurationContext(config).also { ctx ->
            @Suppress("DEPRECATION")
            ctx.resources.displayMetrics.scaledDensity = ctx.resources.displayMetrics.density * fontScale
        }
    }

    @OptIn(ExperimentalGlanceRemoteViewsApi::class)
    private fun renderWidgetAtScale(
        size: DpSize,
        fontScale: Float,
        model: WorkoutWidgetModel,
        startTime: LocalTime? = null,
    ): Pair<FrameLayout, List<TextView>> {
        val scaledContext = contextWithFontScale(fontScale)
        val dm = scaledContext.resources.displayMetrics
        val widthPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, size.width.value, dm).roundToInt()
        val heightPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, size.height.value, dm).roundToInt()
        val remoteViews = runBlocking {
            GlanceRemoteViews().compose(
                context = scaledContext,
                size = size,
            ) {
                WidgetTheme(mode = ThemeMode.LIGHT) {
                    WorkoutWidgetContent(
                        model = model,
                        today = today,
                        startTime = startTime,
                    )
                }
            }.remoteViews
        }
        val container = FrameLayout(scaledContext)
        container.addView(remoteViews.apply(scaledContext, container))
        container.measure(
            View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY),
        )
        container.layout(0, 0, widthPx, heightPx)

        val textViews = mutableListOf<TextView>()
        fun collect(view: View) {
            if (view is TextView && view.visibility == View.VISIBLE) {
                textViews += view
            } else if (view is ViewGroup) {
                for (i in 0 until view.childCount) collect(view.getChildAt(i))
            }
        }
        collect(container)
        return container to textViews
    }

    private fun rectInContainer(container: ViewGroup, view: View): Rect {
        val rect = Rect(0, 0, view.width, view.height)
        container.offsetDescendantRectToMyCoords(view, rect)
        return rect
    }

    private fun collectDescriptions(view: View): List<String> {
        val out = mutableListOf<String>()
        fun walk(v: View) {
            v.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let { out += it }
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
        }
        walk(view)
        return out
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(fontScale = 2.0f)
    fun largeFont_allStatesAndSizes_keepTitleUnclippedAndAccessible() {
        val cases = listOf(
            Triple(
                WorkoutWidgetModel.Suggested("Treino B", exerciseCount = 6, lastDoneDay = today.minusDays(6)),
                null as LocalTime?,
                Triple("Treino B", "Começar", "Treino B, Próximo treino, último há 6 dias, Começar"),
            ),
            Triple(
                WorkoutWidgetModel.Running("Treino B", startedAt = 1L),
                LocalTime.of(18, 40),
                Triple("Treino B", "Continuar", "Treino B, Treino em andamento, desde 18:40, Continuar"),
            ),
            Triple(
                WorkoutWidgetModel.Empty,
                null,
                Triple("Monte seu treino", "Abrir", "Monte seu treino, Treino, Abrir"),
            ),
        )
        val scaledContext = contextWithFontScale(2.0f)
        for ((model, startTime, expected) in cases) {
            val (expectedTitle, expectedAction, expectedDesc) = expected
            for (size in listOf(smallSize, largeSize)) {
                runGlanceAppWidgetUnitTest {
                    setContext(scaledContext)
                    setAppWidgetSize(size)
                    provideComposable {
                        WorkoutWidgetContent(model = model, today = today, startTime = startTime)
                    }
                    onNode(hasClickAction()).assertHasContentDescriptionEqualTo(expectedDesc)
                }

                val (container, textViews) = renderWidgetAtScale(
                    size = size,
                    fontScale = 2.0f,
                    model = model,
                    startTime = startTime,
                )
                assertTrue(
                    expectedDesc in collectDescriptions(container),
                    "Missing full contentDescription '$expectedDesc' for $model at $size, found=${collectDescriptions(container)}",
                )

                val byText = textViews.associateBy { it.text.toString() }
                assertTrue(
                    byText.keys.none { it.startsWith("Próximo treino") || it.startsWith("Treino em andamento") || it == "Treino" },
                    "Subtitle should be hidden at 2x for $model at $size, found=${byText.keys}",
                )

                val titleView = byText[expectedTitle]
                assertTrue(titleView != null, "Missing title '$expectedTitle' for $model at $size, found=${byText.keys}")
                val titleBounds = rectInContainer(container, titleView)
                assertTrue(
                    titleBounds.top >= 0 && titleBounds.bottom <= container.height &&
                        titleBounds.left >= 0 && titleBounds.right <= container.width,
                    "title clipped against container for $model at $size: bounds=$titleBounds container=${container.width}x${container.height}",
                )
                val titleLayout = titleView.layout
                if (titleLayout != null && titleLayout.lineCount > 0) {
                    assertTrue(
                        titleLayout.getLineBottom(0) <= titleView.height,
                        "title height clipped for $model at $size: lineBottom=${titleLayout.getLineBottom(0)} viewHeight=${titleView.height}",
                    )
                    assertEquals(
                        0,
                        titleLayout.getEllipsisCount(0),
                        "title ellipsized for $model at $size: ellipsis=${titleLayout.getEllipsisCount(0)} width=${titleView.width}",
                    )
                }

                val actionView = byText[expectedAction]
                if (size == smallSize) {
                    assertTrue(actionView == null, "Button '$expectedAction' should be removed in small size at 2x")
                } else {
                    assertTrue(actionView != null, "Missing action '$expectedAction' for $model at $size, found=${byText.keys}")
                    val actionBounds = rectInContainer(container, actionView)
                    assertTrue(
                        actionBounds.top >= 0 && actionBounds.bottom <= container.height &&
                            actionBounds.left >= 0 && actionBounds.right <= container.width,
                        "action clipped against container for $model at $size: bounds=$actionBounds container=${container.width}x${container.height}",
                    )
                    val actionLayout = actionView.layout
                    if (actionLayout != null && actionLayout.lineCount > 0) {
                        assertTrue(
                            actionLayout.getLineBottom(0) <= actionView.height,
                            "action height clipped for $model at $size: lineBottom=${actionLayout.getLineBottom(0)} viewHeight=${actionView.height}",
                        )
                        assertEquals(
                            0,
                            actionLayout.getEllipsisCount(0),
                            "action ellipsized for $model at $size",
                        )
                    }
                }
            }
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(fontScale = 2.0f)
    fun largeFont_longWorkoutName_keepsBoundsAndFullDescription() {
        val longName = "Treino B: costas e bíceps"
        val model = WorkoutWidgetModel.Suggested(longName, exerciseCount = 6, lastDoneDay = today.minusDays(6))
        for (size in listOf(smallSize, largeSize)) {
            val (container, textViews) = renderWidgetAtScale(size = size, fontScale = 2.0f, model = model)
            val byText = textViews.associateBy { it.text.toString() }
            val titleView = byText[longName]
            assertTrue(titleView != null, "Missing long title at $size")
            val bounds = rectInContainer(container, titleView)
            assertTrue(
                bounds.top >= 0 && bounds.bottom <= container.height &&
                    bounds.left >= 0 && bounds.right <= container.width,
                "Long title bounds exceeded container at $size: bounds=$bounds",
            )
            val expectedDesc = "$longName, Próximo treino, último há 6 dias, Começar"
            assertTrue(expectedDesc in collectDescriptions(container))
        }
    }

    @Test
    fun normalFont_keepsSubtitleInBothSizes() {
        val model = WorkoutWidgetModel.Suggested("Treino B", exerciseCount = 6, lastDoneDay = today.minusDays(6))
        for (size in listOf(smallSize, largeSize)) {
            val (_, textViews) = renderWidgetAtScale(size = size, fontScale = 1.0f, model = model)
            val texts = textViews.map { it.text.toString() }
            assertTrue(
                texts.any { it.startsWith("Próximo treino") },
                "Expected subtitle kept at 1x fontScale for $size, found=$texts",
            )
            assertTrue("Treino B" in texts)
            assertTrue("Começar" in texts)
        }
    }

    @Test
    fun needsOnboarding_showsOnboardingText() = runGlanceAppWidgetUnitTest {
        setContext(ApplicationProvider.getApplicationContext<Context>())
        setAppWidgetSize(largeSize)
        provideComposable {
            WorkoutWidgetContent(
                model = WorkoutWidgetModel.NeedsOnboarding,
                today = today,
                startTime = null,
            )
        }

        onNode(hasText("Abra o app para começar")).assertExists()
    }

    @Test
    fun endToEnd_finishWorkout_marksHabitCalendarDayAndUpdatesSuggestedWidget() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sp = ZoneId.of("America/Sao_Paulo")
        var now = ZonedDateTime.of(2026, 12, 20, 18, 0, 0, 0, sp).toInstant()
        val clock = object : Clock() {
            override fun getZone(): ZoneId = sp
            override fun withZone(zone: ZoneId): Clock = this
            override fun instant() = now
        }
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val container = AppContainer(
            context = context,
            clock = clock,
            zone = { sp },
            db = db,
            dataStore = PreferenceDataStoreFactory.create(scope = scope) {
                File(tempFolder.newFolder(), "e2e.preferences_pb")
            },
            appScope = scope,
        )
        try {
            container.settings.completeOnboarding(LocalDate.of(2026, 12, 1))
            container.categories.activateFromCatalog(listOf("exercicio"))
            for (cat in db.categories().getAll()) {
                db.categories().update(cat.copy(createdEpochDay = LocalDate.of(2026, 12, 1).toEpochDay()))
            }
            val ex = container.exercises.create(
                ExerciseDraft("Supino", MuscleGroup.CHEST, ExerciseType.LOAD_REPS, Equipment.BARBELL, 2_500, null, 90),
            )
            val wA = container.workouts.create("Treino A")
            val wB = container.workouts.create("Treino B")
            container.workouts.addExercises(wA, listOf(ex))
            container.workouts.addExercises(wB, listOf(ex))

            val sessionId = assertIs<StartResult.Started>(container.workoutRunner.start(wA)).id
            val setId = container.sessions.observeSession(sessionId).first()!!.exercises.first().sets.first().id
            container.sessions.updateValues(setId, SetValues(loadGrams = 40_000, reps = 10))
            container.workoutRunner.confirm(setId)
            now = now.plusSeconds(51 * 60 + 40)
            assertTrue(container.workoutRunner.finish(sessionId))

            val habitId = db.categories().getByKey("exercicio")!!.id
            val answer = appJson.decodeFromString<AnswerValue>(db.entries().get(today.toEpochDay(), habitId)!!.valueJson!!)
            assertEquals(AnswerValue.YesDetail(yes = true, option = "Academia", number = 52), answer)

            val calDay = container.dayOverview.observeMonth(YearMonth.of(2026, 12)).first().first { it.date == today }
            assertTrue(calDay.hasWorkout)

            assertEquals(listOf("Treino A"), container.history.observeOn(today).first().map { it.name })

            val model = workoutWidgetModel(
                onboardingDone = true,
                running = null,
                summaries = container.workouts.observeSummaries().first(),
            )
            assertEquals(WorkoutWidgetModel.Suggested("Treino B", 1, null), model)
        } finally {
            scope.cancel()
            db.close()
        }
    }
}

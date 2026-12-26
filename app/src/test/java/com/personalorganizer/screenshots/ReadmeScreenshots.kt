package com.personalorganizer.screenshots

import com.personalorganizer.testing.CloseAfterUiRule
import android.content.Context
import android.content.res.Configuration
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceRemoteViews
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.personalorganizer.AppContainer
import com.personalorganizer.core.reminders.ReminderScheduling
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.DayEntity
import com.personalorganizer.data.db.EntryEntity
import com.personalorganizer.data.media.StageResult
import com.personalorganizer.data.media.WorkoutMediaStore
import com.personalorganizer.data.net.LinkTitleFetcher
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.debts.DebtDirection
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.appJson
import com.personalorganizer.domain.reminders.Repeat
import com.personalorganizer.domain.watch.WatchKind
import com.personalorganizer.domain.watch.WatchStatus
import com.personalorganizer.domain.workout.SetValues
import com.personalorganizer.domain.workout.StartResult
import com.personalorganizer.domain.workout.BodyMetric
import com.personalorganizer.feature.brain.BrainDaySections
import com.personalorganizer.feature.brain.BrainScreen
import com.personalorganizer.feature.checkin.CheckInScreen
import com.personalorganizer.feature.days.DayPageScreen
import com.personalorganizer.feature.days.DayPageViewModel
import com.personalorganizer.feature.days.DaysScreen
import com.personalorganizer.feature.progress.ProgressScreen
import com.personalorganizer.data.catalog.WorkoutTemplates
import com.personalorganizer.feature.settings.SettingsScreen
import com.personalorganizer.feature.today.TodayScreen
import com.personalorganizer.feature.training.TrainingScreen
import com.personalorganizer.feature.training.body.BodyScreen
import com.personalorganizer.feature.training.body.PhotoCompareScreen
import com.personalorganizer.feature.training.body.ProgressPhotosScreen
import com.personalorganizer.feature.training.session.SessionScreen
import com.personalorganizer.feature.training.session.WorkoutSummaryScreen
import com.personalorganizer.data.repo.ExerciseDraft
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.feature.training.builder.WorkoutBuilderScreen
import com.personalorganizer.feature.training.evolution.EvolutionScreen
import com.personalorganizer.feature.training.evolution.ExerciseEvolutionScreen
import com.personalorganizer.feature.training.exercises.ExerciseEditorScreen
import com.personalorganizer.feature.training.exercises.ExerciseListScreen
import com.personalorganizer.feature.training.exercises.ExercisePick
import com.personalorganizer.feature.training.history.HistoryScreen
import com.personalorganizer.feature.training.history.SessionDetailScreen
import com.personalorganizer.feature.training.history.WorkoutDaySection
import com.personalorganizer.testing.FakeMediaProvider
import com.personalorganizer.ui.lock.LockScreen
import com.personalorganizer.ui.nav.AppNav
import com.personalorganizer.ui.theme.OrganizerTheme
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.widget.WidgetTheme
import com.personalorganizer.widget.WorkoutWidgetContent
import com.personalorganizer.widget.WorkoutWidgetModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class ReadmeScreenshots {

    @get:Rule(order = 0)
    val closeAfterUi = CloseAfterUiRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val sp = ZoneId.of("America/Sao_Paulo")
    private val today = LocalDate.of(2026, 12, 20)
    private val fixedClock = Clock.fixed(
        ZonedDateTime.of(2026, 12, 20, 10, 0, 0, 0, sp).toInstant(),
        sp,
    )

    private lateinit var bgScope: CoroutineScope
    private lateinit var db: AppDatabase
    private lateinit var container: AppContainer

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        closeAfterUi.register(db)
        closeAfterUi.onClose { bgScope.cancel() }
        val dataStore = PreferenceDataStoreFactory.create(scope = bgScope) {
            tempFolder.newFile("settings.preferences_pb")
        }
        val mediaStore = WorkoutMediaStore(
            tempFolder.newFolder("media_files"),
            tempFolder.newFolder("media_cache"),
        )
        container = object : AppContainer(
            context = context,
            clock = fixedClock,
            zone = { sp },
            db = db,
            dataStore = dataStore,
            linkTitleFetcher = object : LinkTitleFetcher {
                override suspend fun fetch(url: String): String? = null
            },
            appScope = bgScope,
        ) {
            override val workoutMedia: WorkoutMediaStore = mediaStore
            override val reminders: ReminderScheduling = object : ReminderScheduling {
                override suspend fun rescheduleAll() {}
                override fun canScheduleExact(): Boolean = true
                override fun registerExtraScheduler(block: suspend () -> Unit) {}
            }
        }
        seedSampleData()
    }

    private suspend fun seedSampleData() {
        val startDay = LocalDate.of(2026, 12, 1)
        container.settings.completeOnboarding(startDay)
        container.settings.setUserName("Ana")
        container.settings.setReminder(LocalTime.of(21, 0), java.time.DayOfWeek.entries.toSet())

        // Activate categories from catalog
        container.categories.activateFromCatalog(
            listOf("agua", "exercicio", "sono", "alimentacao", "humor"),
        )
        val categories = container.categories.observeAll().first()
        // Adjust createdEpochDay to startDay so past days apply
        val existingEntities = db.categories().getAll()
        for (entity in existingEntities) {
            db.categories().update(entity.copy(createdEpochDay = startDay.toEpochDay()))
        }

        val byKey = categories.associateBy { it.catalogKey }
        val agua = byKey.getValue("agua")
        val exercicio = byKey.getValue("exercicio")
        val sono = byKey.getValue("sono")
        val alimentacao = byKey.getValue("alimentacao")
        val humor = byKey.getValue("humor")

        // Seed Dec 3..Dec 19 with check-ins, mood levels, and streaks
        for (offset in 2L..18L) {
            val day = startDay.plusDays(offset)
            val epoch = day.toEpochDay()
            if (offset == 5L) {
                db.days().upsert(DayEntity(epochDay = epoch, checkInCompletedAt = null, paused = true))
                continue
            }
            val moodLevel = when ((offset % 4).toInt()) {
                0 -> 5
                1 -> 4
                2 -> 3
                else -> 4
            }
            val answers = listOf(
                agua to AnswerValue.Number(if (offset % 3L == 0L) 1750.0 else 2250.0),
                exercicio to AnswerValue.YesDetail(
                    yes = offset % 2L == 0L,
                    option = if (offset % 2L == 0L) "Corrida" else null,
                    number = if (offset % 2L == 0L) 35 else null,
                ),
                sono to AnswerValue.Number(7.5),
                alimentacao to AnswerValue.YesNo(true),
                humor to AnswerValue.Scale(moodLevel),
            )
            for ((cat, value) in answers) {
                db.entries().upsert(
                    EntryEntity(
                        epochDay = epoch,
                        categoryId = cat.id,
                        valueJson = appJson.encodeToString<AnswerValue>(value),
                        skipped = false,
                        ruleJson = appJson.encodeToString(cat.rule()),
                        updatedAt = fixedClock.millis(),
                    ),
                )
            }
            db.days().upsert(
                DayEntity(
                    epochDay = epoch,
                    checkInCompletedAt = fixedClock.millis() - offset * 86_400_000L,
                    paused = false,
                ),
            )
        }

        // Seed today (2026-12-20) partially checked
        container.checkIns.answer(today, agua.id, AnswerValue.Number(1500.0))
        container.checkIns.answer(
            today,
            exercicio.id,
            AnswerValue.YesDetail(yes = true, option = "Caminhada", number = 40),
        )
        container.checkIns.answer(today, humor.id, AnswerValue.Scale(4))

        // Notes, links, tasks
        container.notes.save(
            id = null,
            day = today,
            title = "Ideias para o fim de semana",
            body = "Organizar a estante de livros e preparar café gelado para o almoço de domingo.",
            tags = listOf("casa", "rotina"),
        )
        container.notes.save(
            id = null,
            day = today.minusDays(1),
            title = "Resumo da leitura",
            body = "Anotações sobre hábitos atômicos: tornar o próximo passo óbvio e fácil.",
            tags = listOf("leitura"),
        )
        container.links.save(
            id = null,
            day = today,
            url = "https://developer.android.com/jetpack/compose",
            title = "Jetpack Compose — Documentação",
            description = "Referência para animações e layouts",
            tags = listOf("android"),
        )

        val task1 = container.tasks.save(
            id = null,
            title = "Comprar café em grãos",
            note = "Torra média",
            important = true,
            tags = listOf("mercado"),
        )
        val task2 = container.tasks.save(
            id = null,
            title = "Trocar filtro de água",
            note = null,
            important = false,
            tags = listOf("casa"),
        )
        container.tasks.complete(task2)
        // Keep task1 pending
        check(task1 > 0)

        // Reminders & Important dates
        container.brainReminders.saveReminder(
            id = null,
            title = "Regar as plantas",
            note = "Varanda e sala",
            repeat = Repeat.WEEKLY,
            anchor = today,
            time = LocalTime.of(9, 0),
        )
        container.brainReminders.saveReminder(
            id = null,
            title = "Pagar conta de internet",
            note = null,
            repeat = Repeat.MONTHLY,
            anchor = today.plusDays(2),
            time = null,
        )
        container.brainReminders.saveDate(
            id = null,
            title = "Aniversário da mãe",
            month = 12,
            day = 24,
            year = 1968,
            note = "Comprar flores",
            alertDaysBefore = setOf(0, 3, 7),
        )
        container.brainReminders.saveDate(
            id = null,
            title = "Natal",
            month = 12,
            day = 25,
            year = null,
            note = null,
            alertDaysBefore = setOf(0, 3),
        )

        // Lists
        val mercadoId = container.lists.saveList(null, "Mercado", "🛒", null, pinned = true)
        container.lists.addItem(mercadoId, "Café")
        container.lists.addItem(mercadoId, "Aveia")

        // Watch items
        container.watchItems.save(null, "Duna", WatchKind.BOOK, "Parte 2", listOf("sci-fi"))
        val watch2 = container.watchItems.save(null, "O Urso", WatchKind.SERIES, null, listOf("drama"))
        container.watchItems.setStatus(watch2, WatchStatus.IN_PROGRESS)

        // Debts
        container.debts.save(null, DebtDirection.OWED_TO_ME, "Ana", 5000L, "Almoço", today)
        container.debts.save(null, DebtDirection.I_OWE, "Pedro", 3000L, "Cinema", today.minusDays(1))
    }

    private fun capture(name: String) {
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage(
            filePath = "../docs/screenshots/$name.png",
        )
    }

    @Test
    fun capture01_hoje() {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                TodayScreen(
                    container = container,
                    onOpenCheckIn = {},
                    onOpenCategories = {},
                )
            }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Check-in do dia").fetchSemanticsNodes().isNotEmpty()
        }
        capture("01-hoje")
    }

    @Test
    fun capture02_hojeEscuro() {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.DARK) {
                TodayScreen(
                    container = container,
                    onOpenCheckIn = {},
                    onOpenCategories = {},
                )
            }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Check-in do dia").fetchSemanticsNodes().isNotEmpty()
        }
        capture("02-hoje-escuro")
    }

    @Test
    fun capture03_checkin() {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                CheckInScreen(
                    day = today,
                    container = container,
                    onClose = {},
                )
            }
        }
        awaitCheckIn()
        capture("03-checkin")
    }

    @Test
    fun capture04_dias() {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                DaysScreen(
                    container = container,
                    onOpenDay = {},
                )
            }
        }
        capture("04-dias")
    }

    @Test
    fun capture05_paginaDoDia() {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                val vm: DayPageViewModel = viewModel(
                    factory = object : ViewModelProvider.Factory {
                        @Suppress("UNCHECKED_CAST")
                        override fun <T : ViewModel> create(modelClass: Class<T>): T {
                            return DayPageViewModel(
                                day = today,
                                logicalDay = container.logicalDay,
                                checkIns = container.checkIns,
                                categories = container.categories,
                            ) as T
                        }
                    },
                )
                DayPageScreen(
                    viewModel = vm,
                    onEditCheckIn = {},
                    onNavigateDay = {},
                    extraSections = { sectionDay ->
                        BrainDaySections(
                            day = sectionDay,
                            container = container,
                            onOpenNote = {},
                            onOpenLink = {},
                            onOpenPhoto = {},
                            onAddNote = {},
                            onAddLink = {},
                            onEditLink = {},
                            onAddReminder = {},
                        )
                    },
                )
            }
        }
        capture("05-pagina-do-dia")
    }

    @Test
    fun capture06_progresso() {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ProgressScreen(container = container)
            }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Humor nas últimas 5 semanas").fetchSemanticsNodes().isNotEmpty()
        }
        capture("06-progresso")
    }

    @Test
    fun capture07_cerebro() {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                BrainScreen(
                    container = container,
                    onNewNote = {},
                    onOpenNote = {},
                    onNewLink = {},
                    onEditLink = {},
                )
            }
        }
        capture("07-cerebro")
    }

    @Test
    fun capture08_lembretes() {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                BrainScreen(
                    container = container,
                    onNewNote = {},
                    onOpenNote = {},
                    onNewLink = {},
                    onEditLink = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Lembretes").performClick()
        capture("08-lembretes")
    }

    @Test
    fun capture09_acertos() {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                BrainScreen(
                    container = container,
                    onNewNote = {},
                    onOpenNote = {},
                    onNewLink = {},
                    onEditLink = {},
                )
            }
        }
        composeRule.waitForIdle()
        // "Acertos" now lives in the "Mais" menu of the filter row.
        composeRule.onNodeWithText("Mais").performScrollTo().performClick()
        composeRule.onNodeWithText("Acertos").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("A receber").fetchSemanticsNodes().isNotEmpty()
        }
        capture("09-acertos")
    }

    @Test
    fun capture10_ajustes() {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                SettingsScreen(
                    container = container,
                    onBack = {},
                    onOpenCategories = {},
                )
            }
        }
        capture("10-ajustes")
    }

    // ---- G13: dark, font scale 1.3 and the full scaffold ----

    private fun show(mode: ThemeMode, fontScale: Float = 1f, content: @Composable () -> Unit) {
        composeRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                OrganizerTheme(mode) { content() }
            }
        }
    }

    @Composable
    private fun TodayContent() = TodayScreen(container = container, onOpenCheckIn = {}, onOpenCategories = {})

    @Composable
    private fun CheckInContent() = CheckInScreen(day = today, container = container, onClose = {})

    @Composable
    private fun DaysContent() = DaysScreen(container = container, onOpenDay = {})

    @Composable
    private fun BrainContent() = BrainScreen(
        container = container,
        onNewNote = {},
        onOpenNote = {},
        onNewLink = {},
        onEditLink = {},
    )

    @Composable
    private fun SettingsContent() = SettingsScreen(container = container, onBack = {}, onOpenCategories = {})

    private fun awaitToday() {
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Check-in do dia").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun awaitCheckIn() {
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Quantas horas você dormiu?").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun capture11_hojeComNavegacao() {
        show(ThemeMode.LIGHT) { AppNav(container = container) }
        awaitToday()
        capture("11-hoje-nav")
    }

    @Test
    fun capture12_hojeFonteGrande() {
        show(ThemeMode.LIGHT, FONT_SCALE) { TodayContent() }
        awaitToday()
        capture("12-hoje-fonte-grande")
    }

    @Test
    fun capture13_checkinEscuro() {
        show(ThemeMode.DARK) { CheckInContent() }
        awaitCheckIn()
        capture("13-checkin-escuro")
    }

    @Test
    fun capture14_checkinFonteGrande() {
        show(ThemeMode.LIGHT, FONT_SCALE) { CheckInContent() }
        capture("14-checkin-fonte-grande")
    }

    @Test
    fun capture15_diasEscuro() {
        show(ThemeMode.DARK) { DaysContent() }
        capture("15-dias-escuro")
    }

    @Test
    fun capture16_diasFonteGrande() {
        show(ThemeMode.LIGHT, FONT_SCALE) { DaysContent() }
        capture("16-dias-fonte-grande")
    }

    @Test
    fun capture17_cerebroEscuro() {
        show(ThemeMode.DARK) { BrainContent() }
        capture("17-cerebro-escuro")
    }

    @Test
    fun capture18_cerebroFonteGrande() {
        show(ThemeMode.LIGHT, FONT_SCALE) { BrainContent() }
        capture("18-cerebro-fonte-grande")
    }

    @Test
    fun capture19_ajustesEscuro() {
        show(ThemeMode.DARK) { SettingsContent() }
        capture("19-ajustes-escuro")
    }

    @Test
    fun capture20_ajustesFonteGrande() {
        show(ThemeMode.LIGHT, FONT_SCALE) { SettingsContent() }
        capture("20-ajustes-fonte-grande")
    }

    @Test
    fun capture21_bloqueio() {
        show(ThemeMode.LIGHT) { LockScreen(onUnlock = {}, onBack = {}) }
        capture("21-bloqueio")
    }

    @Test
    @Config(qualifiers = "w840dp-h1200dp-xxhdpi")
    fun capture22_hojeTablet() {
        show(ThemeMode.LIGHT) { AppNav(container = container) }
        awaitToday()
        capture("22-hoje-tablet")
    }

    private fun seedWorkouts(): Triple<Long, Long, Long> = runBlocking {
        val ids = container.workouts.createFromTemplate(WorkoutTemplates.all.single { it.key == "abc" })
        val workoutA = container.workouts.observeWorkout(ids[0]).first()!!
        // Deixa o primeiro e o segundo exercícios em bi-set para ilustrar o cartão combinado.
        container.workouts.joinWithNext(workoutA.items[0].id)
        val firstExerciseId = workoutA.items[0].exercise.id
        fun insertDone(workoutId: Long, name: String, daysAgo: Long) {
            val day = today.minusDays(daysAgo).toEpochDay()
            db.openHelper.writableDatabase.execSQL(
                "INSERT INTO workout_sessions (workoutId, name, epochDay, startedAt, endedAt, lastActivityAt) " +
                    "VALUES ($workoutId, '$name', $day, 1, 2, 2)",
            )
        }
        insertDone(ids[0], "Treino A: peito e tríceps", 1)
        insertDone(ids[1], "Treino B: costas e bíceps", 6)
        insertDone(ids[2], "Treino C: pernas e ombros", 3)
        Triple(ids[0], ids[1], firstExerciseId)
    }

    @Test
    fun capture23_treino() {
        seedWorkouts()
        show(ThemeMode.LIGHT) { AppNav(container = container) }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Treino").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Treino").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Sugerido").fetchSemanticsNodes().isNotEmpty()
        }
        capture("23-treino")
    }

    @Test
    fun capture24_treinoEscuro() {
        seedWorkouts()
        show(ThemeMode.DARK) {
            TrainingScreen(container = container, onOpenWorkout = {}, onOpenTemplates = {}, onOpenExercises = {})
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Sugerido").fetchSemanticsNodes().isNotEmpty()
        }
        capture("24-treino-escuro")
    }

    @Test
    fun capture25_treinoFonteGrande() {
        seedWorkouts()
        show(ThemeMode.LIGHT, FONT_SCALE) {
            TrainingScreen(container = container, onOpenWorkout = {}, onOpenTemplates = {}, onOpenExercises = {})
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Sugerido").fetchSemanticsNodes().isNotEmpty()
        }
        capture("25-treino-fonte-grande")
    }

    @Test
    fun capture26_montarTreino() {
        val (workoutAId, _, _) = seedWorkouts()
        show(ThemeMode.LIGHT) {
            WorkoutBuilderScreen(
                workoutId = workoutAId,
                container = container,
                onBack = {},
                onAddExercises = {},
                onEditExercise = {},
            )
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Bi-set").fetchSemanticsNodes().isNotEmpty()
        }
        capture("26-montar-treino")
    }

    @Test
    fun capture27_exercicios() {
        seedWorkouts()
        show(ThemeMode.LIGHT) {
            ExerciseListScreen(
                container = container,
                pick = ExercisePick.Library,
                onBack = {},
                onEdit = {},
                onCreate = {},
            )
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Supino reto").fetchSemanticsNodes().isNotEmpty()
        }
        capture("27-exercicios")
    }

    @Test
    fun capture28_editorExercicio() {
        val (_, _, exerciseId) = seedWorkouts()
        show(ThemeMode.LIGHT) {
            ExerciseEditorScreen(
                id = exerciseId,
                prefillName = null,
                container = container,
                onClose = {},
            )
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Supino reto").fetchSemanticsNodes().isNotEmpty()
        }
        capture("28-editor-exercicio")
    }

    @Test
    fun capture29_montarTreinoFonteGrande() {
        val (workoutAId, _, _) = seedWorkouts()
        show(ThemeMode.LIGHT, FONT_SCALE) {
            WorkoutBuilderScreen(
                workoutId = workoutAId,
                container = container,
                onBack = {},
                onAddExercises = {},
                onEditExercise = {},
            )
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Bi-set").fetchSemanticsNodes().isNotEmpty()
        }
        capture("29-montar-treino-fonte-grande")
    }

    // ---- Plano 17: treino em andamento ----

    /** Começa o treino A com a primeira série do primeiro exercício feita; devolve o id da sessão. */
    private fun startSession(confirmFirst: Boolean = true): Long = runBlocking {
        val (workoutAId, _, _) = seedWorkouts()
        val id = (container.workoutRunner.start(workoutAId) as StartResult.Started).id
        val sets = container.sessions.observeSession(id).first()!!.exercises[0].sets
        container.sessions.updateValues(sets[0].id, SetValues(loadGrams = 60_000, reps = 10))
        if (confirmFirst) container.workoutRunner.confirm(sets[0].id)
        container.sessions.updateValues(sets[1].id, SetValues(loadGrams = 60_000, reps = 8))
        id
    }

    private fun showSession(id: Long, mode: ThemeMode = ThemeMode.LIGHT, fontScale: Float = 1f) {
        show(mode, fontScale) {
            SessionScreen(
                sessionId = id,
                container = container,
                onBack = {},
                onFinished = { _, _ -> },
                onDiscard = {},
                onAddExercise = {},
                onSwapExercise = {},
            )
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Supino reto").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun capture30_treinoEmAndamento() {
        showSession(startSession(confirmFirst = false))
        capture("30-treino-andamento")
    }

    @Test
    fun capture31_treinoEmAndamentoEscuro() {
        showSession(startSession(confirmFirst = false), ThemeMode.DARK)
        capture("31-treino-andamento-escuro")
    }

    @Test
    fun capture32_treinoEmAndamentoFonteGrande() {
        showSession(startSession(confirmFirst = false), fontScale = FONT_SCALE)
        capture("32-treino-andamento-fonte-grande")
    }

    @Test
    fun capture33_descanso() {
        val id = startSession()
        // O primeiro e o segundo exercícios estão em bi-set: o descanso começa depois do segundo.
        runBlocking {
            val second = container.sessions.observeSession(id).first()!!.exercises[1].sets[0]
            container.sessions.updateValues(second.id, SetValues(loadGrams = 20_000, reps = 12))
            container.workoutRunner.confirm(second.id)
        }
        showSession(id)
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Pular").fetchSemanticsNodes().isNotEmpty()
        }
        capture("33-descanso")
    }

    @Test
    fun capture34_prancha() {
        val id = runBlocking {
            val plank = container.exercises.create(
                ExerciseDraft(
                    name = "Prancha",
                    muscle = MuscleGroup.ABS,
                    type = ExerciseType.TIME,
                    equipment = null,
                    loadStepGrams = 2_500,
                    note = null,
                    defaultRestSeconds = 60,
                ),
            )
            val workout = container.workouts.create("Core")
            container.workouts.addExercises(workout, listOf(plank))
            (container.workoutRunner.start(workout) as StartResult.Started).id
        }
        show(ThemeMode.LIGHT) {
            SessionScreen(
                sessionId = id,
                container = container,
                onBack = {},
                onFinished = { _, _ -> },
                onDiscard = {},
                onAddExercise = {},
                onSwapExercise = {},
            )
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Prancha").fetchSemanticsNodes().isNotEmpty()
        }
        capture("34-prancha")
    }

    @Test
    fun capture35_anilhas() {
        showSession(startSession(confirmFirst = false))
        composeRule.onAllNodesWithContentDescription("Mais opções para Supino reto")[0].performClick()
        composeRule.onNodeWithText("Anilhas").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Cada lado", substring = true, useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        capture("35-anilhas")
    }

    @Test
    fun capture36_resumo() {
        val id = startSession()
        runBlocking {
            container.sessions.confirmAll(id)
            container.workoutRunner.finish(id)
        }
        show(ThemeMode.LIGHT) { WorkoutSummaryScreen(sessionId = id, container = container, onDone = {}) }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Treino concluído").fetchSemanticsNodes().isNotEmpty()
        }
        capture("36-resumo")
    }

    private fun seedHistoryAndEvolution(): Pair<Long, Long> = runBlocking {
        container.exercises.ensureCatalog()
        val catalog = container.exercises.observeVisible().first()
        val bench = catalog.first { it.catalogKey == "supino_reto" }
        val row = catalog.first { it.catalogKey == "remada_curvada" }
        val squat = catalog.first { it.catalogKey == "agachamento" }
        val shoulder = catalog.first { it.catalogKey == "desenvolvimento_halteres" }

        val workoutA = container.workouts.create("Treino A: peito e ombros")
        container.workouts.addExercises(workoutA, listOf(bench.id, shoulder.id))
        val workoutB = container.workouts.create("Treino B: costas e pernas")
        container.workouts.addExercises(workoutB, listOf(row.id, squat.id))

        fun insertFinishedSession(
            workoutId: Long,
            name: String,
            day: LocalDate,
            startHour: Int,
            durationMin: Int,
            items: List<Pair<com.personalorganizer.data.repo.Exercise, List<Pair<Boolean, SetValues>>>>,
        ): Long {
            val startMs = day.atTime(startHour, 10).atZone(sp).toInstant().toEpochMilli()
            val endMs = startMs + durationMin * 60_000L
            val wdb = db.openHelper.writableDatabase
            wdb.execSQL(
                "INSERT INTO workout_sessions (workoutId, name, epochDay, startedAt, endedAt, lastActivityAt) " +
                    "VALUES ($workoutId, '$name', ${day.toEpochDay()}, $startMs, $endMs, $endMs)",
            )
            val sessionId = wdb.query("SELECT last_insert_rowid()").use { c ->
                c.moveToFirst(); c.getLong(0)
            }
            items.forEachIndexed { exPos, (ex, sets) ->
                wdb.execSQL(
                    "INSERT INTO workout_session_exercises " +
                        "(sessionId, exerciseId, position, name, muscle, type, targetRepsMin, targetRepsMax, restSeconds, supersetWithNext) " +
                        "VALUES ($sessionId, ${ex.id}, $exPos, '${ex.name}', '${ex.muscle.name}', '${ex.type.name}', 8, 12, 90, 0)",
                )
                val seId = wdb.query("SELECT last_insert_rowid()").use { c ->
                    c.moveToFirst(); c.getLong(0)
                }
                sets.forEachIndexed { setPos, (warmup, v) ->
                    val wFlag = if (warmup) 1 else 0
                    val load = v.loadGrams?.toString() ?: "NULL"
                    val reps = v.reps?.toString() ?: "NULL"
                    wdb.execSQL(
                        "INSERT INTO workout_sets " +
                            "(sessionExerciseId, position, warmup, loadGrams, reps, seconds, distanceMeters, stopwatchStartedAt, confirmedAt) " +
                            "VALUES ($seId, $setPos, $wFlag, $load, $reps, NULL, NULL, NULL, $endMs)",
                    )
                }
            }
            return sessionId
        }

        // Histórico para gráfico (outubro a dezembro) + semana atual (20/12 é domingo)
        insertFinishedSession(
            workoutA,
            "Treino A: peito e ombros",
            LocalDate.of(2026, 10, 10),
            19,
            48,
            listOf(
                bench to listOf(false to SetValues(loadGrams = 35_000, reps = 10), false to SetValues(loadGrams = 35_000, reps = 10)),
            ),
        )
        insertFinishedSession(
            workoutA,
            "Treino A: peito e ombros",
            LocalDate.of(2026, 11, 5),
            19,
            50,
            listOf(
                bench to listOf(false to SetValues(loadGrams = 40_000, reps = 10), false to SetValues(loadGrams = 40_000, reps = 9)),
            ),
        )
        insertFinishedSession(
            workoutA,
            "Treino A: peito e ombros",
            LocalDate.of(2026, 12, 12),
            18,
            55,
            listOf(
                bench to listOf(
                    true to SetValues(loadGrams = 20_000, reps = 12),
                    false to SetValues(loadGrams = 45_000, reps = 8),
                    false to SetValues(loadGrams = 45_000, reps = 6),
                ),
                shoulder to listOf(
                    false to SetValues(loadGrams = 25_000, reps = 10),
                    false to SetValues(loadGrams = 25_000, reps = 10),
                ),
            ),
        )
        insertFinishedSession(
            workoutB,
            "Treino B: costas e pernas",
            LocalDate.of(2026, 12, 18),
            19,
            46,
            listOf(
                row to listOf(
                    false to SetValues(loadGrams = 40_000, reps = 10),
                    false to SetValues(loadGrams = 40_000, reps = 10),
                    false to SetValues(loadGrams = 40_000, reps = 8),
                ),
                squat to listOf(
                    false to SetValues(loadGrams = 60_000, reps = 8),
                    false to SetValues(loadGrams = 60_000, reps = 8),
                ),
            ),
        )
        val latestSessionId = insertFinishedSession(
            workoutA,
            "Treino A: peito e ombros",
            LocalDate.of(2026, 12, 20),
            9,
            52,
            listOf(
                bench to listOf(
                    true to SetValues(loadGrams = 20_000, reps = 12),
                    false to SetValues(loadGrams = 42_500, reps = 10),
                    false to SetValues(loadGrams = 42_500, reps = 10),
                    false to SetValues(loadGrams = 42_500, reps = 9),
                ),
                shoulder to listOf(
                    false to SetValues(loadGrams = 27_500, reps = 10),
                    false to SetValues(loadGrams = 27_500, reps = 9),
                ),
            ),
        )
        latestSessionId to bench.id
    }

    @Test
    fun capture37_historico() {
        seedHistoryAndEvolution()
        show(ThemeMode.LIGHT) {
            HistoryScreen(container = container, onBack = {}, onOpenSession = {})
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Treino A: peito e ombros").fetchSemanticsNodes().isNotEmpty()
        }
        capture("37-historico")
    }

    @Test
    fun capture38_detalheTreino() {
        val (sessionId, _) = seedHistoryAndEvolution()
        show(ThemeMode.LIGHT) {
            SessionDetailScreen(sessionId = sessionId, container = container, onBack = {}, onEdit = {}, onOpenExercise = {})
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Supino reto").fetchSemanticsNodes().isNotEmpty()
        }
        capture("38-detalhe-treino")
    }

    @Test
    fun capture39_evolucao() {
        seedHistoryAndEvolution()
        show(ThemeMode.LIGHT) {
            EvolutionScreen(container = container, onBack = {}, onOpenExercise = {})
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Peito").fetchSemanticsNodes().isNotEmpty()
        }
        capture("39-evolucao")
    }

    @Test
    fun capture40_evolucaoExercicio() {
        val (_, benchId) = seedHistoryAndEvolution()
        show(ThemeMode.LIGHT) {
            ExerciseEvolutionScreen(exerciseId = benchId, container = container, onBack = {}, onOpenSession = {})
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Força máxima estimada").fetchSemanticsNodes().isNotEmpty()
        }
        capture("40-evolucao-exercicio")
    }

    @Test
    fun capture41_evolucaoExercicioEscuro() {
        val (_, benchId) = seedHistoryAndEvolution()
        show(ThemeMode.DARK) {
            ExerciseEvolutionScreen(exerciseId = benchId, container = container, onBack = {}, onOpenSession = {})
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Força máxima estimada").fetchSemanticsNodes().isNotEmpty()
        }
        capture("41-evolucao-exercicio-escuro")
    }

    @Test
    fun capture42_evolucaoFonteGrande() {
        seedHistoryAndEvolution()
        show(ThemeMode.LIGHT, FONT_SCALE) {
            EvolutionScreen(container = container, onBack = {}, onOpenExercise = {})
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Peito").fetchSemanticsNodes().isNotEmpty()
        }
        capture("42-evolucao-fonte-grande")
    }

    private fun seedDayWorkouts() = runBlocking {
        val ids = container.workouts.createFromTemplate(WorkoutTemplates.all.single { it.key == "abc" })
        fun insertDone(workoutId: Long?, name: String, day: LocalDate, hour: Int, minute: Int, durationMin: Long) {
            val start = ZonedDateTime.of(day, LocalTime.of(hour, minute), sp).toInstant().toEpochMilli()
            val end = start + durationMin * 60_000L
            val wId = workoutId?.toString() ?: "NULL"
            db.openHelper.writableDatabase.execSQL(
                "INSERT INTO workout_sessions (workoutId, name, epochDay, startedAt, endedAt, lastActivityAt) " +
                    "VALUES ($wId, '$name', ${day.toEpochDay()}, $start, $end, $end)",
            )
        }
        insertDone(ids[0], "Treino A: peito e tríceps", today.minusDays(6), 18, 30, 52)
        insertDone(ids[1], "Treino B: costas e bíceps", today.minusDays(4), 19, 0, 48)
        insertDone(ids[2], "Treino C: pernas e ombros", today.minusDays(2), 18, 15, 55)
        insertDone(ids[0], "Treino A: peito e tríceps", today, 18, 40, 52)
        insertDone(null, "Treino avulso", today, 7, 15, 25)
    }

    @Test
    fun capture49_diasComTreino() {
        seedDayWorkouts()
        show(ThemeMode.LIGHT) {
            DaysScreen(container = container, onOpenDay = {})
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Treino feito").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription("20 de dezembro, hoje, humor Bem, tem lembrete ou data, treino feito")
            .performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Abrir o dia").fetchSemanticsNodes().isNotEmpty()
        }
        capture("49-dias-com-treino")
    }

    @Test
    fun capture50_diasComTreinoEscuro() {
        seedDayWorkouts()
        show(ThemeMode.DARK) {
            DaysScreen(container = container, onOpenDay = {})
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Treino feito").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription("20 de dezembro, hoje, humor Bem, tem lembrete ou data, treino feito")
            .performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Abrir o dia").fetchSemanticsNodes().isNotEmpty()
        }
        capture("50-dias-com-treino-escuro")
    }

    @Test
    fun capture51_paginaDoDiaComTreino() {
        seedDayWorkouts()
        show(ThemeMode.LIGHT) {
            val vm: DayPageViewModel = viewModel(
                factory = object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : ViewModel> create(modelClass: Class<T>): T {
                        return DayPageViewModel(
                            day = today,
                            logicalDay = container.logicalDay,
                            checkIns = container.checkIns,
                            categories = container.categories,
                        ) as T
                    }
                },
            )
            DayPageScreen(
                viewModel = vm,
                onEditCheckIn = {},
                onNavigateDay = {},
                extraSections = { sectionDay ->
                    WorkoutDaySection(day = sectionDay, container = container, onOpenSession = {})
                    BrainDaySections(
                        day = sectionDay,
                        container = container,
                        onOpenNote = {},
                        onOpenLink = {},
                        onOpenPhoto = {},
                        onAddNote = {},
                        onAddLink = {},
                        onEditLink = {},
                        onAddReminder = {},
                    )
                },
            )
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Treinos").fetchSemanticsNodes().isNotEmpty()
        }
        capture("51-pagina-do-dia-com-treino")
    }

    private fun contextWithFontScale(fontScale: Float): Context {
        val base = ApplicationProvider.getApplicationContext<Context>()
        if (fontScale == 1f) return base
        val config = Configuration(base.resources.configuration).apply {
            this.fontScale = fontScale
        }
        return base.createConfigurationContext(config).also { ctx ->
            @Suppress("DEPRECATION")
            ctx.resources.displayMetrics.scaledDensity =
                ctx.resources.displayMetrics.density * fontScale
        }
    }

    @OptIn(ExperimentalGlanceRemoteViewsApi::class)
    private fun composeWorkoutWidget(
        context: Context,
        size: DpSize,
        mode: ThemeMode,
        workoutName: String = "Treino B: costas e bíceps",
    ) = runBlocking {
        GlanceRemoteViews().compose(
            context = context,
            size = size,
        ) {
            WidgetTheme(mode = mode) {
                WorkoutWidgetContent(
                    model = WorkoutWidgetModel.Suggested(
                        name = workoutName,
                        exerciseCount = 6,
                        lastDoneDay = today.minusDays(6),
                    ),
                    today = today,
                    startTime = null,
                )
            }
        }.remoteViews
    }

    private fun captureWorkoutWidget(name: String, mode: ThemeMode) {
        val context = contextWithFontScale(1f)
        val remoteViews = composeWorkoutWidget(context, DpSize(320.dp, 84.dp), mode)
        show(mode) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(Space.l),
            ) {
                AndroidView(
                    factory = { ctx ->
                        FrameLayout(ctx).apply {
                            addView(remoteViews.apply(ctx, this))
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(84.dp),
                )
            }
        }
        capture(name)
    }

    @Test
    fun capture52_widgetTreino() {
        captureWorkoutWidget("52-widget-treino", ThemeMode.LIGHT)
    }

    @Test
    fun capture53_widgetTreinoEscuro() {
        captureWorkoutWidget("53-widget-treino-escuro", ThemeMode.DARK)
    }

    @Test
    @Config(fontScale = 2.0f)
    fun capture54_widgetTreinoFonteGrande() {
        val scaledContext = contextWithFontScale(2.0f)
        val previews = listOf(
            composeWorkoutWidget(scaledContext, DpSize(320.dp, 84.dp), ThemeMode.LIGHT, "Treino B") to DpSize(320.dp, 84.dp),
            composeWorkoutWidget(scaledContext, DpSize(250.dp, 64.dp), ThemeMode.LIGHT, "Treino B") to DpSize(250.dp, 64.dp),
            composeWorkoutWidget(scaledContext, DpSize(320.dp, 84.dp), ThemeMode.LIGHT, "Treino B: costas e bíceps") to DpSize(320.dp, 84.dp),
            composeWorkoutWidget(scaledContext, DpSize(250.dp, 64.dp), ThemeMode.LIGHT, "Treino B: costas e bíceps") to DpSize(250.dp, 64.dp),
        )
        show(ThemeMode.LIGHT) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(Space.l),
                verticalArrangement = Arrangement.spacedBy(Space.l),
            ) {
                for ((remoteViews, size) in previews) {
                    AndroidView(
                        factory = { ctx ->
                            FrameLayout(ctx).apply {
                                addView(remoteViews.apply(scaledContext, this))
                            }
                        },
                        modifier = Modifier
                            .width(size.width)
                            .height(size.height),
                    )
                }
            }
        }
        capture("54-widget-treino-fonte-grande")
    }

    // ---- Plano 18 / 19: medidas e fotos de progresso ----

    private fun generateAbstractGraphic(
        topColor: Int,
        bottomColor: Int,
        accentColor: Int,
        circleYFraction: Float,
    ): File {
        val file = File(tempFolder.newFolder("shot_img_${System.nanoTime()}"), "card.jpg")
        val bmp = Bitmap.createBitmap(480, 640, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bg = Paint().apply {
            shader = LinearGradient(0f, 0f, 480f, 640f, topColor, bottomColor, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, 480f, 640f, bg)
        val accent = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor }
        canvas.drawCircle(240f, 640f * circleYFraction, 110f, accent)
        val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(180, 255, 255, 255) }
        canvas.drawRoundRect(110f, 470f, 370f, 510f, 20f, 20f, bar)
        FileOutputStream(file).use { check(bmp.compress(Bitmap.CompressFormat.JPEG, 92, it)) }
        bmp.recycle()
        return file
    }

    private fun seedBodyMeasurements() = runBlocking {
        val weights = listOf(84_500, 84_100, 83_800, 83_400, 83_000, 82_700, 82_400, 82_000)
        weights.forEachIndexed { index, grams ->
            val day = LocalDate.of(2026, 10, 25).plusDays(index * 7L)
            container.body.saveDay(day, mapOf(BodyMetric.WEIGHT to grams))
        }
        container.body.saveDay(
            LocalDate.of(2026, 12, 18),
            mapOf(
                BodyMetric.WAIST to 910,
                BodyMetric.ARM to 375,
                BodyMetric.CHEST to 1040,
                BodyMetric.THIGH to 580,
            ),
        )
    }

    private fun seedProgressPhotos(): List<Long> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val provider = FakeMediaProvider.install()
        val specs = listOf(
            LocalDate.of(2026, 10, 5) to Triple(Color.rgb(66, 84, 146), Color.rgb(32, 42, 82), Color.rgb(245, 196, 81)),
            LocalDate.of(2026, 11, 14) to Triple(Color.rgb(52, 102, 132), Color.rgb(28, 60, 84), Color.rgb(122, 204, 168)),
            LocalDate.of(2026, 12, 18) to Triple(Color.rgb(74, 92, 162), Color.rgb(40, 50, 96), Color.rgb(245, 196, 81)),
            LocalDate.of(2026, 12, 18) to Triple(Color.rgb(88, 108, 178), Color.rgb(44, 58, 112), Color.rgb(176, 212, 255)),
        )
        return runBlocking {
            specs.forEachIndexed { idx, (day, colors) ->
                val img = generateAbstractGraphic(
                    topColor = colors.first,
                    bottomColor = colors.second,
                    accentColor = colors.third,
                    circleYFraction = 0.38f + idx * 0.04f,
                )
                val uri = provider.add("progress_$idx.jpg", "image/jpeg", img)
                val staged = (container.workoutMedia.stage(uri, context.contentResolver) as StageResult.Ready).media
                container.body.addPhoto(day, staged)
            }
            container.body.observePhotos().first().map { it.id }
        }
    }

    @Test
    fun capture43_medidas() {
        seedBodyMeasurements()
        seedProgressPhotos()
        show(ThemeMode.LIGHT) {
            BodyScreen(container = container, onBack = {}, onOpenMetric = {}, onOpenPhotos = {})
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Cintura").fetchSemanticsNodes().isNotEmpty()
        }
        capture("43-medidas")
    }

    @Test
    fun capture44_medidasEscuro() {
        seedBodyMeasurements()
        seedProgressPhotos()
        show(ThemeMode.DARK) {
            BodyScreen(container = container, onBack = {}, onOpenMetric = {}, onOpenPhotos = {})
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Cintura").fetchSemanticsNodes().isNotEmpty()
        }
        capture("44-medidas-escuro")
    }

    @Test
    fun capture45_registrarMedidasFonteGrande() {
        seedBodyMeasurements()
        show(ThemeMode.LIGHT, FONT_SCALE) {
            BodyScreen(container = container, onBack = {}, onOpenMetric = {}, onOpenPhotos = {})
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Registrar medidas").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Registrar medidas").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Último: 82 kg").fetchSemanticsNodes().isNotEmpty()
        }
        capture("45-registrar-medidas-fonte-grande")
    }

    @Test
    fun capture46_fotosProgresso() {
        seedProgressPhotos()
        show(ThemeMode.LIGHT) {
            ProgressPhotosScreen(
                container = container,
                onBack = {},
                onOpenPhoto = {},
                onCompare = { _, _ -> },
            )
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("18 de dezembro").fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodesWithContentDescription("Foto de 18 de dezembro, 1 de 2").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitUntil(5_000) {
            val pixels = composeRule.onAllNodesWithContentDescription("Foto de 18 de dezembro, 1 de 2")[0]
                .captureToImage()
                .let { img -> IntArray(img.width * img.height).also { img.readPixels(it) } }
            pixels.any { Color.blue(it) > 130 && Color.red(it) < 120 }
        }
        capture("46-fotos-progresso")
    }

    @Test
    fun capture47_compararFotos() {
        val ids = seedProgressPhotos()
        val octId = ids.last()
        val decId = ids.first()
        show(ThemeMode.LIGHT) {
            PhotoCompareScreen(firstId = octId, secondId = decId, container = container, onBack = {})
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("05/10/2026").fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodesWithText("18/12/2026").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitUntil(5_000) {
            val leftPixels = composeRule.onAllNodesWithContentDescription("Foto de 05/10/2026")[0]
                .captureToImage()
                .let { img -> IntArray(img.width * img.height).also { img.readPixels(it) } }
            val rightPixels = composeRule.onAllNodesWithContentDescription("Foto de 18/12/2026")[0]
                .captureToImage()
                .let { img -> IntArray(img.width * img.height).also { img.readPixels(it) } }
            leftPixels.any { Color.blue(it) > 120 && Color.red(it) < 100 } &&
                rightPixels.any { Color.blue(it) > 120 && Color.red(it) < 110 }
        }
        capture("47-comparar-fotos")
    }

    private companion object {
        const val FONT_SCALE = 1.3f
    }
}

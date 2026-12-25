package com.personalorganizer.ui.nav

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import com.personalorganizer.domain.workout.BodyMetric
import com.personalorganizer.feature.training.body.BodyScreen
import com.personalorganizer.feature.training.body.MeasurementHistoryScreen
import com.personalorganizer.feature.training.body.PhotoCompareScreen
import com.personalorganizer.feature.training.body.ProgressPhotoScreen
import com.personalorganizer.feature.training.body.ProgressPhotosScreen
import com.personalorganizer.ui.common.CONTENT_MAX_WIDTH
import com.personalorganizer.ui.common.usesNavigationRail
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.personalorganizer.AppContainer
import com.personalorganizer.R
import com.personalorganizer.feature.brain.BrainDaySections
import com.personalorganizer.feature.brain.BrainScreen
import com.personalorganizer.feature.brain.openUrlExternally
import com.personalorganizer.feature.brain.links.LinkEditorScreen
import com.personalorganizer.feature.brain.lists.ListDetailScreen
import com.personalorganizer.feature.brain.notes.NoteEditorScreen
import com.personalorganizer.feature.brain.notes.PhotoViewerScreen
import com.personalorganizer.feature.brain.reminders.ImportantDateEditorScreen
import com.personalorganizer.feature.brain.reminders.ReminderEditorScreen
import com.personalorganizer.feature.categories.CategoriesScreen
import com.personalorganizer.feature.categories.CategoryEditorScreen
import com.personalorganizer.feature.checkin.CheckInScreen
import com.personalorganizer.feature.days.DayPageScreen
import com.personalorganizer.feature.days.DayPageViewModel
import com.personalorganizer.feature.days.DaysScreen
import com.personalorganizer.feature.onboarding.OnboardingScreen
import com.personalorganizer.feature.progress.ProgressScreen
import com.personalorganizer.feature.settings.SettingsScreen
import com.personalorganizer.feature.today.TodayScreen
import com.personalorganizer.feature.training.TrainingScreen
import com.personalorganizer.feature.training.builder.WorkoutBuilderScreen
import com.personalorganizer.feature.training.builder.WorkoutTemplatesScreen
import com.personalorganizer.feature.training.evolution.EvolutionScreen
import com.personalorganizer.feature.training.evolution.ExerciseEvolutionScreen
import com.personalorganizer.feature.training.exercises.ExerciseEditorScreen
import com.personalorganizer.feature.training.exercises.ExerciseListScreen
import com.personalorganizer.feature.training.exercises.ExercisePick
import com.personalorganizer.feature.training.history.HistoryScreen
import com.personalorganizer.feature.training.history.SessionDetailScreen
import com.personalorganizer.feature.training.history.SessionEditorScreen
import com.personalorganizer.feature.training.session.SessionScreen
import com.personalorganizer.feature.training.session.WorkoutSummaryScreen
import com.personalorganizer.feature.training.history.WorkoutDaySection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.time.LocalDate
import com.personalorganizer.ui.theme.Space
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.Motion
import com.personalorganizer.ui.theme.contentColorOn
import com.personalorganizer.ui.theme.organizerColors

@Serializable
object TodayRoute

@Serializable
object DaysRoute

@Serializable
object TrainingRoute

@Serializable
object BrainRoute

@Serializable
object ProgressRoute

@Serializable
object BodyRoute

@Serializable
data class MeasurementHistoryRoute(val metric: BodyMetric)

@Serializable
object ProgressPhotosRoute

@Serializable
data class ProgressPhotoRoute(val id: Long)

@Serializable
data class PhotoCompareRoute(val firstId: Long, val secondId: Long)

private const val DELETE_PHOTO_ID_KEY = "delete_progress_photo_id"
private const val DELETE_HISTORY_SESSION_ID_KEY = "delete_history_session_id"
private const val HISTORY_PICKED_IDS_KEY = "history_picked_exercise_ids"

@Serializable
object HistoryRoute

@Serializable
data class SessionDetailRoute(val id: Long)

@Serializable
data class SessionEditorRoute(val id: Long)

@Serializable
object HistoryPickerRoute

@Serializable
object EvolutionRoute

@Serializable
data class ExerciseEvolutionRoute(val exerciseId: Long)

@Serializable
object ExercisesRoute

@Serializable
data class ExercisePickerRoute(val workoutId: Long)

@Serializable
data class ExerciseEditorRoute(val id: Long? = null, val prefillName: String? = null)

@Serializable
data class WorkoutBuilderRoute(val id: Long)

@Serializable
object WorkoutTemplatesRoute

@Serializable
data class WorkoutSessionRoute(val id: Long, val discard: Boolean = false)

@Serializable
data class WorkoutSummaryRoute(val id: Long, val skipped: Int = 0)

@Serializable
data class SessionPickerRoute(val sessionId: Long, val swapId: Long? = null)

@Serializable
object OnboardingRoute

@Serializable
object CategoriesRoute

@Serializable
object SettingsRoute

@Serializable
data class CategoryEditorRoute(val id: Long? = null)

@Serializable
data class CheckInRoute(val epochDay: Long)

@Serializable
data class DayRoute(val epochDay: Long)

@Serializable
data class NoteEditorRoute(val id: Long? = null, val epochDay: Long? = null)

@Serializable
data class PhotoViewerRoute(val fileName: String)

@Serializable
data class LinkEditorRoute(
    val id: Long? = null,
    val prefillText: String? = null,
    val epochDay: Long? = null,
)

@Serializable
data class ReminderEditorRoute(val id: Long? = null, val epochDay: Long? = null)

@Serializable
data class ImportantDateEditorRoute(val id: Long? = null)

@Serializable
data class ListDetailRoute(val id: Long)

private enum class BottomTab(val route: Any, val labelRes: Int, val icon: ImageVector) {
    TODAY(TodayRoute, R.string.tab_today, OrganizerIcons.Today),
    DAYS(DaysRoute, R.string.tab_days, OrganizerIcons.Days),
    TRAINING(TrainingRoute, R.string.tab_training, OrganizerIcons.Dumbbell),
    BRAIN(BrainRoute, R.string.tab_brain, OrganizerIcons.Brain),
    PROGRESS(ProgressRoute, R.string.tab_progress, OrganizerIcons.Progress),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppNav(
    container: AppContainer,
    pendingDeepLink: AppDeepLink? = null,
    onConsumeDeepLink: () -> Unit = {},
    initialRoute: Any? = null,
) {
    val settings by container.settings.settings.collectAsState(initial = null)
    val loadedSettings = settings
    if (loadedSettings == null) {
        Box(modifier = Modifier.fillMaxSize())
        return
    }

    val startDestination = remember(loadedSettings.onboardingDone, initialRoute) {
        initialRoute ?: if (loadedSettings.onboardingDone) TodayRoute else OnboardingRoute
    }
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination
    val showBottomBar = destination != null && (
        destination.hasRoute<TodayRoute>() ||
            destination.hasRoute<DaysRoute>() ||
            destination.hasRoute<TrainingRoute>() ||
            destination.hasRoute<BrainRoute>() ||
            destination.hasRoute<ProgressRoute>()
        )

    LaunchedEffect(pendingDeepLink, loadedSettings.onboardingDone) {
        val link = pendingDeepLink ?: return@LaunchedEffect
        if (!loadedSettings.onboardingDone) {
            if (link !is AppDeepLink.SaveLink) {
                onConsumeDeepLink()
            }
            return@LaunchedEffect
        }
        when (link) {
            is AppDeepLink.CheckIn -> {
                val targetDay = LocalDate.ofEpochDay(link.epochDay)
                val canOpen = container.checkIns.canEditAnswers(targetDay)
                withContext(Dispatchers.Main.immediate) {
                    navController.navigate(TodayRoute) {
                        popUpTo(navController.graph.findStartDestination().id) {
                            inclusive = false
                        }
                        launchSingleTop = true
                    }
                    if (canOpen) {
                        navController.navigate(CheckInRoute(link.epochDay)) {
                            launchSingleTop = true
                        }
                    }
                }
            }
            is AppDeepLink.SaveLink -> {
                withContext(Dispatchers.Main.immediate) {
                    if (navController.currentDestination?.hasRoute<OnboardingRoute>() == true) {
                        navController.navigate(TodayRoute) {
                            popUpTo(OnboardingRoute) { inclusive = true }
                        }
                    }
                    navController.navigate(LinkEditorRoute(prefillText = link.text))
                }
            }
            AppDeepLink.NewNote -> {
                withContext(Dispatchers.Main.immediate) {
                    navController.navigate(TodayRoute) {
                        popUpTo(navController.graph.findStartDestination().id) {
                            inclusive = false
                        }
                        launchSingleTop = true
                    }
                    navController.navigate(NoteEditorRoute())
                }
            }
            AppDeepLink.NewLink -> {
                withContext(Dispatchers.Main.immediate) {
                    navController.navigate(TodayRoute) {
                        popUpTo(navController.graph.findStartDestination().id) {
                            inclusive = false
                        }
                        launchSingleTop = true
                    }
                    navController.navigate(LinkEditorRoute())
                }
            }
            AppDeepLink.Today -> {
                withContext(Dispatchers.Main.immediate) {
                    navController.navigate(TodayRoute) {
                        popUpTo(navController.graph.findStartDestination().id) {
                            inclusive = false
                        }
                        launchSingleTop = true
                    }
                }
            }
            is AppDeepLink.Workout -> {
                val activeId = container.sessions.observeActiveId().first()
                withContext(Dispatchers.Main.immediate) {
                    navController.navigate(TrainingRoute) {
                        popUpTo(navController.graph.findStartDestination().id) {
                            inclusive = false
                        }
                        launchSingleTop = true
                    }
                    if (activeId != null) {
                        navController.navigate(WorkoutSessionRoute(activeId, link.discard)) {
                            launchSingleTop = true
                        }
                    }
                }
            }
        }
        withContext(Dispatchers.Main.immediate) {
            onConsumeDeepLink()
        }
    }

    val imeVisible = WindowInsets.isImeVisible
    val selectedTab = when {
        destination == null -> BottomTab.TODAY
        destination.hasRoute<DaysRoute>() -> BottomTab.DAYS
        destination.hasRoute<TrainingRoute>() -> BottomTab.TRAINING
        destination.hasRoute<BrainRoute>() -> BottomTab.BRAIN
        destination.hasRoute<ProgressRoute>() -> BottomTab.PROGRESS
        else -> BottomTab.TODAY
    }
    val onSelectTab: (BottomTab) -> Unit = { tab ->
        navController.navigate(tab.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }
    // O BoxWithConstraints só mede a largura. O NavHost fica sempre na mesma posição da composição
    // (Scaffold > Row > Box): trocar barra por trilho não pode recriá-lo nem perder a pilha.
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val wide = usesNavigationRail(maxWidth)
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (shouldShowBottomBar(wide, showBottomBar, imeVisible)) {
                    OrganizerBottomBar(selectedTab = selectedTab, onSelect = onSelectTab)
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding),
            ) {
                if (shouldShowRail(wide, showBottomBar)) {
                    OrganizerNavigationRail(selectedTab = selectedTab, onSelect = onSelectTab)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .then(
                            if (shouldShowRail(wide, showBottomBar)) {
                                // O trilho já ocupa a borda inicial; o conteúdo não repete esse recuo.
                                Modifier.consumeWindowInsets(railInsets(WindowInsetsSides.Start))
                            } else {
                                Modifier
                            },
                        ),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = startDestination,
                        modifier = Modifier
                            .fillMaxSize(),
                        enterTransition = { fadeIn(Motion.tween(Motion.SHORT)) },
                        exitTransition = { fadeOut(Motion.tween(Motion.SHORT)) },
                        popEnterTransition = { fadeIn(Motion.tween(Motion.SHORT)) },
                        popExitTransition = { fadeOut(Motion.tween(Motion.SHORT)) },
                    ) {
                        screen<OnboardingRoute> {
                            OnboardingScreen(
                                container = container,
                                onCreateCustom = { navController.navigate(CategoryEditorRoute()) },
                                onFinished = {
                                    if (navController.currentDestination?.hasRoute<OnboardingRoute>() == true) {
                                        navController.navigate(TodayRoute) {
                                            popUpTo(OnboardingRoute) { inclusive = true }
                                        }
                                    }
                                },
                            )
                        }
                        screen<TodayRoute> {
                            TodayScreen(
                                container = container,
                                onOpenCheckIn = { day ->
                                    navController.navigate(CheckInRoute(day.toEpochDay()))
                                },
                                onOpenCategories = {
                                    navController.navigate(CategoriesRoute)
                                },
                                onOpenDay = { day ->
                                    navController.navigate(DayRoute(day.toEpochDay()))
                                },
                                onNewNote = {
                                    navController.navigate(NoteEditorRoute())
                                },
                                onNewLink = {
                                    navController.navigate(LinkEditorRoute())
                                },
                                onOpenNote = { noteId ->
                                    navController.navigate(NoteEditorRoute(id = noteId))
                                },
                                onEditLink = { linkId ->
                                    navController.navigate(LinkEditorRoute(id = linkId))
                                },
                                onNewReminder = {
                                    navController.navigate(ReminderEditorRoute())
                                },
                                onNewDate = {
                                    navController.navigate(ImportantDateEditorRoute())
                                },
                                onOpenList = { listId ->
                                    navController.navigate(ListDetailRoute(listId))
                                },
                                onOpenProgress = {
                                    navController.navigate(ProgressRoute) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                onOpenSettings = {
                                    navController.navigate(SettingsRoute)
                                },
                                onOpenWorkoutSession = { sessionId ->
                                    navController.navigate(WorkoutSessionRoute(sessionId)) {
                                        launchSingleTop = true
                                    }
                                },
                            )
                        }
                        screen<DaysRoute> {
                            DaysScreen(
                                container = container,
                                onOpenDay = { day ->
                                    navController.navigate(DayRoute(day.toEpochDay()))
                                },
                            )
                        }
                        screen<DayRoute> { entry ->
                            val route = entry.toRoute<DayRoute>()
                            val day = LocalDate.ofEpochDay(route.epochDay)
                            val vm: DayPageViewModel = viewModel(
                                key = "day_${route.epochDay}",
                                factory = object : ViewModelProvider.Factory {
                                    @Suppress("UNCHECKED_CAST")
                                    override fun <T : ViewModel> create(modelClass: Class<T>): T {
                                        return DayPageViewModel(
                                            day = day,
                                            logicalDay = container.logicalDay,
                                            checkIns = container.checkIns,
                                            categories = container.categories,
                                        ) as T
                                    }
                                },
                            )
                            DayPageScreen(
                                viewModel = vm,
                                onEditCheckIn = { target ->
                                    navController.navigate(CheckInRoute(target.toEpochDay()))
                                },
                                onNavigateDay = { target ->
                                    navController.navigate(DayRoute(target.toEpochDay())) {
                                        popUpTo<DayRoute> { inclusive = true }
                                    }
                                },
                                onBack = {
                                    if (navController.currentBackStackEntry?.id == entry.id) {
                                        navController.popBackStack()
                                    }
                                },
                                extraSections = { sectionDay ->
                                    WorkoutDaySection(
                                        day = sectionDay,
                                        container = container,
                                        onOpenSession = { sessionId ->
                                            if (navController.currentBackStackEntry?.id == entry.id) {
                                                navController.navigate(SessionDetailRoute(sessionId)) {
                                                    launchSingleTop = true
                                                }
                                            }
                                        },
                                    )
                                    BrainDaySections(
                                        day = sectionDay,
                                        container = container,
                                        onOpenNote = { noteId ->
                                            navController.navigate(NoteEditorRoute(id = noteId))
                                        },
                                        onOpenLink = { link ->
                                            openUrlExternally(container.appContext, link.url)
                                        },
                                        onOpenPhoto = { fileName ->
                                            navController.navigate(PhotoViewerRoute(fileName))
                                        },
                                        onAddNote = { d ->
                                            navController.navigate(NoteEditorRoute(epochDay = d.toEpochDay()))
                                        },
                                        onAddLink = { d ->
                                            navController.navigate(LinkEditorRoute(epochDay = d.toEpochDay()))
                                        },
                                        onEditLink = { linkId ->
                                            navController.navigate(LinkEditorRoute(id = linkId))
                                        },
                                        onAddReminder = { d ->
                                            navController.navigate(ReminderEditorRoute(epochDay = d.toEpochDay()))
                                        },
                                    )
                                },
                            )
                        }
                        screen<TrainingRoute> { entry ->
                            TrainingScreen(
                                container = container,
                                onOpenWorkout = { id -> navController.navigate(WorkoutBuilderRoute(id)) },
                                onOpenTemplates = { navController.navigate(WorkoutTemplatesRoute) },
                                onOpenExercises = { navController.navigate(ExercisesRoute) },
                                onOpenBody = { navController.navigate(BodyRoute) },
                                onOpenHistory = { navController.navigate(HistoryRoute) },
                                onOpenSession = { id ->
                                    if (navController.currentBackStackEntry?.id == entry.id) {
                                        navController.navigate(WorkoutSessionRoute(id)) {
                                            launchSingleTop = true
                                        }
                                    }
                                },
                                onOpenSummary = { id ->
                                    if (navController.currentBackStackEntry?.id == entry.id) {
                                        navController.navigate(WorkoutSummaryRoute(id)) {
                                            launchSingleTop = true
                                        }
                                    }
                                },
                                onOpenEvolution = { navController.navigate(EvolutionRoute) { launchSingleTop = true } },
                            )
                        }
                        screen<EvolutionRoute> { entry ->
                            EvolutionScreen(
                                container = container,
                                onBack = {
                                    if (navController.currentBackStackEntry?.id == entry.id) {
                                        navController.popBackStack()
                                    }
                                },
                                onOpenExercise = { exerciseId ->
                                    navController.navigate(ExerciseEvolutionRoute(exerciseId)) {
                                        launchSingleTop = true
                                    }
                                },
                            )
                        }
                        screen<ExerciseEvolutionRoute> { entry ->
                            val route = entry.toRoute<ExerciseEvolutionRoute>()
                            ExerciseEvolutionScreen(
                                exerciseId = route.exerciseId,
                                container = container,
                                onBack = {
                                    if (navController.currentBackStackEntry?.id == entry.id) {
                                        navController.popBackStack()
                                    }
                                },
                                onOpenSession = { sessionId ->
                                    navController.navigate(SessionDetailRoute(sessionId)) {
                                        launchSingleTop = true
                                    }
                                },
                            )
                        }
                        screen<HistoryRoute> { entry ->
                            val deletedId by entry.savedStateHandle
                                .getStateFlow<Long?>(DELETE_HISTORY_SESSION_ID_KEY, null)
                                .collectAsState()
                            HistoryScreen(
                                container = container,
                                onBack = {
                                    if (navController.currentBackStackEntry?.id == entry.id) {
                                        navController.popBackStack()
                                    }
                                },
                                onOpenSession = { id ->
                                    navController.navigate(SessionDetailRoute(id)) { launchSingleTop = true }
                                },
                                deletedSessionId = deletedId,
                                onConsumeDeletedSession = {
                                    entry.savedStateHandle[DELETE_HISTORY_SESSION_ID_KEY] = null
                                },
                            )
                        }
                        screen<SessionDetailRoute> { entry ->
                            val route = entry.toRoute<SessionDetailRoute>()
                            val previousIsHistory = remember(entry) {
                                navController.previousBackStackEntry?.destination?.hasRoute<HistoryRoute>() == true
                            }
                            SessionDetailScreen(
                                sessionId = route.id,
                                container = container,
                                onBack = {
                                    if (navController.currentBackStackEntry?.id == entry.id) {
                                        navController.popBackStack()
                                    }
                                },
                                onEdit = {
                                    navController.navigate(SessionEditorRoute(route.id)) { launchSingleTop = true }
                                },
                                onOpenExercise = { exerciseId ->
                                    navController.navigate(ExerciseEvolutionRoute(exerciseId)) {
                                        launchSingleTop = true
                                    }
                                },
                                confirmDelete = !previousIsHistory,
                                onDeleted = { id ->
                                    if (navController.currentBackStackEntry?.id == entry.id) {
                                        if (previousIsHistory) {
                                            navController.getBackStackEntry<HistoryRoute>()
                                                .savedStateHandle[DELETE_HISTORY_SESSION_ID_KEY] = id
                                        } else {
                                            container.appScope.launch {
                                                try {
                                                    withContext(NonCancellable) { container.history.delete(id) }
                                                } catch (e: CancellationException) {
                                                    throw e
                                                } catch (e: Throwable) {
                                                    Log.e("SessionDetail", "Falha ao apagar treino", e)
                                                }
                                            }
                                        }
                                        navController.popBackStack()
                                    }
                                },
                            )
                        }
                        screen<SessionEditorRoute> { entry ->
                            val route = entry.toRoute<SessionEditorRoute>()
                            val pickedIds by entry.savedStateHandle
                                .getStateFlow<LongArray?>(HISTORY_PICKED_IDS_KEY, null)
                                .collectAsState()
                            SessionEditorScreen(
                                sessionId = route.id,
                                container = container,
                                onClose = {
                                    if (navController.currentBackStackEntry?.id == entry.id) {
                                        navController.popBackStack()
                                    }
                                },
                                onAddExercises = {
                                    navController.navigate(HistoryPickerRoute) { launchSingleTop = true }
                                },
                                pickedExerciseIds = pickedIds?.toList().orEmpty(),
                                onConsumePickedExercises = {
                                    entry.savedStateHandle[HISTORY_PICKED_IDS_KEY] = null
                                },
                            )
                        }
                        screen<HistoryPickerRoute> { entry ->
                            ExerciseListScreen(
                                container = container,
                                pick = ExercisePick.ForHistory,
                                onBack = {
                                    if (navController.currentBackStackEntry?.id == entry.id) {
                                        navController.popBackStack()
                                    }
                                },
                                onEdit = { id -> navController.navigate(ExerciseEditorRoute(id = id)) },
                                onCreate = { name -> navController.navigate(ExerciseEditorRoute(prefillName = name)) },
                                onPicked = { ids ->
                                    if (navController.currentBackStackEntry?.id == entry.id) {
                                        navController.previousBackStackEntry?.savedStateHandle?.set(
                                            HISTORY_PICKED_IDS_KEY,
                                            ids.toLongArray(),
                                        )
                                        navController.popBackStack()
                                    }
                                },
                            )
                        }
                        screen<WorkoutSessionRoute> { entry ->
                            val route = entry.toRoute<WorkoutSessionRoute>()
                            SessionScreen(
                                sessionId = route.id,
                                container = container,
                                openDiscard = route.discard,
                                onBack = {
                                    if (navController.currentBackStackEntry?.id == entry.id) {
                                        if (!navController.popBackStack()) {
                                            navController.navigate(TrainingRoute) {
                                                popUpTo<WorkoutSessionRoute> { inclusive = true }
                                                launchSingleTop = true
                                            }
                                        }
                                    }
                                },
                                onFinished = { finishedId, skipped ->
                                    if (navController.currentBackStackEntry?.id == entry.id) {
                                        navController.navigate(WorkoutSummaryRoute(finishedId, skipped)) {
                                            popUpTo<WorkoutSessionRoute> { inclusive = true }
                                        }
                                    }
                                },
                                onDiscard = {
                                    if (navController.currentBackStackEntry?.id == entry.id) {
                                        if (!navController.popBackStack()) {
                                            navController.navigate(TrainingRoute) {
                                                popUpTo<WorkoutSessionRoute> { inclusive = true }
                                                launchSingleTop = true
                                            }
                                        }
                                    }
                                },
                                onAddExercise = {
                                    if (navController.currentBackStackEntry?.id == entry.id) {
                                        navController.navigate(SessionPickerRoute(sessionId = route.id)) {
                                            launchSingleTop = true
                                        }
                                    }
                                },
                                onSwapExercise = { sessionExerciseId ->
                                    if (navController.currentBackStackEntry?.id == entry.id) {
                                        navController.navigate(
                                            SessionPickerRoute(sessionId = route.id, swapId = sessionExerciseId),
                                        ) {
                                            launchSingleTop = true
                                        }
                                    }
                                },
                            )
                        }
                        screen<WorkoutSummaryRoute> { entry ->
                            val route = entry.toRoute<WorkoutSummaryRoute>()
                            WorkoutSummaryScreen(
                                sessionId = route.id,
                                container = container,
                                skippedSets = route.skipped,
                                onDone = {
                                    if (navController.currentBackStackEntry?.id == entry.id) {
                                        if (!navController.popBackStack<TrainingRoute>(inclusive = false)) {
                                            navController.navigate(TrainingRoute) {
                                                popUpTo(navController.graph.findStartDestination().id) {
                                                    inclusive = false
                                                }
                                                launchSingleTop = true
                                            }
                                        }
                                    }
                                },
                            )
                        }
                        screen<SessionPickerRoute> { entry ->
                            val route = entry.toRoute<SessionPickerRoute>()
                            val pick = route.swapId?.let { ExercisePick.Swap(it) }
                                ?: ExercisePick.ForSession(route.sessionId)
                            ExerciseListScreen(
                                container = container,
                                pick = pick,
                                onBack = {
                                    if (navController.currentBackStackEntry?.id == entry.id) {
                                        navController.popBackStack()
                                    }
                                },
                                onEdit = { id -> navController.navigate(ExerciseEditorRoute(id = id)) },
                                onCreate = { name -> navController.navigate(ExerciseEditorRoute(prefillName = name)) },
                            )
                        }
                        screen<BodyRoute> {
                            BodyScreen(
                                container = container,
                                onBack = { navController.popBackStack() },
                                onOpenMetric = { navController.navigate(MeasurementHistoryRoute(it)) },
                                onOpenPhotos = { navController.navigate(ProgressPhotosRoute) },
                            )
                        }
                        screen<MeasurementHistoryRoute> { entry ->
                            MeasurementHistoryScreen(
                                container = container,
                                metric = entry.toRoute<MeasurementHistoryRoute>().metric,
                                onBack = { navController.popBackStack() },
                            )
                        }
                        screen<ProgressPhotosRoute> { entry ->
                            val deletedId by entry.savedStateHandle
                                .getStateFlow<Long?>(DELETE_PHOTO_ID_KEY, null)
                                .collectAsState()
                            ProgressPhotosScreen(
                                container = container,
                                onBack = { navController.popBackStack() },
                                onOpenPhoto = { id ->
                                    navController.navigate(ProgressPhotoRoute(id)) { launchSingleTop = true }
                                },
                                onCompare = { firstId, secondId ->
                                    navController.navigate(PhotoCompareRoute(firstId, secondId)) {
                                        launchSingleTop = true
                                    }
                                },
                                deletedPhotoId = deletedId,
                                onConsumeDeletedPhoto = {
                                    entry.savedStateHandle[DELETE_PHOTO_ID_KEY] = null
                                },
                            )
                        }
                        screen<ProgressPhotoRoute>(fullWidth = true) { entry ->
                            val route = entry.toRoute<ProgressPhotoRoute>()
                            ProgressPhotoScreen(
                                photoId = route.id,
                                container = container,
                                onBack = {
                                    navController.popBackStack<ProgressPhotosRoute>(inclusive = false)
                                },
                                onDeleted = { id ->
                                    navController.getBackStackEntry<ProgressPhotosRoute>()
                                        .savedStateHandle[DELETE_PHOTO_ID_KEY] = id
                                    navController.popBackStack<ProgressPhotosRoute>(inclusive = false)
                                },
                            )
                        }
                        screen<PhotoCompareRoute>(fullWidth = true) { entry ->
                            val route = entry.toRoute<PhotoCompareRoute>()
                            PhotoCompareScreen(
                                firstId = route.firstId,
                                secondId = route.secondId,
                                container = container,
                                onBack = {
                                    navController.popBackStack<ProgressPhotosRoute>(inclusive = false)
                                },
                            )
                        }
                        screen<ExercisesRoute> {
                            ExerciseListScreen(
                                container = container,
                                pick = ExercisePick.Library,
                                onBack = { navController.popBackStack() },
                                onEdit = { id -> navController.navigate(ExerciseEditorRoute(id = id)) },
                                onCreate = { name -> navController.navigate(ExerciseEditorRoute(prefillName = name)) },
                                onOpenEvolution = { id ->
                                    navController.navigate(ExerciseEvolutionRoute(id)) { launchSingleTop = true }
                                },
                            )
                        }
                        screen<ExercisePickerRoute> { entry ->
                            val route = entry.toRoute<ExercisePickerRoute>()
                            ExerciseListScreen(
                                container = container,
                                pick = ExercisePick.ForWorkout(route.workoutId),
                                onBack = { navController.popBackStack() },
                                onEdit = { id -> navController.navigate(ExerciseEditorRoute(id = id)) },
                                onCreate = { name -> navController.navigate(ExerciseEditorRoute(prefillName = name)) },
                            )
                        }
                        screen<ExerciseEditorRoute> { entry ->
                            val route = entry.toRoute<ExerciseEditorRoute>()
                            ExerciseEditorScreen(
                                id = route.id,
                                prefillName = route.prefillName,
                                container = container,
                                onClose = { navController.popBackStack() },
                            )
                        }
                        screen<WorkoutBuilderRoute> { entry ->
                            val route = entry.toRoute<WorkoutBuilderRoute>()
                            WorkoutBuilderScreen(
                                workoutId = route.id,
                                container = container,
                                onBack = { navController.popBackStack() },
                                onAddExercises = { navController.navigate(ExercisePickerRoute(route.id)) },
                                onEditExercise = { id -> navController.navigate(ExerciseEditorRoute(id = id)) },
                            )
                        }
                        screen<WorkoutTemplatesRoute> {
                            WorkoutTemplatesScreen(
                                container = container,
                                onBack = { navController.popBackStack() },
                                onCreated = { navController.popBackStack() },
                            )
                        }
                        screen<BrainRoute> {
                            BrainScreen(
                                container = container,
                                onNewNote = { navController.navigate(NoteEditorRoute()) },
                                onOpenNote = { noteId -> navController.navigate(NoteEditorRoute(id = noteId)) },
                                onNewLink = { navController.navigate(LinkEditorRoute()) },
                                onEditLink = { linkId -> navController.navigate(LinkEditorRoute(id = linkId)) },
                                onNewReminder = { navController.navigate(ReminderEditorRoute()) },
                                onEditReminder = { id -> navController.navigate(ReminderEditorRoute(id = id)) },
                                onNewDate = { navController.navigate(ImportantDateEditorRoute()) },
                                onEditDate = { id -> navController.navigate(ImportantDateEditorRoute(id = id)) },
                                onOpenList = { id -> navController.navigate(ListDetailRoute(id)) },
                            )
                        }
                        screen<ProgressRoute> {
                            ProgressScreen(container = container)
                        }
                        screen<SettingsRoute> {
                            SettingsScreen(
                                container = container,
                                onBack = { navController.popBackStack() },
                                onOpenCategories = { navController.navigate(CategoriesRoute) },
                            )
                        }
                        screen<CategoriesRoute> {
                            CategoriesScreen(
                                container = container,
                                onBack = { navController.popBackStack() },
                                onCreateNew = { navController.navigate(CategoryEditorRoute()) },
                                onEdit = { id -> navController.navigate(CategoryEditorRoute(id)) },
                            )
                        }
                        screen<CategoryEditorRoute> { entry ->
                            val route = entry.toRoute<CategoryEditorRoute>()
                            CategoryEditorScreen(
                                id = route.id,
                                container = container,
                                onClose = { navController.popBackStack() },
                            )
                        }
                        screen<CheckInRoute> { entry ->
                            val route = entry.toRoute<CheckInRoute>()
                            CheckInScreen(
                                day = LocalDate.ofEpochDay(route.epochDay),
                                container = container,
                                onClose = { navController.popBackStack() },
                                onAddNote = {
                                    navController.navigate(NoteEditorRoute(epochDay = route.epochDay)) {
                                        popUpTo<CheckInRoute> { inclusive = true }
                                    }
                                },
                            )
                        }
                        screen<NoteEditorRoute> { entry ->
                            val route = entry.toRoute<NoteEditorRoute>()
                            NoteEditorScreen(
                                id = route.id,
                                epochDay = route.epochDay,
                                container = container,
                                onOpenPhoto = { fileName ->
                                    navController.navigate(PhotoViewerRoute(fileName))
                                },
                                onClose = { navController.popBackStack() },
                            )
                        }
                        screen<PhotoViewerRoute>(fullWidth = true) { entry ->
                            val route = entry.toRoute<PhotoViewerRoute>()
                            PhotoViewerScreen(
                                fileName = route.fileName,
                                container = container,
                                onClose = { navController.popBackStack() },
                            )
                        }
                        screen<LinkEditorRoute> { entry ->
                            val route = entry.toRoute<LinkEditorRoute>()
                            LinkEditorScreen(
                                id = route.id,
                                prefillText = route.prefillText,
                                epochDay = route.epochDay,
                                container = container,
                                onClose = { navController.popBackStack() },
                            )
                        }
                        screen<ReminderEditorRoute> { entry ->
                            val route = entry.toRoute<ReminderEditorRoute>()
                            ReminderEditorScreen(
                                id = route.id,
                                epochDay = route.epochDay,
                                container = container,
                                onClose = { navController.popBackStack() },
                            )
                        }
                        screen<ImportantDateEditorRoute> { entry ->
                            val route = entry.toRoute<ImportantDateEditorRoute>()
                            ImportantDateEditorScreen(
                                id = route.id,
                                container = container,
                                onClose = {
                                    if (navController.currentBackStackEntry?.id == entry.id) {
                                        navController.popBackStack()
                                    }
                                },
                            )
                        }
                        screen<ListDetailRoute> { entry ->
                            val route = entry.toRoute<ListDetailRoute>()
                            ListDetailScreen(
                                listId = route.id,
                                container = container,
                                onClose = { navController.popBackStack() },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Barra inferior só em telas estreitas e sem o teclado aberto. */
internal fun shouldShowBottomBar(wide: Boolean, topLevelRoute: Boolean, imeVisible: Boolean): Boolean =
    !wide && topLevelRoute && !imeVisible

/** O trilho some nas mesmas rotas que escondem a barra, mas o teclado não o esconde (ele rola). */
internal fun shouldShowRail(wide: Boolean, topLevelRoute: Boolean): Boolean = wide && topLevelRoute

/** Bordas que o trilho já ocupa: barras do sistema e recorte de tela do lado dele. */
@Composable
private fun railInsets(sides: WindowInsetsSides = WindowInsetsSides.Start + WindowInsetsSides.Vertical): WindowInsets =
    WindowInsets.systemBars.union(WindowInsets.displayCutout).only(sides)

@Composable
private fun OrganizerNavigationRail(
    selectedTab: BottomTab,
    onSelect: (BottomTab) -> Unit,
) {
    val colors = MaterialTheme.organizerColors
    val pillWidth = 56.dp
    // O fundo cobre o recuo inicial (recorte de câmera, barra lateral); os ícones ficam nos RAIL_WIDTH restantes.
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val startInset = railInsets(WindowInsetsSides.Start).let { insets ->
        with(density) {
            maxOf(insets.getLeft(density, layoutDirection), insets.getRight(density, layoutDirection)).toDp()
        }
    }
    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .testTag("nav_rail")
            .fillMaxHeight()
            .width(RAIL_WIDTH + startInset),
    ) {
        Column(
            modifier = Modifier
                .windowInsetsPadding(railInsets())
                .imePadding()
                .verticalScroll(rememberScrollState())
                .selectableGroup(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Space.xs, Alignment.CenterVertically),
        ) {
            BottomTab.entries.forEach { tab ->
                val selected = tab == selectedTab
                val labelColor = if (selected) colors.ink else colors.soft
                val iconColor by animateColorAsState(
                    targetValue = if (selected) contentColorOn(colors.highlight) else colors.soft,
                    animationSpec = Motion.tween(Motion.MEDIUM),
                    label = "railIcon",
                )
                val pillColor by animateColorAsState(
                    targetValue = if (selected) colors.highlight else Color.Transparent,
                    animationSpec = Motion.tween(Motion.MEDIUM),
                    label = "railPill",
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .selectable(
                            selected = selected,
                            onClick = { onSelect(tab) },
                            role = Role.Tab,
                        )
                        .padding(vertical = Space.s),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Space.xs, Alignment.CenterVertically),
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = pillWidth, height = 32.dp)
                            .clip(CircleShape)
                            .background(pillColor),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = null,
                            tint = iconColor,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    NavigationLabel(text = stringResource(tab.labelRes), color = labelColor)
                }
            }
        }
    }
}

private val RAIL_WIDTH = 88.dp

private const val NAV_LABEL_MAX_FONT_SCALE = 1.2f

/**
 * Rótulo de uma aba. A largura da aba não cresce com a fonte, então a escala para em
 * NAV_LABEL_MAX_FONT_SCALE, igual para as cinco; as reticências cobrem o que ainda não couber.
 * O leitor de tela continua lendo o nome inteiro.
 */
@Composable
private fun NavigationLabel(text: String, color: Color) {
    val density = LocalDensity.current
    val capped = if (density.fontScale > NAV_LABEL_MAX_FONT_SCALE) {
        Density(density.density, NAV_LABEL_MAX_FONT_SCALE)
    } else {
        density
    }
    CompositionLocalProvider(LocalDensity provides capped) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Moldura de cada rota: o limite de CONTENT_MAX_WIDTH e os recuos laterais valem por destino,
 * não para o NavHost inteiro, então a transição entre uma nota e a foto não faz a nota saltar de largura.
 * A foto (fullWidth) ocupa a tela toda, sem limite nem recuo.
 */
@Composable
internal fun RouteFrame(fullWidth: Boolean, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(if (fullWidth) Modifier else Modifier.windowInsetsPadding(railInsets(WindowInsetsSides.Horizontal))),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(
            modifier = Modifier
                .testTag("nav_content")
                .fillMaxHeight()
                .widthIn(max = if (fullWidth) Dp.Infinity else CONTENT_MAX_WIDTH)
                .fillMaxWidth(),
        ) {
            content()
        }
    }
}

/** `composable` com a moldura da rota: único ponto onde o limite de largura é aplicado. */
private inline fun <reified T : Any> NavGraphBuilder.screen(
    fullWidth: Boolean = false,
    noinline content: @Composable (NavBackStackEntry) -> Unit,
) {
    composable<T> { entry -> RouteFrame(fullWidth) { content(entry) } }
}

@Composable
private fun OrganizerBottomBar(
    selectedTab: BottomTab,
    onSelect: (BottomTab) -> Unit,
) {
    val colors = MaterialTheme.organizerColors
    Surface(color = MaterialTheme.colorScheme.surface) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(railInsets(WindowInsetsSides.Horizontal))
                .navigationBarsPadding(),
        ) {
            val pillWidth = 56.dp
            val tabWidth = maxWidth / BottomTab.entries.size
            // Uma única pílula desliza entre as abas, em vez de cada aba acender a sua.
            val pillX by animateDpAsState(
                targetValue = tabWidth * selectedTab.ordinal + (tabWidth - pillWidth) / 2,
                animationSpec = Motion.tween(Motion.MEDIUM),
                label = "tabPill",
            )
            Box(
                modifier = Modifier
                    .offset(x = pillX, y = Space.s)
                    .size(width = pillWidth, height = 32.dp)
                    .clip(CircleShape)
                    .background(colors.highlight),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup(),
            ) {
            BottomTab.entries.forEach { tab ->
                val selected = tab == selectedTab
                val labelColor = if (selected) colors.ink else colors.soft
                // O ícone fica sobre o marca-texto: no tema escuro a tinta clara não teria contraste.
                val iconColor by animateColorAsState(
                    targetValue = if (selected) contentColorOn(colors.highlight) else colors.soft,
                    animationSpec = Motion.tween(Motion.MEDIUM),
                    label = "tabIcon",
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 64.dp)
                        .selectable(
                            selected = selected,
                            onClick = { onSelect(tab) },
                            role = Role.Tab,
                        )
                        .padding(vertical = Space.s),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Space.xs, Alignment.CenterVertically),
                ) {
                    Box(
                        modifier = Modifier.size(width = pillWidth, height = 32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = null,
                            tint = iconColor,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    NavigationLabel(text = stringResource(tab.labelRes), color = labelColor)
                }
            }
            }
        }
    }
}

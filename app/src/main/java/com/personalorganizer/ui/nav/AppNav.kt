package com.personalorganizer.ui.nav

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.time.LocalDate
import com.personalorganizer.ui.theme.Space

@Serializable
object TodayRoute

@Serializable
object DaysRoute

@Serializable
object BrainRoute

@Serializable
object ProgressRoute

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

private enum class BottomTab(val route: Any, val labelRes: Int) {
    TODAY(TodayRoute, R.string.tab_today),
    DAYS(DaysRoute, R.string.tab_days),
    BRAIN(BrainRoute, R.string.tab_brain),
    PROGRESS(ProgressRoute, R.string.tab_progress),
    SETTINGS(SettingsRoute, R.string.tab_settings),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppNav(
    container: AppContainer,
    pendingDeepLink: AppDeepLink? = null,
    onConsumeDeepLink: () -> Unit = {},
) {
    val settings by container.settings.settings.collectAsState(initial = null)
    val loadedSettings = settings
    if (loadedSettings == null) {
        Box(modifier = Modifier.fillMaxSize())
        return
    }

    val startDestination = remember(loadedSettings.onboardingDone) {
        if (loadedSettings.onboardingDone) TodayRoute else OnboardingRoute
    }
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination
    val showBottomBar = destination != null && (
        destination.hasRoute<TodayRoute>() ||
            destination.hasRoute<DaysRoute>() ||
            destination.hasRoute<BrainRoute>() ||
            destination.hasRoute<ProgressRoute>() ||
            destination.hasRoute<SettingsRoute>()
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
        }
        withContext(Dispatchers.Main.immediate) {
            onConsumeDeepLink()
        }
    }

    val imeVisible = WindowInsets.isImeVisible
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBottomBar && !imeVisible) {
                OrganizerBottomBar(
                    selectedTab = when {
                        destination.hasRoute<DaysRoute>() -> BottomTab.DAYS
                        destination.hasRoute<BrainRoute>() -> BottomTab.BRAIN
                        destination.hasRoute<ProgressRoute>() -> BottomTab.PROGRESS
                        destination.hasRoute<SettingsRoute>() -> BottomTab.SETTINGS
                        else -> BottomTab.TODAY
                    },
                    onSelect = { tab ->
                        navController.navigate(tab.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                )
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
        ) {
            composable<OnboardingRoute> {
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
            composable<TodayRoute> {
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
                )
            }
            composable<DaysRoute> {
                DaysScreen(
                    container = container,
                    onOpenDay = { day ->
                        navController.navigate(DayRoute(day.toEpochDay()))
                    },
                )
            }
            composable<DayRoute> { entry ->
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
                    onBack = { navController.popBackStack() },
                    extraSections = { sectionDay ->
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
            composable<BrainRoute> {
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
            composable<ProgressRoute> {
                ProgressScreen(container = container)
            }
            composable<SettingsRoute> {
                SettingsScreen(
                    container = container,
                    onBack = null,
                    onOpenCategories = { navController.navigate(CategoriesRoute) },
                )
            }
            composable<CategoriesRoute> {
                CategoriesScreen(
                    container = container,
                    onBack = { navController.popBackStack() },
                    onCreateNew = { navController.navigate(CategoryEditorRoute()) },
                    onEdit = { id -> navController.navigate(CategoryEditorRoute(id)) },
                )
            }
            composable<CategoryEditorRoute> { entry ->
                val route = entry.toRoute<CategoryEditorRoute>()
                CategoryEditorScreen(
                    id = route.id,
                    container = container,
                    onClose = { navController.popBackStack() },
                )
            }
            composable<CheckInRoute> { entry ->
                val route = entry.toRoute<CheckInRoute>()
                CheckInScreen(
                    day = LocalDate.ofEpochDay(route.epochDay),
                    container = container,
                    onClose = { navController.popBackStack() },
                )
            }
            composable<NoteEditorRoute> { entry ->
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
            composable<PhotoViewerRoute> { entry ->
                val route = entry.toRoute<PhotoViewerRoute>()
                PhotoViewerScreen(
                    fileName = route.fileName,
                    container = container,
                    onClose = { navController.popBackStack() },
                )
            }
            composable<LinkEditorRoute> { entry ->
                val route = entry.toRoute<LinkEditorRoute>()
                LinkEditorScreen(
                    id = route.id,
                    prefillText = route.prefillText,
                    epochDay = route.epochDay,
                    container = container,
                    onClose = { navController.popBackStack() },
                )
            }
            composable<ReminderEditorRoute> { entry ->
                val route = entry.toRoute<ReminderEditorRoute>()
                ReminderEditorScreen(
                    id = route.id,
                    epochDay = route.epochDay,
                    container = container,
                    onClose = { navController.popBackStack() },
                )
            }
            composable<ImportantDateEditorRoute> { entry ->
                val route = entry.toRoute<ImportantDateEditorRoute>()
                ImportantDateEditorScreen(
                    id = route.id,
                    container = container,
                    onClose = { navController.popBackStack() },
                )
            }
            composable<ListDetailRoute> { entry ->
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

@Composable
private fun OrganizerBottomBar(
    selectedTab: BottomTab,
    onSelect: (BottomTab) -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BottomTab.entries.forEach { tab ->
                    val selected = tab == selectedTab
                    val tint = if (selected) {
                        MaterialTheme.colorScheme.onBackground
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Column(
                        modifier = Modifier
                            .clickable { onSelect(tab) }
                            .padding(horizontal = Space.s, vertical = Space.xs),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        TabIcon(tab = tab, tint = tint)
                        Text(
                            text = stringResource(tab.labelRes),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            ),
                            color = tint,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TabIcon(tab: BottomTab, tint: Color) {
    Canvas(modifier = Modifier.size(20.dp)) {
        val stroke = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val w = size.width
        val h = size.height
        when (tab) {
            BottomTab.TODAY -> {
                drawCircle(color = tint, radius = w * 0.35f, center = Offset(w / 2f, h / 2f), style = stroke)
                drawLine(tint, Offset(w / 2f, h * 0.32f), Offset(w / 2f, h / 2f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w / 2f, h / 2f), Offset(w * 0.64f, h * 0.60f), stroke.width, StrokeCap.Round)
            }
            BottomTab.DAYS -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.16f, h * 0.22f),
                    size = Size(w * 0.68f, h * 0.62f),
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                    style = stroke,
                )
                drawLine(tint, Offset(w * 0.16f, h * 0.42f), Offset(w * 0.84f, h * 0.42f), stroke.width)
                drawLine(tint, Offset(w * 0.36f, h * 0.13f), Offset(w * 0.36f, h * 0.28f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.64f, h * 0.13f), Offset(w * 0.64f, h * 0.28f), stroke.width, StrokeCap.Round)
            }
            BottomTab.BRAIN -> {
                val p = Path().apply {
                    moveTo(w * 0.25f, h * 0.16f)
                    lineTo(w * 0.62f, h * 0.16f)
                    lineTo(w * 0.76f, h * 0.30f)
                    lineTo(w * 0.76f, h * 0.84f)
                    lineTo(w * 0.25f, h * 0.84f)
                    close()
                }
                drawPath(p, color = tint, style = stroke)
                drawLine(tint, Offset(w * 0.38f, h * 0.46f), Offset(w * 0.63f, h * 0.46f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.38f, h * 0.62f), Offset(w * 0.55f, h * 0.62f), stroke.width, StrokeCap.Round)
            }
            BottomTab.PROGRESS -> {
                drawLine(tint, Offset(w * 0.18f, h * 0.80f), Offset(w * 0.18f, h * 0.46f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.43f, h * 0.80f), Offset(w * 0.43f, h * 0.22f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.68f, h * 0.80f), Offset(w * 0.68f, h * 0.54f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.10f, h * 0.80f), Offset(w * 0.90f, h * 0.80f), stroke.width, StrokeCap.Round)
            }
            BottomTab.SETTINGS -> {
                val ys = listOf(0.24f, 0.50f, 0.76f)
                val xs = listOf(0.66f, 0.34f, 0.60f)
                ys.forEachIndexed { i, y ->
                    drawLine(tint, Offset(w * 0.12f, h * y), Offset(w * 0.88f, h * y), stroke.width, StrokeCap.Round)
                    drawCircle(color = tint, radius = w * 0.10f, center = Offset(w * xs[i], h * y))
                }
            }
        }
    }
}

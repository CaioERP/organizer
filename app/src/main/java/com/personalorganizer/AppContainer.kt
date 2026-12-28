package com.personalorganizer

import android.content.Context
import android.os.SystemClock
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.personalorganizer.core.ProcessRestarter
import com.personalorganizer.core.lock.AppLockController
import com.personalorganizer.core.lock.LockAuthCoordinator
import com.personalorganizer.core.lock.LockPreferences
import com.personalorganizer.core.lock.WorkoutPass
import com.personalorganizer.core.reminders.BrainReminderScheduler
import com.personalorganizer.core.reminders.NotificationHelper
import com.personalorganizer.core.reminders.ReminderChanges
import com.personalorganizer.core.reminders.ReminderScheduler
import com.personalorganizer.core.reminders.ReminderScheduling
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.core.workout.AndroidRestTimerPlatform
import com.personalorganizer.core.workout.RestAlertPlayer
import com.personalorganizer.core.workout.RestTimer
import com.personalorganizer.core.workout.RestTimerStore
import com.personalorganizer.core.workout.WorkoutRunner
import com.personalorganizer.data.backup.SafetyBackup
import com.personalorganizer.data.backup.BackupPreferences
import com.personalorganizer.data.backup.BackupService
import com.personalorganizer.data.backup.backupDataStore
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.media.WorkoutMediaStore
import com.personalorganizer.data.net.HttpLinkTitleFetcher
import com.personalorganizer.data.net.LinkTitleFetcher
import com.personalorganizer.data.photos.PhotoStore
import com.personalorganizer.data.repo.BodyRepository
import com.personalorganizer.data.repo.BrainReminderRepository
import com.personalorganizer.data.repo.BrainSearch
import com.personalorganizer.data.repo.BrainSearchSource
import com.personalorganizer.data.repo.CategoryRepository
import com.personalorganizer.data.repo.CheckInRepository
import com.personalorganizer.data.repo.DebtRepository
import com.personalorganizer.data.repo.DayMarkerSource
import com.personalorganizer.data.repo.DayOverviewRepository
import com.personalorganizer.data.repo.ExerciseRepository
import com.personalorganizer.data.repo.HistoryRepository
import com.personalorganizer.data.repo.LinkRepository
import com.personalorganizer.data.repo.ListRepository
import com.personalorganizer.data.repo.NoteRepository
import com.personalorganizer.data.repo.OnThisDayCounter
import com.personalorganizer.data.repo.OnThisDayRepository
import com.personalorganizer.data.repo.SessionRepository
import com.personalorganizer.data.repo.StreakRepository
import com.personalorganizer.data.repo.TagRepository
import com.personalorganizer.data.repo.TaskRepository
import com.personalorganizer.data.repo.WatchRepository
import com.personalorganizer.data.repo.WorkoutCheckIn
import com.personalorganizer.data.repo.WorkoutRepository
import com.personalorganizer.data.repo.brainBSearchSources
import com.personalorganizer.data.repo.brainOnThisDayCounter
import com.personalorganizer.data.repo.brainReminderMarkerSource
import com.personalorganizer.data.repo.defaultBrainSearchSources
import com.personalorganizer.data.reset.DataReset
import com.personalorganizer.data.settings.SettingsRepository
import com.personalorganizer.data.settings.settingsDataStore
import com.personalorganizer.feature.update.ResetController
import com.personalorganizer.update.HttpReleaseApi
import com.personalorganizer.update.ReleaseApi
import com.personalorganizer.update.TokenStore
import com.personalorganizer.update.UpdateInstaller
import com.personalorganizer.update.UpdateRepository
import com.personalorganizer.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import java.io.File
import java.time.Clock
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicInteger

open class AppContainer(
    context: Context,
    val clock: Clock = Clock.systemDefaultZone(),
    val zone: () -> ZoneId = { ZoneId.systemDefault() },
    val db: AppDatabase = AppDatabase.build(context),
    dataStore: DataStore<Preferences> = context.applicationContext.settingsDataStore,
    val linkTitleFetcher: LinkTitleFetcher = HttpLinkTitleFetcher(),
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    val appContext: Context = context.applicationContext
    val logicalDay: LogicalDay = LogicalDay(clock, zone)
    val settings: SettingsRepository = SettingsRepository(dataStore)
    val lockPreferences: LockPreferences = LockPreferences(dataStore)
    val appLock: AppLockController = AppLockController(elapsedRealtime = SystemClock::elapsedRealtime)
    val lockAuth: LockAuthCoordinator = LockAuthCoordinator(appLock, lockPreferences, appScope)
    val categories: CategoryRepository = CategoryRepository(db, logicalDay)
    val checkIns: CheckInRepository = CheckInRepository(db, logicalDay, categories, settings)
    val streaks: StreakRepository = StreakRepository(db, logicalDay, categories, settings)
    val tags: TagRepository = TagRepository(db)
    val brainReminders: BrainReminderRepository = BrainReminderRepository(db, logicalDay)
    val lists: ListRepository = ListRepository(db, logicalDay)
    val watchItems: WatchRepository = WatchRepository(db, tags, logicalDay)
    val debts: DebtRepository = DebtRepository(db, logicalDay)
    open val workoutMedia: WorkoutMediaStore by lazy { WorkoutMediaStore(appContext.filesDir, appContext.cacheDir) }
    open val body: BodyRepository by lazy { BodyRepository(db, workoutMedia, clock) }
    val exercises: ExerciseRepository by lazy { ExerciseRepository(db, clock, media = workoutMedia) }
    val workouts: WorkoutRepository by lazy { WorkoutRepository(db, clock, exercises) }
    val sessions: SessionRepository by lazy { SessionRepository(db, logicalDay, exercises) }
    val workoutPass: WorkoutPass by lazy {
        WorkoutPass(
            sessions = sessions,
            nowMillis = logicalDay::nowMillis,
            elapsedRealtime = SystemClock::elapsedRealtime,
            scope = appScope,
        )
    }
    val history: HistoryRepository = HistoryRepository(db, logicalDay)
    val restAlertPlayer: RestAlertPlayer by lazy {
        RestAlertPlayer(appContext, { settings.settings.first().workoutAlert }, appScope)
    }
    /** Telas do app à vista; um serviço de contagem que nasce sem nenhuma não pode contar com o som. */
    val visibleScreens = AtomicInteger()
    val restTimer: RestTimer by lazy {
        RestTimer(
            store = RestTimerStore(appContext.noBackupFilesDir),
            platform = AndroidRestTimerPlatform(appContext, restAlertPlayer),
            elapsedRealtime = SystemClock::elapsedRealtime,
            bootCount = {
                android.provider.Settings.Global.getInt(
                    appContext.contentResolver,
                    android.provider.Settings.Global.BOOT_COUNT,
                    0,
                )
            },
            onScreen = { visibleScreens.get() > 0 },
        )
    }
    val workoutRunner: WorkoutRunner by lazy { WorkoutRunner(sessions, restTimer, appScope, WorkoutCheckIn(db, checkIns, categories)) }
    val dayMarkerSources: MutableList<DayMarkerSource> = mutableListOf(
        brainReminderMarkerSource(brainReminders),
    )
    val workoutDaySources: MutableList<DayMarkerSource> = mutableListOf(
        DayMarkerSource(history::observeDaysWithWorkout),
    )
    val dayOverview: DayOverviewRepository = DayOverviewRepository(
        db = db,
        logicalDay = logicalDay,
        categories = categories,
        markerSources = { dayMarkerSources },
        workoutSources = { workoutDaySources },
    )
    val onThisDayCounters: MutableList<OnThisDayCounter> = mutableListOf(
        brainOnThisDayCounter(db),
    )
    val onThisDay: OnThisDayRepository = OnThisDayRepository(db) { onThisDayCounters }
    val photoStore: PhotoStore = PhotoStore(File(appContext.filesDir, "photos"))
    val notes: NoteRepository = NoteRepository(db, photoStore, tags, logicalDay)
    val links: LinkRepository = LinkRepository(db, tags, linkTitleFetcher, appScope, logicalDay)
    val tasks: TaskRepository = TaskRepository(db, tags, logicalDay)
    val brainSearchSources: MutableList<BrainSearchSource> =
        (defaultBrainSearchSources(notes, links, tasks) +
            brainBSearchSources(brainReminders, lists, watchItems, debts) { logicalDay.today() })
            .toMutableList()
    val brainSearch: BrainSearch = BrainSearch { brainSearchSources }
    val brainReminderScheduler: BrainReminderScheduler = BrainReminderScheduler(
        context = appContext,
        clock = clock,
        zone = zone,
        repo = brainReminders,
        settings = settings,
    )
    open val reminders: ReminderScheduling = ReminderScheduler(
        context = appContext,
        clock = clock,
        zone = zone,
        settings = settings,
        hasDailyBrainItems = { brainReminders.hasUntimedOrImportantDates() },
        onCancelBrainReminder = { brainReminderScheduler.cancel(it) },
    ).apply {
        registerExtraScheduler { brainReminderScheduler.schedule() }
        registerExtraScheduler {
            if (settings.settings.first().onboardingDone) {
                scheduleRollover()
            }
        }
    }
    val reminderChanges: ReminderChanges by lazy {
        ReminderChanges(brainReminders, reminders) { NotificationHelper.cancelBrainTimedNotification(appContext, it) }
    }
    val backupPreferences: BackupPreferences by lazy { BackupPreferences(appContext.backupDataStore) }
    val backups: BackupService by lazy {
        BackupService(
            context = appContext,
            db = db,
            prefs = backupPreferences,
            appVersion = BuildConfig.VERSION_NAME,
            clock = clock,
            zone = zone,
        )
    }
    /** Cópia de segurança completa antes de apagar dados (o próprio serviço de backup). */
    open val safetyBackup: SafetyBackup get() = backups
    val dataReset: DataReset by lazy {
        DataReset(
            db = db,
            filesDir = appContext.filesDir,
            databaseFile = appContext.getDatabasePath("organizer.db"),
            settings = settings,
            logicalDay = logicalDay,
            reminders = reminders,
            reminderChanges = reminderChanges,
            refreshWidgets = { WidgetUpdater.updateAll(appContext) },
            endWorkout = { restTimer.clear() },
        )
    }
    /** "Apagar dados e recomeçar" de Ajustes: roda no [appScope], então sobrevive à rotação e à saída da tela. */
    val resetController: ResetController by lazy {
        ResetController(
            scope = appScope,
            safetyBackup = safetyBackup,
            dataReset = dataReset,
            restart = { ProcessRestarter.restart(appContext) },
        )
    }
    val tokenStore: TokenStore = TokenStore(appContext)
    val releaseApi: ReleaseApi = HttpReleaseApi()
    val updates: UpdateRepository = UpdateRepository(
        api = releaseApi,
        tokens = tokenStore,
        settings = settings,
        clock = clock,
        currentVersion = BuildConfig.VERSION_NAME,
        repo = BuildConfig.UPDATE_REPO,
    )
    val updateInstaller: UpdateInstaller by lazy {
        UpdateInstaller(
            context = appContext,
            tokens = tokenStore,
        )
    }
}

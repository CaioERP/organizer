package com.personalorganizer.ui.common

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.Lifecycle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.AppContainer
import com.personalorganizer.core.reminders.NotificationHelper
import com.personalorganizer.core.reminders.ReminderScheduling
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.reminders.Repeat
import com.personalorganizer.feature.brain.BrainScreen
import com.personalorganizer.feature.today.TodayScreen
import com.personalorganizer.ui.theme.OrganizerTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.time.Clock
import java.util.concurrent.TimeUnit
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Quando a ação que espera o prazo do Desfazer é gravada: no fim do prazo que a acessibilidade do
 * sistema recomenda, ou antes, se o app para (ON_STOP) ou a tela sai de cena.
 */
@RunWith(RobolectricTestRunner::class)
class PendingFlushOnStopTest {
    private val composeRule = createAndroidComposeRule<ComponentActivity>()
    private val tempFolder = TemporaryFolder()

    private val cleanup = object : ExternalResource() {
        override fun after() {
            if (::db.isInitialized) db.close()
            if (::dsScope.isInitialized) dsScope.cancel()
        }
    }

    @get:Rule
    val ruleChain: RuleChain = RuleChain.outerRule(tempFolder).around(cleanup).around(composeRule)

    private val sp = ZoneId.of("America/Sao_Paulo")
    private val today = LocalDate.of(2026, 12, 19)
    private lateinit var db: AppDatabase
    private lateinit var dsScope: CoroutineScope
    private lateinit var container: AppContainer

    /** Cada gravação de um lembrete cancela o alarme dele uma vez: serve de contador de gravações. */
    private val commits = CopyOnWriteArrayList<Long>()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        dsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStore = PreferenceDataStoreFactory.create(
            scope = dsScope,
            produceFile = { File(tempFolder.newFolder(), "flush_test.preferences_pb") },
        )
        val scheduler = object : ReminderScheduling {
            override suspend fun rescheduleAll() = Unit
            override fun canScheduleExact() = true
            override fun registerExtraScheduler(block: suspend () -> Unit) = Unit
            override fun cancelBrainReminder(id: Long) {
                commits += id
            }
        }
        container = object : AppContainer(
            context = context,
            clock = Clock.fixed(LocalDateTime.of(2026, 12, 19, 12, 0).atZone(sp).toInstant(), sp),
            zone = { sp },
            db = db,
            dataStore = dataStore,
        ) {
            override val reminders: ReminderScheduling = scheduler
        }
    }

    private fun addReminder(): Long = runBlocking {
        container.brainReminders.saveReminder(null, "Tomar remédio", null, Repeat.DAILY, today, null)
    }

    private val notificationManager
        get() = ApplicationProvider.getApplicationContext<Context>()
            .getSystemService(NotificationManager::class.java)

    private fun shownNotifications(): Int = shadowOf(notificationManager).allNotifications.size

    private fun postNotification(id: Long) {
        val context = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        NotificationHelper.showBrainTimedReminder(context, runBlocking { container.brainReminders.getReminder(id) }!!)
        assertEquals(1, shownNotifications())
    }

    private fun logs() = runBlocking { container.brainReminders.observeLogsOn(today).first() }

    private fun waitForText(text: String) {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
    }

    private val accessibility = FakeAccessibilityManager(timeoutMillis = 5_000L)
    private var screenVisible by mutableStateOf(true)

    private fun setScreen(content: @Composable () -> Unit) {
        composeRule.setContent {
            CompositionLocalProvider(LocalAccessibilityManager provides accessibility) {
                OrganizerTheme(ThemeMode.LIGHT) { if (screenVisible) content() }
            }
        }
    }

    private fun completeReminderInToday() {
        setScreen { TodayScreen(container = container, onOpenCheckIn = {}, onOpenCategories = {}) }
        waitForText("Tomar remédio")
        // Só muda depois de a tela estar montada: o prazo é lido na hora da ação.
        accessibility.timeoutMillis = 30_000L
        composeRule.onNodeWithText("Tomar remédio").performClick()
    }

    private fun swipeReminderInBrain(toDelete: Boolean = false) {
        setScreen {
            BrainScreen(container = container, onNewNote = {}, onOpenNote = {}, onNewLink = {}, onEditLink = {})
        }
        waitForText("Lembretes")
        composeRule.onNodeWithText("Lembretes").performClick()
        waitForText("Tomar remédio")
        accessibility.timeoutMillis = 30_000L
        composeRule.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions) and
                hasAnyDescendant(hasText("Tomar remédio")),
        )[0].performTouchInput { if (toDelete) swipeLeft() else swipeRight() }
    }

    private fun advance(seconds: Long) {
        composeRule.mainClock.advanceTimeBy(seconds * 1_000)
        ShadowLooper.idleMainLooper(seconds, TimeUnit.SECONDS)
        composeRule.waitForIdle()
    }

    private fun assertWindowOfThirtySeconds() {
        waitForText("Desfazer")
        advance(20)
        composeRule.onNodeWithText("Desfazer").assertExists()
        Thread.sleep(300)
        assertEquals(emptyList(), logs(), "nada é gravado enquanto o botão está na tela")
        // Base de 5 s, com texto e controle, sem ícone. (O SnackbarHost também consulta, pelo prazo dele.)
        assertTrue(listOf<Any>(5_000L, false, true, true) in accessibility.queries)

        advance(11)
        composeRule.onNodeWithText("Desfazer").assertDoesNotExist()
        composeRule.waitUntil(timeoutMillis = 3_000) { logs().isNotEmpty() }
    }

    private fun stopAndAssertWrittenOnce(id: Long) {
        waitForText("Desfazer")
        assertEquals(emptyList(), logs(), "nada é gravado antes do prazo")

        composeRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        composeRule.waitUntil(timeoutMillis = 3_000) { logs().isNotEmpty() }

        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        composeRule.waitForIdle()
        // O Desfazer já não teria efeito, então o snackbar não pode continuar oferecendo.
        composeRule.onNodeWithText("Desfazer").assertDoesNotExist()

        // O prazo original vence e depois a tela é destruída: nenhum dos dois grava de novo.
        ShadowLooper.idleMainLooper(10, TimeUnit.SECONDS)
        composeRule.mainClock.advanceTimeBy(10_000)
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.DESTROYED)
        ShadowLooper.idleMainLooper(10, TimeUnit.SECONDS)
        Thread.sleep(300)

        assertEquals(listOf(id), commits.toList())
        assertEquals(1, logs().size)
        assertEquals(
            today.plusDays(1).toEpochDay(),
            runBlocking { container.brainReminders.getReminder(id) }!!.nextDueEpochDay,
        )
    }

    @Test
    fun today_stoppingTheAppWritesThePendingCompletion() {
        val id = addReminder()
        completeReminderInToday()

        stopAndAssertWrittenOnce(id)
    }

    @Test
    fun brain_stoppingTheAppWritesThePendingCompletion() {
        val id = addReminder()
        swipeReminderInBrain()

        stopAndAssertWrittenOnce(id)
    }

    @Test
    fun today_doneOnStop_clearsThePostedNotification() {
        postNotification(addReminder())
        completeReminderInToday()
        waitForText("Desfazer")

        composeRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        composeRule.waitUntil(timeoutMillis = 3_000) { logs().isNotEmpty() }
        composeRule.waitUntil(timeoutMillis = 3_000) { shownNotifications() == 0 }

        assertEquals(0, shownNotifications())
    }

    @Test
    fun brain_deleteOnStop_clearsThePostedNotification() {
        val id = addReminder()
        postNotification(id)
        swipeReminderInBrain(toDelete = true)
        waitForText("Desfazer")

        composeRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        composeRule.waitUntil(timeoutMillis = 3_000) {
            runBlocking { container.brainReminders.getReminder(id) } == null
        }
        composeRule.waitUntil(timeoutMillis = 3_000) { shownNotifications() == 0 }

        assertEquals(0, shownNotifications())
    }

    @Test
    fun today_undoWindowFollowsTheAccessibilityTimeout() {
        addReminder()
        completeReminderInToday()

        assertWindowOfThirtySeconds()
    }

    @Test
    fun brain_undoWindowFollowsTheAccessibilityTimeout() {
        addReminder()
        swipeReminderInBrain()

        assertWindowOfThirtySeconds()
    }

    /** O snackbar morre com a tela (troca de aba): sem o botão, não há por que esperar o prazo. */
    @Test
    fun today_leavingTheScreenWritesThePendingCompletion() {
        addReminder()
        completeReminderInToday()
        waitForText("Desfazer")

        screenVisible = false
        composeRule.waitForIdle()

        composeRule.waitUntil(timeoutMillis = 3_000) { logs().isNotEmpty() }
    }

    @Test
    fun brain_leavingTheScreenWritesThePendingCompletion() {
        addReminder()
        swipeReminderInBrain()
        waitForText("Desfazer")

        screenVisible = false
        composeRule.waitForIdle()

        composeRule.waitUntil(timeoutMillis = 3_000) { logs().isNotEmpty() }
    }
}

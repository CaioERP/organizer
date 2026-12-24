package com.personalorganizer.ui.common

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.Lifecycle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.AppContainer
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
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.time.Clock
import java.util.concurrent.TimeUnit
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertEquals

/**
 * Sair do app (ON_STOP) grava na hora a ação que esperava o prazo do Desfazer: o processo pode morrer
 * em segundo plano antes de o prazo acabar.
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

    private fun logs() = runBlocking { container.brainReminders.observeLogsOn(today).first() }

    private fun waitForText(text: String) {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
    }

    private fun setScreen(content: @Composable () -> Unit) {
        composeRule.setContent { OrganizerTheme(ThemeMode.LIGHT) { content() } }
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
        setScreen { TodayScreen(container = container, onOpenCheckIn = {}, onOpenCategories = {}) }
        waitForText("Tomar remédio")

        composeRule.onNodeWithText("Tomar remédio").performClick()

        stopAndAssertWrittenOnce(id)
    }

    @Test
    fun brain_stoppingTheAppWritesThePendingCompletion() {
        val id = addReminder()
        setScreen {
            BrainScreen(container = container, onNewNote = {}, onOpenNote = {}, onNewLink = {}, onEditLink = {})
        }
        waitForText("Lembretes")
        composeRule.onNodeWithText("Lembretes").performClick()
        waitForText("Tomar remédio")

        composeRule.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions) and
                hasAnyDescendant(hasText("Tomar remédio")),
        )[0].performTouchInput { swipeRight() }

        stopAndAssertWrittenOnce(id)
    }
}

package com.personalorganizer.feature.brain.reminders

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.AppContainer
import com.personalorganizer.core.reminders.ReminderScheduling
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.testing.CloseAfterUiRule
import com.personalorganizer.testing.waitForText
import com.personalorganizer.testing.waitUntilIdle
import com.personalorganizer.ui.theme.OrganizerTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp")
class ImportantDateEditorPersistTest {
    @get:Rule(order = 0)
    val closeAfterUi = CloseAfterUiRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    @get:Rule(order = 2)
    val tempFolder = TemporaryFolder()

    private val events = CopyOnWriteArrayList<String>()
    private val rescheduleCount = AtomicInteger(0)
    private var rescheduleError: Throwable? = null
    private var rescheduleGate: CompletableDeferred<Unit>? = null

    private fun container(): AppContainer {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = closeAfterUi.register(
            Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build(),
        )
        val dsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        closeAfterUi.onClose { dsScope.cancel() }
        val scheduler = object : ReminderScheduling {
            override suspend fun rescheduleAll() {
                rescheduleGate?.await()
                val countNow = db.importantDates().getAll().size
                events += "reschedule($countNow)"
                rescheduleCount.incrementAndGet()
                rescheduleError?.let { throw it }
            }

            override fun canScheduleExact() = true
            override fun registerExtraScheduler(block: suspend () -> Unit) = Unit
            override fun cancelBrainReminder(id: Long) = Unit
        }
        return object : AppContainer(
            context = context,
            db = db,
            dataStore = PreferenceDataStoreFactory.create(
                scope = dsScope,
                produceFile = { File(tempFolder.newFolder(), "dates.preferences_pb") },
            ),
        ) {
            override val reminders: ReminderScheduling = scheduler
        }
    }

    @Test
    fun save_leavingCompositionImmediately_stillPersistsAndReschedules() {
        val container = container()
        val gate = CompletableDeferred<Unit>()
        rescheduleGate = gate
        var visible by mutableStateOf(true)
        var closed = false
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                if (visible) {
                    ImportantDateEditorScreen(id = null, container = container) {
                        events += "close"
                        closed = true
                    }
                }
            }
        }
        composeRule.onAllNodes(hasSetTextAction())[0].performTextInput("Aniversário da Ana")
        composeRule.onNodeWithText("Salvar").performClick()

        // Remove a tela da composição e espera o dispose enquanto o reagendamento aguarda.
        composeRule.runOnUiThread { visible = false }
        composeRule.waitForIdle()
        gate.complete(Unit)

        composeRule.waitUntilIdle {
            runBlocking { container.db.importantDates().getAll() }.isNotEmpty() && rescheduleCount.get() == 1
        }
        composeRule.waitForIdle()

        val saved = runBlocking { container.db.importantDates().getAll() }
        assertEquals(1, saved.size)
        assertEquals("Aniversário da Ana", saved.single().title)
        assertFalse(closed)
        assertEquals(listOf("reschedule(1)"), events.toList())
    }

    @Test
    fun delete_leavingCompositionImmediately_stillDeletesAndReschedules() {
        val container = container()
        val id = runBlocking {
            container.brainReminders.saveDate(
                id = null,
                title = "Formaturas",
                month = 12,
                day = 20,
                year = 2026,
                note = null,
                alertDaysBefore = setOf(0, 3),
            )
        }
        val gate = CompletableDeferred<Unit>()
        rescheduleGate = gate
        var visible by mutableStateOf(true)
        var closed = false
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                if (visible) {
                    ImportantDateEditorScreen(id = id, container = container) {
                        events += "close"
                        closed = true
                    }
                }
            }
        }
        composeRule.waitForText("Formaturas")
        composeRule.onNodeWithText("Apagar").performClick()
        composeRule.onNode(hasText("Apagar") and hasAnyAncestor(isDialog())).performClick()

        composeRule.runOnUiThread { visible = false }
        composeRule.waitForIdle()
        gate.complete(Unit)

        composeRule.waitUntilIdle {
            runBlocking { container.db.importantDates().getAll() }.isEmpty() && rescheduleCount.get() == 1
        }
        composeRule.waitForIdle()

        assertFalse(closed)
        assertEquals(listOf("reschedule(0)"), events.toList())
    }

    @Test
    fun save_doubleTap_savesOnlyOnce() {
        val container = container()
        var closedCount = 0
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ImportantDateEditorScreen(id = null, container = container) {
                    closedCount++
                }
            }
        }
        composeRule.onAllNodes(hasSetTextAction())[0].performTextInput("Aniversário da Ana")
        val saveNode = composeRule.onNodeWithText("Salvar").fetchSemanticsNode()

        composeRule.runOnUiThread {
            saveNode.config[SemanticsActions.OnClick].action?.invoke()
            saveNode.config[SemanticsActions.OnClick].action?.invoke()
        }

        composeRule.waitUntilIdle { closedCount > 0 }
        composeRule.waitForIdle()

        assertEquals(1, runBlocking { container.db.importantDates().getAll() }.size)
        assertEquals(1, rescheduleCount.get())
        assertEquals(1, closedCount)
    }

    @Test
    fun delete_doubleTap_deletesOnlyOnce() {
        val container = container()
        val id = runBlocking {
            container.brainReminders.saveDate(
                id = null,
                title = "Formaturas",
                month = 12,
                day = 20,
                year = 2026,
                note = null,
                alertDaysBefore = setOf(0, 3),
            )
        }
        var closedCount = 0
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ImportantDateEditorScreen(id = id, container = container) {
                    closedCount++
                }
            }
        }
        composeRule.waitForText("Formaturas")
        composeRule.onNodeWithText("Apagar").performClick()
        val confirmNode = composeRule.onNode(hasText("Apagar") and hasAnyAncestor(isDialog())).fetchSemanticsNode()

        composeRule.runOnUiThread {
            confirmNode.config[SemanticsActions.OnClick].action?.invoke()
            confirmNode.config[SemanticsActions.OnClick].action?.invoke()
        }

        composeRule.waitUntilIdle { closedCount > 0 }
        composeRule.waitForIdle()

        assertTrue(runBlocking { container.db.importantDates().getAll() }.isEmpty())
        assertEquals(1, rescheduleCount.get())
        assertEquals(1, closedCount)
    }

    @Test
    fun save_failure_keepsScreenOpenWithTypedInput_andRetryDoesNotDuplicate() {
        val container = container()
        rescheduleError = IllegalStateException("falha simulada")
        var closedCount = 0
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ImportantDateEditorScreen(id = null, container = container) {
                    closedCount++
                }
            }
        }
        composeRule.onAllNodes(hasSetTextAction())[0].performTextInput("Aniversário da Ana")
        composeRule.onNodeWithText("Salvar").performClick()

        composeRule.waitUntil(5_000) {
            runCatching { composeRule.onNodeWithText("Salvar").assertIsEnabled() }.isSuccess
        }
        assertEquals(0, closedCount)
        composeRule.onNodeWithText("Aniversário da Ana").assertExists()
        composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)).assertExists()

        // Repete após o reagendamento voltar ao normal: atualiza o mesmo registro sem duplicar.
        rescheduleError = null
        composeRule.onNodeWithText("Salvar").performClick()

        composeRule.waitUntilIdle { closedCount == 1 }
        val saved = runBlocking { container.db.importantDates().getAll() }
        assertEquals(1, saved.size)
        assertEquals("Aniversário da Ana", saved.single().title)
    }

    @Test
    fun save_dbFailure_showsErrorAndRetrySavesOnce() {
        val container = container()
        container.db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_insert BEFORE INSERT ON important_dates BEGIN SELECT RAISE(ABORT, 'db_fail'); END;",
        )
        var closed = false
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ImportantDateEditorScreen(id = null, container = container) {
                    closed = true
                }
            }
        }
        composeRule.onAllNodes(hasSetTextAction())[0].performTextInput("Aniversário da Ana")
        composeRule.onNodeWithText("Salvar").performClick()

        composeRule.waitUntil(5_000) {
            runCatching { composeRule.onNodeWithText("Salvar").assertIsEnabled() }.isSuccess
        }
        assertFalse(closed)
        composeRule.onNodeWithText("Aniversário da Ana").assertExists()
        composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)).assertExists()
        assertTrue(runBlocking { container.db.importantDates().getAll() }.isEmpty())

        container.db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_insert;")
        composeRule.onNodeWithText("Salvar").performClick()

        composeRule.waitUntilIdle { closed }
        assertEquals(1, runBlocking { container.db.importantDates().getAll() }.size)
    }

    @Test
    fun delete_rescheduleFailure_closesAfterRowRemoved() {
        val container = container()
        val id = runBlocking {
            container.brainReminders.saveDate(
                id = null,
                title = "Formaturas",
                month = 12,
                day = 20,
                year = 2026,
                note = null,
                alertDaysBefore = setOf(0, 3),
            )
        }
        rescheduleError = IllegalStateException("falha simulada")
        var closed = false
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ImportantDateEditorScreen(id = id, container = container) {
                    closed = true
                }
            }
        }
        composeRule.waitForText("Formaturas")
        composeRule.onNodeWithText("Apagar").performClick()
        composeRule.onNode(hasText("Apagar") and hasAnyAncestor(isDialog())).performClick()

        composeRule.waitUntilIdle { closed }
        assertTrue(runBlocking { container.db.importantDates().getAll() }.isEmpty())
    }

    @Test
    fun delete_dbFailure_keepsScreenOpenShowsErrorAndRetryDeletes() {
        val container = container()
        val id = runBlocking {
            container.brainReminders.saveDate(
                id = null,
                title = "Formaturas",
                month = 12,
                day = 20,
                year = 2026,
                note = null,
                alertDaysBefore = setOf(0, 3),
            )
        }
        container.db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_delete BEFORE DELETE ON important_dates BEGIN SELECT RAISE(ABORT, 'db_fail'); END;",
        )
        var closed = false
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ImportantDateEditorScreen(id = id, container = container) {
                    closed = true
                }
            }
        }
        composeRule.waitForText("Formaturas")
        composeRule.onNodeWithText("Apagar").performClick()
        composeRule.onNode(hasText("Apagar") and hasAnyAncestor(isDialog())).performClick()

        composeRule.waitUntil(5_000) {
            runCatching { composeRule.onNodeWithText("Salvar").assertIsEnabled() }.isSuccess
        }
        assertFalse(closed)
        composeRule.onNodeWithText("Formaturas").assertExists()
        composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)).assertExists()
        assertEquals(1, runBlocking { container.db.importantDates().getAll() }.size)

        container.db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_delete;")
        composeRule.onNodeWithText("Apagar").performClick()
        composeRule.onNode(hasText("Apagar") and hasAnyAncestor(isDialog())).performClick()

        composeRule.waitUntilIdle { closed }
        assertTrue(runBlocking { container.db.importantDates().getAll() }.isEmpty())
    }

    @Test
    fun save_recreatedMidSave_keepsSaveDisabledDoesNotDuplicateAndClosesAfterCompletion() {
        val container = container()
        val gate = CompletableDeferred<Unit>()
        rescheduleGate = gate
        val restoration = StateRestorationTester(composeRule)
        var closedCount = 0
        restoration.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ImportantDateEditorScreen(id = null, container = container) {
                    closedCount++
                }
            }
        }
        composeRule.onAllNodes(hasSetTextAction())[0].performTextInput("Aniversário da Ana")
        composeRule.onNodeWithText("Salvar").performClick()
        composeRule.waitUntil(5_000) {
            runBlocking { container.db.importantDates().getAll() }.isNotEmpty()
        }

        // Simula recriação da tela (ex.: rotação) enquanto o reagendamento ainda está em curso.
        restoration.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText("Aniversário da Ana").assertExists()
        composeRule.onNodeWithText("Salvar").assertIsNotEnabled()

        gate.complete(Unit)
        composeRule.waitUntilIdle { closedCount == 1 && rescheduleCount.get() == 1 }
        assertEquals(1, runBlocking { container.db.importantDates().getAll() }.size)
        assertEquals(1, closedCount)
    }

    @Test
    fun save_recreatedMidSaveAndRescheduleFails_showsErrorAndRetryDoesNotDuplicate() {
        val container = container()
        val gate = CompletableDeferred<Unit>()
        rescheduleGate = gate
        rescheduleError = IllegalStateException("falha simulada")
        val restoration = StateRestorationTester(composeRule)
        var closedCount = 0
        restoration.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ImportantDateEditorScreen(id = null, container = container) {
                    closedCount++
                }
            }
        }
        composeRule.onAllNodes(hasSetTextAction())[0].performTextInput("Aniversário da Ana")
        composeRule.onNodeWithText("Salvar").performClick()
        composeRule.waitUntil(5_000) {
            runBlocking { container.db.importantDates().getAll() }.isNotEmpty()
        }

        restoration.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithText("Salvar").assertIsNotEnabled()

        gate.complete(Unit)
        composeRule.waitUntil(5_000) {
            runCatching { composeRule.onNodeWithText("Salvar").assertIsEnabled() }.isSuccess
        }
        assertEquals(0, closedCount)
        composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)).assertExists()

        rescheduleGate = null
        rescheduleError = null
        composeRule.onNodeWithText("Salvar").performClick()
        composeRule.waitUntilIdle { closedCount == 1 }

        val saved = runBlocking { container.db.importantDates().getAll() }
        assertEquals(1, saved.size)
        assertEquals(1, closedCount)
    }
}

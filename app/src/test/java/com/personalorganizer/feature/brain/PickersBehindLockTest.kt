package com.personalorganizer.feature.brain

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.AppContainer
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.DebtEntity
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.debts.DebtDirection
import com.personalorganizer.feature.brain.debts.DebtEditorSheet
import com.personalorganizer.feature.brain.reminders.ReminderEditorScreen
import com.personalorganizer.testing.CloseAfterUiRule
import com.personalorganizer.testing.waitUntilIdle
import com.personalorganizer.ui.lock.LockGate
import com.personalorganizer.ui.theme.OrganizerTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.TimeZone
import kotlin.test.assertEquals

private val DAY = LocalDate.of(2026, 12, 19)
private val ZONE = ZoneId.of("America/Sao_Paulo")

/**
 * Os seletores de data e hora precisam ser parte da composição: os da plataforma são janelas próprias, que
 * continuavam na tela com o app bloqueado.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp")
class PickersBehindLockTest {
    @get:Rule(order = 0)
    val closeAfterUi = CloseAfterUiRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    @get:Rule(order = 2)
    val tempFolder = TemporaryFolder()

    private lateinit var previousZone: TimeZone

    /** Fuso negativo: é onde converter a meia-noite UTC do seletor no fuso local perderia um dia. */
    @Before
    fun useNegativeZone() {
        previousZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone(ZONE))
    }

    @After
    fun restoreZone() {
        TimeZone.setDefault(previousZone)
    }

    private fun container(): AppContainer {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = closeAfterUi.register(
            Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build(),
        )
        val dsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        closeAfterUi.onClose { dsScope.cancel() }
        return AppContainer(
            context = context,
            clock = Clock.fixed(LocalDateTime.of(2026, 12, 19, 12, 0).atZone(ZONE).toInstant(), ZONE),
            zone = { ZONE },
            db = db,
            dataStore = PreferenceDataStoreFactory.create(
                scope = dsScope,
                produceFile = { File(tempFolder.newFolder(), "pickers.preferences_pb") },
            ),
        )
    }

    private fun inDialog(text: String) = composeRule.onNode(hasText(text) and hasAnyAncestor(isDialog()))

    /** O dia na grade do seletor; a descrição dele é a data por extenso. */
    private fun pickDay(description: String) {
        composeRule.onNode(hasText(description, substring = true)).performClick()
        composeRule.waitForIdle()
    }

    private var savedDay: LocalDate? = null

    private fun debtSheet(editing: DebtEntity? = null): @androidx.compose.runtime.Composable () -> Unit = {
        DebtEditorSheet(
            editingDebt = editing,
            knownPeople = emptyList(),
            today = DAY,
            onDismiss = {},
            onSave = { _, _, _, _, _, day -> savedDay = day },
        )
    }

    private fun fillDebt() {
        composeRule.onAllNodes(hasSetTextAction())[0].performTextInput("Ana")
        composeRule.onAllNodes(hasSetTextAction())[1].performTextInput("50,00")
    }

    private fun saveDebt() {
        composeRule.onNodeWithText("Salvar").performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun debt_savesTheDayChosenInThePicker() {
        composeRule.setContent { OrganizerTheme(ThemeMode.LIGHT) { debtSheet()() } }
        fillDebt()

        composeRule.onNodeWithText("19/12/2026").performClick()
        pickDay("December 5, 2026")
        composeRule.onNodeWithText("OK").performClick()

        composeRule.onNodeWithText("05/12/2026").assertExists()
        saveDebt()
        assertEquals(LocalDate.of(2026, 12, 5), savedDay)
    }

    @Test
    fun debt_confirmingWithoutChoosingKeepsTheDayInANegativeZone() {
        val debt = DebtEntity(
            id = 1L,
            direction = DebtDirection.OWED_TO_ME,
            person = "Ana",
            personKey = "ana",
            amountCents = 5_000L,
            description = null,
            epochDay = LocalDate.of(2026, 3, 1).toEpochDay(),
            paidEpochDay = null,
        )
        composeRule.setContent { OrganizerTheme(ThemeMode.LIGHT) { debtSheet(debt)() } }

        composeRule.onNodeWithText("01/03/2026").performClick()
        composeRule.onNodeWithText("OK").performClick()
        saveDebt()

        assertEquals(LocalDate.of(2026, 3, 1), savedDay)
    }

    @Test
    fun debt_cancellingThePickerKeepsTheDay() {
        composeRule.setContent { OrganizerTheme(ThemeMode.LIGHT) { debtSheet()() } }

        composeRule.onNodeWithText("19/12/2026").performClick()
        pickDay("December 5, 2026")
        inDialog("Cancelar").performClick()

        composeRule.onNodeWithText("19/12/2026").assertExists()
        composeRule.onNodeWithText("OK").assertDoesNotExist()
    }

    @Test
    fun debt_coveringRemovesThePickerAndUncoveringBringsBackTheChoice() {
        var covered by mutableStateOf(false)
        composeRule.setContent { OrganizerTheme(ThemeMode.LIGHT) { LockGate(covered) { debtSheet()() } } }
        fillDebt()
        composeRule.onNodeWithText("19/12/2026").performClick()
        pickDay("December 5, 2026")

        covered = true
        composeRule.waitForIdle()
        composeRule.onNodeWithText("OK").assertDoesNotExist()
        composeRule.onNode(isDialog()).assertDoesNotExist()

        covered = false
        composeRule.waitForIdle()
        composeRule.onNodeWithText("OK").performClick()
        saveDebt()
        assertEquals(LocalDate.of(2026, 12, 5), savedDay)
    }

    @Test
    fun debt_openPickerAndChoiceSurviveRotation() {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent { OrganizerTheme(ThemeMode.LIGHT) { debtSheet()() } }
        fillDebt()
        composeRule.onNodeWithText("19/12/2026").performClick()
        pickDay("December 5, 2026")

        restoration.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText("OK").performClick()
        saveDebt()
        assertEquals(LocalDate.of(2026, 12, 5), savedDay)
    }

    private fun reminderEditor(container: AppContainer, onClose: () -> Unit = {}): @androidx.compose.runtime.Composable () -> Unit = {
        ReminderEditorScreen(id = null, epochDay = DAY.toEpochDay(), container = container, onClose = onClose)
    }

    private fun setTimeInput(hour: String, minute: String) {
        composeRule.onNode(hasText("Hora") and hasSetTextAction() and hasAnyAncestor(isDialog()))
            .performTextReplacement(hour)
        composeRule.onNode(hasText("Minuto") and hasSetTextAction() and hasAnyAncestor(isDialog()))
            .performTextReplacement(minute)
    }

    @Test
    fun reminder_savesTheDateAndTimeChosenInThePickers() {
        val container = container()
        var closed = false
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) { reminderEditor(container) { closed = true }() }
        }
        composeRule.onAllNodes(hasSetTextAction())[0].performTextInput("Regar as plantas")

        composeRule.onNodeWithText("19/12/2026").performClick()
        pickDay("December 24, 2026")
        composeRule.onNodeWithText("OK").performClick()

        composeRule.onNodeWithText("Horário (opcional)").performClick()
        setTimeInput("14", "37")
        inDialog("Salvar").performClick()
        composeRule.onNodeWithText("14:37").assertExists()

        composeRule.onNodeWithText("Salvar").performClick()
        composeRule.waitUntilIdle { closed }

        val saved = runBlocking { container.db.brainReminders().getAll() }.single()
        assertEquals(LocalDate.of(2026, 12, 24).toEpochDay(), saved.anchorEpochDay)
        assertEquals(14 * 60 + 37, saved.minuteOfDay)
    }

    @Test
    fun reminder_coveringRemovesBothPickersAndTheDraftStays() {
        val container = container()
        var covered by mutableStateOf(false)
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) { LockGate(covered) { reminderEditor(container)() } }
        }
        composeRule.onAllNodes(hasSetTextAction())[0].performTextInput("Regar as plantas")

        for (opener in listOf("19/12/2026", "Horário (opcional)")) {
            composeRule.onNodeWithText(opener).performClick()
            composeRule.onNode(isDialog()).assertExists()

            covered = true
            composeRule.waitForIdle()
            composeRule.onNode(isDialog()).assertDoesNotExist()

            covered = false
            composeRule.waitForIdle()
            composeRule.onNode(isDialog()).assertExists()
            inDialog("Cancelar").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Regar as plantas").assertExists()
        }
    }

    @Test
    fun reminder_openDatePickerAndChoiceSurviveRotation() {
        val container = container()
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent { OrganizerTheme(ThemeMode.LIGHT) { reminderEditor(container)() } }
        composeRule.onNodeWithText("19/12/2026").performClick()
        pickDay("December 24, 2026")

        restoration.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText("OK").performClick()
        composeRule.onNodeWithText("24/12/2026").assertExists()
    }

    @Test
    fun reminder_openTimePickerAndChoiceSurviveRotation() {
        val container = container()
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent { OrganizerTheme(ThemeMode.LIGHT) { reminderEditor(container)() } }
        composeRule.onNodeWithText("Horário (opcional)").performClick()
        setTimeInput("14", "37")

        restoration.emulateSavedInstanceStateRestore()

        inDialog("Salvar").performClick()
        composeRule.onNodeWithText("14:37").assertExists()
    }

    @Test
    fun reminder_coveringTimePickerKeepsTypedChoiceWhenUncovered() {
        val container = container()
        var covered by mutableStateOf(false)
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) { LockGate(covered) { reminderEditor(container)() } }
        }
        composeRule.onNodeWithText("Horário (opcional)").performClick()
        setTimeInput("14", "37")
        composeRule.onNode(hasText("Minuto") and hasSetTextAction() and hasAnyAncestor(isDialog()))
            .assert(hasText("37"))

        covered = true
        composeRule.waitForIdle()
        composeRule.onNode(isDialog()).assertDoesNotExist()

        covered = false
        composeRule.waitForIdle()
        composeRule.onNode(hasText("Hora") and hasSetTextAction() and hasAnyAncestor(isDialog()))
            .assert(hasText("14"))
        composeRule.onNode(hasText("Minuto") and hasSetTextAction() and hasAnyAncestor(isDialog()))
            .assert(hasText("37"))
        inDialog("Salvar").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("14:37").assertExists()
    }
}

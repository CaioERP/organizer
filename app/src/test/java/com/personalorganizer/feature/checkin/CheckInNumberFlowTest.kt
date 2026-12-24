package com.personalorganizer.feature.checkin

import com.personalorganizer.testing.CloseAfterUiRule
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.repo.CategoryRepository
import com.personalorganizer.data.repo.CheckInRepository
import com.personalorganizer.data.settings.SettingsRepository
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.model.AnswerValue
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
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Fluxo real (tela + ViewModel + Room) da pergunta de número: digitar, apagar, digitar de novo e pular. */
@RunWith(RobolectricTestRunner::class)
class CheckInNumberFlowTest {
    @get:Rule(order = 0)
    val closeAfterUi = CloseAfterUiRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val sp = ZoneId.of("America/Sao_Paulo")
    private val day = LocalDate.of(2026, 12, 19)
    private lateinit var db: AppDatabase
    private lateinit var dsScope: CoroutineScope
    private lateinit var categories: CategoryRepository
    private lateinit var checkIns: CheckInRepository
    private lateinit var vm: CheckInViewModel
    private var aguaId = 0L

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val clock = Clock.fixed(LocalDateTime.of(2026, 12, 19, 12, 0).atZone(sp).toInstant(), sp)
        val logicalDay = LogicalDay(clock) { sp }
        dsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        closeAfterUi.register(db)
        closeAfterUi.onClose { dsScope.cancel() }
        val ds = PreferenceDataStoreFactory.create(
            scope = dsScope,
            produceFile = { File(tempFolder.newFolder(), "number_flow.preferences_pb") },
        )
        categories = CategoryRepository(db, logicalDay)
        checkIns = CheckInRepository(db, logicalDay, categories, SettingsRepository(ds))
        categories.activateFromCatalog(listOf("agua", "alimentacao"))
        aguaId = categories.observeForDay(day).first()[0].id
        vm = CheckInViewModel(day, checkIns)

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                val state by vm.state.collectAsState()
                CheckInContent(
                    state = state,
                    onAnswer = vm::answer,
                    onClearAnswer = vm::clearAnswer,
                    onSkip = vm::skip,
                    onNext = vm::next,
                    onBack = vm::back,
                    onClose = {},
                    onComplete = vm::complete,
                )
            }
        }
        Unit
    }

    private fun storedAnswer() = runBlocking { checkIns.observeDay(day).first().answers[aguaId] }

    /** Espera por uma condição que depende do Room (outra thread) e da recomposição da tela. */
    private fun waitFor(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (true) {
            composeRule.waitForIdle()
            if (condition()) return
            if (System.currentTimeMillis() > deadline) {
                throw AssertionError("Condição não atendida em 5 s: " + vm.state.value + " gravado=" + storedAnswer())
            }
            Thread.sleep(25)
        }
    }

    private fun nextIsEnabled(): Boolean =
        runCatching { composeRule.onNodeWithText("Próximo").assertIsEnabled() }.isSuccess

    private fun nextIsDisabled(): Boolean =
        runCatching { composeRule.onNodeWithText("Próximo").assertIsNotEnabled() }.isSuccess

    @Test
    fun typingThenErasing_removesTheAnswerAndDisablesNext() {
        waitFor { nextIsDisabled() }
        val field = composeRule.onNode(hasSetTextAction())

        field.performTextInput("7")
        waitFor { storedAnswer()?.value == AnswerValue.Number(7.0) && nextIsEnabled() }

        field.performTextClearance()
        waitFor { storedAnswer() == null && nextIsDisabled() }
        assertNull(storedAnswer())
    }

    @Test
    fun typingAgainAfterErasing_savesTheNewValue() {
        waitFor { nextIsDisabled() }
        val field = composeRule.onNode(hasSetTextAction())

        field.performTextInput("7")
        waitFor { storedAnswer()?.value == AnswerValue.Number(7.0) }
        field.performTextClearance()
        waitFor { storedAnswer() == null }
        field.performTextInput("9")

        waitFor { storedAnswer()?.value == AnswerValue.Number(9.0) && nextIsEnabled() }
        assertEquals(AnswerValue.Number(9.0), storedAnswer()?.value)
    }

    @Test
    fun skipStillWorksAfterErasing() {
        waitFor { nextIsDisabled() }
        val field = composeRule.onNode(hasSetTextAction())

        field.performTextInput("7")
        waitFor { storedAnswer()?.value == AnswerValue.Number(7.0) }
        field.performTextClearance()
        waitFor { storedAnswer() == null }

        composeRule.onNodeWithText("Pular").performClick()
        waitFor { storedAnswer()?.skipped == true }
        assertTrue(storedAnswer()!!.skipped)
        assertNull(storedAnswer()!!.value)
        waitFor { vm.state.value.index == 1 }
    }
}

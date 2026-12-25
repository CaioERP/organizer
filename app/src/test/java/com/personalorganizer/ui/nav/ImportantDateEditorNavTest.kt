package com.personalorganizer.ui.nav

import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp")
class ImportantDateEditorNavTest {
    @get:Rule(order = 0)
    val closeAfterUi = CloseAfterUiRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    @get:Rule(order = 2)
    val tempFolder = TemporaryFolder()

    private val sp = ZoneId.of("America/Sao_Paulo")

    @Test
    fun saveCompletingDuringExitAnimation_staysOnBrainInsteadOfPoppingToday() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = closeAfterUi.register(
            Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build(),
        )
        val dsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        closeAfterUi.onClose { dsScope.cancel() }

        val rescheduleStarted = CompletableDeferred<Unit>()
        val rescheduleGate = CompletableDeferred<Unit>()
        val rescheduleCount = AtomicInteger(0)
        val scheduler = object : ReminderScheduling {
            override suspend fun rescheduleAll() {
                rescheduleStarted.complete(Unit)
                rescheduleGate.await()
                rescheduleCount.incrementAndGet()
            }

            override fun canScheduleExact() = true
            override fun registerExtraScheduler(block: suspend () -> Unit) = Unit
            override fun cancelBrainReminder(id: Long) = Unit
        }
        val clock = Clock.fixed(LocalDateTime.of(2026, 12, 19, 12, 0).atZone(sp).toInstant(), sp)
        val container = object : AppContainer(
            context = context,
            clock = clock,
            zone = { sp },
            db = db,
            dataStore = PreferenceDataStoreFactory.create(
                scope = dsScope,
                produceFile = { File(tempFolder.newFolder(), "nav_date_test.preferences_pb") },
            ),
        ) {
            override val reminders: ReminderScheduling = scheduler
        }
        runBlocking {
            val today = LocalDate.of(2026, 12, 19)
            container.settings.completeOnboarding(today)
            container.categories.activateFromCatalog(setOf("humor"))
        }

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                AppNav(container = container)
            }
        }

        // 1. Raiz (Hoje) -> 2. Lista (Cérebro) -> 3. Editor (Nova data importante)
        composeRule.waitForText("Check-in do dia")
        composeRule.onNodeWithText("Cérebro").performClick()
        composeRule.waitForText("Buscar em tudo")
        composeRule.onNodeWithContentDescription("Adicionar").performClick()
        composeRule.waitForText("Aniversário ou data importante")
        composeRule.onNodeWithText("Data").performClick()
        composeRule.waitForText("Nova data importante")
        composeRule.onAllNodes(hasSetTextAction())[0].performTextInput("Aniversário da Ana")

        // Congela o relógio do Compose para inspecionar o meio da animação de saída (120 ms).
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithText("Salvar").performClick()
        val startDeadline = System.currentTimeMillis() + 5_000
        while (!rescheduleStarted.isCompleted && System.currentTimeMillis() < startDeadline) {
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.mainClock.advanceTimeByFrame()
            Thread.sleep(10)
        }
        assertTrue(rescheduleStarted.isCompleted)

        // Inicia a saída pelo botão Cancelar e avança menos que Motion.SHORT (120 ms):
        // o editor ainda está composto na transição de saída, mas já não é o destino atual.
        composeRule.onNodeWithText("Cancelar").performClick()
        composeRule.mainClock.advanceTimeBy(40)

        // Libera o término da gravação nessa janela e processa o callback na thread principal.
        rescheduleGate.complete(Unit)
        val deadline = System.currentTimeMillis() + 5_000
        while (rescheduleCount.get() < 1 && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertEquals(1, rescheduleCount.get())
        // Garante que withContext(Dispatchers.Main.immediate) já executou o retorno de onClose antes do fim da animação (120 ms).
        val uiDeadline = System.currentTimeMillis() + 5_000
        while (
            composeRule.onAllNodes(hasText("Salvar") and isEnabled()).fetchSemanticsNodes().isEmpty() &&
            System.currentTimeMillis() < uiDeadline
        ) {
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.mainClock.advanceTimeByFrame()
            Thread.sleep(10)
        }
        assertTrue(composeRule.onAllNodes(hasText("Salvar") and isEnabled()).fetchSemanticsNodes().isNotEmpty())

        // Termina a animação: o destino atual deve ser o Cérebro (lista), não Hoje (raiz).
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Buscar em tudo").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Adicionar").assertIsDisplayed()
        composeRule.onNodeWithText("Check-in do dia").assertDoesNotExist()
        assertEquals(1, runBlocking { container.db.importantDates().getAll() }.size)
    }
}

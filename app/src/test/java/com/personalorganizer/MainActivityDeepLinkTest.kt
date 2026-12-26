package com.personalorganizer

import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.os.Bundle
import android.os.Looper
import android.os.Parcel
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.printToString
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.testing.CloseAfterUiRule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowBiometricManager
import java.io.File
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class MainActivityDeepLinkTest {
    @get:Rule(order = 0)
    val closeAfterUi = CloseAfterUiRule()

    @get:Rule(order = 1)
    val composeRule = createEmptyComposeRule()

    @get:Rule(order = 2)
    val tempFolder = TemporaryFolder()

    private lateinit var app: App
    private lateinit var db: AppDatabase
    private lateinit var dataStoreFile: File
    private var dsScope: CoroutineScope? = null

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        (Shadow.extract<Any>(app.getSystemService(BiometricManager::class.java)) as ShadowBiometricManager)
            .setCanAuthenticate(true)
        db = closeAfterUi.register(
            Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build(),
        )
        dataStoreFile = File(tempFolder.newFolder(), "main_deeplink.preferences_pb")
        app.container = newContainer(dataStoreFile)
        runBlocking {
            app.container.settings.completeOnboarding(LocalDate.of(2026, 12, 19))
            // Sem isto a Activity consulta o GitHub e grava a data depois de a pasta do teste ser apagada.
            app.container.settings.setLastUpdateCheckAt(System.currentTimeMillis())
            app.container.lockPreferences.setEnabled(true)
        }
    }

    private fun newContainer(dsFile: File): AppContainer {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        dsScope = scope
        closeAfterUi.onClose { scope.cancel() }
        return AppContainer(
            context = app,
            db = db,
            dataStore = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { dsFile },
            ),
        )
    }

    private fun sendIntent(text: String): Intent = Intent(app, MainActivity::class.java).apply {
        action = Intent.ACTION_SEND
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }

    private fun waitForText(text: String) {
        try {
            composeRule.waitUntil(timeoutMillis = 5_000) {
                shadowOf(Looper.getMainLooper()).idle()
                composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
            }
        } catch (t: Throwable) {
            val tree = runCatching { composeRule.onRoot().printToString() }.getOrElse { it.message }
            throw AssertionError(
                "Timed out waiting for '$text' (ready=${app.container.appLock.ready.value}, locked=${app.container.appLock.locked.value}, tree=$tree)",
                t,
            )
        }
        composeRule.waitForIdle()
    }

    @Test
    fun pendingSharedLink_survivesRecreationBeforeUnlock_andDoesNotReopenAfterConsumed() {
        val shared = "https://example.com/artigo"
        ActivityScenario.launch<MainActivity>(sendIntent(shared)).use { scenario ->
            waitForText("Desbloquear")
            composeRule.onNodeWithText("Salvar link").assertDoesNotExist()

            // Recriação (rotação/tema) ainda bloqueado: o link pendente precisa sobreviver.
            scenario.recreate()
            waitForText("Desbloquear")
            composeRule.onNodeWithText("Salvar link").assertDoesNotExist()

            scenario.onActivity { app.container.appLock.unlock() }
            waitForText("Salvar link")
            composeRule.onAllNodesWithText("Salvar link").onFirst().assertIsDisplayed()
            composeRule.onNodeWithText(shared).assertIsDisplayed()

            // Já consumido: fecha o editor e outra recriação não pode reabrir o link.
            composeRule.onNodeWithContentDescription("Fechar").performClick()
            waitForText("Dias")

            scenario.recreate()
            waitForText("Dias")
            composeRule.onNodeWithText("Salvar link").assertDoesNotExist()
        }
    }

    @Test
    fun relaunchFromRecents_doesNotOpenSharedLink() {
        val fromRecents = sendIntent("https://example.com/recentes")
            .addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        ActivityScenario.launch<MainActivity>(fromRecents).use { scenario ->
            waitForText("Desbloquear")
            scenario.onActivity { app.container.appLock.unlock() }
            waitForText("Dias")
            composeRule.onNodeWithText("Salvar link").assertDoesNotExist()
        }
    }

    @Test
    fun pendingSharedLinkFromOnNewIntent_survivesRecreationAndProcessDeath() {
        val shared = "https://example.com/novo-intent"
        val launcherIntent = Intent(app, MainActivity::class.java)
        val first = Robolectric.buildActivity(MainActivity::class.java, launcherIntent)
            .create()
            .start()
            .resume()
            .visible()
        closeAfterUi.onClose { first.get().let { if (!it.isDestroyed) first.destroy() } }
        waitForText("Desbloquear")

        first.newIntent(sendIntent(shared))
        composeRule.waitForIdle()

        val savedState = Bundle()
        first.saveInstanceState(savedState)
        first.pause().stop().destroy()

        // Passa o Bundle por um Parcel real para cobrir a serialização da Activity.
        val parcel = Parcel.obtain()
        val restoredState = try {
            savedState.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)
            Bundle.CREATOR.createFromParcel(parcel)
        } finally {
            parcel.recycle()
        }

        // Simula morte do processo: novo AppContainer com o mesmo arquivo de DataStore (bloqueio segue ligado).
        runBlocking { dsScope?.coroutineContext?.get(Job)?.cancelAndJoin() }
        app.container = newContainer(dataStoreFile)

        val recreated = Robolectric.buildActivity(MainActivity::class.java, launcherIntent)
            .create(restoredState)
            .start()
            .resume()
            .visible()
        closeAfterUi.onClose { recreated.get().let { if (!it.isDestroyed) recreated.destroy() } }

        waitForText("Desbloquear")
        composeRule.onNodeWithText("Salvar link").assertDoesNotExist()

        app.container.appLock.unlock()
        waitForText("Salvar link")
        composeRule.onAllNodesWithText("Salvar link").onFirst().assertIsDisplayed()
        composeRule.onNodeWithText(shared).assertIsDisplayed()
    }

    @Test
    fun newIntentWhileLocked_replacesPendingSharedLink() {
        val firstLink = "https://example.com/primeiro"
        val secondLink = "https://example.com/segundo"
        val controller = Robolectric.buildActivity(MainActivity::class.java, sendIntent(firstLink))
            .create()
            .start()
            .resume()
            .visible()
        closeAfterUi.onClose { controller.get().let { if (!it.isDestroyed) controller.destroy() } }
        waitForText("Desbloquear")

        controller.newIntent(sendIntent(secondLink))
        composeRule.waitForIdle()

        app.container.appLock.unlock()
        waitForText("Salvar link")
        composeRule.onAllNodesWithText("Salvar link").onFirst().assertIsDisplayed()
        composeRule.onNodeWithText(secondLink).assertIsDisplayed()
        composeRule.onNodeWithText(firstLink).assertDoesNotExist()
    }
}

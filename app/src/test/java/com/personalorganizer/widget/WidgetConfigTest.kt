package com.personalorganizer.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import com.personalorganizer.App
import com.personalorganizer.AppContainer
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.repo.CategoryDraft
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.domain.model.Frequency
import com.personalorganizer.domain.model.GoalDirection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.rules.TemporaryFolder
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class WidgetConfigTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var dsScope: CoroutineScope

    @org.junit.Before
    fun initWorkManager() {
        val app = ApplicationProvider.getApplicationContext<App>()
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        // O DataStore "settings" do processo é um singleton que não sobrevive à troca de testes do
        // Robolectric; cada teste usa um container com banco em memória e DataStore próprio.
        db = Room.inMemoryDatabaseBuilder(app as Context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        app.container = AppContainer(
            context = app,
            db = db,
            dataStore = PreferenceDataStoreFactory.create(
                scope = dsScope,
                produceFile = { File(tempFolder.newFolder(), "widget_config_test.preferences_pb") },
            ),
        )
    }

    @After
    fun closeContainer() {
        dsScope.cancel()
        db.close()
    }

    /** A lista só aparece depois que a checagem do bloqueio (leitura assíncrona) libera a tela. */
    private fun waitForText(text: String) {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            composeRule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun config_listsOnlyNumberCategories() {
        val app = ApplicationProvider.getApplicationContext<App>()
        runBlocking {
            app.container.categories.create(
                CategoryDraft(
                    name = "Água",
                    emoji = "💧",
                    colorIndex = 1,
                    prompt = "Água?",
                    config = CategoryConfig.Number("ml", 2000.0, GoalDirection.AT_LEAST, listOf(250.0)),
                    frequency = Frequency.Daily,
                ),
            )
            app.container.categories.create(
                CategoryDraft(
                    name = "Vitaminas",
                    emoji = "💊",
                    colorIndex = 2,
                    prompt = "Tomou?",
                    config = CategoryConfig.YesNo,
                    frequency = Frequency.Daily,
                ),
            )
        }

        val awm = AppWidgetManager.getInstance(app)
        shadowOf(awm).addBoundWidget(
            101,
            AppWidgetProviderInfo().apply {
                provider = ComponentName(app, CounterWidgetReceiver::class.java)
            },
        )

        val intent = Intent(app, WidgetConfigActivity::class.java).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 101)
        }
        ActivityScenario.launch<WidgetConfigActivity>(intent).use {
            waitForText("Água")
            composeRule.onNodeWithText("Água", substring = true).assertIsDisplayed()
            composeRule.onNodeWithText("Vitaminas", substring = true).assertDoesNotExist()
        }
    }

    @Test
    fun config_savesCategoryAndReturnsOk() {
        val app = ApplicationProvider.getApplicationContext<App>()
        val catId = runBlocking {
            app.container.categories.create(
                CategoryDraft(
                    name = "Leitura",
                    emoji = "📖",
                    colorIndex = 0,
                    prompt = "Páginas?",
                    config = CategoryConfig.Number("págs", 20.0, GoalDirection.AT_LEAST, listOf(5.0)),
                    frequency = Frequency.Daily,
                ),
            )
        }

        val awm = AppWidgetManager.getInstance(app)
        shadowOf(awm).addBoundWidget(
            102,
            AppWidgetProviderInfo().apply {
                provider = ComponentName(app, CounterWidgetReceiver::class.java)
            },
        )

        val intent = Intent(app, WidgetConfigActivity::class.java).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 102)
        }
        ActivityScenario.launchActivityForResult<WidgetConfigActivity>(intent).use { scenario ->
            waitForText("Leitura")
            composeRule.onNodeWithText("Leitura", substring = true).performClick()
            var finished = false
            composeRule.waitUntil(timeoutMillis = 5_000) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                if (!finished) {
                    scenario.onActivity { finished = it.isFinishing || it.isDestroyed }
                }
                finished
            }

            assertEquals(Activity.RESULT_OK, scenario.result.resultCode)
            assertEquals(102, scenario.result.resultData?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1))
            assertEquals(catId, runBlocking { readSavedWidgetCategoryId(app, 102) })
        }
    }

    private fun launchWithLockOn(
        canAuthenticate: Boolean,
        widgetId: Int,
        block: (ActivityScenario<WidgetConfigActivity>) -> Unit,
    ) {
        val app = ApplicationProvider.getApplicationContext<App>()
        (org.robolectric.shadow.api.Shadow.extract<Any>(app.getSystemService(android.hardware.biometrics.BiometricManager::class.java)) as org.robolectric.shadows.ShadowBiometricManager)
            .setCanAuthenticate(canAuthenticate)
        runBlocking {
            app.container.lockPreferences.setEnabled(true)
            app.container.categories.create(
                CategoryDraft(
                    name = "Passos",
                    emoji = "👟",
                    colorIndex = 0,
                    prompt = "Passos?",
                    config = CategoryConfig.Number("passos", 8000.0, GoalDirection.AT_LEAST, listOf(1000.0)),
                    frequency = Frequency.Daily,
                ),
            )
        }
        shadowOf(AppWidgetManager.getInstance(app)).addBoundWidget(
            widgetId,
            AppWidgetProviderInfo().apply {
                provider = ComponentName(app, CounterWidgetReceiver::class.java)
            },
        )
        val intent = Intent(app, WidgetConfigActivity::class.java).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        }
        ActivityScenario.launchActivityForResult<WidgetConfigActivity>(intent).use(block)
    }

    @Test
    fun config_lockOnWithDeviceLock_asksForAuthenticationAndHidesCategories() {
        launchWithLockOn(true, 103) { scenario ->
            var promptShown = false
            composeRule.waitUntil(timeoutMillis = 5_000) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                scenario.onActivity {
                    promptShown = it.supportFragmentManager.findFragmentByTag("androidx.biometric.internal.BiometricFragment") != null
                }
                promptShown
            }
            composeRule.onNodeWithText("Passos", substring = true).assertDoesNotExist()
        }
    }

    @Test
    fun config_lockOnAndPromptCancelled_returnsCanceledAndFinishes() {
        launchWithLockOn(true, 105) { scenario ->
            var fragment: androidx.biometric.internal.BiometricFragment? = null
            composeRule.waitUntil(timeoutMillis = 5_000) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                scenario.onActivity {
                    fragment = it.supportFragmentManager
                        .findFragmentByTag("androidx.biometric.internal.BiometricFragment")
                        as? androidx.biometric.internal.BiometricFragment
                }
                fragment != null
            }
            scenario.onActivity {
                fragment!!.cancelAuthentication(androidx.biometric.internal.BiometricFragment.CANCELED_FROM_USER)
            }
            var finished = false
            composeRule.waitUntil(timeoutMillis = 5_000) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                scenario.onActivity { finished = it.isFinishing || it.isDestroyed }
                finished
            }
            assertEquals(Activity.RESULT_CANCELED, scenario.result.resultCode)
        }
    }

    @Test
    fun config_lockOnWithoutDeviceLock_listsCategoriesLikeMainActivity() {
        launchWithLockOn(false, 104) {
            waitForText("Passos")
            composeRule.onNodeWithText("Passos", substring = true).assertIsDisplayed()
        }
    }

    @Test
    fun config_unknownWidgetId_cancels() {
        val app = ApplicationProvider.getApplicationContext<App>()
        val intent = Intent(app, WidgetConfigActivity::class.java).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 9999)
        }
        ActivityScenario.launchActivityForResult<WidgetConfigActivity>(intent).use { scenario ->
            assertEquals(Activity.RESULT_CANCELED, scenario.result.resultCode)
        }
    }
}

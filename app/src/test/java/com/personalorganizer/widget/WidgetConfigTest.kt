package com.personalorganizer.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import com.personalorganizer.App
import com.personalorganizer.data.repo.CategoryDraft
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.domain.model.Frequency
import com.personalorganizer.domain.model.GoalDirection
import kotlinx.coroutines.runBlocking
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

    @org.junit.Before
    fun initWorkManager() {
        val app = ApplicationProvider.getApplicationContext<App>()
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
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
            composeRule.waitForIdle()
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
            composeRule.waitForIdle()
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

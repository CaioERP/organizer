package com.personalorganizer.widget

import android.content.Context
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.unit.hasText
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.domain.model.GoalDirection
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CounterWidgetTest {
    @Test
    fun counterWidget_rendersTotalAndButtons() = runGlanceAppWidgetUnitTest {
        setContext(ApplicationProvider.getApplicationContext<Context>())
        setAppWidgetSize(DpSize(180.dp, 180.dp))
        val model = CounterWidgetModel.Ready(
            categoryId = 1L,
            emoji = "💧",
            name = "Água",
            totalText = "1.250",
            unit = "ml",
            goal = CounterWidgetModel.Goal("2.000 ml", GoalDirection.AT_LEAST),
            progress = 0.625f,
            steps = listOf("+250" to 250.0, "+500" to 500.0),
        )
        provideComposable {
            CounterWidgetContent(
                model = model,
                appWidgetId = 42,
                todayEpochDay = 20442L,
            )
        }

        onNode(hasText("1.250")).assertExists()
        onNode(hasText("de 2.000 ml")).assertExists()
        onNode(hasText("+250")).assertExists()
        onNode(hasText("+500")).assertExists()
    }

    @Test
    fun counterWidget_archived_showsReconfigure() = runGlanceAppWidgetUnitTest {
        setContext(ApplicationProvider.getApplicationContext<Context>())
        setAppWidgetSize(DpSize(180.dp, 180.dp))
        provideComposable {
            CounterWidgetContent(
                model = CounterWidgetModel.Archived,
                appWidgetId = 42,
                todayEpochDay = 20442L,
            )
        }

        onNode(hasText("Categoria arquivada")).assertExists()
        onNode(hasText("Reconfigurar")).assertExists()
    }
}

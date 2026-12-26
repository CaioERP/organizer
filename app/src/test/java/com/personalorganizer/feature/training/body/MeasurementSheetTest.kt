package com.personalorganizer.feature.training.body

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.workout.BodyMetric
import com.personalorganizer.ui.theme.OrganizerTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xhdpi")
class MeasurementSheetTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val today = LocalDate.of(2026, 12, 24)
    private val stored = mutableMapOf<LocalDate, Map<BodyMetric, Int>>()
    private val saved = mutableListOf<Pair<LocalDate, Map<BodyMetric, Int?>>>()
    private var saveResult = true
    private var dismissed = 0

    private var loadDayOverride: (suspend (LocalDate) -> DayMeasurements)? = null

    private fun load(day: LocalDate): DayMeasurements {
        val previous = stored.filterKeys { it < day }.toSortedMap().values
            .fold(emptyMap<BodyMetric, Int>()) { all, values -> all + values }
        return DayMeasurements(values = stored[day].orEmpty(), previous = previous)
    }

    @androidx.compose.runtime.Composable
    private fun Sheet() {
        OrganizerTheme(ThemeMode.LIGHT) {
            MeasurementSheet(
                today = today,
                initialDay = today,
                loadDay = { loadDayOverride?.invoke(it) ?: load(it) },
                onSave = { day, values ->
                    if (saveResult) saved += day to values
                    saveResult
                },
                onDismiss = { dismissed++ },
            )
        }
    }

    private fun show() = composeRule.setContent { Sheet() }

    private fun field(label: String) = composeRule.onNode(hasSetTextAction() and hasText(label))

    private fun save() = composeRule.onNodeWithText("Salvar")

    private fun type(label: String, text: String) {
        field(label).performScrollTo().performTextInput(text)
    }

    private fun replace(label: String, text: String) {
        field(label).performScrollTo().performTextClearance()
        if (text.isNotEmpty()) field(label).performTextInput(text)
    }

    private fun swipeAway() {
        composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).onFirst()
            .performSemanticsAction(SemanticsActions.Dismiss)
        composeRule.waitForIdle()
    }

    private fun pickDay(description: String) {
        composeRule.onNodeWithText("Data").performScrollTo().performClick()
        composeRule.onNode(hasText(description, substring = true) or hasContentDescription(description, substring = true))
            .performClick()
        composeRule.onNodeWithText("OK").performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun sheet_saveDisabledUntilChange() {
        stored[today.minusDays(6)] = mapOf(BodyMetric.WEIGHT to 82_500)
        show()

        // O valor anterior é só dica: o campo continua vazio e não há o que salvar.
        composeRule.onNodeWithText("Último: 82,5 kg").assertExists()
        save().assertIsNotEnabled()

        type("Peso (kg)", "82")
        save().assertIsEnabled()

        replace("Peso (kg)", "")
        save().assertIsNotEnabled()
    }

    @Test
    fun sheet_dayWithValues_isPrefilled() {
        stored[today] = mapOf(BodyMetric.WEIGHT to 82_500, BodyMetric.WAIST to 910)
        show()

        field("Peso (kg)").assert(hasText("82,5"))
        field("Cintura (cm)").assert(hasText("91"))
        save().assertIsNotEnabled()
    }

    @Test
    fun sheet_clearingField_deletesMeasurement() {
        stored[today] = mapOf(BodyMetric.WEIGHT to 82_500, BodyMetric.WAIST to 910)
        show()

        replace("Cintura (cm)", "")
        save().performScrollTo().performClick()

        assertEquals(listOf(today to mapOf<BodyMetric, Int?>(BodyMetric.WAIST to null)), saved)
    }

    @Test
    fun sheet_changingDate_keepsTypedFields() {
        val other = LocalDate.of(2026, 12, 18)
        stored[today] = mapOf(BodyMetric.WEIGHT to 82_000, BodyMetric.ARM to 350)
        stored[other] = mapOf(BodyMetric.WEIGHT to 83_000, BodyMetric.WAIST to 920)
        show()

        replace("Peso (kg)", "81,4")
        pickDay("December 18, 2026")

        field("Peso (kg)").assert(hasText("81,4"))
        field("Cintura (cm)").assert(hasText("92"))
        field("Braço (cm)").assert(hasText(""))
        save().performScrollTo().performClick()
        assertEquals(listOf(other to mapOf<BodyMetric, Int?>(BodyMetric.WEIGHT to 81_400)), saved)
    }

    @Test
    fun sheet_changingDate_doesNotCarryAnErasureToAnotherDay() {
        stored[today] = mapOf(BodyMetric.WAIST to 910)
        stored[LocalDate.of(2026, 12, 18)] = mapOf(BodyMetric.WAIST to 920)
        show()

        replace("Cintura (cm)", "")
        pickDay("December 18, 2026")

        field("Cintura (cm)").assert(hasText("92"))
        save().assertIsNotEnabled()
    }

    @Test
    fun sheet_outOfRange_showsErrorKeepingText() {
        show()

        type("Cintura (cm)", "90")
        type("Peso (kg)", "500")

        composeRule.onNodeWithText("Confira o valor: de 20 a 400 kg").assertExists()
        field("Peso (kg)").assert(hasText("500"))
        // Um campo válido não basta: salvar descartaria o outro sem avisar.
        save().assertIsNotEnabled()

        replace("Peso (kg)", "80")
        composeRule.onNodeWithText("Confira o valor: de 20 a 400 kg").assertDoesNotExist()
        save().assertIsEnabled()
    }

    @Test
    fun sheet_firstDigit_isNotAnErrorWhileTyping() {
        show()

        type("Peso (kg)", "8")
        composeRule.onNodeWithText("Confira o valor: de 20 a 400 kg").assertDoesNotExist()
        save().assertIsNotEnabled()

        // Ao sair do campo, o valor de um dígito que ficou é apontado.
        field("Cintura (cm)").performScrollTo().performClick()
        composeRule.onNodeWithText("Confira o valor: de 20 a 400 kg").assertExists()
    }

    @Test
    fun sheet_typingPrefixBelowMinimum_isNotAnErrorWhileFocused() {
        show()

        type("Peso (kg)", "10")
        composeRule.onNodeWithText("Confira o valor: de 20 a 400 kg").assertDoesNotExist()
        save().assertIsNotEnabled()

        // Completar para 105 kg não passa por falso alarme.
        type("Peso (kg)", "5")
        composeRule.onNodeWithText("Confira o valor: de 20 a 400 kg").assertDoesNotExist()
        save().assertIsEnabled()

        // Sair do campo com "10" continua apontando o erro.
        replace("Peso (kg)", "10")
        field("Cintura (cm)").performScrollTo().performClick()
        composeRule.onNodeWithText("Confira o valor: de 20 a 400 kg").assertExists()
    }

    @Test
    fun sheet_clearingWhileNewDayLoads_doesNotDeleteArrivingValue() {
        val other = LocalDate.of(2026, 12, 18)
        stored[other] = mapOf(BodyMetric.WEIGHT to 83_000)
        val pendingOther = CompletableDeferred<DayMeasurements>()
        loadDayOverride = { day -> if (day == other) pendingOther.await() else load(day) }
        show()

        type("Peso (kg)", "81")
        pickDay("December 18, 2026")
        replace("Peso (kg)", "")

        pendingOther.complete(load(other))
        composeRule.waitForIdle()

        field("Peso (kg)").assert(hasText("83"))
        save().assertIsNotEnabled()
    }

    @Test
    fun sheet_doubleTapSave_savesOnce() {
        show()
        type("Peso (kg)", "82,5")

        save().performScrollTo()
        composeRule.mainClock.autoAdvance = false
        save().performSemanticsAction(SemanticsActions.OnClick)
        save().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        assertEquals(listOf(today to mapOf<BodyMetric, Int?>(BodyMetric.WEIGHT to 82_500)), saved)
        assertEquals(1, dismissed)
    }

    @Test
    fun sheet_saveFailure_keepsTypedValuesAndOffersRetry() {
        saveResult = false
        show()
        type("Peso (kg)", "82,5")

        save().performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Não foi possível salvar").assertExists()
        composeRule.onNodeWithText("Tentar de novo").assertExists()
        field("Peso (kg)").assert(hasText("82,5"))
        assertEquals(0, dismissed)
        assertTrue(saved.isEmpty())

        saveResult = true
        composeRule.onNodeWithText("Tentar de novo").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertEquals(listOf(today to mapOf<BodyMetric, Int?>(BodyMetric.WEIGHT to 82_500)), saved)
        assertEquals(1, dismissed)
    }

    @Test
    fun sheet_dismissWithText_asks() {
        show()
        type("Peso (kg)", "82")

        swipeAway()

        composeRule.onNodeWithText("Descartar as medidas?").assertExists()
        assertEquals(0, dismissed)

        composeRule.onNodeWithText("Continuar editando").performClick()
        field("Peso (kg)").assert(hasText("82"))

        swipeAway()
        composeRule.onNodeWithText("Descartar").performClick()
        assertEquals(1, dismissed)
    }

    @Test
    fun sheet_dismissUntouched_closesWithoutAsking() {
        stored[today] = mapOf(BodyMetric.WEIGHT to 82_500)
        show()

        swipeAway()

        composeRule.onNodeWithText("Descartar as medidas?").assertDoesNotExist()
        assertEquals(1, dismissed)
    }

    @Test
    fun sheet_rotation_keepsText() {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent { Sheet() }
        type("Peso (kg)", "81,7")
        pickDay("December 18, 2026")

        restoration.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()

        field("Peso (kg)").assert(hasText("81,7"))
        save().performScrollTo().performClick()
        assertEquals(
            listOf(LocalDate.of(2026, 12, 18) to mapOf<BodyMetric, Int?>(BodyMetric.WEIGHT to 81_700)),
            saved,
        )
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi", fontScale = 2f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun font2_at360dp_withError_noClipping() {
        stored[today.minusDays(6)] = mapOf(BodyMetric.WAIST to 910)
        show()

        type("Peso (kg)", "500")

        listOf("Registrar medidas", "Data", "Hoje, 24 de dez", "Confira o valor: de 20 a 400 kg")
            .forEach { assertFits(it) }
        composeRule.onNodeWithText("Último: 91 cm").performScrollTo()
        assertFits("Último: 91 cm")
        save().performScrollTo()
        assertFits("Salvar")
        val button = save().getBoundsInRoot()
        assertTrue(button.bottom - button.top >= 56.dp, "botão de 56 dp: ${button.bottom - button.top}")
    }

    private fun assertFits(text: String) {
        val node = composeRule.onNodeWithText(text, useUnmergedTree = true)
        node.performScrollTo().assertIsDisplayed()
        val bounds = node.getBoundsInRoot()
        assertTrue(bounds.left >= 0.dp && bounds.right <= 360.dp, "$text fora da tela: $bounds")
        val layouts = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        assertFalse(layout.didOverflowHeight, "$text cortado na altura")
        assertFalse((0 until layout.lineCount).any(layout::isLineEllipsized), "$text com reticências")
    }
}

package com.personalorganizer.feature.brain

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.center
import androidx.compose.ui.test.down
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.ui.theme.OrganizerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class BrainScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val today = LocalDate.of(2026, 12, 19)

    @Test
    fun chipsShowFourFixedFiltersAndMore() {
        val state = BrainUiState(today = today)
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                BrainContent(
                    state = state,
                    onSelectFilter = {},
                    onSelectLinkFilter = {},
                    onQueryChange = {},
                    onOpenNote = {},
                    onOpenLink = {},
                    onEditLink = {},
                    onToggleLinkStatus = {},
                    onToggleTaskComplete = {},
                    onEditTask = {},
                    onQuickAdd = {},
                )
            }
        }
        composeRule.onNodeWithText("Tudo").assertIsDisplayed()
        composeRule.onNodeWithText("Lembretes").assertIsDisplayed()
        composeRule.onNodeWithText("Tarefas").assertIsDisplayed()
        composeRule.onNodeWithText("Notas").assertIsDisplayed()
        composeRule.onNodeWithText("Mais").assertIsDisplayed()
        composeRule.onNodeWithText("Links").assertDoesNotExist()

        composeRule.onNodeWithText("Mais").performClick()
        composeRule.onNodeWithText("Links").assertIsDisplayed()
        composeRule.onNodeWithText("Listas").assertIsDisplayed()
        composeRule.onNodeWithText("Ver e ler").assertIsDisplayed()
        composeRule.onNodeWithText("Acertos").assertIsDisplayed()
    }

    @Test
    fun linkSubfilterVisibleOnlyOnLinks() {
        var currentFilter = BrainFilter.ALL
        val state = androidx.compose.runtime.mutableStateOf(
            BrainUiState(today = today, filter = currentFilter),
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                BrainContent(
                    state = state.value,
                    onSelectFilter = { f ->
                        currentFilter = f
                        state.value = state.value.copy(filter = f)
                    },
                    onSelectLinkFilter = {},
                    onQueryChange = {},
                    onOpenNote = {},
                    onOpenLink = {},
                    onEditLink = {},
                    onToggleLinkStatus = {},
                    onToggleTaskComplete = {},
                    onEditTask = {},
                    onQuickAdd = {},
                )
            }
        }

        composeRule.onNodeWithText("Para ler").assertDoesNotExist()
        composeRule.onNodeWithText("Mais").performClick()
        composeRule.onNodeWithText("Links").performClick()
        composeRule.onNodeWithText("Para ler").assertIsDisplayed()
        composeRule.onNodeWithText("Lidos").assertIsDisplayed()
        composeRule.onNodeWithText("Todos").assertIsDisplayed()

        composeRule.onNodeWithText("Notas").performClick()
        composeRule.onNodeWithText("Para ler").assertDoesNotExist()
    }

    @Test
    fun chipsInSpecOrder() {
        kotlin.test.assertEquals(
            listOf("Tudo", "Lembretes", "Tarefas", "Notas", "Links", "Listas", "Ver e ler", "Acertos"),
            BrainFilter.entries.map { it.label },
        )
    }

    @Test
    fun secondLevelUsesSegmentedControl() {
        val state = BrainUiState(today = today, filter = BrainFilter.REMINDERS)
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                BrainContent(
                    state = state,
                    onSelectFilter = {},
                    onSelectLinkFilter = {},
                    onQueryChange = {},
                    onOpenNote = {},
                    onOpenLink = {},
                    onEditLink = {},
                    onToggleLinkStatus = {},
                    onToggleTaskComplete = {},
                    onEditTask = {},
                    onQuickAdd = {},
                )
            }
        }
        val isTab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
        composeRule.onAllNodes(isTab).assertCountEquals(2)
        composeRule.onAllNodes(isTab and isSelected()).assertCountEquals(1)
        composeRule.onNode(isTab and isSelected() and hasText("Lembretes")).assertIsDisplayed()
        composeRule.onNode(isTab and hasText("Datas")).assertIsDisplayed()
    }

    @Test
    fun searchHasIconAnd48dp() {
        val state = BrainUiState(today = today)
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                BrainContent(
                    state = state,
                    onSelectFilter = {},
                    onSelectLinkFilter = {},
                    onQueryChange = {},
                    onOpenNote = {},
                    onOpenLink = {},
                    onEditLink = {},
                    onToggleLinkStatus = {},
                    onToggleTaskComplete = {},
                    onEditTask = {},
                    onQuickAdd = {},
                )
            }
        }
        composeRule.onNodeWithTag("brain_search_icon").assertIsDisplayed()
        val field = composeRule.onNode(hasSetTextAction())
        field.assertIsDisplayed()
        field.assertHeightIsAtLeast(48.dp)
        val height = field.getUnclippedBoundsInRoot().height
        kotlin.test.assertTrue(height <= 56.dp, "campo de busca com ${height}")
    }

    private fun setContentWithFilter(filter: BrainFilter) {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                BrainContent(
                    state = BrainUiState(today = today, filter = filter),
                    onSelectFilter = {},
                    onSelectLinkFilter = {},
                    onQueryChange = {},
                    onOpenNote = {},
                    onOpenLink = {},
                    onEditLink = {},
                    onToggleLinkStatus = {},
                    onToggleTaskComplete = {},
                    onEditTask = {},
                    onQuickAdd = {},
                )
            }
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun pressedChip_doesNotPaintOutsideThePill() {
        setContentWithFilter(BrainFilter.ALL)
        val isChip = hasText("Lembretes") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
        val before = composeRule.onNode(isChip).captureToImage().asAndroidBitmap()

        composeRule.onNode(isChip).performClick()
        composeRule.waitForIdle()
        val after = composeRule.onNode(isChip).captureToImage().asAndroidBitmap()

        // Os cantos do retângulo do chip ficam fora da pílula arredondada: a indicação de toque
        // (o "retângulo cinza" atrás do chip) não pode chegar neles.
        for ((x, y) in listOf(1 to 1, after.width - 2 to 1, 1 to after.height - 2, after.width - 2 to after.height - 2)) {
            kotlin.test.assertEquals(
                Integer.toHexString(before.getPixel(x, y)),
                Integer.toHexString(after.getPixel(x, y)),
                "pixel (${x}, ${y}) fora da pílula",
            )
        }
    }

    @Test
    fun chipRow_spansTheScreenSoScrollingKeepsTheMargin() {
        setContentWithFilter(BrainFilter.ALL)
        val row = composeRule.onNodeWithTag("brain_filter_row").getUnclippedBoundsInRoot()
        val first = composeRule
            .onNode(hasText("Tudo") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
            .getUnclippedBoundsInRoot()

        // A faixa rola de borda a borda; a margem de 20 dp é folga interna, não um corte.
        kotlin.test.assertEquals(0.dp, row.left)
        // O chip fica centrado na área de toque de 48 dp, que começa na margem de 20 dp (chips estreitos sobram folga).
        val touchSlack = ((48.dp - (first.right - first.left)) / 2).coerceAtLeast(0.dp)
        kotlin.test.assertEquals(20.dp + touchSlack, first.left)
    }
}

package com.personalorganizer.feature.brain

import com.personalorganizer.testing.CloseAfterUiRule
import com.personalorganizer.testing.waitForText
import androidx.compose.runtime.DisposableEffect
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking
import com.personalorganizer.AppContainer
import androidx.test.core.app.ApplicationProvider
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.personalorganizer.data.repo.Note
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.getOrNull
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
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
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
    @get:Rule(order = 0)
    val closeAfterUi = CloseAfterUiRule()

    @get:Rule(order = 1)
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

    private fun setStateContent(state: BrainUiState, query: String = state.query) {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                BrainContent(
                    state = state.copy(query = query),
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

    private val isHeading = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)

    @Test
    fun screenTitleAndDayHeaderAreHeadings() {
        val note = Note(1L, today, "Ideia", "corpo", emptyList(), emptyList(), 1L)
        setStateContent(BrainUiState(today = today, feed = listOf(today to listOf(BrainItem.NoteItem(note)))))
        composeRule.onNode(hasText("Cérebro") and isHeading).assertExists()
        composeRule.onNode(hasText("Hoje") and isHeading).assertExists()
    }

    @Test
    fun moreChipIsADropdownNotARadioButton() {
        setStateContent(BrainUiState(today = today))
        val more = composeRule.onNode(hasText("Mais"))
        more.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.DropdownList))
        more.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Mais filtros"))
        composeRule.onAllNodes(hasText("Mais") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
            .assertCountEquals(0)

        composeRule.onNodeWithText("Tudo")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
    }

    @Test
    fun moreChipDescribesTheActiveFilter() {
        setStateContent(BrainUiState(today = today, filter = BrainFilter.LISTS))
        val chip = composeRule.onNode(hasText("Listas") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.DropdownList))
        chip.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Listas"))
        chip.assert(isSelected())
    }

    @Test
    fun filledSearchKeepsItsContentDescription() {
        setStateContent(BrainUiState(today = today), query = "banana")
        composeRule.onNode(hasSetTextAction()).assertContentDescriptionEquals("Buscar no Cérebro")
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun selectedOverflowChipIsFullyVisibleAtLargeFont() {
        composeRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = 1.3f)) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    BrainContent(
                        state = BrainUiState(today = today, filter = BrainFilter.DEBTS),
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
        composeRule.waitForIdle()
        val row = composeRule.onNodeWithTag("brain_filter_row").getBoundsInRoot()
        val chip = composeRule
            .onNode(hasText("Acertos") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.DropdownList))
            .getBoundsInRoot()
        kotlin.test.assertTrue(chip.left >= row.left, "chip left ${chip.left} < row left ${row.left}")
        kotlin.test.assertTrue(chip.right <= row.right, "chip right ${chip.right} > row right ${row.right}")
    }

    private fun waitForText(text: String) {
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun waitForNoText(text: String) {
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty() }
    }

    @Test
    @Config(qualifiers = "w411dp-h915dp")
    fun taskSheetSurvivesRotationAndSavesTheSameTask() {
        val container = closeAfterUi.register(AppContainer(ApplicationProvider.getApplicationContext()))
        val id = runBlocking { container.tasks.save(null, "Comprar pão", null, false, emptyList()) }
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                BrainScreen(
                    container = container,
                    onNewNote = {},
                    onOpenNote = {},
                    onNewLink = {},
                    onEditLink = {},
                )
            }
        }
        composeRule.onAllNodesWithText("Tarefas").onFirst().performClick()
        waitForText("Comprar pão")
        composeRule.onNodeWithText("Comprar pão").performClick()
        composeRule.onNodeWithText("Editar tarefa").assertExists()

        restoration.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText("Editar tarefa").assertExists()
        composeRule.onNodeWithText("Salvar").performClick()
        waitForNoText("Editar tarefa")
        val tasks = runBlocking { container.tasks.getAll() }
        assertEquals(listOf(id), tasks.map { it.id })
    }

    @Test
    @Config(qualifiers = "w411dp-h915dp")
    fun taskSheetClosesWhenTheTaskIsDeletedWhileOpen() {
        val container = closeAfterUi.register(AppContainer(ApplicationProvider.getApplicationContext()))
        val id = runBlocking { container.tasks.save(null, "Comprar pão", null, false, emptyList()) }
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                BrainScreen(
                    container = container,
                    onNewNote = {},
                    onOpenNote = {},
                    onNewLink = {},
                    onEditLink = {},
                )
            }
        }
        composeRule.onAllNodesWithText("Tarefas").onFirst().performClick()
        waitForText("Comprar pão")
        composeRule.onNodeWithText("Comprar pão").performClick()
        composeRule.onNodeWithText("Editar tarefa").assertExists()
        restoration.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithText("Editar tarefa").assertExists()

        runBlocking { container.tasks.delete(id) }

        waitForNoText("Editar tarefa")
        composeRule.onNodeWithText("Nova tarefa").assertDoesNotExist()
    }

    /**
     * Depois da morte do processo a tela volta com um ViewModel novo (`loaded = false`) e o estado salvo.
     * Cada composição ganha o seu próprio dono de ViewModels, como numa Activity recriada do zero.
     */
    @Composable
    private fun WithFreshViewModels(content: @Composable () -> Unit) {
        val owner = remember {
            object : ViewModelStoreOwner {
                override val viewModelStore = ViewModelStore()
            }
        }
        // Sem isto os coletores da ViewModel abandonada continuam vivos, inclusive depois de o banco fechar.
        DisposableEffect(owner) { onDispose { owner.viewModelStore.clear() } }
        CompositionLocalProvider(LocalViewModelStoreOwner provides owner, content = content)
    }

    @Test
    @Config(qualifiers = "w411dp-h915dp")
    fun typedTaskTextSurvivesTheLoadAfterRestoration() {
        val container = closeAfterUi.register(AppContainer(ApplicationProvider.getApplicationContext()))
        runBlocking { container.tasks.save(null, "Comprar pão", null, false, emptyList()) }
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                WithFreshViewModels {
                    BrainScreen(
                        container = container,
                        onNewNote = {},
                        onOpenNote = {},
                        onNewLink = {},
                        onEditLink = {},
                    )
                }
            }
        }
        composeRule.onAllNodesWithText("Tarefas").onFirst().performClick()
        waitForText("Comprar pão")
        composeRule.onNodeWithText("Comprar pão").performClick()
        composeRule.onNodeWithText("Editar tarefa").assertExists()
        // O primeiro campo da árvore é a busca: o da folha é o que já mostra o título da tarefa.
        composeRule.onNode(hasSetTextAction() and hasText("Comprar pão")).performTextReplacement("Comprar pão integral")

        // ViewModel novo: `loaded` volta a false e só passa a true quando o banco responde.
        restoration.emulateSavedInstanceStateRestore()

        waitForText("Comprar pão integral")
        composeRule.onNodeWithText("Editar tarefa").assertExists()
    }

    @Test
    @Config(qualifiers = "w411dp-h915dp")
    fun restoredSheetForAMissingTaskClosesAfterTheLoad() {
        val container = closeAfterUi.register(AppContainer(ApplicationProvider.getApplicationContext()))
        val id = runBlocking { container.tasks.save(null, "Comprar pão", null, false, emptyList()) }
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                WithFreshViewModels {
                    BrainScreen(
                        container = container,
                        onNewNote = {},
                        onOpenNote = {},
                        onNewLink = {},
                        onEditLink = {},
                    )
                }
            }
        }
        composeRule.onAllNodesWithText("Tarefas").onFirst().performClick()
        waitForText("Comprar pão")
        composeRule.onNodeWithText("Comprar pão").performClick()
        composeRule.onNodeWithText("Editar tarefa").assertExists()

        // A folha carrega pelo CaptureViewModel e não mostra nada quando o item não existe. A nota, que
        // aparece em "Tudo" pelo BrainViewModel novo, serve só de indício de que o banco já respondeu.
        runBlocking { container.notes.save(null, LocalDate.now(), null, "Carga concluída", emptyList()) }
        // A tarefa some enquanto o processo estava morto.
        runBlocking { container.tasks.delete(id) }
        restoration.emulateSavedInstanceStateRestore()

        // Antes da carga a folha nem é composta: conferir a ausência dela sem esperar passaria sempre.
        composeRule.waitForText("Carga concluída")
        composeRule.onNodeWithText("Editar tarefa").assertDoesNotExist()
        composeRule.onNodeWithText("Nova tarefa").assertDoesNotExist()
    }

    private fun manyNotesState(filter: BrainFilter = BrainFilter.ALL) = BrainUiState(
        today = today,
        filter = filter,
        feed = listOf(
            today to (0 until 40).map { i ->
                BrainItem.NoteItem(Note(i + 1L, today, "Nota $i", "corpo $i", emptyList(), emptyList(), 100L - i))
            },
        ),
    )

    @Test
    @Config(qualifiers = "w411dp-h915dp")
    fun switchingFromAllToNotesStartsAtTheTop() {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                var filter by remember { mutableStateOf(BrainFilter.ALL) }
                BrainContent(
                    state = manyNotesState(filter),
                    onSelectFilter = { filter = it },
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
        composeRule.onNodeWithText("Nota 0").assertIsDisplayed()
        composeRule.onNode(hasScrollAction() and !hasTestTag("brain_filter_row")).performScrollToNode(hasText("Nota 35"))
        composeRule.onNodeWithText("Nota 0").assertIsNotDisplayed()

        composeRule.onNodeWithText("Notas").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Nota 0").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w411dp-h915dp")
    fun allFilterScrollPositionSurvivesStateRestoration() {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                BrainContent(
                    state = manyNotesState(),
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
        composeRule.onNode(hasScrollAction() and !hasTestTag("brain_filter_row")).performScrollToNode(hasText("Nota 35"))
        composeRule.onNodeWithText("Nota 0").assertIsNotDisplayed()

        restoration.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Nota 35").assertIsDisplayed()
        composeRule.onNodeWithText("Nota 0").assertIsNotDisplayed()
    }

    @Test
    fun filterRowIsASelectableGroup() {
        setStateContent(BrainUiState(today = today))
        composeRule.onNodeWithTag("brain_filter_row")
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup))
    }
}

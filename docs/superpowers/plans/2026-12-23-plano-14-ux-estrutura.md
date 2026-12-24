# Plano 14: UX estrutural Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Completar tema e semântica, preservar o que está aberto ao girar, tornar as listas do Cérebro preguiçosas e adaptar o app a telas largas.

**Architecture:** Só camada de UI. As listas do Cérebro viram extensões de `LazyListScope`. A largura disponível decide entre barra inferior e trilho lateral, sem biblioteca nova.

**Tech Stack:** Kotlin, Compose M3, JUnit4 + Robolectric + Roborazzi.

**Spec:** `docs/superpowers/specs/2026-12-23-auditoria-ux.md` (E1–E6). Depende do Plano 13 concluído.

## Global Constraints
As mesmas do Plano 13 (`2026-12-23-plano-13-ux-uso-diario.md`).

## Review Focus
- Girar com a folha de edição aberta: continua editando o mesmo item, com o texto digitado, e não cria um novo. Task 3.
- Item apagado enquanto a folha restaurada aponta para ele: a folha fecha, sem quebrar. Task 3.
- Chaves duplicadas na `LazyColumn` (item em duas seções) derrubam o app. Task 4.
- Desfazer um deslize devolve a linha sem herdar o gesto da vizinha. Task 4.
- Teclado aberto em paisagem: o trilho continua e o campo focado fica visível. Task 5.

---

### Task 1: Papéis de cor completos (E1)

**Files:** Modify `ui/theme/Theme.kt`. Test `ui/theme/ThemeTest.kt`, `ColorContrastTest.kt`.

- [ ] **Teste** `noRoleFallsBackToMaterialBaseline`: para cada tema, nenhum destes papéis é igual ao de `lightColorScheme()`/`darkColorScheme()`: `inverseSurface`, `inverseOnSurface`, `inversePrimary`, `errorContainer`, `onErrorContainer`, `surfaceTint`, `surfaceDim`, `surfaceBright` (exceção: valor que coincide por ser branco puro).
- [ ] **Teste** de contraste ≥ 4,5: `inverseOnSurface`/`inverseSurface`, `inversePrimary`/`inverseSurface`, `onErrorContainer`/`errorContainer`.
- [ ] **Implementação**, com tokens existentes: `inverseSurface = ink`, `inverseOnSurface = paper`, `inversePrimary =` `action` do tema oposto, `errorContainer = overdueBadgeBackground` composto sobre `surface`, `onErrorContainer = overdueBadgeText`, `surfaceTint = action`, `surfaceDim = surfaceHigh`, `surfaceBright = surface`, `scrim = Color.Black`.
- [ ] Commit: `fix: define the remaining Material color roles`

### Task 2: Semântica e filtros (E2, E3)

**Files:** Create `ui/common/ScreenTitle.kt`. Modify `CheckInScreen.kt`, `ScaleQuestion.kt`, `ChoiceQuestion.kt`, `YesNoQuestion.kt`, `YesDetailQuestion.kt`, `BrainScreen.kt` e as telas que têm título próprio. Test dos mesmos arquivos.

**Interfaces — Produces:** `@Composable fun ScreenTitle(text: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.headlineLarge)` com `heading()`.

- [ ] **Testes:**
  - Título de Hoje, Dias, Cérebro, Progresso, Ajustes, pergunta do check-in e cabeçalho de dia do Cérebro têm `SemanticsProperties.Heading`.
  - A pergunta do check-in tem `LiveRegionMode.Polite`.
  - Opções de `ScaleQuestion` expõem `Role.RadioButton` e `selected`; o mesmo para as demais perguntas de escolha única (mantenha o papel já correto onde existir), dentro de `selectableGroup()`.
  - Chip "Mais" expõe `Role.DropdownList` e `stateDescription` com o filtro ativo ou "Mais filtros"; não expõe `RadioButton`.
  - Busca preenchida mantém `contentDescription` "Buscar no Cérebro".
  - Com `filter = DEBTS` a 360 dp e escala de fonte 1,3, o chip "Acertos" fica inteiro dentro de `brain_filter_row`.
- [ ] **Implementação:** guardar o `ScrollState` da faixa e animar até `maxValue` quando `filter` está em `BrainFilter.overflow` (reagindo também a mudança de `maxValue`). A altura do campo de busca passa de `height(48.dp)` para `heightIn(min = 48.dp)`. Os tamanhos dos títulos não mudam.
- [ ] Commit: `feat: expose headings, selection and live updates to screen readers`

### Task 3: Preservar folhas e diálogos ao girar (E4)

**Files:** Modify todos os `var … by remember { mutableStateOf` de folha, diálogo, seção expandida e texto digitado em `feature/` (Today, Brain, editores, listas, categorias, ajustes, `YesNoQuestion`). Test `BrainScreenTest`, `TodayScreenTest`, novo `feature/brain/tasks/TaskEditorSheetTest.kt`.

- [ ] **Testes** com `StateRestorationTester`: texto digitado e tags do `TaskEditorSheet` sobrevivem; `ListEditorDialog`, `WatchEditorSheet` e `DebtEditorSheet` também; editar tarefa, girar e salvar chama `onSave` com o mesmo `id`.
- [ ] **Implementação:** `rememberSaveable`, com `listSaver`/`Saver` onde o tipo não cabe em `Bundle`. No Cérebro guarde `editingTaskId`, `editingWatchId` e `editingDebtId` (`Long?`) e resolva o item pelo estado atual; id que não existe mais depois de o estado carregar fecha a folha. Enquanto o estado ainda carrega, não abra a folha vazia. Não converta menus suspensos, zoom de foto, acumulador de arraste, disponibilidade de biometria nem o token de atualização (`tokenInput` é segredo e não pode ir para o `Bundle`).
- [ ] Commit: `fix: keep open sheets and typed text across rotation`

### Task 4: Listas preguiçosas no Cérebro (E5)

**Files:** Modify `TasksList.kt`, `RemindersList.kt`, `ListsOverview.kt`, `WatchList.kt`, `DebtsScreen.kt`, `BrainScreen.kt`. Test `BrainScreenTest`, `DebtsScreenTest`.

**Interfaces — Produces:** `fun LazyListScope.tasksItems(...)`, `remindersItems(...)`, `listsItems(...)`, `watchItems(...)`, `debtsItems(...)`, com os parâmetros atuais de cada composable mais o estado de expansão içado para o chamador.

- [ ] **Testes:** com 500 tarefas pendentes, a última não existe na árvore antes de rolar e aparece após `performScrollToNode`; o mesmo para lembretes; os testes atuais de deslizar, desfazer, expandir e quitar continuam passando.
- [ ] **Implementação:** uma linha por `item`/`items`, com `key` prefixada por seção (`"pending_$id"`, `"done_$id"`, …) e `contentType`. Todas as listas compartilham o padding atual. Adapte `DebtsScreenTest` para hospedar `debtsItems` numa `LazyColumn`. Não mude a aparência.
- [ ] Commit: `perf: render brain lists lazily`

### Task 5: Telas largas (E6)

**Files:** Create `ui/common/AdaptiveWidth.kt`. Modify `ui/nav/AppNav.kt`. Test novo `ui/nav/AdaptiveNavigationTest.kt`, `BottomBarLayoutTest`.

**Interfaces — Produces:** `const val WIDE_LAYOUT_MIN_DP = 600`; `val CONTENT_MAX_WIDTH = 640.dp`; `fun usesNavigationRail(width: Dp): Boolean = width >= 600.dp`.

- [ ] **Testes:** 599 dp usa barra inferior, 600 dp usa trilho; em `w840dp-h1200dp` as cinco abas estão no trilho à esquerda (com `Role.Tab` e seleção), sem barra inferior, e o conteúdo tem no máximo 640 dp, centralizado no espaço restante; em `w800dp-h360dp-land` as cinco abas são alcançáveis (o trilho rola); em `w360dp` nada muda.
- [ ] **Implementação:** `BoxWithConstraints` em volta do `Scaffold`; trilho próprio de 88 dp com a mesma pílula `highlight`, ícones e rótulos da barra, respeitando recortes e barras do sistema. O limite de 640 dp vale para todas as rotas, exceto `PhotoViewerRoute`. A troca de largura não pode recriar o `NavHost` (mantenha-o na mesma posição da composição, para não perder a pilha). O trilho some nas mesmas rotas que hoje escondem a barra, mas não quando o teclado abre.
- [ ] Commit: `feat: adapt navigation and content width to large screens`

### Task 6: Verificação

- [ ] `./gradlew assembleDebug testDebugUnitTest lintDebug`; relate números reais.
- [ ] Regere as screenshots e confira. Adicione uma de Hoje em tablet (`w840dp-h1200dp`) ao `ReadmeScreenshots`. Commit: `docs: refresh screenshots`.

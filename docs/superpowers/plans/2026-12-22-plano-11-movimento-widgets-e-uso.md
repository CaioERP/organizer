# Plano 11: movimento, widgets, textos e melhorias 2 e 5 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Fechar a revisão de design: movimento e háptico, widgets na direção nova, textos e estados vazios, deslizar para concluir ou apagar com Desfazer (melhoria 2), "Sua semana" aos domingos (melhoria 5), e capturas em claro, escuro e fonte 1,3.

**Architecture:** UI e uma função pura de domínio para a semana. O deslizar usa uma ação adiada (o item some na hora e a gravação só acontece depois de 5 s, ou ao sair da tela), assim o Desfazer não precisa restaurar nada no banco. Nenhuma mudança de schema.

**Tech Stack:** Kotlin, Compose M3 (`SwipeToDismissBox`, `AnimatedContent`), Jetpack Glance, JUnit4 + Robolectric + Roborazzi.

**Spec:** `docs/superpowers/specs/2026-12-22-revisao-de-design.md`: §3 "Movimento", §2 "Widgets", §2 "Textos e estados vazios", G13, e §4 itens 2 e 5. **Depende dos Planos 9 e 10** já integrados.

## Global Constraints
- Leia `AGENTS.md`. Room na versão 1, sem dependência nova, sem rede.
- Durações só 120, 220 e 320 ms, com `EaseOutCubic` na entrada. Nada de confete.
- Textos em pt-BR em `strings.xml`, sentence case.
- Antes de cada commit: `./gradlew assembleDebug testDebugUnitTest` verde (`JAVA_HOME="/c/Program Files/Microsoft/jdk-21.0.12.101-hotspot"`, `ANDROID_HOME="C:/Android/Sdk"` em worktree).
- Commits Conventional Commits em inglês, terminando com `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.

## Review Focus
- Deslizar e sair da tela antes dos 5 s: a ação precisa ser gravada mesmo assim (no `onCleared` do ViewModel, em `NonCancellable`). Teste na Task 2.
- Deslizar dois itens seguidos: o primeiro é gravado na hora em que o segundo começa, e o Desfazer vale só para o último. Teste na Task 2.
- "Sua semana" com dias sem check-in ou sem a categoria de humor: a média ignora dias sem resposta; sem nenhum humor, o cartão mostra só os hábitos; semana sem nenhum check-in não mostra o cartão. Teste na Task 3.
- Animações com a escala de animação do sistema em 0 não podem travar nem atrasar a navegação (o Compose já respeita; não use `delay` para esperar animação). Conferido pelos testes de navegação existentes na Task 1.
- Widget em launcher antigo (API 26–30): o raio do sistema não existe; use 16 dp de fallback. Teste na Task 4.

---

### Task 1: Movimento e háptico

**Files:**
- Modify: `feature/checkin/CheckInScreen.kt`, `feature/checkin/CheckInDoneContent.kt`, `feature/today/TodayScreen.kt`, `feature/brain/tasks/TasksList.kt`, `feature/brain/reminders/RemindersList.kt`, `ui/nav/AppNav.kt`
- Create: `ui/theme/Motion.kt`
- Test: `app/src/test/java/com/personalorganizer/ui/theme/MotionTest.kt`, testes de tela existentes

**Interfaces:**
- Produces: `object Motion { const val SHORT = 120; const val MEDIUM = 220; const val LONG = 320; val enter: Easing = EaseOutCubic }` e `fun <T> Motion.tween(ms: Int): TweenSpec<T>`.

- [ ] **Step 1: Teste que falha** `MotionTest`: `Motion.SHORT == 120`, `MEDIUM == 220`, `LONG == 320`; e um teste de varredura dos fontes (como o `DesignTokensSourceTest`) que proíbe `tween(` com duração literal fora de `Motion.kt`.
- [ ] **Step 2: Rode e veja falhar.**
- [ ] **Step 3: Implementar** (spec §3 "Movimento"):
  - Passos do check-in: `AnimatedContent` por `index`, deslize horizontal de 24 dp e fade em 220 ms, com a direção invertida ao voltar.
  - Concluir tarefa, lembrete ou o check-in: o check desenha o traço em 180 ms (use `Motion.MEDIUM` arredondado; a spec cita 180 ms, use 220), a linha esmaece para `soft`, e `LocalHapticFeedback.current.performHapticFeedback(HapticFeedbackType.Confirm)` (se a constante não existir na versão do Compose, `LongPress`).
  - Sequência na tela final do check-in e no Hoje: o número rola com `AnimatedContent` vertical em 320 ms, uma vez por dia (guarde o último dia animado em `rememberSaveable`; não precisa persistir).
  - Troca de aba: crossfade de 120 ms no conteúdo e a pílula do indicador deslizando em 220 ms (`animateDpAsState` do deslocamento).
- [ ] **Step 4: Rode e veja passar;** depois o build completo.
- [ ] **Step 5: Commit** `feat: motion tokens, check-in transitions and haptic confirm`

### Task 2: Deslizar para concluir ou apagar, com Desfazer (melhoria 2)

**Files:**
- Create: `ui/common/PendingAction.kt`, `ui/common/SwipeRow.kt`
- Modify: `feature/brain/tasks/TasksList.kt`, `feature/brain/reminders/RemindersList.kt`, `feature/brain/debts/DebtsScreen.kt`, `feature/brain/BrainViewModel.kt` (ou o ViewModel que essas listas usam)
- Test: `app/src/test/java/com/personalorganizer/ui/common/PendingActionTest.kt`, testes de tela das 3 listas

**Interfaces:**
- Produces:
  - `class PendingActionQueue(private val scope: CoroutineScope, private val delayMs: Long = 5_000)`: `fun submit(key: String, commit: suspend () -> Unit)` (grava na hora a ação pendente anterior, se houver, e agenda esta), `fun undo(): Boolean` (cancela a pendente; true se havia uma), `suspend fun flush()` (grava a pendente agora), `val hidden: StateFlow<Set<String>>` (chaves que a UI deve esconder enquanto pendentes).
  - `@Composable fun SwipeRow(onSwipeRight: (() -> Unit)?, onSwipeLeft: (() -> Unit)?, rightLabel: String, leftLabel: String, content: @Composable () -> Unit)`: `SwipeToDismissBox`; o fundo da direita é `positive` com ícone `Check`, o da esquerda é `alert` com ícone `Delete`; e ações de acessibilidade (`customActions`) com os mesmos rótulos, para quem não desliza.
- Gestos: tarefas (direita = concluir, esquerda = apagar), lembretes (direita = feito; esquerda = apagar), acertos (direita = marcar como pago; esquerda = apagar). Cada ação mostra um snackbar de 5 s ("Tarefa concluída", "Tarefa apagada", …) com "Desfazer".

- [ ] **Step 1: Testes que falham** `PendingActionTest` (com `StandardTestDispatcher`/`runTest`):
  - `commitsAfterDelay`: depois de `submit`, nada é gravado antes de 5 s; aos 5 s, grava uma vez, e `hidden` volta a ficar vazio.
  - `undoCancels`: `submit` e depois `undo()` → nunca grava, `hidden` vazio.
  - `secondSubmitFlushesFirst`: `submit(a)` e logo `submit(b)` → `a` é gravado na hora; `undo()` cancela só `b`.
  - `flushCommitsNow`.
  - E nos testes de tela: deslizar uma tarefa para a direita (`performTouchInput { swipeRight() }`) esconde a linha e mostra "Desfazer"; tocar em "Desfazer" traz a linha de volta e o repositório não foi chamado.
- [ ] **Step 2: Rode e veja falhar.**
- [ ] **Step 3: Implementar** `PendingActionQueue`, `SwipeRow` e a ligação nas 3 listas. No ViewModel, crie a fila com `viewModelScope` e, em `onCleared()`, chame `flush()` dentro de `CoroutineScope(Dispatchers.IO + NonCancellable)` (o `viewModelScope` já está cancelado nessa hora).
- [ ] **Step 4: Rode e veja passar;** depois o build completo.
- [ ] **Step 5: Commit** `feat: swipe to complete or delete with undo`

### Task 3: "Sua semana" aos domingos (melhoria 5)

**Files:**
- Create: `domain/insights/WeekSummary.kt`
- Modify: `feature/today/TodayViewModel.kt`, `feature/today/TodayScreen.kt`
- Test: `app/src/test/java/com/personalorganizer/domain/insights/WeekSummaryTest.kt`, `TodayScreenTest.kt`

**Interfaces:**
- Produces:
  - `data class WeekDayData(val date: LocalDate, val checkInDone: Boolean, val moodLevel: Int?, val habitsDone: Int, val habitsTotal: Int)`.
  - `data class WeekSummary(val start: LocalDate, val end: LocalDate, val moodAverage: Double?, val habitsDone: Int, val habitsTotal: Int, val bestDay: LocalDate?)`.
  - `fun summarizeWeek(days: List<WeekDayData>): WeekSummary?`: `null` se nenhum dia tem check-in; média do humor só dos dias com humor (nível 0 a 4, como em `CalendarDay.moodLevel`); melhor dia = maior humor, e no empate o que tem mais hábitos feitos, e depois o mais recente.
  - `TodayUiState.week: WeekSummary?`, preenchido só quando hoje é domingo, com a semana de segunda a domingo, a partir de `DayOverviewRepository.observeMonth` (humor e check-in) e de `CheckInRepository` (hábitos), sem query nova.

- [ ] **Step 1: Testes que falham** `WeekSummaryTest`: semana sem check-in → `null`; humores `[2, null, 4, 3]` → média 3.0; empate de humor resolvido por hábitos e depois pela data; sem nenhum humor → `moodAverage == null` e `bestDay` pelo maior número de hábitos. `TodayScreenTest.weekCard_onlyOnSunday`: com `week` preenchido, aparece "Sua semana" com "Humor médio: Bom", "18 de 21 hábitos" e "Melhor dia: quarta"; com `week = null`, não aparece.
- [ ] **Step 2: Rode e veja falhar.**
- [ ] **Step 3: Implementar.** O cartão fica abaixo do check-in no Hoje, como seção sem borda com `SectionTitle("Sua semana")`; o humor médio é arredondado para o rótulo mais próximo da escala ("Péssimo"…"Ótimo"). Tudo calculado no aparelho.
- [ ] **Step 4: Rode e veja passar;** depois o build completo.
- [ ] **Step 5: Commit** `feat: weekly summary card on sundays`

### Task 4: Widgets

**Files:**
- Modify: `widget/WidgetTheme.kt`, `CheckInWidget.kt`, `CounterWidget.kt`, `YesNoWidget.kt`, `QuickCaptureWidget.kt`, `res/xml/widget_*_info.xml`
- Create: drawables vetoriais dos ícones usados nos widgets (`res/drawable/ic_widget_*.xml`, mesmos traços de `OrganizerIcons`)
- Test: `app/src/test/java/com/personalorganizer/widget/WidgetThemeTest.kt` (novo ou existente)

**Interfaces:**
- Produces: `fun widgetCornerRadius(sdkInt: Int): WidgetRadius` (ou equivalente) que escolhe `android.R.dimen.system_app_widget_background_radius` a partir da API 31 e 16 dp antes.

- [ ] **Step 1: Testes que falham:** `widgetCornerRadius(30)` é o fallback de 16 dp e `widgetCornerRadius(31)` usa o recurso do sistema; uma varredura dos fontes de `widget/` não encontra `fontSize = 11.sp` nem `fontSize = 10.sp`; as cores do widget vêm dos tokens novos (`action`, `ink`, `soft`, `surface`).
- [ ] **Step 2: Rode e veja falhar.**
- [ ] **Step 3: Implementar** (spec §2 "Widgets"): `appWidgetBackground()` e o raio do sistema com fallback; rótulos com 12 sp no mínimo e texto principal com 13 sp; números grandes (24 a 32 sp, Bold) e a cor `action`; ícones como drawable; `android:previewLayout` (API 31+) apontando para um layout XML simples de prévia de cada widget e `android:previewImage` com um drawable vetorial para APIs antigas.
- [ ] **Step 4: Rode e veja passar;** depois o build completo.
- [ ] **Step 5: Commit** `feat: widgets with system radius, readable labels and previews`

### Task 5: Textos, estados vazios e capturas finais

**Files:**
- Modify: `res/values/strings.xml` e as telas com estado vazio
- Create: `ui/common/EmptyState.kt`
- Modify: `app/src/test/java/com/personalorganizer/screenshots/ReadmeScreenshots.kt` (ou um arquivo novo de capturas) e `README.md` (se as capturas mudarem de nome)
- Test: `app/src/test/java/com/personalorganizer/StringsCopyTest.kt`

**Interfaces:**
- Produces: `@Composable fun EmptyState(icon: ImageVector, message: String, modifier: Modifier = Modifier)`: ícone de 64 dp em `line` e a frase em `bodyMedium`/`soft`, centralizados.

- [ ] **Step 1: Teste que falha** `StringsCopyTest` (lê `res/values/strings.xml`): nenhuma string contém "por aqui ainda", "Configurações", "resgate", "Marcar como pausa" ou "Preencher"; existe "Sem tarefas. Toque em + para anotar a primeira." e "Nenhuma data ainda. Aniversários aparecem aqui com contagem regressiva."; "recorde" sempre no formato "Recorde: %d dias".
- [ ] **Step 2: Rode e veja falhar.**
- [ ] **Step 3: Implementar** (spec §2 "Textos e estados vazios"): reescreva cada estado vazio como uma frase seguida da ação, usando `EmptyState` com o ícone do tipo; troque "Configurações" por "Ajustes" também no `README.md`.
- [ ] **Step 4: Capturas (G13):** acrescente ao teste de capturas variantes em escuro e em escala de fonte 1,3 das telas Hoje, Check-in, Dias, Cérebro e Ajustes, e uma captura do Hoje com o `AppNav` inteiro (barra inferior visível). Grave com `./gradlew recordRoborazziDebug -Pscreenshots`, confira as imagens e atualize o `README.md` se ele citar capturas novas.
- [ ] **Step 5:** `./gradlew assembleDebug testDebugUnitTest` verde.
- [ ] **Step 6: Commit** `docs: empty states, copy fixes and screenshots in dark and large font`

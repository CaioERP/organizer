# Plano 13: UX do uso diário Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Tornar claro o estado do check-in, do calendário e da tela Hoje, com controles visíveis nos dois temas.

**Architecture:** Só camada de UI e ViewModels. `OrganizerColors` ganha `outline` (contorno de controle, ≥ 3:1), separado de `line` (divisores). O "Desfazer" do Cérebro vira um helper em `ui/common`, usado também por Hoje.

**Tech Stack:** Kotlin, Compose M3, JUnit4 + Robolectric + Roborazzi.

**Spec:** `docs/superpowers/specs/2026-12-23-auditoria-ux.md` (U1–U6)

## Global Constraints
- Leia `AGENTS.md`. Nenhuma mudança de banco, de rede ou de dependência.
- Cores só por `MaterialTheme.colorScheme`/`MaterialTheme.organizerColors`. Sem emoji em elementos de interface. Alvos de toque ≥ 48 dp, texto ≥ 12 sp.
- Textos novos em pt-BR em `res/values/strings.xml`; reutilize os existentes.
- TDD: teste falhando, implementação, teste passando, commit por tarefa (Conventional Commits em inglês).
- Antes de cada commit: `./gradlew assembleDebug testDebugUnitTest` verde. Teste antigo só muda quando contradiz uma decisão deste plano.
- Não faça push, tag, release nem toque em `release-keystore/` ou `local.properties`.

## Review Focus
- Pergunta pulada e revisitada: "Próximo" fica habilitado, pois há registro. Task 1.
- Desfazer em Hoje e sair da tela antes de 5 s: a conclusão precisa ser gravada. Task 4.
- Dois lembretes concluídos em seguida: o primeiro é gravado, o Desfazer vale só para o segundo. Task 4.
- Dia futuro sem marcador continua inerte; com marcador, abre a página do dia. Task 3.
- "Hoje" sobre qualquer nível de humor, nos dois temas, continua legível. Task 3.

---

### Task 1: Check-in sem falso zero e Voltar coerente (U1, U2)

**Files:** Modify `feature/checkin/CheckInScreen.kt`, `res/values/strings.xml`. Test `feature/checkin/CheckInScreenTest.kt`.

- [ ] **Testes** em `CheckInScreenTest`:
  - `emptyNumberShowsDashInsteadOfZero`: pergunta numérica sem resposta mostra `–` e nenhum nó com texto `0`.
  - `nextIsDisabledUntilAnswered`: sem registro em `state.answers`, "Próximo" `assertIsNotEnabled()`; com resposta, `assertIsEnabled()`; com registro pulado (valor nulo), `assertIsEnabled()`; "Pular" sempre habilitado.
  - `systemBackGoesToPreviousQuestion`: com `index = 1`, `onBackPressedDispatcher.onBackPressed()` chama `onBack` uma vez e não `onClose`; com `index = 0`, o handler não intercepta.
- [ ] **Implementação:** `checkin_number_placeholder` = `–`. `Button` "Próximo": `enabled = state.answers[category.id] != null`, para todos os tipos que mostram esse botão. "Concluir" na última pergunta não muda. Em `CheckInContent`, `BackHandler(enabled = state.index > 0, onBack = onBack)`.
- [ ] Commit: `fix: make unanswered check-in questions explicit and align system back`

### Task 2: Contorno de controle visível (U3)

**Files:** Modify `ui/theme/Color.kt`, `ui/theme/Theme.kt` e os usos abaixo. Test `ui/theme/ColorContrastTest.kt`.

**Interfaces — Produces:** `OrganizerColors.outline: Color` (claro `#7F8496`, escuro `#757B91`).

- [ ] **Teste** `controlOutlineIsVisibleOnEverySurface`: `outline` com pelo menos 3,0 contra `paper`, `surface` e `surfaceHigh` nos dois temas. Se um valor não passar, ajuste a cor o mínimo necessário e anote no commit.
- [ ] **Teste** `materialOutlineRolesAreSplit` em `ThemeTest`: `colorScheme.outline == organizerColors.outline` e `colorScheme.outlineVariant == organizerColors.line`.
- [ ] **Implementação:** mapear `outline`/`outlineVariant` em `Theme.kt`. Depois percorrer todos os usos (`grep -rnE 'colorScheme\.outline|\.line\b' app/src/main/java`):
  - **Usam `outline`:** contorno de botão, campo, opção selecionável, chip, `StepButton`, `SegmentedControl`, `BrainSearchField`, `FilterPill`, interruptor.
  - **Usam `outlineVariant`/`line`:** todo `HorizontalDivider`, borda de cartão só decorativo ou de cartão de conteúdo (`DaySummaryCard`, `StreakBlock`, `ListsOverview`, grupos de `DebtsScreen`, cartões de `CategoriesScreen`), trilho de progresso, ícone de `EmptyState`, células do `MonthGrid`, barras de Progresso, alça de arraste.
- [ ] Commit: `fix: give controls a visible outline and keep dividers subtle`

### Task 3: Calendários legíveis e acessíveis (U4, U6)

**Files:** Modify `ui/theme/Color.kt`, `feature/days/MonthGrid.kt`, `DaysScreen.kt`, `DaysViewModel.kt`, `feature/progress/ProgressScreen.kt`, `res/values/strings.xml`. Create `feature/days/MoodLegend.kt`. Test `MonthGridTest`, `MonthGridClickTest`, `DaysViewModelTest`, `DaysScreenTest`, `ProgressScreenTest`, `ColorContrastTest`.

**Interfaces — Produces:**
- `@Composable internal fun calendarDayDescription(date: LocalDate, day: CalendarDay?, isToday: Boolean): String`
- `@Composable fun MoodLegend(modifier: Modifier = Modifier, extra: @Composable FlowRowScope.() -> Unit = {})` com os cinco humores e "Sem registro".

- [ ] **Testes:**
  - Descrição do dia, partes separadas por `, `: `"20 de dezembro, hoje, humor Bem, todos os hábitos, pausa, tem lembrete ou data"`; sem nada: `"3 de dezembro, sem registro"`; check-in sem humor: `"3 de dezembro, check-in feito"`. Dia futuro nunca diz "sem registro".
  - Célula expõe `Role.Button`, `selected` quando selecionada e a descrição acima; o número não é lido em duplicidade (`clearAndSetSemantics` no texto).
  - `futureDayWithMarkerIsClickable` e `futureDayWithoutMarkerIsNotClickable`.
  - `DaysViewModelTest`: a função de seleção devolve `true` (abrir a página) para dia futuro com `hasMarkers`, sem alterar `selected`; `false` para futuro sem marcador.
  - Página de dia futuro com lembrete mostra esse lembrete. Se `BrainDaySections` não mostrar algo que gera marcador, corrija ali.
  - `DaysScreenTest`: legenda com "Bem" (não "Bom"), "Sem registro" e "Lembrete ou data".
  - `ProgressScreenTest`: dias da semana, `MoodLegend` e célula com descrição `"20 de dezembro, humor Bem"`.
  - `ColorContrastTest.normalMoodIsDistinctFromEmpty`: `mood[2]` contra `line` ≥ 1,5 nos dois temas; `ink` contra cada `mood` e `paper` ≥ 2,0 no claro.
- [ ] **Implementação:**
  - `mood[2]` claro passa a `#B4B8C6`; o escuro só muda se o teste exigir.
  - Marcador de hoje: pílula com fundo `ink` e texto `paper`, em vez de `highlight`.
  - Check-in feito sem humor usa preenchimento `surfaceHigh` com contorno `line`.
  - `clickable(enabled = !isFuture || hasMarkers)`. Número futuro sem alfa reduzido abaixo de 4,5:1: use `onSurfaceVariant` puro.
  - Cabeçalhos D S T Q Q S S ganham `contentDescription` com o nome completo ("domingo"…).
  - Progresso: linha de dias da semana alinhada às colunas; "sem registro" vira contorno `line` de 1 dp sem preenchimento (o mesmo desenho no `MoodLegend`).
  - `days_legend_good` = `Bem`. Não altere rótulos gravados no banco.
- [ ] Commit: `feat: make calendars legible and accessible`

### Task 4: Hoje prioriza ação e permite desfazer (U5, U6)

**Files:** Create `ui/common/UndoSnackbar.kt`. Modify `feature/brain/BrainScreen.kt`, `feature/today/TodayScreen.kt`, `TodayViewModel.kt`, `feature/days/DayPageScreen.kt`. Test `TodayScreenTest`, `TodayViewModelTest`, `DayPageScreenTest`.

**Interfaces — Produces:** `class UndoAnnouncer { fun announce(@StringRes message: Int, onUndo: () -> Unit) }` e `@Composable fun rememberUndoAnnouncer(hostState: SnackbarHostState): UndoAnnouncer`, extraídos de `announce` em `BrainContent` com o mesmo comportamento (5 s, gesto novo cancela o anterior).

- [ ] **Testes:**
  - `TodayScreenTest`: "Para hoje" acima de "Sua semana" (`boundsInRoot.top`); tocar no texto do lembrete chama `onMarkReminderDone(id)`; depois aparece o snackbar com "Desfazer", e tocar nele chama `onUndoReminder`.
  - `TodayViewModelTest`: `markReminderDoneWithUndo(id)` esconde o lembrete na hora e grava só após o prazo; `undoPending()` restaura e não grava; segunda conclusão grava a primeira; `onCleared()` grava a pendente.
  - `DayPageScreenTest`: check-in com parte das respostas mostra "Continuar"; sem nenhuma, "Responder".
- [ ] **Implementação:** `TodayViewModel` usa `PendingActionQueue` como `BrainViewModel` (mesmo prazo, mesmo `onCleared`) e filtra `dueReminders` pelas chaves escondidas. A linha usa `Modifier.toggleable(role = Role.Checkbox)` e `Checkbox(onCheckedChange = null)`. `SnackbarHost` em Hoje fica a 84 dp da base, como no Cérebro. A ordem fica: check-in, dias perdidos, Para hoje, Sua semana, sequência, memória, salvos.
- [ ] Commit: `feat: prioritize due reminders on Today and allow undo`

### Task 5: Verificação

- [ ] `./gradlew assembleDebug testDebugUnitTest lintDebug`; relate números reais. Erro de lint anterior ao plano não se corrige, só se relata.
- [ ] `./gradlew recordRoborazziDebug -Pscreenshots`, confira visualmente Hoje, check-in numérico, Dias, Progresso e Ajustes, claro e escuro. Commit: `docs: refresh screenshots`.

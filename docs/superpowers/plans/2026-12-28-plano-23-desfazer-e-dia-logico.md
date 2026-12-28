# Plano 23: Desfazer e dia lógico Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** o Desfazer se comporta igual em todas as telas, e uma tela aberta às 4 h passa sozinha para o novo dia.

**Architecture:** a fila de ações adiadas passa a saber gravar já (`flushNow`), e dois efeitos de tela substituem os blocos repetidos. `LogicalDay` passa a emitir o dia; as telas deixam de reler o relógio ao voltar.

**Tech Stack:** Kotlin, Coroutines/Flow, Compose, JUnit4 + Robolectric.

**Spec:** `docs/superpowers/specs/2026-12-28-aprofundar-modulos-design.md` (itens 4 e 7; defeito 3)

**Depende de:** plano 22 concluído (`TestContainerRule`, `MutableClock`; ViewModels de Hoje e Cérebro já reduzidas).

## Global Constraints

- Sem novo acesso à rede, sem mudança no schema do Room, sem dependência nova.
- Commits em inglês, Conventional Commits. `P/` e `Q/` como no plano 22. Números de linha são aproximados.
- O Histórico não grava a exclusão pendente na rotação (plano 21, B.2).
- `TrainingViewModel.refreshNow()` também limpa `staleDismissedAt`: essa parte continua no ON_RESUME.

## Review Focus

1. Tocar em Desfazer logo depois de sair da tela: a ação já foi gravada e não volta pela metade. (Task 1)
2. Aparelho dormiu a noite toda com o app aberto: ao voltar, o dia está certo na hora, não até 1 min depois. (Task 3)
3. Fuso ou relógio do aparelho mudou para trás: o dia acompanha, sem espera negativa nem laço sem pausa. (Task 3)
4. Virada às 4 h com um lembrete esperando o Desfazer: ele continua escondido e é gravado uma vez. (Task 4)
5. Virada com a página de outro dia aberta: a página não muda de dia. (Task 4)

---

### Task 1: `flushNow` e folga padrão

**Files:**
- Modify: `P/ui/common/PendingAction.kt`; `P/feature/brain/BrainViewModel.kt`, `P/feature/today/TodayViewModel.kt`, `P/feature/training/TrainingViewModel.kt:321`, `P/feature/training/builder/WorkoutBuilderViewModel.kt:165`, `P/feature/training/history/HistoryViewModel.kt:97`, `P/feature/training/body/BodyViewModel.kt:123`, `P/feature/training/body/ProgressPhotosViewModel.kt:200`
- Test: `Q/ui/common/PendingActionTest.kt`

**Interfaces:**
- Produces:

```kotlin
const val UNDO_GRACE_MS = 500L
class PendingActionQueue(
    private val scope: CoroutineScope,
    private val delayMs: Long = UNDO_WINDOW_MS,
    private val graceMs: Long = UNDO_GRACE_MS,
    private val flushScope: CoroutineScope = scope,
    private val onError: (Throwable) -> Unit = { ... },
) {
    /** Grava já a ação pendente. Quando retorna, [undo] não vale mais para ela. */
    fun flushNow()
}
```

- [ ] **Step 1: Escreva os testes**

```kotlin
@Test fun flushNow_makesUndoUselessRightAway()   // commit suspende num CompletableDeferred; flushNow(); assertFalse(undo()); libera → commits == 1
@Test fun flushNow_worksAfterTheQueueScopeIsCancelled() // scope cancelado, flushScope vivo → commits == 1
@Test fun defaultWindow_includesTheGrace()       // aos 5_499 ms commits == 0; aos 5_501 ms commits == 1
```

- [ ] **Step 2: Rode e veja falhar** — `./gradlew testDebugUnitTest --tests "com.personalorganizer.ui.common.PendingActionTest"`. Esperado: não compila.
- [ ] **Step 3: Implemente** `flushNow` com `flushScope.launch(start = CoroutineStart.UNDISPATCHED) { flush() }`. A sessão e as telas de Treino, que hoje não têm folga, passam a ter a do padrão. Testes da fila que contam 5_000 ms exatos passam `graceMs = 0`; testes de tela ou ViewModel que esperam o prazo (ex.: `BodyScreenTest:329`) somam `UNDO_GRACE_MS`.
- [ ] **Step 4: Use nas sete ViewModels:** `fun flushPending() = pendingQueue.flushNow()`. Hoje e Cérebro passam `flushScope = appScope`. Apague as duas cópias de `UNDO_GRACE_MS`.
- [ ] **Step 5: Rode** `./gradlew testDebugUnitTest`. Esperado: tudo passa.
- [ ] **Step 6: Commit** — `git add -u app && git commit -m "fix: make a flushed action impossible to undo on every screen"`

### Task 2: Efeitos de tela do Desfazer

**Files:**
- Modify: `P/ui/common/UndoSnackbar.kt`; `TodayScreen.kt:150`, `BrainScreen.kt:134`, `TrainingScreen.kt:105-120`, `WorkoutBuilderScreen.kt:107-118`, `MeasurementHistoryScreen.kt:70`, `ProgressPhotosScreen.kt:182`, `HistoryScreen.kt:118-129`, `SessionScreen.kt:281`
- Test: `Q/ui/common/UndoEffectsTest.kt`; manter `PendingFlushOnStopTest.kt`

**Interfaces:**
- Produces:

```kotlin
/** Grava o que espera o Desfazer quando a tela para ou sai de cena. */
@Composable fun FlushPendingEffect(skipOnRotation: Boolean = false, flush: () -> Unit)
/** Fecha o snackbar quando a ação que ele oferecia desfazer já foi gravada. */
@Composable fun DismissUndoWhenSettled(announcer: UndoAnnouncer, hasPending: Boolean)
```

- [ ] **Step 1: Escreva os testes**

```kotlin
@Test fun flushes_onStop()                  // moveToState(CREATED) → flushes >= 1
@Test fun flushes_whenLeavingComposition()  // some da composição → flushes == 1
@Test fun usesTheLatestFlush()              // recompõe com outra lambda, sai → só a nova é chamada
@Test fun dismisses_onlyAfterItWasPending() // false → não fecha; true→false → o texto do snackbar some
```

- [ ] **Step 2: Rode e veja falhar** — `./gradlew testDebugUnitTest --tests "com.personalorganizer.ui.common.UndoEffectsTest"`. Esperado: não compila.
- [ ] **Step 3: Implemente** com `rememberUpdatedState(flush)`; `skipOnRotation` usa `context.findActivity()?.isChangingConfigurations`.
- [ ] **Step 4: Troque os blocos nas oito telas.** Histórico: `FlushPendingEffect(skipOnRotation = true, flush = vm::flushPending)` e mantém seu próprio `undoVisible`, que reanuncia após a rotação. Sessão: `flush = vm::flush`. `DismissUndoWhenSettled` entra em Treino, Montagem e Sessão. A chamada extra de `ProgressPhotosScreen:254` fica.
- [ ] **Step 5: Confira** — `grep -rn "onDispose { vm.flush" app/src/main/java`. Esperado: nenhuma linha.
- [ ] **Step 6: Rode** `./gradlew testDebugUnitTest`. Esperado: tudo passa.
- [ ] **Step 7: Commit** — `git add app && git commit -m "refactor: share the undo screen effects"`

### Task 3: `LogicalDay.observeToday`

**Files:**
- Modify: `P/core/time/LogicalDay.kt`, `P/data/repo/HistoryRepository.kt:39,296-305`, `P/MainActivity.kt`
- Test: `Q/core/time/LogicalDayTest.kt`

**Interfaces:**
- Produces:

```kotlin
class LogicalDay(clock: Clock, zone: () -> ZoneId = { ZoneId.systemDefault() }, private val waitContext: CoroutineContext = Dispatchers.Default) {
    fun observeToday(): Flow<LocalDate>
    /** O app voltou ou o relógio mudou: confere o dia agora. */
    fun recheck()
}
```

- [ ] **Step 1: Escreva os testes** com `MutableClock`, `waitContext = EmptyCoroutineContext` e `runTest`:

```kotlin
@Test fun observeToday_emitsTheNewDayAfterRollover() // 03:59:30 de 20/12 → [19/12]; relógio e tempo virtual +31 s → [19/12, 20/12]
@Test fun observeToday_doesNotRepeatTheSameDay()     // 10 min de tempo virtual às 12:00 → uma emissão
@Test fun recheck_emitsWithoutWaiting()              // relógio +1 dia; recheck(); runCurrent() → novo dia, sem avançar o tempo
@Test fun observeToday_followsTheClockBackwards()    // relógio −1 dia; recheck() → dia anterior
```

- [ ] **Step 2: Rode e veja falhar** — `./gradlew testDebugUnitTest --tests "com.personalorganizer.core.time.LogicalDayTest"`. Esperado: não compila.
- [ ] **Step 3: Implemente.** `rechecks` é um `MutableStateFlow(0)`. A espera sai do contexto de quem coleta para que `advanceUntilIdle()` dos testes de ViewModel termine:

```kotlin
fun observeToday(): Flow<LocalDate> = flow {
    while (true) {
        val seen = rechecks.value
        emit(today())
        val wait = (nextRollover().toEpochMilli() - nowMillis()).coerceIn(1, MAX_DAY_CHECK_MS)
        withContext(waitContext) { withTimeoutOrNull(wait) { rechecks.first { it != seen } } }
    }
}.distinctUntilChanged()
```

`MAX_DAY_CHECK_MS = 60_000L` substitui `MAX_WEEK_CHECK_MS`. `HistoryRepository.observeWeekStart()` vira `logicalDay.observeToday().map { it.weekStart() }.distinctUntilChanged()`. `MainActivity.onResume()` chama `container.logicalDay.recheck()`.
- [ ] **Step 4: Rode** `./gradlew testDebugUnitTest`. Esperado: tudo passa. Se um teste de `HistoryRepository` contava com o `delay` no tempo virtual, monte o `LogicalDay` dele com `waitContext = EmptyCoroutineContext`.
- [ ] **Step 5: Commit** — `git add -u app && git commit -m "feat: let screens observe the logical day"`

### Task 4: Telas seguem o dia

**Files:**
- Modify: `TodayViewModel.kt:97-104,222-235` e `TodayScreen.kt:147`; `BrainViewModel.kt:136,290` e `BrainScreen.kt:131`; `ProgressViewModel.kt:49,98` e `ProgressScreen.kt:80`; `DaysViewModel.kt:52,80` e `DaysScreen.kt:73`; `DayPageViewModel.kt:41,82` e `DayPageScreen.kt:69`; `TrainingViewModel.kt:92,128,164`; `P/feature/brain/DaySections.kt:90`; `WorkoutDaySection.kt:48`
- Modify (padrões `LocalDate.now()`): `CheckInDoneContent.kt:45`, `EvolutionViewModel.kt:24`, `HistoryViewModel.kt:40`, `SessionEditorViewModel.kt:85,86`, `TrainingViewModel.kt:66`
- Test: `TodayViewModelTest`, `DaysViewModelTest`, `DayPageViewModelTest`, `ProgressViewModelTest`, `BrainViewModelTest`

**Interfaces:**
- Consumes: `LogicalDay.observeToday()`, `recheck()` (Task 3).

- [ ] **Step 1: Escreva os testes** — em cada uma das cinco ViewModels, com a tela coletando `state`. O novo dia chega por outra thread: espere com `state.first { ... }`, não leia `state.value` logo após `recheck()`:

```kotlin
@Test fun stateFollowsTheDayWithoutReopening()  // MutableClock +1 dia; logicalDay.recheck() → state.today == dia seguinte
// TodayViewModelTest
@Test fun rollover_keepsAPendingReminderHidden() // markReminderDoneWithUndo; vira o dia → ausente de dueReminders; prazo → um só log DONE
// DayPageViewModelTest
@Test fun rollover_keepsTheOpenedPage()          // página de 18/12; vira o dia → state continua em 18/12
// DaysViewModelTest
@Test fun rollover_keepsTheChosenMonth()         // mês trocado para novembro; vira o dia → continua novembro
```

- [ ] **Step 2: Rode e veja falhar** — `./gradlew testDebugUnitTest --tests "com.personalorganizer.feature.today.TodayViewModelTest" --tests "com.personalorganizer.feature.days.*" --tests "com.personalorganizer.feature.progress.ProgressViewModelTest" --tests "com.personalorganizer.feature.brain.BrainViewModelTest"`. Esperado: `today` continua no dia antigo.
- [ ] **Step 3: Implemente.** Troque `todayFlow`/`refreshTrigger`/`refreshTick` por `logicalDay.observeToday()` e apague `refresh`/`refreshToday` e os ON_RESUME que só os chamavam; os testes antigos dessas funções são trocados pelos do Step 1. Em Hoje, `setPaused` usa o dia do estado e, em `OutsideCheckInWindow`, chama `logicalDay.recheck()`. Treino combina `observeToday()` com `refreshTick` e mantém `refreshNow()`. Nas duas seções de dia, `remember(container) { container.logicalDay.observeToday() }.collectAsState(container.logicalDay.today())`.
- [ ] **Step 4: Remova os padrões `LocalDate.now()`:** o parâmetro passa a ser obrigatório; prévias e testes passam uma data fixa. Confira com `grep -rn "LocalDate.now()" app/src/main/java/com/personalorganizer/feature`. Esperado: nenhuma linha.
- [ ] **Step 5: Rode** `./gradlew assembleDebug testDebugUnitTest`. Esperado: tudo passa.
- [ ] **Step 6: Commit** — `git add -u app && git commit -m "fix: move open screens to the new day at the rollover"`

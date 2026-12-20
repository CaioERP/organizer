# Plano 3 — Dias, página do dia, Progresso e "Neste dia" — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** As abas Dias e Progresso deixam de ser "Em breve": calendário mensal pintado pelo humor, página de cada dia, progresso por hábito e o cartão "Neste dia" na tela Hoje.

**Architecture:** Um `DayOverviewRepository` monta o resumo de cada dia a partir de check-in, entries e sequências. Os planos 4 e 5 acrescentam conteúdo aos dias (notas, lembretes, datas…) por pontos de extensão definidos aqui: `DayMarkerSource` (marcadores no calendário), `OnThisDayCounter` (contagens no "Neste dia") e um slot de seções na página do dia. A regra de "dia cumprido por hábito" sai do `StreakRepository` para funções reaproveitáveis.

**Tech Stack:** o mesmo dos planos anteriores.

**Spec:** `docs/superpowers/specs/2026-12-19-habit-tracker-design.md` (5.9, 5.10 item 7, 5.11)

**Pré-requisito:** plano 2 concluído.

## Global Constraints

- Tudo dos planos 1 e 2 continua valendo.
- A cor do dia no calendário vem **só** da categoria de catálogo `humor` (`catalogKey == "humor"`), e só se ela foi respondida naquele dia; escalas criadas pelo usuário não pintam o calendário (spec 5.9).
- Sem humor: cinza neutro (`Palette.line`) se o check-in foi concluído; vazio se não.
- Ponto de "todos os hábitos cumpridos": só com pelo menos um hábito aplicável no dia e todos cumpridos.
- Calendário começa no domingo.
- "Neste dia" usa **exatamente** 1 mês ou 1 ano atrás; se a data não existir (31 → mês de 30 dias; 29/02 em ano não bissexto), não mostra. Com os dois, mostra o de 1 ano.
- Nenhuma entidade nova no banco.

## Review Focus

1. **Mês que precisa de 6 semanas** (ex.: agosto de 2026, que começa num sábado): o grid mostra 6 linhas sem cortar o dia 31 (Task 2).
2. **Dia futuro tocado no calendário**: abre a página do dia sem check-in nem pausa (só o slot de extensões, que os planos 4/5 usam para lembretes futuros) (Task 3).
3. **Categoria arquivada com respostas antigas**: continua aparecendo na página dos dias passados em que foi respondida (Task 3).
4. **Primeiro uso, sem histórico**: Progresso mostra sequência 0 e linhas vazias sem erro (Task 4).
5. **"Neste dia" em 31 de março**: "1 mês atrás" arredondaria para 28/02 e não deve aparecer (Task 5).

---

### Task 1: Resumo de dias e marcadores

**Files:**
- Create: `app/src/main/java/com/personalorganizer/data/repo/DayOverviewRepository.kt`, `app/src/main/java/com/personalorganizer/domain/habit/DayMarks.kt`
- Modify: `data/repo/StreakRepository.kt` (passa a usar `DayMarks`), `AppContainer.kt`
- Test: `app/src/test/java/com/personalorganizer/data/repo/DayOverviewRepositoryTest.kt`, `app/src/test/java/com/personalorganizer/domain/habit/DayMarksTest.kt`

**Interfaces:**
- Produces:

```kotlin
// DayMarks.kt — extraído da lógica que já existe no StreakRepository
fun habitMark(category: Category, day: LocalDate, today: LocalDate, entry: EntryEntity?, paused: Boolean): DayMark
fun checkInMark(day: LocalDate, today: LocalDate, dayEntity: DayEntity?): DayMark

data class CalendarDay(val date: LocalDate, val moodLevel: Int?, val checkInDone: Boolean, val allHabitsDone: Boolean,
                       val paused: Boolean, val hasMarkers: Boolean, val isFuture: Boolean)
fun interface DayMarkerSource { suspend fun daysWithMarkers(from: LocalDate, to: LocalDate): Set<LocalDate> }

class DayOverviewRepository(db: AppDatabase, logicalDay: LogicalDay, categories: CategoryRepository, markerSources: () -> List<DayMarkerSource>) {
  fun observeMonth(month: YearMonth): Flow<List<CalendarDay>>   // um item por dia do mês
  suspend fun habitMarks(category: Category, from: LocalDate, to: LocalDate): Map<LocalDate, DayMark>
  suspend fun moodLevels(from: LocalDate, to: LocalDate): Map<LocalDate, Int>
}
// AppContainer: val dayMarkerSources = mutableListOf<DayMarkerSource>(); val dayOverview = DayOverviewRepository(..., { dayMarkerSources })
```

- [ ] **Step 1: Testes** — DayMarks: a suíte `StreakRepositoryTest` existente continua passando. DayOverview: `month_hasOneItemPerDay` (dezembro → 31), `moodColorsOnlyFromCatalogHumor` (escala própria respondida não gera `moodLevel`), `noMood_butCompleted_isNeutral` (`moodLevel == null && checkInDone`), `allHabitsDone_requiresAtLeastOneHabit`, `allHabitsDone_falseWhenOneMissed`, `pausedDayFlagged`, `futureDaysFlagged`, `markersFromSources` (fonte falsa marcando o dia 20 → `hasMarkers` só no 20).
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*DayOverviewRepositoryTest" --tests "*DayMarksTest" --tests "*StreakRepositoryTest"` · FAIL
- [ ] **Step 3: Implementar**
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: day overview and calendar data"`

---

### Task 2: Aba Dias (calendário)

**Files:**
- Create: `app/src/main/java/com/personalorganizer/feature/days/DaysScreen.kt`, `DaysViewModel.kt`, `MonthGrid.kt`
- Modify: `ui/nav/AppNav.kt` (`DaysRoute` usa `DaysScreen`; nova rota `DayRoute`)
- Test: `app/src/test/java/com/personalorganizer/feature/days/MonthGridTest.kt`, `DaysViewModelTest.kt`, `DaysScreenTest.kt`

**Interfaces:**
- Consumes: `DayOverviewRepository.observeMonth`.
- Produces:
  - `fun monthCells(month: YearMonth): List<LocalDate?>` — `null` nas casas vazias (domingo primeiro), tamanho múltiplo de 7.
  - `class DaysViewModel(...)` com `state: StateFlow<DaysUiState>` (`month: YearMonth`, `days: List<CalendarDay>`); `previousMonth()`, `nextMonth()`; começa no mês do dia lógico atual.
  - `@Serializable data class DayRoute(val epochDay: Long)`.

Visual conforme o "Histórico" de `mockups/telas-v1.html`: "Dezembro 2026", setas ‹ ›, cabeçalho D S T Q Q S S, número do dia, fundo `Palette.mood[level-1]` ou neutro, ponto quando `allHabitsDone`, pausa com borda tracejada, contorno no dia de hoje, losango pequeno quando `hasMarkers`. Legenda: Péssimo, Normal, Ótimo, "Todos os hábitos", "Pausa". Tocar num dia → `DayRoute`.

- [ ] **Step 1: Testes** — `monthCells_december2026_startsOnTuesday` (2 nulos antes do dia 1), `monthCells_august2026_hasSixWeeks` (42 casas), `vm_navigatesMonths`, `screen_showsMonthTitle` ("Dezembro 2026"), `screen_tapDayOpensDayRoute`.
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*MonthGridTest" --tests "*Days*"` · FAIL
- [ ] **Step 3: Implementar**
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: days calendar tab"`

---

### Task 3: Página do dia

**Files:**
- Create: `app/src/main/java/com/personalorganizer/feature/days/DayPageScreen.kt`, `DayPageViewModel.kt`, `AnswerFormat.kt`
- Modify: `ui/nav/AppNav.kt`
- Test: `app/src/test/java/com/personalorganizer/feature/days/AnswerFormatTest.kt`, `DayPageViewModelTest.kt`, `DayPageScreenTest.kt`

**Interfaces:**
- Consumes: `CheckInRepository.observeDay/setPaused/canEditAnswers`, `CategoryRepository.observeAll()`, `formatNumber`, `formatLongDate`.
- Produces:
  - `fun formatAnswer(category: Category, answer: Answer?): String` — Sim/Não: "Sim"/"Não"; Número: `formatNumber(v) + " " + unit` ("2000 ml", "1,5 h"); Escala: rótulo do nível ("Bem"); Texto: o texto; Lista: a opção; Sim + detalhe: "Não", "Sim", "Caminhada", "Caminhada, 30 min"; pulado: "Pulado"; sem resposta: "—".
  - `DayPageViewModel(day: LocalDate, ...)` com `state: StateFlow<DayPageUiState>` (`day`, `rows: List<Pair<Category, Answer?>>` = categorias do dia **mais** arquivadas com resposta nesse dia, `completed`, `paused`, `canEdit`, `canPause` (janela de 3 dias), `isFuture`); `setPaused(Boolean)`.
  - `@Composable fun DayPageScreen(viewModel, onEditCheckIn: (LocalDate) -> Unit, onNavigateDay: (LocalDate) -> Unit, extraSections: @Composable ColumnScope.(LocalDate) -> Unit = {})` — `extraSections` é o slot que os planos 4 e 5 preenchem. `AppNav` passa vazio por enquanto.

Visual conforme `mockups/telas-v2.html` ("Página do dia"): setas ‹ › com dia da semana e data; bloco "Check-in" em grade de 2 colunas (nome + resposta); resumo do dia (categoria `resumo`) em citação; "Editar" (se `canEdit`) ou "Preencher" (dentro da janela e não concluído); "Marcar como pausa"/"Desfazer pausa" (se `canPause`). Dia futuro esconde check-in e pausa.

- [ ] **Step 1: Testes** — AnswerFormat: um teste por tipo, `skipped_isPulado`, `missing_isDash`, `number_decimalUsesComma` ("1,5 h"). VM: `rows_includeArchivedWithAnswer`, `canPause_onlyInsideWindow`, `canEdit_oldCompletedDay`, `futureDay_flags`. Tela: `futureDay_hidesCheckInAndPause`, `arrowsNavigateDays`.
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*AnswerFormatTest" --tests "*DayPage*"` · FAIL
- [ ] **Step 3: Implementar**
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: day page"`

---

### Task 4: Aba Progresso

**Files:**
- Create: `app/src/main/java/com/personalorganizer/feature/progress/ProgressScreen.kt`, `ProgressViewModel.kt`
- Modify: `ui/nav/AppNav.kt`
- Test: `app/src/test/java/com/personalorganizer/feature/progress/ProgressViewModelTest.kt`, `ProgressScreenTest.kt`

**Interfaces:**
- Consumes: `StreakRepository.observeSummary()`, `DayOverviewRepository.habitMarks/moodLevels`.
- Produces: `ProgressViewModel` com `state: StateFlow<ProgressUiState>`: `checkIn: Streak`, `moodStrip: List<Int?>` (30 posições, da mais antiga até hoje; vazio se Humor não estiver ativa), `habits: List<HabitRow>`, `HabitRow(category: Category, last14: List<DayMark>, streak: Streak)`.

Visual conforme `mockups/telas-v2.html` ("Progresso"): cartões "🔥 N / dias seguidos de check-in" e "N / sua maior sequência"; "Humor nos últimos 30 dias" (30 blocos); "Hábitos, últimos 14 dias": nome com emoji; à direita "🔥 N" (diário com sequência > 0), "N de M na semana" (semanal) ou "recorde N"; 14 quadradinhos (cumprido na cor da categoria, perdido em `Palette.line`, não aplicável vazado).

- [ ] **Step 1: Testes** — VM: `moodStrip_has30Slots`, `moodStrip_emptyWhenHumorInactive`, `habitRow_has14Marks`, `weeklyHabit_showsWeekProgress`, `firstUse_emptyButNoCrash`. Tela: `showsCheckInAndBest`, `weeklyRow_showsNdeMNaSemana`.
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*Progress*"` · FAIL
- [ ] **Step 3: Implementar**
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: progress tab"`

---

### Task 5: "Neste dia" na tela Hoje

**Files:**
- Create: `app/src/main/java/com/personalorganizer/data/repo/OnThisDayRepository.kt`
- Modify: `feature/today/TodayViewModel.kt`, `TodayScreen.kt`, `AppContainer.kt`
- Test: `app/src/test/java/com/personalorganizer/data/repo/OnThisDayRepositoryTest.kt`, `feature/today/TodayScreenTest.kt` (acrescentar)

**Interfaces:**
- Produces:

```kotlin
enum class OnThisDayKind { ONE_MONTH, ONE_YEAR }
data class OnThisDay(val day: LocalDate, val kind: OnThisDayKind, val moodLevel: Int?, val moodLabel: String?, val summary: String?, val extraCounts: Map<String, Int>)
fun interface OnThisDayCounter { suspend fun counts(day: LocalDate): Map<String, Int> }   // o plano 4 registra "notas" e "links"
fun exactlyBefore(today: LocalDate, kind: OnThisDayKind): LocalDate?   // null quando a data não existe
class OnThisDayRepository(db: AppDatabase, categories: CategoryRepository, counters: () -> List<OnThisDayCounter>) { suspend fun find(today: LocalDate): OnThisDay? }
// AppContainer: val onThisDayCounters = mutableListOf<OnThisDayCounter>()
```
"Tem registro" = check-in concluído, ou alguma resposta, ou alguma contagem > 0.

Cartão na tela Hoje (spec 5.10, item 7): "Há 1 ano" / "Há 1 mês", data longa, rosto do humor + rótulo, resumo do dia (se houver) e, quando houver, "2 notas · 1 link". Tocar abre `DayRoute`.

- [ ] **Step 1: Testes** — `exactlyBefore_march31_oneMonth_isNull`, `exactlyBefore_leapDay_oneYear_isNull` (2028-02-29), `exactlyBefore_normal` (2026-12-19 → 2026-11-19 e 2025-12-19), `find_prefersOneYear`, `find_nullWhenNothingRecorded`, `find_includesSummaryAndMood`, `find_usesCounters`. Tela: `onThisDayCard_shownWhenPresent`, `onThisDayCard_hiddenWhenNull`.
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*OnThisDay*" --tests "*TodayScreenTest"` · FAIL
- [ ] **Step 3: Implementar**
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: on this day card"`

---

### Task 6: Verificação

- [ ] **Step 1:** `./gradlew clean assembleDebug testDebugUnitTest lintDebug` · BUILD SUCCESSFUL, nenhum teste falhando.
- [ ] **Step 2:** `git status` limpo.

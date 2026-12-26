# Plano 18: Treino, etapa 4 (histórico, evolução e exportação)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** a pessoa revê e corrige treinos passados, vê o recorde e o gráfico de cada exercício, quantas séries fez por músculo na semana, e leva tudo para uma planilha.

**Architecture:** `HistoryRepository` lê só treinos encerrados e grava uma correção inteira de uma vez, a partir de um rascunho. Recordes, pontos do gráfico, força estimada e séries por músculo são funções puras calculadas na leitura, nunca gravadas: corrigir ou apagar um treino corrige tudo. O gráfico é um `Canvas` próprio, com a geometria separada em funções puras.

**Tech Stack:** Kotlin, Room 2.8.5, Jetpack Compose (Material 3), Navigation Compose, JUnit4 + Robolectric + Roborazzi.

**Spec:** `docs/superpowers/specs/2026-12-24-treino-design.md` (5.6 e 5.7) e `docs/superpowers/specs/2026-12-24-treino-ui.md` (0, 1, 5, 6 e 9).

## Global Constraints

- 100% offline, nenhuma dependência nova. Nenhuma mudança de schema: banco na versão 2, `app/schemas/.../2.json` intacto.
- Carga em gramas, distância em metros, tempo em segundos (`Int`). Só treinos com `endedAt` contam aqui; o que está em andamento fica de fora de tudo.
- Séries de aquecimento nunca contam em recorde, gráfico, força estimada ou séries por músculo.
- O treino pertence ao dia lógico (vira às 4 h); a semana começa no domingo.
- Isso fica na aba Treino. A aba Progresso continua só sobre hábitos.
- Textos em pt-BR em `strings.xml`, metadados com vírgula, sem ponto médio. Nenhum hex, raio ou duração literal: `organizerColors`, `Space`, `MaterialTheme.shapes`, `Motion`. Números em `OrganizerTextStyles.numeric`.
- Alvo mínimo 48 dp; 56 dp em botão de largura total. `heightIn`, nunca `height`, em volta de texto. Funciona em 360 dp com `fontScale` 1,3 e 2,0, claro e escuro.
- Estado vazio só depois que o banco respondeu.
- Commits em inglês (Conventional Commits), terminando com `Co-Authored-By: Claude Code <noreply@anthropic.com>`.
- Cada tarefa termina com `./gradlew assembleDebug testDebugUnitTest` passando.

## Review Focus

1. Treino que passa da meia-noite ou começa às 2 h: data, duração e horário certos ao mostrar e ao corrigir (Tasks 1 e 2).
2. Corrigir uma carga digitada errada (400 em vez de 40): recorde e gráfico voltam ao certo (Tasks 1 e 3).
3. Exercício com um treino só, com todos os valores iguais ou com anos de treinos: gráfico legível (Task 3).
4. Exercício escondido ou apagado da lista: o histórico e a evolução dele continuam abrindo (Tasks 1 e 4).
5. Nome com `;`, aspas ou quebra de linha: a planilha abre com as colunas certas (Task 5).

## Decisões deste plano

- A correção é feita num rascunho e só vale ao tocar em "Salvar", numa transação. Sair com mudanças pergunta antes.
- Data = dia lógico. Início antes das 4 h cai no dia de calendário seguinte ao dia lógico; fim menor que o início é o dia seguinte. Data futura não é escolhível.
- Mudar a data mantém os horários. Para lançar um treino feito sem o celular: fazer o treino no app, finalizar e mudar a data e o horário.
- `lastTime` e `best` de um treino (plano 17) consideram só treinos anteriores a ele, pela ordem (dia lógico, início). Assim o detalhe de um treino antigo mostra os recordes daquele dia.
- Peso do corpo: se alguma série do histórico tem carga, o gráfico é "Maior carga extra por treino (kg)"; senão, "Mais repetições por treino".
- Força estimada só em `LOAD_REPS`, com carga maior que zero e de 1 a 12 repetições. Com 1 repetição, é a própria carga: aplicar a fórmula ali daria mais do que a pessoa levantou. Mostra a maior do histórico.
- A exportação sai da etapa 6 da spec e entra aqui, porque depende só do histórico.
- A tela do exercício é aberta pela Evolução, pelo detalhe do histórico e pelo menu da lista de exercícios. Na tela de treino não há atalho (UI, 9.7).

---

### Task 1: Leitura e correção do histórico, e as contas da evolução

**Files:**
- Create: `domain/workout/Evolution.kt`, `data/db/HistoryDao.kt`, `data/repo/HistoryRepository.kt`
- Modify: `data/db/AppDatabase.kt` (`abstract fun history(): HistoryDao`), `AppContainer.kt` (`val history: HistoryRepository`), `data/repo/SessionRepository.kt` (só se `lastTime`/`best` ainda não forem limitados a treinos anteriores)
- Test: `domain/workout/EvolutionTest.kt`, `data/repo/HistoryRepositoryTest.kt`

**Interfaces:**
- Consumes: `WorkoutSession`, `SessionExercise`, `SessionSet`, `SetValues`, `RecordKind`, `missingValue` (plano 17); `LogicalDay`, `LocalDate.weekStart()`.
- Produces:

```kotlin
data class HistoryEntry(val id: Long, val name: String, val day: LocalDate, val startedAt: Long, val endedAt: Long)
data class DraftSet(val id: Long?, val warmup: Boolean, val values: SetValues)
data class DraftExercise(val id: Long?, val exerciseId: Long, val name: String, val type: ExerciseType, val sets: List<DraftSet>)
data class SessionDraft(val sessionId: Long, val day: LocalDate, val start: LocalTime, val end: LocalTime, val exercises: List<DraftExercise>)
sealed interface SaveDraftResult { data object Saved : SaveDraftResult; data object Gone : SaveDraftResult; data class Invalid(val reason: DraftProblem) : SaveDraftResult }
enum class DraftProblem { NO_SETS, MISSING_VALUE, FUTURE_DAY }

data class SetOnDay(val sessionId: Long, val day: LocalDate, val startedAt: Long, val warmup: Boolean, val values: SetValues)
data class ExerciseHistory(val exerciseId: Long, val name: String, val muscle: MuscleGroup, val type: ExerciseType, val sets: List<SetOnDay>)
data class ExerciseHistoryRow(val exerciseId: Long, val name: String, val type: ExerciseType, val lastDay: LocalDate, val record: SetValues?)

enum class ChartMeasure { LOAD, EXTRA_LOAD, REPS, TIME, DISTANCE }
/** [value] nulo = treino sem esse dado: interrompe a linha. */
data class ChartPoint(val sessionId: Long, val day: LocalDate, val value: Int?)
data class ChartSeries(val measure: ChartMeasure, val points: List<ChartPoint>, val recordIndex: Int?)

// Evolution.kt, funções puras
fun chartSeries(history: ExerciseHistory): List<ChartSeries>          // cardio: distância e tempo, nessa ordem, só as que têm dado
fun recordSet(type: ExerciseType, sets: List<SetOnDay>): SetOnDay?     // o mais antigo em caso de empate
fun estimatedMaxGrams(loadGrams: Int, reps: Int): Int?                 // null fora de 1..12 ou carga 0
fun bestEstimatedMax(history: ExerciseHistory): Int?
fun setsByMuscle(sets: List<Pair<MuscleGroup, SetOnDay>>, weekStart: LocalDate): Map<MuscleGroup, Int>

class HistoryRepository(db: AppDatabase, logicalDay: LogicalDay) {
    fun observeEntries(): Flow<List<HistoryEntry>>                      // mais recente primeiro
    fun observeExercise(exerciseId: Long): Flow<ExerciseHistory?>       // null se nunca foi feito
    fun observeExercisesDone(): Flow<List<ExerciseHistoryRow>>          // último dia, depois nome
    fun observeWeekSets(): Flow<Map<MuscleGroup, Int>>                  // semana do dia lógico atual
    suspend fun draftOf(sessionId: Long): SessionDraft?
    suspend fun save(draft: SessionDraft): SaveDraftResult
    suspend fun delete(sessionId: Long)
}
```

Regras:
- `save` preserva o que não mudou (`supersetWithNext`, alvos, `confirmedAt` das séries que já existiam), refaz posições, apaga exercício que ficou sem série e desfaz par sem parceiro. Série nova recebe `confirmedAt` = fim do treino. `MISSING_VALUE` usa `missingValue`.
- Exercício acrescentado copia nome, grupo, tipo e descanso padrão, como em `SessionRepository.addExercises`.
- `observeWeekSets` muda de semana na virada do dia lógico, sem reabrir a tela (padrão de `nextRollover()`).

- [ ] **Step 1: testes que falham**
  - `EvolutionTest`: `load_seriesIsHighestPerWorkout`; `bodyweight_withoutLoad_usesReps`; `bodyweight_withSomeLoad_usesExtraLoad`; `cardio_missingDistance_isGapNotZero`; `cardio_onlyTime_hasOneSeries`; `warmup_isIgnoredEverywhere`; `record_sameLoad_moreRepsWins`; `record_tie_keepsFirstDay`; `epley_40kgx10` (53.333 g); `epley_1rep_isTheLoad`; `epley_13reps_isNull`; `week_startsSunday`; `week_countsByMuscle`.
  - `HistoryRepositoryTest`: `runningWorkout_isNowhere`; `entries_newestFirst`; `draft_ofWorkoutStartedAt2am_keepsLogicalDay`; `save_changesDayKeepingTimes`; `save_endBeforeStart_isNextDay`; `save_2amStart_isStoredOnNextCalendarDay`; `save_futureDay_isRefused`; `save_withoutSets_isRefused`; `save_missingLoad_isRefused`; `save_fixingLoad_fixesRecord`; `save_removingHalfOfPair_breaksPair`; `save_deletedMeanwhile_isGone`; `save_failure_changesNothing`; `delete_removesSetsAndUpdatesEvolution`; `archivedExercise_keepsHistory`; `sessionDetail_recordsUseOnlyEarlierWorkouts`; `week_rollsOver`.
- [ ] **Step 2:** rodar as duas classes e ver falhar.
- [ ] **Step 3:** implementar.
- [ ] **Step 4:** `./gradlew assembleDebug testDebugUnitTest`. Esperado: BUILD SUCCESSFUL, 0 falhas.
- [ ] **Step 5:** commit `feat: read and correct finished workouts`.

### Task 2: Histórico, detalhe e correção

**Files:**
- Create: `feature/training/history/HistoryScreen.kt`, `HistoryViewModel.kt`, `SessionDetailScreen.kt`, `SessionEditorScreen.kt`, `SessionEditorViewModel.kt`
- Modify: `feature/training/TrainingScreen.kt` (`ListItemRow` "Histórico"), `feature/training/exercises/ExerciseListScreen.kt` (`ExercisePick.ForHistory`), `ui/nav/AppNav.kt`, `strings.xml`
- Test: `feature/training/history/HistoryScreenTest.kt`, `SessionEditorViewModelTest.kt`, `SessionEditorScreenTest.kt`, `ui/nav/AppNavTest.kt`

**Interfaces:**
- Consumes: Task 1; `SetRow`, `setText`, `setDescription`, `recordsOf`, `volumeGrams` (plano 17).
- Produces: rotas `HistoryRoute`, `SessionDetailRoute(id: Long)`, `SessionEditorRoute(id: Long)`, `HistoryPickerRoute`; `ExercisePick.ForHistory` (devolve os ids escolhidos ao editor pelo `savedStateHandle` da rota anterior, sem gravar nada); `SessionDetailScreen(sessionId, container, onBack, onEdit, onOpenExercise: (Long) -> Unit)`.

Comportamento:
- Histórico: grupos por mês ("dezembro", com o ano se não for o atual), linha com nome, "qui., 24/12" e duração. Vazio: "Os treinos que você finalizar aparecem aqui."
- Detalhe: nome, data, horário ("19:10 às 20:02"), duração, volume (omitido se zero), exercícios com todas as séries em `SetRow` somente leitura e selo de recorde. "Editar" e, no menu `More`, "Apagar".
- Apagar volta ao Histórico com Desfazer, "Treino apagado" (padrão `flushPending`).
- Correção: data (seletor até hoje), início e fim, séries editáveis com os campos do plano 17, "Adicionar série", "Adicionar exercício", remover. "Salvar" 56 dp. Erros junto do controle: "Informe a carga", "Deixe pelo menos uma série", mantendo o que foi digitado.
- Sair com mudanças: "Descartar as mudanças?", com "Descartar" e "Continuar editando". Sem mudanças, sai direto.
- Girar a tela e bloquear o app mantêm o rascunho. Os seletores de data e hora são os do Material (dentro do Compose), não os da plataforma, para sumirem com o bloqueio.

- [ ] **Step 1: testes que falham:** `history_groupsByMonth_yearOnlyWhenDifferent`; `history_loading_isNotEmpty`; `history_row_isOneNode`; `detail_showsRecordsOfThatDay`; `detail_zeroVolume_isOmitted`; `detail_ofDeletedSession_closes`; `delete_undo_restores`; `delete_leavingScreen_writes`; `editor_saveOnce_onDoubleTap`; `editor_missingLoad_showsErrorKeepingText`; `editor_backWithChanges_asks`; `editor_backWithoutChanges_leaves`; `editor_rotation_keepsDraft`; `editor_addExercise_appearsInDraftOnly`; `editor_font2_at360dp_noClipping`.
- [ ] **Step 2:** rodar e ver falhar.
- [ ] **Step 3:** implementar.
- [ ] **Step 4:** `./gradlew assembleDebug testDebugUnitTest`. Esperado: BUILD SUCCESSFUL, 0 falhas.
- [ ] **Step 5:** commit `feat: add workout history with corrections`.

### Task 3: Gráfico de linha

**Files:**
- Create: `ui/common/LineChart.kt`, `ui/common/LineChartGeometry.kt`
- Test: `ui/common/LineChartGeometryTest.kt`, `ui/common/LineChartTest.kt`

**Interfaces:**
- Produces:

```kotlin
data class LinePoint(val day: LocalDate, val value: Float?)
/** Valores redondos (passos 1, 2, 2,5 ou 5 × 10ⁿ), de 3 a 4, cobrindo todos os pontos. */
fun axisTicks(values: List<Float>): List<Float>
fun xFraction(day: LocalDate, first: LocalDate, last: LocalDate): Float   // um dia só → 0,5
fun segments(points: List<LinePoint>): List<List<Int>>                    // quebra em valor nulo
fun visibleDots(points: List<LinePoint>, recordIndex: Int?): Set<Int>     // acima de 30: recorde e último

@Composable fun LineChart(
    title: String, points: List<LinePoint>, recordIndex: Int?,
    formatValue: (Float) -> String, description: String, modifier: Modifier = Modifier,
    singlePointHint: String? = null,
)
```

Comportamento: guia de UI, seção 6, nos valores exatos dela (altura, espessuras, cores, rótulos, um ponto, valores iguais, lacunas, muitos pontos, TalkBack). Genérico: também serve às medidas do corpo (plano 19), então não conhece treino. Valores nunca negativos no eixo. Tocar escolhe o ponto mais próximo na horizontal e mostra valor e data; tocar de novo tira.

- [ ] **Step 1: testes que falham:** `ticks_35to45`; `ticks_equalValues_haveRoom`; `ticks_smallRange_neverRepeatLabels` (40 a 40,5); `ticks_neverNegative`; `x_isProportionalToDate`; `x_singleDay_isCentered`; `segments_breakOnMissing`; `segment_ofOnePoint_isStillDrawn`; `dots_over30_keepRecordAndLast`; `chart_isOneNodeWithDescription`; `chart_singlePoint_showsHintAndValue`; `chart_font2_showsOnlyFirstAndLastDate`; `chart_tap_showsNearestValue`; `chart_empty_drawsNothing`.
- [ ] **Step 2:** rodar e ver falhar.
- [ ] **Step 3:** implementar.
- [ ] **Step 4:** `./gradlew assembleDebug testDebugUnitTest`. Esperado: BUILD SUCCESSFUL, 0 falhas.
- [ ] **Step 5:** commit `feat: add an accessible line chart`.

### Task 4: Evolução

**Files:**
- Create: `feature/training/evolution/EvolutionScreen.kt`, `EvolutionViewModel.kt`, `ExerciseEvolutionScreen.kt`, `ExerciseEvolutionViewModel.kt`, `EvolutionText.kt`
- Modify: `feature/training/TrainingScreen.kt` (`ListItemRow` "Evolução"), `feature/training/exercises/ExerciseListScreen.kt` (menu "Ver evolução", só em `ExercisePick.Library`), `feature/training/history/SessionDetailScreen.kt`, `ui/nav/AppNav.kt`, `strings.xml`
- Test: `feature/training/evolution/EvolutionScreenTest.kt`, `ExerciseEvolutionScreenTest.kt`, `EvolutionTextTest.kt`, `ui/nav/AppNavTest.kt`

**Interfaces:**
- Consumes: Tasks 1 e 3.
- Produces: rotas `EvolutionRoute`, `ExerciseEvolutionRoute(exerciseId: Long)`; `fun chartDescription(series: ChartSeries, today: LocalDate): String`.

Comportamento:
- Evolução: "Séries por músculo nesta semana", barras horizontais em `action` com nome e número escritos, maior primeiro, grupos sem série omitidos; vazio "Nenhuma série nesta semana ainda". Depois "Exercícios": linhas com nome, recorde e "última vez 18/12".
- Exercício: hierarquia da seção 6 do guia. Recorde em `headlineLarge` com data; "Força máxima estimada" com "estimativa pela fórmula de Epley"; gráficos; treinos do mais recente ao mais antigo com todas as séries (`setText`), cada um abrindo o detalhe. Aquecimento aparece identificado.
- Cardio: dois recordes, maior distância e maior tempo, e dois gráficos.
- `chartDescription`: "Maior carga por treino. De 35 kg em outubro a 45 kg em dezembro, 12 treinos. Recorde 45 kg em 12/12. Último, 40 kg." Com um treino: "Maior carga por treino. 40 kg em 12/12, 1 treino."
- Vazio: "Os números aparecem depois do primeiro treino com este exercício."
- Lista de treinos em `LazyColumn`; o gráfico não recalcula a cada rolagem.

- [ ] **Step 1: testes que falham:** `week_barsHaveNameAndNumber`; `week_empty`; `exercise_recordAndDate`; `exercise_estimate_isLabelledAsEstimate`; `exercise_bodyweight_hasNoEstimate`; `exercise_cardio_hasTwoCharts`; `exercise_neverDone_showsEmpty`; `exercise_archived_stillOpens`; `description_severalWorkouts`; `description_oneWorkout`; `description_differentYears_includesYear`; `correctingWorkout_updatesOpenScreen`; `sessionScreen_hasNoEvolutionShortcut`; `font2_at360dp_noClipping`.
- [ ] **Step 2:** rodar e ver falhar.
- [ ] **Step 3:** implementar.
- [ ] **Step 4:** capturas `37-historico`, `38-detalhe-treino`, `39-evolucao`, `40-evolucao-exercicio`, `41-evolucao-exercicio-escuro`, `42-evolucao-fonte-grande`; rodar `./gradlew recordRoborazziDebug -Pscreenshots`, abrir cada PNG novo e corrigir o que estiver cortado, desalinhado ou sem contraste.
- [ ] **Step 5:** `./gradlew assembleDebug testDebugUnitTest`. Esperado: BUILD SUCCESSFUL, 0 falhas.
- [ ] **Step 6:** commit `feat: show progress per exercise and weekly sets per muscle`.

### Task 5: Exportar para planilha

**Files:**
- Create: `domain/workout/WorkoutCsv.kt`
- Modify: `data/repo/HistoryRepository.kt` (`suspend fun exportRows(): List<CsvRow>`), `feature/training/history/HistoryScreen.kt`, `HistoryViewModel.kt`, `strings.xml`
- Test: `domain/workout/WorkoutCsvTest.kt`, `feature/training/history/HistoryExportTest.kt`

**Interfaces:**
- Produces: `data class CsvRow(val day: LocalDate, val workout: String, val exercise: String, val muscle: String, val type: String, val setNumber: Int, val warmup: Boolean, val values: SetValues)`; `fun writeWorkoutCsv(rows: Sequence<CsvRow>, out: OutputStream)`.

Comportamento:
- UTF-8 com BOM, separador `;`, linhas em CRLF, vírgula decimal, sem separador de milhar. Cabeçalho: `data;treino;exercício;grupo;tipo;série;aquecimento;carga (kg);repetições;tempo (s);distância (km)`. Data `24/12/2026`; aquecimento "sim" ou "não"; dado ausente fica vazio. Mais antigo primeiro. Nomes de grupo e tipo os da interface.
- Campo com `;`, aspas ou quebra de linha vai entre aspas, com aspas dobradas. Nome que começa com `=`, `+`, `-` ou `@` recebe um apóstrofo na frente, para a planilha não ler como fórmula.
- Histórico: ícone "Exportar para planilha" (`CreateDocument("text/csv")`, nome `treinos-2026-12-24.csv`), só com histórico. Sucesso: "Histórico exportado". Falha: "Não foi possível exportar", e o arquivo incompleto é apagado quando o provedor deixa. Grava com modo "wt", fora da thread principal; toque duplo exporta uma vez.

- [ ] **Step 1: testes que falham:** `csv_startsWithBomAndHeader`; `csv_decimalComma_noThousands` (1.250 g → `1,25`; 1.000.000 g → `1000`); `csv_escapesSeparatorQuotesAndNewline`; `csv_formulaLikeName_isNeutralized`; `csv_missingValuesAreEmpty`; `csv_zeroLoad_isZeroNotEmpty`; `export_ignoresRunningWorkout`; `export_failure_showsMessage`; `export_cancelledPicker_doesNothing`; `export_hiddenWithoutHistory`.
- [ ] **Step 2:** rodar e ver falhar.
- [ ] **Step 3:** implementar.
- [ ] **Step 4:** `./gradlew assembleDebug testDebugUnitTest`. Esperado: BUILD SUCCESSFUL, 0 falhas.
- [ ] **Step 5:** commit `feat: export workout history as a spreadsheet`.

## Verificação final

- [ ] `./gradlew assembleDebug testDebugUnitTest` com 0 falhas e `./gradlew lintDebug` só com os 3 erros `UseAppTint` antigos.
- [ ] `git diff --stat` não toca em `app/schemas/`; o manifesto não ganhou permissão.
- [ ] Revisão da branch inteira do plano num modelo diferente do que implementou.

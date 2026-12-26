# Plano 20: Treino, etapa 6 (check-in, Dias e widget)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** finalizar um treino marca o hábito "Exercício" do dia, o calendário e a página do dia mostram os treinos, e um widget leva da tela inicial ao treino sugerido ou ao que está em andamento.

**Architecture:** `WorkoutCheckIn` grava a resposta do hábito, chamado por `WorkoutRunner.finish` depois que o treino já está salvo; uma falha ali nunca desfaz nem atrapalha o fim do treino. O marcador de treino é um campo próprio de `CalendarDay`, separado de `hasMarkers`. O widget segue os quatro existentes: modelo puro em `WidgetModels.kt`, conteúdo Glance sem lógica e atualização por `widgetRefreshTriggers`.

**Tech Stack:** Kotlin, Room 2.8.5, Jetpack Compose (Material 3), Navigation Compose, Glance 1.2.0, JUnit4 + Robolectric + Roborazzi.

**Spec:** `docs/superpowers/specs/2026-12-24-treino-design.md` (5.9 e 5.10) e `docs/superpowers/specs/2026-12-24-treino-ui.md` (0, 2, 4 e 8).

## Global Constraints

- 100% offline, nenhuma dependência nova, nenhuma permissão nova. Nenhuma mudança de schema: `app/schemas/.../2.json` intacto.
- O hábito é achado por `catalogKey == "exercicio"`, nunca pelo nome. A opção é "Academia", texto exato.
- Só muda o dia se o hábito existe, não está arquivado, vale para aquele dia e `canEditAnswers(day)`. Fora disso, nada acontece e nada é mostrado.
- "sim" já respondido fica como está; "não", "pulado" e sem resposta viram "sim". Apagar ou corrigir o treino depois não mexe no check-in.
- Hoje mostra só o aviso de treino em andamento (plano 17). Medidas e fotos de progresso não aparecem em Hoje, Dias, Cérebro nem widget.
- Treino em andamento não conta como treino do dia em Dias.
- Textos em pt-BR em `strings.xml`, metadados com vírgula, sem ponto médio. Nenhum hex, raio ou duração literal: `organizerColors`, `Space`, `MaterialTheme.shapes`, `WidgetColors`, `WidgetInnerRadius`.
- Alvo mínimo 48 dp. `heightIn`, nunca `height`, em volta de texto. Funciona em 360 dp com `fontScale` 1,3 e 2,0, claro e escuro.
- Commits em inglês (Conventional Commits), terminando com `Co-Authored-By: Claude Code <noreply@anthropic.com>`.
- Cada tarefa termina com `./gradlew assembleDebug testDebugUnitTest` passando.

## Review Focus

1. Treino começado às 23h50 ou às 2 h e finalizado depois da virada: o hábito marcado é o do dia do treino, não o de hoje (Task 1).
2. Dois treinos no mesmo dia: o segundo não troca a resposta do primeiro, e a página do dia lista os dois (Tasks 1 e 2).
3. A pessoa editou o hábito (sem "Academia", sem duração, arquivado): finalizar continua funcionando, sem erro (Task 1).
4. Dia com treino e sem check-in: o calendário não diz "sem registro" (Task 2).
5. Widget na tela inicial depois de virar o dia, finalizar, descartar, apagar o treino ou restaurar um backup: não mostra dado velho (Task 3).

## Decisões deste plano

- A marcação roda depois de `SessionRepository.finish` devolver `true`, fora da transação dele. Se o processo morrer entre os dois, perde-se só a marcação, que a pessoa faz com um toque.
- Duração = fim menos início, em minutos arredondados, no mínimo 1. Se o hábito não tem pergunta de duração (`numberChoices` vazio), grava sem número.
- Só finalizar marca. Mudar a data de um treino na correção (plano 18) não marca o dia novo nem desmarca o antigo.
- Marcar não conclui o check-in e não tira o dia da pausa.
- O valor fora das opções aparece como mais um chip, na ordem numérica, já escolhido. Tocar nele limpa, como nos outros; depois de trocado por outro valor, ele some.
- Marcador do calendário: um haltere pequeno (barra horizontal com duas verticais), desenhado em `Canvas`. O losango é cheio e o ponto é redondo; o haltere se distingue pela forma, sem depender de cor.
- No cartão de resumo, os treinos vêm primeiro e contam no limite de três itens.
- O widget não mostra tempo decorrido, porque não se atualiza a cada minuto: mostra o horário de início.
- O toque usa `AppDeepLink.Workout`, que já escolhe entre a sessão e a aba. O widget não inicia treino sozinho.

---

### Task 1: Finalizar marca o check-in

**Files:**
- Create: `data/repo/WorkoutCheckIn.kt`
- Modify: `feature/training/session/WorkoutRunner.kt` (ou onde o plano 17 a criou), `AppContainer.kt`, `feature/checkin/questions/YesDetailQuestion.kt`
- Test: `data/repo/WorkoutCheckInTest.kt`, teste do `WorkoutRunner`, teste de `YesDetailQuestion`

**Interfaces:**
- Consumes: `CheckInRepository.answer`, `CheckInRepository.canEditAnswers`, `Category.appliesOn`, `db.categories().getByKey`, `WorkoutRunner.finish(id, endedAt): Boolean`, a linha da sessão (`epochDay`, `startedAt`, `endedAt`).
- Produces:

```kotlin
class WorkoutCheckIn(db: AppDatabase, checkIns: CheckInRepository, categories: CategoryRepository) {
    /** Marca o hábito "Exercício" no dia do treino encerrado. Devolve se marcou. */
    suspend fun markFinished(sessionId: Long): Boolean
}
fun workoutMinutes(startedAt: Long, endedAt: Long): Int
/** Opções da pergunta mais o valor gravado, sem repetir, em ordem crescente quando ele não está na lista. */
fun numberChoicesWith(choices: List<Int>, current: Int?): List<Int>
```

Comportamento:
- `markFinished` lê e grava numa `db.withTransaction`, para não passar por cima de uma resposta dada no mesmo instante pelo check-in.
- `WorkoutRunner.finish` chama `markFinished` só quando o repositório devolveu `true`; exceção é engolida (`CancellationException` continua subindo) e o retorno segue `true`.
- `numberChoicesWith` mantém a ordem original quando o valor já está na lista ou é nulo.

- [ ] **Step 1: testes que falham**
  - `WorkoutCheckInTest`: `noAnswer_becomesYesWithGymAndMinutes`; `no_becomesYes`; `skipped_becomesYes`; `yes_isKeptEvenWithoutOption`; `secondWorkoutSameDay_keepsFirst`; `optionRemoved_marksWithoutOption`; `noDurationQuestion_marksWithoutNumber`; `habitArchived_doesNothing`; `habitMissing_doesNothing`; `habitNotOnThatWeekday_doesNothing`; `renamedHabit_isStillFound`; `ownHabitCalledExercicio_isIgnored`; `oldDay_doesNothing`; `oldDayWithCompletedCheckIn_isMarked`; `startedBeforeRollover_marksWorkoutDay`; `pausedDay_staysPaused`; `doesNotCompleteCheckIn`; `runningSession_doesNothing`; `minutes_roundAndNeverZero` (20 s → 1; 52 min 40 s → 53; relógio atrasado → 1).
  - `WorkoutRunner`: `finish_marksCheckIn`; `finish_nothingConfirmed_doesNotMark`; `finish_checkInFails_stillFinishes`; `deleteAfterwards_keepsAnswer`.
  - Pergunta: `value52_showsSelectedChipBetween45And60`; `value52_tapClears`; `listedValue_doesNotDuplicate`; `noValue_showsOnlyConfig`.
- [ ] **Step 2:** rodar e ver falhar.
- [ ] **Step 3:** implementar.
- [ ] **Step 4:** `./gradlew assembleDebug testDebugUnitTest`. Esperado: BUILD SUCCESSFUL, 0 falhas.
- [ ] **Step 5:** commit `feat: mark the exercise habit when a workout ends`.

### Task 2: Treinos em Dias

**Files:**
- Create: `feature/training/history/WorkoutDaySection.kt`
- Modify: `data/repo/DayOverviewRepository.kt`, `data/repo/HistoryRepository.kt`, `AppContainer.kt`, `feature/days/MonthGrid.kt`, `feature/days/DaysScreen.kt`, `feature/days/DaySummarySource.kt`, `feature/days/DaySummaryCard.kt`, `ui/nav/AppNav.kt` (`extraSections` do `DayPageScreen`), `strings.xml`
- Test: `data/repo/DayOverviewRepositoryTest.kt`, `data/repo/HistoryRepositoryTest.kt`, `feature/days/MonthGridTest.kt`, `feature/days/DaysScreenTest.kt`, `feature/training/history/WorkoutDaySectionTest.kt`, `ui/nav/AppNavTest.kt`

**Interfaces:**
- Consumes: `HistoryEntry(id, name, day, startedAt, endedAt)`, `SessionDetailRoute(id)`, `ListItemRow`, a formatação de duração do histórico (plano 18).
- Produces:

```kotlin
data class CalendarDay(/* campos atuais */, val hasWorkout: Boolean = false)
// HistoryRepository
fun observeDaysWithWorkout(from: LocalDate, to: LocalDate): Flow<Set<LocalDate>>
fun observeOn(day: LocalDate): Flow<List<HistoryEntry>>      // por horário de início
@Composable fun WorkoutDaySection(day: LocalDate, container: AppContainer, onOpenSession: (Long) -> Unit)
```

Comportamento:
- `DayOverviewRepository` recebe a origem dos treinos do mesmo jeito que `markerSources`; `hasMarkers` continua significando só lembrete ou data.
- Célula: haltere de 8 dp de largura na mesma fileira do losango e do ponto, em `indicatorColor`. Os três juntos cabem na menor célula (360 dp) sem encostar no número.
- `calendarDayDescription` ganha "treino feito" e, com ele, não diz "sem registro". Legenda ganha "Treino feito", só em Dias (Progresso não muda).
- Página do dia: seção "Treinos" depois do check-in e antes do conteúdo do Cérebro, uma linha por treino com nome e "18:40, 52 min"; toca e abre o detalhe. Sem treino, a seção não existe. Dia futuro também não mostra.
- Resumo sob o calendário: treinos primeiro, com ícone próprio. Para isso `DaySummary.items` passa a levar o ícone junto do título.

- [ ] **Step 1: testes que falham:** `month_marksWorkoutDays`; `month_runningWorkout_isNotMarked`; `workoutDoesNotSetHasMarkers`; `workoutAt2am_marksLogicalDay`; `deletedWorkout_unmarks`; `description_withWorkoutOnly_isNotNoRecord`; `description_withEverything_keepsOrder`; `cell_threeIndicatorsAt360dp_doNotOverlapNumber`; `legend_hasWorkoutInDaysOnly`; `daySection_twoWorkouts_listedByStart`; `daySection_without_isAbsent`; `daySection_tapOpensDetail_andBackReturnsToDay`; `summary_workoutsComeFirstWithinThree`.
- [ ] **Step 2:** rodar e ver falhar.
- [ ] **Step 3:** implementar.
- [ ] **Step 4:** `./gradlew assembleDebug testDebugUnitTest`. Esperado: BUILD SUCCESSFUL, 0 falhas.
- [ ] **Step 5:** commit `feat: show workouts in the calendar and day page`.

### Task 3: Widget "Começar treino"

**Files:**
- Create: `widget/WorkoutWidget.kt`, `res/xml/widget_workout_info.xml`, `res/layout/widget_preview_workout.xml`, `res/drawable/widget_preview_image_workout.xml`, `res/drawable/ic_widget_workout.xml`
- Modify: `widget/WidgetModels.kt`, `widget/WidgetReceivers.kt`, `widget/WidgetUpdater.kt`, `AndroidManifest.xml` (receiver), `strings.xml`, `README.md` (lista de widgets), `app/src/test/java/com/personalorganizer/screenshots/ReadmeScreenshots.kt`
- Test: `widget/WidgetModelsTest.kt`, `widget/WorkoutWidgetTest.kt`, `widget/WidgetUpdaterTest.kt`

**Interfaces:**
- Consumes: `WorkoutRepository.observeSummaries()`, `SessionRepository.observeActiveId()`, `SessionRepository.observeSession(id)`, `AppDeepLink.Workout`, `WidgetTheme`, `widgetContainerModifier()`, `NeedsOnboardingWidgetContent`.
- Produces:

```kotlin
sealed interface WorkoutWidgetModel {
    data object NeedsOnboarding : WorkoutWidgetModel
    data class Running(val name: String, val startedAt: Long) : WorkoutWidgetModel
    data class Suggested(val name: String, val exerciseCount: Int, val lastDoneDay: LocalDate?) : WorkoutWidgetModel
    data object Empty : WorkoutWidgetModel
}
fun workoutWidgetModel(
    onboardingDone: Boolean, running: WorkoutSession?, summaries: List<WorkoutSummary>,
): WorkoutWidgetModel
class WorkoutWidget : GlanceAppWidget()
class WorkoutWidgetReceiver : GlanceAppWidgetReceiver()
```

Comportamento:
- 4×1, os mesmos tamanhos responsivos do `CheckInWidget`. À esquerda, linha pequena e nome em negrito, uma linha cada, com reticências; à direita, a ação.

| Estado | Linha pequena | Nome | Ação |
|---|---|---|---|
| Em andamento | "Treino em andamento, desde 18:40" | nome do treino | "Continuar" |
| Sugerido | "Próximo treino, último há 6 dias" ou "Próximo treino, ainda não feito" | nome do treino | "Começar" |
| Sem treino montado, ou nenhum com exercício | "Treino" | "Monte seu treino" | "Abrir" |

- O widget inteiro é tocável e abre `AppDeepLink.Workout`. Com o app bloqueado, vale a regra do 5.10: em andamento abre direto; sem treino em andamento, pede a digital.
- No tamanho menor a linha pequena mostra só a primeira parte ("Próximo treino", "Treino em andamento").
- Nome no seletor de widgets: "Começar treino"; descrição: "Abre o próximo treino ou continua o que está em andamento".
- `updateAll` inclui o widget. Os gatilhos ganham os resumos dos treinos e o treino em andamento (`distinctUntilChanged`, sem o primeiro valor, mesma espera de 500 ms), fora do filtro `consumeSuppressedTrigger`: a supressão é para gravações feitas pelos próprios widgets de hábito. Confirmar uma série não dispara atualização.
- A virada do dia já atualiza todos pelo `RolloverReceiver`; "há 6 dias" depende disso.

- [ ] **Step 1: testes que falham**
  - Modelo: `running_winsOverSuggestion`; `suggested_usesFlaggedWorkout`; `neverDone_hasNoLastDay`; `noWorkouts_isEmpty`; `onlyWorkoutsWithoutExercises_isEmpty`; `needsOnboarding_first`.
  - Widget: `running_showsStartTimeAndContinue`; `suggested_showsDaysAgo`; `suggested_today_saysToday`; `empty_invitesToBuild`; `tap_opensWorkoutDeepLink`; `small_dropsSecondPart`.
  - Gatilhos: `startWorkout_refreshes`; `finishWorkout_refreshes`; `discardWorkout_refreshes`; `renameSuggested_refreshes`; `confirmSet_doesNotRefresh`; `workoutChangeRightAfterWidgetAction_stillRefreshes`; os testes atuais de `WidgetUpdaterTest` passam sem edição.
- [ ] **Step 2:** rodar e ver falhar.
- [ ] **Step 3:** implementar. `importantForAccessibility="no"` no ícone da prévia; cores da prévia pelas `@color/widget_*` existentes.
- [ ] **Step 4:** capturas `49-dias-com-treino`, `50-dia-com-treinos`, `51-check-in-duracao-do-treino`, `52-widget-treino`, `53-widget-treino-escuro`; rodar `./gradlew recordRoborazziDebug -Pscreenshots`, abrir cada PNG novo e corrigir o que estiver cortado, desalinhado ou sem contraste.
- [ ] **Step 5:** `./gradlew assembleDebug testDebugUnitTest`. Esperado: BUILD SUCCESSFUL, 0 falhas.
- [ ] **Step 6:** commit `feat: add the start workout widget`.

## Verificação final

- [ ] `./gradlew assembleDebug testDebugUnitTest` com 0 falhas e `./gradlew lintDebug` só com os 3 erros `UseAppTint` antigos.
- [ ] `git diff --stat` não toca em `app/schemas/`; o manifesto ganhou só o receiver do widget.
- [ ] Um treino feito do começo ao fim em teste: hábito marcado, haltere no dia, treino na página do dia e widget com o próximo sugerido.
- [ ] Revisão da branch inteira do plano num modelo diferente do que implementou.
- [ ] Anotado para antes de publicar, em aparelho real: adicionar o widget em dois launchers e tocar nele com o bloqueio ligado, com e sem treino em andamento.

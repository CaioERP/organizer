# Plano 25: Leitura da série e gravações do treino Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** tirar de `SessionViewModel` (1020 linhas) o protocolo de gravação e a leitura dos campos, sem mudar o que a pessoa vê no treino.

**Architecture:** `readSet` é a única tradução de texto para `SetValues`, usada pela sessão e pelo editor do histórico. `WorkoutWrites` é dono da fila, das falhas, da repetição, da remoção com Desfazer e do encerramento; a ViewModel só diz o que está mudando.

**Tech Stack:** Kotlin, Coroutines, JUnit4 + Robolectric.

**Spec:** `docs/superpowers/specs/2026-12-28-aprofundar-modulos-design.md` (itens 1 e 6)

**Depende de:** plano 23 concluído (`flushNow`, efeitos do Desfazer).

## Global Constraints

- Refatoração: nenhum texto, tempo ou regra do treino muda. Nenhuma asserção de `SessionViewModelTest`, `FinishTest`, `TimedSetTest`, `CardioSetTest`, `SessionScreenTest` e `SessionEditorViewModelTest` é afrouxada. Se uma quebrar, o erro é do código novo.
- Sem mudança no schema do Room, sem dependência nova, sem acesso à rede.
- `S/` = `app/src/main/java/com/personalorganizer/feature/training/session/`; `QS/` = o mesmo caminho em `app/src/test/java`. Números de linha são aproximados.
- Commits em inglês, Conventional Commits.

## Review Focus

1. O fim dá certo: o resumo aparece antes de "finalizando" desligar; senão a tela sai por "treino encerrado". (Task 3)
2. Dois toques seguidos com uma remoção esperando: a remoção é gravada antes, e a ordem dos toques se mantém. (Task 2)
3. Série antiga do histórico com 3 s: salvar o editor sem tocar nela não a transforma em 5 s. (Task 1)
4. "Tentar de novo" com um fim e uma série em falha: a série vai primeiro; se falhar outra vez, o fim não é pedido. (Task 3)
5. Cancelamento no meio de uma gravação não vira "Não foi possível salvar". (Task 2)

---

### Task 1: Leitura da série

**Files:**
- Modify: `S/SetInputRules.kt`, `S/SessionViewModel.kt:867-910` e `typeMinutes`/`typeSeconds`, `app/src/main/java/com/personalorganizer/feature/training/history/SessionEditorViewModel.kt:571-625`
- Test: Create `QS/ReadSetTest.kt`

**Interfaces:**
- Produces:

```kotlin
/** Só para séries de tempo, e só sobre o valor digitado; o guardado fica como está. */
internal enum class TimeRule { CLAMP /* sessão: ajusta para 5..7200 */, KEEP /* histórico: 1..7200, fora disso é ausente */ }
internal sealed interface SetReading {
    data class Valid(val values: SetValues) : SetReading
    data class Invalid(val error: FieldErrorKind) : SetReading
}
/** Campo nulo em [typed] não foi mexido e vale o de [stored]. Com [complete], um valor obrigatório ausente é erro. */
internal fun readSet(type: ExerciseType, stored: SetValues, typed: SetDraft, timeRule: TimeRule, complete: Boolean): SetReading
```

- [ ] **Step 1: Escreva os testes** (`read(...)` é um atalho que extrai `values`; `err(...)`, o erro)

```kotlin
@Test fun untouchedFieldsKeepTheStoredValue()  // LOAD_REPS, stored(40_000 g, 8), reps "10" → (40_000, 10); TIME, stored 3 s, nada digitado, CLAMP → 3 s
@Test fun blankLoadClearsIt()                  // load "" , complete=false → loadGrams null
@Test fun missingRequiredValue_onlyWhenComplete() // reps "" → complete=false: reps null; complete=true: MISSING_REPS
@Test fun cardio_typedMinutesKeepStoredSeconds()  // stored 95 s, minutes "2" → 155 s
@Test fun cardio_rejectsSixtySeconds()         // seconds "60" → CARDIO_SECONDS_RANGE
@Test fun cardio_rejectsTooFar()               // distance "1000,01" → DISTANCE_RANGE
@Test fun load_rejectsTooHeavy()               // load "1000,01" → LOAD_RANGE
@Test fun time_clampsInTheSession()            // 3 → CLAMP: 5; 9_000 → CLAMP: 7_200
@Test fun time_isKeptInTheHistory()            // 3 → KEEP: 3; 9_000 com complete=true → MISSING_TIME
```

- [ ] **Step 2: Rode e veja falhar** — `./gradlew testDebugUnitTest --tests "com.personalorganizer.feature.training.session.ReadSetTest"`. Esperado: não compila.
- [ ] **Step 3: Implemente** e troque os dois usos. A sessão passa `complete = set.confirmedAt != null`. O histórico passa `stored = SetValues()`, todos os campos preenchidos e `complete = true`, com uma função única para `validateSets` e `toSessionDraft`. Apague `parseEditorSetValues` e `SetParseResult`; as demais `parse*` viram `private`; `missingErrorKind` continua `internal`, porque `confirm` a usa. `typeMinutes`/`typeSeconds` usam `filterCardioMinutesInput`/`filterCardioSecondsInput`.
- [ ] **Step 4: Acrescente em `SessionEditorViewModelTest`** `untouchedShortTimedSet_isNotRewritten`: série de 3 s no banco, muda só o horário da sessão, salva → a série continua com 3 s.
- [ ] **Step 5: Rode** `./gradlew testDebugUnitTest --tests "com.personalorganizer.feature.training.*"`. Esperado: tudo passa.
- [ ] **Step 6: Commit** — `git add app && git commit -m "refactor: read a set the same way in the session and the history"`

### Task 2: `WorkoutWrites`: fila, falhas e remoção

**Files:**
- Create: `S/WorkoutWrites.kt`
- Test: Create `QS/WorkoutWritesTest.kt` (JVM puro, `runTest`, ações são lambdas que registram numa lista ou lançam)

**Interfaces:**
- Consumes: `PendingActionQueue.flushNow()` (plano 23).
- Produces:

```kotlin
/**
 * O que está mudando. Uma remoção em espera do mesmo `exerciseId` é gravada antes (nulo: exercício não encontrado, nenhuma
 * sai). [Confirmation] e [Timed] gravam antes qualquer remoção, porque calculam a próxima série.
 */
internal sealed interface WorkoutChange {
    data class Values(val setId: Long, val exerciseId: Long?) : WorkoutChange
    data class Confirmation(val setId: Long) : WorkoutChange
    /** Desmarcar: mesma chave de falha de [Confirmation]. */
    data class Unconfirmation(val setId: Long, val exerciseId: Long?) : WorkoutChange
    data class Timed(val setId: Long) : WorkoutChange
    data class Stopwatch(val setId: Long, val exerciseId: Long?) : WorkoutChange
    data class Addition(val exerciseId: Long, val warmup: Boolean) : WorkoutChange
    data class Suggestion(val exerciseId: Long) : WorkoutChange
    data class Note(val libraryExerciseId: Long, val exerciseId: Long?) : WorkoutChange
    data class ExerciseRemoval(val exerciseId: Long, val setIds: Set<Long>) : WorkoutChange
}
internal data class WritesStatus(val failed: Boolean = false, val endingFailed: Boolean = false, val ending: Boolean = false)

internal class WorkoutWrites(
    scope: CoroutineScope,
    /** Chamado de forma síncrona a cada mudança de [status], sob a mesma trava que a muda: nunca chega fora de ordem. */
    private val onStatus: (WritesStatus) -> Unit,
    private val onFailure: () -> Unit = {},
) {
    val status: WritesStatus                       // leitura imediata
    val removingSetIds: Flow<Set<Long>>            // séries que a tela esconde
    fun isRemoving(setId: Long): Boolean           // já vale quando removeSet, undoRemoval ou flushRemoval retornam
    fun write(change: WorkoutChange, action: suspend () -> Unit)
    /** Só dentro de uma ação de [write] ou [end]: os valores digitados de [setId] também foram gravados. */
    fun valuesSaved(setId: Long)
    fun removeSet(setId: Long, exerciseId: Long, windowMs: Long, commit: suspend () -> Unit)
    fun undoRemoval(): Boolean
    fun flushRemoval()
}
```

- [ ] **Step 1: Escreva os testes**

```kotlin
@Test fun writesRunInTapOrder()                 // a primeira suspende; a segunda só começa depois
@Test fun pendingRemovalOfTheSameExercise_goesFirst()  // removeSet(1, ex 10); write(Values(2, 10)) → [remove1, values2]
@Test fun pendingRemovalOfAnotherExercise_keepsWaiting() // write(Values(3, 11)) → [values3], undoRemoval() == true
@Test fun confirmingOrTiming_flushesAnyRemoval() // write(Timed(3)) → [remove1, timed3]; idem Confirmation(3)
@Test fun unknownExercise_flushesNothing()       // write(Values(3, null)) → [values3], undoRemoval() == true
@Test fun unconfirming_replacesAFailedConfirmation() // Confirmation(1) falha; Unconfirmation(1, 10) ok → failed false
@Test fun failure_isReportedAndClearedByTheSameChange()  // failed true; mesma chave com sucesso → false
@Test fun valuesSaved_clearsAnEarlierValueFailure()
@Test fun touchingASet_dropsItsFailedRemoval()   // remoção falhou; write(Values(1)) ok → failed false
@Test fun removingASet_dropsItsOtherFailures()
@Test fun removingAnExercise_dropsItsFailuresAndItsSets() // Suggestion(10) e Values(1) falhos; ExerciseRemoval(10, {1}) → failed false
@Test fun noteFailure_survivesAnExerciseRemoval()  // a chave da nota é o exercício da biblioteca
@Test fun undo_forgetsAnEarlierFailedRemoval()
@Test fun cancellation_isNotAFailure()
```

- [ ] **Step 2: Rode e veja falhar** — `./gradlew testDebugUnitTest --tests "com.personalorganizer.feature.training.session.WorkoutWritesTest"`. Esperado: não compila.
- [ ] **Step 3: Implemente movendo** de `SessionViewModel` `WriteKind`, `WriteKey`, `FailedWrite`, os conjuntos de tipos, `write`, `attempt`, `settle`, `dropSuperseded`, o corpo de `removeSet`/`undoRemoveSet` e os comentários que explicam as regras. `WriteKey` e `FlushScope` não aparecem fora do arquivo. A ViewModel ainda não muda.
- [ ] **Step 4: Rode e veja passar.**
- [ ] **Step 5: Commit** — `git add app && git commit -m "feat: add the workout write queue module"`

### Task 3: Encerramento, repetição e troca na ViewModel

**Files:**
- Modify: `S/WorkoutWrites.kt`, `S/SessionViewModel.kt`, `GLOSSARY.md`
- Test: `QS/WorkoutWritesTest.kt`

**Interfaces:**
- Produces:

```kotlin
internal enum class Ending { FINISH, DISCARD, CONTINUE /* "continuar" no aviso de treino parado */ }
// em WorkoutWrites
/** Grava a remoção em espera e roda [action]. Descartar ignora falhas anteriores; os outros param nelas e
 * chamam [onBlocked]. Sem falhas, [canProceed] falso também para, sem chamar [onBlocked]. */
fun end(ending: Ending, canProceed: () -> Boolean = { true }, onBlocked: () -> Unit = {}, action: suspend () -> Unit)
/** Repete as gravações comuns. Fim e descarte não são repetidos: voltam por [ask], fora da fila.
 * CONTINUE é repetido ali mesmo. Só há um encerramento em falha por vez: um novo [end] esquece o anterior. */
fun retry(ask: (Ending) -> Unit)
/** Repete tudo, inclusive o encerramento que a pessoa escolheu no aviso de treino parado. */
fun retryIncludingEnding()
fun cancelEnding()
```

- [ ] **Step 1: Escreva os testes**

```kotlin
@Test fun end_publishesTheActionBeforeEndingTurnsOff() // eventos: [ending=true, action, ending=false]
@Test fun finish_stopsOnAnEarlierFailure()       // action não roda; onBlocked 1 vez; failed=true, ending=false
@Test fun finish_stopsWhenItCannotProceed()      // canProceed=false → action não roda, onBlocked não é chamado, failed=false
@Test fun discard_ignoresAndClearsEarlierFailures()
@Test fun failedDiscard_keepsTheEarlierFailures() // failed=true, endingFailed=true; retry repete a gravação comum
@Test fun retry_repeatsCommonWritesThenAsksForTheEnding() // [values1, ask(FINISH)]
@Test fun retry_withAnotherFailure_doesNotAsk()  // endingFailed continua true
@Test fun retry_repeatsContinueInPlace()          // CONTINUE falhou; retry → ação roda de novo, ask não é chamado
@Test fun retry_flushesAPendingRemovalOnlyWithCommonFailures()
@Test fun retryIncludingEnding_keepsEndingOnMeanwhile()
@Test fun aNewWrite_forgetsAFailedEnding()       // endingFailed=false
@Test fun cancelEnding_keepsCommonFailures()     // endingFailed=false, failed=true
```

- [ ] **Step 2: Rode e veja falhar** — mesmo comando da Task 2.
- [ ] **Step 3: Implemente** a partir de `retry`, `retryStale`, `dropTerminalFailures` e `flushAndRun`. `ending` liga de forma síncrona na chamada de `end` e desliga em `finally`, depois da ação.
- [ ] **Step 4: Troque na ViewModel.** `onStatus` copia `failed` para `saveFailed` e `ending` para `finishing` no mesmo `mutableState` do resumo, para a tela nunca ver um sem o outro. `onFailure` zera `lastOpenChangeAt`. Continuam na ViewModel: rascunhos (gravados antes de `end`), `staleChoiceMade` (volta a falso em `onBlocked`), prazos de toque duplo, prompts e a checagem de valor inválido, que vira o `canProceed` de FINISH. `hasPendingFinish` delega a `writes.status.endingFailed`.
- [ ] **Step 5: Confira** — `grep -n "Mutex\|WriteKey\|PendingActionQueue\|failed\[" app/src/main/java/com/personalorganizer/feature/training/session/SessionViewModel.kt`. Esperado: nenhuma linha.
- [ ] **Step 6: Enxugue os testes.** Os casos de `SessionViewModelTest` e `FinishTest` que só verificam a ordem ou a substituição de falhas e têm equivalente em `WorkoutWritesTest` saem. Os que verificam o que a pessoa vê ou o que fica no banco ficam. Liste no corpo do commit cada teste removido e o que o cobre.
- [ ] **Step 7: Acrescente ao `GLOSSARY.md`** gravações do treino (`WorkoutWrites`) e leitura da série (`readSet`).
- [ ] **Step 8: Rode** `./gradlew assembleDebug testDebugUnitTest`. Esperado: tudo passa.
- [ ] **Step 9: Commit** — `git add GLOSSARY.md app && git commit -m "refactor: move the workout write protocol out of the session view model"`

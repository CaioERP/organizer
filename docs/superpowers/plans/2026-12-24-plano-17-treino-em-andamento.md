# Plano 17: Treino, etapa 3 (treino em andamento, timer, alarme e bloqueio)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** a pessoa começa um treino, marca séries com um toque vendo a última carga, é avisada na hora quando o descanso acaba (tela apagada, app fora dos recentes) e finaliza com um resumo, mesmo com o bloqueio do app ligado.

**Architecture:** `SessionRepository` guarda tudo no banco a cada toque; regras (próxima série, recorde, sugestão de carga, anilhas) são funções puras em `domain/workout`. `RestTimer` é a única fonte da contagem, em `elapsedRealtime`, com um arquivo próprio fora do backup; um serviço em primeiro plano aberto com o app visível mantém a CPU acordada e toca o aviso, e um alarme exato fica de reserva. `WorkoutRunner` junta os dois (confirmar série → descanso). Com o app bloqueado, a tela do treino é montada fora do `AppNav`, que continua sem ser composto.

**Tech Stack:** Kotlin, Room 2.8.5, Jetpack Compose (Material 3), Navigation Compose, Service (`specialUse`), AlarmManager, MediaPlayer, JUnit4 + Robolectric + Roborazzi.

**Spec:** `docs/superpowers/specs/2026-12-24-treino-design.md` (5.4, 5.5, 5.6 sem o histórico, 5.10) e `docs/superpowers/specs/2026-12-24-treino-ui.md` (0, 1, 4, 5, 8 e 9).

## Global Constraints

- 100% offline, nenhuma dependência nova. Nenhuma mudança de schema: banco na versão 2, `app/schemas/.../2.json` intacto.
- Carga em gramas, distância em metros, tempo em segundos (`Int`). Em andamento = `endedAt IS NULL`; série não confirmada = `confirmedAt IS NULL`. Só um treino em andamento por vez.
- Cada toque é gravado na hora, em ordem (um `Mutex` por repositório). O treino montado nunca muda por causa do treino do dia.
- O aviso toca com atraso máximo de 2 s, uma vez só, sem a pessoa conceder alarme exato. Som em `USAGE_MEDIA`, abaixando a música; vibração declarada como alarme.
- Permissões novas, só as concedidas sem perguntar: `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `WAKE_LOCK`, `VIBRATE`, `USE_EXACT_ALARM`. `SCHEDULE_EXACT_ALARM` ganha `android:maxSdkVersion="32"`.
- A liberação com o app bloqueado depende só do estado do app, nunca da `Intent`. Nome de treino ou de exercício nunca aparece em notificação.
- Textos em pt-BR em `strings.xml`, metadados com vírgula, sem ponto médio. Nenhum hex, raio ou duração literal: `organizerColors`, `Space`, `MaterialTheme.shapes`, `Motion`. Números em `OrganizerTextStyles.numeric`.
- Alvo mínimo 48 dp; 56 dp na tela de treino e em botão de largura total. `heightIn`, nunca `height`, em volta de texto. Funciona em 360 dp com `fontScale` 1,3 e 2,0, claro e escuro.
- Estado vazio só depois que o banco respondeu.
- Commits em inglês (Conventional Commits), terminando com `Co-Authored-By: Claude Code <noreply@anthropic.com>`.
- Cada tarefa termina com `./gradlew assembleDebug testDebugUnitTest` passando.

## Review Focus

1. Toque duplo em "Confirmar série" ou em "Começar": uma série confirmada e um treino criado (Tasks 1 e 4).
2. Processo morto no meio do descanso: o alarme reserva avisa e a contagem volta certa ao reabrir; depois de reiniciar o celular, não sobra timer fantasma (Task 3).
3. O serviço e o alarme reserva disparam juntos: um aviso só (Task 3).
4. Prancha terminando com a tela apagada: grava o tempo, avisa e começa o descanso, sem a tela aberta (Tasks 3 e 6).
5. App bloqueado com treino em andamento: Voltar, gesto de voltar, girar a tela e notificação nunca mostram nem mudam o que está por baixo (Task 8).

## Decisões deste plano

- **Android 17 (alvo 37):** tocar som com o app fora da tela exige um serviço em primeiro plano iniciado com o app visível; senão o som falha calado. Por isso o serviço nasce no toque que confirma a série e não é recriado entre a prancha e o descanso. No caminho reserva (processo morto), o som pode não sair, então ele **sempre vibra**, qualquer que seja a preferência.
- `USE_EXACT_ALARM` também faz os lembretes que já existem saírem na hora no Android 13+, e o aviso de Ajustes sobre alarme exato deixa de aparecer nesses aparelhos. É desejado.
- Repetições na primeira vez vêm com o **mínimo** da faixa: o máximo faria um toque só virar "chegou ao topo". Ao confirmar uma série, as seguintes de trabalho que ainda estão sem carga recebem a carga dela.
- Subir carga: vale se a última vez teve pelo menos tantas séries de trabalho quanto hoje e todas chegaram ao máximo da faixa de hoje. Não é gravada: some quando a carga das séries pendentes muda ou não há mais pendentes.
- Descanso do bi-set = descanso do segundo exercício. Se um dos dois tem menos séries, a série sem par inicia o descanso sozinha.
- Trocar exercício com séries confirmadas: o antigo fica com elas, sozinho, logo antes do bloco; o novo assume o lugar (e o par) com as séries que faltavam.
- Recorde é calculado, não gravado: a série precisa superar o histórico anterior ao treino e as confirmadas antes dela hoje.
- Notificação: título "Descanso" ou "Contagem", tempo e botões. A versão pública (aparelho bloqueado) não tem botões. Tocar abre o app no treino.
- Fora daqui: Histórico, correção de treino salvo e Evolução (plano 18); mídia do exercício (plano 19); check-in, Dias e widget (plano 20). O menu do exercício não mostra "ver vídeo" até o plano 19.

---

### Task 1: Treino em andamento no banco e regras

**Files:**
- Create: `domain/workout/WorkoutSession.kt`, `domain/workout/SessionRules.kt`, `data/db/SessionDao.kt`, `data/repo/SessionRepository.kt`
- Modify: `data/db/AppDatabase.kt` (`abstract fun sessions(): SessionDao`), `AppContainer.kt` (`val sessions: SessionRepository`)
- Test: `domain/workout/SessionRulesTest.kt`, `data/repo/SessionRepositoryTest.kt`

**Interfaces:**
- Consumes: `Exercise`, `WorkoutRepository`, `defaultTarget`, `WorkoutTarget` (plano 16).
- Produces:

```kotlin
data class SetValues(val loadGrams: Int? = null, val reps: Int? = null, val seconds: Int? = null, val distanceMeters: Int? = null)
data class SessionSet(val id: Long, val warmup: Boolean, val values: SetValues, val stopwatchStartedAt: Long?, val confirmedAt: Long?)
data class LastTime(val day: LocalDate, val sets: List<SetValues>)          // só séries de trabalho
data class ExerciseBest(val loadGrams: Int, val reps: Int, val seconds: Int, val distanceMeters: Int)
data class SessionExercise(
    val id: Long, val exerciseId: Long, val name: String, val muscle: MuscleGroup, val type: ExerciseType,
    val equipment: Equipment?, val loadStepGrams: Int, val note: String?,
    val repsMin: Int?, val repsMax: Int?, val targetSeconds: Int?, val restSeconds: Int,
    val supersetWithNext: Boolean, val sets: List<SessionSet>, val lastTime: LastTime?, val best: ExerciseBest?,
)
data class WorkoutSession(
    val id: Long, val workoutId: Long?, val name: String, val day: LocalDate,
    val startedAt: Long, val endedAt: Long?, val lastActivityAt: Long, val exercises: List<SessionExercise>,
)
enum class RecordKind { LOAD, REPS, TIME, DISTANCE }

// SessionRules.kt, funções puras
fun nextSetId(session: WorkoutSession, after: Long?): Long?
/** Descanso que a confirmação de [setId] inicia; null se for aquecimento, meio de bi-set ou descanso 0. */
fun restAfter(session: WorkoutSession, setId: Long): Int?
fun missingValue(type: ExerciseType, values: SetValues): MissingValue?       // LOAD, REPS, TIME, ou null
fun recordsOf(exercise: SessionExercise): Map<Long, RecordKind>
fun suggestedLoadGrams(exercise: SessionExercise): Int?
fun volumeGrams(session: WorkoutSession): Long                                // confirmadas, sem aquecimento
const val STALE_AFTER_MS = 4 * 60 * 60 * 1000L
fun isStale(session: WorkoutSession, nowMillis: Long): Boolean                // relógio atrasado conta como não parado

sealed interface StartResult { data class Started(val id: Long) : StartResult; data class AlreadyRunning(val id: Long) : StartResult }
sealed interface ConfirmResult {
    data class Missing(val what: MissingValue) : ConfirmResult
    data class Confirmed(val restSeconds: Int?, val nextSetId: Long?) : ConfirmResult
    data object Unchanged : ConfirmResult    // já confirmada, apagada ou treino encerrado
}

class SessionRepository(db: AppDatabase, logicalDay: LogicalDay, exercises: ExerciseRepository) {
    fun observeActiveId(): Flow<Long?>
    fun observeSession(id: Long): Flow<WorkoutSession?>
    suspend fun start(workoutId: Long?): StartResult          // null = "Treino avulso"
    suspend fun updateValues(setId: Long, values: SetValues)
    suspend fun confirm(setId: Long): ConfirmResult
    suspend fun unconfirm(setId: Long)
    suspend fun addSet(sessionExerciseId: Long, warmup: Boolean)
    suspend fun removeSet(setId: Long)
    suspend fun applySuggestedLoad(sessionExerciseId: Long)
    suspend fun addExercises(sessionId: Long, exerciseIds: List<Long>)
    suspend fun swap(sessionExerciseId: Long, newExerciseId: Long)
    suspend fun removeExercise(sessionExerciseId: Long)
    suspend fun startStopwatch(setId: Long)
    suspend fun stopStopwatch(setId: Long)
    suspend fun confirmAll(sessionId: Long): Int              // devolve quantas ficaram de fora por falta de valor
    suspend fun finish(id: Long, endedAt: Long? = null): Boolean   // false se nada foi confirmado
    suspend fun touch(id: Long)
    suspend fun discard(id: Long)
}
```

Regras que os testes não deixam óbvias:
- `lastTime` e `best` só olham treinos encerrados anteriores ao próprio treino, pela ordem (`epochDay`, `startedAt`).
- Última vez = o mais recente desses que tenha série de trabalho confirmada do exercício, em qualquer treino montado. A série k de hoje recebe a k-ésima; faltando, a última. Aquecimento é preenchido só com aquecimento; sem histórico dele, carga vazia e o mínimo da faixa.
- `nextSetId`: a parceira do bi-set ainda pendente; depois a próxima pendente do bloco (alternando o par); depois a primeira pendente dos blocos seguintes; depois a dos anteriores.
- Obrigatório ao confirmar: `LOAD_REPS` carga (0 vale) e repetições ≥ 1; `BODYWEIGHT` repetições ≥ 1; `TIME` segundos ≥ 1; `CARDIO` segundos ou distância ≥ 1.
- Recorde: `LOAD_REPS` e `BODYWEIGHT` comparam (carga ou 0, repetições), nessa ordem; `TIME` segundos; `CARDIO` distância e tempo, com `DISTANCE` na frente se bater os dois. Sem histórico, nunca há recorde.
- `finish` apaga séries não confirmadas e exercícios que ficaram sem série, refaz posições e desfaz par sem parceiro; `endedAt` nulo = agora. Cronômetro ligado em série não confirmada é descartado com ela.
- Toda gravação atualiza `lastActivityAt`.

- [ ] **Step 1: testes que falham**
  - `SessionRulesTest`: `next_alternatesSuperset`; `next_wrapsToEarlierPending`; `next_allDone_isNull`; `rest_firstHalfOfPair_isNull`; `rest_secondHalf_inAnyOrder_startsOnce`; `rest_unpairedExtraSet_starts`; `rest_warmup_isNull`; `rest_zero_isNull`; `record_requiresHistory`; `record_sameLoadMoreReps`; `record_higherLoadFewerReps`; `record_secondEqualSetToday_isNotRecord`; `record_warmup_neverCounts`; `suggestion_allAtTop`; `suggestion_oneBelowTop_isNull`; `suggestion_fewerSetsLastTime_isNull`; `suggestion_goneAfterApplying`; `volume_ignoresWarmupAndUnconfirmed`; `stale_afterFourHours_andClockMovedBack_isNot`.
  - `SessionRepositoryTest`: `start_copiesTargetsAndEditingWorkoutLaterChangesNothing`; `start_twiceConcurrently_createsOne`; `start_whileRunning_returnsRunningId`; `start_adHoc_isEmpty`; `start_prefillsFromLastTimeInAnotherWorkout`; `start_fewerSetsLastTime_repeatsLast`; `start_firstTime_loadEmptyRepsMin`; `start_warmupDoesNotPrefillWorkSets`; `day_isLogicalDayOfStart` (começou às 2 h → dia anterior); `values_survivesReopeningDatabase`; `confirm_missingLoad_changesNothing`; `confirm_zeroLoad_isAccepted`; `confirm_twice_secondIsUnchanged`; `confirm_fillsEmptyLoadOfFollowingSets`; `swap_withoutConfirmed_replacesInPlace`; `swap_withConfirmed_keepsOldBeforeBlockAndPairsNew`; `removeExercise_halfOfPair_breaksPair`; `confirmAll_skipsSetsWithoutLoad`; `finish_keepsOnlyConfirmed`; `finish_nothingConfirmed_returnsFalseAndKeepsSession`; `discard_removesEverythingOfTheSession`; `finishedSession_ignoresFurtherEdits`; `stopwatch_survivesReopen` (início no banco, segundos pela diferença do relógio injetado).
- [ ] **Step 2:** rodar as duas classes e ver falhar.
- [ ] **Step 3:** implementar. Cada operação numa `db.withTransaction`, dentro do `Mutex`.
- [ ] **Step 4:** `./gradlew assembleDebug testDebugUnitTest`. Esperado: BUILD SUCCESSFUL, 0 falhas.
- [ ] **Step 5:** commit `feat: add workout sessions and their rules`.

### Task 2: Preferências do treino e anilhas

**Files:**
- Create: `domain/workout/Plates.kt`
- Modify: `data/settings/SettingsRepository.kt`, `feature/settings/SettingsScreen.kt`, `feature/settings/SettingsViewModel.kt`, `strings.xml`
- Test: `domain/workout/PlatesTest.kt`, `data/settings/SettingsRepositoryTest.kt`, `feature/settings/SettingsScreenTest.kt`

**Interfaces:**
- Produces:

```kotlin
enum class WorkoutAlert { SOUND, VIBRATION, BOTH }
// em Settings: workoutAlert = BOTH, barGrams = 20_000, workoutKeepScreenOn = false
suspend fun setWorkoutAlert(alert: WorkoutAlert); suspend fun setBarGrams(grams: Int); suspend fun setWorkoutKeepScreenOn(on: Boolean)

val PLATES_GRAMS: List<Int> // 25_000, 20_000, 15_000, 10_000, 5_000, 2_500, 1_250
data class PlateResult(val perSide: List<Int>, val totalGrams: Int, val exact: Boolean)
fun platesFor(loadGrams: Int, barGrams: Int): PlateResult
```

`platesFor`: por lado, a soma mais próxima em múltiplos de 1,25 kg (empate para baixo), da maior anilha para a menor. Carga menor que a barra devolve a barra vazia, `exact = false`.

Seção "Treino" em Ajustes, depois da de lembretes: "Aviso do descanso" com `SegmentedControl` "Som", "Vibração", "Os dois"; "Manter a tela ligada" com apoio "Só durante o treino". Barra: de 0 a 50 kg, ajustada na folha de anilhas (Task 5), não em Ajustes.

- [ ] **Step 1: testes que falham:** `PlatesTest`: `exact_40kg_isTenEachSide`; `exact_62_5kg` (20 + 1,25); `inexact_41kg_nearest40` (`exact == false`); `below_bar_isEmpty`; `zeroBar_works`; `heavy_200kg` (25 × 3 + 15). `SettingsRepositoryTest`: `workoutDefaults`; `workoutSettings_roundTrip`; `unknownAlert_fallsBackToBoth`. `SettingsScreenTest`: `workoutSection_changesAlertAndKeepScreenOn`.
- [ ] **Step 2:** rodar e ver falhar.
- [ ] **Step 3:** implementar.
- [ ] **Step 4:** `./gradlew assembleDebug testDebugUnitTest`. Esperado: BUILD SUCCESSFUL, 0 falhas.
- [ ] **Step 5:** commit `feat: add workout preferences and plate calculator`.

### Task 3: Timer, serviço e aviso

**Files:**
- Create: `core/workout/RestTimer.kt`, `core/workout/RestTimerStore.kt`, `core/workout/RestTimerService.kt`, `core/workout/RestAlarmReceiver.kt`, `core/workout/RestAlertPlayer.kt`, `core/workout/RestNotification.kt`, `core/workout/WorkoutRunner.kt`, `app/src/main/res/raw/rest_end.wav`, `docs/tools/make-rest-sound.js`
- Modify: `AndroidManifest.xml`, `core/reminders/NotificationHelper.kt` (canal), `AppContainer.kt`, `App.kt`, `data/backup/PendingRestore.kt`, `data/repo/SessionRepository.kt`, `ui/nav/AppDeepLink.kt`, `strings.xml`
- Test: `data/backup/PendingRestoreTest.kt`, `data/repo/SessionRepositoryTest.kt`, `core/workout/RestTimerTest.kt`, `RestTimerStoreTest.kt`, `RestTimerServiceTest.kt`, `RestAlertPlayerTest.kt`, `WorkoutRunnerTest.kt`, `ui/nav/AppDeepLinkTest.kt`

**Interfaces:**
- Consumes: `SessionRepository` (Task 1), `WorkoutAlert` (Task 2), `DataReset(endWorkout = …)`.
- Produces:

```kotlin
enum class TimerKind { REST, SET }
data class TimerRun(
    val token: Long, val kind: TimerKind, val sessionId: Long, val setId: Long,
    val totalSeconds: Int, val startedAtElapsed: Long, val endsAtElapsed: Long, val bootCount: Int,
)
sealed interface TimerState {
    data object Idle : TimerState
    data class Running(val run: TimerRun) : TimerState
    data class Ended(val run: TimerRun) : TimerState       // "Hora da próxima série"
}
/** O que o timer pede ao Android. Nos testes, uma versão falsa. */
interface RestTimerPlatform {
    fun scheduleBackup(run: TimerRun); fun cancelBackup()
    fun showRunning(run: TimerRun)   // inicia ou atualiza o serviço
    fun hide()                        // para o serviço e tira a notificação
    fun alert(run: TimerRun, fromBackup: Boolean)
}
class RestTimer(store: RestTimerStore, platform: RestTimerPlatform, elapsedRealtime: () -> Long, bootCount: () -> Int) {
    val state: StateFlow<TimerState>
    fun start(kind: TimerKind, sessionId: Long, setId: Long, seconds: Int)
    fun addSeconds(seconds: Int)
    fun clear()                                             // Pular, Fechar, finalizar, descartar, recomeçar
    fun remainingMs(run: TimerRun): Long
    /** Encerra uma vez por token; false se já encerrou, foi cancelado ou ganhou tempo. */
    fun finishIfDue(token: Long, fromBackup: Boolean): Boolean
}
class WorkoutRunner(sessions: SessionRepository, timer: RestTimer, scope: CoroutineScope) {
    suspend fun start(workoutId: Long?): StartResult
    suspend fun confirm(setId: Long): ConfirmResult         // confirma e troca o timer
    suspend fun unconfirm(setId: Long)                       // só cancela o descanso que esta série iniciou
    suspend fun startTimedSet(setId: Long)
    suspend fun stopTimedSet(setId: Long)                    // grava o tempo cumprido até agora
    suspend fun onTimedSetFinished(run: TimerRun)            // grava o alvo e inicia o descanso
    suspend fun finish(id: Long, endedAt: Long? = null): Boolean
    suspend fun discard(id: Long)
}
data object AppDeepLink.Workout
```

Comportamento:
- `RestTimerStore`: arquivo em `noBackupFilesDir`, gravado antes de agendar qualquer coisa. Ao criar o `RestTimer`: `bootCount` diferente ou prazo vencido há mais de 30 min → `Idle` e arquivo apagado; vencido há menos → `Ended` sem tocar de novo; senão `Running`, reagendando o alarme reserva.
- Serviço: `foregroundServiceType="specialUse"` com a `<property>` `PROPERTY_SPECIAL_USE_FGS_SUBTYPE`, `exported="false"`, `stopWithTask="false"`, `START_NOT_STICKY`; wake lock parcial com limite de `restante + 10 s`; notificação imediata (`FOREGROUND_SERVICE_IMMEDIATE`). Se o sistema recusar o início, registra no log e segue com o alarme reserva.
- Alarme reserva: `setExactAndAllowWhileIdle(ELAPSED_REALTIME_WAKEUP)` no mesmo instante, se `canScheduleExactAlarms()`; senão `setAndAllowWhileIdle`. O receiver usa `goAsync()`.
- Fim do descanso: aviso, estado `Ended`, o serviço para e deixa a notificação "Hora da próxima série" com `setTimeoutAfter` de 30 min. Fim da prancha: aviso, `onTimedSetFinished` e o mesmo serviço segue com o descanso.
- Notificação: canal `workout_timer` "Timer de descanso", `IMPORTANCE_LOW`, sem som; `setUsesChronometer` + `setChronometerCountDown`; ações "+15 s" e "Pular" no descanso, "Parar" na prancha. `VISIBILITY_PRIVATE` com versão pública sem ações. O toque abre a `MainActivity` com a ação que vira `AppDeepLink.Workout`, sem id.
- `RestAlertPlayer`: `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`, `USAGE_MEDIA` + `CONTENT_TYPE_SONIFICATION`, devolve o foco e solta o wake lock ao terminar ou falhar. Vibração 400 ms, pausa 200, 400 ms, com `USAGE_ALARM`. Foco negado: toca mesmo assim. `fromBackup`: vibra sempre.
- Som: dois bipes de 880 Hz, 180 ms cada com 120 ms entre eles, entrada e saída de 10 ms, mono 16 bits 22.050 Hz, gerado por `docs/tools/make-rest-sound.js` (Node, sem dependências).
- `AppContainer`: `restTimer`, `workoutRunner`, e `DataReset(endWorkout = { restTimer.clear() })`. Uma falha ao parar o timer não impede o recomeço.
- Backup restaurado (spec, "Recomeçar do zero": ao restaurar, o treino em andamento, o timer e a notificação são encerrados):
  - `PendingRestore.applyIfPresent` grava `filesDir/restore_applied` com o horário (epoch ms) logo antes de tirar o `READY` no caminho de sucesso. O arquivo não entra no backup. `PendingRestore.appliedAt(filesDir): Long?` lê e `clearApplied(filesDir)` apaga; conteúdo ilegível vale o horário atual.
  - Em `App.onCreate`, com a marca presente, `RestTimerStore` é apagado antes de o `RestTimer` nascer, e a notificação do timer é cancelada. Depois, no `appScope`, `SessionRepository.closeRestored(startedUpTo: Long)` roda numa transação e só então a marca é apagada: se o processo morrer antes, o próximo início repete.
  - `closeRestored`: para cada treino com `endedAt IS NULL` e `startedAt <= startedUpTo`, encerra com `endedAt` = último `confirmedAt` (as séries não confirmadas saem, como em `finish`); sem série confirmada, apaga o treino. Um treino começado depois da restauração não é tocado.

- [ ] **Step 1: testes que falham**
  - `RestTimerTest`: `start_schedulesBackupAndShows`; `startAgain_replacesPreviousToken`; `addSeconds_movesDeadlineAndBackup`; `finish_beforeDeadline_isFalse`; `finish_serviceAndBackup_alertOnce`; `finish_oldTokenAfterRestart_isFalse`; `clear_cancelsEverythingAndForgetsStore`; `recreated_midRest_keepsDeadline`; `recreated_afterReboot_isIdle`; `recreated_expiredTwoMinutesAgo_isEndedWithoutAlert`; `recreated_expiredLongAgo_isIdle`; `wallClockChange_doesNotMoveDeadline`.
  - `RestTimerServiceTest`: `running_isForegroundWithCountdown`; `notification_neverNamesTheWorkout`; `publicVersion_hasNoActions`; `actions_addAndSkip`; `end_leavesTimedOutNotification`; `startRefused_keepsBackup`; `unknownIntentOrDeadTimer_stopsItself`; `notificationsDenied_stillAlerts`.
  - `RestAlertPlayerTest`: `sound_requestsDuckAndReleases`; `vibrationOnly_doesNotTouchAudio`; `backup_vibratesEvenWhenSoundOnly`; `playerFailure_releasesFocus`.
  - `WorkoutRunnerTest`: `confirm_startsRest`; `confirm_warmup_clearsOldTimerAndStartsNone`; `confirm_firstHalfOfPair_startsNone`; `unconfirm_otherSet_keepsRest`; `timedSet_finish_recordsTargetAndStartsRest`; `timedSet_finish_afterSetWasRemoved_doesNothing`; `timedSet_stopEarly_recordsElapsed`; `finishAndDiscard_clearTimer`.
  - `AppDeepLinkTest`: `workoutAction_hasNoId`.
  - `PendingRestoreTest`: `applied_leavesMarkWithTime`; `failedOrDiscarded_leavesNoMark`.
  - `SessionRepositoryTest`: `closeRestored_endsAtLastConfirmedSet`; `closeRestored_withoutConfirmedSets_deletes`; `closeRestored_keepsSessionStartedAfterRestore`; `closeRestored_twice_changesNothing`.
  - `RestTimerStoreTest`: `restoredBackup_startsIdleAndCancelsNotification`.
- [ ] **Step 2:** rodar e ver falhar.
- [ ] **Step 3:** implementar.
- [ ] **Step 4:** `./gradlew assembleDebug testDebugUnitTest lintDebug`. Esperado: 0 falhas; lint só com os 3 `UseAppTint` antigos.
- [ ] **Step 5:** commit `feat: add rest timer with foreground service and backup alarm`.

### Task 4: Tela do treino, séries e barra do descanso

**Files:**
- Create: `feature/training/session/SessionScreen.kt`, `SessionViewModel.kt`, `ActiveSetEditor.kt`, `SetRow.kt`, `RestTimerBar.kt`, `SessionText.kt`
- Modify: `strings.xml`
- Test: `feature/training/session/SessionViewModelTest.kt`, `SessionScreenTest.kt`, `RestTimerBarTest.kt`, `SessionTextTest.kt`

**Interfaces:**
- Consumes: `WorkoutRunner`, `SessionRepository`, `RestTimer`, `recordsOf`, `nextSetId`, `StepButton`, `NumberChip`, `rememberConfirmHaptic`.
- Produces:

```kotlin
/** Sem `AppNav`: também é montada com o app bloqueado (Task 8). */
@Composable fun SessionScreen(
    sessionId: Long, container: AppContainer, onBack: () -> Unit, onFinished: (Long) -> Unit,
    onDiscard: () -> Unit, onAddExercise: () -> Unit, onSwapExercise: (sessionExerciseId: Long) -> Unit,
)
fun setText(type: ExerciseType, values: SetValues): String           // "40 kg × 10", "– × 8", "45s", "20min, 3,2 km"
fun setDescription(label: String, type: ExerciseType, values: SetValues, confirmed: Boolean, record: RecordKind?): String
fun lastTimeText(lastTime: LastTime?, type: ExerciseType, today: LocalDate): String
```

Nesta tarefa: `LOAD_REPS` e `BODYWEIGHT` completos; `TIME` e `CARDIO` aparecem só em `SetRow` (a edição é a Task 6). O menu `More` ainda não existe (Task 5) e "Finalizar" chama `onFinished` (Task 7).

Comportamento: guia de UI, seção 4, nos valores exatos dela. E ainda:
- `lastTimeText`: carga igual em todas, "Última vez (18/12): 40 kg × 10, 10, 8"; cargas diferentes, "Última vez (18/12): 40 kg × 10, 42,5 kg × 8"; ano diferente do atual, "18/12/2025".
- Botões da carga andam pelo `loadStepGrams`, sem passar de 0 a 1.000 kg; vazia, o primeiro "+" vai para um passo. Repetições 1 a 999. Digitar aceita vírgula e ponto.
- A digitação não é sobrescrita pelo banco (padrão `edited` do `NumberQuestion`) e é gravada ao confirmar, ao sair do campo e em `ON_STOP`.
- A série aberta é a escolhida ou `nextSetId`; girar a tela mantém. Tudo confirmado: nenhuma aberta, e "Finalizar" passa a botão cheio no fim da lista também.
- Editar série confirmada mantém a confirmação e grava ao sair do campo; carga vazia nela mostra "Informe a carga" e não grava.
- Tempo decorrido em minutos ("32 min"), sem segundos.
- `FLAG_KEEP_SCREEN_ON` só nesta tela e com a preferência ligada, retirada ao sair.
- Falha ao gravar: "Não foi possível salvar" com "Tentar de novo", mantendo os valores.

- [ ] **Step 1: testes que falham**
  - `SessionTextTest`: os textos acima e as descrições da tabela da seção 4.
  - `SessionViewModelTest`: `confirm_oneTap_usesPrefilledValues`; `confirm_doubleTap_confirmsOnce`; `confirm_opensNextSet`; `confirm_missingLoad_showsErrorAndFocuses`; `typing_isNotOverwrittenByDatabase`; `typing_isSavedOnStop`; `editConfirmed_keepsConfirmation`; `saveFailure_keepsValuesAndRetries`; `closedSession_closesScreen`.
  - `SessionScreenTest`: `activeSet_onlyOneAtATime`; `checkbox_undoesConfirmation`; `row_hasRemoveAction`; `record_isShownAndAnnounced`; `font2_at360dp_confirmStaysReachable`; `longNames_wrap`; `keepScreenOn_onlyWhenEnabled`; `loading_showsNoEmptyState`.
  - `RestTimerBarTest`: `countdown_isNotLiveRegion`; `startAndEnd_areAnnounced`; `ended_showsNextSetAndClose`; `font13_buttonsGoToSecondLine`; `imeOpen_isOneLine`; `addAndSkip_callTimer`.
- [ ] **Step 2:** rodar e ver falhar.
- [ ] **Step 3:** implementar.
- [ ] **Step 4:** `./gradlew assembleDebug testDebugUnitTest`. Esperado: BUILD SUCCESSFUL, 0 falhas.
- [ ] **Step 5:** commit `feat: add the workout session screen with rest timer bar`.

### Task 5: Trocar, acrescentar, sugestão, anotação e anilhas

**Files:**
- Create: `feature/training/session/PlatesSheet.kt`, `ExerciseNoteDialog.kt`
- Modify: `feature/training/session/SessionScreen.kt`, `SessionViewModel.kt`, `feature/training/exercises/ExerciseListScreen.kt`, `ExerciseListViewModel.kt`, `data/repo/ExerciseRepository.kt` (`suspend fun setNote(id: Long, note: String?)`), `strings.xml`
- Test: `SessionViewModelTest.kt`, `SessionScreenTest.kt`, `PlatesSheetTest.kt`, `ExerciseListViewModelTest.kt`, `ExerciseScreensTest.kt`

**Interfaces:**
- Produces:

```kotlin
sealed interface ExercisePick {
    data object Library : ExercisePick
    data class ForWorkout(val workoutId: Long) : ExercisePick
    data class ForSession(val sessionId: Long) : ExercisePick
    data class Swap(val sessionExerciseId: Long) : ExercisePick   // escolha única, filtrada pelo grupo, "Vale só para hoje"
}
/** [onCreate] nulo esconde "Criar" (app bloqueado). */
@Composable fun ExerciseListScreen(container: AppContainer, pick: ExercisePick, onBack: () -> Unit, onEdit: (Long) -> Unit, onCreate: ((String?) -> Unit)?)
```

Comportamento:
- Menu `More` do exercício: "Trocar exercício", "Anotação", "Anilhas" (só `BARBELL`), "Adicionar aquecimento", "Tirar de hoje". Tirar com série confirmada pede confirmação: "As séries confirmadas deste exercício serão apagadas."
- Trocar: o próprio exercício e os que já estão no treino aparecem, mas o próprio não é escolhível. Um toque troca e volta.
- Sugestão: "Você chegou ao topo da faixa. Subir para 42,5 kg?" com "Aplicar". Com cargas diferentes por série, mostra a maior e soma o passo a cada uma.
- Anilhas: guia de UI, seção 4; carga vazia usa a da última série com carga, e sem nenhuma mostra "Informe a carga da série para ver as anilhas". Barra em passos de 500 g, gravada na preferência.
- "Remover série": some com Desfazer (padrão `flushPending`).

- [ ] **Step 1: testes que falham:** `swap_keepsWorkoutUntouched`; `swap_list_isFilteredByMuscleAndSingleChoice`; `add_fromSessionPicker_appendsWithDefaults`; `remove_withConfirmed_asksFirst`; `suggestion_apply_changesOnlyPendingWorkSets`; `suggestion_disappearsAfterApply`; `note_isSavedOnTheExercise`; `plates_onlyForBarbell`; `plates_inexact_showsNearest`; `plates_barChange_persists`; `removeSet_undo_restores`; `picker_withoutCreate_hidesCreate`.
- [ ] **Step 2:** rodar e ver falhar.
- [ ] **Step 3:** implementar.
- [ ] **Step 4:** `./gradlew assembleDebug testDebugUnitTest`. Esperado: BUILD SUCCESSFUL, 0 falhas.
- [ ] **Step 5:** commit `feat: swap exercises, suggest load and show plates during a workout`.

### Task 6: Tempo e cardio no treino

**Files:**
- Create: `feature/training/session/TimedSetEditor.kt`, `CardioSetEditor.kt`
- Modify: `SessionScreen.kt`, `SessionViewModel.kt`, `SessionText.kt`, `strings.xml`
- Test: `TimedSetTest.kt`, `CardioSetTest.kt`

Comportamento:
- Tempo: "Começar 45 s" 56 dp; alvo com −/+ de 5 s (5 a 7.200) antes de começar; contagem em `numericLarge` com "Parar", que grava o cumprido se for ≥ 1 s. Começar durante o descanso encerra o descanso. A barra do descanso não aparece durante a contagem. Sair e voltar à tela mantém a contagem. "Já fiz" confirma o alvo sem contar.
- Cardio: Tempo em minutos e segundos, distância em km com até 2 casas, "Usar cronômetro" (progressivo, "Parar" preenche o tempo sem confirmar), e "Confirmar". O cronômetro continua com o app fechado e não usa o serviço. Mais de 24 h é cortado em 24 h.
- TalkBack: a contagem é lida ao receber foco, nunca como região viva; início e fim são anunciados.

- [ ] **Step 1: testes que falham:** `timed_startUsesTimer`; `timed_stopEarly_recordsElapsed`; `timed_finishedInBackground_showsConfirmedAndRest`; `timed_leaveAndReturn_keepsCounting`; `timed_startDuringRest_replacesRest`; `cardio_distanceOnly_confirms`; `cardio_stopwatch_survivesRecreation`; `cardio_stopwatch_isCappedAt24h`; `cardio_commaDecimal_isAccepted`; `font2_at360dp_controlsReachable`.
- [ ] **Step 2:** rodar e ver falhar.
- [ ] **Step 3:** implementar.
- [ ] **Step 4:** `./gradlew assembleDebug testDebugUnitTest`. Esperado: BUILD SUCCESSFUL, 0 falhas.
- [ ] **Step 5:** commit `feat: add timed and cardio sets`.

### Task 7: Começar, finalizar, resumo e retomar

**Files:**
- Create: `feature/training/session/FinishDialogs.kt`, `WorkoutSummaryScreen.kt`, `StaleWorkoutDialog.kt`, `feature/training/ActiveWorkoutCard.kt`
- Modify: `feature/training/TrainingScreen.kt`, `TrainingViewModel.kt`, `feature/today/TodayScreen.kt`, `feature/today/TodayViewModel.kt`, `SessionScreen.kt`, `ui/nav/AppNav.kt`, `strings.xml`, `ReadmeScreenshots.kt`, `README.md`
- Test: `FinishTest.kt`, `WorkoutSummaryScreenTest.kt`, `TrainingScreenTest.kt`, `TodayScreenTest.kt`, `AppNavTest.kt`

**Interfaces:**
- Produces: rotas `WorkoutSessionRoute(id: Long, discard: Boolean = false)`, `WorkoutSummaryRoute(id: Long)`, `SessionPickerRoute(sessionId: Long, swapId: Long? = null)`; `@Composable fun WorkoutSummaryScreen(sessionId: Long, container: AppContainer, onDone: () -> Unit)`; `data class WorkoutSummaryData(val durationMinutes: Int, val volumeGrams: Long, val records: List<SessionRecord>)`, com `SessionRecord(exerciseName: String, kind: RecordKind, values: SetValues)`, um por exercício, o melhor.

Comportamento:
- Início do Treino conforme o guia de UI, seção 1, menos Histórico, Evolução e Medidas. "Começar" num treino sem exercícios abre a montagem. Com treino em andamento, começar outro abre "Já existe um treino em andamento", com "Continuar o atual" e "Voltar".
- Finalizar e resumo conforme o guia de UI, seção 5. "Confirmar todas" que deixa séries de fora avisa "2 séries ficaram de fora por falta de carga" no resumo. Volume zero é omitido.
- Voltar do resumo vai ao início do Treino, nunca à sessão encerrada. A rota de um treino já encerrado ou apagado se fecha sozinha.
- Parado há mais de 4 h, ao abrir a aba Treino ou a sessão: "Este treino está parado desde as 19:40", com "Finalizar com esse horário", "Continuar" e "Descartar". Sem nenhuma série confirmada, só "Continuar" e "Descartar". "Continuar" renova a atividade.
- Hoje: cartão "Treino em andamento" acima do check-in, só quando existe um.
- `AppDeepLink.Workout`: abre o treino em andamento; sem um, a aba Treino.
- Permissão de notificação pedida uma vez, ao começar o primeiro treino, sem impedir o começo. Negada: a faixa da seção 4, uma vez.

- [ ] **Step 1: testes que falham:** `start_doubleTap_startsOne`; `start_whileRunning_offersContinue`; `start_emptyWorkout_opensBuilder`; `finish_withPending_showsCount`; `finish_confirmAll_reportsSkipped`; `finish_nothingConfirmed_offersDiscard`; `finish_failure_keepsScreen`; `summary_listsBestRecordPerExercise`; `summary_back_neverReturnsToSession`; `stale_finish_usesLastSetTime`; `stale_continue_doesNotAskAgain`; `today_cardOnlyWhenActive`; `deepLink_withoutActive_opensTraining`; `permission_askedOnce_andDenialDoesNotBlock`; `sessionRoute_ofFinishedWorkout_closes`; `sessionRoute_hidesBottomBar`.
- [ ] **Step 2:** rodar e ver falhar.
- [ ] **Step 3:** implementar.
- [ ] **Step 4:** capturas `30-treino-andamento`, `31-treino-andamento-escuro`, `32-treino-andamento-fonte-grande`, `33-descanso`, `34-prancha`, `35-anilhas`, `36-resumo`; rodar `./gradlew recordRoborazziDebug -Pscreenshots`, abrir cada PNG novo e corrigir o que estiver cortado, desalinhado ou sem contraste.
- [ ] **Step 5:** `./gradlew assembleDebug testDebugUnitTest`. Esperado: BUILD SUCCESSFUL, 0 falhas.
- [ ] **Step 6:** commit `feat: start, finish and resume workouts`.

### Task 8: Treino com o app bloqueado

**Files:**
- Create: `core/lock/WorkoutPass.kt`, `ui/lock/LockedWorkoutHost.kt`
- Modify: `MainActivity.kt`, `ui/lock/LockScreen.kt`, `AppContainer.kt`, `ui/nav/AppDeepLink.kt`, `strings.xml`
- Test: `core/lock/WorkoutPassTest.kt`, `ui/lock/LockedWorkoutHostTest.kt`, `MainActivityLockTest.kt`

**Interfaces:**
- Produces:

```kotlin
/** Em memória, no AppContainer. Diz o que pode aparecer com o app bloqueado. */
class WorkoutPass(sessions: SessionRepository, nowMillis: () -> Long, elapsedRealtime: () -> Long, scope: CoroutineScope) {
    sealed interface Pass { data object Loading : Pass; data object None : Pass; data class Session(val id: Long) : Pass; data class Summary(val id: Long) : Pass }
    val pass: StateFlow<Pass>
    fun showSummary(sessionId: Long)     // só depois de finalizar por esta tela
    fun leave()                           // Voltar ou Concluir
    fun onStop(); fun onStart()           // reavalia as 4 h; o resumo expira com 60 s em segundo plano
}
/** Treino, escolha de exercício e resumo, sem `AppNav`. Qualquer outra saída chama [onLeave]. */
@Composable fun LockedWorkoutHost(pass: WorkoutPass.Pass, container: AppContainer, onLeave: () -> Unit, onDiscard: () -> Unit)
```

Comportamento:
- `MainActivity`: coberto e `Loading` → só o fundo; coberto e `Session`/`Summary` → `LockedWorkoutHost`; coberto e `None` → `LockScreen`. `AppNav` nunca é composto enquanto coberto.
- Voltar no treino → `LockScreen`, que ganha "Voltar ao treino" (contorno, 48 dp) e cujo Voltar também volta ao treino. "Concluir" no resumo → `LockScreen`.
- "Descartar" com o app bloqueado pede a digital; autenticando, abre a sessão no `AppNav` com o diálogo de descarte aberto. O pedido é um valor em memória (`AppDeepLink.Workout(discard = true)`), que `fromIntent` nunca produz.
- Criar e editar exercício ficam fora do host. Destravar no meio do treino, pela notificação, abre a sessão no `AppNav`.
- A miniatura nos recentes continua escondida.

- [ ] **Step 1: testes que falham**
  - `WorkoutPassTest`: `noActive_isNone`; `active_isSession`; `inactiveFourHours_isNone`; `finishedElsewhere_isNone`; `summary_onlyAfterShowSummary`; `summary_expiresAfter60sInBackground`; `leave_untilNextOpen`.
  - `LockedWorkoutHostTest`: `back_callsLeave`; `picker_backReturnsToWorkout`; `picker_hasNoCreate`; `finish_showsSummaryThenLeaves`; `discard_asksForUnlock`.
  - `MainActivityLockTest`: `locked_withActiveWorkout_showsWorkoutWithoutAppContent` (uma nota aberta não existe na árvore de semântica); `locked_intentAskingForWorkout_withoutActive_staysLocked`; `locked_intentWithDiscardExtra_doesNotOpenDiscard`; `rotation_keepsWorkoutAndUnderlyingState` (o texto digitado na nota volta depois de destravar); `backGesture_neverShowsAppContent`; `unlock_afterDiscardRequest_opensDialog`; `lockOff_isUnchanged`.
- [ ] **Step 2:** rodar e ver falhar.
- [ ] **Step 3:** implementar.
- [ ] **Step 4:** `./gradlew assembleDebug testDebugUnitTest`. Esperado: BUILD SUCCESSFUL, 0 falhas.
- [ ] **Step 5:** commit `feat: keep the running workout available while the app is locked`.

## Verificação final

- [ ] `./gradlew assembleDebug testDebugUnitTest` com 0 falhas e `./gradlew lintDebug` só com os 3 erros `UseAppTint` antigos.
- [ ] `git diff --stat` não toca em `app/schemas/`; o manifesto só ganhou as permissões listadas.
- [ ] Revisão da branch inteira do plano num modelo diferente do que implementou.
- [ ] Anotado para antes de publicar, em aparelho real: aviso com tela apagada por 3 min, app fora dos recentes, música tocando no fone, "Não perturbe", permissão de notificação negada, e um Samsung ou Xiaomi. No Android 17, também com `adb shell cmd audio set-enable-hardening enable`.

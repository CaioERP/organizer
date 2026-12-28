# Plano 22: Mudança de lembrete e captura rápida Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** agir num lembrete dentro do app também tira a notificação dele, e o Acerto sugere as mesmas pessoas em Hoje e no Cérebro.

**Architecture:** `ReminderChanges` concentra concluir/pular/apagar/salvar lembrete (alarme, gravação, notificação, reagendamento). `CaptureSheets` concentra as folhas de captura que hoje estão copiadas em duas telas. Uma regra JUnit monta o `AppContainer` dos testes novos.

**Tech Stack:** Kotlin, Coroutines, Compose Material 3, Room, JUnit4 + Robolectric.

**Spec:** `docs/superpowers/specs/2026-12-28-aprofundar-modulos-design.md` (itens 2, 3 e 8; defeitos 1 e 2)

## Global Constraints

- Sem novo acesso à rede, sem mudança no schema do Room, sem dependência nova.
- Textos em pt-BR em `strings.xml`. Commits em inglês, Conventional Commits.
- `P/` = `app/src/main/java/com/personalorganizer/`; `Q/` = `app/src/test/java/com/personalorganizer/`. Números de linha são aproximados.
- `AppContainer.reminders` é `open`, e os testes o substituem: leia-o de forma tardia (`by lazy`), nunca no construtor.
- Teste antigo que cobria uma cópia removida é apagado ou movido, não duplicado.

## Review Focus

1. A gravação falha depois de o alarme ser cancelado: o alarme tem de voltar. (Task 2)
2. Editar só a nota de um lembrete já notificado: a notificação continua. (Task 2)
3. Rotação com a folha de edição aberta: o item em edição continua o mesmo. (Task 5)
4. Item apagado com a folha de edição aberta: a folha fecha, não vira "novo item". (Task 5)
5. Tocar em editar dois filmes em sequência rápida: abre o segundo, com as tags do segundo. (Task 5)

---

### Task 1: Montagem de teste

**Files:**
- Create: `Q/testing/TestContainerRule.kt`
- Test: `Q/testing/TestContainerRuleTest.kt`

**Interfaces:**
- Produces:
  - `class MutableClock(var now: Instant, private val zoneId: ZoneId) : Clock()`
  - `class RecordingReminders : ReminderScheduling` com `val cancelled: MutableList<Long>`, `var reschedules: Int`, `var rescheduleFailure: Throwable?`
  - `class TestContainerRule(start: LocalDateTime = LocalDateTime.of(2026, 12, 19, 12, 0), val zone: ZoneId = ZoneId.of("America/Sao_Paulo")) : ExternalResource()` com `val clock: MutableClock`, `val reminders: RecordingReminders`, `val db: AppDatabase`, `val container: AppContainer`

- [ ] **Step 1: Escreva o teste**

```kotlin
@get:Rule val app = TestContainerRule()

@Test fun containerUsesTheClockAndTheRecordingReminders() = runBlocking {
    assertEquals(LocalDate.of(2026, 12, 19), app.container.logicalDay.today())
    app.clock.now = app.clock.now.plus(Duration.ofDays(1))
    assertEquals(LocalDate.of(2026, 12, 20), app.container.logicalDay.today())
    app.container.reminders.cancelBrainReminder(7)
    app.container.reminders.rescheduleAll()
    assertEquals(listOf(7L), app.reminders.cancelled)
    assertEquals(1, app.reminders.reschedules)
}
```

- [ ] **Step 2: Rode e veja falhar** — `./gradlew testDebugUnitTest --tests "com.personalorganizer.testing.TestContainerRuleTest"`. Esperado: não compila (`TestContainerRule` não existe).
- [ ] **Step 3: Implemente.** Monte em `before()` como `Q/core/reminders/ReminderReceiverTest.kt:66-93` (banco em memória, DataStore em pasta temporária própria). `after()` fecha o banco e depois cancela o escopo do DataStore. Em testes de tela, use `order = 0`, por fora da regra do Compose; diga isso no KDoc.
- [ ] **Step 4: Rode e veja passar** (mesmo comando).
- [ ] **Step 5: Commit** — `git add app/src/test/java/com/personalorganizer/testing && git commit -m "test: add a shared container rule"`

### Task 2: `ReminderChanges`

**Files:**
- Create: `P/core/reminders/ReminderChanges.kt`
- Modify: `P/AppContainer.kt` (perto de `open val reminders`)
- Test: `Q/core/reminders/ReminderChangesTest.kt`

**Interfaces:**
- Consumes: `TestContainerRule` (Task 1); `BrainReminderRepository.markDone/skip/deleteReminder/saveReminder/getReminder/getAllReminders`.
- Produces:

```kotlin
class ReminderChanges(
    private val repo: BrainReminderRepository,
    private val scheduling: ReminderScheduling,
    private val clearNotification: (Long) -> Unit,
) {
    suspend fun done(id: Long, dueEpochDay: Long?)
    suspend fun skip(id: Long, dueEpochDay: Long?)
    suspend fun delete(id: Long)
    suspend fun save(id: Long?, title: String, note: String?, repeat: Repeat, anchor: LocalDate, time: LocalTime?): Long
    /** Antes de apagar os dados: cancela alarmes e tira notificações de todos. Não grava nem reagenda. */
    suspend fun forgetAll()
}
/** A mudança [id] foi gravada, mas os alarmes não foram reagendados. Quem repetir deve usar esse id. */
class RescheduleFailed(val id: Long, cause: Throwable) : Exception(cause)
// AppContainer
val reminderChanges: ReminderChanges by lazy { ... NotificationHelper.cancelBrainTimedNotification(appContext, it) }
```

- [ ] **Step 1: Escreva os testes.** Robolectric `sdk = [34]`, POST_NOTIFICATIONS concedida; `post(id)` chama `NotificationHelper.showBrainTimedReminder` com o lembrete salvo; `shown()` é `shadowOf(NotificationManager).allNotifications.size`. O lembrete usado é diário, às 9:00, com âncora em 2026-12-19.

```kotlin
@Test fun done_clearsTheNotificationAndReschedules()      // post; done(id, due) → shown()==0, cancelled==[id], reschedules==1, próximo vencimento == 2026-12-20
@Test fun skip_clearsTheNotification()                    // post; skip(id, due) → shown()==0, reschedules==1
@Test fun delete_clearsTheNotification()                  // post; delete(id) → shown()==0, getReminder(id)==null
@Test fun save_withANewTime_clearsTheNotification()       // post; save(id, ..., time = 18:00) → shown()==0
@Test fun save_withOnlyTheNoteChanged_keepsTheNotification() // post; save(id, ..., note = "x") → shown()==1, reschedules==1
@Test fun failedWrite_stillReschedulesAndKeepsTheNotification()
// trigger: CREATE TRIGGER fail BEFORE UPDATE ON <tabela de ReminderEntity> BEGIN SELECT RAISE(ABORT,'x'); END
// post; assertFails { done(id, due) } → reschedules==1, shown()==1
@Test fun failedReschedule_reportsTheSavedId()             // rescheduleFailure = IOException(); save(null, ...) → RescheduleFailed com o id que está no banco
@Test fun cancelledCaller_stillFinishesTheChange()        // cancele o Job de quem chamou durante a gravação → reschedules==1 e o lembrete avançou
@Test fun forgetAll_clearsEveryNotification()             // dois lembretes; forgetAll() → shown()==0, cancelled com os dois ids, reschedules==0
```

- [ ] **Step 2: Rode e veja falhar** — `./gradlew testDebugUnitTest --tests "com.personalorganizer.core.reminders.ReminderChangesTest"`. Esperado: não compila.
- [ ] **Step 3: Implemente.** Uma função privada comum, em `withContext(NonCancellable)`: cancelar alarme → gravar → tirar notificação → `rescheduleAll()` em `finally`. Se a gravação falhar, propague essa falha, mesmo que reagendar também falhe; se só o reagendamento falhar, lance `RescheduleFailed`. Em `save`, compare `nextDueEpochDay` e `minuteOfDay` antes e depois para decidir se tira a notificação; ao editar ou criar não cancele o alarme (o reagendamento já o troca).
- [ ] **Step 4: Rode e veja passar.**
- [ ] **Step 5: Commit** — `git add app/src/main/java/com/personalorganizer/core/reminders/ReminderChanges.kt app/src/main/java/com/personalorganizer/AppContainer.kt app/src/test/java/com/personalorganizer/core/reminders/ReminderChangesTest.kt && git commit -m "feat: add a single place to change reminders"`

### Task 3: Todos os caminhos usam `ReminderChanges`

**Files:**
- Modify: `P/core/reminders/ReminderReceiver.kt:62-78`, `P/feature/brain/BrainViewModel.kt:356-430`, `P/feature/today/TodayViewModel.kt:252-260`, `P/feature/brain/reminders/ReminderEditorViewModel.kt`, `P/data/reset/DataReset.kt:63`, `P/AppContainer.kt:196`, e as telas que constroem essas ViewModels
- Test: `Q/core/reminders/ReminderReceiverTest.kt`, `Q/ui/common/PendingFlushOnStopTest.kt`, `Q/feature/brain/BrainViewModelTest.kt`, `Q/feature/today/TodayViewModelTest.kt`, `Q/data/reset/DataResetTest.kt`

**Interfaces:**
- Consumes: `ReminderChanges` (Task 2).
- Produces: em `BrainViewModel` e `TodayViewModel`, o parâmetro `reminderScheduler: ReminderScheduling?` vira `reminderChanges: ReminderChanges? = null`; em `ReminderEditorViewModel`, `scheduler` vira `changes: ReminderChanges`; `DataReset` ganha `reminderChanges: ReminderChanges` e mantém `reminders`.

- [ ] **Step 1: Escreva os testes que falham**

```kotlin
// PendingFlushOnStopTest, com a notificação do lembrete exibida antes de deslizar
@Test fun today_doneOnStop_clearsThePostedNotification()   // → allNotifications.isEmpty()
@Test fun brain_deleteOnStop_clearsThePostedNotification() // → allNotifications.isEmpty()
// DataResetTest
@Test fun reset_clearsPostedReminderNotifications()        // para ResetMode.RECORDS e EVERYTHING
```

- [ ] **Step 2: Rode e veja falhar** — `./gradlew testDebugUnitTest --tests "com.personalorganizer.ui.common.PendingFlushOnStopTest" --tests "com.personalorganizer.data.reset.DataResetTest"`. Esperado: falha porque a notificação continua lá.
- [ ] **Step 3: Troque as cópias.** Apague `commitReminderDone` e `commitReminderDelete`. No `ReminderReceiver`, trate `ACTION_BRAIN_DONE` e `ACTION_BRAIN_SKIP` antes do `try` cujo `finally` reagenda, com a mesma guarda de `onboardingDone`, para reagendar uma vez só (`ReminderReceiverTest:180` e `:236` esperam 2 depois de duas ações). No `DataReset`, `forgetAll()` substitui o laço da linha 63, antes de apagar as tabelas.
- [ ] **Step 4: Confira que não sobrou cópia** — `grep -rn "cancelBrainReminder(" app/src/main/java`. Esperado: só `ReminderScheduler.kt` e `ReminderChanges.kt`.
- [ ] **Step 5: Rode** `./gradlew assembleDebug testDebugUnitTest`. Esperado: tudo passa.
- [ ] **Step 6: Commit** — `git add -u app && git commit -m "fix: clear the notification when a reminder is handled in the app"`

### Task 4: Gravação da captura rápida

**Files:**
- Create: `P/feature/brain/capture/CaptureViewModel.kt`
- Test: `Q/feature/brain/capture/CaptureViewModelTest.kt`

**Interfaces:**
- Consumes: `TestContainerRule`; `TaskRepository.observePending/observeCompleted`, `WatchRepository.observe(null, null)/tagsFor`, `DebtRepository.observeOpen/observePaid`, `TagRepository.observeAll`.
- Produces:

```kotlin
data class CaptureData(
    val loaded: Boolean = false,
    val tasks: List<TaskItem> = emptyList(),
    val watchItems: List<WatchItemEntity> = emptyList(),
    val debts: List<DebtEntity> = emptyList(),   // abertos, depois pagos
    val knownPeople: List<String> = emptyList(), // de `debts`, sem repetição
    val tags: List<String> = emptyList(),
)
class CaptureViewModel(tasks: TaskRepository, lists: ListRepository, watchItems: WatchRepository, debts: DebtRepository, tags: TagRepository) : ViewModel() {
    val data: StateFlow<CaptureData>
    suspend fun watchTags(id: Long): List<String>
    fun saveTask(id: Long?, title: String, note: String?, important: Boolean, tags: List<String>)
    fun deleteTask(id: Long)
    fun createList(name: String, emoji: String?, pinned: Boolean, onCreated: (Long) -> Unit)
    fun saveWatchItem(id: Long?, title: String, kind: WatchKind, note: String?, tags: List<String>)
    fun deleteWatchItem(id: Long)
    fun saveDebt(id: Long?, direction: DebtDirection, person: String, amountCents: Long, description: String?, day: LocalDate)
    fun deleteDebt(id: Long)
}
```

- [ ] **Step 1: Escreva os testes**

```kotlin
@Test fun knownPeople_includesPaidDebtsOnce()   // Ana aberto, Bia pago, Ana pago → listOf("Ana", "Bia")
@Test fun saveTask_survivesClearingTheScreen()  // limpar o ViewModelStore logo após saveTask → a tarefa existe no banco
@Test fun createList_reportsTheNewId()          // onCreated recebe o id da lista gravada
```

- [ ] **Step 2: Rode e veja falhar** — `./gradlew testDebugUnitTest --tests "com.personalorganizer.feature.brain.capture.CaptureViewModelTest"`. Esperado: não compila.
- [ ] **Step 3: Implemente**, movendo os corpos de `BrainViewModel:340-500`. Os repositórios não são anuláveis.
- [ ] **Step 4: Rode e veja passar.**
- [ ] **Step 5: Commit** — `git add app/src/main/java/com/personalorganizer/feature/brain/capture app/src/test/java/com/personalorganizer/feature/brain/capture && git commit -m "feat: add the quick capture view model"`

### Task 5: Folhas de captura únicas

**Files:**
- Create: `P/feature/brain/capture/CaptureSheets.kt`
- Modify: `P/feature/today/TodayScreen.kt:170-255`, `P/feature/brain/BrainScreen.kt:144-340`, `P/feature/today/TodayViewModel.kt`, `P/feature/brain/BrainViewModel.kt`
- Test: `Q/feature/brain/capture/CaptureSheetsTest.kt`; ajustar `Q/feature/brain/BrainScreenTest.kt`, `BrainViewModelTest.kt`, `Q/feature/today/TodayViewModelTest.kt`

**Interfaces:**
- Consumes: `CaptureViewModel` (Task 4); as folhas existentes, sem mudar a assinatura delas.
- Produces:

```kotlin
@Stable class CaptureState { fun openMenu(); fun editTask(id: Long); fun editWatch(id: Long); fun editDebt(id: Long) }
@Composable fun rememberCaptureState(): CaptureState   // rememberSaveable
@Composable fun CaptureSheets(
    state: CaptureState, container: AppContainer,
    onNewNote: () -> Unit, onNewLink: () -> Unit, onNewReminder: () -> Unit, onNewDate: () -> Unit,
    onOpenList: (Long) -> Unit,
)
```

- [ ] **Step 1: Escreva os testes**

```kotlin
@Test fun debtFromToday_suggestsPeopleFromPaidDebts()      // TodayScreen, só um acerto pago com "Bia" → "Bia" aparece na folha
@Test fun editedItemSurvivesRecreation()                   // editTask(id); StateRestorationTester → a folha mostra o mesmo título
@Test fun editedItemDeleted_closesTheSheet()               // editTask(id); apaga no banco → nenhuma folha aberta
@Test fun editingTwoWatchItemsQuickly_opensTheLast()       // editWatch(a); editWatch(b) → título e tags de b
```

- [ ] **Step 2: Rode e veja falhar** — `./gradlew testDebugUnitTest --tests "com.personalorganizer.feature.brain.capture.CaptureSheetsTest"`. Esperado: não compila.
- [ ] **Step 3: Implemente.** `CaptureState` guarda uma folha aberta por vez (menu, tarefa, lista, filme, acerto) e o id em edição, em vez de cinco flags. Só abre a folha de edição depois que o item (e, no filme, as tags) carregou; com `data.loaded` e o item ausente, fecha. O dia do acerto vem de `container.logicalDay.today()`.
- [ ] **Step 4: Troque nas duas telas** e apague de `TodayViewModel` e `BrainViewModel` as funções que foram para `CaptureViewModel`, com os testes delas. Ações de deslizar e `setWatchStatus` ficam em `BrainViewModel`. Se `watchItems`/`lists` ficarem sem uso em alguma ViewModel, tire o parâmetro.
- [ ] **Step 5: Confira** — `grep -rn "showTaskSheet\|showDebtSheet" app/src/main/java`. Esperado: nenhuma linha.
- [ ] **Step 6: Crie `GLOSSARY.md`** na raiz com uma linha para cada termo: dia lógico, check-in, Cérebro, Acerto, Desfazer, mudança de lembrete (`ReminderChanges`), captura rápida (`CaptureSheets`).
- [ ] **Step 7: Rode** `./gradlew assembleDebug testDebugUnitTest`. Esperado: tudo passa.
- [ ] **Step 8: Commit** — `git add GLOSSARY.md app && git commit -m "fix: suggest the same people for debts on every screen"`

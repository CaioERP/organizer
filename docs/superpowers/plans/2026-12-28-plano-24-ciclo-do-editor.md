# Plano 24: Ciclo do editor Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** salvar ou apagar um lembrete, link, nota ou categoria nunca derruba o app nem grava duas vezes; a falha aparece na tela com o texto mantido.

**Architecture:** `EditorCycle` guarda ocupado, erro e fechamento, e roda a gravação no escopo do app. Cada ViewModel fica com seus campos e o que gravar. `TagSelection` junta a regra de tags repetida em nota e link. Rascunhos vão para o `SavedStateHandle`.

**Tech Stack:** Kotlin, Coroutines, Compose, kotlinx.serialization (já usada), JUnit4 + Robolectric.

**Spec:** `docs/superpowers/specs/2026-12-28-aprofundar-modulos-design.md` (item 5; defeito 4)

**Depende de:** plano 22 concluído (`ReminderChanges`, `RescheduleFailed`, `TestContainerRule`).

## Global Constraints

- Sem novo acesso à rede, sem mudança no schema do Room, sem dependência nova.
- Reaproveite as frases existentes: `date_save_failed` ("Não deu para salvar. Tente de novo."), `date_delete_failed` ("Não deu para apagar. Tente de novo.") e `date_reschedule_failed`.
- `ImportantDateEditorViewModel` e `ExerciseEditorViewModel` não são reescritos; servem de modelo.
- Commits em inglês, Conventional Commits. `P/` e `Q/` como no plano 22. Números de linha são aproximados.

## Review Focus

1. Nota nova gravada, mas uma foto falhou: tentar de novo completa a mesma nota, não cria outra. (Task 3)
2. Tocar Voltar com a gravação em andamento: ela termina, e a tela não fecha duas vezes. (Tasks 1 e 2)
3. Texto compartilhado abre o link, o processo morre e volta: vale o que a pessoa digitou, não o texto original. (Task 4)
4. Rascunho restaurado de um item que existe: a leitura do banco não passa por cima do rascunho. (Task 4)
5. "Ocupado" não é restaurado depois que o processo morre: o botão Salvar volta habilitado. (Task 4)

---

### Task 1: `EditorCycle` e categoria

**Files:**
- Create: `P/ui/common/EditorCycle.kt`
- Modify: `P/feature/categories/CategoryEditorViewModel.kt:225-242`, `P/feature/categories/CategoryEditorScreen.kt:95`
- Test: `Q/ui/common/EditorCycleTest.kt`, `Q/feature/categories/CategoryEditorViewModelTest.kt`

**Interfaces:**
- Produces:

```kotlin
data class EditorStatus(val busy: Boolean = false, @StringRes val errorRes: Int? = null, val shouldClose: Boolean = false)

class EditorCycle(private val scope: CoroutineScope) {
    val status: StateFlow<EditorStatus>
    /** Roda [action] se nada estiver em andamento e o editor não tiver terminado. Sucesso encerra o editor. */
    fun run(failureRes: (Throwable) -> Int, action: suspend () -> Unit): Boolean
    fun consumeClose()
}
@Composable fun CloseWhenDone(cycle: EditorCycle, onClose: () -> Unit)
@Composable fun EditorError(@StringRes errorRes: Int?)   // aparência do erro de ImportantDateEditorScreen:129
```

- `CategoryEditorViewModel(id, repo, appScope)`: `fun save()`, `val cycle: EditorCycle`.

- [ ] **Step 1: Escreva os testes**

```kotlin
@Test fun secondRunWhileBusy_isRefused()        // run suspenso; run → false; a ação rodou 1 vez
@Test fun failure_showsTheMessageAndAllowsRetry() // lança → busy=false, errorRes==R.string.date_save_failed; run de novo → errorRes==null, shouldClose
@Test fun success_closesOnceAndRefusesMore()    // consumeClose() → shouldClose=false; run → false
@Test fun cancellation_isNotShownAsAFailure()   // CancellationException → busy=false, errorRes==null
// CategoryEditorViewModelTest
@Test fun doubleSave_createsOneCategory()       // save(); save() → 1 categoria a mais
@Test fun failedSave_keepsTheDraft()            // trigger BEFORE INSERT com RAISE(ABORT) → errorRes, nome mantido; sem o trigger, save() → gravada
```

- [ ] **Step 2: Rode e veja falhar** — `./gradlew testDebugUnitTest --tests "com.personalorganizer.ui.common.EditorCycleTest" --tests "com.personalorganizer.feature.categories.CategoryEditorViewModelTest"`. Esperado: não compila.
- [ ] **Step 3: Implemente.** A guarda é atômica (`compareAndSet` ou um booleano sob trava), não uma leitura seguida de escrita. "Terminou" é interno e continua verdadeiro depois de `consumeClose()`. Na tela, `CloseWhenDone` substitui `vm.save(onClose)` e Salvar fica desabilitado com `busy`.
- [ ] **Step 4: Rode e veja passar.**
- [ ] **Step 5: Commit** — `git add app && git commit -m "fix: save a category once and show save failures"`

### Task 2: Lembrete e link

**Files:**
- Create: `P/ui/common/TagSelection.kt`
- Modify: `P/feature/brain/reminders/ReminderEditorViewModel.kt`, `ReminderEditorScreen.kt:124,264`, `P/feature/brain/links/LinkEditorViewModel.kt`, `LinkEditorScreen.kt:212,239`
- Test: Create `Q/feature/brain/reminders/ReminderEditorViewModelTest.kt`, `Q/ui/common/TagSelectionTest.kt`; Modify `Q/feature/brain/links/LinkEditorViewModelTest.kt`

**Interfaces:**
- Consumes: `EditorCycle`, `CloseWhenDone`, `EditorError` (Task 1); `ReminderChanges`, `RescheduleFailed` (plano 22).
- Produces: `fun toggledTag(selected: List<String>, tag: String): List<String>` e `fun withTag(selected: List<String>, available: List<String>, tag: String): List<String>`; nas duas ViewModels, `save()` e `delete()` sem callback, `val cycle: EditorCycle`, parâmetro novo `appScope: CoroutineScope`, e `saving` sai do estado.

- [ ] **Step 1: Escreva os testes**

```kotlin
// TagSelectionTest
@Test fun toggledTag_ignoresCaseAndAccents()  // toggledTag(listOf("Saúde"), "saude") → vazio
@Test fun withTag_usesTheExistingSpelling()   // withTag(vazio, listOf("Saúde"), " saude ") → listOf("Saúde")
// ReminderEditorViewModelTest
@Test fun failedSave_keepsTheTextAndShowsTheMessage()   // errorRes==date_save_failed, title mantido
@Test fun rescheduleFailure_thenRetry_keepsOneReminder() // 1ª: errorRes==date_reschedule_failed; 2ª → 1 lembrete, shouldClose
@Test fun doubleDelete_runsOnce()                       // reminders.cancelled.size == 1
@Test fun save_finishesAfterTheScreenIsGone()           // limpa o ViewModelStore com a gravação em andamento → gravado
// LinkEditorViewModelTest
@Test fun failedSave_keepsTheTextAndShowsTheMessage()
@Test fun failedDelete_showsTheMessage()                // errorRes==date_delete_failed, link continua no banco
```

- [ ] **Step 2: Rode e veja falhar** — `./gradlew testDebugUnitTest --tests "com.personalorganizer.feature.brain.reminders.ReminderEditorViewModelTest" --tests "com.personalorganizer.feature.brain.links.LinkEditorViewModelTest" --tests "com.personalorganizer.ui.common.TagSelectionTest"`. Esperado: não compila.
- [ ] **Step 3: Implemente.** O id em edição vira `private var currentId`, atualizado depois de gravar e a partir de `RescheduleFailed.id`. `normalizeKey` continua sendo a regra de comparação das tags.
- [ ] **Step 4: Rode e veja passar.**
- [ ] **Step 5: Commit** — `git add app && git commit -m "fix: keep reminder and link edits when saving fails"`

### Task 3: Nota

**Files:**
- Modify: `P/feature/brain/notes/NoteEditorViewModel.kt`, `NoteEditorScreen.kt:307,334`
- Test: `Q/feature/brain/notes/NoteEditorViewModelTest.kt`

**Interfaces:**
- Consumes: Tasks 1 e 2.
- Produces: `NoteEditorViewModel` com `save()`, `delete()`, `cycle`, `appScope`; sai `extraSaveContext` (os testes controlam o `appScope`).

- [ ] **Step 1: Escreva os testes**

```kotlin
@Test fun photoFailureOnANewNote_retryCompletesTheSameNote() // trigger BEFORE INSERT na tabela de fotos; save → errorRes; sem o trigger, save → 1 nota, 1 foto
@Test fun failedSave_thenLeaving_deletesThePendingPhotoFile() // falha, limpa o ViewModelStore → o arquivo não existe
@Test fun leavingDuringSave_keepsThePhotoFile()               // limpa durante a gravação → nota, registro da foto e arquivo existem
@Test fun failedDelete_keepsTheNoteAndShowsTheMessage()       // errorRes==date_delete_failed
```

- [ ] **Step 2: Rode e veja falhar** — `./gradlew testDebugUnitTest --tests "com.personalorganizer.feature.brain.notes.NoteEditorViewModelTest"`.
- [ ] **Step 3: Implemente.** A posse das fotos continua sendo tomada de forma síncrona antes de suspender (o comentário em `save` explica por quê). Se a gravação falhar com a tela já fechada (`cleared`), apague ali os arquivos pendentes, porque `onCleared` não roda de novo. Em `delete`, apague a nota antes dos arquivos pendentes e devolva a posse deles se falhar.
- [ ] **Step 4: Rode e veja passar.**
- [ ] **Step 5: Commit** — `git add -u app && git commit -m "fix: finish the same note when a photo fails to save"`

### Task 4: Rascunhos

**Files:**
- Create: `P/ui/common/DraftStore.kt`
- Modify: as três ViewModels das Tasks 2 e 3 e a criação delas nas telas (`createSavedStateHandle()`, como em `ImportantDateEditorScreen.kt`)
- Test: `ReminderEditorViewModelTest`, `LinkEditorViewModelTest`, `NoteEditorViewModelTest`

**Interfaces:**
- Produces:

```kotlin
class DraftStore<T : Any>(private val handle: SavedStateHandle, private val key: String, private val serializer: KSerializer<T>) {
    fun read(): T?          // null se ausente ou ilegível
    fun write(draft: T)
}
```

- [ ] **Step 1: Escreva os testes** (segunda ViewModel criada com o mesmo `SavedStateHandle`)

```kotlin
// nas três
@Test fun draft_survivesProcessDeath()          // campos digitados voltam, inclusive ao editar um item existente; cycle.status.busy == false
// LinkEditorViewModelTest
@Test fun draft_winsOverTheSharedText()         // prefill "https://a.com"; setUrl("https://b.com"); recria → "https://b.com"
// NoteEditorViewModelTest
@Test fun draft_restoresPendingPhotos()         // foto importada; recria; save → 1 foto na nota
@Test fun draft_dropsAPhotoWhoseFileIsGone()    // apaga o arquivo; recria → photos vazio
// ReminderEditorViewModelTest
@Test fun draft_keepsTheIdAlreadySaved()        // RescheduleFailed; recria; save → 1 lembrete
```

- [ ] **Step 2: Rode e veja falhar** — mesmo comando das Tasks 2 e 3.
- [ ] **Step 3: Implemente.** Cada ViewModel tem um `@Serializable private data class PersistedDraft` com `currentId` e os campos editáveis; a nota inclui as fotos adicionadas e as removidas. Grave a cada mudança de campo. Com rascunho presente, não carregue os campos do banco nem do prefill; as tags disponíveis continuam vindo do banco.
- [ ] **Step 4: Acrescente ao `GLOSSARY.md`** o termo ciclo do editor (`EditorCycle`).
- [ ] **Step 5: Rode** `./gradlew assembleDebug testDebugUnitTest`. Esperado: tudo passa.
- [ ] **Step 6: Commit** — `git add GLOSSARY.md app && git commit -m "feat: keep reminder, link and note drafts when the process dies"`

# Plano 5 — Cérebro B: lembretes, datas, listas, ver e ler, acertos — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Completar o Cérebro com lembretes recorrentes (com notificação), datas importantes, listas reaproveitáveis, "Quero ver ou ler" e "Acertos", integrados à tela Hoje ("Para hoje"), ao calendário e à página do dia.

**Architecture:** Regras de data em Kotlin puro (`Recurrence`, `ImportantDates`), testadas na JVM. Cada tipo tem entidade, repositório e uma lista dentro da aba Cérebro. Os pontos de extensão dos planos 2–4 recebem os novos tipos: `ReminderScheduling.registerExtraScheduler` (alarmes dos lembretes), `DayMarkerSource` (calendário), `BrainSearchSource` (busca), `BrainDaySections` (página do dia), `BrainFilter` (chips) e `QuickCaptureSheet` (botão "+").

**Tech Stack:** o mesmo dos planos anteriores.

**Spec:** `docs/superpowers/specs/2026-12-19-habit-tracker-design.md` (5.8.3 a 5.8.8; 5.9; 5.10 item 5)

**Pré-requisito:** plano 4 concluído.

## Global Constraints

- Tudo dos planos anteriores continua valendo. Banco continua em `version = 1` (regenerar e commitar o esquema).
- Repetições de lembrete: uma vez · todo dia · toda semana · todo mês no dia X · todo ano (spec 5.8.3).
- "Todo mês no dia 31" cai no último dia de meses curtos e **volta para 31** nos meses longos (o dia de referência é guardado, não o da última ocorrência).
- 29/02 cai em 28/02 em anos não bissextos (lembretes anuais e datas importantes).
- Lembrete **com** horário: notificação no dia e horário. **Sem** horário: entra no lembrete diário do check-in; se o check-in já estiver feito, sai uma notificação de resumo só com os lembretes no mesmo horário (spec 5.8.3). Esse resumo sai **mesmo em dias da semana sem lembrete diário**, no horário do lembrete diário (decisão deste plano).
- "Marcar como feito" grava a conclusão no dia lógico em que foi marcado e avança para a próxima ocorrência; "Pular esta vez" avança sem marcar. Vencido e não marcado = atrasado, visível até concluir ou pular.
- Datas importantes: aviso padrão **3 dias antes e no dia**; opções: no dia, 1, 3, 7 dias antes (spec 5.8.4). Os avisos saem no horário do lembrete diário, agrupados no mesmo resumo.
- Acertos: valores em centavos (`Long`); formato pt-BR "R$ 1.234,56"; sem pagamento parcial (spec 5.8.8).
- Ordem dos chips da aba Cérebro: Tudo · Lembretes · Tarefas · Notas · Links · Listas · Ver e ler · Acertos (spec 5.8).

## Review Focus

1. **Lembrete mensal criado no dia 31 de janeiro**: próximas ocorrências 28/02, 31/03, 30/04, 31/05 (Task 1).
2. **Lembrete atrasado vários ciclos** (diário não marcado por 5 dias): aparece uma vez como "atrasado 5d", não cinco vezes; marcar como feito avança para a próxima data **a partir de hoje** (Task 1).
3. **Valor digitado de jeitos diferentes**: "50", "50,5", "1.234,56", "R$ 20" viram 5000, 5050, 123456, 2000 centavos; "abc" e "" são rejeitados (Task 5).
4. **Mesma pessoa escrita diferente** ("Rennan", "rennan ", "Renan" não): "Rennan" e "rennan " somam no mesmo saldo; "Renan" é outra pessoa (Task 5).
5. **Muitos lembretes sem horário no mesmo dia**: uma única notificação de resumo, não uma por lembrete (Task 2).

---

### Task 1: Regras de recorrência e datas

**Files:**
- Create: `app/src/main/java/com/personalorganizer/domain/reminders/Recurrence.kt`, `app/src/main/java/com/personalorganizer/domain/reminders/ImportantDates.kt`
- Test: `app/src/test/java/com/personalorganizer/domain/reminders/RecurrenceTest.kt`, `ImportantDatesTest.kt`

**Interfaces:**
- Produces:

```kotlin
enum class Repeat { ONCE, DAILY, WEEKLY, MONTHLY, YEARLY }
data class RecurrenceRule(val repeat: Repeat, val anchor: LocalDate)   // anchor = primeira data; MONTHLY usa anchor.dayOfMonth; YEARLY usa mês/dia do anchor
object Recurrence {
  fun occurrenceOnOrAfter(rule: RecurrenceRule, date: LocalDate): LocalDate?    // primeira ocorrência >= date (>= anchor); null se ONCE e date > anchor
  fun nextAfter(rule: RecurrenceRule, due: LocalDate): LocalDate?               // ocorrência seguinte a `due`; ONCE -> null
  fun occurrencesBetween(rule: RecurrenceRule, from: LocalDate, to: LocalDate): List<LocalDate>
  fun advanceFromToday(rule: RecurrenceRule, due: LocalDate, today: LocalDate): LocalDate?  // primeira ocorrência estritamente posterior a max(due, today); ONCE -> null
}
object ImportantDates {
  fun nextOccurrence(month: Int, day: Int, from: LocalDate): LocalDate        // 29/02 -> 28/02 em ano não bissexto
  fun daysUntil(month: Int, day: Int, today: LocalDate): Int
  fun ageOn(year: Int?, occurrence: LocalDate): Int?                          // "faz 58 anos"
  fun isInAlertWindow(month: Int, day: Int, alertDaysBefore: Set<Int>, today: LocalDate): Boolean   // daysUntil in alertDaysBefore
  fun countdownLabel(daysUntil: Int): String                                  // 0 "hoje", 1 "amanhã", n "em n dias"
}
```
Regra de avanço (Review Focus 2): ao concluir ou pular um lembrete com data `due`, a próxima data é a primeira ocorrência estritamente posterior a `max(due, hoje)` — atrasos de vários ciclos não geram pendências acumuladas.

- [ ] **Step 1: Testes** — `monthly31_clampsAndReturns` (anchor 2027-01-31: 02-28, 03-31, 04-30, 05-31), `yearlyLeapDay` (anchor 2028-02-29 → 2029-02-28 → 2032-02-29), `weeklyAddsSeven`, `dailyAddsOne`, `onceHasNoNext`, `occurrenceOnOrAfter_beforeAnchor_isAnchor`, `advanceFromToday_skipsMissedCycles` (diário, due 15, hoje 20 → 21), `advanceFromToday_onTime` (mensal, due = hoje 15/01 → 15/02), `occurrencesBetween_month`. Datas: `nextOccurrence_thisYearOrNext`, `leapDayBirthday_nonLeapYear` (29/02 em 2027 → 28/02), `ageOn_withYear` (1968, ocorrência 2026 → 58), `ageOn_withoutYear_isNull`, `alertWindow_default3AndZero`, `countdownLabels`.
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*RecurrenceTest" --tests "*ImportantDatesTest"` · FAIL
- [ ] **Step 3: Implementar**
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: recurrence and important date rules"`

---

### Task 2: Lembretes recorrentes e datas importantes (dados, telas e notificações)

**Files:**
- Modify: `data/db/Entities.kt`, `Daos.kt`, `AppDatabase.kt`, `AppContainer.kt`, `App.kt`, `core/reminders/ReminderReceiver.kt`, `NotificationHelper.kt`, `AndroidManifest.xml`
- Create: `app/src/main/java/com/personalorganizer/data/repo/BrainReminderRepository.kt`, `app/src/main/java/com/personalorganizer/core/reminders/BrainReminderScheduler.kt`, `app/src/main/java/com/personalorganizer/feature/brain/reminders/RemindersList.kt`, `ReminderEditorScreen.kt`, `ReminderEditorViewModel.kt`, `ImportantDateEditorScreen.kt`
- Test: `app/src/test/java/com/personalorganizer/data/repo/BrainReminderRepositoryTest.kt`, `app/src/test/java/com/personalorganizer/core/reminders/BrainReminderSchedulerTest.kt`

**Interfaces:**
- Produces:

```kotlin
@Entity("reminders") data class ReminderEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val title: String, val note: String?, val repeat: Repeat,
  val anchorEpochDay: Long, val minuteOfDay: Int?, val nextDueEpochDay: Long?, val createdAt: Long)      // nextDue null = encerrado (ONCE concluído)
enum class ReminderAction { DONE, SKIPPED }
@Entity("reminder_logs", foreignKeys = [ForeignKey(ReminderEntity::class, ["id"], ["reminderId"], onDelete = CASCADE)], indices = [Index("reminderId"), Index("actionEpochDay")])
data class ReminderLogEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val reminderId: Long, val dueEpochDay: Long, val action: ReminderAction, val actionEpochDay: Long, val at: Long)
@Entity("important_dates") data class ImportantDateEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val title: String, val month: Int, val day: Int, val year: Int?, val note: String?, val alertDaysBeforeJson: String /* Set<Int> */)

data class DueReminder(val id: Long, val title: String, val note: String?, val due: LocalDate, val time: LocalTime?, val overdueDays: Int)
data class UpcomingDate(val id: Long, val title: String, val occurrence: LocalDate, val daysUntil: Int, val age: Int?)
class BrainReminderRepository(db, logicalDay: LogicalDay) {
  fun observeReminders(): Flow<List<ReminderEntity>>
  fun observeDueOrOverdue(today: LocalDate): Flow<List<DueReminder>>          // nextDue <= today, um por lembrete
  fun observeDates(): Flow<List<UpcomingDate>>                                // ordenadas pela próxima ocorrência
  fun observeDatesInAlertWindow(today: LocalDate): Flow<List<UpcomingDate>>
  suspend fun saveReminder(id: Long?, title: String, note: String?, repeat: Repeat, anchor: LocalDate, time: LocalTime?): Long  // nextDue = occurrenceOnOrAfter(anchor, hoje)
  suspend fun markDone(id: Long); suspend fun skip(id: Long)                  // log no dia lógico atual + advanceFromToday
  suspend fun deleteReminder(id: Long)
  suspend fun saveDate(id: Long?, title: String, month: Int, day: Int, year: Int?, note: String?, alertDaysBefore: Set<Int>): Long
  suspend fun deleteDate(id: Long)
  suspend fun logsOn(day: LocalDate): List<Pair<ReminderLogEntity, String /* título */>>
  suspend fun dueOn(day: LocalDate): List<ReminderEntity>                     // para dias futuros na página do dia (occurrencesBetween)
}
class BrainReminderScheduler(context, clock, zone, repo, settings) {
  suspend fun schedule()   // um alarme exato por lembrete COM horário, na nextDue+hora (request code = 10_000 + id); registrado via reminders.registerExtraScheduler
}
```
Notificações (canal novo `brain_reminders`, "Lembretes do Cérebro"):
- Com horário: título = título do lembrete; texto = nota ou "Toque para ver"; ações "Feito" e "Pular" (broadcast para o `ReminderReceiver`, ação `ACTION_BRAIN_DONE`/`ACTION_BRAIN_SKIP` com o id), que gravam e reagendam.
- Sem horário e datas: no `ReminderReceiver` do lembrete diário, monta a lista do dia (lembretes sem horário vencidos hoje/atrasados + datas na janela de aviso). Se o check-in ainda vai notificar, acrescenta ao texto "+ N lembretes"; se o check-in já foi feito (ou não há check-in hoje), mostra uma notificação de resumo "Para hoje" com até 5 linhas (`InboxStyle`) e "+ N" se houver mais. O alarme diário passa a ser agendado **todos os dias** quando existir algum lembrete sem horário ou data importante; nos dias fora de `reminderDays` ele só mostra o resumo, nunca o check-in.

Telas: aba "Lembretes" com alternância "Lembretes | Datas". Lembretes: atrasados no topo ("atrasado 2d", em `Palette.flame`), depois próximos por data; cada item com caixa de marcar (feito) e menu "Pular esta vez". Editor: título, nota, data, "Horário (opcional)", repetição (5 opções), "Salvar". Datas: ordenadas pela próxima ocorrência com "em 5 dias"/"amanhã"/"hoje" e "faz 58 anos" quando houver ano; editor com dia/mês, ano opcional, nota, avisos (chips "No dia", "1 dia antes", "3 dias antes", "7 dias antes"; padrão no dia + 3).

- [ ] **Step 1: Testes** — Repo (Robolectric): `save_setsNextDueOnOrAfterToday`, `markDone_logsOnLogicalDayAndAdvances`, `skip_logsSkippedAndAdvances`, `once_markDone_closes` (nextDue null, some de due), `overdueShownOnce` (Review Focus 2), `datesInAlertWindow`. Scheduler (`ShadowAlarmManager`): `schedulesOnlyTimedReminders`, `doneActionReschedules`, `dailySummary_oneNotificationForManyUntimed` (Review Focus 5: 4 lembretes sem horário + check-in feito → 1 notificação), `dailyCheckInText_appendsReminderCount` ("+ 2 lembretes"), `dailyAlarm_scheduledEveryDayWhenUntimedExist`.
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*BrainReminderRepositoryTest" --tests "*BrainReminderSchedulerTest"` · FAIL
- [ ] **Step 3: Implementar**; regenerar o esquema
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: recurring reminders and important dates"`

---

### Task 3: Listas reaproveitáveis

**Files:**
- Modify: `data/db/Entities.kt`, `Daos.kt`, `AppDatabase.kt`, `AppContainer.kt`
- Create: `app/src/main/java/com/personalorganizer/data/repo/ListRepository.kt`, `app/src/main/java/com/personalorganizer/feature/brain/lists/ListsOverview.kt`, `ListDetailScreen.kt`, `ListDetailViewModel.kt`
- Test: `app/src/test/java/com/personalorganizer/data/repo/ListRepositoryTest.kt`

**Interfaces:**
- Produces:

```kotlin
@Entity("lists") data class ListEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val emoji: String?, val colorIndex: Int?, val pinned: Boolean, val sortOrder: Int, val createdAt: Long)
@Entity("list_items", foreignKeys = [ForeignKey(ListEntity::class, ["id"], ["listId"], onDelete = CASCADE)], indices = [Index("listId")])
data class ListItemEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val listId: Long, val text: String, val checked: Boolean, val sortOrder: Int)
class ListRepository(db) {
  fun observeLists(): Flow<List<Pair<ListEntity, Pair<Int, Int>>>>   // (lista, (marcados, total)); fixadas primeiro
  fun observeItems(listId: Long): Flow<List<ListItemEntity>>        // não marcados por sortOrder, depois marcados
  suspend fun saveList(id: Long?, name: String, emoji: String?, colorIndex: Int?, pinned: Boolean): Long
  suspend fun addItem(listId: Long, text: String); suspend fun setChecked(itemId: Long, checked: Boolean)
  suspend fun renameItem(itemId: Long, text: String); suspend fun deleteItem(itemId: Long)
  suspend fun uncheckAll(listId: Long); suspend fun deleteList(id: Long); suspend fun reorderItems(listId: Long, ids: List<Long>)
}
```
UI: visão geral com cartões (emoji, nome, "3 de 12"), fixadas no topo; detalhe com campo "Adicionar item" sempre visível no topo (Enter adiciona e mantém o foco), itens com caixa de marcar, seção recolhível "Marcados (N)" com "Desmarcar todos".

- [ ] **Step 1: Testes** — `checkedItemsGoLast`, `uncheckAll_resetsList`, `counts_checkedAndTotal`, `pinnedFirst`, `blankItem_ignored`, `deleteList_cascadesItems`.
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*ListRepositoryTest"` · FAIL
- [ ] **Step 3: Implementar**
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: reusable lists"`

---

### Task 4: Quero ver ou ler

**Files:**
- Modify: `data/db/Entities.kt`, `Daos.kt`, `AppDatabase.kt`, `AppContainer.kt`
- Create: `app/src/main/java/com/personalorganizer/data/repo/WatchRepository.kt`, `app/src/main/java/com/personalorganizer/feature/brain/watch/WatchList.kt`, `WatchEditorSheet.kt`
- Test: `app/src/test/java/com/personalorganizer/data/repo/WatchRepositoryTest.kt`

**Interfaces:**
- Produces:

```kotlin
enum class WatchKind(val label: String) { MOVIE("Filme"), SERIES("Série"), BOOK("Livro"), PLACE("Lugar"), OTHER("Outro") }
enum class WatchStatus(val label: String) { WANT("Quero"), IN_PROGRESS("Em andamento"), DONE("Terminei") }
@Entity("watch_items") data class WatchItemEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val title: String, val kind: WatchKind, val status: WatchStatus,
  val note: String?, val rating: Int?, val addedEpochDay: Long, val finishedEpochDay: Long?)
class WatchRepository(db, tags: TagRepository, logicalDay: LogicalDay) {
  fun observe(status: WatchStatus?, kind: WatchKind?): Flow<List<WatchItemEntity>>
  fun observeFinishedOn(day: LocalDate): Flow<List<WatchItemEntity>>
  suspend fun save(id: Long?, title: String, kind: WatchKind, note: String?, tags: List<String>): Long   // novo entra como WANT, addedEpochDay = hoje
  suspend fun setStatus(id: Long, status: WatchStatus)   // DONE grava finishedEpochDay = hoje; sair de DONE limpa finishedEpochDay e rating
  suspend fun setRating(id: Long, rating: Int?)          // 1..5, só quando DONE
  suspend fun delete(id: Long)
}
```
UI: filtros por status (chips) e tipo (menu); item com ícone do tipo, título, status; ao passar para "Terminei", pergunta a avaliação (5 estrelas, "Pular").

- [ ] **Step 1: Testes** — `newItem_isWant`, `done_recordsFinishDay`, `leavingDone_clearsFinishAndRating`, `rating_onlyWhenDone` (`assertFailsWith<IllegalStateException>`), `filterByStatusAndKind`, `tagsUseWatchType`.
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*WatchRepositoryTest"` · FAIL
- [ ] **Step 3: Implementar**
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: watch and read list"`

---

### Task 5: Acertos (quem deve a quem)

**Files:**
- Modify: `data/db/Entities.kt`, `Daos.kt`, `AppDatabase.kt`, `AppContainer.kt`
- Create: `app/src/main/java/com/personalorganizer/core/text/Money.kt`, `app/src/main/java/com/personalorganizer/data/repo/DebtRepository.kt`, `app/src/main/java/com/personalorganizer/feature/brain/debts/DebtsScreen.kt`, `DebtEditorSheet.kt`
- Test: `app/src/test/java/com/personalorganizer/core/text/MoneyTest.kt`, `app/src/test/java/com/personalorganizer/data/repo/DebtRepositoryTest.kt`

**Interfaces:**
- Produces:

```kotlin
fun parseMoneyPtBr(input: String): Long?       // centavos; aceita "R$", espaços, milhar com ponto, decimal com vírgula; "" / "abc" / negativo -> null
fun formatMoney(cents: Long): String           // "R$ 1.234,56" (espaço não separável normal)
enum class DebtDirection { OWED_TO_ME, I_OWE }
@Entity("debts") data class DebtEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val direction: DebtDirection, val person: String, val personKey: String,
  val amountCents: Long, val description: String?, val epochDay: Long, val paidEpochDay: Long?)
data class PersonBalance(val person: String, val netCents: Long)   // > 0: a pessoa te deve; < 0: você deve
data class DebtSummary(val toReceiveCents: Long, val toPayCents: Long, val byPerson: List<PersonBalance>)   // só em aberto; byPerson sem saldo zero, maior valor absoluto primeiro
class DebtRepository(db, logicalDay: LogicalDay) {
  fun observeOpen(): Flow<List<DebtEntity>>; fun observePaid(): Flow<List<DebtEntity>>; fun observeSummary(): Flow<DebtSummary>
  fun observeOn(day: LocalDate): Flow<List<DebtEntity>>   // criados OU quitados no dia
  suspend fun save(id: Long?, direction: DebtDirection, person: String, amountCents: Long, description: String?, day: LocalDate): Long   // personKey = normalizeKey(person)
  suspend fun markPaid(id: Long); suspend fun reopen(id: Long); suspend fun delete(id: Long)
}
```
O nome exibido no resumo é o do lançamento mais recente daquela `personKey`. Textos: "Rennan te deve R$ 50,00" / "Você deve R$ 30,00 para Pedro"; registro na página do dia "Rennan: R$ 50,00 (almoço)" e quitação "✓ Rennan pagou R$ 50,00" / "✓ Você pagou R$ 30,00 para Pedro".
Tela: resumo no topo ("A receber", "A pagar", saldos por pessoa), lista "Em aberto" com "Marcar como pago", "Quitados" recolhível; editor com "Me devem | Eu devo", pessoa (sugestões dos nomes já usados), valor (teclado numérico), descrição, data.

- [ ] **Step 1: Testes** — Money (Review Focus 3): `parse_variants` ("50"→5000, "50,5"→5050, "1.234,56"→123456, "R$ 20"→2000), `parse_rejects` ("", "abc", "-5"), `format` (123456 → "R$ 1.234,56"; 5 → "R$ 0,05"). Repo: `summary_netsByPerson` (me devem 50 + eu devo 20 para a mesma pessoa → +30), `personKey_ignoresCaseAndSpaces` (Review Focus 4: "Rennan" e "rennan " juntos; "Renan" separado), `markPaid_recordsDayAndLeavesSummary`, `observeOn_createdOrPaid`.
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*MoneyTest" --tests "*DebtRepositoryTest"` · FAIL
- [ ] **Step 3: Implementar**
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: debts tracking"`

---

### Task 6: Integração (chips, busca, "+", Hoje, calendário, página do dia)

**Files:**
- Modify: `feature/brain/BrainFilter.kt`, `BrainScreen.kt`, `BrainViewModel.kt`, `QuickCaptureSheet.kt`, `DaySections.kt`, `feature/today/TodayViewModel.kt`, `TodayScreen.kt`, `AppContainer.kt` (registra fontes de busca e de marcadores)
- Test: `app/src/test/java/com/personalorganizer/feature/brain/BrainScreenTest.kt`, `feature/today/TodayScreenTest.kt`, `feature/brain/DaySectionsTest.kt`, `data/repo/BrainSearchTest.kt` (acrescentar), `app/src/test/java/com/personalorganizer/data/repo/BrainMarkerSourceTest.kt`

**Interfaces:**
- Produces:
  - `BrainFilter` com os 8 valores na ordem da spec; os novos mostram as telas das Tasks 2–5.
  - `QuickCaptureSheet`: Nota, Link, Tarefa, Lembrete, Data, Lista, Ver e ler, Acerto.
  - `BrainSearchSource` novos: lembretes (título, nota), datas (título), listas (nome e itens), ver e ler (título, nota, tags), acertos (pessoa, descrição).
  - `DayMarkerSource` novo: dias com lembrete previsto (`occurrencesBetween` + `nextDue`) ou data importante.
  - Tela Hoje, item 5 da spec 5.10, "Para hoje" (entre o aviso de dias perdidos e as sequências): lembretes vencidos hoje/atrasados com caixa de marcar e "atrasado Nd", e datas na janela de aviso ("Aniversário da mãe em 5 dias", "faz 58 anos"); some quando vazio. "Salvo hoje" passa a incluir lembretes concluídos hoje, itens terminados e acertos do dia.
  - `BrainDaySections` acrescenta: "Lembretes" (concluídos/pulados no dia; em dias futuros, os previstos), "Datas", "Terminados" ("✓ Terminou: Duna"), "Acertos"; e o botão "Adicionar a este dia" ganha "Lembrete".

- [ ] **Step 1: Testes** — Tela Cérebro: `chipsInSpecOrder`. Busca: `findsListItems`, `findsDebtPerson`. Marcadores: `markers_includeFutureReminderOccurrences`, `markers_includeImportantDates`. Hoje: `paraHoje_showsOverdueWithBadge`, `paraHoje_checkboxMarksDone`, `paraHoje_hiddenWhenEmpty`. DaySections: `futureDay_showsScheduledReminders`, `pastDay_showsDoneAndFinishedAndDebts`.
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*BrainScreenTest" --tests "*TodayScreenTest" --tests "*DaySectionsTest" --tests "*BrainSearchTest" --tests "*BrainMarkerSourceTest"` · FAIL
- [ ] **Step 3: Implementar**
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: integrate brain b into today, calendar and day page"`

---

### Task 7: Verificação

- [ ] **Step 1:** `./gradlew clean assembleDebug testDebugUnitTest lintDebug` · BUILD SUCCESSFUL, nenhum teste falhando.
- [ ] **Step 2:** `git status` limpo; esquema atualizado e commitado.

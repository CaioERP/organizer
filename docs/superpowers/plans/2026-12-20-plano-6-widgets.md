# Plano 6 — Widgets — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Os quatro widgets da tela inicial (Check-in, Contador, Sim ou não, Captura rápida), atualizando na hora quando algo muda e na virada do dia.

**Architecture:** Jetpack Glance. A lógica de cada widget fica num "modelo" puro (`*WidgetModel.from(...)`), testado na JVM; o composable Glance só desenha o modelo. As ações dos botões são `ActionCallback`s que chamam os repositórios do `AppContainer`. A categoria de cada widget fica no estado Glance do widget (`PreferencesGlanceStateDefinition`), escolhida numa Activity de configuração. Um observador no `App` junta as mudanças do banco (com debounce) e chama `updateAll`; um alarme na virada das 4h atualiza tudo.

**Tech Stack:** acrescentar `androidx.glance:glance-appwidget` e `androidx.glance:glance-material3` (última estável) e, para testes, `androidx.glance:glance-appwidget-testing`.

**Spec:** `docs/superpowers/specs/2026-12-19-habit-tracker-design.md` (5.12) e `mockups/widgets-v1.html`

**Pré-requisito:** plano 5 concluído (a Captura rápida abre as telas de nota e link do plano 4).

## Global Constraints

- Tudo dos planos anteriores continua valendo.
- Tamanhos: Check-in 4×1, Contador 2×2, Sim ou não 2×1, Captura rápida 2×1 (spec 5.12); todos redimensionáveis com `SizeMode.Responsive` sem quebrar o layout.
- Tudo que o widget marca vai para o **dia lógico atual** e aparece no check-in.
- Contador: só categorias de tipo Número; botões = `quickSteps` da categoria (até 3; sem passos, mostra "+1").
- Sim ou não: categorias de tipo Sim ou não (não Sim + detalhe).
- Widget de categoria arquivada ou apagada: mostra "Categoria arquivada" e "Reconfigurar".
- Atualizar no máximo uma vez a cada 500 ms por rajada de mudanças (debounce).

## Review Focus

1. **Tocar "+250" várias vezes rápido**: cada toque soma (750 depois de 3), sem perder toques (Task 2).
2. **Virada das 4h com o celular parado**: o contador volta a 0 e o Check-in volta a "Pendente" sem abrir o app (Task 4).
3. **Categoria trocada de meta no app**: o widget mostra a meta nova na próxima atualização (Task 4).
4. **Sim ou não desmarcado depois de marcado**: grava `YesNo(false)` (aparece como "Não" no check-in) e o hábito deixa de contar como cumprido (Task 2).
5. **Widget colocado antes de terminar o onboarding**: mostra "Abra o app para começar" e tocar abre o app (Task 1).

---

### Task 1: Modelos dos widgets

**Files:**
- Create: `app/src/main/java/com/personalorganizer/widget/WidgetModels.kt`
- Test: `app/src/test/java/com/personalorganizer/widget/WidgetModelsTest.kt`

**Interfaces:**
- Consumes: `Category`, `Answer`, `Streak`, `formatNumber`.
- Produces:

```kotlin
sealed interface CheckInWidgetModel { data object NeedsOnboarding; data class Ready(val done: Boolean, val paused: Boolean, val answered: Int, val total: Int, val streak: Int) }
sealed interface CounterWidgetModel { data object NeedsOnboarding; data object Archived
  data class Ready(val categoryId: Long, val emoji: String, val name: String, val totalText: String /* "1.250" */, val unit: String, val goalText: String? /* "de 2.000 ml" ou "máx. 3 h" */, val progress: Float? /* 0..1, AT_MOST: total/goal */, val steps: List<Pair<String, Double>> /* "+250" to 250.0 */) }
sealed interface YesNoWidgetModel { data object NeedsOnboarding; data object Archived; data class Ready(val categoryId: Long, val emoji: String, val name: String, val checked: Boolean) }
object WidgetModels {
  fun checkIn(onboardingDone: Boolean, day: DayState, streak: Streak): CheckInWidgetModel
  fun counter(onboardingDone: Boolean, category: Category?, answer: Answer?): CounterWidgetModel
  fun yesNo(onboardingDone: Boolean, category: Category?, answer: Answer?): YesNoWidgetModel
}
fun formatThousands(value: Double): String   // 1250.0 -> "1.250"; 1.5 -> "1,5"
```

- [ ] **Step 1: Testes** — `counter_showsTotalGoalAndSteps` (água 1250: "1.250", "de 2.000 ml", 0.625, ["+250", "+500"]), `counter_noSteps_plusOne`, `counter_atMost_showsMax` ("máx. 3 h"), `counter_archived`, `counter_nullCategory_isArchived`, `yesNo_checkedFromAnswer`, `checkIn_pendingAndStreak`, `beforeOnboarding_allNeedOnboarding` (Review Focus 5), `formatThousands`.
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*WidgetModelsTest"` · FAIL
- [ ] **Step 3: Implementar**
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: widget models"`

---

### Task 2: Ações dos widgets

**Files:**
- Create: `app/src/main/java/com/personalorganizer/widget/WidgetActions.kt`
- Modify: `data/repo/CheckInRepository.kt` (operações atômicas)
- Test: `app/src/test/java/com/personalorganizer/widget/WidgetActionsTest.kt`

**Interfaces:**
- Produces:
  - `class AddToCounterAction : ActionCallback` (parâmetros `categoryId: Long`, `delta: Double`) → `checkIns.addToNumber`.
  - `class ToggleYesNoAction : ActionCallback` (parâmetro `categoryId`) → `checkIns.toggleYesNo(categoryId)`.
  - `CheckInRepository.addToNumber` e o novo `suspend fun toggleYesNo(categoryId: Long)` rodam dentro de `db.withTransaction` (ler + somar/alternar + gravar), para toques rápidos não se perderem. `toggleYesNo`: sem resposta ou `false` → `YesNo(true)`; `true` → `YesNo(false)`.
  - Ambas as ações terminam chamando `WidgetUpdater.updateAll(context)` (Task 4).

- [ ] **Step 1: Testes** — `rapidAdds_allCounted` (3 `addToNumber(+250)` concorrentes com `async` → 750; Review Focus 1), `toggle_noneToTrue`, `toggle_trueToFalse` (Review Focus 4: hábito deixa de estar cumprido), `actions_useLogicalToday` (relógio 2026-12-20T02:00 → dia 19).
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*WidgetActionsTest"` · FAIL
- [ ] **Step 3: Implementar**
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: widget actions"`

---

### Task 3: Widgets Glance e configuração

**Files:**
- Create em `app/src/main/java/com/personalorganizer/widget/`: `CheckInWidget.kt`, `CounterWidget.kt`, `YesNoWidget.kt`, `QuickCaptureWidget.kt`, `WidgetReceivers.kt`, `WidgetConfigActivity.kt`, `WidgetTheme.kt`
- Create: `app/src/main/res/xml/widget_checkin_info.xml`, `widget_counter_info.xml`, `widget_yesno_info.xml`, `widget_capture_info.xml` (com `previewLayout`/`previewImage` simples e `description`)
- Modify: `AndroidManifest.xml` (4 receivers + activity de configuração com `APPWIDGET_CONFIGURE`), `ui/nav/AppDeepLink.kt` (novos `NewNote`, `NewLink`, `Today`), `ui/nav/AppNav.kt`, `gradle/libs.versions.toml`, `app/build.gradle.kts`, `res/values/strings.xml`
- Test: `app/src/test/java/com/personalorganizer/widget/CounterWidgetTest.kt` (com `runGlanceAppWidgetUnitTest`), `WidgetConfigTest.kt`, `ui/nav/AppDeepLinkTest.kt` (acrescentar)

**Interfaces:**
- Consumes: `WidgetModels` (Task 1), ações (Task 2).
- Produces:
  - `object WidgetPrefs { val CATEGORY_ID = longPreferencesKey("category_id") }`.
  - `WidgetConfigActivity`: recebe `appWidgetId` e o tipo (pelo `AppWidgetProviderInfo`), lista as categorias compatíveis não arquivadas ("Escolha a categoria"), grava `CATEGORY_ID` no estado Glance, atualiza e devolve `RESULT_OK`; sem categorias compatíveis: "Nenhuma categoria de número ativa" + "Abrir o app".
  - Deep links: `AppDeepLink.NewNote` → `NoteEditorRoute()`, `NewLink` → `LinkEditorRoute()`, `Today` → Hoje.

Visual conforme `mockups/widgets-v1.html` (fundo `Palette.paper`, cantos arredondados do sistema, fontes do sistema — Glance não usa fontes customizadas):
- Check-in: "Check-in de hoje", "Pendente"/"Feito ✓"/"Pausa", "🔥 N dias", botão "Preencher" → `AppDeepLink.CheckIn(hoje)`.
- Contador: "💧 Água hoje", tubo de progresso, total grande, "de 2.000 ml", botões de passo; tocar no total abre o check-in do dia.
- Sim ou não: emoji + nome, interruptor (`Switch` do Glance) que dispara `ToggleYesNoAction`.
- Captura rápida: "Salvar no cérebro", botões "Nota" e "Link".

- [ ] **Step 1: Testes** — `counterWidget_rendersTotalAndButtons` (Glance unit test: textos "1.250" e "+250" presentes), `counterWidget_archived_showsReconfigure`, `config_listsOnlyNumberCategories`, `config_savesCategoryAndReturnsOk`, `roundTrip_newNoteAndNewLink`.
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*CounterWidgetTest" --tests "*WidgetConfigTest" --tests "*AppDeepLinkTest"` · FAIL
- [ ] **Step 3: Implementar**
- [ ] **Step 4: Rodar e ver passar** · PASS; `./gradlew assembleDebug` · BUILD SUCCESSFUL
- [ ] **Step 5: Commit** — `git commit -m "feat: home screen widgets"`

---

### Task 4: Atualização dos widgets

**Files:**
- Create: `app/src/main/java/com/personalorganizer/widget/WidgetUpdater.kt`, `app/src/main/java/com/personalorganizer/widget/RolloverReceiver.kt`
- Modify: `App.kt`, `AndroidManifest.xml`, `core/reminders/ReminderScheduler.kt` (agenda a virada com `REQ_ROLLOVER`)
- Test: `app/src/test/java/com/personalorganizer/widget/WidgetUpdaterTest.kt`

**Interfaces:**
- Consumes: `LogicalDay.nextRollover()` (plano 1), `EntryDao.observeAll()`, `DayDao.observeAll()`, `CategoryDao.observeAll()`.
- Produces:
  - `object WidgetUpdater { suspend fun updateAll(context: Context) }` — chama `updateAll` dos quatro widgets.
  - `fun widgetRefreshTriggers(container: AppContainer): Flow<Unit>` — `merge` das três fontes do banco, `debounce(500)`, `drop(1)` da emissão inicial; o `App` coleta num escopo de aplicação e chama `updateAll`.
  - `RolloverReceiver`: no alarme da virada (inexato serve; tolerância de alguns minutos), chama `updateAll` e reagenda para a próxima virada; o agendamento é feito dentro de `ReminderScheduler.rescheduleAll()`.

- [ ] **Step 1: Testes** — `triggers_debounceBursts` (5 mudanças em 100 ms → 1 emissão; `runTest` com tempo virtual), `triggers_ignoreInitial`, `rollover_scheduledAtNextFourAm` (`ShadowAlarmManager`), `rollover_reschedulesItself`, `goalChange_triggersUpdate` (Review Focus 3).
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*WidgetUpdaterTest"` · FAIL
- [ ] **Step 3: Implementar**
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: keep widgets up to date"`

---

### Task 5: Verificação

- [ ] **Step 1:** `./gradlew clean assembleDebug testDebugUnitTest lintDebug` · BUILD SUCCESSFUL, nenhum teste falhando.
- [ ] **Step 2:** `git status` limpo.
- [ ] **Step 3:** Anotar para o teste no celular (plano 7): colocar os 4 widgets, somar água pelo widget, conferir o total no check-in, esperar a virada (ou mudar a hora do aparelho) e ver o reset.

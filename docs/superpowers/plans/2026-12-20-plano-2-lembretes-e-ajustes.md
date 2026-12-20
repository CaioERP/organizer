# Plano 2 — Lembretes e Ajustes — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Lembrete diário e lembrete de resgate funcionando de verdade (agendados, sobrevivendo a reinício e mudança de hora), tocar na notificação abre o check-in, e a tela de Ajustes completa.

**Architecture:** Aproveita o rascunho já presente na árvore de trabalho (`core/reminders/*`, `feature/settings/*`, `ui/nav/AppDeepLink.kt`, mudanças em `App.kt`, `MainActivity.kt`, `AppContainer.kt`, `AndroidManifest.xml`), que hoje **não compila**. A lógica de "quando tocar" fica em `ReminderPlanner` (Kotlin puro, testado na JVM); `ReminderScheduler` só fala com o `AlarmManager`; os receivers leem o estado do dia pelo `AppContainer`. Alarme exato quando o usuário permitir, alarme inexato como alternativa.

**Tech Stack:** o mesmo do plano 1 (ver `gradle/libs.versions.toml`). Testes de alarme e notificação com Robolectric (`ShadowAlarmManager`, `ShadowNotificationManager`).

**Spec:** `docs/superpowers/specs/2026-12-19-habit-tracker-design.md` (seções 5.7, 5.15, 5.16)

### Sequência de planos (revisada em 2026-12-20)
1. Fundação e check-in — **feito** (`525e4cb`)
2. **Lembretes e Ajustes** (este)
3. Dias, página do dia, Progresso, "Neste dia"
4. Cérebro A: notas com foto, links, tarefas, tags, busca
5. Cérebro B: lembretes recorrentes, datas, listas, ver e ler, acertos, "Para hoje"
6. Widgets
7. Atualizador, release, backup, modo escuro final, checklist da v1.0.0

## Global Constraints

- Tudo do plano 1 continua valendo (pacote `com.personalorganizer`, pt-BR em `strings.xml`, dia lógico às 4h, semana começa no domingo, sem `INTERNET`).
- Máximo de **duas** notificações de lembrete de check-in por dia (spec 2, 5.7).
- Lembrete diário padrão **21:30**; resgate padrão **22:30**, ligado (spec 5.7).
- O resgate não toca se o diário estiver marcado para o mesmo horário ou depois dele **no mesmo dia lógico** (spec 5.7).
- Não tocar se o check-in do dia já foi concluído, se o dia está pausado ou se não há categorias para o dia.
- Os lembretes são reagendados depois de: tocarem, abrir o app, terminar o onboarding, mudar ajustes, reiniciar o celular, mudar hora/fuso, atualizar o app e mudar a permissão de alarme exato.
- Nenhuma entidade nova no banco neste plano.

## Review Focus

1. **Horário do lembrete depois da meia-noite** (ex.: 01:00): conta para o dia lógico anterior; os dias da semana escolhidos se referem ao dia lógico (Task 1).
2. **Nenhum dia da semana marcado** no lembrete diário: o diário não é agendado, e o resgate continua funcionando todos os dias (Task 1).
3. **Permissão de alarme exato negada** (padrão no Android 14+): o agendamento cai para alarme inexato sem quebrar, e os Ajustes mostram o aviso com o botão para permitir (Tasks 2 e 4).
4. **Notificação negada** (Android 13+): nada quebra; os Ajustes mostram que as notificações estão desligadas e um botão para abrir as configurações do sistema (Task 4).
5. **Tocar numa notificação antiga** depois da virada do dia: abre o check-in do dia da notificação, se ainda estiver na janela de 3 dias; senão abre Hoje (Task 3).

---

### Task 1: Testar e corrigir o `ReminderPlanner`

**Files:**
- Modify: `app/src/main/java/com/personalorganizer/core/reminders/ReminderPlanner.kt` (já existe no rascunho)
- Test: `app/src/test/java/com/personalorganizer/core/reminders/ReminderPlannerTest.kt`

**Interfaces:**
- Produces (manter as assinaturas do rascunho):
  - `ReminderPlanner.logicalMinutes(time: LocalTime): Int`
  - `ReminderPlanner.isRescueSuppressed(dailyTime: LocalTime, rescueTime: LocalTime): Boolean`
  - `ReminderPlanner.logicalDayForWallClock(civilDate: LocalDate, time: LocalTime): LocalDate`
  - `ReminderPlanner.nextDailyTrigger(now: Instant, zone: ZoneId, time: LocalTime, days: Set<DayOfWeek>): Instant?`
  - `ReminderPlanner.nextRescueTrigger(now: Instant, zone: ZoneId, settings: Settings): Instant?`
  - `ReminderPlanner.shouldNotifyDaily(dayCompleted: Boolean, dayPaused: Boolean, hasActiveCategories: Boolean): Boolean`
  - `ReminderPlanner.shouldNotifyRescue(dayCompleted, dayPaused, hasActiveCategories, checkInStreak: Int, dailyTime, rescueTime, dailyDaysNotEmpty: Boolean): Boolean`

- [ ] **Step 1: Deixar o projeto compilando sem o resto do rascunho**

Para isolar esta task: mover temporariamente `app/src/main/java/com/personalorganizer/feature/settings/` para `wip/settings/` (fora de `src/`), e em `MainActivity.kt` voltar a chamada para `AppNav(container = container)`. Os dois voltam nas Tasks 3 e 4. Run: `./gradlew compileDebugKotlin` · Expected: BUILD SUCCESSFUL (se outro arquivo do rascunho ainda quebrar, corrigir o mínimo e anotar).

- [ ] **Step 2: Testes** (zona `America/Sao_Paulo`)

```kotlin
@Test fun logicalMinutes_countsFromFourAm() // 04:00 -> 0; 21:30 -> 1050; 01:00 -> 1260
@Test fun rescueNotSuppressed_whenDailyBefore() = assertFalse(isRescueSuppressed(LocalTime.of(21,30), LocalTime.of(22,30)))
@Test fun rescueSuppressed_whenDailyAfter() = assertTrue(isRescueSuppressed(LocalTime.of(23,0), LocalTime.of(22,30)))
@Test fun rescueSuppressed_whenDailyAfterMidnight() = assertTrue(isRescueSuppressed(LocalTime.of(1,0), LocalTime.of(22,30)))
@Test fun rescueSuppressed_whenSameTime()
@Test fun nextDaily_laterToday()            // agora 2026-12-19T20:00, 21:30, todos os dias -> 2026-12-19T21:30
@Test fun nextDaily_tomorrowWhenPassed()    // agora 21:31 -> 2026-12-20T21:30
@Test fun nextDaily_skipsUnselectedDays()   // agora sáb 2026-12-19T22:00, dias {MONDAY} -> 2026-12-21T21:30
@Test fun nextDaily_afterMidnightUsesLogicalDay() // 01:00 com dias {SATURDAY}: dispara em 2026-12-20T01:00 (dia lógico sábado 19)
@Test fun nextDaily_noDays_isNull()
@Test fun nextRescue_disabled_isNull()
@Test fun nextRescue_suppressed_isNull()    // diário 23:00, resgate 22:30
@Test fun nextRescue_noDailyDays_firesEveryDay() // Review Focus 2
@Test fun shouldNotifyDaily_falseWhenCompletedPausedOrNoCategories()
@Test fun shouldNotifyRescue_falseWhenStreakZero()
@Test fun shouldNotifyRescue_trueWhenPendingAndStreakPositive()
```

- [ ] **Step 3: Rodar** — `./gradlew testDebugUnitTest --tests "*ReminderPlannerTest"` · os que falharem apontam bugs reais do rascunho
- [ ] **Step 4: Corrigir o `ReminderPlanner` até todos passarem** · PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: reminder planning rules"` (só `ReminderPlanner.kt` e o teste)

---

### Task 2: Agendamento, receivers e notificações

**Files:**
- Modify: `core/reminders/ReminderScheduler.kt`, `ReminderReceiver.kt`, `RescheduleReceiver.kt`, `NotificationHelper.kt`, `res/drawable/ic_notification.xml` (rascunho), `AppContainer.kt`, `App.kt`, `AndroidManifest.xml`, `res/values/strings.xml`
- Test: `app/src/test/java/com/personalorganizer/core/reminders/ReminderSchedulerTest.kt`, `ReminderReceiverTest.kt`

**Interfaces:**
- Consumes: `ReminderPlanner` (Task 1), `CheckInRepository.observeDay`, `StreakRepository.summary()`, `SettingsRepository.settings`, `LogicalDay.today()`.
- Produces:
  - `interface ReminderScheduling { suspend fun rescheduleAll(); fun canScheduleExact(): Boolean; fun registerExtraScheduler(block: suspend () -> Unit) }`; `class ReminderScheduler(...) : ReminderScheduling`. `registerExtraScheduler` é onde o plano 5 pendura os lembretes do Cérebro.
  - `AppContainer.reminders: ReminderScheduling`. **Remover** do `AppContainer` as variáveis `onDailyReminderTick` e `onBrainReminderFire` do rascunho; o plano 5 trata os lembretes do Cérebro com agendador próprio. Remover também `showBrainReminder` e `ACTION_BRAIN_REMINDER` se não forem usados.
  - `NotificationHelper.showDailyCheckIn(context, epochDay: Long, currentStreak: Int)` e `showRescue(context, epochDay, currentStreak)`; os dois abrem a `MainActivity` com `AppDeepLink.CheckIn(epochDay)` (Task 3).

Textos (`strings.xml`):
- Canal: id `checkin_reminders`, nome "Lembretes do check-in", importância padrão.
- Diário: título "Hora do check-in"; texto "Leva 1 minuto. Sua sequência está em %d dias." quando a sequência > 0, senão "Leva 1 minuto.".
- Resgate: título "Sua sequência de %d dias está em risco"; texto "Ainda dá tempo de preencher o dia.".

Comportamento:
- `ReminderReceiver` (`ACTION_DAILY_REMINDER` / `ACTION_RESCUE_REMINDER`): usa `goAsync()`, calcula o dia lógico de agora, lê `DayState` e a sequência de check-in, decide com `shouldNotifyDaily`/`shouldNotifyRescue`, mostra a notificação (se houver permissão) e **sempre** chama `rescheduleAll()` no fim.
- `RescheduleReceiver`: `BOOT_COMPLETED`, `TIME_SET`, `TIMEZONE_CHANGED`, `MY_PACKAGE_REPLACED`, `SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED` → `rescheduleAll()`.
- `App.onCreate`: cria o canal e chama `rescheduleAll()`.
- Alarme exato com `setExactAndAllowWhileIdle` quando `canScheduleExactAlarms()`; senão `setAndAllowWhileIdle`. Manifest com `SCHEDULE_EXACT_ALARM` (não `USE_EXACT_ALARM`, reservado a despertadores e calendários) e `RECEIVE_BOOT_COMPLETED`.

- [ ] **Step 1: Testes** (Robolectric, clock fixo, `ShadowAlarmManager`, `ShadowNotificationManager`)
  - `rescheduleAll_beforeOnboarding_schedulesNothing`
  - `rescheduleAll_schedulesDailyAndRescue` (dois alarmes nos instantes calculados pelo `ReminderPlanner`)
  - `rescheduleAll_inexactWhenExactNotAllowed` (Review Focus 3: `ShadowAlarmManager.setCanScheduleExactAlarms(false)` → alarme agendado mesmo assim)
  - `dailyReceiver_notifiesWhenPending` (1 notificação, título "Hora do check-in")
  - `dailyReceiver_silentWhenCompleted`
  - `dailyReceiver_silentWhenNoCategories`
  - `rescueReceiver_silentWhenStreakZero`
  - `receiver_alwaysReschedulesNext`
  - `dailyText_withoutStreak_isShort` ("Leva 1 minuto.")
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*ReminderSchedulerTest" --tests "*ReminderReceiverTest"` · FAIL
- [ ] **Step 3: Implementar/corrigir o rascunho**
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: schedule daily and rescue reminders"`

---

### Task 3: Deep link para o check-in

**Files:**
- Modify: `ui/nav/AppDeepLink.kt` (rascunho), `ui/nav/AppNav.kt`, `MainActivity.kt` (restaurar a chamada com `pendingDeepLink`)
- Test: `app/src/test/java/com/personalorganizer/ui/nav/AppDeepLinkTest.kt`, `AppNavTest.kt` (acrescentar)

**Interfaces:**
- Produces:
  - `sealed interface AppDeepLink { data class CheckIn(val epochDay: Long) : AppDeepLink; companion object { fun fromIntent(intent: Intent?): AppDeepLink?; fun toIntent(context: Context, link: AppDeepLink): Intent } }` — extras `deeplink_type = "checkin"` e `deeplink_epoch_day`. Os planos 4–6 acrescentam tipos.
  - `@Composable fun AppNav(container: AppContainer, pendingDeepLink: AppDeepLink? = null, onConsumeDeepLink: () -> Unit = {})` — com onboarding concluído, `CheckIn(epochDay)` navega para `CheckInRoute(epochDay)` por cima de Hoje e consome o link; se o dia estiver fora da janela e nunca concluído, só abre Hoje. Antes do onboarding, ignora e consome.

- [ ] **Step 1: Testes** — `roundTrip_checkIn` (`fromIntent(toIntent(ctx, CheckIn(20441)))` == `CheckIn(20441)`), `fromIntent_withoutExtras_isNull`, `appNav_checkInLink_opensCheckIn`, `appNav_linkBeforeOnboarding_isIgnored`, `appNav_linkOutsideWindow_opensToday`.
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*AppDeepLinkTest" --tests "*AppNavTest"` · FAIL
- [ ] **Step 3: Implementar**
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: open check-in from notification"`

---

### Task 4: Tela de Ajustes

**Files:**
- Restore/Modify: `feature/settings/SettingsScreen.kt`, `SettingsViewModel.kt` (de volta de `wip/settings/`), `ui/nav/AppNav.kt`, `feature/today/TodayScreen.kt` (engrenagem), `MainActivity.kt` (tema), `res/values/strings.xml`, `app/build.gradle.kts` (`buildFeatures.buildConfig = true`)
- Test: `app/src/test/java/com/personalorganizer/feature/settings/SettingsViewModelTest.kt`, `SettingsScreenTest.kt`

**Interfaces:**
- Consumes: `SettingsRepository`, `ReminderScheduling`, `CategoryRepository.observeAll()`.
- Produces:
  - `@Serializable object SettingsRoute`; a engrenagem da tela Hoje passa a abrir `SettingsRoute`.
  - `SettingsViewModel(settingsRepo, categories, scheduler: ReminderScheduling, notificationsAllowed: () -> Boolean)` com `state: StateFlow<SettingsUiState>` (`settings`, `activeCategoryCount`, `rescueSuppressed`, `exactAlarmAllowed`, `notificationsAllowed`); `setReminder`, `setRescue` e `setTheme` gravam **e** chamam `scheduler.rescheduleAll()`; `refreshPermissions()` chamado no `ON_RESUME`.
  - `MainActivity` aplica `OrganizerTheme(mode = settings.theme)`.

Seções (spec 5.15) e textos:
- "Lembrete diário": horário (seletor 24h) e dias (D S T Q Q S S); sem nenhum dia: "Lembrete diário desligado".
- "Lembrete de resgate": interruptor + horário; "Uma segunda notificação se o dia não tiver sido preenchido e sua sequência estiver em risco."; com `rescueSuppressed`: "O lembrete diário está marcado para depois deste horário, então o resgate não vai tocar."
- Alarme exato (só quando não permitido): "Para o lembrete tocar no minuto certo, permita alarmes exatos." + "Permitir" (`Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM`).
- Notificações (só quando negadas): "As notificações estão desligadas para este app." + "Abrir configurações" (`Settings.ACTION_APP_NOTIFICATION_SETTINGS`).
- "Categorias": "Gerenciar categorias" + "%d ativas" → `CategoriesRoute`.
- "Aparência": "Seguir o sistema" / "Claro" / "Escuro".
- "Atualizações": item desabilitado "Disponível em breve" (o plano 7 preenche).
- "Sobre": "Versão %s" (`BuildConfig.VERSION_NAME`) e "Seus dados ficam só neste aparelho."

- [ ] **Step 1: Testes** — VM: `setReminder_savesAndReschedules` (scheduler falso conta chamadas), `setRescue_savesAndReschedules`, `rescueSuppressed_whenDailyAfterRescue`, `activeCategoryCount_ignoresArchived`. Tela: `showsExactAlarmWarning_whenNotAllowed`, `hidesExactAlarmWarning_whenAllowed`, `showsNotificationsWarning_whenDenied`, `noDaysSelected_showsDailyOff`. `AppNavTest`: `todayGear_opensSettings`.
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*Settings*" --tests "*AppNavTest"` · FAIL
- [ ] **Step 3: Implementar** (apagar a pasta `wip/` ao final)
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: settings screen"`

---

### Task 5: Onboarding agenda os lembretes

**Files:**
- Modify: `feature/onboarding/OnboardingViewModel.kt`, `OnboardingScreen.kt`, `ui/nav/AppNav.kt` (passar o scheduler)
- Test: `app/src/test/java/com/personalorganizer/feature/onboarding/OnboardingViewModelTest.kt` (acrescentar)

**Interfaces:**
- Produces: `OnboardingViewModel(..., scheduler: ReminderScheduling)`; `finish()` chama `rescheduleAll()` depois de `completeOnboarding`.

- [ ] **Step 1: Teste** — `finish_schedulesReminders` (scheduler falso recebe 1 chamada, com `onboardingDone == true` no momento da chamada).
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*OnboardingViewModelTest"` · FAIL
- [ ] **Step 3: Implementar**
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: schedule reminders after onboarding"`

---

### Task 6: Verificação

- [ ] **Step 1:** `./gradlew clean assembleDebug testDebugUnitTest lintDebug` · Expected: BUILD SUCCESSFUL, nenhum teste falhando, lint sem erros.
- [ ] **Step 2:** `git status` limpo; a pasta `wip/` não existe mais.
- [ ] **Step 3:** Registrar na spec (5.7, item "Precisão") a decisão: alarme exato com `SCHEDULE_EXACT_ALARM` quando permitido; senão alarme inexato, que o Android pode atrasar alguns minutos; aviso nos Ajustes. Commit — `git commit -m "docs: record reminder precision decision"`

# Plano 8: ajustes do celular (v0.9.1) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Corrigir o que incomodou no primeiro uso no celular: tema sem ActionBar, insets e teclado, nota opcional em 3 perguntas, Resumo do dia por último, Ajustes como aba com nome do usuário, e ícone do app.

**Architecture:** Mudanças de UI em Compose e recursos Android. A nota vai no JSON da resposta (`AnswerValue.YesNo.note`), sem migração do Room. O nome vai no DataStore (`Settings.userName`).

**Tech Stack:** Kotlin, Compose M3, Navigation Compose, Room, DataStore, kotlinx.serialization, JUnit4 + Robolectric + Roborazzi.

**Spec:** `docs/superpowers/specs/2026-12-22-ajustes-do-celular-design.md`

## Global Constraints
- Leia `AGENTS.md`. Room continua na versão 1: nenhuma mudança em `Entities.kt`/`AppDatabase.kt`.
- Textos de UI em pt-BR, em `res/values/strings.xml`, sentence case.
- Cores só via `MaterialTheme`/`organizerColors` (o `ThemeTest` proíbe `Palette.` fora de `ui/theme`).
- Antes de cada commit: `./gradlew assembleDebug testDebugUnitTest` verde. No Windows/Git Bash: `export JAVA_HOME="/c/Program Files/Microsoft/jdk-21.0.12.101-hotspot"`; em worktree sem `local.properties`, `export ANDROID_HOME="C:/Android/Sdk"`.
- Commits Conventional Commits em inglês, terminando com `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.

## Review Focus
- JSON antigo `{"t":"yes_no","yes":true}` (sem `note`) precisa continuar decodificando, e `YesNo(true, null)` deve serializar sem a chave `note` (compatível com backups antigos). Teste na Task 2.
- Tocar sim/não pelo widget (`CheckInRepository.toggleYesNo`) não pode apagar a nota. Teste na Task 2.
- Trocar de "Sim" para "Não" no check-in mantém a nota digitada. Teste na Task 2.
- Nome só com espaços conta como sem nome (volta a mostrar "Hoje"); nome com mais de 40 caracteres é cortado. Teste na Task 4.
- Abrir o teclado numa aba (ex.: busca do Cérebro) esconde a barra de baixo, e o conteúdo não fica com padding duplo. Coberto pelo `consumeWindowInsets` na Task 1; verificação final no celular.

---

### Task 1: Tema sem ActionBar e insets

**Files:**
- Create: `app/src/main/res/values/themes.xml`, `app/src/main/res/values-night/themes.xml`
- Modify: `app/src/main/AndroidManifest.xml` (atributo `android:theme` em `<application>`)
- Modify: `app/src/main/java/com/personalorganizer/ui/nav/AppNav.kt` (Scaffold raiz, NavHost, barra de baixo)
- Modify: telas com campo de texto, só onde o inset estiver errado (lista abaixo)
- Test: `app/src/test/java/com/personalorganizer/ui/theme/AppThemeManifestTest.kt`

**Interfaces:**
- Produces: estilo `@style/Theme.Organizer`, usado pelo `<application>`.

- [ ] **Step 1: Teste que falha.** `AppThemeManifestTest` (Robolectric): `Robolectric.buildActivity(MainActivity::class.java).setup().get().actionBar` é `null`. Também verifica que `window.decorView` existe.
- [ ] **Step 2: Rodar** `./gradlew testDebugUnitTest --tests "com.personalorganizer.ui.theme.AppThemeManifestTest"`. Esperado: FAIL (ActionBar presente).
- [ ] **Step 3: Tema.** `values/themes.xml`: `<style name="Theme.Organizer" parent="android:Theme.Material.Light.NoActionBar">` com `android:windowBackground` = `#FBFAFE` e `android:statusBarColor`/`android:navigationBarColor` transparentes. `values-night/themes.xml`: mesmo nome, parent `android:Theme.Material.NoActionBar`, `windowBackground` igual ao `background` do `DarkOrganizerColors` (ler `Color.kt`). Use `<color>` em `values/colors.xml` e `values-night/colors.xml` (`organizer_window_background`) em vez de hex direto no estilo. Aplicar `android:theme="@style/Theme.Organizer"` no `<application>` (o `WidgetConfigActivity` herda).
- [ ] **Step 4: Insets em `AppNav.kt`.**
  - `Scaffold(contentWindowInsets = WindowInsets(0, 0, 0, 0), ...)`: as telas já aplicam `statusBarsPadding`/`navigationBarsPadding` sozinhas; hoje o padding de sistema entra duplicado.
  - `NavHost(modifier = Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding))`, para que `imePadding()` dentro das abas desconte a barra de baixo.
  - Barra de baixo só aparece se a rota for aba **e** `!WindowInsets.isImeVisible` (`@OptIn(ExperimentalLayoutApi::class)`).
- [ ] **Step 5: Auditoria de telas com texto.** Para cada uma, garantir exatamente um `imePadding()` no container que rola (ou no `Scaffold` interno via `contentWindowInsets`/`Modifier.imePadding()`), mais `navigationBarsPadding()` em telas fora das abas, e o botão de salvar visível com o teclado aberto: `CheckInScreen`, `NoteEditorScreen`, `LinkEditorScreen`, `TaskEditorSheet`, `CategoryEditorScreen`, `ReminderEditorScreen`, `ImportantDateEditorScreen`, `ListDetailScreen`, `DebtEditorSheet`, `QuickCaptureSheet`, busca do `BrainScreen`. Telas de aba com `statusBarsPadding()` continuam com ele (o Scaffold não aplica mais o topo).
- [ ] **Step 6: Rodar** `./gradlew assembleDebug testDebugUnitTest`. Esperado: tudo verde, incluindo o novo teste.
- [ ] **Step 7: Commit** `fix: no action bar theme and edge-to-edge insets`.

### Task 2: Nota opcional em Alimentação, Social e Gastos

**Files:**
- Modify: `app/src/main/java/com/personalorganizer/domain/model/Models.kt` (`AnswerValue.YesNo`)
- Modify: `app/src/main/java/com/personalorganizer/data/catalog/Catalog.kt` (`CategoryTemplate.noteLabel`, `Catalog.noteLabelFor`)
- Modify: `app/src/main/java/com/personalorganizer/data/repo/CheckInRepository.kt:111-121` (`toggleYesNo`)
- Modify: `app/src/main/java/com/personalorganizer/feature/checkin/questions/YesNoQuestion.kt`, `feature/checkin/CheckInScreen.kt:171-176`
- Modify: `app/src/main/java/com/personalorganizer/feature/days/AnswerFormat.kt`, `feature/days/DayPageScreen.kt:~287`
- Test: `CatalogTest`, `CheckInRepositoryTest`, `AnswerFormatTest`, `CheckInScreenTest`, plus a serialization test in a new `app/src/test/java/com/personalorganizer/domain/model/AnswerValueSerializationTest.kt`

**Interfaces:**
- Produces: `AnswerValue.YesNo(val yes: Boolean, val note: String? = null)`; `Catalog.noteLabelFor(catalogKey: String?): String?`; `const val YES_NO_NOTE_MAX_CHARS = 280` em `Catalog.kt`; `fun formatAnswerNote(answer: Answer?): String?` em `AnswerFormat.kt`.

- [ ] **Step 1: Testes que falham.**
  - `AnswerValueSerializationTest`: `appJson.decodeFromString<AnswerValue>("""{"t":"yes_no","yes":true}""") == AnswerValue.YesNo(true, null)`; `appJson.encodeToString<AnswerValue>(AnswerValue.YesNo(true))` não contém `"note"`; ida e volta de `YesNo(false, "arroz e feijão")` preserva a nota.
  - `CatalogTest`: `noteLabelFor("alimentacao") == "Cardápio do dia"`, `noteLabelFor("social") == "Com quem?"`, `noteLabelFor("gastos") == "Com o quê?"`, `noteLabelFor("agua") == null`, `noteLabelFor(null) == null`.
  - `CheckInRepositoryTest`: responder `YesNo(true, "salada")`, chamar `toggleYesNo` → valor salvo é `YesNo(false, "salada")`.
  - `AnswerFormatTest`: `formatAnswerNote(Answer(YesNo(true, "  salada  "), false)) == "salada"`; nota em branco → `null`; resposta pulada → `null`; `formatAnswer` continua `"Sim"`/`"Não"`.
  - `CheckInScreenTest`: categoria com `catalogKey = "alimentacao"` e resposta `YesNo(true, "salada")` mostra o campo com o rótulo "Cardápio do dia" e o texto "salada"; sem resposta, o campo não aparece; categoria `catalogKey = "sem_alcool"` respondida não mostra campo; tocar "Não" com nota "salada" chama `onAnswer(YesNo(false, "salada"))`.
- [ ] **Step 2: Rodar** os testes acima. Esperado: FAIL de compilação/asserção.
- [ ] **Step 3: Implementar.**
  - `Models.kt`: adicionar `val note: String? = null` em `YesNo` (o `appJson` já não codifica defaults).
  - `Catalog.kt`: `noteLabel: String? = null` em `CategoryTemplate`, preenchido nas 3 categorias com os rótulos acima; `noteLabelFor` busca em `all` por `key`.
  - `toggleYesNo`: decodificar o `YesNo` existente e salvar `existing.copy(yes = !existing.yes)` (ou `YesNo(true)` se não existir).
  - `YesNoQuestion`: novos parâmetros `categoryId: Long`, `noteLabel: String?`. Os cards de sim/não chamam `onAnswer(YesNo(escolha, note = estadoLocalDaNota.ifBlank { null }))`. Se `noteLabel != null && currentValue != null`, mostrar abaixo um `OutlinedTextField` (rótulo = `noteLabel`, até `YES_NO_NOTE_MAX_CHARS`, `minLines = 2`) com o mesmo padrão de estado do `TextQuestion` (estado local `remember(categoryId)` + `LaunchedEffect` sincronizando com o valor salvo); cada mudança chama `onAnswer(YesNo(currentValue.yes, texto.ifBlank { null }))`. Mesmas cores do `TextQuestion`.
  - `CheckInScreen`: passar `categoryId = category.id` e `noteLabel = Catalog.noteLabelFor(category.catalogKey)`.
  - `DayPageScreen`: abaixo do valor formatado, se `formatAnswerNote(answer)` não for nulo, uma linha `bodySmall` em `onSurfaceVariant`, até 3 linhas com ellipsis.
- [ ] **Step 4: Rodar** `./gradlew assembleDebug testDebugUnitTest`. Esperado: verde.
- [ ] **Step 5: Commit** `feat: optional note on food, social and spending answers`.

### Task 3: Resumo do dia por último

**Files:**
- Modify: `app/src/main/java/com/personalorganizer/data/catalog/Catalog.kt` (mover o template `resumo` para o fim de `all`; `const val DAY_SUMMARY_KEY = "resumo"`)
- Modify: `app/src/main/java/com/personalorganizer/data/repo/CheckInRepository.kt` (`observeDay`, ~linha 45-55)
- Test: `CheckInRepositoryTest`, `CatalogTest`

**Interfaces:**
- Produces: `fun List<Category>.withDaySummaryLast(): List<Category>` (top-level em `CheckInRepository.kt`), ordenação estável que move `catalogKey == DAY_SUMMARY_KEY` para o fim.

- [ ] **Step 1: Testes que falham.** `CheckInRepositoryTest`: categorias criadas na ordem `resumo, agua, humor` → `observeDay(...).first().categories.map { it.catalogKey } == listOf("agua", "humor", "resumo")`. `CatalogTest`: `Catalog.all.last().key == "resumo"`.
- [ ] **Step 2: Rodar** e ver FAIL.
- [ ] **Step 3: Implementar** `withDaySummaryLast()` e aplicar na lista de categorias do `DayState` em `observeDay`. O check-in, a página do dia e a tela Hoje leem daí.
- [ ] **Step 4: Rodar** `./gradlew assembleDebug testDebugUnitTest`. Esperado: verde.
- [ ] **Step 5: Commit** `feat: day summary is always the last check-in question`.

### Task 4: Ajustes como aba e nome do usuário

**Files:**
- Modify: `app/src/main/java/com/personalorganizer/data/settings/SettingsRepository.kt` (`Settings.userName`, chave `user_name`, `setUserName`)
- Modify: `app/src/main/java/com/personalorganizer/feature/settings/SettingsScreen.kt` e `SettingsViewModel` (campo "Seu nome"; `onBack` opcional)
- Modify: `app/src/main/java/com/personalorganizer/feature/today/TodayScreen.kt` (remover ⚙ e `onOpenSettings`; saudação)
- Modify: `app/src/main/java/com/personalorganizer/ui/nav/AppNav.kt` (`BottomTab.SETTINGS`, ícone, `showBottomBar`)
- Modify: `app/src/main/res/values/strings.xml`
- Test: `SettingsRepositoryTest`, `SettingsScreenTest`, `SettingsViewModelTest`, `AppNavTest`, teste da TodayContent (o arquivo de teste existente da tela Hoje)

**Interfaces:**
- Produces: `Settings.userName: String? = null`; `suspend fun SettingsRepository.setUserName(name: String)`; `const val USER_NAME_MAX_CHARS = 40`; `TodayUiState.userName: String?` (ou parâmetro equivalente em `TodayContent`); strings `tab_settings` = "Ajustes", `today_greeting` = "Olá, %1$s", `settings_name_label` = "Seu nome", `settings_name_hint` = "Aparece na tela Hoje".

- [ ] **Step 1: Testes que falham.**
  - `SettingsRepositoryTest`: `setUserName("  Ana  ")` → `userName == "Ana"`; `setUserName("   ")` → `userName == null`; nome de 50 caracteres → 40.
  - Tela Hoje: com `userName = "Ana"` mostra "Olá, Ana" e não mostra "Hoje"; com `null` mostra "Hoje"; não existe mais o nó com content description `today_settings_cd`.
  - `SettingsScreenTest`: com `onBack = null` não há "←"; o campo "Seu nome" existe e digitar chama o callback de nome.
  - `AppNavTest`: a barra de baixo tem 5 itens, o último com o texto "Ajustes", e tocar nele mostra o título das Configurações.
- [ ] **Step 2: Rodar** e ver FAIL.
- [ ] **Step 3: Implementar.**
  - Repositório: trim, vazio remove a chave, `take(USER_NAME_MAX_CHARS)`.
  - `SettingsContent`: `onBack: (() -> Unit)?`; primeira seção "Seu nome" com `OutlinedTextField` de linha única, estado local + salvamento a cada mudança (padrão do `TextQuestion`), `supportingText` = `settings_name_hint`.
  - `TodayContent`: título = `stringResource(R.string.today_greeting, nome)` se houver nome, senão `today_title`; remover a engrenagem e a string `today_settings_cd` se ficar sem uso.
  - `AppNav`: `BottomTab.SETTINGS(SettingsRoute, R.string.tab_settings)`; `SettingsRoute` entra em `showBottomBar` e no `selectedTab`; `composable<SettingsRoute>` passa `onBack = null`. Com 5 abas, reduzir o padding horizontal dos itens para caber em 360dp. Ícone no `TabIcon`: três linhas horizontais com um círculo cheio em posições diferentes (sliders), mesmo traço de 1.8dp.
- [ ] **Step 4: Rodar** `./gradlew assembleDebug testDebugUnitTest`. Esperado: verde.
- [ ] **Step 5: Commit** `feat: settings as a bottom tab with user name greeting`.

### Task 5: Ícone do app e screenshots

**Files:**
- Create: `app/src/main/res/drawable/ic_launcher_foreground.xml`, `app/src/main/res/drawable/ic_launcher_monochrome.xml`, `app/src/main/res/values/ic_launcher_colors.xml`, `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml`, `app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml`
- Modify: `app/src/main/AndroidManifest.xml` (`android:icon="@mipmap/ic_launcher"`, `android:roundIcon="@mipmap/ic_launcher_round"`)
- Modify: `docs/screenshots/*.png` (regenerados), `app/src/test/java/com/personalorganizer/screenshots/ReadmeScreenshots.kt` se precisar de `userName` ou da nova aba

- [ ] **Step 1: Ícone adaptativo** (minSdk 26, só `mipmap-anydpi-v26`). Vetores 108×108dp, viewport 108. Fundo: cor `ic_launcher_background` = `#24213D`. Foreground, três paths com `strokeLineCap="round"`, sem fill:
  - trilho: `M54,30 a24,24 0 1,1 0,48 a24,24 0 1,1 0,-48`, stroke `#3A3660`, largura 7;
  - arco: `M54,30 A24,24 0 1,1 30,54`, stroke `#F2772E`, largura 7;
  - check: `M43.5,54.5 L51,62 L65,47`, stroke `#FBFAFE`, largura 6.5, `strokeLineJoin="round"`.
  - Monochrome: só o arco e o check, stroke `#FFFFFFFF`.
  - `ic_launcher.xml` e `ic_launcher_round.xml`: `<adaptive-icon>` com `background`, `foreground` e `monochrome`.
- [ ] **Step 2: Rodar** `./gradlew assembleDebug testDebugUnitTest`. Esperado: verde.
- [ ] **Step 3: Regenerar screenshots** com `./gradlew recordRoborazziDebug -Pscreenshots`, incluindo um nome ("Ana") na tela Hoje. Abrir 01, 02 e 10 e conferir: saudação, 5 abas, sem engrenagem.
- [ ] **Step 4: Commit** `feat: app icon and refreshed readme screenshots`.

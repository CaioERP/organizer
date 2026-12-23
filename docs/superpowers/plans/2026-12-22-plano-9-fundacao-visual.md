# Plano 9: fundação visual Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Trocar a base visual do app pela direção "caneta azul e marca-texto": tipografia com o tamanho óptico certo, um papel `numeric` sem zero cortado, tokens de cor/forma/espaço, um conjunto único de ícones vetoriais com alvos de 48 dp e o ícone do app na paleta nova.

**Architecture:** Só camada de UI. `ui/theme/` ganha os tokens (`Type.kt`, `Color.kt`, `Shapes.kt`, `Space.kt`); `ui/icons/OrganizerIcons.kt` concentra os `ImageVector`; `ui/common/OrganizerIconButton.kt` é o botão de ícone padrão. As telas trocam valores e glifos, sem mudar layout nem comportamento (isso fica para o Plano 10).

**Tech Stack:** Kotlin, Compose M3, JUnit4 + Robolectric + Roborazzi.

**Spec:** `docs/superpowers/specs/2026-12-22-revisao-de-design.md` (§2 "Global" G1–G11, §2 "Barra inferior", §3 inteira). Leia a §3 antes de começar: as tabelas de cor e tipografia de lá são a fonte dos valores abaixo.

## Global Constraints
- Leia `AGENTS.md`. Nenhuma mudança de banco, de rede ou de dependência (os ícones são `ImageVector` escritos no código; não adicione `material-icons-extended`).
- Cores só via `MaterialTheme.colorScheme`/`MaterialTheme.organizerColors` (o `ThemeTest` proíbe `Palette.` fora de `ui/theme`).
- Tamanho mínimo de texto: 12 sp em todo lugar.
- Atkinson só em 400 e 700. Bricolage só pelas famílias `BricolageDisplay`/`BricolageText` deste plano.
- Proibido emoji em elementos de interface (botões, chips de sistema, títulos). O emoji das categorias e das listas, escolhido pelo usuário, fica.
- Textos novos (descrições de acessibilidade) em pt-BR em `res/values/strings.xml`; reutilize uma string existente quando já houver uma igual.
- Antes de cada commit: `./gradlew assembleDebug testDebugUnitTest` verde. No Git Bash: `export JAVA_HOME="/c/Program Files/Microsoft/jdk-21.0.12.101-hotspot"`; em worktree sem `local.properties`, `export ANDROID_HOME="C:/Android/Sdk"`. Se o `R.jar` travar, `./gradlew --stop`.
- Commits Conventional Commits em inglês, terminando com `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.

## Review Focus
- Escala de fonte 1,3: nenhum texto pode ser cortado por `height()` fixo em contêiner com texto (o caso conhecido é `YesNoQuestion.kt`, cartões de 124 dp). Teste na Task 1.
- Tema escuro: com `primary` virando `acao` (`#8E9BFF`), todo texto sobre `primary` precisa usar `onPrimary` (`#14161F`), nunca `Color.White` fixo. Teste de contraste na Task 2 e busca por `Color.White` sobre `primary` na Task 2.
- Glifo que vira emoji colorido em alguns aparelhos (`⚙`, `⏭`, `⏰`): nenhum pode sobrar como ícone em `feature/`. Teste de varredura na Task 3.
- Leitor de tela: todo `OrganizerIconButton` tem `contentDescription` não vazio. Teste na Task 3.
- Barra inferior com 5 abas em tela estreita (360 dp): cada aba ocupa 1/5 da largura e tem pelo menos 64 dp de altura, sem cortar o rótulo "Progresso". Teste na Task 3.

---

### Task 1: Tipografia

**Files:**
- Modify: `app/src/main/java/com/personalorganizer/ui/theme/Type.kt`
- Modify: telas que usam `FontWeight.Medium`/`SemiBold` com Atkinson, `fontSize =` em texto (não em emoji de categoria) e números visíveis (lista no Step 5)
- Modify: `app/src/main/java/com/personalorganizer/feature/checkin/questions/YesNoQuestion.kt` (altura dos cartões)
- Test: `app/src/test/java/com/personalorganizer/ui/theme/OrganizerTypographyTest.kt`

**Interfaces:**
- Produces:
  - `val BricolageDisplay: FontFamily` (variável, `opsz 32`, peso 700) e `val BricolageText: FontFamily` (variável, `opsz 16`, pesos 600, 650 e 700). Cada `Font` usa `FontVariation.Settings(FontVariation.weight(w), FontVariation.Setting("opsz", x))`.
  - `val OrganizerTypography: Typography` com os 15 papéis definidos (nenhum herdado do padrão do M3).
  - `object OrganizerTextStyles { val numeric: TextStyle; val numericLarge: TextStyle }`: `BricolageText` 600, `fontFeatureSettings = "tnum"`; `numeric` sem `fontSize` (herda do contexto via `merge`), `numericLarge` 48/52 sp.

- [ ] **Step 1: Write the failing test** `OrganizerTypographyTest` (JUnit puro, sem Robolectric):
  - `allFifteenRolesUseOrganizerFonts`: para cada um dos 15 estilos de `OrganizerTypography`, `fontFamily` é `BricolageDisplay`, `BricolageText` ou `AtkinsonHyperlegible`.
  - `noRoleBelow12sp`: todo `fontSize.value >= 12f`.
  - `atkinsonOnlyRegularOrBold`: todo estilo com `AtkinsonHyperlegible` tem `fontWeight` 400 ou 700.
  - `trackingWithinLimits`: todo `letterSpacing` está entre −0,3 e +0,1 sp (`TextUnit.Unspecified` conta como 0).
  - `numericUsesTabularFigures`: `OrganizerTextStyles.numeric.fontFeatureSettings == "tnum"` e `fontFamily == BricolageText`; o mesmo para `numericLarge`, com `fontSize == 48.sp`.
- [ ] **Step 2: Run it and see it fail:** `./gradlew testDebugUnitTest --tests "com.personalorganizer.ui.theme.OrganizerTypographyTest"`. Esperado: falha de compilação (`BricolageDisplay` não existe).
- [ ] **Step 3: Implement `Type.kt`** com esta tabela (tamanho/altura de linha em sp):

  | Papel M3 | Família | Tam./linha | Peso | Tracking |
  |---|---|---|---|---|
  | displayLarge | BricolageDisplay | 48/52 | 700 | −0,3 |
  | displayMedium | BricolageDisplay | 34/40 | 700 | −0,3 |
  | displaySmall | BricolageDisplay | 30/36 | 700 | −0,3 |
  | headlineLarge | BricolageDisplay | 30/36 | 700 | −0,3 |
  | headlineMedium | BricolageDisplay | 26/32 | 700 | 0 |
  | headlineSmall | BricolageDisplay | 24/30 | 700 | 0 |
  | titleLarge | BricolageText | 19/24 | 650 | 0 |
  | titleMedium | BricolageText | 16/22 | 650 | 0 |
  | titleSmall | BricolageText | 14/20 | 650 | 0 |
  | bodyLarge | Atkinson | 16/24 | 400 | 0 |
  | bodyMedium | Atkinson | 14/20 | 400 | 0 |
  | bodySmall | Atkinson | 12/16 | 400 | 0 |
  | labelLarge | Atkinson | 14/18 | 700 | +0,1 |
  | labelMedium | Atkinson | 12/16 | 700 | +0,1 |
  | labelSmall | Atkinson | 12/16 | 400 | 0 |

  Remova a antiga `BricolageGrotesque` (ou deixe-a como `private` sem uso; nenhum arquivo fora de `Type.kt` pode usá-la).
- [ ] **Step 4: Run the test and see it pass** (mesmo comando).
- [ ] **Step 5: Ajustar o uso nas telas:**
  - `FontWeight.Medium`/`SemiBold` em texto Atkinson → `Normal` ou `Bold` (G6).
  - Saudação "Olá, nome"/"Hoje" em `TodayScreen.kt` → `displayMedium`.
  - Data da Página do dia (`DayPageScreen.kt`), título de `SettingsScreen.kt` e de `UpdateSheet.kt`: usar um papel de `OrganizerTypography` (G2), não estilo do M3 padrão.
  - `fontSize =` solto em texto (não glifo, não emoji de categoria): trocar por um papel da tabela. Os glifos-ícone ficam para a Task 3.
  - Aplicar `OrganizerTextStyles.numeric` (via `style.merge(OrganizerTextStyles.numeric)`) em: horários em `SettingsScreen.kt` e `RemindersList.kt`, valores em R$ em `feature/brain/debts/**`, número do dia em `MonthGrid.kt` (e subir de 11 para 13 sp), contagens de sequência em `TodayScreen.kt` e `ProgressScreen.kt`, contador do `NumberQuestion.kt`.
  - `YesNoQuestion.kt`: `height(124.dp)` → `heightIn(min = 112.dp)`.
- [ ] **Step 6: Teste de escala de fonte.** Em `app/src/test/java/com/personalorganizer/feature/checkin/YesNoQuestionFontScaleTest.kt` (Robolectric + compose rule), renderize `YesNoQuestion` dentro de `CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 1.3f))` com `noteLabel = null` e afirme que o nó com o texto "Sim" está visível e que o cartão tem altura ≥ 112 dp (`assertHeightIsAtLeast(112.dp)` no pai clicável).
- [ ] **Step 7:** `./gradlew assembleDebug testDebugUnitTest` verde.
- [ ] **Step 8: Commit** `feat: typography with optical sizes and tabular numerals`

### Task 2: Tokens de cor, forma e espaço (e ícone do app)

**Files:**
- Modify: `app/src/main/java/com/personalorganizer/ui/theme/Color.kt`, `Theme.kt`
- Create: `app/src/main/java/com/personalorganizer/ui/theme/Shapes.kt`, `Space.kt`
- Modify: `app/src/main/res/values/colors.xml`, `values-night/colors.xml` (`organizer_window_background`), `values/ic_launcher_colors.xml`, `drawable/ic_launcher_foreground.xml`
- Modify: todos os `RoundedCornerShape(...)` e espaçamentos fora da grade em `feature/**`, `ui/**`, `widget/**`
- Test: `app/src/test/java/com/personalorganizer/ui/theme/ColorContrastTest.kt`, `app/src/test/java/com/personalorganizer/ui/DesignTokensSourceTest.kt`

**Interfaces:**
- Consumes: nada da Task 1.
- Produces:
  - `OrganizerColors` com os campos `ink`, `soft`, `line`, `paper`, `surface`, `surfaceHigh`, `action`, `onAction`, `highlight`, `positive`, `alert`, `selectedBg`, `mood: List<Color>`, `category: List<Color>`. Os campos antigos `water`, `move`, `flame`, `waterBg`, `moveBg`, `noteBadgeText` ficam até a Task 3 (que os remove); `wash` e `onMood` saem já nesta task.
  - `val OrganizerShapes: Shapes` (`extraSmall` e `small` = 8 dp, `medium` = 16 dp, `large` e `extraLarge` = 28 dp), passado ao `MaterialTheme(shapes = ...)`.
  - `object Space { xs = 4.dp; s = 8.dp; m = 12.dp; l = 16.dp; xl = 24.dp; xxl = 32.dp; xxxl = 48.dp; screen = 20.dp }`.
  - `fun contentColorOn(background: Color): Color` passa a devolver `ink` claro `#1C2033` (em vez de `#17152B`) para fundos claros.

- [ ] **Step 1: Write the failing test** `ColorContrastTest` (JUnit puro) com uma função local `contrast(a: Color, b: Color): Double` (WCAG: `(L1 + 0.05) / (L2 + 0.05)` com `Color.luminance()`). Para `LightOrganizerColors` e `DarkOrganizerColors`, afirme ≥ 4,5:
  - `soft` sobre `paper`, `surface` e `surfaceHigh`;
  - `alert` e `positive` sobre `paper` e `surface`;
  - `onAction` sobre `action`; `action` sobre `paper` e `surface`;
  - `contentColorOn(highlight)` sobre `highlight`;
  - para cada cor de `mood`, `contentColorOn(cor)` sobre a cor.
  E `ink` sobre `paper` ≥ 7.
- [ ] **Step 2: Run it and see it fail:** `./gradlew testDebugUnitTest --tests "com.personalorganizer.ui.theme.ColorContrastTest"` (campos não existem).
- [ ] **Step 3: Implement `Color.kt`** com os valores da spec §3 (claro / escuro):
  - `paper` `#F5F6F8`/`#14161F`; `surface` `#FFFFFF`/`#1D202B`; `surfaceHigh` `#ECEEF3`/`#272B38`; `ink` `#1C2033`/`#ECEDF2`; `soft` `#5B6072`/`#A3A8B8`; `line` `#E2E4EA`/`#323646`.
  - `action` `#3B4CCA`/`#8E9BFF`; `onAction` `#FFFFFF`/`#14161F`; `highlight` `#FFD25A`/`#E9B949`; `positive` `#1B7F53`/`#5CC98F`; `alert` `#C2410C`/`#FF8A5B`.
  - `selectedBg` `#FFF1C7`/`#3B3522` (marca-texto clarinho, para item selecionado).
  - `mood` claro `#5E5A9E, #9C9AC9, #D3D5DE, #FFD25A, #FF9F43`; escuro `#7B77C2, #9C9AC9, #4A4E5E, #E9B949, #F08A3C`.
  - `category`: mantenha as 8 atuais.
  - Troque os 4 usos de `onMood` por `contentColorOn(corDoHumor)`.
- [ ] **Step 4: Implement `Theme.kt`:** nos dois esquemas, `primary = action`, `onPrimary = onAction`, `primaryContainer = selectedBg`, `onPrimaryContainer = ink`, `secondary = positive`, `onSecondary = onAction`, `tertiary = action`, `error = alert`, `background = paper`, `onBackground = ink`, `surface = surface`, `onSurface = ink`, `surfaceVariant = surfaceHigh`, `onSurfaceVariant = soft`, `outline = line`, `outlineVariant = line`, `surfaceContainerLowest`/`Low`/`surfaceContainer` = `surface`, `surfaceContainerHigh`/`Highest` = `surfaceHigh`. Passe `shapes = OrganizerShapes`. A barra de navegação do sistema usa `surface`.
- [ ] **Step 5: Run `ColorContrastTest` and see it pass.**
- [ ] **Step 6: Texto sobre cor.** Troque `organizerColors.flame` usado como cor de **texto** por `alert` (ex.: "atrasado" em `TodayScreen.kt`, `TasksList.kt`, `RemindersList.kt`; "A pagar" em `DebtsScreen.kt`) e `move` usado como texto por `positive` ("A receber"). Fundos translúcidos `flame.copy(alpha = 0.14f)` → `alert.copy(alpha = 0.12f)`. Procure `Color.White` como cor de conteúdo sobre `colorScheme.primary` ou sobre `action` e troque por `onPrimary`.
- [ ] **Step 7: Write the failing test** `DesignTokensSourceTest` (JUnit puro, lê `src/main/java/com/personalorganizer/**/*.kt` a partir do diretório do módulo, como faz o `ThemeTest`):
  - `noOffGridRadius`: nenhuma ocorrência de `RoundedCornerShape\(\s*(\d+)\.dp` com valor diferente de 8, 16 ou 28 (pílulas usam `CircleShape` ou `RoundedCornerShape(50)`/`percent`, que não casam com o padrão).
  - `noOffGridSpacing`: nenhuma ocorrência de `(padding|spacedBy)\([^)]*\b(6|7|9|10|13|14|18|22)\.dp`.
- [ ] **Step 8: Run it and see it fail** (hoje há 15 raios e muitos espaçamentos fora da grade).
- [ ] **Step 9: Migrar raios e espaçamentos** (G7, G8). Raios: ≤ 10 → `MaterialTheme.shapes.small` (8), 12 a 18 → `shapes.medium` (16), ≥ 22 → `shapes.large` (28). Espaçamentos: 6/7 → 4 ou 8; 9/10 → 8 ou 12 (o mais próximo; empate → 8); 13/14 → 12 ou 16 (14 → 16 em padding de cartão, 12 em `spacedBy`); 18 → 16; 22 → 24. Use as constantes de `Space` nas linhas que tocar. Não mude nenhum outro layout.
- [ ] **Step 10: Run `DesignTokensSourceTest` and see it pass.**
- [ ] **Step 11: Janela e ícone do app.** `organizer_window_background` → `#F5F6F8` (claro) e `#14161F` (escuro). Ícone na paleta nova: `ic_launcher_background` `#3B4CCA`; no `ic_launcher_foreground.xml`, trilho `#5A69D6`, arco `#FFD25A`, check `#FFFFFF` (mesmos paths e larguras). O monocromático não muda.
- [ ] **Step 12:** `./gradlew assembleDebug testDebugUnitTest` verde.
- [ ] **Step 13: Commit** `feat: color, shape and spacing tokens with new palette`

### Task 3: Ícones vetoriais, botões de 48 dp e barra inferior

**Files:**
- Create: `app/src/main/java/com/personalorganizer/ui/icons/OrganizerIcons.kt`
- Create: `app/src/main/java/com/personalorganizer/ui/common/OrganizerIconButton.kt`
- Modify: `ui/nav/AppNav.kt` (`OrganizerBottomBar`, `TabIcon`)
- Modify: os glifos-ícone em `feature/**`: `BrainScreen.kt:330`, `DaySections.kt` (selos e `⏰`), `LinkEditorScreen.kt:99,115`, `ListDetailScreen.kt:231`, `NoteEditorScreen.kt:132,148,234`, `PhotoViewerScreen.kt:116`, `QuickCaptureSheet.kt` (selos e `+`), `RemindersList.kt:242`, `CategoriesScreen.kt:109`, `CategoryEditorScreen.kt:162`, `CheckInScreen.kt:115`, `DayPageScreen.kt:102,117,140`, `DaysScreen.kt:106,120`, `OnboardingScreen.kt:161`, `SettingsScreen.kt:170`, `TodayScreen.kt:553,659`
- Modify: `Color.kt` (remover `water`, `move`, `flame`, `waterBg`, `moveBg`, `noteBadgeText`)
- Test: `app/src/test/java/com/personalorganizer/ui/icons/OrganizerIconsTest.kt`, `app/src/test/java/com/personalorganizer/ui/NoGlyphIconsSourceTest.kt`, `app/src/test/java/com/personalorganizer/ui/nav/BottomBarLayoutTest.kt`

**Interfaces:**
- Consumes: `OrganizerColors.highlight`, `surfaceHigh`, `soft` (Task 2); `MaterialTheme.shapes.small` (Task 2); `labelMedium` (Task 1).
- Produces:
  - `object OrganizerIcons` com propriedades `ImageVector` (todas 24×24 dp, viewport 24, traço 1,75, `StrokeCap.Round`, `StrokeJoin.Round`, sem preenchimento, exceto pontos que podem ser círculos cheios): `Back`, `Close`, `Previous`, `Next`, `More` (⋮), `Settings` (controles deslizantes, como o `TabIcon` atual), `Search`, `Check`, `Skip`, `Note`, `Link`, `Task`, `Reminder` (sino), `Date` (calendário), `List`, `Watch` (olho), `Debt` (duas setas opostas), `Flame`, `Photo`, `Edit`, `Delete`, `Add`, `Clock`, e as abas `Today`, `Days`, `Brain`, `Progress` (mesmos desenhos do `TabIcon` atual, passados para a grade de 24). Use `lazy` para não construir na inicialização.
  - `val OrganizerIcons.all: List<Pair<String, ImageVector>>` (nome e vetor), para o teste.
  - `@Composable fun OrganizerIconButton(icon: ImageVector, contentDescription: String, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant, enabled: Boolean = true)`: `IconButton` (48 dp) com `Icon` de 24 dp.
  - `@Composable fun ItemTypeBadge(icon: ImageVector, modifier: Modifier = Modifier)`: quadrado de 36 dp, `shapes.small`, fundo `surfaceHigh`, ícone de 20 dp em `soft`. Substitui `ItemBadge` com letras/emoji em `DaySections.kt` e `QuickCaptureSheet.kt` (o parâmetro `badge: String` vira `icon: ImageVector`; o fundo e a cor por tipo somem: o tipo é dito pela forma).

- [ ] **Step 1: Write the failing tests.**
  - `OrganizerIconsTest`: `OrganizerIcons.all` tem pelo menos 27 itens, nomes únicos, e cada vetor tem `defaultWidth == 24.dp`, `defaultHeight == 24.dp`, `viewportWidth == 24f`.
  - `NoGlyphIconsSourceTest` (lê os fontes de `feature/` e `ui/`): nenhuma string literal que seja exatamente um destes glifos: `← ‹ › ✕ × ⋮ ⋯ ⚙ ⏭ ⏰ ✓ ○ +` (padrão `"(←|‹|›|✕|×|⋮|⋯|⚙|⏭|⏰|✓|○|\+)"`). Exceção: `Catalog.kt` (emoji de categoria) fica fora porque está em `data/`.
  - `BottomBarLayoutTest` (Robolectric, `@Config(qualifiers = "w360dp-h740dp")`): renderize `AppNav` com um container de teste em estado pós-onboarding (siga o padrão do teste de 5 abas que já existe) e afirme, para cada uma das 5 abas (pelo rótulo), largura ≥ 64 dp e altura ≥ 64 dp, e que o rótulo "Progresso" não está cortado (`assertIsDisplayed` e o texto inteiro presente). E: todo nó com `Role.Button` sem texto tem `contentDescription` não vazio na tela Hoje.
- [ ] **Step 2: Run them and see them fail.** `./gradlew testDebugUnitTest --tests "com.personalorganizer.ui.*"`
- [ ] **Step 3: Implement `OrganizerIcons.kt`, `OrganizerIconButton.kt`, `ItemTypeBadge`.**
- [ ] **Step 4: Trocar os glifos.** Cada glifo da lista em **Files** vira `OrganizerIconButton` com a descrição em `strings.xml` (Voltar, Fechar, Anterior, Próximo, Mais opções, Remover, Adicionar). O `"✓"/"○"` de concluído em `QuickCaptureSheet.kt:513` vira `Icon(OrganizerIcons.Check)` (concluído) ou nada. O `"+"` do FAB vira `Icon(OrganizerIcons.Add)`. O `⏰` de lembrete vira `ItemTypeBadge(OrganizerIcons.Reminder)`. Selos: nota → `Note`, link → `Link`, tarefa → `Task`, lembrete → `Reminder`, acerto → `Debt`, data → `Date`, lista → `List`, "ver/ler" → `Watch`.
- [ ] **Step 5: Barra inferior** (spec §2 "Barra inferior"): cada aba `Modifier.weight(1f).heightIn(min = 64.dp)`, clicável na área inteira; ícone de 24 dp (`OrganizerIcons.Today/Days/Brain/Progress/Settings`), rótulo `labelMedium` (12 sp); a aba selecionada tem uma pílula de 56 × 32 dp atrás do ícone em `organizerColors.highlight`, com `animateColorAsState` de 200 ms (transparente quando não selecionada); ícone e rótulo em `ink` quando selecionada e `soft` quando não. Fundo da barra `colorScheme.surface`, sem divisor. Apague o `TabIcon` em Canvas.
- [ ] **Step 6: Remover cores antigas.** Apague `water`, `move`, `flame`, `waterBg`, `moveBg`, `noteBadgeText` de `OrganizerColors` e de `Palette`; o que sobrar usando-as passa para `action`, `positive`, `alert` ou `surfaceHigh`.
- [ ] **Step 7: Run the tests and see them pass.**
- [ ] **Step 8: Regravar as capturas:** `./gradlew recordRoborazziDebug -Pscreenshots` e confira visualmente `docs/screenshots/*.png` (claro e escuro): nenhum glifo, a aba selecionada com a pílula amarela, botões azuis.
- [ ] **Step 9:** `./gradlew assembleDebug testDebugUnitTest` verde.
- [ ] **Step 10: Commit** `feat: vector icon set, 48dp icon buttons and new bottom bar`

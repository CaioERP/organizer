# Plano 16: Treino, etapa 2 (exercícios, montagem de treinos e navegação)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** a aba Treino existe: a pessoa vê a lista pronta de exercícios, cria e edita os seus, monta treinos (do zero ou por um modelo) e vê qual é o próximo sugerido.

**Architecture:** dois DAOs e dois repositórios (`ExerciseRepository`, `WorkoutRepository`) sobre as tabelas do plano 15; a lista pronta fica em código e é inserida sob demanda, por `catalogKey`. A montagem grava cada mudança na hora, como as Listas, então não existe rascunho a perder. As telas seguem o padrão do app: `Screen(container)` cria o ViewModel e chama `Screen(viewModel)`.

**Tech Stack:** Kotlin, Room 2.8.5, Jetpack Compose (Material 3), Navigation Compose, JUnit4 + Robolectric + Roborazzi.

**Spec:** `docs/superpowers/specs/2026-12-24-treino-design.md` (5.1, 5.2, 5.3 e "Próximo sugerido" em 5.9) e `docs/superpowers/specs/2026-12-24-treino-ui.md` (seções 0 a 3 e 8).

## Global Constraints

- 100% offline, nenhuma dependência nova. Nenhuma mudança de schema: o banco continua na versão 2 e `app/schemas/.../2.json` não muda.
- Carga em gramas, tempo em segundos (`Int`). `exercises.archivedAt` com `catalogKey` = pronto escondido; sem `catalogKey` = próprio apagado com histórico.
- Apagar ou editar exercício ou treino montado nunca altera `workout_sessions`, `workout_session_exercises` nem `workout_sets`.
- Textos em pt-BR em `strings.xml`. Metadados com vírgula, sem ponto médio. Nenhum hex, raio ou duração literal nas telas: `organizerColors`, `Space`, `MaterialTheme.shapes`, `Motion`. Números em `OrganizerTextStyles.numeric`.
- Alvo mínimo 48 dp, 56 dp em botão de largura total. `heightIn`, nunca `height`, em volta de texto. Funciona em 360 dp com `fontScale` 1,3 e 2,0, claro e escuro.
- Estado vazio só depois que o banco respondeu.
- Commits em inglês (Conventional Commits), terminando com `Co-Authored-By: Claude Code <noreply@anthropic.com>`.
- Cada tarefa termina com `./gradlew assembleDebug testDebugUnitTest` passando.
- As tarefas 3 a 6 partem de `feat/treino` já com a branch de acessibilidade integrada.

## Review Focus

1. Exercício pronto renomeado ou escondido pela pessoa, e o app é atualizado com uma lista maior: nome e escondido continuam como ela deixou, só os novos entram (Task 1).
2. Apagar um exercício que é metade de um bi-set: o par se desfaz e o vizinho seguinte não vira par por engano (Task 2).
3. Mover para cima ou para baixo um exercício ao lado de um bi-set: ele pula o par inteiro, nunca entra no meio (Task 2).
4. Toque duplo em "Usar este modelo" ou "Criar": nasce um treino só (Task 5).
5. Nome de exercício e de treino com 60 caracteres em 360 dp e `fontScale` 2,0: quebra linha, e os botões continuam na tela (Tasks 4 e 5).

## Decisões deste plano

- **Fora daqui, para não deixar botão morto:** "Começar", "Treino avulso", o cartão de treino em andamento e os avisos de 4 h (plano 17); Histórico e Evolução (plano 18); Medidas e a mídia do exercício (plano 19). O editor preserva `mediaKind` e `mediaValue` sem mostrá-los.
- A lista pronta é garantida por `ensureCatalog()` na primeira leitura, não no início do app. Cobre instalar, atualizar, restaurar e recomeçar, porque todos esses casos reabrem o banco.
- Alvos padrão ao entrar num treino: carga ou peso do corpo, 3 séries de 8 a 12; tempo, 3 séries de 30 s; cardio, 1 série de 20 min. Descanso = `defaultRestSeconds` do exercício.
- O tipo não muda depois que o exercício tem histórico. Sem histórico, mudar o tipo devolve os itens montados aos alvos padrão do tipo novo.
- Nomes repetidos são aceitos.

---

### Task 1: Lista pronta e repositório de exercícios

**Files:**
- Create: `app/src/main/java/com/personalorganizer/data/catalog/ExerciseCatalog.kt`, `data/db/ExerciseDao.kt`, `data/repo/ExerciseRepository.kt`, `domain/workout/WorkoutFormat.kt`
- Modify: `data/db/AppDatabase.kt` (`abstract fun exercises(): ExerciseDao`), `AppContainer.kt` (`val exercises: ExerciseRepository`)
- Test: `data/catalog/ExerciseCatalogTest.kt`, `data/repo/ExerciseRepositoryTest.kt`, `domain/workout/WorkoutFormatTest.kt`, `data/db/ConvertersTest.kt`

**Interfaces:**
- Consumes: `ExerciseEntity`, `WorkoutItemEntity`, `WorkoutSessionExerciseEntity`, enums e constantes de `WorkoutModels.kt`; `normalizeKey` (`core/text/Normalize.kt`).
- Produces:

```kotlin
data class ExerciseTemplate(
    val key: String, val name: String, val muscle: MuscleGroup,
    val type: ExerciseType, val equipment: Equipment? = null,
)
object ExerciseCatalog { val all: List<ExerciseTemplate> }

data class Exercise(
    val id: Long, val catalogKey: String?, val name: String, val muscle: MuscleGroup,
    val type: ExerciseType, val equipment: Equipment?, val loadStepGrams: Int, val note: String?,
    val defaultRestSeconds: Int, val mediaKind: ExerciseMediaKind?, val mediaValue: String?,
    val archived: Boolean,
) { val isReady: Boolean get() = catalogKey != null }

data class ExerciseDraft(
    val name: String, val muscle: MuscleGroup, val type: ExerciseType, val equipment: Equipment?,
    val loadStepGrams: Int, val note: String?, val defaultRestSeconds: Int = DEFAULT_REST_SECONDS,
)

class ExerciseTypeLocked : IllegalArgumentException()

class ExerciseRepository(db: AppDatabase, clock: Clock, catalog: List<ExerciseTemplate> = ExerciseCatalog.all) {
    suspend fun ensureCatalog()
    fun observeVisible(): Flow<List<Exercise>>        // garante a lista pronta antes de emitir
    fun observeHiddenReady(): Flow<List<Exercise>>    // só prontos escondidos, nunca próprios arquivados
    suspend fun get(id: Long): Exercise?
    suspend fun hasHistory(id: Long): Boolean
    suspend fun create(draft: ExerciseDraft): Long
    suspend fun update(id: Long, draft: ExerciseDraft)
    suspend fun setHidden(id: Long, hidden: Boolean)  // só prontos; em próprio, IllegalArgumentException
    suspend fun delete(id: Long)                      // só próprios; em pronto, IllegalArgumentException
}

fun defaultLoadStepGrams(equipment: Equipment?): Int  // DUMBBELL = 2_000, resto 2_500
fun formatKg(grams: Int): String        // 2500 → "2,5 kg"; 20000 → "20 kg"; 1250 → "1,25 kg"
fun formatDuration(seconds: Int): String // 45 → "45s"; 90 → "1min30"; 120 → "2min"; 65 → "1min05"; 3660 → "61min"
```

`observeVisible` ordena por `MuscleGroup.ordinal` e, dentro do grupo, por nome sem diferenciar acento nem caixa.

Lista pronta (chave, nome; o equipamento entre parênteses, B barra, H halter, M máquina ou polia, O outro; sem parênteses = sem equipamento):

- **CHEST** (LOAD_REPS): `supino_reto` Supino reto (B), `supino_reto_halteres` Supino reto com halteres (H), `supino_inclinado` Supino inclinado (B), `supino_inclinado_halteres` Supino inclinado com halteres (H), `supino_declinado` Supino declinado (B), `crucifixo` Crucifixo (H), `crossover` Crossover (M), `peck_deck` Voador (M), `supino_maquina` Supino na máquina (M); (BODYWEIGHT) `flexao` Flexão de braço
- **BACK** (LOAD_REPS): `puxada_frente` Puxada pela frente (M), `puxada_triangulo` Puxada com triângulo (M), `remada_curvada` Remada curvada (B), `remada_baixa` Remada baixa (M), `remada_unilateral` Remada unilateral (H), `remada_maquina` Remada na máquina (M), `remada_cavalinho` Remada cavalinho (B), `pulldown` Pulldown (M); (BODYWEIGHT) `barra_fixa` Barra fixa
- **SHOULDERS** (LOAD_REPS): `desenvolvimento_barra` Desenvolvimento com barra (B), `desenvolvimento_halteres` Desenvolvimento com halteres (H), `desenvolvimento_maquina` Desenvolvimento na máquina (M), `elevacao_lateral` Elevação lateral (H), `elevacao_lateral_polia` Elevação lateral na polia (M), `elevacao_frontal` Elevação frontal (H), `crucifixo_inverso` Crucifixo inverso (M), `encolhimento` Encolhimento (H)
- **BICEPS** (LOAD_REPS): `rosca_direta` Rosca direta (B), `rosca_alternada` Rosca alternada (H), `rosca_martelo` Rosca martelo (H), `rosca_scott` Rosca Scott (B), `rosca_concentrada` Rosca concentrada (H), `rosca_polia` Rosca na polia (M)
- **TRICEPS** (LOAD_REPS): `triceps_pulley` Tríceps na polia (M), `triceps_corda` Tríceps com corda (M), `triceps_testa` Tríceps testa (B), `triceps_frances` Tríceps francês (H), `supino_fechado` Supino fechado (B); (BODYWEIGHT) `mergulho` Mergulho nas paralelas
- **QUADS** (LOAD_REPS): `agachamento` Agachamento livre (B), `agachamento_smith` Agachamento no Smith (M), `hack` Agachamento hack (M), `leg_press` Leg press (M), `cadeira_extensora` Cadeira extensora (M), `afundo` Afundo (H), `bulgaro` Agachamento búlgaro (H), `goblet` Agachamento goblet (H)
- **HAMSTRINGS** (LOAD_REPS): `mesa_flexora` Mesa flexora (M), `cadeira_flexora` Cadeira flexora (M), `stiff` Stiff (B), `terra_romeno` Levantamento terra romeno (B), `terra` Levantamento terra (B)
- **GLUTES** (LOAD_REPS): `elevacao_pelvica` Elevação pélvica (B), `abdutora` Cadeira abdutora (M), `adutora` Cadeira adutora (M), `gluteo_polia` Glúteo na polia (M), `gluteo_maquina` Glúteo na máquina (M)
- **CALVES** (LOAD_REPS): `panturrilha_pe` Panturrilha em pé (M), `panturrilha_sentado` Panturrilha sentado (M), `panturrilha_leg` Panturrilha no leg press (M)
- **ABS**: (BODYWEIGHT) `abdominal` Abdominal, `abdominal_infra` Elevação de pernas, `abdominal_bicicleta` Abdominal bicicleta; (LOAD_REPS) `abdominal_polia` Abdominal na polia (M), `abdominal_maquina` Abdominal na máquina (M); (TIME) `prancha` Prancha, `prancha_lateral` Prancha lateral
- **CARDIO** (CARDIO): `esteira` Esteira, `bicicleta` Bicicleta ergométrica, `eliptico` Elíptico, `escada` Escada, `remo` Remo ergométrico, `corda` Pular corda

- [ ] **Step 1: testes que falham**
  - `ExerciseCatalogTest`: `catalog_hasUniqueKeysAndNames`; `catalog_coversEveryMuscleGroup`; `catalog_hasAboutSeventyExercises` (`size in 65..80`); `catalog_onlyLoadExercisesHaveEquipment` (`(type == LOAD_REPS) == (equipment != null)`).
  - `ExerciseRepositoryTest`: `observeVisible_firstRead_insertsWholeCatalog`; `ensureCatalog_twice_doesNotDuplicate`; `ensureCatalog_biggerCatalog_addsOnlyNewAndKeepsUserChanges` (repositório com lista de 2; renomeia um, esconde outro; repositório com lista de 3; o renomeado mantém o nome, o escondido continua fora de `observeVisible`, o novo aparece); `create_trimsNameAndHasNoCatalogKey`; `update_keepsMediaAndCatalogKey`; `update_typeChange_withHistory_throwsAndChangesNothing`; `update_typeChange_withoutHistory_resetsBuiltItemsToDefaults`; `update_nonLoadType_clearsEquipment`; `setHidden_ready_movesBetweenLists`; `setHidden_own_throws`; `delete_ownWithoutHistory_removesRow`; `delete_ownWithHistory_archivesAndKeepsHistoryRows` (some das duas listas; `workout_session_exercises` e `workout_sets` idênticos antes e depois; itens montados removidos); `delete_ready_throws`; `delete_halfOfSuperset_breaksPairAndReindexes` (A+B em par, C, com A próprio apagado: restam B e C, posições 0 e 1, nenhum `supersetWithNext`).
  - `WorkoutFormatTest`: os exemplos dos comentários acima.
  - `ConvertersTest`: `everyWorkoutEnum_roundTrips` para `MuscleGroup`, `ExerciseType`, `Equipment`, `ExerciseMediaKind`, `BodyMetric`.
- [ ] **Step 2:** rodar `./gradlew testDebugUnitTest --tests "*ExerciseRepositoryTest" --tests "*ExerciseCatalogTest" --tests "*WorkoutFormatTest" --tests "*ConvertersTest"` e ver falhar.
- [ ] **Step 3:** implementar. A inserção da lista pronta é `@Insert(onConflict = IGNORE)` numa transação, só das chaves que faltam. `update` e `delete` rodam em `db.withTransaction`.
- [ ] **Step 4:** `./gradlew assembleDebug testDebugUnitTest`. Esperado: BUILD SUCCESSFUL, 0 falhas.
- [ ] **Step 5:** commit `feat: add the ready-made exercise list and its repository`.

### Task 2: Treinos montados, bi-set, modelos e sugestão

**Files:**
- Create: `data/db/WorkoutDao.kt`, `data/repo/WorkoutRepository.kt`, `data/catalog/WorkoutTemplates.kt`, `domain/workout/WorkoutPlan.kt`
- Modify: `data/db/AppDatabase.kt` (`abstract fun workouts(): WorkoutDao`), `AppContainer.kt` (`val workouts: WorkoutRepository`), `data/repo/ExerciseRepository.kt` (usar as funções puras de bloco ao apagar)
- Test: `domain/workout/WorkoutPlanTest.kt`, `data/repo/WorkoutRepositoryTest.kt`, `data/catalog/WorkoutTemplatesTest.kt`

**Interfaces:**
- Consumes: Task 1.
- Produces:

```kotlin
data class WorkoutTarget(
    val sets: Int, val warmupSets: Int, val repsMin: Int?, val repsMax: Int?,
    val seconds: Int?, val restSeconds: Int,
)
fun defaultTarget(type: ExerciseType, restSeconds: Int): WorkoutTarget

data class WorkoutItem(val id: Long, val exercise: Exercise, val target: WorkoutTarget, val supersetWithNext: Boolean)
data class Workout(val id: Long, val name: String, val items: List<WorkoutItem>)
data class WorkoutSummary(
    val id: Long, val name: String, val exerciseCount: Int, val lastDoneDay: LocalDate?, val suggested: Boolean,
)

/** Blocos na ordem: um item sozinho ou um par de bi-set. */
fun blocksOf(items: List<WorkoutItem>): List<List<WorkoutItem>>
/** Mais antigo primeiro; nunca feitos antes de todos; empate pela ordem da lista; sem exercícios nunca é sugerido. */
fun suggestedWorkoutId(workouts: List<WorkoutSummary>): Long?

data class WorkoutTemplateItem(val exerciseKey: String, val sets: Int, val repsMin: Int?, val repsMax: Int?, val seconds: Int? = null)
data class WorkoutTemplateDay(val name: String, val items: List<WorkoutTemplateItem>)
data class WorkoutTemplate(val key: String, val name: String, val days: List<WorkoutTemplateDay>)
object WorkoutTemplates { val all: List<WorkoutTemplate> }

class WorkoutRepository(db: AppDatabase, clock: Clock, exercises: ExerciseRepository) {
    fun observeSummaries(): Flow<List<WorkoutSummary>>
    fun observeWorkout(id: Long): Flow<Workout?>
    suspend fun create(name: String): Long
    suspend fun createFromTemplate(template: WorkoutTemplate): List<Long>
    suspend fun rename(id: Long, name: String)
    suspend fun duplicate(id: Long): Long?          // nome "<nome> (cópia)", logo depois do original
    suspend fun delete(id: Long)
    suspend fun moveWorkout(id: Long, delta: Int)
    suspend fun addExercises(workoutId: Long, exerciseIds: List<Long>)  // no fim, na ordem recebida
    suspend fun updateTarget(itemId: Long, target: WorkoutTarget)
    suspend fun removeItem(itemId: Long)
    suspend fun moveBlock(itemId: Long, delta: Int) // move o bloco inteiro em blocos, não em itens
    suspend fun joinWithNext(itemId: Long): Boolean // false se é o último ou se um dos dois já está num par
    suspend fun split(itemId: Long)                 // vale para qualquer um dos dois do par
}
```

Modelos:
- **ABC** (`abc`), três treinos: "Treino A: peito e tríceps" = `supino_reto` 4×8–10, `supino_inclinado_halteres` 3×8–12, `crossover` 3×10–15, `triceps_pulley` 3×10–12, `triceps_testa` 3×10–12; "Treino B: costas e bíceps" = `puxada_frente` 4×8–10, `remada_curvada` 3×8–12, `remada_baixa` 3×10–12, `rosca_direta` 3×8–12, `rosca_martelo` 3×10–12; "Treino C: pernas e ombros" = `agachamento` 4×8–10, `leg_press` 3×10–12, `mesa_flexora` 3×10–12, `panturrilha_pe` 4×12–15, `desenvolvimento_halteres` 3×8–12, `elevacao_lateral` 3×12–15.
- **Corpo inteiro** (`corpo_inteiro`), um treino "Corpo inteiro" = `agachamento` 3×8–10, `supino_reto` 3×8–10, `remada_curvada` 3×8–10, `desenvolvimento_halteres` 3×10–12, `mesa_flexora` 3×10–12, `prancha` 3×30 s.

- [ ] **Step 1: testes que falham**
  - `WorkoutPlanTest`: `blocksOf_groupsPairs`; `blocksOf_trailingFlagOnLastItem_isIgnored`; `defaultTarget_perType` (os quatro valores de "Decisões"); `suggested_neverDoneFirst`; `suggested_oldestDone`; `suggested_tieUsesListOrder`; `suggested_emptyWorkoutIsSkipped`; `suggested_noWorkouts_isNull`.
  - `WorkoutRepositoryTest`: `create_goesToTheEnd`; `addExercises_keepsOrderAndUsesDefaults`; `addExercises_sameExerciseTwice_isAllowed`; `moveBlock_singleItemJumpsOverPair` (A, [B+C]: descer A → B, C, A, com o par intacto); `moveBlock_pairMovesTogether`; `moveBlock_beyondEdge_changesNothing`; `joinWithNext_last_returnsFalse`; `joinWithNext_nextAlreadyPaired_returnsFalse`; `split_fromSecondItem_breaksPair`; `removeItem_halfOfPair_breaksPairAndReindexes`; `duplicate_copiesItemsAndPairs` (o original não muda quando a cópia é editada); `delete_keepsFinishedSessions` (sessão feita continua, com `workoutId` nulo e nome igual); `createFromTemplate_abc_createsThreeEditableWorkouts`; `createFromTemplate_hiddenExercise_isUsedAndStaysHidden`; `summaries_lastDoneUsesOnlyFinishedSessions` (sessão com `endedAt` nulo não conta); `summaries_marksOnlyOneSuggested`.
  - `WorkoutTemplatesTest`: `everyTemplateExercise_existsInCatalog`; `everyTemplateItem_matchesExerciseType` (tempo tem `seconds`, os demais têm `repsMin <= repsMax`).
- [ ] **Step 2:** rodar essas três classes e ver falhar.
- [ ] **Step 3:** implementar. Toda mudança de ordem ou par regrava `position` de 0 em diante numa `db.withTransaction`.
- [ ] **Step 4:** `./gradlew assembleDebug testDebugUnitTest`. Esperado: BUILD SUCCESSFUL, 0 falhas.
- [ ] **Step 5:** commit `feat: add workout building, supersets, templates and suggestion`.

### Task 3: Componentes e ícones compartilhados

**Files:**
- Create: `ui/common/StepButton.kt`, `ui/common/NumberChip.kt`, `ui/common/SearchField.kt`, `ui/common/FilterPill.kt`, `ui/common/NumberStepper.kt`
- Modify: `feature/checkin/questions/NumberQuestion.kt`, `feature/brain/BrainScreen.kt`, `ui/common/EmptyState.kt`, `ui/icons/OrganizerIcons.kt`
- Test: `ui/common/NumberStepperTest.kt`, `ui/common/EmptyStateTest.kt`; os testes atuais de check-in e Cérebro passam sem edição

**Interfaces:**
- Produces:

```kotlin
@Composable fun StepButton(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true)
@Composable fun NumberChip(label: String, filled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier)
@Composable fun SearchField(query: String, onQueryChange: (String) -> Unit, placeholder: String, contentDescription: String, clearContentDescription: String, modifier: Modifier = Modifier, iconTestTag: String? = null)
@Composable fun FilterPill(/* assinatura atual, agora pública */)
/** Rótulo, −, valor em `numeric`, +. Cada toque anuncia "rótulo, valor" em região viva educada. */
@Composable fun NumberStepper(label: String, valueText: String, onDecrease: () -> Unit, onIncrease: () -> Unit, canDecrease: Boolean, canIncrease: Boolean, modifier: Modifier = Modifier, error: String? = null)
@Composable fun EmptyState(icon: ImageVector, message: String, modifier: Modifier = Modifier, action: @Composable (() -> Unit)? = null)
// OrganizerIcons: Dumbbell, Swap, Play, Stopwatch, Measure (grade 24, traço 1,75), também em OrganizerIcons.all
```

- [ ] **Step 1: testes que falham:** `NumberStepperTest`: `buttons_haveLabelInDescription` ("Diminuir Séries", "Aumentar Séries"), `disabledAtLimits`, `error_isShownAndAnnounced`, `targets_areAtLeast48dp`; `EmptyStateTest`: `action_isShownAndClickable`, `withoutAction_onlyMessage`.
- [ ] **Step 2:** rodar e ver falhar.
- [ ] **Step 3:** mover os componentes sem mudar aparência nem semântica (inclusive o `testTag` `brain_search_icon`) e criar `NumberStepper`, o slot de `EmptyState` e os ícones.
- [ ] **Step 4:** `./gradlew assembleDebug testDebugUnitTest`. Esperado: BUILD SUCCESSFUL, 0 falhas.
- [ ] **Step 5:** commit `refactor: share stepper, search, filter and empty state components`.

### Task 4: Telas de exercícios

**Files:**
- Create: `feature/training/exercises/ExerciseListScreen.kt`, `ExerciseListViewModel.kt`, `ExerciseEditorScreen.kt`, `ExerciseEditorViewModel.kt`, `feature/training/TrainingLabels.kt`
- Modify: `app/src/main/res/values/strings.xml`
- Test: `feature/training/exercises/ExerciseListViewModelTest.kt`, `ExerciseEditorViewModelTest.kt`, `ExerciseScreensTest.kt`

**Interfaces:**
- Consumes: `ExerciseRepository` (Task 1), `WorkoutRepository.addExercises` (Task 2), componentes da Task 3.
- Produces:

```kotlin
// TrainingLabels.kt: @StringRes de cada enum (Peito, Costas, Ombros, Bíceps, Tríceps, Quadríceps, Posterior,
// Glúteos, Panturrilha, Abdômen, Cardio; Carga e repetições, Peso do corpo, Tempo, Cardio; Barra, Halter, Máquina ou polia, Outro)
@get:StringRes val MuscleGroup.labelRes: Int
@get:StringRes val ExerciseType.labelRes: Int
@get:StringRes val Equipment.labelRes: Int

/** [pickForWorkoutId] nulo = biblioteca; preenchido = escolher vários e adicionar ao treino. */
@Composable fun ExerciseListScreen(container: AppContainer, pickForWorkoutId: Long?, onBack: () -> Unit, onEdit: (Long) -> Unit, onCreate: (name: String?) -> Unit)
@Composable fun ExerciseEditorScreen(id: Long?, prefillName: String?, container: AppContainer, onClose: () -> Unit)
```

Comportamento da lista (guia de UI, seção 2):
- Busca sem diferenciar acento nem caixa, combinada com a pílula de grupo ("Todos" e os 11 grupos). Agrupada por músculo com cabeçalho `heading()`, chaves estáveis.
- Linha: nome; apoio "Carga e repetições, Barra". Tocar abre o editor; no modo de escolha, marca (`Role.Checkbox`, estado lido).
- Modo de escolha: botão fixo embaixo, "Adicionar" desabilitado com nada marcado, "Adicionar 1 exercício", "Adicionar 3 exercícios". A ordem gravada é a de marcação. A marcação sobrevive a buscar, filtrar, criar um exercício e girar a tela.
- "Escondidos (N)" expansível no fim, só na biblioteca e só se N > 0, com "Mostrar de novo" em cada linha.
- Busca sem resultado: "Nenhum exercício com esse nome" e botão "Criar «texto»", que abre o editor com o nome preenchido.

Comportamento do editor:
- Ordem: nome, grupo, tipo, equipamento, passo de carga, anotação, descanso padrão. Equipamento só em `LOAD_REPS`; passo em `LOAD_REPS` e `BODYWEIGHT`.
- Passo com `NumberStepper` de 500 em 500 g, de 500 a 20.000 g. Trocar o equipamento atualiza o passo só se ele ainda estava no padrão do equipamento anterior. Descanso de 15 em 15 s, de 0 a 600.
- Nome vazio: "Dê um nome ao exercício" no campo, ao salvar. Tipo travado com histórico, com a frase "O tipo não muda porque este exercício já tem histórico".
- Pronto: "Esconder" ou "Mostrar de novo", sem confirmação, e fecha. Próprio: "Apagar", com o diálogo de confirmação dos outros editores (ver `ReminderEditorScreen`): "Ele sai dos treinos montados." e, com histórico, também "O histórico continua guardado."
- Sair com mudança não salva: mesmo tratamento dos outros editores.

- [ ] **Step 1: testes que falham**
  - `ExerciseListViewModelTest`: `search_ignoresAccentsAndCase` ("triceps" acha "Tríceps testa"); `filterAndSearch_combine`; `loading_isNotEmpty` (antes do banco responder, `loaded == false`); `pick_keepsSelectionAcrossFilters`; `pick_addsInSelectionOrder`; `pick_doubleTapAdd_addsOnce`; `hidden_onlyInLibraryMode`.
  - `ExerciseEditorViewModelTest`: `new_blankName_showsErrorAndDoesNotSave`; `equipmentChange_updatesUntouchedStep`; `equipmentChange_keepsCustomStep`; `typeWithHistory_isLocked`; `edit_keepsMedia`; `delete_own_callsRepository`; `hide_ready_closes`; `save_doubleTap_createsOne`.
  - `ExerciseScreensTest` (Robolectric, 360 dp, `fontScale` 2,0): `longName_wrapsAndActionsStayReachable` (nome de 60 caracteres); `emptySearch_offersCreateWithTypedName`; `muscleHeaders_areHeadings`; `row_isReadAsCheckboxWhenPicking`.
- [ ] **Step 2:** rodar as três classes e ver falhar.
- [ ] **Step 3:** implementar.
- [ ] **Step 4:** `./gradlew assembleDebug testDebugUnitTest`. Esperado: BUILD SUCCESSFUL, 0 falhas.
- [ ] **Step 5:** commit `feat: add exercise library, picker and editor screens`.

### Task 5: Tela de montar treino e modelos

**Files:**
- Create: `feature/training/builder/WorkoutBuilderScreen.kt`, `WorkoutBuilderViewModel.kt`, `WorkoutItemSheet.kt`, `WorkoutNameDialog.kt`, `WorkoutTemplatesScreen.kt`, `WorkoutTemplatesViewModel.kt`
- Modify: `strings.xml`
- Test: `feature/training/builder/WorkoutBuilderViewModelTest.kt`, `WorkoutBuilderScreenTest.kt`, `WorkoutTemplatesTest.kt`

**Interfaces:**
- Consumes: `WorkoutRepository`, `blocksOf`, `formatDuration` (Tasks 1 e 2), `NumberStepper`, `EmptyState` (Task 3), `PendingActionQueue`, `rememberUndoAnnouncer`, `rememberUndoWindow`.
- Produces:

```kotlin
@Composable fun WorkoutBuilderScreen(workoutId: Long, container: AppContainer, onBack: () -> Unit, onAddExercises: () -> Unit, onEditExercise: (Long) -> Unit)
@Composable fun WorkoutTemplatesScreen(container: AppContainer, onBack: () -> Unit, onCreated: () -> Unit)
@Composable fun WorkoutNameDialog(initial: String?, onDismiss: () -> Unit, onConfirm: (String) -> Unit)
fun targetSummary(target: WorkoutTarget, type: ExerciseType): String
```

`targetSummary`: "3 séries de 8 a 10, descanso 1min30"; mínimo igual ao máximo, "3 séries de 10, descanso 1min30"; "1 série de 20min, descanso 1min30"; com aquecimento, "2 de aquecimento, 3 séries de 8 a 10, descanso 1min30"; descanso 0, "3 séries de 8 a 10, sem descanso".

Comportamento (guia de UI, seção 3):
- Nome como `ScreenTitle` com botão de editar (abre `WorkoutNameDialog`; vazio: "Dê um nome ao treino"). Tudo é gravado na hora; não há botão Salvar na tela.
- Cartão por bloco: alça, nome, resumo, menu `More` com "Editar exercício", "Juntar com o próximo" ou "Separar", "Mover para cima", "Mover para baixo", "Tirar do treino". ↑/↓ de 48 dp ficam no cartão quando o nome cabe e só no menu quando a largura disponível é menor que 400 dp ou `fontScale` ≥ 1,3.
- Arrastar pela alça e `customActions` "Mover para cima" e "Mover para baixo"; depois de mover, anunciar "Supino reto, posição 2 de 6" (posição em blocos).
- Bi-set num cartão só, rótulo "Bi-set", divisor `line`; a alça move o par.
- Tocar abre `WorkoutItemSheet` (`ModalBottomSheet`, `skipPartiallyExpanded = true`, modelo `TaskEditorSheet`): séries 1 a 20, aquecimento 0 a 10, mínimo e máximo 1 a 100, tempo 5 a 7.200 s (passo 5 s; em cardio, 60 s), descanso 0 a 600 s (passo 15 s), botão "Salvar". Mínimo maior que máximo: "O mínimo não pode passar do máximo" no campo do mínimo, sem salvar. No primeiro do par, o descanso dá lugar a "No bi-set, o descanso vem depois do segundo exercício".
- "Tirar do treino": some na hora, com Desfazer; saída da tela e `ON_STOP` gravam (padrão `flushPending`).
- Vazio: "Adicione o primeiro exercício" com o botão "Adicionar exercícios"; com itens, o mesmo botão fica no fim da lista.
- Modelos: cartões ABC e Corpo inteiro com os treinos e os exercícios de cada um, e "Usar este modelo" 56 dp. Criar volta ao início do Treino. Um toque duplo cria uma vez.

- [ ] **Step 1: testes que falham**
  - `WorkoutBuilderViewModelTest`: `targetSummary_allShapes` (os cinco textos acima); `sheet_minAboveMax_showsErrorAndKeepsStored`; `remove_undo_restoresSamePosition`; `remove_flush_writes`; `remove_halfOfPair_undo_restoresPair`; `move_announcesBlockPosition`; `loading_isNotEmpty`; `deletedWorkout_closes`.
  - `WorkoutBuilderScreenTest`: `pair_isOneCardWithLabel`; `customActions_moveUpAndDown` (o primeiro não tem "Mover para cima"); `longName_at360dpAndFont2_keepsMenuReachable` (60 caracteres); `emptyState_opensPicker`; `lastItem_hasNoJoinAction`.
  - `WorkoutTemplatesTest`: `useTemplate_doubleTap_createsOnce`; `cards_listExercisesBeforeCreating`.
- [ ] **Step 2:** rodar as três classes e ver falhar.
- [ ] **Step 3:** implementar.
- [ ] **Step 4:** `./gradlew assembleDebug testDebugUnitTest`. Esperado: BUILD SUCCESSFUL, 0 falhas.
- [ ] **Step 5:** commit `feat: add workout builder and ready-made templates`.

### Task 6: Aba Treino, Ajustes no Hoje e screenshots

**Files:**
- Create: `feature/training/TrainingScreen.kt`, `feature/training/TrainingViewModel.kt`
- Modify: `ui/nav/AppNav.kt`, `feature/today/TodayScreen.kt`, `strings.xml`, `app/src/test/java/com/personalorganizer/screenshots/ReadmeScreenshots.kt`, `README.md`
- Test: `feature/training/TrainingScreenTest.kt`, `ui/nav/AppNavTest.kt`, `ui/nav/AdaptiveNavigationTest.kt`, `ui/nav/BottomBarLayoutTest.kt`, `feature/today/TodayScreenTest.kt`

**Interfaces:**
- Consumes: telas das Tasks 4 e 5; `SettingsScreen(container, onBack, onOpenCategories)`.
- Produces: rotas `TrainingRoute`, `ExercisesRoute`, `ExercisePickerRoute(workoutId: Long)`, `ExerciseEditorRoute(id: Long? = null, prefillName: String? = null)`, `WorkoutBuilderRoute(id: Long)`, `WorkoutTemplatesRoute`; `TodayScreen(…, onOpenSettings: () -> Unit)`; `@Composable fun TrainingScreen(container, onOpenWorkout: (Long) -> Unit, onOpenTemplates: () -> Unit, onOpenExercises: () -> Unit)`.

Comportamento:
- Abas: Hoje, Dias, Treino, Cérebro, Progresso. `SETTINGS` sai de `BottomTab`, de `showBottomBar` e de `selectedTab`; `SettingsRoute` vira tela empilhada, sem barra nem trilho, com `onBack = popBackStack`.
- Hoje: data e saudação numa coluna `weight(1f)` e `OrganizerIconButton` `Settings` 48 dp no topo direito, descrição "Ajustes", com o desenho alinhado à margem de 20 dp.
- Treino: título "Treino"; cartão do sugerido com selo "Sugerido" (`highlight`, texto em `contentColorOn(highlight)`); os demais em cartões; metadados "6 exercícios, último há 6 dias", "último hoje", "último ontem", "ainda não feito", "1 exercício", "sem exercícios". Tocar abre a montagem. Menu `More`: "Renomear", "Duplicar", "Mover para cima", "Mover para baixo", "Apagar" (Desfazer, "Treino apagado. O histórico continua guardado.").
- Depois dos treinos: "Montar treino" (contorno; pede o nome, cria e abre a montagem), "Usar um modelo" (contorno), e o `ListItemRow` "Exercícios".
- Primeiro uso: `EmptyState` com halter, "Monte seu primeiro treino ou comece por um modelo", "Usar um modelo" cheio e "Montar do zero" de contorno. O acesso a Exercícios continua visível.
- TalkBack: o cartão é um nó, "Treino B, sugerido, 6 exercícios, último há 6 dias".
- Com `fontScale` ≥ 1,3 o selo desce para linha própria.

- [ ] **Step 1: testes que falham**
  - `TrainingScreenTest`: `firstUse_offersTemplateAndScratch`; `loading_showsNeitherEmptyNorList`; `suggestedCard_isReadAsOneNode`; `metadata_allShapes`; `delete_undo_keepsWorkout`; `delete_leavingScreen_writes`; `createDialog_doubleTap_createsOne`; `font2_at360dp_noClipping`.
  - `AppNavTest`: `bottomBar_showsTrainingInsteadOfSettings`; `settings_opensFromTodayAndGoesBack`; `settings_hidesBottomBar`; `training_buildFlow_pickedExercisesAppearInWorkout` (criar, adicionar dois, voltar, os dois no treino); `picker_createExercise_returnsToPickerWithSelectionKept`; `tabSwitch_keepsTrainingStack`.
  - Ajustar os testes que citam a aba Ajustes, sem reduzir o que verificam.
- [ ] **Step 2:** rodar essas classes e ver falhar.
- [ ] **Step 3:** implementar.
- [ ] **Step 4:** acrescentar capturas `23-treino`, `24-treino-escuro`, `25-treino-fonte-grande`, `26-montar-treino`, `27-exercicios`, `28-editor-exercicio`, `29-montar-treino-fonte-grande`; rodar `./gradlew recordRoborazziDebug -Pscreenshots`, abrir cada PNG novo e os de Hoje e Ajustes, e corrigir o que estiver cortado, desalinhado ou sem contraste.
- [ ] **Step 5:** `./gradlew assembleDebug testDebugUnitTest`. Esperado: BUILD SUCCESSFUL, 0 falhas.
- [ ] **Step 6:** commit `feat: add the training tab and move settings to today`.

## Verificação final

- [ ] `./gradlew assembleDebug testDebugUnitTest` com 0 falhas e `./gradlew lintDebug` só com os 3 erros `UseAppTint` que já existiam.
- [ ] `git diff --stat` não toca em `app/schemas/`.
- [ ] Nenhum botão das telas novas leva a algo que ainda não existe.
- [ ] Revisão da branch inteira do plano num modelo diferente do que implementou.

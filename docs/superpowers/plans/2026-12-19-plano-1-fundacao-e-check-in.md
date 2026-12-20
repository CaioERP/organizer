# Plano 1 — Fundação e check-in — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Um app Android que instala, faz o onboarding (escolha de categorias), roda o check-in diário completo para os 6 tipos de resposta, calcula sequências e mostra tudo na tela Hoje.

**Architecture:** Um único módulo `app`, organizado por responsabilidade (`core`, `domain`, `data`, `feature`, `ui`). Regras de negócio (dia lógico, cumprimento, sequências) ficam em Kotlin puro, sem Android, e são testadas na JVM. Persistência com Room; configurações e respostas variáveis são guardadas como JSON (kotlinx.serialization), para o esquema não mudar quando os tipos evoluírem. Injeção de dependência manual (`AppContainer`): os widgets e receivers dos planos seguintes precisam do mesmo container fora de uma Activity.

**Tech Stack:** Kotlin, Jetpack Compose (Material 3), Navigation Compose, Room + KSP, DataStore Preferences, kotlinx.serialization, kotlinx.coroutines. Testes: JUnit4, kotlin.test, kotlinx-coroutines-test, Robolectric (Room e Compose UI na JVM).

**Spec:** `docs/superpowers/specs/2026-12-19-habit-tracker-design.md`

### Sequência de planos (este é o 1; revisada em 2026-12-20)
1. **Fundação e check-in** (este)
2. Lembretes (diário + resgate) e tela de Ajustes
3. Aba Dias, página do dia, Progresso, "Neste dia"
4. Cérebro A: notas com fotos, links, tarefas, tags, busca, captura rápida
5. Cérebro B: lembretes recorrentes, datas importantes, listas, ver e ler, acertos
6. Widgets
7. Atualizador, workflow de release, backup automático, modo escuro final, v1.0.0

## Global Constraints

- Android apenas; `minSdk = 26`; `compileSdk` e `targetSdk` = maior plataforma estável instalada pelo sdkmanager.
- `applicationId = "com.personalorganizer.app"`; build debug com `applicationIdSuffix = ".debug"` (spec 7).
- Pacote raiz do código: `com.personalorganizer`.
- UI só em pt-BR; todo texto visível em `res/values/strings.xml`.
- Nenhuma permissão `INTERNET` neste plano (spec 3: só atualizador e título de link usam rede).
- Dia lógico vira às **4h** (spec 5.3), constante `DAY_ROLLOVER_HOUR = 4`.
- Semana começa no **domingo** (spec 5.6).
- Janela para concluir check-in e marcar pausa: **hoje e até 3 dias atrás** (spec 5.5).
- Room com `exportSchema = true`, esquemas em `app/schemas/`. Antes da `v1.0.0` o esquema pode mudar livremente; `fallbackToDestructiveMigration` **não** é usado (mudar a versão do banco antes da v1 = desinstalar o app de teste).
- Fontes embutidas: Bricolage Grotesque (títulos), Atkinson Hyperlegible (texto).
- Versões de bibliotecas: a última estável no momento da Task 0, registradas em `gradle/libs.versions.toml`. Mínimos: Kotlin 2.1, AGP 8.7, Room 2.7, Navigation Compose 2.8 (rotas tipadas), Robolectric 4.14. KSP na versão que casa com o Kotlin escolhido.
- Commits pequenos, um por task no mínimo, mensagens em inglês no formato `feat:`/`test:`/`chore:`. Sem remote e sem push neste plano.

## Review Focus

1. **Vírgula decimal pt-BR**: digitar "1,5" num campo de número deve virar 1.5; texto vazio ou inválido não salva nada (Task 10).
2. **Check-in aberto atravessando a virada das 4h**: as respostas continuam indo para o dia em que o check-in foi aberto, não para o novo dia (Task 10).
3. **Categoria "3x por semana" criada no meio da semana**: a primeira semana parcial não pode contar como perdida (Task 3).
4. **Nenhuma categoria ativa no dia** (todas arquivadas ou nenhuma aplicável): a tela Hoje mostra "Nenhuma categoria para hoje" e não oferece check-in vazio (Task 11).
5. **Mudança de fuso/horário de verão**: o dia lógico usa o fuso atual do aparelho; numa transição de horário de verão o cálculo não pula nem repete dias (Task 1).

---

### Task 0: Ambiente e esqueleto do projeto

**Files:**
- Create: `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, `gradlew`, `gradlew.bat`, `gradle/wrapper/*`, `.gitignore`, `local.properties` (ignorado pelo git)
- Create: `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, `app/src/main/java/com/personalorganizer/App.kt`, `app/src/main/java/com/personalorganizer/MainActivity.kt`
- Test: `app/src/test/java/com/personalorganizer/SmokeTest.kt`

**Interfaces:**
- Produces: projeto que compila com `./gradlew assembleDebug testDebugUnitTest`; classe `App : Application`; `MainActivity : ComponentActivity` com `setContent {}` vazio.

- [ ] **Step 1: Instalar o Android SDK em caminho sem acento**

Baixar o "command line tools" do Android para Windows (dl.google.com), extrair em `C:\Android\Sdk\cmdline-tools\latest\`, e rodar `C:\Android\Sdk\cmdline-tools\latest\bin\sdkmanager.bat --sdk_root=C:\Android\Sdk "platform-tools" "platforms;android-<maior estável>" "build-tools;<maior estável>"`, aceitando as licenças (`--licenses`).
Expected: `C:\Android\Sdk\platforms\android-<N>` existe. Não alterar variáveis de ambiente do sistema; o projeto aponta para o SDK via `local.properties` (`sdk.dir=C\:\\Android\\Sdk`). Java 21 já está instalado (`JAVA_HOME` definido).

- [ ] **Step 2: Gerar o wrapper e os arquivos de build**

Gradle wrapper na última versão estável. Em `gradle.properties`: `android.useAndroidX=true`, `kotlin.code.style=official`, `org.gradle.jvmargs=-Xmx4g -Dfile.encoding=UTF-8`, **`android.overridePathCheck=true`** (o caminho do projeto tem "Usuário"). `jvmTarget = 17`, Compose pelo plugin `org.jetbrains.kotlin.plugin.compose`, plugin de serialization, KSP, plugin Room (`room { schemaDirectory("$projectDir/schemas") }`). `testOptions.unitTests.isIncludeAndroidResources = true` (Robolectric).
`.gitignore`: `build/`, `.gradle/`, `local.properties`, `*.jks`, `*.keystore`, `.idea/`, `captures/`.

- [ ] **Step 3: Escrever `SmokeTest` (`assertEquals(4, 2 + 2)`) e rodar**

Run: `./gradlew assembleDebug testDebugUnitTest`
Expected: `BUILD SUCCESSFUL`.
Se falhar com erro de caminho (aapt2 ou similar citando `Usu?rio`), parar e reportar: a correção é definir `GRADLE_USER_HOME=C:\Gradle` como variável de ambiente do usuário, o que precisa da aprovação dele.

- [ ] **Step 4: Iniciar o repositório e fazer o primeiro commit**

```bash
git init -b main
git add .
git commit -m "chore: android project skeleton"
```
Incluir `docs/` e `mockups/` no commit.

---

### Task 1: Dia lógico

**Files:**
- Create: `app/src/main/java/com/personalorganizer/core/time/LogicalDay.kt`
- Test: `app/src/test/java/com/personalorganizer/core/time/LogicalDayTest.kt`

**Interfaces:**
- Produces:
  - `const val DAY_ROLLOVER_HOUR = 4`
  - `class LogicalDay(private val clock: Clock, private val zone: () -> ZoneId = { ZoneId.systemDefault() })` com `fun today(): LocalDate`, `fun dayOf(instant: Instant): LocalDate`, `fun nextRollover(): Instant` (próximo 04:00 local; usado pelos planos 2 e 4).
  - `fun LocalDate.weekStart(): LocalDate` (domingo da semana do dia).
  - `fun LocalDate.isInCheckInWindow(today: LocalDate): Boolean` (= `this in today.minusDays(3)..today`).

- [ ] **Step 1: Testes**

```kotlin
// zona America/Sao_Paulo, clock fixo em cada caso
@Test fun at0130_belongsToPreviousDay() = assertEquals(LocalDate.of(2026,12,19), dayAt("2026-12-20T01:30"))
@Test fun at0359_belongsToPreviousDay() = assertEquals(LocalDate.of(2026,12,19), dayAt("2026-12-20T03:59"))
@Test fun at0400_isNewDay() = assertEquals(LocalDate.of(2026,12,20), dayAt("2026-12-20T04:00"))
@Test fun nextRollover_beforeFour_isSameCalendarDay() // 2026-12-20T01:30 -> 2026-12-20T04:00 local
@Test fun nextRollover_afterFour_isNextCalendarDay()  // 2026-12-19T21:30 -> 2026-12-20T04:00 local
@Test fun weekStart_isSunday() = assertEquals(LocalDate.of(2026,12,13), LocalDate.of(2026,12,19).weekStart())
@Test fun weekStart_ofSunday_isItself()
@Test fun window_includesTodayAndThreeDaysBack() // today 19: 16..19 true, 15 false, 20 false
// Review Focus 5 — America/New_York, 2026-03-08 (02:00 -> 03:00):
@Test fun dstStart_doesNotSkipOrRepeatDays() // 01:30 -> 03-07; 03:30 -> 03-07; 04:30 -> 03-08
```

- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*LogicalDayTest"` · Expected: FAIL (classe inexistente)
- [ ] **Step 3: Implementar** — `dayOf` = `instant.atZone(zone()).minusHours(4).toLocalDate()`.
- [ ] **Step 4: Rodar e ver passar** · Expected: PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: logical day with 4am rollover"`

---

### Task 2: Modelo de domínio e regra de "cumprido"

**Files:**
- Create: `app/src/main/java/com/personalorganizer/domain/model/Models.kt`
- Create: `app/src/main/java/com/personalorganizer/domain/habit/Fulfillment.kt`
- Test: `app/src/test/java/com/personalorganizer/domain/habit/FulfillmentTest.kt`, `app/src/test/java/com/personalorganizer/domain/model/CategoryTest.kt`

**Interfaces:**
- Produces (`LocalDate` serializado como `epochDay: Long` por um `LocalDateAsEpochDaySerializer` no mesmo arquivo):

```kotlin
enum class AnswerType { YES_NO, NUMBER, SCALE, TEXT, CHOICE, YES_DETAIL }
enum class GoalDirection { AT_LEAST, AT_MOST }

@Serializable sealed interface Frequency {
  @Serializable @SerialName("daily") data object Daily : Frequency
  @Serializable @SerialName("weekly") data class TimesPerWeek(val times: Int) : Frequency   // 1..7
  @Serializable @SerialName("days") data class SpecificDays(val isoDays: Set<Int>) : Frequency // 1=seg..7=dom
}

@Serializable sealed interface CategoryConfig {
  val type: AnswerType
  @Serializable @SerialName("yes_no") data object YesNo : CategoryConfig
  @Serializable @SerialName("number") data class Number(val unit: String, val goal: Double?, val direction: GoalDirection = GoalDirection.AT_LEAST, val quickSteps: List<Double> = emptyList()) : CategoryConfig
  @Serializable @SerialName("scale") data class Scale(val labels: List<String>) : CategoryConfig // exatamente 5, do nível 1 ao 5
  @Serializable @SerialName("text") data class Text(val maxChars: Int = 140) : CategoryConfig
  @Serializable @SerialName("choice") data class Choice(val options: List<String>) : CategoryConfig
  @Serializable @SerialName("yes_detail") data class YesDetail(val optionsLabel: String?, val options: List<String>, val numberLabel: String?, val numberUnit: String?, val numberChoices: List<Int>) : CategoryConfig
}

@Serializable sealed interface AnswerValue {
  @Serializable @SerialName("yes_no") data class YesNo(val yes: Boolean) : AnswerValue
  @Serializable @SerialName("number") data class Number(val value: Double) : AnswerValue
  @Serializable @SerialName("scale") data class Scale(val level: Int) : AnswerValue // 1..5
  @Serializable @SerialName("text") data class Text(val text: String) : AnswerValue
  @Serializable @SerialName("choice") data class Choice(val option: String) : AnswerValue
  @Serializable @SerialName("yes_detail") data class YesDetail(val yes: Boolean, val option: String?, val number: Int?) : AnswerValue
}

@Serializable data class HabitRule(val goal: Double?, val direction: GoalDirection?, val frequency: Frequency)
@Serializable data class DayRange(val start: LocalDate, val end: LocalDate?) // via LocalDateAsEpochDaySerializer; end inclusivo; null = aberto

data class Category(
  val id: Long, val catalogKey: String?, val name: String, val emoji: String, val colorIndex: Int,
  val prompt: String, val config: CategoryConfig, val frequency: Frequency, val sortOrder: Int,
  val createdDay: LocalDate, val archivedRanges: List<DayRange>,
) {
  val type: AnswerType get() = config.type
  val isArchived: Boolean         // último range com end == null
  val isHabit: Boolean            // YES_NO, NUMBER, YES_DETAIL
  fun rule(): HabitRule           // goal/direction de CategoryConfig.Number; null nos outros tipos
  fun appliesOn(day: LocalDate): Boolean
}
data class Answer(val value: AnswerValue?, val skipped: Boolean)
val appJson: Json // Json { ignoreUnknownKeys = true; classDiscriminator = "t" }
```
- `fun isFulfilled(type: AnswerType, answer: Answer?, rule: HabitRule): Boolean?` em `Fulfillment.kt` — `null` quando o tipo não tem sequência.

- [ ] **Step 1: Testes**

```kotlin
// FulfillmentTest
@Test fun yesNo_yes_isFulfilled()           // YES_NO + YesNo(true) -> true
@Test fun yesNo_no_isNotFulfilled()         // false
@Test fun skipped_isNotFulfilled()          // Answer(null, skipped = true) -> false
@Test fun missingAnswer_isNotFulfilled()    // answer = null -> false (tipo hábito)
@Test fun number_atLeast_reachesGoal()      // goal 2000 AT_LEAST: 2000 -> true, 1999 -> false
@Test fun number_atMost_staysUnder()        // goal 3 AT_MOST: 3 -> true, 3.5 -> false
@Test fun number_withoutGoal_anyValue()     // goal null: 0.0 -> true
@Test fun yesDetail_usesYes()               // YesDetail(true,"Caminhada",30) -> true; YesDetail(false,null,null) -> false
@Test fun scaleTextChoice_haveNoStreak()    // SCALE, TEXT, CHOICE -> null
// CategoryTest
@Test fun appliesOn_falseBeforeCreatedDay()
@Test fun appliesOn_falseInsideArchivedRange()      // range 10..12: dia 11 false, dia 13 true
@Test fun appliesOn_falseWhileOpenArchive()         // range (15, null): dia 20 false; isArchived == true
@Test fun appliesOn_specificDays_onlyThoseDays()    // isoDays {1,3,5}: 2026-12-14 (seg) true, 2026-12-15 (ter) false
@Test fun appliesOn_timesPerWeek_everyDay()
@Test fun json_roundTrip_allConfigsAndValues()      // encode/decode de cada subtipo com appJson
```

- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*FulfillmentTest" --tests "*CategoryTest"` · FAIL
- [ ] **Step 3: Implementar `Models.kt` e `Fulfillment.kt`**
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: domain model and fulfillment rules"`

---

### Task 3: Cálculo de sequências

**Files:**
- Create: `app/src/main/java/com/personalorganizer/domain/streak/StreakCalculator.kt`
- Test: `app/src/test/java/com/personalorganizer/domain/streak/StreakCalculatorTest.kt`

**Interfaces:**
- Consumes: `LocalDate.weekStart()` (Task 1).
- Produces:

```kotlin
enum class DayMark { DONE, MISSED, SKIP }   // SKIP = não aplicável, pausa ou hoje ainda pendente
enum class StreakUnit { DAYS, WEEKS }
data class Streak(val current: Int, val best: Int, val unit: StreakUnit, val weekDone: Int? = null, val weekTarget: Int? = null)
object StreakCalculator {
  fun days(from: LocalDate, today: LocalDate, mark: (LocalDate) -> DayMark): Streak
  fun weeks(from: LocalDate, today: LocalDate, doneDays: Set<LocalDate>, skipDays: Set<LocalDate>, targetForWeek: (weekStart: LocalDate) -> Int): Streak
}
```

Regras de `weeks` (spec 5.6), para cada semana de domingo a sábado entre `from.weekStart()` e `today.weekStart()`:
- dias aplicáveis da semana = dias `>= from` e fora de `skipDays` (na semana atual, contando também os dias que ainda faltam até sábado);
- meta efetiva = `min(targetForWeek(ws), diasAplicaveisDaSemana)`; se for 0, a semana é SKIP;
- semanas passadas: DONE se `feitos >= meta efetiva`, senão MISSED;
- semana atual: DONE se já bateu; MISSED se `feitos + dias restantes aplicáveis (hoje incluso se não feito) < meta efetiva`; senão SKIP;
- `weekDone`/`weekTarget` = feitos e meta efetiva da semana atual.

- [ ] **Step 1: Testes**

```kotlin
@Test fun days_countsConsecutiveDone()              // 5 DONE seguidos até ontem, hoje SKIP -> current 5, best 5
@Test fun days_missedResets()                       // D D M D D -> current 2, best 2
@Test fun days_skipNeitherBreaksNorCounts()         // D S D -> current 2
@Test fun days_todayPendingKeepsStreak()            // D D (hoje SKIP) -> current 2
@Test fun days_bestIsLongestRun()                   // D D D M D -> current 1, best 3
@Test fun weeks_countsConsecutiveWeeks()            // meta 3: semanas com 3, 4, 3 feitos -> current 3 (WEEKS)
@Test fun weeks_pastWeekBelowTargetBreaks()
@Test fun weeks_currentWeekStillPossible_isSkip()   // hoje terça, 1 feito, meta 3 -> não quebra; weekDone 1, weekTarget 3
@Test fun weeks_currentWeekImpossible_breaks()      // hoje sábado, 1 feito, meta 3 -> current 0
@Test fun weeks_pausedDaysReduceTarget()            // 5 dias de pausa na semana, meta 3 -> meta efetiva 2
// Review Focus 3:
@Test fun weeks_partialFirstWeek_doesNotBreak()     // from = sexta 2026-12-18, meta 3, feitos sex+sáb -> semana DONE (meta efetiva 2)
```

- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*StreakCalculatorTest"` · FAIL
- [ ] **Step 3: Implementar** (laço simples dia a dia / semana a semana; volumes pequenos)
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: streak calculator for daily and weekly habits"`

---

### Task 4: Catálogo de categorias prontas

**Files:**
- Create: `app/src/main/java/com/personalorganizer/data/catalog/Catalog.kt`
- Test: `app/src/test/java/com/personalorganizer/data/catalog/CatalogTest.kt`

**Interfaces:**
- Consumes: `CategoryConfig`, `Frequency` (Task 2).
- Produces: `enum class CatalogGroup(val label: String) { BODY("Corpo"), MIND("Mente"), ROUTINE("Rotina") }`; `data class CategoryTemplate(val key: String, val group: CatalogGroup, val name: String, val emoji: String, val colorIndex: Int, val prompt: String, val config: CategoryConfig, val frequency: Frequency = Frequency.Daily)`; `object Catalog { val all: List<CategoryTemplate>; val defaultSelection: Set<String>; fun byKey(key: String): CategoryTemplate? }`.

Valores (spec 5.4; prompts e passos rápidos são decisão deste plano). `colorIndex` aponta para `Palette.category` (Task 8): 0 laranja, 1 azul, 2 verde, 3 índigo, 4 rosa, 5 violeta, 6 amarelo, 7 verde-água.

| key | grupo | nome | emoji | cor | prompt | config |
|---|---|---|---|---|---|---|
| agua | BODY | Água | 💧 | 1 | Quanto de água você bebeu hoje? | Number("ml", 2000.0, AT_LEAST, [250.0, 500.0]) |
| exercicio | BODY | Exercício | 🏃 | 2 | Fez exercício hoje? | YesDetail("O quê?", [Caminhada, Corrida, Academia, Bike, Outro], "Quanto tempo?", "min", [15, 30, 45, 60]) |
| sono | BODY | Sono | 😴 | 3 | Quantas horas você dormiu? | Number("h", 7.0, AT_LEAST, []) |
| alimentacao | BODY | Alimentação | 🥗 | 2 | Comeu bem hoje? | YesNo |
| passos | BODY | Passos | 👣 | 7 | Quantos passos você deu hoje? | Number("passos", 8000.0, AT_LEAST, []) |
| sem_alcool | BODY | Sem álcool | 🚫 | 4 | Ficou sem álcool hoje? | YesNo |
| remedios | BODY | Remédios | 💊 | 4 | Tomou seus remédios? | YesNo |
| humor | MIND | Humor | 🙂 | 6 | Como você se sentiu hoje? | Scale([Péssimo, Ruim, Normal, Bem, Ótimo]) |
| energia | MIND | Energia | ⚡ | 6 | Como estava sua energia hoje? | Scale([Muito baixa, Baixa, Normal, Alta, Muito alta]) |
| meditacao | MIND | Meditação | 🧘 | 5 | Quantos minutos meditou? | Number("min", 10.0, AT_LEAST, [5.0, 10.0]) |
| leitura | MIND | Leitura | 📖 | 0 | Quantas páginas leu? | Number("páginas", 10.0, AT_LEAST, [5.0, 10.0]) |
| estudo | MIND | Estudo | 🎓 | 5 | Quantos minutos estudou? | Number("min", 30.0, AT_LEAST, [15.0, 30.0]) |
| gratidao | MIND | Gratidão | 🙏 | 6 | Pelo que você é grato hoje? | Text(140) |
| resumo | ROUTINE | Resumo do dia | ✎ | 3 | Resuma o dia em uma frase | Text(140) |
| acordar_cedo | ROUTINE | Acordar cedo | ⏰ | 0 | Acordou cedo hoje? | YesNo |
| tempo_tela | ROUTINE | Tempo de tela | 📱 | 4 | Quantas horas de tela hoje? | Number("h", 3.0, AT_MOST, [0.5, 1.0]) |
| ar_livre | ROUTINE | Ar livre | 🌳 | 2 | Passou um tempo ao ar livre? | YesNo |
| social | ROUTINE | Social | 👥 | 5 | Encontrou ou falou com alguém? | YesNo |
| gastos | ROUTINE | Gastos | 💸 | 7 | Gastou só com o necessário? | YesNo |

`defaultSelection = setOf("humor", "resumo", "agua", "exercicio")`. A ordem de `all` é a da tabela e é a ordem padrão no check-in.

- [ ] **Step 1: Testes** — `catalog_has19Templates`, `keysAreUnique`, `groupsHaveExpectedCounts` (BODY 7, MIND 6, ROUTINE 6), `agua_isMl2000AtLeastWithSteps` (`Number("ml", 2000.0, AT_LEAST, listOf(250.0, 500.0))`), `tempoTela_isAtMost3`, `humor_labelsInOrder`, `defaultSelection_existsInCatalog`.
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*CatalogTest"` · FAIL
- [ ] **Step 3: Implementar `Catalog.kt`**
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: predefined category catalog"`

---

### Task 5: Banco de dados (Room)

**Files:**
- Create em `app/src/main/java/com/personalorganizer/data/db/`: `Entities.kt`, `Converters.kt`, `Daos.kt`, `AppDatabase.kt`
- Test: `app/src/test/java/com/personalorganizer/data/db/DaoTest.kt` (Robolectric, banco em memória)

**Interfaces:**
- Produces:

```kotlin
@Entity(tableName = "categories", indices = [Index(value = ["catalogKey"], unique = true)])
data class CategoryEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val catalogKey: String?, val name: String, val emoji: String,
  val colorIndex: Int, val prompt: String, val type: AnswerType, val configJson: String, val frequencyJson: String,
  val sortOrder: Int, val createdEpochDay: Long, val archivedRangesJson: String)

@Entity(tableName = "entries", primaryKeys = ["epochDay", "categoryId"],
  foreignKeys = [ForeignKey(CategoryEntity::class, ["id"], ["categoryId"], onDelete = ForeignKey.CASCADE)], indices = [Index("categoryId")])
data class EntryEntity(val epochDay: Long, val categoryId: Long, val valueJson: String?, val skipped: Boolean, val ruleJson: String, val updatedAt: Long)

@Entity(tableName = "days") data class DayEntity(@PrimaryKey val epochDay: Long, val checkInCompletedAt: Long?, val paused: Boolean)
@Entity(tableName = "streak_records") data class StreakRecordEntity(@PrimaryKey val key: String, val best: Int)

interface CategoryDao { fun observeAll(): Flow<List<CategoryEntity>> /* por sortOrder */; suspend fun getAll(): List<CategoryEntity>; suspend fun getById(id: Long): CategoryEntity?; suspend fun getByKey(key: String): CategoryEntity?; suspend fun insert(e: CategoryEntity): Long; suspend fun update(vararg e: CategoryEntity) }
interface EntryDao { fun observeDay(epochDay: Long): Flow<List<EntryEntity>>; suspend fun getDay(epochDay: Long): List<EntryEntity>; suspend fun get(epochDay: Long, categoryId: Long): EntryEntity?; suspend fun getForCategory(categoryId: Long): List<EntryEntity>; fun observeAll(): Flow<List<EntryEntity>>; suspend fun upsert(e: EntryEntity) }
interface DayDao { fun observe(epochDay: Long): Flow<DayEntity?>; suspend fun get(epochDay: Long): DayEntity?; suspend fun getAll(): List<DayEntity>; fun observeAll(): Flow<List<DayEntity>>; suspend fun upsert(e: DayEntity) }
interface StreakRecordDao { suspend fun get(key: String): StreakRecordEntity?; suspend fun upsert(e: StreakRecordEntity) }

@Database(entities = [CategoryEntity::class, EntryEntity::class, DayEntity::class, StreakRecordEntity::class], version = 1, exportSchema = true)
abstract class AppDatabase : RoomDatabase() { abstract fun categories(): CategoryDao; abstract fun entries(): EntryDao; abstract fun days(): DayDao; abstract fun streakRecords(): StreakRecordDao
  companion object { fun build(context: Context): AppDatabase /* nome "organizer.db" */ } }
```
`Converters`: só `AnswerType` <-> String; o resto é JSON feito nos repositórios.

- [ ] **Step 1: Testes** — `insertAndObserveCategoriesOrderedBySortOrder`, `catalogKeyIsUnique` (segundo insert com a mesma key lança `SQLiteConstraintException`), `entryUpsertReplacesSameDayAndCategory`, `deletingCategoryCascadesEntries`, `dayUpsertAndGet`, `streakRecordUpsert`.
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*DaoTest"` · FAIL
- [ ] **Step 3: Implementar**; conferir que `app/schemas/com.personalorganizer.data.db.AppDatabase/1.json` foi gerado
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** (incluindo `app/schemas/`) — `git commit -m "feat: room database"`

---

### Task 6: Configurações e repositório de categorias

**Files:**
- Create: `app/src/main/java/com/personalorganizer/data/settings/SettingsRepository.kt`
- Create: `app/src/main/java/com/personalorganizer/data/repo/CategoryRepository.kt`
- Create: `app/src/main/java/com/personalorganizer/AppContainer.kt`; Modify: `App.kt` (cria o container)
- Test: `app/src/test/java/com/personalorganizer/data/repo/CategoryRepositoryTest.kt`, `app/src/test/java/com/personalorganizer/data/settings/SettingsRepositoryTest.kt`

**Interfaces:**
- Consumes: Tasks 1, 2, 4, 5.
- Produces:

```kotlin
enum class ThemeMode { SYSTEM, LIGHT, DARK }
data class Settings(val onboardingDone: Boolean, val firstDay: LocalDate?, val reminderTime: LocalTime, val reminderDays: Set<DayOfWeek>,
  val rescueEnabled: Boolean, val rescueTime: LocalTime, val theme: ThemeMode)
// padrões: false, null, 21:30, todos os dias, true, 22:30, SYSTEM
class SettingsRepository(dataStore: DataStore<Preferences>) { val settings: Flow<Settings>; suspend fun completeOnboarding(firstDay: LocalDate); suspend fun setReminder(time: LocalTime, days: Set<DayOfWeek>); suspend fun setRescue(enabled: Boolean, time: LocalTime); suspend fun setTheme(mode: ThemeMode) }

data class CategoryDraft(val name: String, val emoji: String, val colorIndex: Int, val prompt: String, val config: CategoryConfig, val frequency: Frequency)
class TypeChangeNotAllowed : IllegalArgumentException()
class CategoryRepository(db: AppDatabase, logicalDay: LogicalDay) {
  fun observeAll(): Flow<List<Category>>                       // inclui arquivadas
  fun observeForDay(day: LocalDate): Flow<List<Category>>      // appliesOn(day), por sortOrder
  suspend fun get(id: Long): Category?
  suspend fun activateFromCatalog(keys: Collection<String>)    // insere as que faltam (sortOrder no fim, na ordem do catálogo); desarquiva as arquivadas
  suspend fun create(draft: CategoryDraft): Long               // createdDay = hoje lógico; sortOrder no fim
  suspend fun update(id: Long, draft: CategoryDraft)           // lança TypeChangeNotAllowed se draft.config.type != atual
  suspend fun archive(id: Long)                                // abre DayRange(hoje, null)
  suspend fun unarchive(id: Long)                              // fecha o range aberto em ontem; se foi aberto hoje, remove o range
  suspend fun reorder(idsInOrder: List<Long>)
}
class AppContainer(context: Context) { val clock: Clock; val logicalDay: LogicalDay; val db: AppDatabase; val settings: SettingsRepository; val categories: CategoryRepository; val checkIns: CheckInRepository /* Task 7 */; val streaks: StreakRepository /* Task 7 */ }
```

- [ ] **Step 1: Testes** (Robolectric, banco em memória, `Clock.fixed` em 2026-12-19T12:00 São Paulo)
  - `activateFromCatalog_insertsInCatalogOrder` (keys {humor, agua} → ordem `[agua, humor]`, a do catálogo)
  - `activateFromCatalog_isIdempotent` (chamar 2x mantém 2 linhas)
  - `activateFromCatalog_unarchivesArchived`
  - `update_rejectsTypeChange` (`assertFailsWith<TypeChangeNotAllowed>`)
  - `update_keepsTypeAndChangesGoal`
  - `archive_hidesFromTodayButNotFromPastDays` (`observeForDay(hoje)` sem ela; `observeForDay(ontem)` com ela)
  - `archiveThenUnarchiveSameDay_leavesNoRange`
  - `reorder_changesForDayOrder`
  - Settings: `defaults` (21:30, 7 dias, resgate 22:30 ligado, SYSTEM, onboardingDone false), `completeOnboarding_setsFirstDay`
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*CategoryRepositoryTest" --tests "*SettingsRepositoryTest"` · FAIL
- [ ] **Step 3: Implementar**
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: settings and category repository"`

---

### Task 7: Repositórios de check-in e de sequências

**Files:**
- Create: `app/src/main/java/com/personalorganizer/data/repo/CheckInRepository.kt`, `app/src/main/java/com/personalorganizer/data/repo/StreakRepository.kt`
- Modify: `AppContainer.kt`
- Test: `app/src/test/java/com/personalorganizer/data/repo/CheckInRepositoryTest.kt`, `app/src/test/java/com/personalorganizer/data/repo/StreakRepositoryTest.kt`

**Interfaces:**
- Consumes: Tasks 1–6.
- Produces:

```kotlin
data class DayState(val day: LocalDate, val categories: List<Category>, val answers: Map<Long, Answer>, val completed: Boolean, val paused: Boolean) {
  val answeredCount: Int   // respondidas ou puladas, entre as categorias do dia
}
class OutsideCheckInWindow : IllegalStateException()
class CheckInRepository(db: AppDatabase, logicalDay: LogicalDay, categories: CategoryRepository, settings: SettingsRepository) {
  fun observeDay(day: LocalDate): Flow<DayState>
  suspend fun answer(day: LocalDate, categoryId: Long, value: AnswerValue)  // grava ruleJson = category.rule() atual; exige canEditAnswers(day)
  suspend fun skip(day: LocalDate, categoryId: Long)                         // valueJson = null, skipped = true
  suspend fun addToNumber(categoryId: Long, delta: Double)                   // dia lógico atual; soma ao valor existente (pulado conta como 0)
  suspend fun complete(day: LocalDate)                                       // exige day.isInCheckInWindow(hoje)
  suspend fun setPaused(day: LocalDate, paused: Boolean)                     // exige janela
  suspend fun canEditAnswers(day: LocalDate): Boolean                        // janela OU dia já concluído
  fun observeMissedDays(): Flow<List<LocalDate>>                             // hoje-3..hoje-1, não concluídos, não pausados, >= firstDay; mais recente primeiro
}
data class HabitStreak(val category: Category, val streak: Streak)
data class StreakSummary(val checkIn: Streak, val habits: List<HabitStreak>)  // habits: só isHabit e não arquivadas
class StreakRepository(db: AppDatabase, logicalDay: LogicalDay, categories: CategoryRepository, settings: SettingsRepository) {
  fun observeSummary(): Flow<StreakSummary>   // recalcula a cada mudança em entries, days ou categories
  suspend fun summary(): StreakSummary
}
```
Regras (spec 5.6):
- Check-in: `from = settings.firstDay`; DONE se concluído; SKIP se pausado ou (hoje e não concluído); senão MISSED.
- Hábito diário / dias específicos: `from = category.createdDay`; SKIP se `!appliesOn(d)` ou pausado; DONE se `isFulfilled(type, answer, regra do entry)`; SKIP se hoje e não cumprido; senão MISSED. A regra é o `ruleJson` do entry.
- Hábito semanal: `weeks(...)` com `doneDays` = dias cumpridos e `skipDays` = pausados + não aplicáveis; `targetForWeek` = `times` da regra do entry mais recente daquela semana, senão a frequência atual.
- Recorde: `best = max(calculado, streak_records[key])`, gravando quando o calculado for maior. Keys: `"checkin"`, `"cat:<id>"`.

- [ ] **Step 1: Testes** (Robolectric, clock fixo 2026-12-19T12:00, firstDay 2026-12-10)
  - CheckIn: `answer_snapshotsCurrentRule` (meta 2000 gravada; depois `update` para 2500; o entry antigo segue com 2000), `skip_marksSkipped`, `addToNumber_accumulates` (250 + 500 = 750), `addToNumber_afterSkip_startsFromZero`, `complete_outsideWindow_throws` (dia 15 → `OutsideCheckInWindow`), `complete_insideWindow_ok` (dia 16), `setPaused_outsideWindow_throws`, `canEditAnswers_oldCompletedDay_true`, `canEditAnswers_oldNeverCompleted_false`, `missedDays_listsUpToThreeBack` (16, 17, 18 sem check-in, 17 pausado → `[18, 16]`), `missedDays_respectsFirstDay`.
  - Streak: `checkIn_countsCompletedDays`, `checkIn_todayPending_doesNotBreak`, `checkIn_pausedDay_doesNotBreak`, `fillingMissedDay_restoresStreak` (completar o dia 18 depois recupera a sequência), `habit_goalChange_doesNotRewritePast` (dias com 2000 ml sob meta 2000 continuam cumpridos depois de a meta virar 2500), `habit_archivedDays_areSkipped`, `best_neverDecreases` (record 31 gravado; calculado 12 → best 31), `scaleCategory_notInHabits`.
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*CheckInRepositoryTest" --tests "*StreakRepositoryTest"` · FAIL
- [ ] **Step 3: Implementar**
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: check-in and streak repositories"`

---

### Task 8: Tema, fontes e navegação

**Files:**
- Create: `app/src/main/res/font/bricolage_grotesque.ttf`, `atkinson_hyperlegible_regular.ttf`, `atkinson_hyperlegible_bold.ttf` (do repositório `google/fonts`, pastas `ofl/bricolagegrotesque` e `ofl/atkinsonhyperlegible`; licença OFL em `app/src/main/assets/licenses/OFL.txt`)
- Create: `app/src/main/java/com/personalorganizer/ui/theme/Color.kt`, `Type.kt`, `Theme.kt`
- Create: `app/src/main/java/com/personalorganizer/ui/nav/AppNav.kt`, `app/src/main/java/com/personalorganizer/ui/common/Placeholder.kt`
- Modify: `MainActivity.kt`, `res/values/strings.xml`
- Test: `app/src/test/java/com/personalorganizer/ui/nav/AppNavTest.kt` (Compose + Robolectric)

**Interfaces:**
- Produces:
  - `object Palette { ink 0xFF24213D; soft 0xFF6F6B8A; line 0xFFE6E3F0; paper 0xFFFBFAFE; wash 0xFFF2F0F8; water 0xFF2F8FD8; move 0xFF2E9E6E; flame 0xFFF2772E; mood: List<Color> /* nível 1..5: 0xFF5B6194, 0xFF8C93C7, 0xFFD9D5E8, 0xFFFFD77A, 0xFFFFA94D */; category: List<Color> /* 0..7: 0xFFFFA94D, 0xFF2F8FD8, 0xFF2E9E6E, 0xFF5B6194, 0xFFE25D7C, 0xFF8C6FD6, 0xFFF2C94C, 0xFF4DB6AC */ }`
  - `@Composable fun OrganizerTheme(mode: ThemeMode, content: @Composable () -> Unit)` — esquema claro com as cores acima; esquema escuro provisório (fundo `0xFF17152B`, superfície `0xFF24213D`, texto `0xFFF2F0F8`; refinado no plano 5). Bricolage com `FontVariation.weight(700)` para títulos.
  - Rotas tipadas: `@Serializable object TodayRoute`, `DaysRoute`, `BrainRoute`, `ProgressRoute`, `OnboardingRoute`, `CategoriesRoute`; `@Serializable data class CategoryEditorRoute(val id: Long? = null)`; `@Serializable data class CheckInRoute(val epochDay: Long)`.
  - `@Composable fun AppNav(container: AppContainer)` — com `onboardingDone == false` começa em `OnboardingRoute`; senão barra inferior com Hoje, Dias, Cérebro, Progresso (Dias, Cérebro e Progresso mostram `Placeholder("Em breve")`).

- [ ] **Step 1: Testes** — `bottomBar_showsFourTabs` ("Hoje", "Dias", "Cérebro", "Progresso"), `startsAtOnboarding_whenNotDone`, `startsAtToday_whenDone`.
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*AppNavTest"` · FAIL
- [ ] **Step 3: Implementar**
- [ ] **Step 4: Rodar e ver passar** · PASS; `./gradlew assembleDebug` · BUILD SUCCESSFUL
- [ ] **Step 5: Commit** — `git commit -m "feat: theme, fonts and navigation shell"`

---

### Task 9: Onboarding

**Files:**
- Create: `app/src/main/java/com/personalorganizer/feature/onboarding/OnboardingViewModel.kt`, `OnboardingScreen.kt`
- Test: `app/src/test/java/com/personalorganizer/feature/onboarding/OnboardingViewModelTest.kt`, `OnboardingScreenTest.kt`

**Interfaces:**
- Consumes: `Catalog`, `CategoryRepository.activateFromCatalog`, `SettingsRepository.setReminder/completeOnboarding`, `LogicalDay.today()`.
- Produces: `class OnboardingViewModel(...) : ViewModel` com `state: StateFlow<OnboardingState>` (`step: Int /* 0..2 */, selected: Set<String>, reminderTime: LocalTime, reminderDays: Set<DayOfWeek>`), `fun toggle(key: String)`, `fun next()`, `fun back()`, `fun setReminder(time: LocalTime, days: Set<DayOfWeek>)`, `fun finish(onDone: () -> Unit)`. "+ Criar a minha" navega para `CategoryEditorRoute()` (Task 12) e volta ao onboarding.

Telas conforme `mockups/telas-v2.html` (passos 2 e 3). Textos: passo 1 "Vamos montar seu dia" / "Escolha o que acompanhar e quando quer ser lembrado. Leva um minuto." / "Começar a configurar"; passo 2 "O que você quer acompanhar?" / "Escolha quantas quiser. Dá pra mudar depois." / "+ Criar a minha" e "Continuar (N)" (desabilitado com N = 0); passo 3 "Quando te lembrar?" / "Uma notificação por dia, no horário que você escolher." / "Começar". No passo 3, em Android 13+, pedir `POST_NOTIFICATIONS` ao tocar "Começar" (negar não bloqueia). O agendamento real é do plano 2; aqui só se grava o horário.

- [ ] **Step 1: Testes** — VM: `startsWithDefaultSelection` (= `Catalog.defaultSelection`), `toggleRemovesAndAdds`, `finish_activatesSelectedAndCompletesOnboarding` (categorias inseridas, `onboardingDone` true, `firstDay` = hoje lógico, horário gravado). Tela: `continueDisabledWhenNothingSelected`, `continueShowsCount` ("Continuar (4)").
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*Onboarding*"` · FAIL
- [ ] **Step 3: Implementar**
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: onboarding"`

---

### Task 10: Fluxo de check-in

**Files:**
- Create: `app/src/main/java/com/personalorganizer/feature/checkin/CheckInViewModel.kt`, `CheckInScreen.kt`, `NumberInput.kt`
- Create em `app/src/main/java/com/personalorganizer/feature/checkin/questions/`: `YesNoQuestion.kt`, `NumberQuestion.kt`, `ScaleQuestion.kt`, `TextQuestion.kt`, `ChoiceQuestion.kt`, `YesDetailQuestion.kt`, `MoodFace.kt`
- Test: `app/src/test/java/com/personalorganizer/feature/checkin/CheckInViewModelTest.kt`, `NumberInputTest.kt`, `CheckInScreenTest.kt`

**Interfaces:**
- Consumes: `CheckInRepository` (Task 7), rota `CheckInRoute(epochDay)`.
- Produces:
  - `fun parseDecimalPtBr(input: String): Double?` — aceita "1,5", "1.5", "2000", espaços nas pontas; "", "abc", "1,2,3" → `null`.
  - `fun formatNumber(value: Double): String` — sem casas quando inteiro ("2000"), vírgula quando decimal ("1,5").
  - `class CheckInViewModel(day: LocalDate, repo: CheckInRepository) : ViewModel` com `state: StateFlow<CheckInUiState>`, `CheckInUiState(day: LocalDate, questions: List<Category>, index: Int, answers: Map<Long, Answer>, finished: Boolean)`; ações `answer(value: AnswerValue)`, `skip()`, `next()`, `back()`, `complete()`.

Comportamento (spec 5.5, mockups v1 e v2):
- `day` é fixado na criação do VM; nada no VM consulta o relógio (Review Focus 2).
- Índice inicial = primeira pergunta sem resposta e não pulada; se todas respondidas, 0.
- Escala: `answer` salva e avança sozinho. Outros tipos: `answer` salva; "Próximo" avança.
- "Pular" grava `skip` e avança.
- Na última pergunta o botão principal é "Concluir o dia" → `complete()` → `finished = true` → volta para Hoje.
- Topo: "✕" na primeira pergunta, "←" nas demais, barra segmentada e "N de M".
- Número: campo numérico + passos rápidos como botões "+250"; com meta, "Meta: 2000 ml" (AT_LEAST) ou "Máximo: 3 h" (AT_MOST). Valor vindo do widget aparece preenchido.
- Texto: contador "N / max"; colar texto maior trunca em `maxChars`.
- Escala: rostos (`MoodFace(level)`: círculo na cor `Palette.mood[level-1]`, boca com curvatura por nível) do nível 5 (topo) ao 1, com os rótulos da categoria; ajuda "Tocar numa opção já avança para a próxima".
- Sim + detalhe: "Sim" revela as sub-perguntas; "Não" grava `YesDetail(false, null, null)`.

- [ ] **Step 1: Testes**

```kotlin
// NumberInputTest (Review Focus 1)
@Test fun parsesCommaDecimal() = assertEquals(1.5, parseDecimalPtBr("1,5"))
@Test fun parsesDotDecimal() = assertEquals(1.5, parseDecimalPtBr("1.5"))
@Test fun rejectsEmptyAndGarbage() { assertNull(parseDecimalPtBr("")); assertNull(parseDecimalPtBr("abc")); assertNull(parseDecimalPtBr("1,2,3")) }
@Test fun formatsIntegerWithoutDecimals() = assertEquals("2000", formatNumber(2000.0))
@Test fun formatsDecimalWithComma() = assertEquals("1,5", formatNumber(1.5))
// CheckInViewModelTest (repo real sobre banco em memória)
@Test fun startsAtFirstUnanswered()
@Test fun scaleAnswer_autoAdvances()
@Test fun yesNoAnswer_doesNotAutoAdvance()
@Test fun skip_recordsAndAdvances()
@Test fun completeOnLastQuestion_marksDayCompleted()
@Test fun answersStayOnOpeningDay_afterRollover() // VM criado para 2026-12-19; relógio avança para 2026-12-20T05:00; answer() grava em 19
// CheckInScreenTest
@Test fun lastQuestion_showsConcluirODia()
@Test fun textQuestion_truncatesPastedTextAtLimit()   // colar 200 chars com limite 140 -> 140
@Test fun progressShowsNdeM()                        // "1 de 4"
```

- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*NumberInputTest" --tests "*CheckIn*"` · FAIL
- [ ] **Step 3: Implementar**
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: daily check-in flow"`

---

### Task 11: Tela Hoje

**Files:**
- Create: `app/src/main/java/com/personalorganizer/feature/today/TodayViewModel.kt`, `TodayScreen.kt`, `DateFormat.kt`
- Test: `app/src/test/java/com/personalorganizer/feature/today/TodayViewModelTest.kt`, `TodayScreenTest.kt`, `DateFormatTest.kt`

**Interfaces:**
- Consumes: `CheckInRepository.observeDay/observeMissedDays/setPaused`, `StreakRepository.observeSummary`, `LogicalDay`.
- Produces:
  - `fun formatLongDate(day: LocalDate): String` — "Sábado, 19 de dezembro". `fun formatWeekdayDate(day: LocalDate): String` — "quinta, 17 de dezembro".
  - `class TodayViewModel(...)` com `state: StateFlow<TodayUiState>`, `TodayUiState(today: LocalDate, day: DayState, missedDays: List<LocalDate>, streaks: StreakSummary)`; ação `setPaused(Boolean)`. O "hoje" é reavaliado quando o app volta ao primeiro plano (`ON_RESUME`).

Conteúdo (spec 5.10, só os itens deste plano; aviso de atualização, "Neste dia" e "Salvo hoje" vêm nos planos 3, 5 e 6), conforme `mockups/telas-v2.html`:
1. Data longa + engrenagem (abre `CategoriesRoute` até o plano 2 criar Ajustes). Título "Hoje".
2. Cartão do check-in: "Check-in do dia", "N de M", barra segmentada, botão "Preencher agora" (ou "Continuar" se N > 0); concluído: "Check-in feito" + "Editar". Dia pausado: "Hoje é dia de pausa" + "Desfazer pausa". Menu do cartão: "Marcar hoje como pausa".
3. Para cada dia em `missedDays`: "Você não preencheu <quinta, 17 de dezembro>" + "Preencher" (abre `CheckInRoute` daquele dia).
4. Chips de sequência: "🔥 N check-in" primeiro; depois hábitos com `current > 0` ou semanais ("2/3 semana"), por `current` decrescente.
5. Sem categorias para o dia: "Nenhuma categoria para hoje" + "Escolher categorias" (abre `CategoriesRoute`), sem botão de check-in (Review Focus 4).

- [ ] **Step 1: Testes** — `DateFormatTest`: `longDate_ptBr` ("Sábado, 19 de dezembro" para 2026-12-19), `weekdayDate_ptBr` ("quinta, 17 de dezembro" para 2026-12-17). VM: `progressReflectsAnswers`, `missedDaysExposed`, `pause_updatesState`. Tela: `showsPreencherAgora_whenNothingAnswered`, `showsCheckInFeito_whenCompleted`, `noCategories_showsEmptyStateAndNoCheckInButton`, `streakChips_checkInFirst`.
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*Today*" --tests "*DateFormatTest"` · FAIL
- [ ] **Step 3: Implementar**
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: today screen"`

---

### Task 12: Gerenciar e criar categorias

**Files:**
- Create: `app/src/main/java/com/personalorganizer/feature/categories/CategoriesScreen.kt`, `CategoriesViewModel.kt`, `CategoryEditorScreen.kt`, `CategoryEditorViewModel.kt`, `DraftValidation.kt`
- Test: `app/src/test/java/com/personalorganizer/feature/categories/DraftValidationTest.kt`, `CategoryEditorViewModelTest.kt`, `CategoriesScreenTest.kt`

**Interfaces:**
- Consumes: `CategoryRepository`, `Catalog`, `Palette.category`.
- Produces:
  - `sealed interface DraftError { data object NameRequired; data object ScaleNeedsFiveLabels; data object ChoiceNeedsTwoOptions; data object TimesPerWeekOutOfRange; data object NoDaysSelected; data object TextLimitOutOfRange }`
  - `fun validate(draft: CategoryDraft): List<DraftError>` — nome não vazio (após trim); escala com 5 rótulos não vazios; lista com ≥ 2 opções; `TimesPerWeek.times` em 1..7; `SpecificDays` com ≥ 1 dia; `Text.maxChars` em 20..500.
  - `CategoryEditorViewModel(id: Long?, repo: CategoryRepository)` — carrega para editar ou começa vazio; na edição o seletor de tipo fica bloqueado; `save()` só com `validate` vazio.
  - `CategoriesScreen`: seções "Ativas" (arrastar para reordenar; "Arquivar"), "Do catálogo" (templates não ativos, "Adicionar"), "Arquivadas" ("Restaurar"); botão "Nova categoria".

Editor conforme `mockups/telas-v2.html` ("Nova categoria"): nome, emoji (grade de 24 emojis fixos + o atual), cor (8 da paleta), tipo (6 cartões: "Sim ou não", "Número", "Escala 1 a 5", "Texto curto", "Lista de opções", "Sim + detalhe"), campos do tipo (Número: unidade, meta opcional, "Pelo menos"/"No máximo", passos rápidos; Escala: 5 rótulos, padrão Péssimo…Ótimo; Texto: limite; Lista: opções; Sim + detalhe: rótulo e opções, rótulo/unidade/opções numéricas), pergunta (padrão: nome + "?"), frequência ("Todo dia", "N vezes por semana", "Dias específicos").

- [ ] **Step 1: Testes** — Validation: um teste por `DraftError` e `validDraft_hasNoErrors`. Editor VM: `newCategory_savesWithCreate`, `edit_typeSelectorLocked` (trocar o tipo não tem efeito), `invalidDraft_doesNotSave`. Tela: `catalogSection_listsInactiveTemplates`, `archive_movesToArchivedSection`.
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*DraftValidationTest" --tests "*Categor*"` · FAIL
- [ ] **Step 3: Implementar**
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: manage and create categories"`

---

### Task 13: Verificação final do plano

- [ ] **Step 1:** `./gradlew clean assembleDebug testDebugUnitTest lintDebug` · Expected: BUILD SUCCESSFUL, nenhum teste falhando, lint sem erros (avisos ok).
- [ ] **Step 2:** Conferir que `app/schemas/.../1.json` está commitado e que nada sensível foi versionado: `git ls-files | grep -E "local.properties|\.jks|\.keystore"` deve sair vazio.
- [ ] **Step 3:** Se houver emulador ou aparelho (`C:\Android\Sdk\platform-tools\adb devices` lista algum), `./gradlew installDebug` e percorrer: onboarding → check-in completo → Hoje mostra "Check-in feito" e "🔥 1 check-in". Sem aparelho, registrar no resumo que a verificação foi só pelos testes na JVM.
- [ ] **Step 4: Commit** de ajustes — `git commit -m "chore: plan 1 verification fixes"`

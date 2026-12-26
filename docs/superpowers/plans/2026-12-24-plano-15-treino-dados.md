# Plano 15: Treino, etapa 1 (dados, migração, backup e recomeçar)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** o banco passa à versão 2 com as tabelas do treino, sem perder nada de quem já usa o app, e backup, restauração e "recomeçar" já sabem lidar com treino e mídias antes de existir qualquer tela.

**Architecture:** só acrescenta: oito tabelas novas, uma `Migration` 1→2 e duas pastas de mídia ao lado de `photos/`. O ZIP continua no formato 1, com entradas e contagens novas de valor padrão 0, então backups antigos seguem válidos. A restauração valida o banco pela versão dele e deixa o Room migrar ao abrir.

**Tech Stack:** Kotlin, Room 2.8.5 (journal TRUNCATE), DataStore, JUnit4 + Robolectric.

**Spec:** `docs/superpowers/specs/2026-12-24-treino-design.md` (seções 3, 5.2 e 6).

Este é o primeiro dos planos 15 a 20, um por etapa da seção 7 da spec. Os nomes e tipos daqui valem para todos.

## Global Constraints

- 100% offline: nenhuma dependência de rede nova. Nenhuma dependência nova neste plano.
- Nunca `fallbackToDestructiveMigration`. Nenhuma tabela atual muda.
- Backups da versão 1 continuam aceitos; de versão mais nova, recusados.
- O app nunca grava um backup que ele mesmo não consiga restaurar.
- Fotos do corpo e mídias **não** vão para o backup na nuvem do Android; vão na transferência entre aparelhos.
- Textos de tela em pt-BR em `strings.xml`. Commits em inglês (Conventional Commits), terminando com `Co-Authored-By: Claude Code <noreply@anthropic.com>`.
- Cada tarefa termina com `./gradlew assembleDebug testDebugUnitTest` passando. Referência antes do plano: 869 testes, 0 falhas.

## Review Focus

1. Backup da versão 1 com fotos de notas restaurado sobre um app que já tem treino: as notas voltam, e as mídias de treino atuais saem junto com o banco atual (Task 3).
2. Processo morto no meio da troca das pastas de mídia: o próximo início termina a troca sem perder a pasta atual (Task 3).
3. Backup em que um vídeo foi apagado entre a leitura do banco e a cópia: o arquivo gerado ainda restaura (Task 2).
4. "Recomeçar: registros" com treino montado que usa um exercício pronto escondido: o treino montado continua inteiro (Task 4).
5. Banco da versão 1 cheio de dados reais: contagens e conteúdo iguais depois da migração (Task 1).

## Decisões de dados (valem para os planos 15 a 20)

- Carga em **gramas** (`Int`), distância em **metros**, tempo em **segundos**, medidas em **gramas** (peso) ou **milímetros**. Nada de `Double` no banco.
- Uma coluna só para esconder e arquivar: `exercises.archivedAt`. Com `catalogKey` = exercício pronto escondido; sem `catalogKey` = exercício próprio apagado que tem histórico.
- `workout_session_exercises` copia nome, grupo e tipo do exercício: editar o exercício não reescreve o passado.
- Treino em andamento = `workout_sessions.endedAt IS NULL`. Série não confirmada = `workout_sets.confirmedAt IS NULL`.
- O estado do timer de descanso **não** vai para o banco (plano 17).

---

### Task 1: Tabelas do treino e migração 1→2

**Files:**
- Create: `app/src/main/java/com/personalorganizer/domain/workout/WorkoutModels.kt`, `app/src/main/java/com/personalorganizer/data/db/WorkoutEntities.kt`, `app/src/main/java/com/personalorganizer/data/db/Migrations.kt`
- Modify: `data/db/AppDatabase.kt`, `data/db/Converters.kt`
- Generated: `app/schemas/com.personalorganizer.data.db.AppDatabase/2.json` (commitar; `1.json` não muda)
- Test: `app/src/test/java/com/personalorganizer/data/db/MigrationTest.kt`, `app/src/test/java/com/personalorganizer/data/db/SchemaDatabases.kt`

**Interfaces:**
- Produces: as entidades e enums abaixo; `val MIGRATION_1_2: Migration`; `val ALL_MIGRATIONS: Array<Migration>`; em teste, `fun createDatabaseAtVersion(file: File, version: Int, fill: (SQLiteDatabase) -> Unit = {})`.

```kotlin
// domain/workout/WorkoutModels.kt
enum class MuscleGroup { CHEST, BACK, SHOULDERS, BICEPS, TRICEPS, QUADS, HAMSTRINGS, GLUTES, CALVES, ABS, CARDIO }
enum class ExerciseType { LOAD_REPS, BODYWEIGHT, TIME, CARDIO }
enum class Equipment { BARBELL, DUMBBELL, MACHINE, OTHER }
enum class ExerciseMediaKind { PHOTO, VIDEO, LINK }
enum class BodyMetric { WEIGHT, WAIST, ARM, CHEST, THIGH }

const val DEFAULT_REST_SECONDS = 90
const val DEFAULT_LOAD_STEP_GRAMS = 2_500
const val DUMBBELL_LOAD_STEP_GRAMS = 2_000

// data/db/WorkoutEntities.kt
@Entity(tableName = "exercises", indices = [Index("catalogKey", unique = true)])
data class ExerciseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val catalogKey: String?,
    val name: String,
    val muscle: MuscleGroup,
    val type: ExerciseType,
    val equipment: Equipment?,
    val loadStepGrams: Int,
    val note: String?,
    val defaultRestSeconds: Int,
    val mediaKind: ExerciseMediaKind?,
    /** Nome do arquivo em `exercise_media/` (PHOTO, VIDEO) ou a URL (LINK). */
    val mediaValue: String?,
    val archivedAt: Long?,
    val createdAt: Long,
)

@Entity(tableName = "workouts")
data class WorkoutEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val sortOrder: Int,
    val createdAt: Long,
)

@Entity(
    tableName = "workout_items",
    foreignKeys = [
        ForeignKey(WorkoutEntity::class, ["id"], ["workoutId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(ExerciseEntity::class, ["id"], ["exerciseId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("workoutId"), Index("exerciseId")],
)
data class WorkoutItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val workoutId: Long,
    val exerciseId: Long,
    val position: Int,
    /** Séries de trabalho, sem contar as de aquecimento. */
    val sets: Int,
    val warmupSets: Int,
    val targetRepsMin: Int?,
    val targetRepsMax: Int?,
    val targetSeconds: Int?,
    val restSeconds: Int,
    val supersetWithNext: Boolean,
)

@Entity(
    tableName = "workout_sessions",
    foreignKeys = [ForeignKey(WorkoutEntity::class, ["id"], ["workoutId"], onDelete = ForeignKey.SET_NULL)],
    indices = [Index("workoutId"), Index("epochDay"), Index("endedAt")],
)
data class WorkoutSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val workoutId: Long?,
    val name: String,
    val epochDay: Long,
    val startedAt: Long,
    val endedAt: Long?,
    val lastActivityAt: Long,
)

@Entity(
    tableName = "workout_session_exercises",
    foreignKeys = [
        ForeignKey(WorkoutSessionEntity::class, ["id"], ["sessionId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(ExerciseEntity::class, ["id"], ["exerciseId"], onDelete = ForeignKey.NO_ACTION),
    ],
    indices = [Index("sessionId"), Index("exerciseId")],
)
data class WorkoutSessionExerciseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val exerciseId: Long,
    val position: Int,
    val name: String,
    val muscle: MuscleGroup,
    val type: ExerciseType,
    val targetRepsMin: Int?,
    val targetRepsMax: Int?,
    val targetSeconds: Int?,
    val restSeconds: Int,
    val supersetWithNext: Boolean,
)

@Entity(
    tableName = "workout_sets",
    foreignKeys = [
        ForeignKey(WorkoutSessionExerciseEntity::class, ["id"], ["sessionExerciseId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("sessionExerciseId")],
)
data class WorkoutSetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionExerciseId: Long,
    val position: Int,
    val warmup: Boolean,
    val loadGrams: Int?,
    val reps: Int?,
    val seconds: Int?,
    val distanceMeters: Int?,
    /** Início do cronômetro do cardio, para ele sobreviver ao app fechado. */
    val stopwatchStartedAt: Long?,
    val confirmedAt: Long?,
)

@Entity(tableName = "body_measurements", indices = [Index("epochDay", "metric", unique = true)])
data class BodyMeasurementEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val epochDay: Long,
    val metric: BodyMetric,
    /** Gramas em WEIGHT; milímetros nas outras. */
    val value: Int,
)

@Entity(tableName = "progress_photos", indices = [Index("epochDay")])
data class ProgressPhotoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val epochDay: Long,
    val fileName: String,
    val createdAt: Long,
)
```

- [ ] **Step 1: Escrever `createDatabaseAtVersion`.** Lê `schemas/com.personalorganizer.data.db.AppDatabase/<version>.json`, executa o `createSql` de cada entidade e de seus índices (trocando `${TABLE_NAME}`), depois `setupQueries`, define `version` e chama `fill`. É o que dispensa o `room-testing`: o próprio Room valida o schema ao abrir depois da migração.
- [ ] **Step 2: Escrever os testes que falham** em `MigrationTest` (Robolectric, banco em arquivo, aberto com `Room.databaseBuilder(...).addMigrations(*ALL_MIGRATIONS)`):
  - `migratesVersion1KeepingEveryRow`: em `fill`, insere por SQL ao menos uma linha em **cada uma** das 17 tabelas do schema 1 (com acentos e emoji nos textos); guarda o conteúdo de todas por `SELECT * FROM t ORDER BY rowid`; depois de abrir pelo Room, o conteúdo de cada uma é idêntico e `PRAGMA foreign_key_check` volta vazio.
  - `migratedSchemaMatchesAFreshInstall`: as linhas `(type, name, sql)` de `sqlite_master` de um banco migrado e de um recém-criado são iguais, com espaços normalizados e fora `room_master_table`, `sqlite_%` e `android_metadata`.
  - `newTablesStartEmptyAndAcceptRows`: insere exercício → treino → item → treino feito → exercício do treino → série; apagar o treino montado deixa `workout_sessions.workoutId` nulo e mantém o resto; apagar o exercício com histórico lança `SQLiteConstraintException`.
- [ ] **Step 3: Rodar** `./gradlew testDebugUnitTest --tests "com.personalorganizer.data.db.MigrationTest"`. Esperado: falha de compilação (`ALL_MIGRATIONS` não existe).
- [ ] **Step 4: Implementar** enums, entidades, conversores (mesmo padrão `name`/`valueOf` dos atuais), `version = 2`, as oito entidades em `@Database` e `addMigrations(*ALL_MIGRATIONS)` em `AppDatabase.build`. O SQL da migração é o `createSql` do `2.json` gerado, copiado literalmente.
- [ ] **Step 5: Rodar** o mesmo comando. Esperado: PASS. `git diff --stat app/schemas` mostra só o `2.json` novo.
- [ ] **Step 6: Commit** `feat: add workout tables with an additive database migration`.

`BackupService` usa `BACKUP_DB_VERSION`, e um teste exige que bata com o banco. Nesta tarefa, suba a constante para 2 e troque `ROOM_IDENTITY_HASH` pelo mapa da Task 2, passo 3, para o projeto continuar verde; o resto da Task 2 fica para ela.

### Task 2: Backup aceita a versão 1 e leva as mídias

**Files:**
- Create: `app/src/main/java/com/personalorganizer/data/media/MediaDirs.kt`
- Modify: `data/backup/BackupArchive.kt`, `data/backup/BackupService.kt`, a tela e o ViewModel de backup em `feature/settings/`, `res/values/strings.xml`
- Test: `BackupArchiveTest.kt`, `BackupServiceTest.kt`, `RoomSchemaHashTest.kt`, `BackupTestSupport.kt`, e o teste da tela de backup existente

**Interfaces:**
- Consumes: `createDatabaseAtVersion`, `ALL_MIGRATIONS`.
- Produces:

```kotlin
// data/media/MediaDirs.kt
object MediaDirs {
    const val PHOTOS = "photos"
    const val EXERCISE_MEDIA = "exercise_media"
    const val PROGRESS_PHOTOS = "progress_photos"
    val ALL = listOf(PHOTOS, EXERCISE_MEDIA, PROGRESS_PHOTOS)
}

// BackupService.kt
internal const val BACKUP_DB_VERSION = 2
internal val ROOM_IDENTITY_HASHES: Map<Int, String> // 1 -> "c7936afa5d2727978903e09b7e2229fb", 2 -> hash do 2.json

// BackupArchive.kt
data class BackupManifest(/* campos atuais */ val exerciseMediaCount: Int = 0, val progressPhotoCount: Int = 0)
class BackupTooLargeException(val bytes: Long) : IOException()
fun write(
    out: OutputStream, manifest: BackupManifest, db: File, settings: File?, photos: List<File>,
    exerciseMedia: List<File> = emptyList(), progressPhotos: List<File> = emptyList(),
    maxTotalBytes: Long = MAX_TOTAL_BYTES, maxDbBytes: Long = MAX_DB_BYTES, maxFiles: Int = MAX_PHOTOS,
)
```

- [ ] **Step 1: Testes que falham.** Em `BackupArchiveTest`:
  - `roundTripsTheThreeMediaFolders`: escreve 1 arquivo em cada, extrai, confere bytes e as três contagens do manifesto.
  - `acceptsAManifestWithoutTheNewCounts`: ZIP só com `photoCount` → `Ok` com as contagens novas em 0.
  - `rejectsAWrongCountInAnyFolder`: contagem errada em cada uma das três → `Corrupted`.
  - `refusesToWriteWhatItCouldNotRestore`: soma acima de `maxTotalBytes`, banco acima de `maxDbBytes` ou arquivos (as três pastas somadas) acima de `maxFiles` → lança `BackupTooLargeException` e `out` recebeu 0 bytes. `extract` passa a contar o limite de arquivos também pela soma das três.
  - `aFileThatVanishesIsSkippedInEveryFolder`: arquivo listado e apagado antes da cópia → o ZIP extrai com `Ok`.
- [ ] **Step 2: Testes que falham** em `BackupServiceTest` e `RoomSchemaHashTest`:
  - `everyKnownVersionMatchesItsExportedSchema`: para cada par de `ROOM_IDENTITY_HASHES`, igual ao JSON exportado; as chaves são exatamente `1..BACKUP_DB_VERSION`.
  - `restoresAVersion1BackupEndToEnd`: banco feito com `createDatabaseAtVersion(file, 1)` com um hábito, um registro e uma nota com foto → `stageRestore` = `Ok` → `confirmStagedRestore` → fecha o banco → `PendingRestore.applyIfPresent` → abre pelo Room → os dados estão lá, a foto também, e `exercises` está vazia.
  - `rejectsAVersion1BackupWithTheVersion2Hash` (e o inverso) → `Corrupted`; `dbVersion = 3` → `NewerVersion`; manifesto e `user_version` diferentes entre si → `Corrupted`.
  - `exportsOnlyMediaTheDatabaseMentions`: PHOTO e VIDEO entram, LINK não vira arquivo, órfão fica de fora, foto de progresso entra.
  - `keepsFewerCopiesWhenThereAreVideos`: com um vídeo no backup ficam 2 cópias na pasta e 1 interna; sem vídeo, 5 e 3.
  - `reportsATooLargeBackupInsteadOfWritingIt`: o automático devolve `Failed` com `backup_error_too_large` e não deixa arquivo na pasta. O limite entra por parâmetro do construtor de `BackupService` (`maxTotalBytes: Long = BackupArchive.MAX_TOTAL_BYTES`).
- [ ] **Step 3: Implementar.** `writeZip` lê, na mesma transação da cópia do banco, `note_photos.fileName`, `exercises.mediaValue` com `mediaKind IN ('PHOTO','VIDEO')` e `progress_photos.fileName`, e devolve se havia vídeo, para a limpeza escolher quantas cópias guardar. `stageAndValidate` cria as três pastas no staging. `isAllowedEntry` aceita os prefixos `exercise_media/` e `progress_photos/` com a mesma validação de nome. `FORMAT` continua 1.
- [ ] **Step 4: Tela.** No cartão de backup em Ajustes, texto fixo `backup_privacy_note`: "O arquivo não é criptografado e inclui suas fotos, até as de progresso do corpo. Guarde em um lugar só seu." Exportação manual acima do limite mostra `backup_error_too_large`: "O backup passou de 2 GB e não poderia ser restaurado. Apague vídeos de exercícios ou fotos e tente de novo." `backup_export_now_desc` passa a "Salva tudo num arquivo ZIP: hábitos, notas, treinos, fotos e ajustes." Um teste de tela confere o aviso.
- [ ] **Step 5: Rodar** `./gradlew assembleDebug testDebugUnitTest`. Esperado: PASS.
- [ ] **Step 6: Commit** `feat: accept version 1 backups and include workout media`.

### Task 3: Restauração, transferência e compartilhamento das pastas novas

**Files:**
- Modify: `data/backup/PendingRestore.kt`, `res/xml/data_extraction_rules.xml`, `res/xml/file_paths.xml`
- Test: `PendingRestoreTest.kt`, `BackupRulesTest.kt`

**Interfaces:**
- Consumes: `MediaDirs.ALL`.
- Produces: `PendingRestore.applyIfPresent` com a mesma assinatura, trocando as três pastas.

- [ ] **Step 1: Testes que falham** em `PendingRestoreTest`:
  - `swapsTheThreeFolders`: as três pastas com arquivos antigos, staging com novos → só os novos ficam e não sobra `.bak`.
  - `aBackupWithoutWorkoutMediaLeavesThoseFoldersEmpty`: staging vindo de um backup da versão 1.
  - `resumesAfterDyingBetweenFolders`: `photos` já trocada (marca gravada), `exercise_media` no meio (só `.bak` existe), `progress_photos` intacta → termina com as três novas.
  - `aFailureKeepsTheCurrentFolders`: falha de cópia do banco → as três pastas atuais intactas.
  - `leftoverBackupsAreRemovedWhenThereIsNoStaging`: os três `.bak` saem.
- [ ] **Step 2: Testes que falham** em `BackupRulesTest`: `exercise_media/` e `progress_photos/` incluídos em `device-transfer`, ausentes de `cloud-backup` e de `backup_rules.xml`; `bothFormatsMatch` passa a esperar os três includes a mais.
- [ ] **Step 3: Implementar.** Cada pasta tem seu par `<dir>.bak` e sua marca no staging. `PHOTOS_DONE` e `photos.bak` mantêm os nomes atuais, para retomar uma restauração começada pela versão anterior do app. `file_paths.xml` ganha só `exercise_media/` (o vídeo pode abrir fora do app); fotos de progresso nunca saem dele.
- [ ] **Step 4: Rodar** `./gradlew assembleDebug testDebugUnitTest`. Esperado: PASS.
- [ ] **Step 5: Commit** `feat: restore and transfer workout media folders`.

### Task 4: Recomeçar do zero conhece o treino

**Files:**
- Modify: `data/reset/DataReset.kt`, `AppContainer.kt` (parâmetros), `res/values/strings.xml` (textos de confirmação dos dois modos)
- Test: `DataResetTest.kt` e os testes que citam os textos de confirmação

**Interfaces:**
- Produces: `DataReset(db, filesDir: File, settings, logicalDay, reminders, refreshWidgets, endWorkout: suspend () -> Unit = {})`. `endWorkout` é chamado antes de apagar, nos dois modos; o plano 17 liga nele o fim do timer e da notificação. `filesDir` substitui `photoStoreDir`.

- [ ] **Step 1: Testes que falham** em `DataResetTest`:
  - `recordsKeepsExercisesAndWorkouts`: exercício próprio com mídia, exercício pronto escondido (`archivedAt` e `catalogKey` preenchidos) usado em um treino montado, treino feito, medida e foto de progresso → sobram os dois exercícios, o treino com seus itens e o arquivo em `exercise_media/`; `workout_sessions`, `workout_session_exercises`, `workout_sets`, `body_measurements` e `progress_photos` vazias; pastas `photos/` e `progress_photos/` vazias; `PRAGMA foreign_key_check` vazio.
  - `recordsRemovesOwnArchivedExercises`: próprio arquivado, com histórico e vídeo → a linha e o arquivo saem.
  - `everythingClearsWorkoutsAndAllMedia`: tabelas novas e as três pastas vazias.
  - `endsTheWorkoutBeforeDeleting`: `endWorkout` é chamado uma vez em cada modo, com o treino em andamento ainda no banco; se ele lançar, o reset continua.
- [ ] **Step 2: Implementar.** Acrescentar `exercises`, `workouts` e `workout_items` a `KEPT_TABLES`. Na mesma transação, depois das exclusões, apagar `exercises` com `archivedAt IS NOT NULL AND catalogKey IS NULL`. Depois do commit, apagar de `exercise_media/` os arquivos que nenhuma linha cita.
- [ ] **Step 3: Textos.** `reset_mode_records`: "Só os registros, inclusive treinos feitos, medidas e fotos (mantém hábitos, exercícios, treinos montados e ajustes)". `reset_mode_everything`: "Tudo, inclusive treinos e exercícios (volta à configuração inicial)".
- [ ] **Step 4: Rodar** `./gradlew assembleDebug testDebugUnitTest`. Esperado: PASS.
- [ ] **Step 5: Commit** `feat: handle workout data when starting over`.

### Task 5: Restauração que falha não volta sozinha

Acrescentada depois da revisão da Task 3. Hoje, se aplicar o backup falha (ex.: sem espaço), o app abre com os dados antigos e tenta de novo a cada início; dias depois a tentativa pode dar certo e trocar tudo o que foi registrado nesse meio tempo.

**Files:**
- Modify: `data/backup/PendingRestore.kt`, `data/backup/BackupService.kt`, `PersonalOrganizerApp`/ponto que chama `applyIfPresent`, `feature/settings/BackupSection.kt`, `res/values/strings.xml`
- Test: `PendingRestoreTest.kt`, `BackupServiceTest.kt`, teste da seção de backup

- [ ] **Step 1: Testes que falham**
  - `aFailedRestoreIsNotRetriedOnTheNextStart`: a primeira aplicação falha antes da troca do banco e desfaz tudo; o segundo início, com espaço, mantém os dados atuais e a preparação não existe mais.
  - `aFailedRestoreWhoseRollbackFailedKeepsEverythingForTheNextStart`: se desfazer falhar, a preparação e os `.bak` ficam, e o próximo início termina de desfazer sem aplicar o backup.
  - `aProcessDeathInTheMiddleStillFinishesTheRestore`: morte do processo não é falha; o próximo início continua a restauração, como hoje.
  - `aFailedRestoreIsReportedOnce`: a falha fica registrada até a pessoa ver; a seção de backup mostra "A última restauração não foi concluída. Seus dados atuais foram mantidos. Escolha o arquivo de novo para tentar outra vez." com "Entendi", que apaga o registro.
  - `aLeftoverCommittingMarkDoesNotSkipTheNextRestore`: `COMMITTING` sobrando de uma restauração concluída cuja limpeza falhou não faz a próxima ser pulada.
  - `stagingAndDiscardingDoNotOverlap`: `stageRestore` e `discardStagedRestore` concorrentes rodam um de cada vez.
- [ ] **Step 2: Implementar.** Também: `fd.sync()` no arquivo temporário do banco antes de criar `COMMITTING`; `discard` apaga `COMMITTING` explicitamente e lança se a preparação continuar existindo; uma falha depois da troca do banco não pode fazer o próximo início apagar o `-journal` do banco novo.
- [ ] **Step 3: Rodar** `./gradlew assembleDebug testDebugUnitTest`. Esperado: PASS.
- [ ] **Step 4: Commit** `fix: never retry a failed restore behind the user's back`.

## Verificação final

- [ ] `./gradlew assembleDebug testDebugUnitTest lintDebug`: build e testes passam; no lint só os três erros `UseAppTint` que já existiam.
- [ ] `git status` limpo e `app/schemas/.../1.json` sem mudança desde `main`.

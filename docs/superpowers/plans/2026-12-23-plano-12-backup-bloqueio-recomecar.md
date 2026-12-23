# Plano 12: backup e restauração, bloqueio do app, "recomeçar do zero" e manutenção

> **Para agentes:** SUB-SKILL OBRIGATÓRIA: use superpowers:executing-plans para implementar a sua tarefa passo a passo. Cada agente recebe UMA tarefa (1, 2 ou 3). Leia o plano inteiro, mas mexa só nos arquivos da sua tarefa e nos arquivos compartilhados que ela lista.

**Objetivo:** permitir exportar e importar todos os dados para um arquivo, com backup semanal automático numa pasta escolhida; bloquear o app com digital ou PIN do aparelho; ter uma opção "recomeçar do zero" (apagar dados) ao atualizar o app e em Ajustes.

**Arquitetura:** o backup é um ZIP com a cópia crua do SQLite, as fotos e o DataStore `settings`. A restauração é preparada numa pasta de staging e aplicada no próximo início do processo, antes de o Room e o DataStore abrirem; o app reinicia sozinho. O bloqueio é um controlador em memória no `AppContainer` mais uma camada opaca sobre o `AppNav`, desbloqueada por `BiometricPrompt` (biometria fraca ou credencial do aparelho). O "recomeçar" é um `DataReset` que roda depois do download e da verificação do APK e antes da instalação, sempre precedido de uma cópia de segurança.

**Stack:** Kotlin, Compose M3, Room 2.8 (versão do banco 1, journal TRUNCATE), DataStore Preferences, Storage Access Framework, AlarmManager já existente (virada do dia), androidx.biometric (nova dependência; é offline).

**Spec:** pedido do usuário nesta conversa: "pode fazer o 4, 5 e o 1, eu queria ter uma opção ao atualizar o app pelo auto updater de 'reiniciar dias', algo como um delete all pra recomeçar, já que por enquanto estamos em fase de testes". Item 1 = backup/restauração + backup semanal; item 4 = bloqueio com digital/PIN; item 5 = manutenção (o orquestrador faz).

## Restrições globais

- Sem rede nova, sem analytics. Única dependência nova permitida: `androidx.biometric:biometric` (versão estável mais recente; mínimo 1.1.0). `androidx.documentfile` é permitida se a Tarefa 1 preferir a `DocumentsContract` puro.
- Banco continua na versão 1: **nenhuma mudança de schema** neste plano. Nunca `fallbackToDestructiveMigration`.
- Textos de UI em pt-BR, no tom do app (frases curtas, sem ponto de exclamação). Strings novas em `app/src/main/res/values/strings.xml`, **acrescentadas ao fim do arquivo** dentro de um bloco com um comentário `<!-- Plano 12: <tarefa> -->`. O `StringsCopyTest` precisa continuar passando.
- Alvos de toque ≥ 48 dp; use os componentes e tokens existentes (`Space`, `OrganizerIcons`, `SectionTitle`, `ListItemRow`, `MaterialTheme.shapes`).
- Commits em inglês, Conventional Commits. Rode `./gradlew assembleDebug testDebugUnitTest` antes de cada commit final; relate o número de testes.
- O token do GitHub (`datastore/secure.preferences_pb`) **nunca** entra no backup e nunca é apagado pelo reset.

## Arquivos compartilhados (conteúdo idêntico nas tarefas que os criam)

As Tarefas 1 e 3 criam estes dois arquivos com **exatamente** este conteúdo, para o merge não conflitar:

`app/src/main/java/com/personalorganizer/data/backup/SafetyBackup.kt`
```kotlin
package com.personalorganizer.data.backup

/** Faz uma cópia de segurança completa antes de uma operação destrutiva. Devolve true só se a cópia foi gravada. */
fun interface SafetyBackup {
    suspend fun create(): Boolean
}
```

`app/src/main/java/com/personalorganizer/core/ProcessRestarter.kt`
```kotlin
package com.personalorganizer.core

import android.app.Activity
import android.content.Intent

/** Reabre o app do zero (processo novo), para Room e DataStore relerem os arquivos. */
object ProcessRestarter {
    fun restart(activity: Activity) {
        val launch = activity.packageManager.getLaunchIntentForPackage(activity.packageName) ?: return
        val component = launch.component ?: return
        activity.startActivity(Intent.makeRestartActivityTask(component))
        activity.finishAffinity()
        Runtime.getRuntime().exit(0)
    }
}
```

`AppContainer.kt`, `SettingsScreen.kt`, `strings.xml` e `README.md` são tocados por mais de uma tarefa: faça mudanças pequenas e localizadas; o orquestrador resolve os conflitos ao integrar.

## Foco da revisão

1. Restaurar um ZIP malicioso ou corrompido (entrada `../x`, `photos/../../databases/x`, sem `manifest.json`, banco truncado, `dbVersion` maior que a do app): recusar com mensagem clara e **não tocar** nos dados atuais.
2. Apagar dados quando a cópia de segurança falha (pasta sem permissão, disco cheio): o reset precisa abortar sem apagar nada.
3. Bloqueio ativo e o aparelho perde o bloqueio de tela (o usuário removeu o PIN): o app não pode ficar preso numa tela trancada.
4. Girar a tela ou abrir o seletor de arquivos/permissão do sistema com o bloqueio ativo: não pode pedir a digital de novo a cada volta de menos de 1 minuto.
5. Backup semanal com a permissão da pasta revogada: não pode travar a virada do dia; mostra o erro em Ajustes.

---

### Tarefa 1: backup, restauração e backup semanal

**Arquivos:**
- Criar: `data/backup/SafetyBackup.kt` (conteúdo acima), `core/ProcessRestarter.kt` (conteúdo acima)
- Criar: `data/backup/BackupArchive.kt` (formato do ZIP, escrita e validação, JVM puro onde der)
- Criar: `data/backup/BackupService.kt` (export, staging da restauração, backup automático, implementa `SafetyBackup`)
- Criar: `data/backup/PendingRestore.kt` (aplica a restauração no início do processo)
- Criar: `data/backup/BackupPreferences.kt` (DataStore próprio `backup`, **fora** do backup)
- Criar: `feature/settings/BackupSection.kt` (UI)
- Modificar: `App.kt`, `AppContainer.kt`, `widget/RolloverReceiver.kt`, `feature/settings/SettingsScreen.kt`, `strings.xml`, `README.md`
- Testes: `app/src/test/java/com/personalorganizer/data/backup/BackupArchiveTest.kt`, `BackupServiceTest.kt`, `PendingRestoreTest.kt`, `AutoBackupPolicyTest.kt`

(Caminhos de código relativos a `app/src/main/java/com/personalorganizer/`.)

**Interfaces:**
- Produz: `class BackupService(...) : SafetyBackup` exposto como `AppContainer.backups`.
  - `suspend fun exportTo(out: OutputStream)`: escreve o ZIP completo.
  - `suspend fun stageRestore(input: InputStream): RestoreCheck`: valida e copia para staging; não toca nos dados atuais.
  - `suspend fun runAutoBackupIfDue(): AutoBackupResult` (`Skipped`, `Done(fileName)`, `Failed(reason)`).
  - `override suspend fun create(): Boolean`: grava na pasta escolhida se houver uma com permissão; se não houver, grava em `filesDir/backups/`, mantendo só as 3 mais recentes. Nunca lança exceção (devolve false).
  - `fun latestInternalBackup(): File?` e `suspend fun stageRestore(file: File): RestoreCheck`, para restaurar a cópia interna pela UI.
- `sealed interface RestoreCheck { data class Ok(val createdAt: Instant, val appVersion: String) ; data object NotABackup ; data object NewerVersion ; data object Corrupted }`
- `object PendingRestore { fun applyIfPresent(filesDir: File, databaseFile: File) }`

**Formato do ZIP** (`organizer-backup-AAAA-MM-DD-HHmm.zip`):
- `manifest.json`: `{"format":1,"appVersion":"0.9.1","dbVersion":1,"createdAt":"2026-12-23T21:30:00Z","photoCount":3}` (kotlinx.serialization, `appJson`).
- `organizer.db`: cópia crua de `getDatabasePath("organizer.db")`, feita dentro de `db.runInTransaction { }` (em journal TRUNCATE isso segura o lock e garante um arquivo consistente).
- `photos/<nome>`: cada arquivo de `filesDir/photos` (só arquivos regulares, sem subpastas, sem os `import_*.tmp`).
- `datastore/settings.preferences_pb`: se existir. **Nunca** `secure.preferences_pb` nem `backup.preferences_pb`.

**Validação (`stageRestore`)**, nesta ordem, gravando em `filesDir/restore_pending/` (apague a pasta antes de começar):
1. Aceite só as entradas `manifest.json`, `organizer.db`, `datastore/settings.preferences_pb` e `photos/<nome>`, onde `<nome>` não contém `/`, `\` nem `..` e não começa com `.`. Qualquer outra entrada → `NotABackup`. Limite: banco ≤ 200 MB, total ≤ 2 GB.
2. Sem `manifest.json` ou sem `organizer.db`, ou `format != 1` → `NotABackup`.
3. `dbVersion` do manifest **e** `PRAGMA user_version` do banco em staging maiores que `AppDatabase` (1) → `NewerVersion`.
4. Abra o banco em staging com `SQLiteDatabase.openDatabase(path, null, OPEN_READONLY)`. Se o cabeçalho não começar com `SQLite format 3\u0000`, se `PRAGMA quick_check` não der `ok` ou se faltar a tabela `room_master_table` → `Corrupted`.
5. Só então grave o marcador `restore_pending/READY` (por último). Qualquer falha apaga a pasta de staging.

**Aplicação (`PendingRestore.applyIfPresent`)**, chamada na primeira linha útil de `App.onCreate`, **antes** de `AppContainer(this)`:
- Sem `READY`: apague `restore_pending/` e saia.
- Com `READY`: apague `organizer.db`, `organizer.db-journal`, `-wal` e `-shm`; mova o banco do staging; troque `filesDir/photos` pelo `photos/` do staging (a pasta pode não existir); troque `filesDir/datastore/settings.preferences_pb` se veio no ZIP (se não veio, mantenha o atual); apague o staging. Tudo dentro de try/catch com `Log.e`: uma falha não pode impedir o app de abrir.
- O `App.onCreate` já reagenda os alarmes e atualiza os widgets depois de criar o container; confirme que isso cobre o banco restaurado.

**Backup semanal:**
- `BackupPreferences` (DataStore `backup`): `treeUri: String?`, `autoEnabled: Boolean` (padrão false), `lastAutoBackupAt: Long?`, `lastAutoBackupError: String?`.
- Função pura `isAutoBackupDue(lastAt: Long?, now: Long): Boolean`, que dá true com `lastAt == null` ou `now - lastAt >= 7 dias`.
- Função pura `backupsToDelete(names: List<String>, keep: Int = 5): List<String>`: só considera nomes no padrão `organizer-backup-*.zip`; mantém os `keep` mais novos pela ordem do nome.
- `runAutoBackupIfDue()` roda em `App.onCreate` (no `appScope`) e no `RolloverReceiver`, depois do reagendamento e dentro de try/catch próprio. Grava na pasta via `DocumentsContract.createDocument(..., "application/zip", nome)`. Se a permissão sumiu (não está em `contentResolver.persistedUriPermissions`), grave `lastAutoBackupError` e devolva `Failed`.

**UI (`BackupSection`)**, nova seção "Backup" em Ajustes, entre "Aparência" e "Atualizações":
- "Exportar agora" → `ActivityResultContracts.CreateDocument("application/zip")` com o nome padrão; snackbar ou texto "Backup salvo" / "Não deu para salvar o backup".
- "Restaurar de um arquivo" → `OpenDocument(arrayOf("application/zip", "application/octet-stream"))` → `stageRestore` → diálogo de confirmação: "Restaurar o backup de {data}? Tudo o que está no app agora será substituído." Botões "Cancelar" / "Restaurar e reabrir". Ao confirmar: `ProcessRestarter.restart(activity)`. Se a validação falhar: "Este arquivo não é um backup do Organizer" / "Backup de uma versão mais nova. Atualize o app primeiro." / "O backup está corrompido".
- "Backup automático semanal" (switch). Ao ligar sem pasta, abre `OpenDocumentTree` e chama `takePersistableUriPermission` (leitura e escrita). Abaixo, "Pasta: {nome}" (toque para trocar) e "Último backup: {dd/MM HH:mm}" ou o erro "Sem acesso à pasta. Escolha de novo."
- Se `latestInternalBackup()` existir: "Restaurar a cópia feita antes de apagar ({data})", com o mesmo diálogo.

- [ ] **Passo 1: testes que falham.** `BackupArchiveTest` (JVM): ida e volta de um ZIP montado em memória; recusa `../x`, `photos/../a`, `photos/.hidden`, entrada desconhecida, ZIP sem manifest, `format: 2`. `AutoBackupPolicyTest`: `isAutoBackupDue(null, t) == true`; 6 dias e 23 h → false; 7 dias → true; `backupsToDelete` com 7 nomes válidos e 1 estranho devolve os 2 mais antigos válidos. `BackupServiceTest` (Robolectric, banco Room em arquivo): insere uma categoria, um check-in, uma nota com foto e o nome do usuário; exporta; apaga tudo; `stageRestore` dá `Ok`; `PendingRestore.applyIfPresent`; reabre o banco e confere os dados, a foto e o nome. `PendingRestoreTest`: staging sem `READY` é descartado e os dados atuais ficam intactos; `dbVersion: 2` dá `NewerVersion` e não cria `READY`; banco com bytes aleatórios dá `Corrupted`; `create()` com pasta sem permissão cai em `filesDir/backups/` e mantém só 3.
- [ ] **Passo 2:** rode `./gradlew testDebugUnitTest --tests "com.personalorganizer.data.backup.*"` e confirme que FALHAM.
- [ ] **Passo 3:** implemente `BackupArchive`, `BackupService`, `PendingRestore`, `BackupPreferences` e o wiring em `AppContainer` (`val backups`), `App.onCreate` e `RolloverReceiver`.
- [ ] **Passo 4:** rode os testes do pacote e confirme que passam.
- [ ] **Passo 5:** implemente `BackupSection` e encaixe em `SettingsScreen`. Acrescente ao `README.md` uma linha sobre backup/restauração.
- [ ] **Passo 6:** `./gradlew assembleDebug testDebugUnitTest`, tudo verde. Commits: `feat: export and restore all data as a zip backup` e `feat: weekly automatic backup to a chosen folder`.

---

### Tarefa 2: bloqueio com digital ou PIN do aparelho

**Arquivos:**
- Criar: `core/lock/AppLockController.kt` (lógica pura), `core/lock/LockPreferences.kt` (chave `app_lock_enabled` no DataStore `settings` já existente; recebe a mesma instância `DataStore<Preferences>` do container), `core/lock/BiometricGate.kt` (envolve `BiometricManager`/`BiometricPrompt`), `ui/lock/LockScreen.kt`, `feature/settings/PrivacySection.kt`
- Modificar: `gradle/libs.versions.toml`, `app/build.gradle.kts` (biometric), `MainActivity.kt` (passa a estender `androidx.fragment.app.FragmentActivity`), `AppContainer.kt`, `SettingsScreen.kt`, `strings.xml`, `README.md`
- Testes: `app/src/test/java/com/personalorganizer/core/lock/AppLockControllerTest.kt`, `LockPreferencesTest.kt`, screenshot da `LockScreen` em `screenshots/` seguindo o padrão existente (gravada só com `-Pscreenshots`)

**Interfaces:**
- `class AppLockController(private val elapsedRealtime: () -> Long, private val timeoutMs: Long = 60_000)`
  - `val locked: StateFlow<Boolean>`
  - `fun onEnabledLoaded(enabled: Boolean)`: no primeiro carregamento com `enabled`, trava. Desligar destrava.
  - `fun onStop()`: guarda o instante. `fun onStart()`: trava se estiver habilitado e `agora - instante >= timeoutMs`.
  - `fun unlock()`
- `AppContainer.appLock: AppLockController` (vive no processo, então sobrevive a rotação) e `AppContainer.lockPreferences: LockPreferences` (`val enabled: Flow<Boolean>`, `suspend fun setEnabled(Boolean)`).
- `BiometricGate`: `fun availability(context): LockAvailability` (`Available`, `NoDeviceLock`, `Unsupported`) via `BiometricManager.canAuthenticate(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)`; `fun authenticate(activity: FragmentActivity, onSuccess: () -> Unit, onCancel: () -> Unit)`.

**Comportamento:**
- Desligado por padrão. Em Ajustes, nova seção "Privacidade" logo antes de "Backup" (ou antes de "Atualizações", se a seção Backup não existir no seu worktree) com o switch "Bloquear o app" e o subtítulo "Pede a digital ou o PIN do aparelho ao abrir. Widgets e notificações continuam mostrando o conteúdo."
- Ligar exige uma autenticação bem-sucedida antes de salvar. Com `NoDeviceLock`/`Unsupported`, o switch fica desabilitado com o texto "Configure um bloqueio de tela no Android para usar."
- Com o bloqueio ativo: `MainActivity` sobrepõe `LockScreen` (opaca, `MaterialTheme.colorScheme.background`) ao `AppNav`, sem descompor o `AppNav` (o estado da navegação se mantém). A `LockScreen` mostra o ícone do app, "Organizer bloqueado" e o botão "Desbloquear", e abre o prompt sozinha quando aparece. Cancelar mantém a tela com o botão.
- Enquanto a preferência ainda não carregou, mostre só o fundo (nada do conteúdo).
- Se na hora de desbloquear `availability` não for `Available` (o PIN do aparelho foi removido), destrave e desligue a preferência: o usuário não pode ficar preso.
- API 33+: `setRecentsScreenshotEnabled(!enabled)`, para a miniatura em "recentes" não mostrar o conteúdo. Sem `FLAG_SECURE` (capturas de tela continuam permitidas).
- `onStart`/`onStop` vêm do ciclo de vida da `MainActivity`. Abrir o seletor de arquivos ou a tela de permissão e voltar em menos de 1 minuto não trava.
- Confirme que `BiometricPrompt` funciona com o tema `Theme.Organizer` (pai `android:Theme.Material.Light.NoActionBar`) em API 26–27, onde o fallback usa um fragment de diálogo. Se precisar de outro tema, aplique-o só ao prompt.

- [ ] **Passo 1: testes que falham.** `AppLockControllerTest`: `onEnabledLoaded(true)` → `locked == true`; `unlock()` → false; `onStop()` em t=0 e `onStart()` em t=59_999 → continua false; em t=60_000 → true; `onEnabledLoaded(false)` com ele travado → false; desabilitado, `onStop`/`onStart` com 10 min → false. `LockPreferencesTest`: padrão false; `setEnabled(true)` persiste.
- [ ] **Passo 2:** rode e confirme que falham.
- [ ] **Passo 3:** implemente o controlador e as preferências; testes passam.
- [ ] **Passo 4:** adicione a dependência, troque `MainActivity` para `FragmentActivity`, implemente `BiometricGate`, `LockScreen` e `PrivacySection`, e faça o wiring.
- [ ] **Passo 5:** adicione a screenshot da `LockScreen` (claro) ao teste de screenshots existente. Linha no `README.md`.
- [ ] **Passo 6:** `./gradlew assembleDebug testDebugUnitTest`, tudo verde. Commit: `feat: optional app lock with biometrics or device credential`.

---

### Tarefa 3: "recomeçar do zero" no atualizador e em Ajustes

**Arquivos:**
- Criar: `data/backup/SafetyBackup.kt` (conteúdo acima), `core/ProcessRestarter.kt` (conteúdo acima)
- Criar: `data/reset/DataReset.kt`, `feature/update/ResetConfirmDialog.kt`
- Modificar: `update/UpdateInstaller.kt` (`downloadAndInstall` ganha `beforeInstall: suspend () -> Unit = {}`), `feature/update/UpdateViewModel.kt`, `feature/update/UpdateSheet.kt`, `data/settings/SettingsRepository.kt` (só `suspend fun restartDays(today: LocalDate)` e `suspend fun clearAllExceptUpdateCheck()`), `AppContainer.kt`, `SettingsScreen.kt` (item em Avançado), `strings.xml`
- Testes: `app/src/test/java/com/personalorganizer/data/reset/DataResetTest.kt`, testes novos em `UpdateViewModelTest`/`UpdateInstallerTest` (os que já existem em `app/src/test/.../update` e `feature/update`)

**Interfaces:**
- Consome: `SafetyBackup` (arquivo compartilhado). No seu worktree, ligue no `AppContainer` `open val safetyBackup: SafetyBackup = SafetyBackup { false }`. O orquestrador troca para `backups` na integração. O default `false` é proposital: sem backup real, o reset aborta.
- Produz: `enum class ResetMode { RECORDS, EVERYTHING }`; `class DataReset(db, photoStoreDir: File, settings: SettingsRepository, logicalDay, reminders: ReminderScheduling, refreshWidgets: suspend () -> Unit)` com `suspend fun reset(mode: ResetMode)`; `AppContainer.dataReset`.
- `UpdateViewModel.start(release: ReleaseInfo?, reset: ResetMode? = null)`.

**O que cada modo apaga:**
- `RECORDS` ("Só os registros", o padrão): apaga as linhas de **todas** as tabelas exceto `categories` (check-ins/entries, days, streak records, notas e fotos de nota, links, tarefas, tags e item_tags, lembretes e logs, datas importantes, listas e itens, watch items, acertos) numa única transação, e apaga os arquivos de `filesDir/photos`. Mantém hábitos, nome, horários, tema e token. `settings.restartDays(today)` redefine `firstDay` para hoje (dia lógico); revise o `SettingsRepository` e o resto do DataStore atrás de chaves derivadas dos dados (resumo semanal visto, etc.) e zere essas também.
- `EVERYTHING` ("Tudo, volta à configuração inicial"): `db.clearAllTables()`, apaga as fotos e chama `settings.clearAllExceptUpdateCheck()` (remove todas as chaves do DataStore `settings`, inclusive `onboarding_done`, menos `last_update_check_at`). O token fica (está em outro DataStore).
- Os dois modos depois chamam `reminders.rescheduleAll()` e `refreshWidgets()`. Garanta que um alarme já agendado de lembrete apagado não dispare notificação (cancele antes de apagar, ou confirme que o `ReminderReceiver` ignora id inexistente; cubra com teste). Widgets configurados com uma categoria que deixou de existir mostram o estado "toque para configurar" em vez de quebrar.

**Fluxo no atualizador:**
- `UpdateSheetContent` em `Idle`: acima dos botões, uma linha com `Checkbox` (linha inteira clicável, ≥ 48 dp): "Recomeçar do zero ao atualizar", subtítulo "Fase de testes: apaga os dados depois do download. Antes é feita uma cópia de segurança."
- Com a caixa marcada, "Instalar" abre o `ResetConfirmDialog`: título "Apagar dados e atualizar?"; dois `RadioButton`: "Só os registros (mantém hábitos e ajustes)" (selecionado) e "Tudo (volta à configuração inicial)"; botões "Cancelar" e "Apagar e atualizar" (cor `error`). Confirmar chama `vm.start(release, mode)`.
- No `UpdateViewModel`, com `reset != null`: passa `beforeInstall = { if (!safetyBackup.create()) throw ResetBackupFailedException(); dataReset.reset(mode) }`. O `UpdateInstaller` chama `beforeInstall` **depois** de verificar o APK e **antes** de `sessionInstaller.install`. Download falhou ou foi cancelado → nada é apagado. Backup falhou → `UpdateState.Failed("Não deu para fazer a cópia de segurança. Nada foi apagado.")` e não instala.
- Em Ajustes › Avançado, item "Apagar dados e recomeçar": mesmo diálogo, com o botão "Apagar". Roda `safetyBackup.create()` → `dataReset.reset(mode)` → `ProcessRestarter.restart(activity)`. Com a cópia falhando, mostra a mesma mensagem e não apaga.

- [ ] **Passo 1: testes que falham.** `DataResetTest` (Robolectric, Room em memória, `SettingsRepository` com DataStore temporário):
  - `reset(RECORDS)` mantém as categorias, zera as outras tabelas e a pasta de fotos, deixa `firstDay == hoje` e mantém `onboardingDone == true` e `userName`.
  - `reset(EVERYTHING)` zera tudo e deixa `onboardingDone == false`, mantendo `lastUpdateCheckAt`.
  - Os dois chamam `rescheduleAll` e `refreshWidgets` uma vez.

  Testes do instalador e do ViewModel com fakes:
  - Na ordem download → verify → `beforeInstall` → install.
  - Com a verificação falhando, `beforeInstall` não roda.
  - Com `SafetyBackup { false }`, `reset` não roda, `install` não roda e o estado é `Failed` com a mensagem acima.
  - Com `reset == null`, nem backup nem reset rodam.
- [ ] **Passo 2:** rode e confirme que falham.
- [ ] **Passo 3:** implemente `DataReset`, os métodos do `SettingsRepository`, o `beforeInstall` e o ViewModel; os testes passam.
- [ ] **Passo 4:** implemente a UI (caixa, diálogo, item em Avançado) e o wiring.
- [ ] **Passo 5:** `./gradlew assembleDebug testDebugUnitTest`, tudo verde. Commit: `feat: optional wipe-and-restart when updating, with safety backup`.

---

### Tarefa 4 (o orquestrador faz): manutenção

- Atualizar `.github/workflows/release.yml` para `actions/checkout@v7`, `actions/setup-java@v6`, `android-actions/setup-android@v4`, conferindo no README de cada action se algum input mudou.
- Criar `.github/workflows/ci.yml`: em `push` e `pull_request` para `main`, roda `./gradlew assembleDebug testDebugUnitTest` (JDK 21, `gradle/actions/setup-gradle@v6` para cache), sem segredos.
- Worktrees antigos já foram removidos.
- Lembrar o usuário de guardar uma cópia de `release-keystore/` fora do PC.

### Integração (o orquestrador faz)

1. Cherry-pick das Tarefas 1, 2 e 3 no main, resolvendo conflitos em `AppContainer`, `SettingsScreen`, `strings.xml` e `README.md`.
2. Trocar `safetyBackup` por `backups` no `AppContainer` e rodar de novo os testes da Tarefa 3 com o `BackupService` real.
3. `./gradlew assembleDebug testDebugUnitTest`; regenerar as screenshots que mudaram; revisão de código por outra família de modelo.

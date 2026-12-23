# Plano 12b: correções da revisão do Plano 12

> **Para agentes:** cada tarefa abaixo é independente e roda num worktree próprio. Faça só a sua tarefa. Use TDD onde houver lógica testável (JUnit4 + Robolectric). Não mude o schema do Room (continua na versão 1). Não adicione dependências novas (nada de WorkManager). Commits em Conventional Commits, em inglês.

**Contexto:** o Plano 12 (`docs/superpowers/plans/2026-12-23-plano-12-backup-bloqueio-recomecar.md`) foi integrado em `90e576f`. Uma revisão independente encontrou os problemas abaixo. Os números (#1, #2...) são os da revisão.

**Verificação obrigatória antes do commit:** `./gradlew assembleDebug testDebugUnitTest` sem falhas. No Windows: `export JAVA_HOME="/c/Program Files/Microsoft/jdk-21.0.12.101-hotspot"` e `export ANDROID_HOME="C:/Android/Sdk"`. Se o R.jar travar, `./gradlew --stop` e repita.

---

## Tarefa A: backup e restauração (#1, #2, #8, #9, #10, #11)

Arquivos principais: `data/backup/PendingRestore.kt`, `BackupService.kt`, `BackupArchive.kt`, `feature/settings/BackupViewModel.kt`, `feature/settings/BackupSection.kt`, `widget/RolloverReceiver.kt`, `App.kt`.

1. **#1 `PendingRestore.applyIfPresent` atômico.** Nenhuma etapa pode apagar o dado atual antes de o novo estar no lugar.
   - Fotos: se `stagedPhotos` for pasta, renomeie `photos` → `photos.bak`, depois `stagedPhotos` → `photos`, e só então grave `PHOTOS_DONE`. Numa nova execução com `PHOTOS_DONE` ausente: se `stagedPhotos` não existe mas `photos.bak` existe, o rename já aconteceu (não apague `photos`). Remova `photos.bak` só no fim, junto com `restore_pending/`.
   - Settings e banco: copie para um irmão temporário (`<nome>.restore_tmp`) no mesmo diretório e troque com `renameTo`. Não apague o arquivo atual antes do rename (no Android, `renameTo` sobrescreve). Apague os sidecars `-journal`/`-wal`/`-shm` do banco antigo só depois do rename do novo.
   - Se a cópia do banco falhar, o banco antigo precisa continuar intacto e o app abre com ele. Mantenha o staging para tentar de novo no próximo início ou descarte, mas nunca deixe o app abrir sem banco.
   - Testes: simule falha em cada etapa (ex.: injete uma função de cópia que lança) e confira que fotos e banco antigos sobrevivem; simule "processo morreu depois do rename das fotos" (estado em disco: `photos` novo, `photos.bak`, sem `PHOTOS_DONE`, sem `stagedPhotos`) e confira que as fotos novas sobrevivem.
2. **#2 Validação completa no `stageRestore`.**
   - Exigir `manifest.dbVersion == 1` e `user_version` do banco == 1 (rejeitar 0 e maiores).
   - Ler `identity_hash` de `room_master_table` (linha `id = 42`) e exigir igualdade com `c7936afa5d2727978903e09b7e2229fb` (o `identityHash` de `app/schemas/.../1.json`). Ponha a constante num lugar só, com um teste que lê o JSON do schema e confirma que bate.
   - `datastore/settings.preferences_pb`: limite de 1 MB e validação de parse com o serializer do DataStore Preferences antes de aceitar.
   - Limite de entradas no ZIP (ex.: 20 000 fotos) e exigir que o número de fotos extraídas == `manifest.photoCount`.
   - Backups gerados pelo próprio app precisam continuar passando (teste de ida e volta).
3. **#8 Backup automático fora do `RolloverReceiver`.** Tire `runAutoBackupIfDue()` do `goAsync()` do receiver. Ele já roda em `App.onCreate` (via `appScope`), que também executa quando o processo sobe para o receiver; deixe só esse caminho. O receiver volta a fazer só o trabalho leve que fazia antes do Plano 12.
4. **#9** Em `writeToChosenFolder`, envolva `pruneFolder(tree)` em `runCatching`, para uma falha na poda não apagar o backup recém-gravado.
5. **#10** Recalcule `folderAccess` quando a tela de Ajustes volta (`ON_RESUME`, ex.: `LifecycleEventEffect` chamando um `refresh()` do ViewModel). Ao escolher uma pasta nova com o automático ligado, force uma escrita imediata (ignorando o intervalo de 7 dias) para testar a pasta.
6. **#11 Hardening:**
   - `BackupArchive`: `canonicalPath == root.path || canonicalPath.startsWith(root.path + File.separator)`.
   - Fotos lidas dentro do mesmo snapshot: liste os nomes das fotos referenciadas dentro da transação e, ao copiar, ignore foto que sumiu no meio (sem falhar o backup).
   - `writeInternal`: não apague o destino antes do `renameTo`.
   - Poda da pasta SAF: ordene por data embutida no nome e trate o sufixo " (1)" como mais novo que o original (ou ordene pela data de modificação do documento).
   - `confirmStagedRestore` e `discardStagedRestore`: rode em `Dispatchers.IO` (tornar `suspend` ou chamar via `withContext` no ViewModel).

## Tarefa B: atualizador e recomeçar (#3, #4)

Arquivos principais: `feature/update/UpdateViewModel.kt`, `UpdateSheet.kt`, `update/UpdateInstaller.kt`, `feature/update/ResetDataSection.kt`, `core/ProcessRestarter.kt`, `AppContainer.kt`.

1. **#3** Crie um estado `UpdateState.Preparing` (nome livre) que entra antes de `safetyBackup.create()` e dura até o instalador abrir. Nesse estado o botão Cancelar fica desabilitado (ou some) e o texto diz algo como "Preparando a atualização…". Depois que `dataReset.reset()` começar, nada pode impedir o `install`: garanta que um cancelamento do job nesse trecho não pule a instalação (rode `reset + install` em `NonCancellable`, ou não exponha o cancelamento). Teste no ViewModel: chamar `cancel()` durante o reset não deixa os dados apagados sem chamar o instalador.
2. **#4** Tire o trabalho de `ResetDataSection` do `rememberCoroutineScope`. Crie um ViewModel (ou use o `appScope` do container) com estado `running` que sobrevive à rotação; o backup + reset + reinício rodam no `appScope`. O reinício não pode depender da Activity da composição original: use o contexto da aplicação (`Intent.makeRestartActivityTask` + `FLAG_ACTIVITY_NEW_TASK`, depois `Runtime.exit(0)`), adaptando `ProcessRestarter`. O botão fica desabilitado enquanto `running`, inclusive depois de girar a tela. Teste: duas chamadas seguidas disparam um único reset.

## Tarefa C: bloqueio do app (#5, #6, #7, #12)

Arquivos principais: `MainActivity.kt`, `ui/lock/LockScreen.kt`, `ui/nav/AppNav.kt`, `feature/settings/PrivacySection.kt`, `core/lock/*`, `widget/WidgetConfigActivity.kt`.

1. **#5** `WidgetConfigActivity`: com o bloqueio ligado, peça autenticação (`BiometricGate`) antes de mostrar a lista de categorias. Cancelou ou falhou: `setResult(RESULT_CANCELED)` e `finish()`. Sem bloqueio de tela no aparelho: mesmo comportamento da `MainActivity` (libera). Ela precisa virar `FragmentActivity` e o tema dela precisa ter o `dialogTheme` (veja `PromptThemeTest`).
2. **#6** Enquanto `covered`:
   - não passe `pendingDeepLink`/`ACTION_SEND` ao `AppNav`; guarde e entregue depois do desbloqueio;
   - `LockScreen` intercepta o Voltar (`BackHandler`) e manda a task para trás (`moveTaskToBack(true)`) em vez de desempilhar telas;
   - o `Box` do `AppNav` recebe `Modifier.focusProperties { canFocus = false }` (ou equivalente) para o teclado/D-pad não focar o conteúdo escondido.
3. **#7** Ligar o bloqueio sobrevive à rotação com o prompt aberto. O resultado do `BiometricPrompt` precisa chegar mesmo depois de a Activity ser recriada: registre o prompt no ciclo de vida da Activity (criado no `onCreate`, callback despachando para um controlador no container) e persista a preferência no `appScope`. Alternativa aceitável se mais simples: guardar a intenção "ativando bloqueio" num estado que sobrevive à recriação e reabrir o prompt.
4. **#12** Em API 33+, chame `setRecentsScreenshotEnabled(false)` já no `onCreate` e só libere (`true`) quando a preferência carregar como desligada.

## Tarefa D (orquestrador): workflows (#13)

- `release.yml`: rodar `testDebugUnitTest` num passo separado, antes de decodificar a keystore e sem os segredos no ambiente; `timeout-minutes` no job.
- Manter tags de versão (`@v7` etc.) em vez de SHAs e `cache: gradle` do `setup-java` (decisão consciente: repositório pessoal, menos manutenção).

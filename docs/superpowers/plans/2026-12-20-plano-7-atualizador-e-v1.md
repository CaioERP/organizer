# Plano 7 — Atualizador, release, backup e v1.0.0 — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Publicar versões assinadas pelo GitHub com uma tag, o app se atualizar sozinho a partir dos Releases, o backup automático do Android ligado, o modo escuro finalizado e a `v1.0.0` pronta para o celular do usuário.

**Architecture:** O workflow do GitHub Actions compila e assina o APK quando recebe uma tag `vX.Y.Z` e cria o Release. No app, `UpdateChecker` consulta a API de Releases (com token opcional, para repositório privado), `UpdateInstaller` baixa e instala via `PackageInstaller`. O token fica criptografado com uma chave do Android Keystore, num DataStore separado que não entra no backup. O banco passa a usar journal `TRUNCATE`, para o backup automático copiar um arquivo consistente.

**Tech Stack:** o mesmo dos planos anteriores; GitHub Actions; `PackageInstaller`; Android Keystore (`javax.crypto`, AES/GCM).

**Spec:** `docs/superpowers/specs/2026-12-19-habit-tracker-design.md` (3, 5.13, 5.14, 5.16, 7)

**Pré-requisito:** plano 6 concluído.

## Global Constraints

- Tudo dos planos anteriores continua valendo.
- Versão: `versionName` vem da tag sem o "v"; `versionCode = major * 10000 + minor * 100 + patch` (ex.: `v1.2.3` → 10203). Build local sem tag: `0.0.0-dev`, código 1.
- O APK de release é assinado **sempre** com a mesma chave; a chave nunca entra no repositório (`*.jks` já está no `.gitignore`).
- Verificação automática: ao abrir o app, se a última verificação foi há **mais de 24 h** e houver internet (spec 5.13).
- O Android sempre pede um toque para confirmar a instalação; o app explica isso antes do primeiro pedido de "instalar apps desconhecidos".
- Backup automático: inclui banco e preferências; **exclui** fotos (`files/photos/`), o DataStore do token, `cache/` e downloads de atualização (spec 5.14 e decisão do plano 4 sobre fotos).
- A `v1.0.0` é o ponto de partida do esquema: a partir dela, mudança no banco = nova versão do Room + migração + teste de migração (spec 7).
- O repositório e o dono (`owner/repo`) ficam em `gradle.properties` como `updateRepo=owner/nome` (não é segredo).

## Review Focus

1. **Tag com formato errado** (`v1.2`, `1.2.3`, `v1.2.3-beta`): o workflow falha com mensagem clara em vez de publicar um APK com versão estranha (Task 1).
2. **Release sem APK anexado** ou com mais de um `.apk`: o app não oferece atualização (Task 2).
3. **Comparação de versões**: `1.10.0` é mais nova que `1.9.9`; `1.0.0` não é mais nova que `1.0.0`; `0.0.0-dev` sempre aceita atualização (Task 2).
4. **Download interrompido** (sem internet no meio): o arquivo parcial é apagado, aparece "Não foi possível baixar a atualização. Tente de novo." e nada é instalado (Task 3).
5. **Repositório privado sem token** (API responde 404): a verificação manual mostra "Repositório não encontrado. Se ele for privado, adicione um token." e a automática fica em silêncio (Task 2).

---

### Task 1: Versão pela tag, assinatura e workflow de release

**Files:**
- Modify: `app/build.gradle.kts`, `gradle.properties` (`updateRepo=`), `.gitignore` (`release-keystore/`)
- Create: `.github/workflows/release.yml`, `docs/release.md`, `app/src/main/java/com/personalorganizer/core/BuildVersion.kt`
- Test: `app/src/test/java/com/personalorganizer/core/BuildVersionTest.kt`

**Interfaces:**
- Produces:
  - `app/build.gradle.kts` lê a propriedade `-PreleaseVersion=1.2.3` (ou a env `RELEASE_VERSION`); valida com `^\d+\.\d+\.\d+$` (falha com `GradleException("Versão inválida: …")`); calcula `versionCode`; `signingConfigs.release` lê `KEYSTORE_FILE`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` das variáveis de ambiente e só é aplicado quando todas existem; `BuildConfig.UPDATE_REPO` a partir de `updateRepo`.
  - Workflow `release.yml`: gatilho `push` de tags `v*`; passos: checkout; validar a tag com o mesmo regex (falha com mensagem — Review Focus 1); `actions/setup-java` (Temurin 21); `android-actions/setup-android`; decodificar o secret `KEYSTORE_BASE64` em `release-keystore/release.jks`; `./gradlew testDebugUnitTest assembleRelease -PreleaseVersion=${VERSAO}` (o AGP 9.5 não cria `testReleaseUnitTest`); renomear para `personal-organizer-${VERSAO}.apk`; `gh release create "$TAG" <apk> --title "$TAG" --notes-file <arquivo>`, com as notas vindas do corpo da tag anotada (`git tag -l --format='%(contents)' "$TAG"`) ou, se vazio, `--generate-notes`.
  - `docs/release.md` (pt-BR): como gerar a chave (`keytool -genkeypair -v -keystore release.jks -keyalg RSA -keysize 4096 -validity 10000 -alias organizer`), converter para base64, cadastrar os 4 secrets (`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`), **guardar um backup da chave fora do GitHub**, e como publicar (`git tag -a v1.0.0 -m "Novidades: …" && git push origin v1.0.0`).

- [ ] **Step 1: Teste** — `BuildVersionTest`: `versionCodeOf("1.2.3") == 10203`, `versionCodeOf("1.10.0") == 11000`, `versionCodeOf("1.2")` lança `IllegalArgumentException`. A função vive em `core/BuildVersion.kt` (o app também a usa na Task 2); o `build.gradle.kts` tem uma cópia de 3 linhas com o mesmo regex, porque o script do Gradle não enxerga o código do app.
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*BuildVersionTest"` · FAIL
- [ ] **Step 3: Implementar**; validar localmente: `./gradlew assembleRelease -PreleaseVersion=1.2` → falha com "Versão inválida"; `./gradlew assembleRelease -PreleaseVersion=0.9.0` → APK não assinado gerado (sem as envs) com `versionCode` 900 (`aapt2 dump badging` ou `apkanalyzer manifest version-code`).
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** — `git commit -m "build: version from tag, signing and release workflow"`

---

### Task 2: Verificar atualizações

**Files:**
- Modify: `core/BuildVersion.kt` (`isNewer`)
- Create: `app/src/main/java/com/personalorganizer/update/UpdateChecker.kt`, `app/src/main/java/com/personalorganizer/update/ReleaseParser.kt`, `app/src/main/java/com/personalorganizer/update/TokenStore.kt`, `app/src/main/java/com/personalorganizer/update/UpdateRepository.kt`
- Modify: `data/settings/SettingsRepository.kt` (`lastUpdateCheckAt`), `AppContainer.kt`
- Test: `app/src/test/java/com/personalorganizer/core/BuildVersionTest.kt` (estender), `app/src/test/java/com/personalorganizer/update/ReleaseParserTest.kt`, `UpdateRepositoryTest.kt`

**Interfaces:**
- Produces:

```kotlin
fun versionCodeOf(name: String): Int
fun isNewer(candidate: String, current: String): Boolean   // compara major/minor/patch numericamente; current "0.0.0-dev" -> sempre true; candidate inválido -> false
data class ReleaseInfo(val version: String, val notes: String, val apkUrl: String, val apkApiUrl: String, val sizeBytes: Long)
fun parseLatestRelease(json: String): ReleaseInfo?          // tag_name sem "v"; exatamente 1 asset terminando em ".apk", senão null (Review Focus 2)
sealed interface CheckResult { data class Available(val release: ReleaseInfo) : CheckResult; data object UpToDate : CheckResult
  data object NotFound : CheckResult /* 404 */; data object Unauthorized : CheckResult /* 401/403 */; data object Offline : CheckResult; data class Failed(val code: Int?) : CheckResult }
interface ReleaseApi { suspend fun latest(repo: String, token: String?): Pair<Int, String?> }   // (status HTTP, corpo); HttpReleaseApi com Accept: application/vnd.github+json, 10 s de timeout
class TokenStore(context: Context) { suspend fun get(): String?; suspend fun set(token: String?) }   // AES/GCM com chave "organizer_update_token" no AndroidKeyStore; DataStore "secure"
class UpdateRepository(api: ReleaseApi, tokens: TokenStore, settings: SettingsRepository, clock: Clock, currentVersion: String, repo: String) {
  val available: StateFlow<ReleaseInfo?>
  suspend fun checkIfDue(): CheckResult?     // null quando a última verificação foi há <= 24 h; erros ficam em silêncio
  suspend fun checkNow(): CheckResult        // verificação manual; sempre consulta
}
```

- [ ] **Step 1: Testes** — Versão (Review Focus 3): `isNewer_numeric` ("1.10.0" > "1.9.9"), `isNewer_equal_false`, `isNewer_devAlwaysTrue`, `isNewer_invalidCandidate_false`. Parser: `parsesTagNotesAndApk` (JSON de exemplo no teste, `tag_name: "v1.2.0"`), `noApk_isNull`, `twoApks_isNull`. Repo (API falsa, relógio fixo): `checkIfDue_skipsWithin24h`, `checkIfDue_runsAfter24h_andSavesTime`, `available_setWhenNewer`, `notFound_mapped` (Review Focus 5), `offline_silentInAutomaticCheck`, `tokenSentWhenPresent`.
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*BuildVersionTest" --tests "*ReleaseParserTest" --tests "*UpdateRepositoryTest"` · FAIL
- [ ] **Step 3: Implementar**
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: check for updates on github releases"`

---

### Task 3: Baixar, instalar e telas de atualização

**Files:**
- Create: `app/src/main/java/com/personalorganizer/update/UpdateInstaller.kt`, `app/src/main/java/com/personalorganizer/update/InstallResultReceiver.kt`, `app/src/main/java/com/personalorganizer/feature/update/UpdateSheet.kt`, `UpdateViewModel.kt`
- Modify: `AndroidManifest.xml` (`REQUEST_INSTALL_PACKAGES`, receiver), `feature/today/TodayScreen.kt` (aviso), `feature/settings/SettingsScreen.kt` (seção "Atualizações"), `MainActivity.kt` (`checkIfDue` no início), `res/values/strings.xml`
- Test: `app/src/test/java/com/personalorganizer/update/UpdateInstallerTest.kt`, `app/src/test/java/com/personalorganizer/feature/update/UpdateViewModelTest.kt`

**Interfaces:**
- Produces:
  - `interface ApkDownloader { suspend fun download(url: String, token: String?, target: File, onProgress: (Float) -> Unit) }` — repositório público usa `apkUrl`; com token usa `apkApiUrl` com `Accept: application/octet-stream`. Em erro, apaga o arquivo parcial e lança (Review Focus 4).
  - `class UpdateInstaller(context, downloader, tokens)` com `suspend fun downloadAndInstall(release: ReleaseInfo, onProgress: (Float) -> Unit)` — baixa para `cacheDir/updates/update.apk`, abre uma sessão do `PackageInstaller`, escreve o APK e confirma com um `PendingIntent` para `InstallResultReceiver` (que, em `STATUS_PENDING_USER_ACTION`, abre a tela de confirmação do sistema); `fun canInstall(): Boolean` (`packageManager.canRequestPackageInstalls()`); `fun openInstallPermissionSettings()` (`Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES` com o pacote).
  - `UpdateViewModel(repo, installer)`: estados `Idle`, `Downloading(progress)`, `NeedsPermission`, `Failed(message)`; `start()`.

Textos: aviso em Hoje (spec 5.10 item 2) "Versão %s disponível" + "Ver novidades"; folha com o título "Novidades da versão %s", as notas (texto simples, com listas "- " viradas em marcadores), botão "Atualizar"; antes do primeiro pedido de permissão: "Para se atualizar, o app precisa da sua permissão para instalar apps. O Android vai pedir isso uma vez, e depois só um toque para confirmar cada atualização." + "Continuar"; erro de download: "Não foi possível baixar a atualização. Tente de novo." Ajustes > Atualizações: "Versão atual %s", "Verificar atualizações" (resultado: "Você está na versão mais recente." / "Sem internet." / "Repositório não encontrado. Se ele for privado, adicione um token." / "Token inválido."), campo "Token do GitHub (só para repositório privado)" com "Salvar" e "Remover".

- [ ] **Step 1: Testes** — Installer (downloader falso): `failedDownload_deletesPartialFile`, `usesApiUrlWhenTokenPresent`. VM: `withoutPermission_goesToNeedsPermission`, `downloadProgressExposed`, `failure_showsMessage`.
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*UpdateInstallerTest" --tests "*UpdateViewModelTest"` · FAIL
- [ ] **Step 3: Implementar**
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: download and install updates"`

---

### Task 4: Backup automático e banco consistente

**Files:**
- Create: `app/src/main/res/xml/data_extraction_rules.xml`, `app/src/main/res/xml/backup_rules.xml`
- Modify: `AndroidManifest.xml` (`android:allowBackup="true"`, `android:dataExtractionRules`, `android:fullBackupContent`), `data/db/AppDatabase.kt` (`setJournalMode(JournalMode.TRUNCATE)`)
- Test: `app/src/test/java/com/personalorganizer/BackupRulesTest.kt`

**Interfaces:**
- Produces: regras com `include domain="database"` e `include domain="sharedpref"` + `include domain="file" path="datastore/"` **exceto** `datastore/secure.preferences_pb`; `exclude domain="file" path="photos/"`; cache não entra por padrão. Mesmas regras nos dois formatos (`cloud-backup` e `device-transfer` no `data_extraction_rules.xml`; `full-backup-content` no `backup_rules.xml`).

- [ ] **Step 1: Testes** — `BackupRulesTest` lê os dois XML dos recursos (Robolectric) e confere: `includesDatabase`, `excludesPhotos`, `excludesSecureDatastore`, `bothFormatsMatch`. `AppDatabase`: `journalModeIsTruncate` (PRAGMA `journal_mode` == "truncate" num banco em arquivo temporário).
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*BackupRulesTest"` · FAIL
- [ ] **Step 3: Implementar**
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: android auto backup"`

---

### Task 5: Modo escuro final

**Files:**
- Modify: `ui/theme/Color.kt`, `Theme.kt`, telas que usam `Palette` direto (trocar por `MaterialTheme.colorScheme` ou por um `LocalOrganizerColors`)
- Test: `app/src/test/java/com/personalorganizer/ui/theme/ThemeTest.kt`

**Interfaces:**
- Produces: `data class OrganizerColors(ink, soft, line, paper, wash, water, move, flame, mood: List<Color>, category: List<Color>)`, `val LightOrganizerColors`, `val DarkOrganizerColors` (fundo `0xFF17152B`, superfície `0xFF221F3A`, linha `0xFF36324F`, texto `0xFFF2F0F8`, texto suave `0xFFA9A5C4`; cores de humor, água, exercício e categorias mantidas, com versões um pouco mais claras quando o contraste com o fundo ficar abaixo de 3:1), `val LocalOrganizerColors`. Nenhuma tela usa mais `Palette.*` diretamente.

- [ ] **Step 1: Testes** — `themeMode_mapsToColors` (DARK → `DarkOrganizerColors`, LIGHT → `LightOrganizerColors`), `darkText_hasContrastAtLeast4_5` (contraste texto × fundo calculado com a fórmula WCAG), `darkMood_hasContrastAtLeast3` (cada cor de humor × fundo escuro), `noDirectPaletteUsage` (varre `src/main/java` por `Palette.` fora de `ui/theme/` e espera zero).
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*ThemeTest"` · FAIL
- [ ] **Step 3: Implementar**
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: final dark theme"`

---

### Task 6: Teste de ponta a ponta e v1.0.0 (com o usuário)

Esta task depende de ações do usuário; o agente prepara tudo e pede cada passo.

- [ ] **Step 1: Verificação local** — `./gradlew clean assembleDebug testDebugUnitTest lintDebug` · BUILD SUCCESSFUL, nenhum teste falhando.
- [ ] **Step 2: Repositório no GitHub (usuário)** — o usuário cria o repositório (público ou privado, decisão dele), informa `owner/nome` para `updateRepo`, e cadastra os 4 secrets seguindo `docs/release.md`. O agente só faz `git remote add` e `git push` **depois** da confirmação explícita do usuário.
- [ ] **Step 3: Teste do atualizador** — publicar `v0.9.0`; o usuário instala esse APK no celular (USB com `adb install` ou baixando o Release); publicar `v0.9.1` com uma nota "Teste do atualizador"; no app, Ajustes > "Verificar atualizações" mostra a 0.9.1, "Atualizar" baixa, o Android pede a permissão (primeira vez) e a confirmação, e o app reabre na 0.9.1 **com os dados preservados** (fazer um check-in na 0.9.0 antes). Se o repositório for privado, repetir com o token.
- [ ] **Step 4: Roteiro no celular** — onboarding; check-in completo; lembrete diário (marcar para daqui a 2 minutos); resgate; widgets (somar água, virada do dia mudando a hora do aparelho); nota com foto da câmera; compartilhar um link do navegador; lembrete com horário (ação "Feito" na notificação); data importante; lista; ver e ler; acerto; modo escuro; `adb shell bmgr backupnow com.personalorganizer.app` sem erro. Cada falha vira um item para corrigir antes da v1.0.0.
- [ ] **Step 5: Congelar o esquema** — confirmar que `app/schemas/.../1.json` corresponde ao banco final; registrar na spec (seção 7) que a partir da `v1.0.0` toda mudança exige migração e teste. Commit — `git commit -m "docs: freeze schema for v1.0.0"`
- [ ] **Step 6: Publicar a v1.0.0** — com o OK do usuário: `git tag -a v1.0.0 -m "<novidades>" && git push origin v1.0.0`; conferir o Release com o APK anexado; o usuário instala (ou atualiza a partir da 0.9.1).

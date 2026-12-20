# Plano 4 — Cérebro A: notas com foto, links, tarefas, tags e busca — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A aba Cérebro funciona com notas (com fotos), links (com "Compartilhar" e título automático), tarefas soltas, tags e busca; tudo aparece na tela Hoje ("Salvo hoje"), na página do dia e no "Neste dia".

**Architecture:** Novas entidades Room na mesma versão 1 do banco (antes da `v1.0.0` o esquema pode mudar; quem tiver o app de teste instalado precisa desinstalar). Tags polimórficas numa tabela de ligação (`item_tags`), para servir também aos itens do plano 5. Busca em Kotlin sobre os itens carregados, sem acento e sem diferenciar maiúsculas (volume pessoal: centenas a poucos milhares de itens). Fotos em `filesDir/photos/`, comprimidas. Os pontos de extensão do plano 3 (`extraSections` da página do dia, `OnThisDayCounter`) recebem notas, links e tarefas.

**Tech Stack:** o mesmo dos planos anteriores; Photo Picker (`ActivityResultContracts.PickMultipleVisualMedia`), câmera (`ActivityResultContracts.TakePicture` + `FileProvider`); `HttpURLConnection` para o título (sem biblioteca nova).

**Spec:** `docs/superpowers/specs/2026-12-19-habit-tracker-design.md` (5.8 introdução, 5.8.1, 5.8.2, 5.8.6; 5.9; 5.10 item 8)

**Pré-requisito:** plano 3 concluído.

## Global Constraints

- Tudo dos planos anteriores continua valendo.
- Banco continua em `version = 1`; regenerar `app/schemas/.../1.json` e commitar.
- Este plano adiciona a permissão `INTERNET`, usada **só** pelo buscador de título de link (e, no plano 7, pelo atualizador).
- Título automático: timeout de **5 s** para conectar e ler, no máximo **256 KB** lidos; falha = título vazio, sem nova tentativa (spec 5.8.2).
- Link novo entra como "Para ler"; filtro padrão na aba Links: "Para ler" (spec 5.8.2).
- Fotos: lado maior até **1600 px**, JPEG qualidade **80**, em `filesDir/photos/<uuid>.jpg`; apagar a foto ou a nota apaga o arquivo (spec 5.8.1). As fotos ficam **fora** do backup automático (o plano 7 configura).
- Tags: um único conjunto para Notas, Links, Tarefas e (plano 5) "Ver e ler"; nome único sem diferenciar maiúsculas; tag sem nenhum item é apagada.
- Tudo é ligado a um dia lógico: nota e link pelo `epochDay` escolhido (padrão hoje); tarefa pelo dia de conclusão.

## Review Focus

1. **Texto compartilhado com URL no meio** ("olha isso https://x.com/abc muito bom"): extrai só o URL; texto sem URL abre "Salvar link" com o campo vazio e o texto na descrição (Task 3).
2. **Busca com acento e maiúsculas**: "acao" encontra "Ação"; "PÃO" encontra "pão de fermentação" (Task 5).
3. **Foto enorme ou girada** (foto de câmera com EXIF de rotação): é salva reduzida e na orientação certa (Task 2).
4. **Sem internet ao salvar link**: salva na hora, sem travar a tela esperando o timeout; a lista mostra o domínio (Task 3).
5. **Apagar uma nota com 3 fotos**: os 3 arquivos somem do disco (Task 2).

---

### Task 1: Entidades, DAOs e tags

**Files:**
- Modify: `data/db/Entities.kt`, `data/db/Daos.kt`, `data/db/AppDatabase.kt`, `data/db/Converters.kt`
- Create: `app/src/main/java/com/personalorganizer/data/repo/TagRepository.kt`
- Test: `app/src/test/java/com/personalorganizer/data/db/BrainDaoTest.kt`, `app/src/test/java/com/personalorganizer/data/repo/TagRepositoryTest.kt`

**Interfaces:**
- Produces:

```kotlin
@Entity("notes") data class NoteEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val epochDay: Long, val title: String?, val body: String, val createdAt: Long, val updatedAt: Long)
@Entity("note_photos", foreignKeys = [ForeignKey(NoteEntity::class, ["id"], ["noteId"], onDelete = CASCADE)], indices = [Index("noteId")])
data class NotePhotoEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val noteId: Long, val fileName: String, val width: Int, val height: Int, val sortOrder: Int)
enum class LinkStatus { TO_READ, READ }
@Entity("links") data class LinkEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val epochDay: Long, val url: String, val title: String?, val description: String, val status: LinkStatus, val createdAt: Long, val updatedAt: Long)
@Entity("tasks") data class TaskEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val title: String, val note: String?, val important: Boolean, val createdAt: Long, val completedEpochDay: Long?, val completedAt: Long?)
@Entity("tags", indices = [Index(value = ["nameKey"], unique = true)]) data class TagEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val nameKey: String /* minúsculo, sem acento */)
enum class TaggedType { NOTE, LINK, TASK, WATCH }
@Entity("item_tags", primaryKeys = ["tagId", "itemType", "itemId"], foreignKeys = [ForeignKey(TagEntity::class, ["id"], ["tagId"], onDelete = CASCADE)], indices = [Index(value = ["itemType", "itemId"])])
data class ItemTagEntity(val tagId: Long, val itemType: TaggedType, val itemId: Long)

class TagRepository(db: AppDatabase) {
  fun observeAll(): Flow<List<TagEntity>>
  suspend fun tagsFor(type: TaggedType, itemId: Long): List<String>
  suspend fun setTags(type: TaggedType, itemId: Long, names: List<String>)   // cria as que faltam (reaproveita por nameKey), remove ligações antigas, apaga tags órfãs
  suspend fun removeAllFor(type: TaggedType, itemId: Long)
}
fun normalizeKey(text: String): String   // em core/text/Normalize.kt: NFD, remove diacríticos, lowercase(Locale("pt","BR")), trim
```
DAOs: `NoteDao` (`observeByDay`, `observeAll`, `get`, `insert`, `update`, `delete`, `photosFor`, `insertPhoto`, `deletePhoto`), `LinkDao` (`observeByDay`, `observeAll`, `get`, `insert`, `update`, `delete`), `TaskDao` (`observeAll`, `observeCompletedOn(epochDay)`, `get`, `insert`, `update`, `delete`), `TagDao`.

- [ ] **Step 1: Testes** — `notePhotosCascadeOnNoteDelete`, `linkDefaultsAndUpdate`, `taskCompletedOnDay`, Tags: `setTags_reusesExistingIgnoringCaseAndAccent` ("Viagem" e "viagem" → 1 tag), `setTags_replacesOldLinks`, `orphanTagDeleted`, `normalizeKey_removesAccents` ("Ação" → "acao").
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*BrainDaoTest" --tests "*TagRepositoryTest"` · FAIL
- [ ] **Step 3: Implementar**; regenerar o esquema
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** (com `app/schemas/`) — `git commit -m "feat: brain entities and tags"`

---

### Task 2: Notas com fotos

**Files:**
- Create: `app/src/main/java/com/personalorganizer/data/repo/NoteRepository.kt`, `app/src/main/java/com/personalorganizer/data/photos/PhotoStore.kt`
- Create: `app/src/main/java/com/personalorganizer/feature/brain/notes/NoteEditorScreen.kt`, `NoteEditorViewModel.kt`, `PhotoViewerScreen.kt`
- Modify: `AndroidManifest.xml` (`FileProvider` com `res/xml/file_paths.xml` para a câmera), `AppContainer.kt`, `ui/nav/AppNav.kt`
- Test: `app/src/test/java/com/personalorganizer/data/photos/PhotoStoreTest.kt`, `app/src/test/java/com/personalorganizer/data/repo/NoteRepositoryTest.kt`, `app/src/test/java/com/personalorganizer/feature/brain/notes/NoteEditorViewModelTest.kt`

**Interfaces:**
- Produces:

```kotlin
data class StoredPhoto(val fileName: String, val width: Int, val height: Int)
class PhotoStore(private val dir: File /* filesDir/photos */) {
  fun save(input: InputStream, exifSource: () -> InputStream?): StoredPhoto   // decodifica com inSampleSize, aplica rotação EXIF, reduz para lado máx. 1600, JPEG 80
  fun file(fileName: String): File
  fun delete(fileName: String)
}
data class Note(val id: Long, val day: LocalDate, val title: String?, val body: String, val photos: List<StoredPhoto>, val tags: List<String>, val createdAt: Long)
class NoteRepository(db, photos: PhotoStore, tags: TagRepository, logicalDay: LogicalDay) {
  fun observeByDay(day: LocalDate): Flow<List<Note>>
  fun observeAll(): Flow<List<Note>>
  suspend fun get(id: Long): Note?
  suspend fun save(id: Long?, day: LocalDate, title: String?, body: String, tags: List<String>): Long
  suspend fun addPhoto(noteId: Long, photo: StoredPhoto)
  suspend fun removePhoto(noteId: Long, fileName: String)   // apaga o arquivo
  suspend fun delete(id: Long)                              // apaga fotos do disco, tags e a nota
}
@Serializable data class NoteEditorRoute(val id: Long? = null, val epochDay: Long? = null)
@Serializable data class PhotoViewerRoute(val fileName: String)
```
Para a câmera, `ExifInterface` vem de `androidx.exifinterface:exifinterface` (acrescentar ao catálogo).
Editor: título opcional, corpo (multilinha), seletor de dia ("Ligado ao dia: Hoje, 19 de dez ▾", com date picker), tags (chips + "+ nova"), fotos em miniatura com "×", botões "Galeria" e "Câmera", "Salvar"; menu "Apagar nota" com confirmação. Nota sem título e sem corpo e sem fotos não salva. Visualizador: tela cheia com pinça para zoom (`Modifier.transformable`).

- [ ] **Step 1: Testes** — PhotoStore (Robolectric, bitmap gerado em memória): `save_downscalesTo1600` (4000×3000 → 1600×1200), `save_keepsSmallImages` (800×600 mantém), `save_appliesExifRotation` (EXIF 90° em 4000×3000 → 1200×1600), `delete_removesFile`. NoteRepository: `delete_removesAllPhotoFiles` (3 fotos → diretório vazio), `removePhoto_deletesFile`, `save_setsTags`, `observeByDay`. Editor VM: `emptyNote_doesNotSave`, `photoOnlyNote_saves`, `changingDay_savesOnNewDay`.
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*PhotoStoreTest" --tests "*NoteRepositoryTest" --tests "*NoteEditorViewModelTest"` · FAIL
- [ ] **Step 3: Implementar**
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: notes with photos"`

---

### Task 3: Links, "Compartilhar" e título automático

**Files:**
- Create: `app/src/main/java/com/personalorganizer/data/repo/LinkRepository.kt`, `app/src/main/java/com/personalorganizer/data/net/LinkTitleFetcher.kt`, `app/src/main/java/com/personalorganizer/core/text/UrlExtractor.kt`
- Create: `app/src/main/java/com/personalorganizer/feature/brain/links/LinkEditorScreen.kt`, `LinkEditorViewModel.kt`
- Modify: `AndroidManifest.xml` (`INTERNET`; `intent-filter` `ACTION_SEND` `text/plain` na `MainActivity`), `MainActivity.kt`, `ui/nav/AppDeepLink.kt` (novo `SaveLink(text: String)`), `ui/nav/AppNav.kt`, `AppContainer.kt`
- Test: `app/src/test/java/com/personalorganizer/core/text/UrlExtractorTest.kt`, `app/src/test/java/com/personalorganizer/data/net/TitleParserTest.kt`, `app/src/test/java/com/personalorganizer/feature/brain/links/LinkEditorViewModelTest.kt`, `ui/nav/AppDeepLinkTest.kt` (acrescentar)

**Interfaces:**
- Produces:

```kotlin
fun extractUrl(text: String): String?                 // primeiro http(s)://… ou www.… (vira https://www.…); remove pontuação final ) . , ! ?
fun domainOf(url: String): String                     // "https://www.youtube.com/watch?v=1" -> "youtube.com"
fun parseTitle(html: String): String?                 // og:title > twitter:title > <title>; decodifica entidades HTML (&amp; &quot; &#39; &#NNN;); trim; vazio -> null
interface LinkTitleFetcher { suspend fun fetch(url: String): String? }    // null em qualquer falha
class HttpLinkTitleFetcher : LinkTitleFetcher         // HttpURLConnection, 5 s connect/read, segue redirecionamentos, lê no máx. 256 KB, UTF-8 ou charset do header
data class Link(val id: Long, val day: LocalDate, val url: String, val title: String?, val description: String, val status: LinkStatus, val tags: List<String>)
class LinkRepository(db, tags: TagRepository, fetcher: LinkTitleFetcher, scope: CoroutineScope) {
  fun observeByDay(day: LocalDate): Flow<List<Link>>
  fun observeAll(): Flow<List<Link>>
  suspend fun save(id: Long?, day: LocalDate, url: String, title: String?, description: String, tags: List<String>): Long
  // ao criar com título vazio: grava na hora e dispara fetch em `scope`; se vier título e o usuário não tiver editado nesse meio-tempo, atualiza
  suspend fun setStatus(id: Long, status: LinkStatus)
  suspend fun delete(id: Long)
}
// AppDeepLink.SaveLink(text) -> LinkEditorRoute(prefillText = text)
@Serializable data class LinkEditorRoute(val id: Long? = null, val prefillText: String? = null, val epochDay: Long? = null)
```
Editor conforme `mockups/telas-v2.html` ("Salvar link"): "Endereço", "Por que salvar?" (destaque), título opcional (placeholder "Buscado automaticamente se houver internet"), tags, "Ligado ao dia", "Salvar link". Com `prefillText`: `extractUrl` preenche o endereço; se não houver URL, o texto vai para a descrição. Endereço inválido (sem URL extraível) desabilita "Salvar link".

- [ ] **Step 1: Testes** — UrlExtractor: `extractsUrlFromMiddleOfText` ("olha isso https://x.com/abc muito bom" → "https://x.com/abc"), `stripsTrailingPunctuation` ("(https://a.com/b)." → "https://a.com/b"), `wwwBecomesHttps`, `noUrl_isNull`, `domainOf_stripsWww`. TitleParser: `prefersOgTitle`, `fallsBackToTitleTag`, `decodesEntities` ("Tom &amp; Jerry" → "Tom & Jerry"), `emptyTitle_isNull`. Editor VM (fetcher falso): `save_returnsImmediately_whenFetcherSlow` (fetcher que suspende 10 s; `save` conclui antes — Review Focus 4), `fetchedTitle_appliedAfterSave`, `fetchedTitle_notAppliedIfUserTypedTitle`, `prefill_withoutUrl_goesToDescription`. DeepLink: `roundTrip_saveLink`.
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*UrlExtractorTest" --tests "*TitleParserTest" --tests "*LinkEditorViewModelTest" --tests "*AppDeepLinkTest"` · FAIL
- [ ] **Step 3: Implementar**
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: links with share target and title fetch"`

---

### Task 4: Tarefas soltas

**Files:**
- Create: `app/src/main/java/com/personalorganizer/data/repo/TaskRepository.kt`, `app/src/main/java/com/personalorganizer/feature/brain/tasks/TaskEditorSheet.kt`, `TasksList.kt`
- Modify: `AppContainer.kt`
- Test: `app/src/test/java/com/personalorganizer/data/repo/TaskRepositoryTest.kt`

**Interfaces:**
- Produces:

```kotlin
data class TaskItem(val id: Long, val title: String, val note: String?, val important: Boolean, val completedDay: LocalDate?, val tags: List<String>)
class TaskRepository(db, tags: TagRepository, logicalDay: LogicalDay) {
  fun observePending(): Flow<List<TaskItem>>          // importantes primeiro, depois mais antigas primeiro
  fun observeCompleted(): Flow<List<TaskItem>>        // conclusão mais recente primeiro
  fun observeCompletedOn(day: LocalDate): Flow<List<TaskItem>>
  suspend fun save(id: Long?, title: String, note: String?, important: Boolean, tags: List<String>): Long
  suspend fun complete(id: Long)                      // completedEpochDay = hoje lógico
  suspend fun reopen(id: Long)                        // limpa a conclusão
  suspend fun delete(id: Long)
}
```
UI: folha inferior "Nova tarefa" (título, nota, interruptor "Importante", tags, "Salvar"); lista com seções "Pendentes" e "Concluídas" (recolhível), caixa de marcar à esquerda, estrela nas importantes.

- [ ] **Step 1: Testes** — `complete_recordsLogicalDay` (relógio 2026-12-20T01:30 → dia 19), `reopen_clearsCompletion`, `pending_importantFirst`, `completedOn_filtersByDay`, `blankTitle_rejected` (`assertFailsWith<IllegalArgumentException>`).
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*TaskRepositoryTest"` · FAIL
- [ ] **Step 3: Implementar**
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: loose tasks"`

---

### Task 5: Aba Cérebro, busca e captura rápida

**Files:**
- Create: `app/src/main/java/com/personalorganizer/feature/brain/BrainScreen.kt`, `BrainViewModel.kt`, `BrainFilter.kt`, `app/src/main/java/com/personalorganizer/data/repo/BrainSearch.kt`, `feature/brain/QuickCaptureSheet.kt`
- Modify: `ui/nav/AppNav.kt` (`BrainRoute` usa `BrainScreen`), `feature/today/TodayScreen.kt` (botão "+")
- Test: `app/src/test/java/com/personalorganizer/data/repo/BrainSearchTest.kt`, `app/src/test/java/com/personalorganizer/feature/brain/BrainViewModelTest.kt`, `BrainScreenTest.kt`

**Interfaces:**
- Produces:

```kotlin
enum class BrainFilter(val label: String) { ALL("Tudo"), TASKS("Tarefas"), NOTES("Notas"), LINKS("Links") }   // o plano 5 acrescenta REMINDERS("Lembretes"), LISTS("Listas"), WATCH("Ver e ler"), DEBTS("Acertos") na ordem da spec
enum class LinkFilter(val label: String) { TO_READ("Para ler"), READ("Lidos"), ALL("Todos") }
sealed interface BrainItem { val day: LocalDate; val sortKey: Long
  data class NoteItem(val note: Note) : BrainItem
  data class LinkItem(val link: Link) : BrainItem
  data class TaskDone(val task: TaskItem) : BrainItem }
fun interface BrainSearchSource { suspend fun search(normalizedQuery: String): List<BrainItem> }   // o plano 5 registra fontes novas
class BrainSearch(sources: () -> List<BrainSearchSource>) { suspend fun search(query: String): List<BrainItem> }   // normalizeKey(query) contido em normalizeKey(campo)
// AppContainer: val brainSearchSources = mutableListOf<BrainSearchSource>() — este plano registra notas (título, corpo, tags), links (título, descrição, url, tags), tarefas (título, nota, tags)
class BrainViewModel(...) { val state: StateFlow<BrainUiState> /* filter, linkFilter, query, feed: List<Pair<LocalDate, List<BrainItem>>>, pendingTasks, completedTasks */; fun setFilter(f: BrainFilter); fun setLinkFilter(f: LinkFilter); fun setQuery(q: String) }
```
Tela conforme `mockups/telas-v2.html` ("Cérebro"): título, busca ("Buscar em tudo"), chips de filtro em rolagem horizontal, lista agrupada por dia (mais recente primeiro) com ícone N/L/✓, título, descrição de 1 linha e tags. "Tudo" = notas, links e tarefas concluídas. Filtro "Links" mostra o subfiltro "Para ler / Lidos / Todos" (padrão Para ler) e uma ação de marcar como lido. Filtro "Tarefas" mostra a lista da Task 4. Busca não vazia ignora o filtro e mostra os resultados de todas as fontes. O "+" (na aba Cérebro e na tela Hoje) abre `QuickCaptureSheet` com "Nota", "Link" e "Tarefa" (o plano 5 acrescenta os demais). Tocar num link abre o navegador (`Intent.ACTION_VIEW`); pressionar e segurar abre o editor.

- [ ] **Step 1: Testes** — BrainSearch: `ignoresAccentsAndCase` ("acao" acha "Ação"; "PÃO" acha "pão de fermentação"), `searchesTags`, `searchesUrl`, `emptyQuery_returnsEmpty`. VM: `allFeed_groupsByDayDesc`, `linksFilter_defaultsToToRead`, `query_overridesFilter`. Tela: `chipsShowFourFilters`, `linkSubfilterVisibleOnlyOnLinks`.
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*BrainSearchTest" --tests "*Brain*"` · FAIL
- [ ] **Step 3: Implementar**
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: brain tab with search and quick capture"`

---

### Task 6: Integração com Hoje, página do dia e "Neste dia"

**Files:**
- Create: `app/src/main/java/com/personalorganizer/feature/brain/DaySections.kt`
- Modify: `feature/today/TodayViewModel.kt`, `TodayScreen.kt`, `ui/nav/AppNav.kt` (passa `extraSections` para `DayPageScreen`), `AppContainer.kt` (registra `OnThisDayCounter`)
- Test: `app/src/test/java/com/personalorganizer/feature/today/TodayScreenTest.kt` (acrescentar), `app/src/test/java/com/personalorganizer/feature/brain/DaySectionsTest.kt`, `data/repo/OnThisDayRepositoryTest.kt` (acrescentar)

**Interfaces:**
- Produces:
  - `@Composable fun BrainDaySections(day: LocalDate, container: AppContainer, onOpenNote: (Long) -> Unit, onOpenLink: (Link) -> Unit)` — seções "Notas" (com miniaturas das fotos), "Links" e "Tarefas concluídas" ("✓ Trocar a lâmpada"), cada uma só se não vazia, mais o botão "Adicionar a este dia" (nota ou link com `epochDay` do dia). O plano 5 acrescenta suas seções no mesmo composable.
  - Tela Hoje, item 8 da spec 5.10: "Salvo hoje" com notas, links e tarefas concluídas hoje, conforme `mockups/telas-v2.html`; some quando vazio.
  - `OnThisDayCounter` registrado: `{"notas": n, "links": m}` (só chaves com valor > 0). O cartão mostra "2 notas · 1 link" (singular/plural certo: "1 nota", "1 link", "2 links").

- [ ] **Step 1: Testes** — Hoje: `salvoHoje_listsNotesLinksAndCompletedTasks`, `salvoHoje_hiddenWhenEmpty`. DaySections: `showsOnlyNonEmptySections`, `addToThisDay_usesThatDay`. OnThisDay: `counts_notesAndLinks`, `pluralization` ("1 nota · 2 links").
- [ ] **Step 2: Rodar e ver falhar** — `./gradlew testDebugUnitTest --tests "*TodayScreenTest" --tests "*DaySectionsTest" --tests "*OnThisDayRepositoryTest"` · FAIL
- [ ] **Step 3: Implementar**
- [ ] **Step 4: Rodar e ver passar** · PASS
- [ ] **Step 5: Commit** — `git commit -m "feat: brain items on today and day page"`

---

### Task 7: Verificação

- [ ] **Step 1:** `./gradlew clean assembleDebug testDebugUnitTest lintDebug` · BUILD SUCCESSFUL, nenhum teste falhando.
- [ ] **Step 2:** `git status` limpo; `app/schemas/.../1.json` atualizado e commitado.

# Plano 19: Treino, etapa 5 (medidas, fotos de progresso e mídia dos exercícios)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** a pessoa registra peso e medidas com gráfico, guarda fotos de progresso e compara duas lado a lado, e anexa um vídeo, uma foto ou um link a cada exercício, que abre no meio do treino.

**Architecture:** `WorkoutMediaStore` é o único que grava em `exercise_media/` e `progress_photos/` e o único que conhece os limites (50 MB por vídeo, 1 GB no total). Um arquivo novo nasce em `cacheDir` e só entra na pasta definitiva junto com a gravação no banco, então desistir não deixa sobra. `BodyRepository` cuida de medidas e fotos. O vídeo toca dentro do app, com `VideoView`.

**Tech Stack:** Kotlin, Room 2.8.5, Jetpack Compose (Material 3), Navigation Compose, `VideoView`, `MediaMetadataRetriever`, JUnit4 + Robolectric + Roborazzi.

**Spec:** `docs/superpowers/specs/2026-12-24-treino-design.md` (5.2, 5.4 última linha, 5.8, 6) e `docs/superpowers/specs/2026-12-24-treino-ui.md` (0, 2, 4 e 7).

## Global Constraints

- 100% offline, nenhuma dependência nova, nenhuma permissão nova (nem `CAMERA`, nem de galeria). O app não busca título nem baixa nada do link.
- Nenhuma mudança de schema: banco na versão 2, `app/schemas/.../2.json` intacto.
- Peso em gramas; cintura, braço, peito e coxa em milímetros (`Int`). Uma medida por tipo e por dia.
- Vídeo: até 50 MB (50 × 1024 × 1024). Mídias de exercício e fotos de progresso somadas: até 1 GB (1024³). Sem recompressão de vídeo.
- Fotos de progresso nunca saem do app: não entram em `file_paths.xml`, não aparecem em Hoje, Dias, Cérebro ou widget.
- Onde o banco citar um arquivo que não existe, a tela diz que ele não está neste aparelho, sem falhar.
- Textos em pt-BR em `strings.xml`, metadados com vírgula, sem ponto médio. Nenhum hex, raio ou duração literal: `organizerColors`, `Space`, `MaterialTheme.shapes`, `Motion`. Números em `OrganizerTextStyles.numeric`.
- Alvo mínimo 48 dp; 56 dp em botão de largura total. `heightIn`, nunca `height`, em volta de texto. Funciona em 360 dp com `fontScale` 1,3 e 2,0, claro e escuro.
- Estado vazio só depois que o banco respondeu.
- Commits em inglês (Conventional Commits), terminando com `Co-Authored-By: Claude Code <noreply@anthropic.com>`.
- Cada tarefa termina com `./gradlew assembleDebug testDebugUnitTest` passando.

## Review Focus

1. Gravar um vídeo demora mais de 60 s com o bloqueio ligado: ao destravar, o vídeo e o que foi digitado no editor ainda estão lá (Task 4).
2. Celular sem espaço, arquivo da nuvem que falha no meio, vídeo sem tamanho declarado: mensagem clara, nada pela metade na pasta, mídia anterior intacta (Tasks 1 e 4).
3. Ver o vídeo do exercício com música tocando: a música não para (Task 5).
4. Trocar ou remover a mídia e sair sem salvar: a mídia antiga continua (Task 4).
5. Comparar quando uma das fotos não está no aparelho: a outra aparece normalmente, com as duas datas (Task 3).

## Decisões deste plano

- A folha de medidas é "as medidas deste dia": abrir num dia que já tem valores mostra esses valores para corrigir, e apagar o texto de um campo apaga aquela medida. Num dia sem valor, o campo fica vazio com o último valor anterior como dica.
- Faixas aceitas: peso de 20 a 400 kg; as outras de 10 a 300 cm. Uma casa decimal; vírgula ou ponto.
- Fotos de progresso passam pelo `PhotoStore` (1.600 px, JPEG, sem os metadados de local da câmera). Todas as de um envio recebem a data escolhida antes; dá para mudar depois.
- O vídeo toca no app, sem som e em repetição, com botão para ligar o som. Não pede foco de áudio, para não parar a música de quem está treinando. Abrir fora do app com o bloqueio ligado criaria mais uma saída para vigiar.
- Apagar um exercício próprio apaga também a mídia dele, mesmo quando o histórico faz a linha ficar arquivada: não haveria mais tela para liberar esse espaço. Esconder um pronto mantém a mídia.
- Na conta do limite, trocar uma mídia desconta a que vai sair.
- Sobras de um processo morto entre mover o arquivo e gravar no banco são varridas uma vez por abertura do app.

---

### Task 1: Arquivos com limite, e repositório de medidas e fotos

**Files:**
- Create: `data/media/WorkoutMediaStore.kt`, `data/db/BodyDao.kt`, `data/repo/BodyRepository.kt`, `domain/workout/Measurements.kt`
- Modify: `data/db/AppDatabase.kt` (`abstract fun body(): BodyDao`), `AppContainer.kt` (`val workoutMedia`, `val body`), `App.kt` (varredura em segundo plano, depois de `PendingRestore` e fora do início da tela), `data/repo/ExerciseRepository.kt`
- Test: `data/media/WorkoutMediaStoreTest.kt`, `data/repo/BodyRepositoryTest.kt`, `domain/workout/MeasurementsTest.kt`, `data/repo/ExerciseRepositoryTest.kt`

**Interfaces:**
- Consumes: `MediaDirs`, `PhotoStore`, `BodyMeasurementEntity`, `ProgressPhotoEntity`, `ExerciseMediaKind`, `LogicalDay`.
- Produces:

```kotlin
const val MAX_VIDEO_BYTES = 50L * 1024 * 1024
const val MAX_WORKOUT_MEDIA_BYTES = 1024L * 1024 * 1024

/** Arquivo já validado, ainda em `cacheDir/media_draft/`. */
data class StagedMedia(val path: String, val kind: ExerciseMediaKind, val bytes: Long)
sealed interface StageResult {
    data class Ready(val media: StagedMedia) : StageResult
    data object VideoTooLarge : StageResult
    data object Unreadable : StageResult      // falha de leitura, arquivo que não é foto nem vídeo
    data object NoSpace : StageResult         // disco cheio
}
class MediaQuotaException : IOException()

class WorkoutMediaStore(filesDir: File, cacheDir: File, maxVideoBytes: Long = MAX_VIDEO_BYTES, maxTotalBytes: Long = MAX_WORKOUT_MEDIA_BYTES) {
    /** PHOTO ou VIDEO pelo tipo do conteúdo. Para de copiar ao passar do limite. */
    suspend fun stage(source: Uri, resolver: ContentResolver): StageResult
    suspend fun usedBytes(): Long
    fun exerciseFile(name: String): File
    fun progressFile(name: String): File
    /** Move para a pasta definitiva e chama [record] com o nome novo; se [record] falhar, desfaz. Depois apaga [replacing]. */
    suspend fun <T> commitExercise(staged: StagedMedia, replacing: String?, record: suspend (name: String) -> T): T   // lança MediaQuotaException
    suspend fun <T> commitProgress(staged: StagedMedia, record: suspend (name: String) -> T): T                      // lança MediaQuotaException
    suspend fun deleteExercise(name: String)
    suspend fun deleteProgress(name: String)
    fun discard(staged: StagedMedia)
    /** Apaga das duas pastas o que [cited] não cita, e rascunhos com mais de 1 dia. Usa o mesmo Mutex de `commit*`. */
    suspend fun sweep(cited: suspend () -> Set<String>)
}

data class Measurement(val day: LocalDate, val metric: BodyMetric, val value: Int)
data class ProgressPhoto(val id: Long, val day: LocalDate, val fileName: String)
class BodyRepository(db: AppDatabase, media: WorkoutMediaStore, clock: Clock) {
    fun observe(metric: BodyMetric): Flow<List<Measurement>>              // mais antiga primeiro
    fun observeLatest(): Flow<Map<BodyMetric, Measurement>>
    suspend fun ofDay(day: LocalDate): Map<BodyMetric, Int>
    suspend fun latestBefore(day: LocalDate): Map<BodyMetric, Int>
    suspend fun saveDay(day: LocalDate, values: Map<BodyMetric, Int?>)     // null apaga; ausente não mexe; uma transação
    suspend fun delete(day: LocalDate, metric: BodyMetric)
    fun observePhotos(): Flow<List<ProgressPhoto>>                         // dia mais recente primeiro; no dia, a mais nova primeiro
    suspend fun addPhoto(day: LocalDate, staged: StagedMedia)
    suspend fun movePhoto(id: Long, day: LocalDate)
    suspend fun deletePhoto(id: Long)                                       // linha, depois arquivo
}

// Measurements.kt
fun parseMeasurement(metric: BodyMetric, text: String): Int?               // "82,5" → 82_500 g ou 825 mm; fora da faixa ou inválido → null
fun formatMeasurement(metric: BodyMetric, value: Int): String              // "82,5 kg", "91 cm"
```

`ExerciseRepository`: `suspend fun setMedia(id: Long, kind: ExerciseMediaKind?, value: String?)`; `delete` limpa a mídia e apaga o arquivo depois do commit.

Regras:
- Nome definitivo: UUID mais a extensão do tipo (`jpg`, `mp4`, `webm`, `3gp`; outro contêiner de vídeo usa `mp4`), sempre aceito por `isValidPhotoName` do backup.
- Foto passa pelo `PhotoStore`; vídeo é copiado como está e precisa ter faixa de vídeo legível (`MediaMetadataRetriever`), senão `Unreadable`.
- O tamanho declarado só serve para recusar antes; quem decide é a contagem ao copiar.
- A varredura não roda enquanto existir `restore_pending/` ou alguma pasta `.bak` em `filesDir`: nesse estado a pasta pode não corresponder ao banco aberto, e apagar o que ele não cita perderia arquivos da pessoa.

- [ ] **Step 1: testes que falham**
  - `WorkoutMediaStoreTest`: `stage_videoAtLimit_isAccepted`; `stage_videoOneByteOver_isRefusedAndLeavesNothing`; `stage_unknownSize_stopsAtLimit`; `stage_readFailure_leavesNothing`; `stage_textFile_isUnreadable`; `commit_movesAndNamesValidForBackup` (o nome passa por um backup de verdade, ida e volta); `commit_recordFails_keepsOldAndRemovesNew`; `commit_replacing_deletesOldOnlyAfterRecord`; `commit_overTotal_throwsAndChangesNothing`; `commit_replacing_discountsOld`; `usedBytes_sumsBothFolders`; `sweep_removesOnlyUncited`; `sweep_waitsForCommit`; `sweep_whileRestorePendingOrBak_deletesNothing`.
  - `BodyRepositoryTest`: `saveDay_sameDayTwice_replaces`; `saveDay_nullDeletes_absentKeeps`; `latest_isByDayNotInsertion`; `latestBefore_ignoresSameDay`; `photos_order`; `deletePhoto_missingFile_stillRemovesRow`; `addPhoto_overQuota_addsNothing`.
  - `MeasurementsTest`: `parse_commaAndDot`; `parse_outOfRange_isNull` (19,9 kg; 400,1 kg; 9 cm; 301 cm); `parse_twoDecimals_isRounded` (82,46 → 82.500 g); `format_dropsZeroDecimal`.
  - `ExerciseRepositoryTest`: `delete_ownWithHistory_removesMediaKeepsHistory`; `setHidden_keepsMedia`; `delete_withLink_deletesNoFile`.
- [ ] **Step 2:** rodar as quatro classes e ver falhar.
- [ ] **Step 3:** implementar.
- [ ] **Step 4:** `./gradlew assembleDebug testDebugUnitTest`. Esperado: BUILD SUCCESSFUL, 0 falhas.
- [ ] **Step 5:** commit `feat: store body measurements and workout media within limits`.

### Task 2: Medidas

**Files:**
- Create: `feature/training/body/BodyScreen.kt`, `BodyViewModel.kt`, `MeasurementSheet.kt`, `MeasurementHistoryScreen.kt`
- Modify: `feature/training/TrainingScreen.kt` (`ListItemRow` "Medidas"), `feature/training/TrainingLabels.kt` (`BodyMetric.labelRes`: Peso, Cintura, Braço, Peito, Coxa), `ui/nav/AppNav.kt`, `strings.xml`
- Test: `feature/training/body/BodyScreenTest.kt`, `MeasurementSheetTest.kt`, `ui/nav/AppNavTest.kt`

**Interfaces:**
- Consumes: Task 1; `LineChart`, `LinePoint` (plano 18).
- Produces: rotas `BodyRoute`, `MeasurementHistoryRoute(metric: BodyMetric)`; `BodyScreen(container, onBack, onOpenMetric: (BodyMetric) -> Unit, onOpenPhotos: () -> Unit)`.

Comportamento:
- Tela "Medidas": Peso com último valor, data e `LineChart` "Peso (kg)" (sem recorde: `recordIndex = null`); as outras com algum valor em `ListItemRow` "Cintura", "91 cm, 18/12"; "Registrar medidas" 56 dp cheio.
- Vazio: "Registre a primeira medida para acompanhar a mudança", com "Registrar medidas".
- Tocar numa medida (Peso também): gráfico e lista do mais recente ao mais antigo. Tocar numa linha abre a folha daquele dia; "Apagar" no menu da linha, com Desfazer e "Medida apagada" (padrão `flushPending`).
- Folha (`skipPartiallyExpanded`): data (hoje por padrão, seletor do Material até hoje) e cinco campos com teclado decimal e unidade escrita. Dica "Último: 82,5 kg". Mudar a data recarrega só os campos em que a pessoa não mexeu. "Salvar" desativado até haver mudança válida. Valor fora da faixa: "Confira o valor: de 20 a 400 kg" no campo, mantendo o texto.
- Fechar a folha com algo digitado pergunta "Descartar as medidas?". Girar a tela e bloquear o app mantêm o digitado.
- Descrição do gráfico para o TalkBack: "Peso. De 84 kg em outubro a 82,5 kg em dezembro, 9 medidas. Último, 82,5 kg em 18/12." Sem julgar se subir ou descer é bom.

- [ ] **Step 1: testes que falham:** `body_loading_isNotEmpty`; `body_empty_offersRegister`; `body_onlyWaist_showsNoEmptyChart`; `body_weightChart_isOneNode`; `sheet_saveDisabledUntilChange`; `sheet_dayWithValues_isPrefilled`; `sheet_clearingField_deletesMeasurement`; `sheet_changingDate_keepsTypedFields`; `sheet_outOfRange_showsErrorKeepingText`; `sheet_doubleTapSave_savesOnce`; `sheet_dismissWithText_asks`; `sheet_rotation_keepsText`; `history_deleteUndo_restores`; `history_deleteLeaving_writes`; `font2_at360dp_noClipping`.
- [ ] **Step 2:** rodar e ver falhar.
- [ ] **Step 3:** implementar.
- [ ] **Step 4:** `./gradlew assembleDebug testDebugUnitTest`. Esperado: BUILD SUCCESSFUL, 0 falhas.
- [ ] **Step 5:** commit `feat: track body measurements`.

### Task 3: Fotos de progresso e comparação

**Files:**
- Create: `feature/training/body/ProgressPhotosScreen.kt`, `ProgressPhotosViewModel.kt`, `PhotoCompareScreen.kt`, `ui/common/LocalImage.kt`
- Modify: `feature/training/body/BodyScreen.kt` (`ListItemRow` "Fotos de progresso", "12 fotos, última em 18/12"), `feature/brain/notes/PhotoViewerScreen.kt` (extrair o conteúdo com zoom para uso comum), `feature/brain/notes/CameraCapture.kt` (mover para `ui/common` se for reutilizado), `ui/nav/AppNav.kt`, `strings.xml`
- Test: `feature/training/body/ProgressPhotosScreenTest.kt`, `PhotoCompareScreenTest.kt`, `ui/nav/AppNavTest.kt`

**Interfaces:**
- Consumes: Task 1.
- Produces:

```kotlin
/** Decodifica fora da thread principal, no tamanho pedido. Arquivo ausente ou ilegível: caixa `surfaceHigh`, ícone e [missingText]. */
@Composable fun LocalImage(file: File, description: String?, missingText: String, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Crop)
/** Zoom e arraste de uma imagem, cada uso com o próprio estado. */
@Composable fun ZoomableImage(file: File, description: String, missingText: String, modifier: Modifier = Modifier)
```

  Rotas `ProgressPhotosRoute`, `ProgressPhotoRoute(id: Long)` e `PhotoCompareRoute(firstId: Long, secondId: Long)`, as duas últimas `fullWidth = true`.

Comportamento:
- Grade por data com cabeçalho `heading()` ("18 de dezembro", com o ano se não for o atual), células quadradas com 8 dp entre elas, no mínimo 3 por linha em 360 dp. TalkBack: "Foto de 12 de dezembro, 2 de 3".
- "Adicionar fotos": folha com data (hoje por padrão, até hoje), "Câmera" e "Galeria" (seletor de fotos do sistema, até 10 de uma vez). Arquivo temporário da câmera é apagado em sucesso, cancelamento e falha. Falha parcial: "2 fotos não puderam ser adicionadas". Limite: "As mídias do treino chegaram a 1 GB. Apague vídeos ou fotos para adicionar outras." Sem app de câmera: "Nenhum app de câmera encontrado".
- Rodapé: "320 MB de 1 GB usados por fotos e vídeos do treino".
- Foto aberta: data, zoom, menu `More` com "Mudar data" e "Apagar" (volta para a grade com Desfazer, "Foto apagada").
- "Comparar" (só com duas ou mais) ativa a seleção: contador "1 de 2", check visível em cada célula marcada, `Role.Checkbox`. Marcar a segunda libera "Comparar" embaixo; uma terceira não entra. Voltar sai da seleção.
- Comparação: lado a lado em qualquer orientação, mais antiga à esquerda (mesma data: a adicionada antes), data completa sob cada uma, zoom independente, Voltar 48 dp.
- Foto ausente: "Esta foto não está neste aparelho", com a data.
- Vazio: "Tire uma foto de vez em quando, na mesma luz e posição, para comparar depois.", com "Adicionar fotos".

- [ ] **Step 1: testes que falham:** `photos_groupedByDay`; `photos_cellDescription`; `add_usesChosenDay`; `add_partialFailure_saysHowMany`; `add_overQuota_showsMessage`; `camera_cancel_deletesTemp`; `camera_absent_showsMessage`; `delete_undo_keepsFile`; `delete_leavingScreen_removesFile`; `moveDay_regroups`; `compare_hiddenWithOnePhoto`; `compare_thirdIsNotAdded`; `compare_oldestOnLeft`; `compare_missingFile_showsOtherAndBothDates`; `compare_zoomIsIndependent`; `selection_survivesRotation`; `noteViewer_stillWorks`; `font2_at360dp_noClipping`.
- [ ] **Step 2:** rodar e ver falhar.
- [ ] **Step 3:** implementar.
- [ ] **Step 4:** `./gradlew assembleDebug testDebugUnitTest`. Esperado: BUILD SUCCESSFUL, 0 falhas.
- [ ] **Step 5:** commit `feat: add progress photos with side by side comparison`.

### Task 4: Mídia no editor de exercício

> Retirada do escopo em 25/12 a pedido do usuário. O código foi revertido.

**Files:**
- Create: `feature/training/exercises/ExerciseMediaSection.kt`, `feature/training/exercises/CaptureShortVideo.kt`
- Modify: `ExerciseEditorScreen.kt`, `ExerciseEditorViewModel.kt`, `ExerciseListScreen.kt` (ícone de mídia na linha), `strings.xml`
- Test: `feature/training/exercises/ExerciseMediaSectionTest.kt`, `ExerciseEditorViewModelTest.kt`, `CaptureShortVideoTest.kt`

**Interfaces:**
- Consumes: Task 1; `LocalImage` (Task 3).
- Produces:

```kotlin
/** ACTION_VIDEO_CAPTURE com EXTRA_VIDEO_QUALITY = 0, EXTRA_DURATION_LIMIT = 30 e saída no FileProvider (`camera/`). */
class CaptureShortVideo : ActivityResultContract<Uri, Boolean>()
sealed interface MediaDraft { data object None : MediaDraft; data class Saved(val kind: ExerciseMediaKind, val value: String) : MediaDraft; data class New(val staged: StagedMedia) : MediaDraft; data class Link(val url: String) : MediaDraft }
fun normalizeExerciseLink(text: String): String?   // só http/https com domínio; sem esquema recebe https://; outro esquema → null
```

Comportamento:
- Seção "Vídeo, foto ou link", depois da anotação. Vazia: três ações de contorno, "Gravar ou fotografar" (abre a escolha "Vídeo de até 30 s" ou "Foto"), "Escolher do aparelho" (fotos e vídeos), "Usar link".
- Com mídia: miniatura 16:9 (quadro do vídeo com ícone play; link mostra o domínio), "Trocar", "Remover" e "320 MB de 1 GB".
- Nada muda no exercício até "Salvar". Sair sem salvar descarta o rascunho e mantém a mídia antiga. O rascunho entra na pergunta de mudanças não salvas.
- O rascunho sobrevive a girar a tela, à câmera derrubar o processo e ao bloqueio. Se o arquivo do rascunho sumiu do cache: "O arquivo se perdeu. Escolha de novo.", sem salvar pela metade.
- Enquanto copia: progresso indeterminado e "Salvar" desativado; dá para cancelar.
- Mensagens: "Este vídeo passa de 50 MB. Corte o vídeo e tente de novo."; a do limite de 1 GB (Task 3); "Não foi possível abrir este arquivo"; "O celular está sem espaço"; "Use um link que comece com http ou https"; "Nenhum app de câmera encontrado".
- Arquivo ausente: "Este vídeo não está neste aparelho" (ou "Esta foto…"), com "Escolher outro".
- O diálogo de apagar exercício próprio com mídia diz também "O vídeo ou a foto dele também são apagados."
- Linha da lista com mídia: ícone play, foto ou link, lido como "com vídeo", "com foto" ou "com link".

- [ ] **Step 1: testes que falham:** `leaveWithoutSaving_keepsOldMediaAndDeletesDraft`; `save_newVideo_replacesOld`; `remove_thenSave_deletesFile`; `remove_thenLeave_keepsFile`; `newExercise_withMedia_savesBoth`; `save_quotaExceeded_keepsEverythingTyped`; `videoTooLarge_showsMessage`; `copying_blocksSaveAndCanBeCancelled`; `link_withoutScheme_getsHttps`; `link_otherScheme_isRefused` (`javascript:`, `file:`, `intent:`); `lostDraft_asksAgain`; `draft_survivesRecreationAfterCamera`; `captureIntent_hasLimits`; `missingFile_offersAnother`; `font2_at360dp_noClipping`.
- [ ] **Step 2:** rodar e ver falhar.
- [ ] **Step 3:** implementar.
- [ ] **Step 4:** `./gradlew assembleDebug testDebugUnitTest`. Esperado: BUILD SUCCESSFUL, 0 falhas.
- [ ] **Step 5:** commit `feat: attach a video, photo or link to an exercise`.

### Task 5: Ver a mídia durante o treino

> Retirada do escopo em 25/12 a pedido do usuário. As capturas 43 a 47 (medidas e fotos de progresso) passam para o plano 17, Task 8.

**Files:**
- Create: `feature/training/exercises/ExerciseMediaScreen.kt`
- Modify: tela do treino em andamento (nome do exercício, plano 17), `ui/lock/LockedWorkoutHost.kt`, `ui/nav/AppNav.kt`, `strings.xml`, `app/src/test/java/com/personalorganizer/screenshots/ReadmeScreenshots.kt`
- Test: `feature/training/exercises/ExerciseMediaScreenTest.kt`, `ui/lock/LockedWorkoutHostTest.kt`, teste da tela do treino

**Interfaces:**
- Consumes: Tasks 1, 3 e 4.
- Produces: `ExerciseMediaRoute(exerciseId: Long)` (`fullWidth = true`); `@Composable fun ExerciseMediaScreen(exerciseId: Long, container: AppContainer, onBack: () -> Unit)`.

Comportamento:
- No treino, exercício com mídia tem o nome como botão (48 dp, ícone play, foto ou link), lido como "Supino reto, ver vídeo". Link abre fora do app; sem navegador: "Nenhum app abre este link". Sem mídia, o nome não é botão.
- Vídeo: abre tocando, sem som, em repetição, ajustado à tela sem cortar; tocar pausa e continua; botão "Ligar som" e "Desligar som". `setAudioFocusRequest(AUDIOFOCUS_NONE)`. Pausa em `ON_STOP` e solta o player ao sair.
- O descanso continua contando e avisa normalmente com o vídeo aberto. Voltar retorna ao treino na mesma posição.
- Com o app bloqueado, a mídia abre dentro do `LockedWorkoutHost`, e Voltar retorna ao treino. O host só mostra mídia de exercícios do treino em andamento.
- Arquivo ausente ou que o aparelho não toca: caixa com a frase da Task 4 ou "Este aparelho não toca este vídeo", sem fechar a tela.

- [ ] **Step 1: testes que falham:** `name_withoutMedia_isNotButton`; `name_withVideo_opensMedia`; `link_opensOutside`; `link_noBrowser_showsMessage`; `video_startsMutedWithoutAudioFocus`; `video_missing_showsMessage`; `video_playbackError_showsMessage`; `back_returnsToSamePlace`; `locked_mediaOpensInsideHost_andBackReturns`; `locked_exerciseOutsideWorkout_isRefused`; `swapPicker_doesNotOfferMedia`.
- [ ] **Step 2:** rodar e ver falhar.
- [ ] **Step 3:** implementar.
- [ ] **Step 4:** capturas `43-medidas`, `44-medidas-escuro`, `45-registrar-medidas-fonte-grande`, `46-fotos-progresso`, `47-comparar-fotos`, `48-midia-exercicio` (imagens geradas no teste, nunca fotos de pessoas); rodar `./gradlew recordRoborazziDebug -Pscreenshots`, abrir cada PNG novo e corrigir o que estiver cortado, desalinhado ou sem contraste.
- [ ] **Step 5:** `./gradlew assembleDebug testDebugUnitTest`. Esperado: BUILD SUCCESSFUL, 0 falhas.
- [ ] **Step 6:** commit `feat: show exercise media during the workout`.

## Verificação final

- [ ] `./gradlew assembleDebug testDebugUnitTest` com 0 falhas e `./gradlew lintDebug` só com os 3 erros `UseAppTint` antigos.
- [ ] `git diff --stat` não toca em `app/schemas/` nem em `file_paths.xml`; o manifesto não ganhou permissão.
- [ ] Backup com um vídeo, uma foto de exercício e uma de progresso, restaurado: as três telas abrem as mídias.
- [ ] Revisão da branch inteira do plano num modelo diferente do que implementou.
- [ ] Anotado para antes de publicar, em aparelho real: gravar vídeo com o bloqueio ligado, tocar o vídeo com música no fone, câmera de um Samsung ou Xiaomi.

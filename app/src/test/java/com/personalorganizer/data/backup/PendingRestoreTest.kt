package com.personalorganizer.data.backup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class PendingRestoreTest {
    private lateinit var filesDir: File
    private lateinit var dbFile: File
    private lateinit var staging: File

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        filesDir = context.filesDir
        dbFile = context.getDatabasePath("organizer.db").also { it.parentFile?.mkdirs() }
        staging = File(filesDir, "restore_pending")
        // dados atuais
        dbFile.writeBytes(byteArrayOf(1, 1, 1))
        File(filesDir, "photos").mkdirs()
        File(filesDir, "photos/atual.jpg").writeBytes(byteArrayOf(2))
        File(filesDir, "datastore").mkdirs()
        File(filesDir, "datastore/settings.preferences_pb").writeBytes(byteArrayOf(3))
        File(filesDir, "datastore/secure.preferences_pb").writeBytes(byteArrayOf(4))
    }

    private fun stageFiles(ready: Boolean, photos: Boolean = true, settings: Boolean = true) {
        staging.mkdirs()
        File(staging, "organizer.db").writeBytes(byteArrayOf(9, 9))
        if (photos) {
            File(staging, "photos").mkdirs()
            File(staging, "photos/nova.jpg").writeBytes(byteArrayOf(8))
        }
        if (settings) {
            File(staging, "datastore").mkdirs()
            File(staging, "datastore/settings.preferences_pb").writeBytes(byteArrayOf(7))
        }
        if (ready) File(staging, "READY").writeBytes(ByteArray(0))
    }

    @Test
    fun stagingWithoutReadyIsDiscardedAndCurrentDataStays() {
        stageFiles(ready = false)

        PendingRestore.applyIfPresent(filesDir, dbFile)

        assertFalse(staging.exists())
        assertContentEquals(byteArrayOf(1, 1, 1), dbFile.readBytes())
        assertTrue(File(filesDir, "photos/atual.jpg").exists())
        assertContentEquals(byteArrayOf(3), File(filesDir, "datastore/settings.preferences_pb").readBytes())
    }

    @Test
    fun noStagingDoesNothing() {
        PendingRestore.applyIfPresent(filesDir, dbFile)
        assertContentEquals(byteArrayOf(1, 1, 1), dbFile.readBytes())
    }

    @Test
    fun readyStagingReplacesDatabasePhotosAndSettings() {
        File(dbFile.path + "-journal").writeBytes(byteArrayOf(5))
        stageFiles(ready = true)

        PendingRestore.applyIfPresent(filesDir, dbFile)

        assertFalse(staging.exists())
        assertContentEquals(byteArrayOf(9, 9), dbFile.readBytes())
        assertFalse(File(dbFile.path + "-journal").exists())
        assertEquals(listOf("nova.jpg"), File(filesDir, "photos").list().orEmpty().toList())
        assertContentEquals(byteArrayOf(7), File(filesDir, "datastore/settings.preferences_pb").readBytes())
        // o token nunca é tocado
        assertContentEquals(byteArrayOf(4), File(filesDir, "datastore/secure.preferences_pb").readBytes())
    }

    @Test
    fun settingsAreKeptWhenTheBackupHasNone() {
        stageFiles(ready = true, settings = false)

        PendingRestore.applyIfPresent(filesDir, dbFile)

        assertContentEquals(byteArrayOf(3), File(filesDir, "datastore/settings.preferences_pb").readBytes())
        assertContentEquals(byteArrayOf(9, 9), dbFile.readBytes())
    }

    @Test
    fun backupWithoutPhotosEmptiesThePhotoFolder() {
        stageFiles(ready = true, photos = false)
        File(staging, "photos").mkdirs() // o BackupService sempre deixa a pasta, mesmo vazia

        PendingRestore.applyIfPresent(filesDir, dbFile)

        assertTrue(File(filesDir, "photos").list().orEmpty().isEmpty())
    }

    @Test
    fun readyWithoutDatabaseIsDiscardedAndCurrentDataStays() {
        staging.mkdirs()
        File(staging, "READY").writeBytes(ByteArray(0))

        PendingRestore.applyIfPresent(filesDir, dbFile)

        assertFalse(staging.exists())
        assertContentEquals(byteArrayOf(1, 1, 1), dbFile.readBytes())
        assertTrue(File(filesDir, "photos/atual.jpg").exists())
    }

    @Test
    fun applied_leavesMarkWithTime() {
        stageFiles(ready = true)
        val start = System.currentTimeMillis()

        PendingRestore.applyIfPresent(filesDir, dbFile)

        val appliedAt = assertNotNull(PendingRestore.appliedAt(filesDir))
        assertTrue(appliedAt in start..System.currentTimeMillis(), "$appliedAt")
        assertTrue(File(filesDir, "restore_applied").exists())
        PendingRestore.clearApplied(filesDir)
        assertNull(PendingRestore.appliedAt(filesDir))
        // Ilegível vale o horário atual: o treino restaurado ainda precisa ser encerrado.
        File(filesDir, "restore_applied").writeText("??")
        assertTrue(assertNotNull(PendingRestore.appliedAt(filesDir)) >= start)
    }

    @Test
    fun failedOrDiscarded_leavesNoMark() {
        stageFiles(ready = true)
        PendingRestore.applyIfPresent(filesDir, dbFile, failCopyOf("organizer.db"))
        assertNull(PendingRestore.appliedAt(filesDir))

        stageFiles(ready = false)
        PendingRestore.applyIfPresent(filesDir, dbFile)
        assertNull(PendingRestore.appliedAt(filesDir))
    }

    private val failingCopy = { _: File, _: File -> throw java.io.IOException("sem espaço") }

    private fun failCopyOf(name: String): (File, File) -> Unit = { source, target ->
        if (source.name == name) throw java.io.IOException("sem espaço")
        source.copyTo(target, overwrite = true)
    }

    private fun assertCurrentDataIsIntact() {
        assertContentEquals(byteArrayOf(1, 1, 1), dbFile.readBytes())
        assertTrue(File(filesDir, "photos/atual.jpg").exists())
        assertContentEquals(byteArrayOf(3), File(filesDir, "datastore/settings.preferences_pb").readBytes())
        assertFalse(File(dbFile.path + ".restore_tmp").exists())
        assertFalse(File(filesDir, "datastore/settings.preferences_pb.restore_tmp").exists())
    }

    private fun assertGivenUp() {
        assertFalse(staging.exists())
        assertTrue(PendingRestore.hasFailureToReport(filesDir))
    }

    /** Dias depois a tentativa poderia dar certo e trocar tudo o que foi registrado nesse meio tempo. */
    @Test
    fun aFailedRestoreIsNotRetriedOnTheNextStart() {
        stageFiles(ready = true)

        PendingRestore.applyIfPresent(filesDir, dbFile, failCopyOf("organizer.db"))

        assertCurrentDataIsIntact()
        assertGivenUp()
        // no próximo início há espaço, e mesmo assim nada é aplicado
        PendingRestore.applyIfPresent(filesDir, dbFile)
        assertCurrentDataIsIntact()
        assertEquals(listOf("atual.jpg"), File(filesDir, "photos").list().orEmpty().toList())
        assertFalse(staging.exists())
    }

    @Test
    fun aFailedRestoreIsReportedOnce() {
        assertFalse(PendingRestore.hasFailureToReport(filesDir))
        stageFiles(ready = true)
        PendingRestore.applyIfPresent(filesDir, dbFile, failingCopy)

        // fica registrada entre um início e outro, até a pessoa ver
        PendingRestore.applyIfPresent(filesDir, dbFile)
        assertTrue(PendingRestore.hasFailureToReport(filesDir))

        PendingRestore.acknowledgeFailure(filesDir)

        assertFalse(PendingRestore.hasFailureToReport(filesDir))
        PendingRestore.applyIfPresent(filesDir, dbFile)
        assertFalse(PendingRestore.hasFailureToReport(filesDir))
    }

    @Test
    fun aSuccessfulRestoreClearsTheNoticeOfAnEarlierFailure() {
        stageFiles(ready = true)
        PendingRestore.applyIfPresent(filesDir, dbFile, failingCopy)
        stageFiles(ready = true)

        PendingRestore.applyIfPresent(filesDir, dbFile)

        assertContentEquals(byteArrayOf(9, 9), dbFile.readBytes())
        assertFalse(PendingRestore.hasFailureToReport(filesDir))
    }

    @Test
    fun failingSettingsCopyKeepsEverything() {
        stageFiles(ready = true)

        PendingRestore.applyIfPresent(filesDir, dbFile, failCopyOf("settings.preferences_pb"))

        assertCurrentDataIsIntact()
        assertGivenUp()
    }

    @Test
    fun everyCopyFailingKeepsEverything() {
        stageFiles(ready = true)

        PendingRestore.applyIfPresent(filesDir, dbFile, failingCopy)

        assertCurrentDataIsIntact()
    }

    @Test
    fun successLeavesNoTemporaryFilesAndNoPhotoBackup() {
        stageFiles(ready = true)

        PendingRestore.applyIfPresent(filesDir, dbFile)

        assertFalse(File(filesDir, "photos.bak").exists())
        assertFalse(File(dbFile.path + ".restore_tmp").exists())
        assertFalse(File(filesDir, "datastore/settings.preferences_pb.restore_tmp").exists())
    }

    @Test
    fun processDiedRightAfterThePhotoRenameKeepsTheNewPhotos() {
        // Estado em disco: fotos novas no lugar, fotos antigas em photos.bak, sem stagedPhotos e sem PHOTOS_DONE.
        stageFiles(ready = true, photos = false)
        File(filesDir, "photos").deleteRecursively()
        File(filesDir, "photos").mkdirs()
        File(filesDir, "photos/nova.jpg").writeBytes(byteArrayOf(8))
        File(filesDir, "photos.bak").mkdirs()
        File(filesDir, "photos.bak/atual.jpg").writeBytes(byteArrayOf(2))

        PendingRestore.applyIfPresent(filesDir, dbFile)

        assertEquals(listOf("nova.jpg"), File(filesDir, "photos").list().orEmpty().toList())
        assertContentEquals(byteArrayOf(9, 9), dbFile.readBytes())
        assertFalse(File(filesDir, "photos.bak").exists())
        assertFalse(staging.exists())
    }

    @Test
    fun processDiedBetweenTheTwoPhotoRenamesFinishesTheSwap() {
        // photos já virou photos.bak, mas as fotos novas ainda estão em staging.
        stageFiles(ready = true)
        File(filesDir, "photos").renameTo(File(filesDir, "photos.bak"))

        PendingRestore.applyIfPresent(filesDir, dbFile)

        assertEquals(listOf("nova.jpg"), File(filesDir, "photos").list().orEmpty().toList())
        assertFalse(File(filesDir, "photos.bak").exists())
        assertContentEquals(byteArrayOf(9, 9), dbFile.readBytes())
    }

    @Test
    fun processDiedAfterPhotosDoneNeverTouchesThePhotosAgain() {
        stageFiles(ready = true, photos = false)
        File(staging, "PHOTOS_DONE").writeBytes(ByteArray(0))
        File(filesDir, "photos").deleteRecursively()
        File(filesDir, "photos").mkdirs()
        File(filesDir, "photos/nova.jpg").writeBytes(byteArrayOf(8))

        PendingRestore.applyIfPresent(filesDir, dbFile)

        assertEquals(listOf("nova.jpg"), File(filesDir, "photos").list().orEmpty().toList())
        assertContentEquals(byteArrayOf(9, 9), dbFile.readBytes())
    }

    @Test
    fun leftoverPhotoBackupWithoutStagingIsCleanedUp() {
        File(filesDir, "photos.bak").mkdirs()
        File(filesDir, "photos.bak/velha.jpg").writeBytes(byteArrayOf(1))

        PendingRestore.applyIfPresent(filesDir, dbFile)

        assertFalse(File(filesDir, "photos.bak").exists())
        assertTrue(File(filesDir, "photos/atual.jpg").exists())
    }

    @Test
    fun oldDatabaseSidecarsAreRemovedOnlyAfterTheNewDatabaseIsInPlace() {
        File(dbFile.path + "-wal").writeBytes(byteArrayOf(5))
        File(dbFile.path + "-shm").writeBytes(byteArrayOf(6))
        stageFiles(ready = true)
        // cópia do banco falha: os sidecars do banco antigo continuam
        PendingRestore.applyIfPresent(filesDir, dbFile, failCopyOf("organizer.db"))
        assertTrue(File(dbFile.path + "-wal").exists())
        assertTrue(File(dbFile.path + "-shm").exists())

        stageFiles(ready = true)
        PendingRestore.applyIfPresent(filesDir, dbFile)
        assertFalse(File(dbFile.path + "-wal").exists())
        assertFalse(File(dbFile.path + "-shm").exists())
    }

    private val mediaDirs = listOf("photos", "exercise_media", "progress_photos")

    private fun write(root: File, path: String) {
        File(root, path).apply { parentFile?.mkdirs() }.writeBytes(byteArrayOf(8))
    }

    private fun filesIn(dir: String) = File(filesDir, dir).list().orEmpty().sorted()

    private fun assertMedia(photos: List<String>, exerciseMedia: List<String>, progressPhotos: List<String>) {
        assertEquals(photos, filesIn("photos"))
        assertEquals(exerciseMedia, filesIn("exercise_media"))
        assertEquals(progressPhotos, filesIn("progress_photos"))
    }

    private fun assertNoFolderBackups() {
        mediaDirs.forEach { assertFalse(File(filesDir, "$it.bak").exists(), "$it.bak") }
    }

    private fun seedCurrentWorkoutMedia() {
        write(filesDir, "exercise_media/atual.mp4")
        write(filesDir, "progress_photos/atual.jpg")
    }

    private fun stageAllFolders() {
        stageFiles(ready = true)
        write(staging, "exercise_media/nova.mp4")
        write(staging, "progress_photos/nova.jpg")
    }

    @Test
    fun swapsTheThreeFolders() {
        seedCurrentWorkoutMedia()
        stageAllFolders()

        PendingRestore.applyIfPresent(filesDir, dbFile)

        assertMedia(listOf("nova.jpg"), listOf("nova.mp4"), listOf("nova.jpg"))
        assertNoFolderBackups()
        assertFalse(staging.exists())
    }

    /** O BackupService deixa as três pastas no staging; num backup da versão 1 as de treino ficam vazias. */
    @Test
    fun aBackupWithoutWorkoutMediaLeavesThoseFoldersEmpty() {
        seedCurrentWorkoutMedia()
        stageFiles(ready = true)
        File(staging, "exercise_media").mkdirs()
        File(staging, "progress_photos").mkdirs()

        PendingRestore.applyIfPresent(filesDir, dbFile)

        assertMedia(listOf("nova.jpg"), emptyList(), emptyList())
        assertNoFolderBackups()
        assertFalse(staging.exists())
    }

    /** Restauração confirmada na versão anterior do app: o staging só tem `photos`. */
    @Test
    fun aStagingFromThePreviousVersionCountsTheMissingFoldersAsEmpty() {
        seedCurrentWorkoutMedia()
        stageFiles(ready = true)

        PendingRestore.applyIfPresent(filesDir, dbFile)

        assertMedia(listOf("nova.jpg"), emptyList(), emptyList())
        assertContentEquals(byteArrayOf(9, 9), dbFile.readBytes())
        assertNoFolderBackups()
        assertFalse(staging.exists())
    }

    @Test
    fun resumesAfterDyingBetweenFolders() {
        // photos já trocada, com a marca gravada.
        stageFiles(ready = true, photos = false)
        File(staging, "PHOTOS_DONE").writeBytes(ByteArray(0))
        File(filesDir, "photos").deleteRecursively()
        write(filesDir, "photos/nova.jpg")
        write(filesDir, "photos.bak/atual.jpg")
        // exercise_media no meio: a atual já virou .bak e a nova ainda está no staging.
        write(filesDir, "exercise_media.bak/atual.mp4")
        write(staging, "exercise_media/nova.mp4")
        // progress_photos intacta.
        write(filesDir, "progress_photos/atual.jpg")
        write(staging, "progress_photos/nova.jpg")

        PendingRestore.applyIfPresent(filesDir, dbFile)

        assertMedia(listOf("nova.jpg"), listOf("nova.mp4"), listOf("nova.jpg"))
        assertContentEquals(byteArrayOf(9, 9), dbFile.readBytes())
        assertNoFolderBackups()
        assertFalse(staging.exists())
    }

    /** Sem pasta anterior não sobra `.bak`: a falta da pasta no staging não pode esvaziar o que foi restaurado. */
    @Test
    fun processDiedAfterSwappingExerciseMediaButBeforeItsMarkKeepsTheRestoredFiles() {
        stageFiles(ready = true, photos = false)
        File(staging, "PHOTOS_DONE").writeBytes(ByteArray(0))
        write(filesDir, "exercise_media/nova.mp4")
        write(staging, "progress_photos/nova.jpg")

        PendingRestore.applyIfPresent(filesDir, dbFile)

        assertMedia(listOf("atual.jpg"), listOf("nova.mp4"), listOf("nova.jpg"))
        assertFalse(staging.exists())
    }

    @Test
    fun processDiedAfterSwappingProgressPhotosButBeforeItsMarkKeepsTheRestoredFiles() {
        stageFiles(ready = true, photos = false)
        File(staging, "PHOTOS_DONE").writeBytes(ByteArray(0))
        File(staging, "EXERCISE_MEDIA_DONE").writeBytes(ByteArray(0))
        write(filesDir, "exercise_media/nova.mp4")
        write(filesDir, "progress_photos/nova.jpg")

        PendingRestore.applyIfPresent(filesDir, dbFile)

        assertMedia(listOf("atual.jpg"), listOf("nova.mp4"), listOf("nova.jpg"))
        assertFalse(staging.exists())
    }

    @Test
    fun processDiedWhileDeletingTheStagingKeepsTheRestoredFiles() {
        stageAllFolders()
        // A exclusão não tem ordem garantida: o processo morre depois de só as marcas saírem.
        PendingRestore.applyIfPresent(filesDir, dbFile, deleteStaging = { dir ->
            dir.listFiles().orEmpty().filter { it.name.endsWith("_DONE") }.forEach { it.delete() }
        })

        PendingRestore.applyIfPresent(filesDir, dbFile)

        assertMedia(listOf("nova.jpg"), listOf("nova.mp4"), listOf("nova.jpg"))
        assertContentEquals(byteArrayOf(9, 9), dbFile.readBytes())
        assertFalse(staging.exists())
    }

    @Test
    fun aFailureKeepsTheCurrentFolders() {
        seedCurrentWorkoutMedia()
        stageAllFolders()

        PendingRestore.applyIfPresent(filesDir, dbFile, failCopyOf("organizer.db"))

        assertMedia(listOf("atual.jpg"), listOf("atual.mp4"), listOf("atual.jpg"))
        assertNoFolderBackups()
        assertGivenUp()
    }

    @Test
    fun leftoverBackupsAreRemovedWhenThereIsNoStaging() {
        seedCurrentWorkoutMedia()
        mediaDirs.forEach { write(filesDir, "$it.bak/velha") }

        PendingRestore.applyIfPresent(filesDir, dbFile)

        assertNoFolderBackups()
        assertMedia(listOf("atual.jpg"), listOf("atual.mp4"), listOf("atual.jpg"))
    }

    private val settingsFile get() = File(filesDir, "datastore/settings.preferences_pb")
    private val dbTmp get() = File(dbFile.path + ".restore_tmp")

    private fun failRenameWhen(fails: (source: File, target: File) -> Boolean): (File, File) -> Unit = { source, target ->
        if (fails(source, target)) throw java.io.IOException("rename")
        replaceFile(source, target)
    }

    private fun failDatabaseRename() = failRenameWhen { _, target -> target == dbFile }

    private fun seedAllAndStage() {
        seedCurrentWorkoutMedia()
        stageAllFolders()
    }

    private fun assertOldDataIsBack() {
        assertMedia(listOf("atual.jpg"), listOf("atual.mp4"), listOf("atual.jpg"))
        assertNoFolderBackups()
        assertContentEquals(byteArrayOf(1, 1, 1), dbFile.readBytes())
        assertContentEquals(byteArrayOf(3), settingsFile.readBytes())
        assertFalse(dbTmp.exists())
        assertGivenUp()
    }

    private fun assertRestored() {
        assertMedia(listOf("nova.jpg"), listOf("nova.mp4"), listOf("nova.jpg"))
        assertNoFolderBackups()
        assertContentEquals(byteArrayOf(9, 9), dbFile.readBytes())
        assertContentEquals(byteArrayOf(7), settingsFile.readBytes())
        assertFalse(staging.exists())
    }

    @Test
    fun aFailingSecondFolderBringsBackAllThree() {
        seedAllAndStage()

        PendingRestore.applyIfPresent(
            filesDir,
            dbFile,
            rename = failRenameWhen { source, _ -> source == File(staging, "exercise_media") },
        )

        assertOldDataIsBack()
    }

    @Test
    fun aFailingDatabaseRenameBringsTheFoldersBack() {
        seedAllAndStage()

        PendingRestore.applyIfPresent(filesDir, dbFile, rename = failDatabaseRename())

        assertOldDataIsBack()
    }

    /** Com o banco já trocado não há volta: as mídias ficam, e só as preferências são refeitas depois. */
    @Test
    fun aFailureAfterTheDatabaseKeepsTheRestoreAndNeverReplacesTheDatabaseAgain() {
        seedAllAndStage()
        File(dbFile.path + "-journal").writeBytes(byteArrayOf(5))

        PendingRestore.applyIfPresent(filesDir, dbFile, rename = failRenameWhen { _, target -> target == settingsFile })

        assertMedia(listOf("nova.jpg"), listOf("nova.mp4"), listOf("nova.jpg"))
        assertContentEquals(byteArrayOf(9, 9), dbFile.readBytes())
        assertContentEquals(byteArrayOf(3), settingsFile.readBytes())
        assertTrue(File(filesDir, "photos.bak/atual.jpg").exists())
        assertFalse(File(dbFile.path + "-journal").exists())

        // o app abriu: o banco ganhou dados e um journal que são do banco novo
        dbFile.writeBytes(byteArrayOf(5, 5))
        File(dbFile.path + "-journal").writeBytes(byteArrayOf(6))
        PendingRestore.applyIfPresent(filesDir, dbFile)

        assertContentEquals(byteArrayOf(5, 5), dbFile.readBytes())
        assertContentEquals(byteArrayOf(6), File(dbFile.path + "-journal").readBytes())
        assertContentEquals(byteArrayOf(7), settingsFile.readBytes())
        assertNoFolderBackups()
        assertFalse(staging.exists())
    }

    /** O app abre o banco novo depois da falha: o journal que aparecer é dele, e apagar o corromperia. */
    @Test
    fun aSidecarThatCannotBeRemovedNeverMakesTheNextStartDeleteTheNewJournal() {
        seedAllAndStage()
        write(dbFile.parentFile!!, dbFile.name + "-wal/preso") // uma pasta não vazia: delete falha

        PendingRestore.applyIfPresent(filesDir, dbFile)

        assertContentEquals(byteArrayOf(9, 9), dbFile.readBytes())
        File(dbFile.path + "-journal").writeBytes(byteArrayOf(6))
        PendingRestore.applyIfPresent(filesDir, dbFile)
        assertContentEquals(byteArrayOf(6), File(dbFile.path + "-journal").readBytes())
        assertContentEquals(byteArrayOf(7), settingsFile.readBytes())
        assertFalse(staging.exists())
    }

    /** A limpeza de uma restauração concluída falhou, e a preparação seguinte caiu por cima da sobra. */
    @Test
    fun aLeftoverCommittingMarkDoesNotSkipTheNextRestore() {
        stageFiles(ready = true)
        PendingRestore.applyIfPresent(filesDir, dbFile, deleteStaging = { dir ->
            dir.listFiles().orEmpty().filter { it.name != "COMMITTING" }.forEach { it.deleteRecursively() }
        })
        dbFile.writeBytes(byteArrayOf(1, 1, 1))
        stageFiles(ready = true)

        PendingRestore.applyIfPresent(filesDir, dbFile)

        assertContentEquals(byteArrayOf(9, 9), dbFile.readBytes())
    }

    @Test
    fun discardThrowsWhenTheStagingCannotBeRemoved() {
        stageFiles(ready = false)
        File(staging, "COMMITTING").writeBytes(ByteArray(0))

        assertFailsWith<java.io.IOException> { PendingRestore.discard(filesDir, dbFile, deleteStaging = {}) }

        assertFalse(File(staging, "COMMITTING").exists())
    }

    @Test
    fun aBackupFolderFoundAtTheStartOfASwapIsNeverDeleted() {
        seedAllAndStage()
        // o .bak tem os arquivos do usuário e o app recriou a pasta depois
        File(filesDir, "exercise_media").renameTo(File(filesDir, "exercise_media.bak"))
        write(filesDir, "exercise_media/recriada.mp4")

        PendingRestore.applyIfPresent(filesDir, dbFile, rename = failDatabaseRename())

        assertMedia(listOf("atual.jpg"), listOf("atual.mp4", "recriada.mp4"), listOf("atual.jpg"))
        assertNoFolderBackups()
    }

    /** Depois do rename do banco nada mais renomeia, menos (sem [markFails]) a marca da restauração abandonada. */
    private fun brokenAfterDatabaseRename(markFails: Boolean = false): (File, File) -> Unit {
        var broken = false
        return failRenameWhen { _, target ->
            if (target == dbFile) broken = true
            broken && (markFails || target.name != "FAILED")
        }
    }

    private fun assertEverythingIsKept() {
        assertTrue(staging.exists())
        assertTrue(File(filesDir, "photos.bak/atual.jpg").exists())
        assertTrue(File(filesDir, "exercise_media.bak/atual.mp4").exists())
        assertTrue(File(filesDir, "progress_photos.bak/atual.jpg").exists())
    }

    @Test
    fun aFailedRestoreWhoseRollbackFailedKeepsEverythingForTheNextStart() {
        seedAllAndStage()

        PendingRestore.applyIfPresent(filesDir, dbFile, rename = brokenAfterDatabaseRename())

        assertEverythingIsKept()
        assertTrue(PendingRestore.hasFailureToReport(filesDir))
        // o próximo início termina de desfazer, sem aplicar o backup
        PendingRestore.applyIfPresent(filesDir, dbFile)
        assertOldDataIsBack()
    }

    @Test
    fun aNoticeSeenBeforeTheRollbackFinishedDoesNotComeBack() {
        seedAllAndStage()
        PendingRestore.applyIfPresent(filesDir, dbFile, rename = brokenAfterDatabaseRename())

        PendingRestore.acknowledgeFailure(filesDir)

        assertFalse(PendingRestore.hasFailureToReport(filesDir))
        assertEverythingIsKept()
        PendingRestore.applyIfPresent(filesDir, dbFile)
        assertMedia(listOf("atual.jpg"), listOf("atual.mp4"), listOf("atual.jpg"))
        assertContentEquals(byteArrayOf(1, 1, 1), dbFile.readBytes())
        assertFalse(staging.exists())
        assertFalse(PendingRestore.hasFailureToReport(filesDir))
    }

    @Test
    fun aRestoreThatCannotBeMarkedAsFailedStillLeavesTheNotice() {
        seedAllAndStage()

        PendingRestore.applyIfPresent(
            filesDir,
            dbFile,
            rename = failRenameWhen { _, target -> target == dbFile || target.name == "FAILED" },
        )

        assertOldDataIsBack()
    }

    /**
     * Se renomear READY para FAILED e a volta falharem juntos, `FAILED` é criado e `READY` sai: os dados atuais
     * (e `.bak`) ficam preservados, o aviso é exibido e o próximo início conclui a volta sem repetir o backup.
     */
    @Test
    fun whenRenameToFailedAndRollbackBothFail_createsFailedAndRemovesReadyWithoutLosingData() {
        seedAllAndStage()

        PendingRestore.applyIfPresent(filesDir, dbFile, rename = brokenAfterDatabaseRename(markFails = true))

        assertEverythingIsKept()
        assertTrue(File(staging, "FAILED").isFile)
        assertFalse(File(staging, PendingRestore.READY).exists())
        assertTrue(PendingRestore.hasFailureToReport(filesDir))

        // Como se o processo tivesse morrido entre criar FAILED e apagar READY: FAILED vence.
        assertTrue(File(staging, PendingRestore.READY).createNewFile())
        PendingRestore.applyIfPresent(filesDir, dbFile)
        assertOldDataIsBack()
    }

    private fun saveAfterTheFailure() = mediaDirs.forEach { write(filesDir, "$it/tirada_depois.jpg") }

    private fun assertOldAndLaterFilesAreThere() {
        assertMedia(
            listOf("atual.jpg", "tirada_depois.jpg"),
            listOf("atual.mp4", "tirada_depois.jpg"),
            listOf("atual.jpg", "tirada_depois.jpg"),
        )
        assertNoFolderBackups()
        assertContentEquals(byteArrayOf(1, 1, 1), dbFile.readBytes())
        assertFalse(staging.exists())
    }

    /** O app abriu com o banco antigo e a pessoa anexou uma foto antes de a volta terminar. */
    @Test
    fun finishingAFailedRollbackKeepsWhatWasSavedSinceTheFailure() {
        seedAllAndStage()
        PendingRestore.applyIfPresent(filesDir, dbFile, rename = brokenAfterDatabaseRename())
        saveAfterTheFailure()

        PendingRestore.finishFailedRestore(filesDir, dbFile)

        assertOldAndLaterFilesAreThere()
    }

    @Test
    fun aProcessDeathWhileFinishingARollbackKeepsWhatWasSavedSinceTheFailure() {
        for (hadWorkoutFolders in listOf(true, false)) {
            for (at in 1..9) {
                clearFiles()
                if (hadWorkoutFolders) seedCurrentWorkoutMedia()
                stageAllFolders()
                PendingRestore.applyIfPresent(filesDir, dbFile, rename = brokenAfterDatabaseRename())
                saveAfterTheFailure()
                var renames = 0
                assertFailsWith<ProcessDeath>("rename $at") {
                    PendingRestore.discard(filesDir, dbFile, rename = { source, target ->
                        if (++renames >= at) throw ProcessDeath()
                        replaceFile(source, target)
                    })
                }

                PendingRestore.applyIfPresent(filesDir, dbFile)

                if (hadWorkoutFolders) {
                    assertOldAndLaterFilesAreThere()
                } else {
                    assertMedia(
                        listOf("atual.jpg", "tirada_depois.jpg"),
                        listOf("tirada_depois.jpg"),
                        listOf("tirada_depois.jpg"),
                    )
                }
            }
        }
    }

    /** Sem pasta antes da restauração não há `.bak` para onde a volta levaria o que veio depois. */
    @Test
    fun aFolderThatDidNotExistBeforeTheRestoreKeepsWhatWasSavedSinceTheFailure() {
        stageAllFolders()
        PendingRestore.applyIfPresent(filesDir, dbFile, rename = brokenAfterDatabaseRename())
        saveAfterTheFailure()

        PendingRestore.finishFailedRestore(filesDir, dbFile)

        assertMedia(listOf("atual.jpg", "tirada_depois.jpg"), listOf("tirada_depois.jpg"), listOf("tirada_depois.jpg"))
        assertNoFolderBackups()
    }

    /** Sobra de um processo que morreu escrevendo a lista, antes de trocar a pasta. */
    @Test
    fun aListLeftHalfWrittenIsRewrittenBeforeTheSwap() {
        seedAllAndStage()
        File(staging, "PHOTOS_FILES").writeText("nov")
        PendingRestore.applyIfPresent(filesDir, dbFile, rename = brokenAfterDatabaseRename())
        saveAfterTheFailure()

        PendingRestore.finishFailedRestore(filesDir, dbFile)

        assertOldAndLaterFilesAreThere()
    }

    private fun swapAllByHandWithoutTheLists() {
        swapAllByHand()
        mediaDirs.forEach { File(staging, "${it.uppercase()}_FILES").delete() }
    }

    /** Trocada pela versão anterior do app, que não anotava o que o backup trouxe. */
    @Test
    fun withoutTheListOfWhatTheBackupBroughtEveryFileIsKept() {
        swapAllByHandWithoutTheLists()
        saveAfterTheFailure()

        PendingRestore.discard(filesDir, dbFile)

        assertMedia(
            listOf("atual.jpg", "nova.jpg", "tirada_depois.jpg"),
            listOf("atual.mp4", "nova.mp4", "tirada_depois.jpg"),
            listOf("atual.jpg", "nova.jpg", "tirada_depois.jpg"),
        )
        assertNoFolderBackups()
        assertFalse(staging.exists())
    }

    @Test
    fun aKeptFileNeverOverwritesOneAlreadyThere() {
        swapAllByHandWithoutTheLists()
        File(filesDir, "photos/atual.jpg").writeBytes(byteArrayOf(5))

        PendingRestore.discard(filesDir, dbFile)

        assertContentEquals(byteArrayOf(2), File(filesDir, "photos/atual.jpg").readBytes())
        val contents = File(filesDir, "photos").listFiles().orEmpty().map { it.readBytes().toList() }
        assertTrue(listOf(5.toByte()) in contents, contents.toString())
    }

    private class ProcessDeath : Error()

    /** O banco falha ao entrar e o processo morre no rename número [at] da volta. */
    private fun dieAtRollbackRename(at: Int): (File, File) -> Unit {
        var rollbackRenames = -1
        return { source, target ->
            if (target == dbFile) {
                rollbackRenames = 0
                throw java.io.IOException("rename")
            }
            if (rollbackRenames >= 0 && target.name != "FAILED" && ++rollbackRenames >= at) throw ProcessDeath()
            replaceFile(source, target)
        }
    }

    private fun clearFiles() {
        filesDir.listFiles().orEmpty().forEach { it.deleteRecursively() }
        setUp()
    }

    private fun resetToCurrentData() {
        clearFiles()
        seedAllAndStage()
    }

    @Test
    fun aProcessThatDiesInTheMiddleOfARollbackFinishesItOnTheNextStart() {
        for (at in 1..6) {
            resetToCurrentData()
            PendingRestore.applyIfPresent(filesDir, dbFile, rename = dieAtRollbackRename(at))

            PendingRestore.applyIfPresent(filesDir, dbFile)

            assertOldDataIsBack()
        }
    }

    /** Morte do processo não é falha: o próximo início continua de onde parou. */
    @Test
    fun aProcessDeathInTheMiddleStillFinishesTheRestore() {
        seedAllAndStage()
        File(filesDir, "photos").renameTo(File(filesDir, "photos.bak"))
        File(staging, "photos").renameTo(File(filesDir, "photos"))
        File(staging, "PHOTOS_DONE").writeBytes(ByteArray(0))
        File(filesDir, "exercise_media").renameTo(File(filesDir, "exercise_media.bak"))

        PendingRestore.applyIfPresent(filesDir, dbFile)

        assertRestored()
        assertFalse(PendingRestore.hasFailureToReport(filesDir))
    }

    /** As três pastas trocadas e marcadas; o banco ainda não entrou. */
    private fun swapAllByHand() {
        seedAllAndStage()
        mediaDirs.forEach {
            File(staging, "${it.uppercase()}_FILES").writeText(File(staging, it).list().orEmpty().joinToString("\n"))
            File(filesDir, it).renameTo(File(filesDir, "$it.bak"))
            File(staging, it).renameTo(File(filesDir, it))
            File(staging, "${it.uppercase()}_DONE").writeBytes(ByteArray(0))
        }
    }

    @Test
    fun processDiedBeforeTheDatabaseRenameIsStillUndoable() {
        swapAllByHand()
        File(staging, "COMMITTING").writeBytes(ByteArray(0))
        dbTmp.writeBytes(byteArrayOf(9, 9))

        PendingRestore.applyIfPresent(filesDir, dbFile, failCopyOf("organizer.db"))

        assertOldDataIsBack()
    }

    @Test
    fun processDiedRightAfterTheDatabaseRenameNeverRollsBack() {
        swapAllByHand()
        File(staging, "COMMITTING").writeBytes(ByteArray(0))
        dbFile.writeBytes(byteArrayOf(9, 9))
        File(dbFile.path + "-journal").writeBytes(byteArrayOf(5))

        PendingRestore.applyIfPresent(filesDir, dbFile, failCopyOf("settings.preferences_pb"))

        assertMedia(listOf("nova.jpg"), listOf("nova.mp4"), listOf("nova.jpg"))
        assertFalse(File(dbFile.path + "-journal").exists())
        assertTrue(File(filesDir, "photos.bak/atual.jpg").exists())
        PendingRestore.applyIfPresent(filesDir, dbFile)
        assertRestored()
    }

    /** O processo morreu criando as pastas de um staging antigo: só a primeira existe. */
    @Test
    fun aHalfFilledStagingFromThePreviousVersionIsCompleted() {
        seedCurrentWorkoutMedia()
        stageFiles(ready = true)
        File(staging, "FILLING_FOLDERS").writeBytes(ByteArray(0))
        File(staging, "exercise_media").mkdirs()

        PendingRestore.applyIfPresent(filesDir, dbFile)

        assertMedia(listOf("nova.jpg"), emptyList(), emptyList())
        assertFalse(staging.exists())
    }

    @Test
    fun aFolderThatCannotBeCreatedInTheStagingStopsTheRestore() {
        seedCurrentWorkoutMedia()
        stageFiles(ready = true)
        File(staging, "FILLING_FOLDERS").writeBytes(ByteArray(0))
        File(staging, "progress_photos").writeBytes(ByteArray(0)) // um arquivo no caminho: mkdirs falha

        PendingRestore.applyIfPresent(filesDir, dbFile)

        assertOldDataIsBack()
    }

    @Test
    fun discardRemovesReadyBeforeTheRestOfTheStaging() {
        stageAllFolders()
        var readyWhenDeleting: Boolean? = null

        PendingRestore.discard(filesDir, dbFile, deleteStaging = {
            readyWhenDeleting = File(it, "READY").exists()
            it.deleteRecursively()
        })

        assertEquals(false, readyWhenDeleting)
        assertFalse(staging.exists())
    }

    @Test
    fun discardUndoesTheSwapsWhenTheDatabaseWasNotReplaced() {
        swapAllByHand()

        PendingRestore.discard(filesDir, dbFile)

        assertMedia(listOf("atual.jpg"), listOf("atual.mp4"), listOf("atual.jpg"))
        assertNoFolderBackups()
        assertFalse(staging.exists())
    }

    @Test
    fun discardThatCannotUndoKeepsTheStagingAndTheBackups() {
        swapAllByHand()

        assertFailsWith<java.io.IOException> {
            PendingRestore.discard(filesDir, dbFile, rename = failRenameWhen { _, _ -> true })
        }

        assertTrue(File(staging, "READY").exists())
        assertTrue(File(filesDir, "photos.bak/atual.jpg").exists())
        assertTrue(File(filesDir, "exercise_media.bak/atual.mp4").exists())
        assertTrue(File(filesDir, "progress_photos.bak/atual.jpg").exists())
    }

    /** A primeira pasta que falha na volta não deixa as outras para trás. */
    @Test
    fun oneFolderThatCannotGoBackDoesNotHoldTheOthers() {
        swapAllByHand()

        assertFailsWith<java.io.IOException> {
            PendingRestore.discard(
                filesDir,
                dbFile,
                rename = failRenameWhen { source, _ -> source == File(filesDir, "exercise_media") },
            )
        }

        assertMedia(listOf("atual.jpg"), listOf("nova.mp4"), listOf("atual.jpg"))
        assertTrue(File(filesDir, "exercise_media.bak/atual.mp4").exists())
        PendingRestore.applyIfPresent(filesDir, dbFile)
        assertRestored()
    }

    @Test
    fun discardAfterTheDatabaseWasReplacedKeepsTheRestoredMedia() {
        swapAllByHand()
        File(staging, "COMMITTING").writeBytes(ByteArray(0))
        dbFile.writeBytes(byteArrayOf(9, 9))

        PendingRestore.discard(filesDir, dbFile)

        assertMedia(listOf("nova.jpg"), listOf("nova.mp4"), listOf("nova.jpg"))
        assertContentEquals(byteArrayOf(9, 9), dbFile.readBytes())
        assertNoFolderBackups()
        assertFalse(staging.exists())
    }
}

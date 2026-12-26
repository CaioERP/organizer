package com.personalorganizer.data.backup

import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class BackupArchiveTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val manifest = BackupManifest(
        format = 1,
        appVersion = "0.9.1",
        dbVersion = 1,
        createdAt = "2026-12-23T21:30:00Z",
        photoCount = 2,
    )

    private fun zipOf(vararg entries: Pair<String, ByteArray>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            entries.forEach { (name, data) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(data)
                zip.closeEntry()
            }
        }
        return bytes.toByteArray()
    }

    private fun manifestBytes(m: BackupManifest = manifest): ByteArray = BackupArchive.encodeManifest(m)

    private fun extract(zip: ByteArray, target: File = tmp.newFolder()): Pair<ExtractResult, File> =
        BackupArchive.extract(ByteArrayInputStream(zip), target) to target

    @Test
    fun roundTripKeepsEveryFile() {
        val db = tmp.newFile("organizer.db").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val settings = tmp.newFile("settings.preferences_pb").apply { writeBytes(byteArrayOf(9, 8)) }
        val photosDir = tmp.newFolder("photos")
        val photoA = File(photosDir, "a.jpg").apply { writeBytes(byteArrayOf(5)) }
        val photoB = File(photosDir, "b.jpg").apply { writeBytes(byteArrayOf(6, 7)) }

        val out = ByteArrayOutputStream()
        BackupArchive.write(out, manifest, db, settings, listOf(photoA, photoB))

        val (result, target) = extract(out.toByteArray())
        val ok = assertIs<ExtractResult.Ok>(result)
        assertEquals(manifest, ok.manifest)
        assertContentEquals(byteArrayOf(1, 2, 3, 4), File(target, "organizer.db").readBytes())
        assertContentEquals(byteArrayOf(9, 8), File(target, "datastore/settings.preferences_pb").readBytes())
        assertContentEquals(byteArrayOf(5), File(target, "photos/a.jpg").readBytes())
        assertContentEquals(byteArrayOf(6, 7), File(target, "photos/b.jpg").readBytes())
    }

    @Test
    fun roundTripWithoutSettingsAndPhotos() {
        val db = tmp.newFile("organizer.db").apply { writeBytes(byteArrayOf(1)) }
        val out = ByteArrayOutputStream()
        BackupArchive.write(out, manifest.copy(photoCount = 0), db, null, emptyList())

        val (result, target) = extract(out.toByteArray())
        assertIs<ExtractResult.Ok>(result)
        assertFalse(File(target, "datastore/settings.preferences_pb").exists())
        assertTrue(File(target, "photos").listFiles().orEmpty().isEmpty())
    }

    @Test
    fun refusesParentTraversalEntry() {
        val zip = zipOf(
            "manifest.json" to manifestBytes(),
            "organizer.db" to byteArrayOf(1),
            "../x" to byteArrayOf(1),
        )
        val (result, target) = extract(zip)
        assertEquals(ExtractResult.NotABackup, result)
        assertFalse(File(target.parentFile, "x").exists())
    }

    @Test
    fun refusesPhotoTraversalEntries() {
        for (name in listOf("photos/../a", "photos/../../databases/x", "photos/a/b", "photos/..", "photos/")) {
            val zip = zipOf(
                "manifest.json" to manifestBytes(),
                "organizer.db" to byteArrayOf(1),
                name to byteArrayOf(1),
            )
            assertEquals(ExtractResult.NotABackup, extract(zip).first, name)
        }
    }

    @Test
    fun refusesHiddenPhoto() {
        val zip = zipOf(
            "manifest.json" to manifestBytes(),
            "organizer.db" to byteArrayOf(1),
            "photos/.hidden" to byteArrayOf(1),
        )
        assertEquals(ExtractResult.NotABackup, extract(zip).first)
    }

    @Test
    fun refusesBackslashAndUnknownEntries() {
        for (name in listOf("photos\\a.jpg", "datastore/secure.preferences_pb", "datastore/backup.preferences_pb", "extra.txt")) {
            val zip = zipOf(
                "manifest.json" to manifestBytes(),
                "organizer.db" to byteArrayOf(1),
                name to byteArrayOf(1),
            )
            assertEquals(ExtractResult.NotABackup, extract(zip).first, name)
        }
    }

    @Test
    fun refusesZipWithoutManifest() {
        val zip = zipOf("organizer.db" to byteArrayOf(1))
        assertEquals(ExtractResult.NotABackup, extract(zip).first)
    }

    @Test
    fun refusesZipWithoutDatabase() {
        val zip = zipOf("manifest.json" to manifestBytes())
        assertEquals(ExtractResult.NotABackup, extract(zip).first)
    }

    @Test
    fun refusesUnknownFormat() {
        val zip = zipOf(
            "manifest.json" to manifestBytes(manifest.copy(format = 2)),
            "organizer.db" to byteArrayOf(1),
        )
        assertEquals(ExtractResult.NotABackup, extract(zip).first)
    }

    @Test
    fun refusesUnparseableManifest() {
        val zip = zipOf(
            "manifest.json" to "isto não é json".toByteArray(),
            "organizer.db" to byteArrayOf(1),
        )
        assertEquals(ExtractResult.NotABackup, extract(zip).first)
    }

    @Test
    fun refusesDatabaseOverTheLimit() {
        val zip = zipOf(
            "manifest.json" to manifestBytes(),
            "organizer.db" to ByteArray(11),
        )
        val result = BackupArchive.extract(ByteArrayInputStream(zip), tmp.newFolder(), maxDbBytes = 10, maxTotalBytes = 1000)
        assertEquals(ExtractResult.NotABackup, result)
    }

    @Test
    fun refusesTotalOverTheLimit() {
        val zip = zipOf(
            "manifest.json" to manifestBytes(),
            "organizer.db" to ByteArray(6),
            "photos/a.jpg" to ByteArray(6),
        )
        val result = BackupArchive.extract(ByteArrayInputStream(zip), tmp.newFolder(), maxDbBytes = 100, maxTotalBytes = 10)
        assertEquals(ExtractResult.NotABackup, result)
    }

    @Test
    fun writeSkipsAPhotoThatVanishedAndCountsOnlyTheWrittenOnes() {
        val db = tmp.newFile("organizer.db").apply { writeBytes(byteArrayOf(1)) }
        val present = tmp.newFile("a.jpg").apply { writeBytes(byteArrayOf(5)) }
        val gone = File(tmp.root, "b.jpg") // nunca criada: sumiu entre a listagem e a cópia

        val out = ByteArrayOutputStream()
        BackupArchive.write(out, manifest.copy(photoCount = 2), db, null, listOf(present, gone))

        val (result, target) = extract(out.toByteArray())
        assertEquals(1, assertIs<ExtractResult.Ok>(result).manifest.photoCount)
        assertEquals(listOf("a.jpg"), File(target, "photos").list().orEmpty().toList())
    }

    @Test
    fun refusesPhotoCountThatDiffersFromTheManifest() {
        val zip = zipOf(
            "manifest.json" to manifestBytes(manifest.copy(photoCount = 3)),
            "organizer.db" to byteArrayOf(1),
            "photos/a.jpg" to byteArrayOf(1),
        )
        assertEquals(ExtractResult.Corrupted, extract(zip).first)
    }

    @Test
    fun refusesMoreEntriesThanTheLimit() {
        val photos = (1..4).map { "photos/$it.jpg" to byteArrayOf(1) }.toTypedArray()
        val zip = zipOf("manifest.json" to manifestBytes(manifest.copy(photoCount = 4)), "organizer.db" to byteArrayOf(1), *photos)
        val result = BackupArchive.extract(ByteArrayInputStream(zip), tmp.newFolder(), maxFiles = 3)
        assertEquals(ExtractResult.NotABackup, result)
    }

    private fun newFile(folder: String, name: String, vararg bytes: Byte): File =
        File(File(tmp.root, folder).apply { mkdirs() }, name).apply { writeBytes(bytes) }

    @Test
    fun roundTripsTheThreeMediaFolders() {
        val db = newFile("source", "organizer.db", 1)
        val photo = newFile("photos", "a.jpg", 5)
        val video = newFile("exercise_media", "v.mp4", 6, 7)
        val progress = newFile("progress_photos", "p.jpg", 8, 9, 10)

        val out = ByteArrayOutputStream()
        BackupArchive.write(out, manifest, db, null, listOf(photo), listOf(video), listOf(progress))

        val (result, target) = extract(out.toByteArray())
        assertEquals(
            manifest.copy(photoCount = 1, exerciseMediaCount = 1, progressPhotoCount = 1),
            assertIs<ExtractResult.Ok>(result).manifest,
        )
        assertContentEquals(byteArrayOf(5), File(target, "photos/a.jpg").readBytes())
        assertContentEquals(byteArrayOf(6, 7), File(target, "exercise_media/v.mp4").readBytes())
        assertContentEquals(byteArrayOf(8, 9, 10), File(target, "progress_photos/p.jpg").readBytes())
    }

    /** O manifest gravado pela versão anterior do app não tem as contagens novas. */
    @Test
    fun acceptsAManifestWithoutTheNewCounts() {
        val old = """{"format":1,"appVersion":"0.10.0","dbVersion":1,"createdAt":"2026-12-23T21:30:00Z","photoCount":1}"""
        val zip = zipOf(
            "organizer.db" to byteArrayOf(1),
            "photos/a.jpg" to byteArrayOf(1),
            "manifest.json" to old.toByteArray(),
        )
        val ok = assertIs<ExtractResult.Ok>(extract(zip).first)
        assertEquals(0, ok.manifest.exerciseMediaCount)
        assertEquals(0, ok.manifest.progressPhotoCount)
    }

    @Test
    fun rejectsAWrongCountInAnyFolder() {
        val right = manifest.copy(photoCount = 1, exerciseMediaCount = 1, progressPhotoCount = 1)
        fun zipWith(m: BackupManifest) = zipOf(
            "organizer.db" to byteArrayOf(1),
            "photos/a.jpg" to byteArrayOf(1),
            "exercise_media/v.mp4" to byteArrayOf(1),
            "progress_photos/p.jpg" to byteArrayOf(1),
            "manifest.json" to manifestBytes(m),
        )
        assertIs<ExtractResult.Ok>(extract(zipWith(right)).first)
        for (wrong in listOf(
            right.copy(photoCount = 2),
            right.copy(exerciseMediaCount = 0),
            right.copy(exerciseMediaCount = 2),
            right.copy(progressPhotoCount = 0),
            right.copy(progressPhotoCount = 2),
        )) {
            assertEquals(ExtractResult.Corrupted, extract(zipWith(wrong)).first, wrong.toString())
        }
    }

    @Test
    fun refusesTraversalInTheWorkoutFolders() {
        for (name in listOf("exercise_media/../a", "exercise_media/a/b", "exercise_media/", "progress_photos/..", "progress_photos/.hidden")) {
            val zip = zipOf(
                "manifest.json" to manifestBytes(),
                "organizer.db" to byteArrayOf(1),
                name to byteArrayOf(1),
            )
            assertEquals(ExtractResult.NotABackup, extract(zip).first, name)
        }
    }

    @Test
    fun extractCountsTheFilesOfTheThreeFoldersTogether() {
        val zip = zipOf(
            "organizer.db" to byteArrayOf(1),
            "photos/a.jpg" to byteArrayOf(1),
            "exercise_media/v.mp4" to byteArrayOf(1),
            "progress_photos/p.jpg" to byteArrayOf(1),
            "manifest.json" to manifestBytes(manifest.copy(photoCount = 1, exerciseMediaCount = 1, progressPhotoCount = 1)),
        )
        val result = BackupArchive.extract(ByteArrayInputStream(zip), tmp.newFolder(), maxFiles = 2)
        assertEquals(ExtractResult.NotABackup, result)
    }

    @Test
    fun refusesToWriteWhatItCouldNotRestore() {
        val db = newFile("source", "organizer.db", 1, 2, 3, 4)
        val settings = newFile("source", "settings.preferences_pb", 9, 8)
        val photos = listOf(newFile("photos", "a.jpg", 1, 2, 3))
        val media = listOf(newFile("exercise_media", "v.mp4", 1, 2, 3))
        val progress = listOf(newFile("progress_photos", "p.jpg", 1, 2, 3))

        fun refused(maxTotalBytes: Long = 1000, maxDbBytes: Long = 1000, maxFiles: Int = 100): BackupTooLargeException {
            val out = ByteArrayOutputStream()
            val error = assertFailsWith<BackupTooLargeException> {
                BackupArchive.write(out, manifest, db, settings, photos, media, progress, maxTotalBytes, maxDbBytes, maxFiles)
            }
            assertEquals(0, out.size(), "nada pode ser escrito")
            return error
        }
        assertEquals(15L, refused(maxTotalBytes = 14).bytes)
        refused(maxDbBytes = 3)
        refused(maxFiles = 2)

        // No limite exato escreve, e o que foi escrito é restaurável com os mesmos limites.
        val out = ByteArrayOutputStream()
        BackupArchive.write(out, manifest, db, settings, photos, media, progress, 15, 4, 3)
        val result = BackupArchive.extract(
            ByteArrayInputStream(out.toByteArray()),
            tmp.newFolder(),
            maxDbBytes = 4,
            maxTotalBytes = 15,
            maxFiles = 3,
        )
        assertIs<ExtractResult.Ok>(result)
    }

    @Test
    fun refusesToWriteSettingsItCouldNotRestore() {
        val db = newFile("source", "organizer.db", 1)
        val settings = newFile("source", "settings.preferences_pb").apply {
            writeBytes(ByteArray(BackupArchive.MAX_SETTINGS_BYTES.toInt() + 1))
        }
        val out = ByteArrayOutputStream()
        assertFailsWith<BackupTooLargeException> { BackupArchive.write(out, manifest, db, settings, emptyList()) }
        assertEquals(0, out.size())
    }

    /** Um arquivo que cresce depois de medido não pode passar do limite: a escrita falha no meio. */
    @Test
    fun stopsWhenAFileGrowsPastTheLimitDuringTheCopy() {
        val db = newFile("source", "organizer.db", 1)
        val video = newFile("exercise_media", "v.mp4", 1, 2)
        var grown = false
        val out = object : OutputStream() {
            override fun write(b: Int) {
                if (!grown) {
                    grown = true
                    video.appendBytes(ByteArray(100))
                }
            }
        }
        assertFailsWith<BackupTooLargeException> {
            BackupArchive.write(out, manifest, db, null, emptyList(), listOf(video), maxTotalBytes = 10)
        }
    }

    @Test
    fun aFileThatVanishesIsSkippedInEveryFolder() {
        val db = newFile("source", "organizer.db", 1)
        val listed = listOf("photos", "exercise_media", "progress_photos").map { folder ->
            listOf(newFile(folder, "fica", 1), newFile(folder, "some", 2))
        }
        listed.forEach { it[1].delete() }

        val out = ByteArrayOutputStream()
        BackupArchive.write(out, manifest, db, null, listed[0], listed[1], listed[2])

        val (result, target) = extract(out.toByteArray())
        val written = assertIs<ExtractResult.Ok>(result).manifest
        assertEquals(listOf(1, 1, 1), listOf(written.photoCount, written.exerciseMediaCount, written.progressPhotoCount))
        assertEquals(listOf("fica"), File(target, "exercise_media").list().orEmpty().toList())
    }

    @Test
    fun refusesSettingsOverTheLimit() {
        val zip = zipOf(
            "manifest.json" to manifestBytes(manifest.copy(photoCount = 0)),
            "organizer.db" to byteArrayOf(1),
            "datastore/settings.preferences_pb" to ByteArray(11),
        )
        val result = BackupArchive.extract(ByteArrayInputStream(zip), tmp.newFolder(), maxSettingsBytes = 10)
        assertEquals(ExtractResult.NotABackup, result)
    }

    @Test
    fun notAZipAtAllIsNotABackup() {
        val (result, _) = extract("só texto".toByteArray())
        assertEquals(ExtractResult.NotABackup, result)
    }

    @Test
    fun truncatedZipIsCorrupted() {
        val db = tmp.newFile("organizer.db").apply { writeBytes(kotlin.random.Random(1).nextBytes(5000)) }
        val out = ByteArrayOutputStream()
        BackupArchive.write(out, manifest, db, null, emptyList())
        val full = out.toByteArray()
        val (result, _) = extract(full.copyOf(full.size / 2))
        assertEquals(ExtractResult.Corrupted, result)
    }

    @Test
    fun mediaEntriesAreNotCompressedWhileDatabaseAndSettingsAre() {
        val repetitive = ByteArray(16 * 1024) { 'A'.code.toByte() }
        val db = newFile("source", "organizer.db").apply { writeBytes(repetitive) }
        val settings = newFile("source", "settings.preferences_pb").apply { writeBytes(repetitive) }
        val photo = newFile("photos", "a.jpg").apply { writeBytes(repetitive) }
        val video = newFile("exercise_media", "v.mp4").apply { writeBytes(repetitive) }
        val progress = newFile("progress_photos", "p.jpg").apply { writeBytes(repetitive) }

        val zipFile = tmp.newFile("backup.zip")
        zipFile.outputStream().use { out ->
            BackupArchive.write(out, manifest, db, settings, listOf(photo), listOf(video), listOf(progress))
        }

        java.util.zip.ZipFile(zipFile).use { zip ->
            val dbEntry = zip.getEntry("organizer.db")
            val settingsEntry = zip.getEntry("datastore/settings.preferences_pb")
            val photoEntry = zip.getEntry("photos/a.jpg")
            val videoEntry = zip.getEntry("exercise_media/v.mp4")
            val progressEntry = zip.getEntry("progress_photos/p.jpg")
            assertTrue(dbEntry.compressedSize < dbEntry.size, "db: ${dbEntry.compressedSize} >= ${dbEntry.size}")
            assertTrue(
                settingsEntry.compressedSize < settingsEntry.size,
                "settings: ${settingsEntry.compressedSize} >= ${settingsEntry.size}",
            )
            assertTrue(photoEntry.compressedSize >= photoEntry.size, "photo: ${photoEntry.compressedSize} < ${photoEntry.size}")
            assertTrue(videoEntry.compressedSize >= videoEntry.size, "video: ${videoEntry.compressedSize} < ${videoEntry.size}")
            assertTrue(
                progressEntry.compressedSize >= progressEntry.size,
                "progress: ${progressEntry.compressedSize} < ${progressEntry.size}",
            )
        }

        val (result, target) = extract(zipFile.readBytes())
        assertIs<ExtractResult.Ok>(result)
        assertContentEquals(repetitive, File(target, "organizer.db").readBytes())
        assertContentEquals(repetitive, File(target, "exercise_media/v.mp4").readBytes())
    }
}

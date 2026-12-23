package com.personalorganizer.data.backup

import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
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
        val result = BackupArchive.extract(ByteArrayInputStream(zip), tmp.newFolder(), maxPhotos = 3)
        assertEquals(ExtractResult.NotABackup, result)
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
}

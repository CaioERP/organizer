package com.personalorganizer

import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.data.db.AppDatabase
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.xmlpull.v1.XmlPullParser
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class BackupRulesTest {
    private data class BackupRule(val action: String, val domain: String, val path: String)

    private fun parseRules(xmlResId: Int, sectionName: String): List<BackupRule> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val parser = context.resources.getXml(xmlResId)
        val rules = mutableListOf<BackupRule>()
        var insideSection = false
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    if (parser.name == sectionName) {
                        insideSection = true
                    } else if (insideSection && (parser.name == "include" || parser.name == "exclude")) {
                        val domain = parser.getAttributeValue(null, "domain").orEmpty()
                        val path = parser.getAttributeValue(null, "path").orEmpty()
                        rules += BackupRule(parser.name, domain, path)
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == sectionName) {
                        insideSection = false
                    }
                }
            }
            event = parser.next()
        }
        return rules
    }

    @Test
    fun includesDatabase() {
        val full = parseRules(R.xml.backup_rules, "full-backup-content")
        val cloud = parseRules(R.xml.data_extraction_rules, "cloud-backup")
        val transfer = parseRules(R.xml.data_extraction_rules, "device-transfer")

        assertTrue(full.any { it.action == "include" && it.domain == "database" })
        assertTrue(cloud.any { it.action == "include" && it.domain == "database" })
        assertTrue(transfer.any { it.action == "include" && it.domain == "database" })
    }

    @Test
    fun excludesMediaFromCloudBackupButTransfersIt() {
        val full = parseRules(R.xml.backup_rules, "full-backup-content")
        val cloud = parseRules(R.xml.data_extraction_rules, "cloud-backup")
        val transfer = parseRules(R.xml.data_extraction_rules, "device-transfer")

        for (dir in listOf("photos", "exercise_media", "progress_photos")) {
            for (rules in listOf(full, cloud)) {
                assertTrue(rules.none { it.domain == "file" && it.path.startsWith(dir) }, dir)
            }
            assertTrue(BackupRule("include", "file", "$dir/") in transfer, dir)
        }
    }

    @Test
    fun excludesSecureDatastore() {
        val full = parseRules(R.xml.backup_rules, "full-backup-content")
        val cloud = parseRules(R.xml.data_extraction_rules, "cloud-backup")
        val transfer = parseRules(R.xml.data_extraction_rules, "device-transfer")

        val expected = BackupRule("exclude", "file", "datastore/secure.preferences_pb")
        assertTrue(expected in full)
        assertTrue(expected in cloud)
        assertTrue(expected in transfer)

        val datastoreInclude = BackupRule("include", "file", "datastore/")
        assertTrue(datastoreInclude in full)
        assertTrue(datastoreInclude in cloud)
        assertTrue(datastoreInclude in transfer)
    }

    @Test
    fun bothFormatsMatch() {
        val full = parseRules(R.xml.backup_rules, "full-backup-content")
        val cloud = parseRules(R.xml.data_extraction_rules, "cloud-backup")
        val transfer = parseRules(R.xml.data_extraction_rules, "device-transfer")

        val common = setOf(
            BackupRule("include", "database", "."),
            BackupRule("include", "sharedpref", "."),
            BackupRule("include", "file", "datastore/"),
            BackupRule("exclude", "file", "datastore/secure.preferences_pb"),
            BackupRule("exclude", "file", "datastore/backup.preferences_pb"),
        )
        val media = setOf(
            BackupRule("include", "file", "photos/"),
            BackupRule("include", "file", "exercise_media/"),
            BackupRule("include", "file", "progress_photos/"),
        )
        assertEquals(full, cloud)
        assertEquals(common, cloud.toSet())
        assertEquals(common + media, transfer.toSet())
    }

    /** O vídeo de um exercício pode abrir fora do app; as fotos de progresso nunca saem dele. */
    @Test
    fun fileProviderNeverSharesProgressPhotos() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val parser = context.resources.getXml(R.xml.file_paths)
        val shared = mutableListOf<Pair<String, String>>()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name != "paths") {
                shared += parser.name to parser.getAttributeValue(null, "path").orEmpty()
            }
            event = parser.next()
        }

        assertEquals(
            setOf("cache-path" to "camera/", "files-path" to "photos/", "files-path" to "exercise_media/"),
            shared.toSet(),
        )
    }

    @Test
    fun manifestAllowsBackup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val flags = context.applicationInfo.flags
        assertTrue((flags and ApplicationInfo.FLAG_ALLOW_BACKUP) != 0)
    }

    @Test
    fun journalModeIsNotWal() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = AppDatabase.build(context)
        try {
            val writable = db.openHelper.writableDatabase
            assertFalse(writable.isWriteAheadLoggingEnabled)
            val cursor = writable.query("PRAGMA journal_mode")
            cursor.use {
                assertTrue(it.moveToFirst())
                // On Android devices JournalMode.TRUNCATE yields "truncate"; Robolectric's SQLite shadow uses "memory".
                assertNotEquals("wal", it.getString(0).lowercase())
            }
        } finally {
            db.close()
        }
    }
}

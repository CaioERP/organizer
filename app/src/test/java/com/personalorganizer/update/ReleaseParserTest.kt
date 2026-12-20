package com.personalorganizer.update

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ReleaseParserTest {
    @Test
    fun parsesTagNotesAndApk() {
        val json = """
            {
              "tag_name": "v1.2.0",
              "draft": false,
              "prerelease": false,
              "body": "- Melhoria 1\n- Melhoria 2",
              "assets": [
                {
                  "name": "checksums.txt",
                  "browser_download_url": "https://github.com/o/r/releases/download/v1.2.0/checksums.txt",
                  "url": "https://api.github.com/repos/o/r/releases/assets/1",
                  "size": 128
                },
                {
                  "name": "personal-organizer-1.2.0.apk",
                  "browser_download_url": "https://github.com/o/r/releases/download/v1.2.0/personal-organizer-1.2.0.apk",
                  "url": "https://api.github.com/repos/o/r/releases/assets/2",
                  "size": 12345678
                }
              ]
            }
        """.trimIndent()

        val info = parseLatestRelease(json)
        assertNotNull(info)
        assertEquals("1.2.0", info.version)
        assertEquals("- Melhoria 1\n- Melhoria 2", info.notes)
        assertEquals(
            "https://github.com/o/r/releases/download/v1.2.0/personal-organizer-1.2.0.apk",
            info.apkUrl,
        )
        assertEquals(
            "https://api.github.com/repos/o/r/releases/assets/2",
            info.apkApiUrl,
        )
        assertEquals(12345678L, info.sizeBytes)
    }

    @Test
    fun noApk_isNull() {
        val json = """
            {
              "tag_name": "v1.2.0",
              "draft": false,
              "prerelease": false,
              "body": "Notas",
              "assets": [
                {
                  "name": "source.zip",
                  "browser_download_url": "https://example.com/source.zip",
                  "url": "https://api.github.com/repos/o/r/releases/assets/1",
                  "size": 100
                }
              ]
            }
        """.trimIndent()

        assertNull(parseLatestRelease(json))
    }

    @Test
    fun twoApks_isNull() {
        val json = """
            {
              "tag_name": "v1.2.0",
              "draft": false,
              "prerelease": false,
              "body": "Notas",
              "assets": [
                {
                  "name": "app-arm64.apk",
                  "browser_download_url": "https://example.com/app-arm64.apk",
                  "url": "https://api.github.com/repos/o/r/releases/assets/1",
                  "size": 100
                },
                {
                  "name": "app-x86.apk",
                  "browser_download_url": "https://example.com/app-x86.apk",
                  "url": "https://api.github.com/repos/o/r/releases/assets/2",
                  "size": 100
                }
              ]
            }
        """.trimIndent()

        assertNull(parseLatestRelease(json))
    }

    @Test
    fun draft_isNull() {
        val json = """
            {
              "tag_name": "v1.2.0",
              "draft": true,
              "prerelease": false,
              "body": "Rascunho",
              "assets": [
                {
                  "name": "app.apk",
                  "browser_download_url": "https://example.com/app.apk",
                  "url": "https://api.github.com/repos/o/r/releases/assets/1",
                  "size": 100
                }
              ]
            }
        """.trimIndent()

        assertNull(parseLatestRelease(json))
    }

    @Test
    fun prerelease_isNull() {
        val json = """
            {
              "tag_name": "v1.2.0",
              "draft": false,
              "prerelease": true,
              "body": "Beta",
              "assets": [
                {
                  "name": "app.apk",
                  "browser_download_url": "https://example.com/app.apk",
                  "url": "https://api.github.com/repos/o/r/releases/assets/1",
                  "size": 100
                }
              ]
            }
        """.trimIndent()

        assertNull(parseLatestRelease(json))
    }

    @Test
    fun invalidJson_isNull() {
        assertNull(parseLatestRelease("{not json"))
    }
}

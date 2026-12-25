package com.personalorganizer.ui.common

import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class CameraFileTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun newCameraFile_isUniqueAndInsideCacheCameraDir() {
        val cache = tempFolder.newFolder("cache")
        val a = newCameraFile(cache)
        val b = newCameraFile(cache)

        assertNotEquals(a, b)
        assertEquals(File(cache, "camera"), a.parentFile)
    }

    @Test
    fun newCameraFile_sweepsStaleLeftovers() {
        val cache = tempFolder.newFolder("cache2")
        val dir = File(cache, "camera").apply { mkdirs() }
        val stale = File(dir, "old.jpg").apply {
            writeBytes(byteArrayOf(1))
            setLastModified(System.currentTimeMillis() - 3L * 24 * 60 * 60 * 1000)
        }
        val fresh = File(dir, "fresh.jpg").apply { writeBytes(byteArrayOf(1)) }

        newCameraFile(cache)

        assertFalse(stale.exists())
        assertTrue(fresh.exists())
    }
}

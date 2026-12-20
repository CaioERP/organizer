package com.personalorganizer.data.photos

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.exifinterface.media.ExifInterface
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.FileOutputStream
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class PhotoStoreTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var photosDir: File
    private lateinit var store: PhotoStore

    @Before
    fun setUp() {
        photosDir = File(tempFolder.root, "photos")
        store = PhotoStore(photosDir)
    }

    private fun createJpeg(width: Int, height: Int, orientation: Int? = null): File {
        val file = tempFolder.newFile("src_${width}x${height}_${orientation ?: 0}.jpg")
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565)
        bmp.eraseColor(Color.rgb(40, 120, 200))
        FileOutputStream(file).use { out ->
            assertTrue(bmp.compress(Bitmap.CompressFormat.JPEG, 90, out))
        }
        bmp.recycle()
        if (orientation != null) {
            val exif = ExifInterface(file)
            exif.setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString())
            exif.saveAttributes()
        }
        return file
    }

    @Test
    fun save_downscalesTo1600() {
        val src = createJpeg(4000, 3000)
        val stored = src.inputStream().use { input ->
            store.save(input) { src.inputStream() }
        }
        assertEquals(1600, stored.width)
        assertEquals(1200, stored.height)
        val savedFile = store.file(stored.fileName)
        assertTrue(savedFile.exists())
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(savedFile.absolutePath, opts)
        assertEquals(1600, opts.outWidth)
        assertEquals(1200, opts.outHeight)
    }

    @Test
    fun save_keepsSmallImages() {
        val src = createJpeg(800, 600)
        val stored = src.inputStream().use { input ->
            store.save(input) { src.inputStream() }
        }
        assertEquals(800, stored.width)
        assertEquals(600, stored.height)
    }

    @Test
    fun save_appliesExifRotation() {
        val src = createJpeg(4000, 3000, ExifInterface.ORIENTATION_ROTATE_90)
        val stored = src.inputStream().use { input ->
            store.save(input) { src.inputStream() }
        }
        assertEquals(1200, stored.width)
        assertEquals(1600, stored.height)
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(store.file(stored.fileName).absolutePath, opts)
        assertEquals(1200, opts.outWidth)
        assertEquals(1600, opts.outHeight)
    }

    @Test
    fun delete_removesFile() {
        val src = createJpeg(400, 300)
        val stored = src.inputStream().use { input ->
            store.save(input) { src.inputStream() }
        }
        val saved = store.file(stored.fileName)
        assertTrue(saved.exists())

        store.delete(stored.fileName)
        assertFalse(saved.exists())
    }
}

package com.personalorganizer.feature.training.exercises

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class CaptureShortVideoTest {
    private val context: Context by lazy { ApplicationProvider.getApplicationContext() }

    @Test
    fun captureIntent_hasLimits() {
        val contract = CaptureShortVideo()
        val output = Uri.parse("content://com.personalorganizer.app.debug.fileprovider/camera_photos/v.mp4")

        val intent = contract.createIntent(context, output)

        assertEquals(MediaStore.ACTION_VIDEO_CAPTURE, intent.action)
        assertEquals(0, intent.getIntExtra(MediaStore.EXTRA_VIDEO_QUALITY, -1))
        assertEquals(30, intent.getIntExtra(MediaStore.EXTRA_DURATION_LIMIT, -1))
        assertEquals(
            output,
            IntentCompat.getParcelableExtra(intent, MediaStore.EXTRA_OUTPUT, Uri::class.java),
        )
        assertTrue((intent.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION) != 0)
    }

    @Test
    fun parseResult_checksActivityResultOk() {
        val contract = CaptureShortVideo()
        assertTrue(contract.parseResult(Activity.RESULT_OK, null))
        assertFalse(contract.parseResult(Activity.RESULT_CANCELED, null))
    }
}

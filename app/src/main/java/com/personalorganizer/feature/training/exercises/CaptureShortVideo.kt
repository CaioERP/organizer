package com.personalorganizer.feature.training.exercises

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import androidx.activity.result.contract.ActivityResultContract

/** ACTION_VIDEO_CAPTURE com EXTRA_VIDEO_QUALITY = 0, EXTRA_DURATION_LIMIT = 30 e saída no FileProvider (`camera/`). */
class CaptureShortVideo : ActivityResultContract<Uri, Boolean>() {
    override fun createIntent(context: Context, input: Uri): Intent =
        Intent(MediaStore.ACTION_VIDEO_CAPTURE)
            .putExtra(MediaStore.EXTRA_OUTPUT, input)
            .putExtra(MediaStore.EXTRA_VIDEO_QUALITY, 0)
            .putExtra(MediaStore.EXTRA_DURATION_LIMIT, 30)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)

    override fun parseResult(resultCode: Int, intent: Intent?): Boolean =
        resultCode == Activity.RESULT_OK
}

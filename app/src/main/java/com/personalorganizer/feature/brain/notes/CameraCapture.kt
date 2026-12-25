package com.personalorganizer.feature.brain.notes

import java.io.File

/**
 * Handles the camera result for the temp file at [path] (a String so it survives activity
 * recreation in saveable state). Cancelled or missing captures are deleted right away; a
 * successful one is imported and the temp file is deleted once the import has read it.
 */
internal fun handleCameraResult(path: String?, success: Boolean, vm: NoteEditorViewModel) {
    if (path == null) return
    val file = File(path)
    if (!success || !file.exists()) {
        file.delete()
        return
    }
    vm.importPhoto(onFinished = { file.delete() }) { file.inputStream() }
}

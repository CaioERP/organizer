package com.personalorganizer.feature.brain.notes

import java.io.File
import java.util.UUID

private const val CAMERA_DIR = "camera"
private const val STALE_AFTER_MS = 24L * 60 * 60 * 1000

/**
 * Creates the temp file the camera app writes into. Leftovers from a process that died mid-capture
 * (older than a day) are swept here, so cleanup never depends on `deleteOnExit`.
 */
internal fun newCameraFile(cacheDir: File): File {
    val dir = File(cacheDir, CAMERA_DIR).apply { mkdirs() }
    val cutoff = System.currentTimeMillis() - STALE_AFTER_MS
    dir.listFiles().orEmpty()
        .filter { it.isFile && it.lastModified() < cutoff }
        .forEach { it.delete() }
    return File(dir, "${UUID.randomUUID()}.jpg")
}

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

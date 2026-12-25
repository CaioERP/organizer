package com.personalorganizer.ui.common

import java.io.File
import java.util.UUID

private const val CAMERA_DIR = "camera"
private const val STALE_AFTER_MS = 24L * 60 * 60 * 1000

/**
 * Cria o arquivo temporário em `cacheDir/camera/` onde o app de câmera grava a foto ou o vídeo.
 * Sobras de processos encerrados no meio da captura (mais antigas que 1 dia) são limpas aqui.
 */
fun newCameraFile(cacheDir: File, extension: String = "jpg"): File {
    val dir = File(cacheDir, CAMERA_DIR).apply { mkdirs() }
    val cutoff = System.currentTimeMillis() - STALE_AFTER_MS
    dir.listFiles().orEmpty()
        .filter { it.isFile && it.lastModified() < cutoff }
        .forEach { it.delete() }
    return File(dir, "${UUID.randomUUID()}.$extension")
}

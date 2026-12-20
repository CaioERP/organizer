package com.personalorganizer.data.photos

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.UUID
import kotlin.math.roundToInt

data class StoredPhoto(
    val fileName: String,
    val width: Int,
    val height: Int,
)

class PhotoStore(private val dir: File) {
    fun save(input: InputStream, exifSource: () -> InputStream?): StoredPhoto {
        dir.mkdirs()
        val tempFile = File.createTempFile("import_", ".tmp", dir)
        try {
            FileOutputStream(tempFile).use { out ->
                input.copyTo(out)
            }

            val orientation = readOrientation(exifSource, tempFile)

            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(tempFile.absolutePath, boundsOpts)
            require(boundsOpts.outWidth > 0 && boundsOpts.outHeight > 0) {
                "Imagem inválida"
            }

            val maxOriginal = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
            var sampleSize = 1
            while (maxOriginal / (sampleSize * 2) >= MAX_SIDE) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = BitmapFactory.decodeFile(tempFile.absolutePath, decodeOpts)
                ?: throw IllegalArgumentException("Não foi possível decodificar a imagem")

            var scaled: Bitmap = decoded
            var oriented: Bitmap = decoded
            try {
                val longest = maxOf(decoded.width, decoded.height)
                scaled = if (longest > MAX_SIDE) {
                    val ratio = MAX_SIDE.toDouble() / longest.toDouble()
                    val targetW = (decoded.width * ratio).roundToInt().coerceAtLeast(1)
                    val targetH = (decoded.height * ratio).roundToInt().coerceAtLeast(1)
                    Bitmap.createScaledBitmap(decoded, targetW, targetH, true)
                } else {
                    decoded
                }
                if (scaled !== decoded) {
                    decoded.recycle()
                }

                val matrix = exifMatrix(orientation)
                oriented = if (!matrix.isIdentity) {
                    Bitmap.createBitmap(scaled, 0, 0, scaled.width, scaled.height, matrix, true)
                } else {
                    scaled
                }
                if (oriented !== scaled) {
                    scaled.recycle()
                }

                val fileName = "${UUID.randomUUID()}.jpg"
                val dest = file(fileName)
                FileOutputStream(dest).use { out ->
                    check(oriented.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)) {
                        "Falha ao salvar imagem"
                    }
                }
                return StoredPhoto(
                    fileName = fileName,
                    width = oriented.width,
                    height = oriented.height,
                )
            } finally {
                if (!oriented.isRecycled) oriented.recycle()
                if (!scaled.isRecycled) scaled.recycle()
                if (!decoded.isRecycled) decoded.recycle()
            }
        } finally {
            if (tempFile.exists()) {
                tempFile.delete()
            }
        }
    }

    fun file(fileName: String): File {
        require(
            fileName.isNotBlank() &&
                !fileName.contains('/') &&
                !fileName.contains('\\') &&
                fileName != "." &&
                fileName != "..",
        ) { "Nome de arquivo inválido: $fileName" }
        return File(dir, fileName)
    }

    fun delete(fileName: String) {
        val target = file(fileName)
        if (target.exists()) {
            target.delete()
        }
    }

    private fun readOrientation(exifSource: () -> InputStream?, fallbackFile: File): Int {
        val fromSource = runCatching {
            exifSource()?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            }
        }.getOrNull()
        if (fromSource != null && fromSource != ExifInterface.ORIENTATION_UNDEFINED) {
            return fromSource
        }
        return runCatching {
            ExifInterface(fallbackFile).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    }

    private fun exifMatrix(orientation: Int): Matrix = Matrix().apply {
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                postRotate(90f)
                postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                postRotate(270f)
                postScale(-1f, 1f)
            }
        }
    }

    companion object {
        const val MAX_SIDE = 1600
        const val JPEG_QUALITY = 80
    }
}

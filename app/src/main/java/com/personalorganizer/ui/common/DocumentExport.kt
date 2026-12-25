package com.personalorganizer.ui.common

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.io.OutputStream

/**
 * Abre o destino da exportação truncando: com "w" alguns provedores deixam o fim do arquivo anterior. Quem
 * não aceita "wt" é aberto com "w".
 */
fun openForExport(open: (mode: String) -> OutputStream?): OutputStream? = try {
    open("wt")
} catch (_: Exception) {
    open("w")
}

/**
 * Devolve o tamanho em bytes do documento segundo [OpenableColumns.SIZE], ou `null` quando desconhecido,
 * ausente, negativo ou quando a consulta falha.
 */
fun queryDocumentSize(resolver: ContentResolver, uri: Uri): Long? = try {
    resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
        val col = cursor.getColumnIndex(OpenableColumns.SIZE)
        if (col >= 0 && cursor.moveToFirst() && !cursor.isNull(col)) {
            cursor.getLong(col).takeIf { it >= 0L }
        } else {
            null
        }
    }
} catch (_: Exception) {
    null
}

/** Apaga um documento quando a gravação falha, se o provedor permitir. */
fun deleteDocumentSafely(resolver: ContentResolver, uri: Uri) {
    try {
        DocumentsContract.deleteDocument(resolver, uri)
    } catch (_: Exception) {
        // Melhor esforço: alguns provedores não suportam exclusão.
    }
}

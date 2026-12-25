package com.personalorganizer.ui.common

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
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

/** Apaga um documento recém-criado quando a gravação falha, se o provedor permitir. */
fun deleteDocumentSafely(resolver: ContentResolver, uri: Uri) {
    try {
        DocumentsContract.deleteDocument(resolver, uri)
    } catch (_: Exception) {
        // Melhor esforço: alguns provedores não suportam exclusão.
    }
}

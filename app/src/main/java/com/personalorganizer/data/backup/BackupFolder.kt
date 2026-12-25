package com.personalorganizer.data.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

data class FolderFile(val name: String, val id: String)

class FolderOutput(val file: FolderFile, val stream: OutputStream)

/** A pasta escolhida pelo usuário para os backups. Separada do serviço para dar para trocar nos testes. */
interface BackupFolder {
    /** Verdadeiro se o app ainda tem permissão de leitura e escrita nessa pasta. */
    fun hasAccess(treeUri: String): Boolean

    fun displayName(treeUri: String): String?

    /** Cria o arquivo na pasta e devolve a saída. Lança [IOException] se não der. */
    fun create(treeUri: String, fileName: String): FolderOutput

    /** Lança [IOException] se a pasta não respondeu: uma lista vazia quer dizer pasta sem arquivos. */
    fun list(treeUri: String): List<FolderFile>

    /** Abre o arquivo para leitura. Lança se não der. */
    fun open(file: FolderFile): InputStream

    fun delete(file: FolderFile): Boolean
}

/** Implementação sobre o Storage Access Framework (`DocumentsContract`), sem dependências extras. */
class SafBackupFolder(context: Context) : BackupFolder {
    private val resolver = context.applicationContext.contentResolver

    override fun hasAccess(treeUri: String): Boolean {
        val uri = Uri.parse(treeUri)
        return resolver.persistedUriPermissions.any {
            it.uri == uri && it.isReadPermission && it.isWritePermission
        }
    }

    override fun displayName(treeUri: String): String? = runCatching {
        val uri = Uri.parse(treeUri)
        val doc = DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri))
        resolver.query(doc, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }.getOrNull()

    override fun create(treeUri: String, fileName: String): FolderOutput {
        val uri = Uri.parse(treeUri)
        val parent = DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri))
        val doc = DocumentsContract.createDocument(resolver, parent, "application/zip", fileName)
            ?: throw IOException("Não deu para criar $fileName na pasta")
        val stream = resolver.openOutputStream(doc)
        if (stream == null) {
            try {
                DocumentsContract.deleteDocument(resolver, doc)
            } catch (_: Exception) {
                // melhor esforço
            }
            throw IOException("Não deu para abrir $fileName para escrita")
        }
        return FolderOutput(FolderFile(fileName, doc.toString()), stream)
    }

    override fun list(treeUri: String): List<FolderFile> {
        val uri = Uri.parse(treeUri)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri))
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        )
        val result = mutableListOf<FolderFile>()
        val answer = resolver.query(children, projection, null, null, null)
            ?: throw IOException("A pasta não respondeu")
        answer.use { cursor ->
            while (cursor.moveToNext()) {
                val docId = cursor.getString(0)
                val name = cursor.getString(1) ?: continue
                result += FolderFile(name, DocumentsContract.buildDocumentUriUsingTree(uri, docId).toString())
            }
        }
        return result
    }

    override fun open(file: FolderFile): InputStream =
        resolver.openInputStream(Uri.parse(file.id)) ?: throw IOException("Não deu para abrir ${file.name}")

    override fun delete(file: FolderFile): Boolean =
        runCatching { DocumentsContract.deleteDocument(resolver, Uri.parse(file.id)) }.getOrDefault(false)
}

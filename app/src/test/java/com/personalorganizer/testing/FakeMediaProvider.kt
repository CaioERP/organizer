package com.personalorganizer.testing

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import org.robolectric.Robolectric
import java.io.File

/** Origem de mídia para os testes: tipo, tamanho declarado e conteúdo de cada URI. */
class FakeMediaProvider : ContentProvider() {
    private data class Source(val type: String?, val file: File?, val declaredSize: Long?)

    private val sources = mutableMapOf<Uri, Source>()

    /** [file] null serve para um URI cujo conteúdo o teste registra direto no `ContentResolver`. */
    fun add(name: String, type: String?, file: File? = null, declaredSize: Long? = null): Uri {
        val uri = Uri.parse("content://$AUTHORITY/$name")
        sources[uri] = Source(type, file, declaredSize)
        return uri
    }

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String? = sources[uri]?.type

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
        ParcelFileDescriptor.open(sources[uri]?.file, ParcelFileDescriptor.MODE_READ_ONLY)

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor = MatrixCursor(arrayOf(OpenableColumns.SIZE)).apply { addRow(arrayOf<Any?>(sources[uri]?.declaredSize)) }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0

    companion object {
        private const val AUTHORITY = "com.personalorganizer.test.media"

        fun install(): FakeMediaProvider = Robolectric.setupContentProvider(FakeMediaProvider::class.java, AUTHORITY)
    }
}

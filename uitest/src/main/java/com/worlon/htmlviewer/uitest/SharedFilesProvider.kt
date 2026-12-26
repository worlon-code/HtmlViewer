package com.worlon.htmlviewer.uitest

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File

/** Serves the files that a test puts in [folder], as another app's share would. */
class SharedFilesProvider : ContentProvider() {

    override fun onCreate() = true

    private fun fileFor(uri: Uri) = File(folder(context!!), uri.lastPathSegment!!)

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
        ParcelFileDescriptor.open(fileFor(uri), ParcelFileDescriptor.parseMode(mode))

    override fun query(
        uri: Uri, projection: Array<out String>?, selection: String?,
        selectionArgs: Array<out String>?, sortOrder: String?
    ): Cursor {
        val file = fileFor(uri)
        val columns = (projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE))
            .filter { it == OpenableColumns.DISPLAY_NAME || it == OpenableColumns.SIZE }
        return MatrixCursor(columns.toTypedArray()).apply {
            addRow(columns.map { if (it == OpenableColumns.SIZE) file.length() else file.name })
        }
    }

    override fun getType(uri: Uri): String = uri.getQueryParameter("type") ?: "text/html"
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0

    companion object {
        fun folder(context: android.content.Context) =
            File(context.filesDir, "shared").apply { mkdirs() }

        fun uriFor(name: String, type: String): Uri = Uri.Builder().scheme("content")
            .authority("com.worlon.htmlviewer.uitest.files").appendPath(name)
            .appendQueryParameter("type", type).build()
    }
}

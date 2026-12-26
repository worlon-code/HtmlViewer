package com.worlon.htmlviewer.data

import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/** Saves what a page offers into the phone's Downloads folder. */
class Downloads(context: Context) {

    private val context = context.applicationContext

    suspend fun save(name: String, mimeType: String, open: () -> InputStream): String = withContext(Dispatchers.IO) {
        try {
            val clean = FileNames.clean(name)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) saveWithMediaStore(clean, mimeType, open) else saveFile(clean, open)
        } catch (e: FileProblem) {
            throw e
        } catch (e: SecurityException) {
            throw FileProblem("Couldn't save \"$name\", because the app has no permission for the Downloads folder.", e)
        } catch (e: Exception) {
            throw FileProblem("Couldn't save \"$name\".", e)
        }
    }

    private fun saveWithMediaStore(name: String, mimeType: String, open: () -> InputStream): String {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw FileProblem("The Downloads folder did not take the file.")
        try {
            val out = resolver.openOutputStream(uri) ?: throw FileProblem("The Downloads folder did not take the file.")
            copy(open, out)
            resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        // Android picks another name when this one is taken.
        return resolver.query(uri, arrayOf(MediaStore.Downloads.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: name
    }

    @Suppress("DEPRECATION") // The new way starts with Android 10.
    private fun saveFile(name: String, open: () -> InputStream): String {
        val folder = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        folder.mkdirs()
        val file = File(folder, FileNames.unique(name) { File(folder, it).exists() })
        try {
            copy(open, file.outputStream())
        } catch (e: Exception) {
            file.delete()
            throw e
        }
        return file.name
    }

    private fun copy(open: () -> InputStream, out: OutputStream) {
        out.use { target -> open().use { it.copyTo(target) } }
    }

    /** Hands a file on the internet to Android's own downloads, which show their progress and go on by themselves. */
    fun fetch(url: String, name: String, mimeType: String?, userAgent: String?, cookies: String?) {
        val request = DownloadManager.Request(Uri.parse(url))
            .setTitle(name)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
        if (mimeType != null) request.setMimeType(mimeType)
        if (userAgent != null) request.addRequestHeader("User-Agent", userAgent)
        if (cookies != null) request.addRequestHeader("Cookie", cookies)
        val manager = context.getSystemService(DownloadManager::class.java)
            ?: throw FileProblem("This phone can't download files.")
        manager.enqueue(request)
    }
}

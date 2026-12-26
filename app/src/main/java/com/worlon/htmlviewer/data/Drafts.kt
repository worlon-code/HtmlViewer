package com.worlon.htmlviewer.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/** Unsaved text of one file. [baseHash] tells which content of the file it was made from. */
class Draft(val baseHash: String, val text: String)

/** Keeps unsaved text safe while Android closes the app in the background. */
class Drafts(context: Context) {

    private val folder = File(context.applicationContext.filesDir, "drafts")

    suspend fun read(uri: Uri): Draft? = withContext(Dispatchers.IO) {
        val file = fileOf(uri)
        if (!file.exists()) return@withContext null
        val content = runCatching { file.readText() }.getOrNull() ?: return@withContext null
        val end = content.indexOf('\n')
        if (end < 0) null else Draft(content.substring(0, end), content.substring(end + 1))
    }

    suspend fun write(uri: Uri, draft: Draft) = withContext(Dispatchers.IO) {
        runCatching {
            folder.mkdirs()
            val new = File(folder, "new-${System.nanoTime()}")
            new.writeText(draft.baseHash + "\n" + draft.text)
            new.renameTo(fileOf(uri))
        }
        Unit
    }

    suspend fun delete(uri: Uri) = withContext(Dispatchers.IO) {
        fileOf(uri).delete()
        Unit
    }

    suspend fun move(old: Uri, new: Uri) = withContext(Dispatchers.IO) {
        fileOf(old).renameTo(fileOf(new))
        Unit
    }

    private fun fileOf(uri: Uri) = File(folder, hash(uri.toString().toByteArray()))

    companion object {
        fun hash(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }
}

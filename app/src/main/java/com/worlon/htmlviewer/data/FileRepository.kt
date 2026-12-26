package com.worlon.htmlviewer.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Environment
import android.os.Process
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.OpenableColumns
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.charset.Charset

/** Something that went wrong with a file, in words the person can read. */
class FileProblem(message: String, cause: Throwable? = null) : IOException(message, cause)

/** A text file as it was read, with what is needed to write it back unharmed. */
class LoadedText(val text: String, val format: TextFormat, val bytes: ByteArray)

/**
 * Reads and changes files, both plain paths and documents from Android's picker.
 * Every function that fails throws a [FileProblem]: nothing fails in silence.
 */
class FileRepository(context: Context) {

    private val context = context.applicationContext
    private val resolver = this.context.contentResolver

    /** The folder that belongs to the app, which needs no permission. */
    val appFolder: File
        get() = context.getExternalFilesDir(null) ?: context.filesDir

    // region Looking

    suspend fun listFiles(folder: Uri): List<FileItem> = work("open this folder") {
        val file = folder.asFile()
        if (file != null) {
            val children = file.listFiles()
                ?: throw FileProblem(if (file.exists()) "The app is not allowed to look in this folder." else "This folder no longer exists.")
            children.map { it.toItem() }.filterNot { FileNames.isBinned(it.name) }
        } else {
            val parent = folder.asDocument()
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(parent, DocumentsContract.getDocumentId(parent))
            val columns = arrayOf(
                Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
                Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED
            )
            val cursor = resolver.query(children, columns, null, null, null) ?: throw FileProblem("This folder can't be read.")
            cursor.use {
                generateSequence { if (it.moveToNext()) it else null }.map { row ->
                    val id = row.string(Document.COLUMN_DOCUMENT_ID).orEmpty()
                    row.toItem(DocumentsContract.buildDocumentUriUsingTree(parent, id), id)
                }.filterNot { FileNames.isBinned(it.name) }.toList()
            }
        }
    }

    fun details(uri: Uri): FileItem? {
        uri.asFile()?.let { return if (it.exists()) it.toItem() else null }
        return try {
            // Asking for no particular column works with every app, not only with document providers.
            resolver.query(uri, null, null, null, null)?.use { if (it.moveToFirst()) it.toItem(uri, uri.toString()) else null }
        } catch (e: Exception) {
            null
        }
    }

    suspend fun exists(uri: Uri): Boolean = withContext(Dispatchers.IO) { details(uri) != null }

    fun nameOf(uri: Uri): String =
        uri.asFile()?.name ?: FileNames.clean(details(uri)?.name ?: uri.lastPathSegment)

    /** How many files a folder holds, counting its subfolders. Stops at [limit]. */
    suspend fun countFiles(folder: Uri, limit: Int = 1_000): Int = work("open this folder") {
        val file = folder.asFile()
        if (file != null) {
            return@work file.walkTopDown().filter { it.isFile && !FileNames.isBinned(it.name) }.take(limit).count()
        }
        val waiting = ArrayDeque(listOf(folder))
        var count = 0
        while (waiting.isNotEmpty() && count < limit) {
            for (child in listFiles(waiting.removeFirst())) if (child.isDirectory) waiting += child.uri else count++
        }
        minOf(count, limit)
    }

    /** How many files and folders are right inside [folder], or null when the app can't look there. */
    suspend fun countItems(folder: Uri): Int? = try {
        val names = withContext(Dispatchers.IO) { folder.asFile()?.list() }
        names?.count { !FileNames.isBinned(it) } ?: listFiles(folder).size
    } catch (e: FileProblem) {
        null
    }

    /** Whether [folder] can be opened with the access that the app has right now. */
    fun canUse(folder: Uri): Boolean {
        val file = folder.asFile()
        if (file != null) return file.path.startsWith(appFolder.path) || hasFullAccess(context)
        return resolver.persistedUriPermissions.any { it.isReadPermission && it.uri == folder }
    }

    fun canWrite(uri: Uri): Boolean {
        uri.asFile()?.let { return it.canWrite() }
        val granted = context.checkUriPermission(uri, Process.myPid(), Process.myUid(), Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        return granted == PackageManager.PERMISSION_GRANTED
    }

    /** Whether the app can open [uri] after a restart. Asks Android to keep the access where another app offered that. */
    fun keepAccess(uri: Uri): Boolean {
        if (uri.asFile() != null || DocumentsContract.isTreeUri(uri)) return true
        val read = Intent.FLAG_GRANT_READ_URI_PERMISSION
        for (flags in listOf(read or Intent.FLAG_GRANT_WRITE_URI_PERMISSION, read)) {
            try {
                resolver.takePersistableUriPermission(uri, flags)
                return true
            } catch (e: SecurityException) {
                // Not offered.
            }
        }
        return false
    }

    /** Whether a file can be renamed and deleted, which another app's shared file can't. */
    fun canManage(uri: Uri): Boolean = uri.asFile() != null || DocumentsContract.isTreeUri(uri)

    /** Where a file is, the way the Files app would say it. */
    fun describe(uri: Uri): String {
        uri.asFile()?.let { file ->
            if (file.path.startsWith(appFolder.path)) return "The app's own folder" + file.path.removePrefix(appFolder.path)
            val main = Environment.getExternalStorageDirectory().path
            return if (file.path.startsWith(main)) "Internal storage" + file.path.removePrefix(main) else file.path
        }
        val id = try {
            if (DocumentsContract.isDocumentUri(context, uri)) DocumentsContract.getDocumentId(uri) else DocumentsContract.getTreeDocumentId(uri)
        } catch (e: Exception) {
            null
        }
        if (id == null || !id.contains(':')) return "Shared by another app"
        val volume = id.substringBefore(':')
        val path = id.substringAfter(':').trim('/')
        val place = if (volume == "primary") "Internal storage" else volume
        return if (path.isEmpty()) place else "$place/$path"
    }

    /** The name of the folder that a file is in, for below its own name. */
    fun placeOf(uri: Uri): String {
        val folder = folderOf(uri) ?: return if (canManage(uri)) "" else "From another app"
        return describe(folder).trimEnd('/').substringAfterLast('/')
    }

    // endregion

    // region Reading and writing

    suspend fun readBytes(uri: Uri, limit: Int = Int.MAX_VALUE): ByteArray = work("open this file") {
        open(uri).use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (out.size() + count > limit) {
                    throw FileProblem("This file is too large to open here. The limit is ${limit / (1024 * 1024)} MB.")
                }
                out.write(buffer, 0, count)
            }
            out.toByteArray()
        }
    }

    /** Reads a file in [charset], or in the character set that its bytes point to. */
    suspend fun readText(uri: Uri, limit: Int = MAX_SHOWN_BYTES, charset: Charset? = null): LoadedText {
        val bytes = readBytes(uri, limit)
        val decoded = withContext(Dispatchers.Default) {
            charset?.let { TextCodec.decodeAs(bytes, it) } ?: TextCodec.decode(bytes)
        } ?: throw FileProblem("This is not a text file, so it can't be shown as text.")
        return LoadedText(decoded.text, decoded.format, bytes)
    }

    /** The first [count] bytes of a file, or all of it when it is shorter. */
    suspend fun readStart(uri: Uri, count: Int): ByteArray = work("open this file") {
        open(uri).use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            while (out.size() < count) {
                val read = input.read(buffer, 0, minOf(buffer.size, count - out.size()))
                if (read < 0) break
                out.write(buffer, 0, read)
            }
            out.toByteArray()
        }
    }

    /**
     * Replaces the content of a file. If that fails half way, the old content stays or is put back.
     */
    suspend fun write(uri: Uri, bytes: ByteArray) = work("save this file") {
        val file = uri.asFile()
        if (file != null) writeFile(file.canonicalFile, bytes) else writeDocument(uri, bytes)
    }

    private fun writeFile(file: File, bytes: ByteArray) {
        val folder = file.parentFile ?: throw FileProblem("This file has no folder.")
        if (!folder.isDirectory) throw FileProblem("The folder of this file no longer exists.")
        if (file.exists() && !file.canWrite()) throw FileProblem("The app is not allowed to change this file.")
        val new = File(folder, ".${file.name.take(60)}.${System.nanoTime()}.tmp")
        try {
            FileOutputStream(new).use {
                it.write(bytes)
                it.fd.sync()
            }
            // Takes the place of the old file in one step.
            Os.rename(new.path, file.path)
        } catch (e: Exception) {
            new.delete()
            throw e
        }
    }

    private fun writeDocument(uri: Uri, bytes: ByteArray) {
        val old = try {
            resolver.openInputStream(uri)?.use { it.readBytes() }
        } catch (e: Exception) {
            null
        }
        try {
            replace(uri, bytes)
        } catch (e: Exception) {
            if (old != null) runCatching { replace(uri, old) }
            throw e
        }
    }

    private fun replace(uri: Uri, bytes: ByteArray) {
        val out = try {
            resolver.openOutputStream(uri, "rwt")
        } catch (e: SecurityException) {
            throw e
        } catch (e: Exception) {
            resolver.openOutputStream(uri, "wt") // some apps only know this mode
        } ?: throw FileProblem("The app that holds this file did not accept the change.")
        out.use { it.write(bytes) }
    }

    fun open(uri: Uri): InputStream {
        val file = uri.asFile()
        if (file != null) {
            if (!file.exists()) throw FileProblem("This file no longer exists.")
            return file.inputStream()
        }
        return resolver.openInputStream(uri) ?: throw FileProblem("The app that holds this file did not open it.")
    }

    // endregion

    // region Making, renaming and deleting

    suspend fun createFile(folder: Uri, name: String, bytes: ByteArray = ByteArray(0)): Uri = work("make this file") {
        checkName(name)
        checkFree(folder, name)
        val parent = folder.asFile()
        val uri = if (parent != null) {
            val file = File(parent, name)
            if (!file.createNewFile()) throw FileProblem("\"$name\" already exists here.")
            Uri.fromFile(file)
        } else {
            DocumentsContract.createDocument(resolver, folder.asDocument(), documentType(name), name)
                ?: throw FileProblem("The file could not be made here.")
        }
        if (bytes.isNotEmpty()) write(uri, bytes)
        uri
    }

    suspend fun createDirectory(folder: Uri, name: String): Uri = work("make this folder") {
        checkName(name)
        checkFree(folder, name)
        val parent = folder.asFile()
        if (parent != null) {
            val directory = File(parent, name)
            if (!directory.mkdir()) throw FileProblem("The folder could not be made here.")
            Uri.fromFile(directory)
        } else {
            DocumentsContract.createDocument(resolver, folder.asDocument(), Document.MIME_TYPE_DIR, name)
                ?: throw FileProblem("The folder could not be made here.")
        }
    }

    /** Puts a copy of one file in [folder], under a new name when its own is taken. */
    suspend fun copyInto(folder: Uri, source: Uri, name: String): Uri = work("copy this file") {
        copyFile(source, folder, freeName(folder, name))
    }

    suspend fun saveInto(folder: Uri, name: String, bytes: ByteArray): Uri =
        createFile(folder, freeName(folder, name), bytes)

    /** Copies a file, or a folder with everything in it. Takes a new name when its own is taken. */
    suspend fun copy(uri: Uri, folder: Uri): Uri = work("copy this") {
        checkNotInside(uri, folder)
        val item = details(uri) ?: throw FileProblem("This file no longer exists.")
        copyTree(item, folder, freeName(folder, item.name))
    }

    /** Moves a file or a folder. Takes a new name when its own is taken. */
    suspend fun move(uri: Uri, folder: Uri): Uri = work("move this") {
        checkNotInside(uri, folder)
        val item = details(uri) ?: throw FileProblem("This file no longer exists.")
        if (isIn(uri, folder)) return@work uri
        val name = freeName(folder, item.name)
        val file = uri.asFile()
        val target = folder.asFile()
        if (file != null && target != null) {
            val new = File(target, name)
            try {
                Os.rename(file.path, new.path)
                return@work Uri.fromFile(new)
            } catch (e: ErrnoException) {
                if (e.errno != OsConstants.EXDEV) throw e
                // On another storage, such as a memory card: copy it and delete the old one.
            }
        } else if (file == null && target == null && name == item.name) {
            moveDocument(uri, folder)?.let { return@work it }
        }
        val copy = copyTree(item, folder, name)
        try {
            delete(uri)
        } catch (e: FileProblem) {
            throw FileProblem("\"${item.name}\" was copied, but the old one could not be deleted.", e)
        }
        copy
    }

    /** Hides something that is about to be deleted. [restore] brings it back, [delete] ends it. */
    suspend fun hide(item: FileItem): Uri = work("delete this") {
        rename(item.uri, FileNames.binned(item.name, System.currentTimeMillis()))
    }

    suspend fun restore(hidden: Uri, name: String): Uri = work("bring this back") {
        val file = hidden.asFile()
        val free = if (file == null) name else FileNames.unique(name) { File(file.parentFile, it).exists() }
        rename(hidden, free)
    }

    private suspend fun freeName(folder: Uri, name: String): String {
        val taken = listFiles(folder).map { it.name.lowercase() }.toSet()
        return FileNames.unique(FileNames.clean(name)) { it.lowercase() in taken }
    }

    private suspend fun copyTree(item: FileItem, folder: Uri, name: String): Uri {
        if (!item.isDirectory) return copyFile(item.uri, folder, name)
        val new = createDirectory(folder, name)
        try {
            for (child in listFiles(item.uri)) copyTree(child, new, child.name)
        } catch (e: Exception) {
            withContext(NonCancellable) { runCatching { delete(new) } }
            throw e
        }
        return new
    }

    private suspend fun copyFile(source: Uri, folder: Uri, name: String): Uri {
        open(source).use { input ->
            val new = createFile(folder, name)
            try {
                val out = new.asFile()?.outputStream() ?: resolver.openOutputStream(new, "w")
                    ?: throw FileProblem("The file could not be made here.")
                out.use {
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        it.write(buffer, 0, count)
                    }
                }
            } catch (e: Exception) {
                withContext(NonCancellable) { runCatching { delete(new) } }
                throw e
            }
            return new
        }
    }

    /** Asks the app that holds a document to move it. Returns null when it can't. */
    private fun moveDocument(uri: Uri, folder: Uri): Uri? = try {
        val parent = idsTo(uri)?.dropLast(1)?.lastOrNull()
        parent?.let {
            DocumentsContract.moveDocument(
                resolver, uri, DocumentsContract.buildDocumentUriUsingTree(uri, it), folder.asDocument()
            )
        }
    } catch (e: Exception) {
        null
    }

    private fun isIn(uri: Uri, folder: Uri): Boolean {
        val file = uri.asFile()
        val target = folder.asFile()
        if (file != null && target != null) return file.canonicalFile.parentFile == target.canonicalFile
        if (file != null || target != null) return false
        return idsTo(uri)?.dropLast(1)?.lastOrNull() == DocumentsContract.getDocumentId(folder.asDocument())
    }

    private fun checkNotInside(uri: Uri, folder: Uri) {
        val file = uri.asFile()
        val target = folder.asFile()
        val inside = if (file != null && target != null) {
            target.canonicalFile.startsWith(file.canonicalFile)
        } else if (file == null && target == null && uri.authority == folder.authority && DocumentsContract.isDocumentUri(context, uri)) {
            idsTo(folder.asDocument())?.contains(DocumentsContract.getDocumentId(uri)) == true
        } else {
            false
        }
        if (inside) throw FileProblem("A folder can't go into itself.")
    }

    /** The documents from the picked folder down to [uri]. Returns null when the app that holds them doesn't say. */
    private fun idsTo(uri: Uri): List<String>? = try {
        DocumentsContract.findDocumentPath(resolver, uri)?.path
    } catch (e: Exception) {
        null
    }

    // endregion

    // region Beside a page in a picked folder

    /** The names that lead from the picked folder to [uri], or null when it is not in one. */
    fun pathInPickedFolder(uri: Uri): List<String>? {
        if (uri.asFile() != null || !DocumentsContract.isTreeUri(uri)) return null
        val ids = idsTo(uri) ?: return null
        return ids.drop(1).map { details(DocumentsContract.buildDocumentUriUsingTree(uri, it))?.name ?: return null }
    }

    /** The root of the picked folder that [uri] is in. */
    fun pickedFolder(uri: Uri): Uri =
        DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri))

    /** The folder that a file is in, or null when only its app knows. */
    fun folderOf(uri: Uri): Uri? {
        uri.asFile()?.let { return it.parentFile?.let(Uri::fromFile) }
        if (!DocumentsContract.isTreeUri(uri)) return null
        val parent = idsTo(uri)?.dropLast(1)?.lastOrNull() ?: return null
        return DocumentsContract.buildDocumentUriUsingTree(uri, parent)
    }

    suspend fun rename(uri: Uri, newName: String): Uri = work("rename this") {
        checkName(newName)
        val file = uri.asFile()
        if (file == null) {
            if (newName == nameOf(uri)) return@work uri
            // Providers pick another name by themselves when this one is taken, so nothing is replaced.
            return@work DocumentsContract.renameDocument(resolver, uri, newName) ?: uri
        }
        if (!file.exists()) throw FileProblem("This file no longer exists.")
        val target = File(file.parentFile, newName)
        when {
            newName == file.name -> Unit
            // Only capitals change. Android's storage sees both names as the same file.
            newName.equals(file.name, ignoreCase = true) -> {
                val between = File(file.parentFile, ".${System.nanoTime()}.tmp")
                Os.rename(file.path, between.path)
                Os.rename(between.path, target.path)
            }
            target.exists() -> throw FileProblem("\"$newName\" already exists here.")
            else -> Os.rename(file.path, target.path)
        }
        Uri.fromFile(target)
    }

    /** Deletes a file, or a folder with everything in it. */
    suspend fun delete(uri: Uri) = work("delete this") {
        val file = uri.asFile()
        if (file != null) {
            if (file.exists() && !file.deleteRecursively()) {
                throw FileProblem("Not everything could be deleted. The app may lack permission for some files.")
            }
        } else if (!DocumentsContract.deleteDocument(resolver, uri)) {
            throw FileProblem("The app that holds this file did not delete it.")
        }
    }

    private fun checkName(name: String) {
        FileNames.problemWith(name)?.let { throw FileProblem(it) }
    }

    private suspend fun checkFree(folder: Uri, name: String) {
        val file = folder.asFile()
        val taken = if (file != null) File(file, name).exists() else listFiles(folder).any { it.name.equals(name, ignoreCase = true) }
        if (taken) throw FileProblem("\"$name\" already exists here.")
    }

    /** Android adds an ending to a name that it thinks does not fit the type, unless the type says nothing. */
    private fun documentType(name: String): String {
        val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(FileNames.extension(name))
        return type ?: "application/octet-stream"
    }

    // endregion

    /** An address that other apps are allowed to open. */
    fun shareable(uri: Uri): Uri {
        val file = uri.asFile() ?: return uri
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    fun mimeType(name: String, given: String? = null): String =
        FileTypes.mimeType(name)
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(FileNames.extension(name))
            ?: given
            ?: "application/octet-stream"

    private fun File.toItem() = FileItem(
        uri = Uri.fromFile(this),
        name = name,
        isDirectory = isDirectory,
        mimeType = if (isDirectory) Document.MIME_TYPE_DIR else mimeType(name),
        size = length(),
        lastModified = lastModified()
    )

    private fun Cursor.toItem(uri: Uri, fallbackName: String): FileItem {
        val given = string(Document.COLUMN_MIME_TYPE)
        val name = string(OpenableColumns.DISPLAY_NAME) ?: fallbackName.substringAfterLast('/')
        return FileItem(
            uri = uri,
            name = name,
            isDirectory = given == Document.MIME_TYPE_DIR,
            mimeType = if (given == Document.MIME_TYPE_DIR) given else mimeType(name, given ?: resolver.getType(uri)),
            size = long(OpenableColumns.SIZE),
            lastModified = long(Document.COLUMN_LAST_MODIFIED)
        )
    }

    private fun Cursor.string(column: String): String? =
        getColumnIndex(column).takeIf { it >= 0 && !isNull(it) }?.let { getString(it) }

    private fun Cursor.long(column: String): Long =
        getColumnIndex(column).takeIf { it >= 0 && !isNull(it) }?.let { getLong(it) } ?: 0L

    private fun Uri.asFile(): File? = if (scheme == "file" || scheme == null) File(path ?: "") else null

    /** The picker answers with the address of a tree. Most calls need the document at its root. */
    private fun Uri.asDocument(): Uri =
        if (DocumentsContract.isDocumentUri(context, this)) this
        else DocumentsContract.buildDocumentUriUsingTree(this, DocumentsContract.getTreeDocumentId(this))

    private suspend fun <T> work(what: String, action: suspend () -> T): T = withContext(Dispatchers.IO) {
        try {
            action()
        } catch (e: FileProblem) {
            throw e
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: SecurityException) {
            throw FileProblem("Couldn't $what, because the app has no permission for it.", e)
        } catch (e: OutOfMemoryError) {
            throw FileProblem("Couldn't $what, because it is too large.", e)
        } catch (e: Exception) {
            val full = generateSequence<Throwable>(e) { it.cause }.any { it.message?.contains("ENOSPC") == true }
            throw FileProblem(if (full) "Couldn't $what, because the storage is full." else "Couldn't $what.", e)
        }
    }

    companion object {
        /** The largest text that the app turns into a page, or shows in one piece in the editor. */
        const val MAX_SHOWN_BYTES = 2 * 1024 * 1024

        /** The editor shows larger files in parts, up to this size. */
        const val MAX_EDIT_BYTES = 20 * 1024 * 1024
    }
}

package com.worlon.htmlviewer.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.webkit.MimeTypeMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter

class FileRepository(private val context: Context) {

    private fun getTreeUri(uri: Uri): Uri {
        if (uri.scheme != "content") return uri
        val pathSegments = uri.pathSegments
        if (pathSegments.size >= 2 && pathSegments[0] == "tree") {
            val treeId = pathSegments[1]
            return Uri.Builder()
                .scheme(uri.scheme)
                .authority(uri.authority)
                .appendPath("tree")
                .appendPath(treeId)
                .build()
        }
        return uri
    }

    private fun getMimeTypeForFile(file: File): String? {
        val extension = MimeTypeMap.getFileExtensionFromUrl(Uri.fromFile(file).toString())
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: "text/plain"
    }

    suspend fun listFiles(parentUri: Uri): List<FileItem> = withContext(Dispatchers.IO) {
        if (parentUri.scheme == "file" || parentUri.scheme == null) {
            val file = File(parentUri.path ?: "")
            val items = mutableListOf<FileItem>()
            val filesList = file.listFiles()
            if (filesList != null) {
                for (f in filesList) {
                    val isDir = f.isDirectory
                    val mimeType = if (isDir) {
                        "vnd.android.document/directory"
                    } else {
                        getMimeTypeForFile(f)
                    }
                    items.add(
                        FileItem(
                            uri = Uri.fromFile(f),
                            name = f.name,
                            isDirectory = isDir,
                            mimeType = mimeType,
                            size = f.length(),
                            lastModified = f.lastModified(),
                            childCount = f.listFiles()?.size ?: 0
                        )
                    )
                }
            }
            return@withContext items
        }

        val resolver = context.contentResolver
        val treeUri = getTreeUri(parentUri)
        val parentId = if (DocumentsContract.isDocumentUri(context, parentUri)) {
            DocumentsContract.getDocumentId(parentUri)
        } else {
            DocumentsContract.getTreeDocumentId(parentUri)
        }
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)

        val items = mutableListOf<FileItem>()
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )

        try {
            resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE)
                val modIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                while (cursor.moveToNext()) {
                    val docId = cursor.getString(idIdx)
                    val name = cursor.getString(nameIdx)
                    val mimeType = cursor.getString(mimeIdx)
                    val size = if (cursor.isNull(sizeIdx)) 0L else cursor.getLong(sizeIdx)
                    val lastModified = if (cursor.isNull(modIdx)) 0L else cursor.getLong(modIdx)

                    val itemUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    val isDir = mimeType == DocumentsContract.Document.MIME_TYPE_DIR

                    items.add(
                        FileItem(
                            uri = itemUri,
                            name = name,
                            isDirectory = isDir,
                            mimeType = mimeType,
                            size = size,
                            lastModified = lastModified,
                            childCount = 0
                        )
                    )
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        items
    }

    suspend fun readFileContent(uri: Uri): String = withContext(Dispatchers.IO) {
        if (uri.scheme == "file" || uri.scheme == null) {
            val file = File(uri.path ?: "")
            val stringBuilder = StringBuilder()
            FileInputStream(file).use { inputStream ->
                BufferedReader(InputStreamReader(inputStream)).use { reader ->
                    var line: String? = reader.readLine()
                    while (line != null) {
                        stringBuilder.append(line).append("\n")
                        line = reader.readLine()
                    }
                }
            }
            return@withContext stringBuilder.toString().removeSuffix("\n")
        }

        val stringBuilder = StringBuilder()
        context.contentResolver.openInputStream(uri)?.use { inputStream ->
            BufferedReader(InputStreamReader(inputStream)).use { reader ->
                var line: String? = reader.readLine()
                while (line != null) {
                    stringBuilder.append(line).append("\n")
                    line = reader.readLine()
                }
            }
        }
        stringBuilder.toString().removeSuffix("\n")
    }

    suspend fun writeFileContent(uri: Uri, content: String): Boolean = withContext(Dispatchers.IO) {
        if (uri.scheme == "file" || uri.scheme == null) {
            try {
                val file = File(uri.path ?: "")
                FileOutputStream(file).use { outputStream ->
                    OutputStreamWriter(outputStream).use { writer ->
                        writer.write(content)
                    }
                }
                return@withContext true
            } catch (e: Exception) {
                e.printStackTrace()
                return@withContext false
            }
        }

        try {
            context.contentResolver.openOutputStream(uri, "rwt")?.use { outputStream ->
                OutputStreamWriter(outputStream).use { writer ->
                    writer.write(content)
                }
            }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    suspend fun createFile(parentUri: Uri, mimeType: String, displayName: String): Uri? = withContext(Dispatchers.IO) {
        if (parentUri.scheme == "file" || parentUri.scheme == null) {
            try {
                val file = File(parentUri.path ?: "", displayName)
                if (file.createNewFile()) {
                    return@withContext Uri.fromFile(file)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
            return@withContext null
        }

        try {
            DocumentsContract.createDocument(context.contentResolver, parentUri, mimeType, displayName)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    suspend fun createDirectory(parentUri: Uri, displayName: String): Uri? = withContext(Dispatchers.IO) {
        if (parentUri.scheme == "file" || parentUri.scheme == null) {
            try {
                val dir = File(parentUri.path ?: "", displayName)
                if (dir.exists() || dir.mkdirs()) {
                    return@withContext Uri.fromFile(dir)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
            return@withContext null
        }

        try {
            DocumentsContract.createDocument(
                context.contentResolver,
                parentUri,
                DocumentsContract.Document.MIME_TYPE_DIR,
                displayName
            )
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    suspend fun rename(uri: Uri, newName: String): Uri? = withContext(Dispatchers.IO) {
        if (uri.scheme == "file" || uri.scheme == null) {
            try {
                val file = File(uri.path ?: "")
                val parentFile = file.parentFile
                val destFile = File(parentFile, newName)
                if (file.renameTo(destFile)) {
                    return@withContext Uri.fromFile(destFile)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
            return@withContext null
        }

        try {
            DocumentsContract.renameDocument(context.contentResolver, uri, newName)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    suspend fun delete(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        if (uri.scheme == "file" || uri.scheme == null) {
            try {
                val file = File(uri.path ?: "")
                return@withContext file.delete()
            } catch (e: Exception) {
                e.printStackTrace()
                return@withContext false
            }
        }

        try {
            DocumentsContract.deleteDocument(context.contentResolver, uri)
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    fun getMimeType(uri: Uri): String? {
        if (uri.scheme == "file" || uri.scheme == null) {
            return getMimeTypeForFile(File(uri.path ?: ""))
        }
        return context.contentResolver.getType(uri)
    }

    fun getFileName(uri: Uri): String {
        if (uri.scheme == "file" || uri.scheme == null) {
            return File(uri.path ?: "").name
        }
        var name: String? = null
        if (uri.scheme == "content") {
            val projection = arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            try {
                context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        name = cursor.getString(0)
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        if (name == null) {
            name = uri.path
            val cut = name?.lastIndexOf('/') ?: -1
            if (cut != -1) {
                name = name?.substring(cut + 1)
            }
        }
        return name ?: "unknown"
    }

    fun getFileDetails(uri: Uri): FileItem? {
        if (uri.scheme == "file" || uri.scheme == null) {
            val file = File(uri.path ?: "")
            if (file.exists()) {
                val isDir = file.isDirectory
                return FileItem(
                    uri = Uri.fromFile(file),
                    name = file.name,
                    isDirectory = isDir,
                    mimeType = if (isDir) "vnd.android.document/directory" else getMimeTypeForFile(file),
                    size = file.length(),
                    lastModified = file.lastModified()
                )
            }
            return null
        }
        var fileItem: FileItem? = null
        if (uri.scheme == "content") {
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED
            )
            try {
                context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val name = cursor.getString(0)
                        val mimeType = cursor.getString(1)
                        val size = cursor.getLong(2)
                        val lastModified = cursor.getLong(3)
                        fileItem = FileItem(
                            uri = uri,
                            name = name,
                            isDirectory = mimeType == DocumentsContract.Document.MIME_TYPE_DIR,
                            mimeType = mimeType,
                            size = size,
                            lastModified = lastModified
                        )
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        return fileItem
    }
}

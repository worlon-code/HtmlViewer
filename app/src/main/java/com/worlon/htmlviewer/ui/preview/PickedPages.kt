package com.worlon.htmlviewer.ui.preview

import android.net.Uri
import android.webkit.WebResourceResponse
import com.worlon.htmlviewer.data.FileItem
import com.worlon.htmlviewer.data.FileProblem
import com.worlon.htmlviewer.data.FileRepository
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayInputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Hands the files of a folder from Android's picker to the web view, which can't open them itself.
 * The folder gets a made-up address, and each request below it is answered with the file of that path,
 * so a page finds the style sheets and pictures beside it. Nothing above the picked folder can be reached.
 */
class PickedPages(private val files: FileRepository, anyFileInIt: Uri) {

    private val root = files.pickedFolder(anyFileInIt)
    // Every folder has an address of its own, so that pages from different ones don't share what they store.
    private val host = "folder-${Integer.toHexString(root.toString().hashCode())}$HOST_END"
    private val lists = ConcurrentHashMap<String, Map<String, FileItem>>()

    fun addressOf(uri: Uri): String? {
        val path = files.pathInPickedFolder(uri) ?: return null
        return Uri.Builder().scheme("https").authority(host).apply { path.forEach(::appendPath) }.build().toString()
    }

    fun holds(address: Uri): Boolean = address.scheme == "https" && address.host == host

    /** The file at a made-up address, or null when there is none. Asks the folder's app, so not on the main thread. */
    fun fileAt(address: Uri): FileItem? {
        var folder = root
        var path = ""
        val names = address.pathSegments
        for ((index, name) in names.withIndex()) {
            val item = list(folder, path)[name] ?: return null
            if (index == names.lastIndex) return item.takeIf { !it.isDirectory }
            if (!item.isDirectory) return null
            folder = item.uri
            path += "/$name"
        }
        return null
    }

    fun answer(address: Uri, encoding: String?): WebResourceResponse {
        val item = fileAt(address) ?: return nothing()
        return try {
            val type = files.mimeType(item.name, item.mimeType)
            WebResourceResponse(type, encoding, files.open(item.uri)).apply {
                // The file may be edited between two looks.
                responseHeaders = mapOf("Cache-Control" to "no-store")
            }
        } catch (e: Exception) {
            nothing()
        }
    }

    private fun list(folder: Uri, path: String): Map<String, FileItem> = lists.getOrPut(path) {
        try {
            runBlocking { files.listFiles(folder) }.associateBy { it.name }
        } catch (e: FileProblem) {
            emptyMap()
        }
    }

    companion object {
        // ".invalid" never leads anywhere on the internet.
        private const val HOST_END = ".htmlviewer.invalid"

        fun nothing() = WebResourceResponse(
            "text/plain", "UTF-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(ByteArray(0))
        )

        fun isMadeUp(address: Uri): Boolean = address.host?.endsWith(HOST_END) == true
    }
}

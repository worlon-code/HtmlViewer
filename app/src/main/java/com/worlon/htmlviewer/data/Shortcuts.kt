package com.worlon.htmlviewer.data

import android.net.Uri
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** The recent files and starred folders. Keeps both right when a file is renamed or deleted. */
class Shortcuts(private val settings: SettingsRepository) {

    val recent: Flow<List<FileItem>> = settings.recentFilesFlow.map(::read)
    val starred: Flow<List<FileItem>> = settings.starredFoldersFlow.map(::read)

    suspend fun opened(item: FileItem) = settings.updateRecentFiles { json ->
        val others = read(json).filterNot { it.uri == item.uri }
        write((listOf(item.copy(openedAt = System.currentTimeMillis())) + others).take(MAX_RECENT))
    }

    suspend fun toggleStar(item: FileItem) = settings.updateStarredFolders { json ->
        val list = read(json)
        write(if (list.any { it.uri == item.uri }) list.filterNot { it.uri == item.uri } else list + item)
    }

    suspend fun renamed(old: Uri, new: Uri, newName: String) = change { item ->
        when {
            item.uri == old -> item.copy(uri = new, name = newName, mimeType = FileTypes.mimeType(newName) ?: item.mimeType)
            // Inside a renamed folder.
            item.uri.toString().startsWith(old.toString() + slash(old)) ->
                item.copy(uri = Uri.parse(new.toString() + item.uri.toString().removePrefix(old.toString())))
            else -> item
        }
    }

    suspend fun deleted(uri: Uri) = change { item ->
        item.takeUnless { it.uri == uri || it.uri.toString().startsWith(uri.toString() + slash(uri)) }
    }

    /** Addresses of documents in a picked folder have their slashes written this way. */
    private fun slash(uri: Uri) = if (uri.scheme == "file") "/" else "%2F"

    private suspend fun change(edit: (FileItem) -> FileItem?) {
        settings.updateRecentFiles { write(read(it).mapNotNull(edit)) }
        settings.updateStarredFolders { write(read(it).mapNotNull(edit)) }
    }

    private fun read(json: String): List<FileItem> = try {
        val array = JSONArray(json)
        (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            FileItem(
                uri = Uri.parse(o.getString("uri")),
                name = o.getString("name"),
                isDirectory = o.getBoolean("isDirectory"),
                mimeType = o.optString("mimeType").ifEmpty { null },
                size = o.optLong("size"),
                lastModified = o.optLong("lastModified"),
                openedAt = o.optLong("openedAt")
            )
        }
    } catch (e: JSONException) {
        emptyList()
    }

    private fun write(items: List<FileItem>): String = JSONArray(
        items.map {
            JSONObject()
                .put("uri", it.uri.toString())
                .put("name", it.name)
                .put("isDirectory", it.isDirectory)
                .put("mimeType", it.mimeType)
                .put("size", it.size)
                .put("lastModified", it.lastModified)
                .put("openedAt", it.openedAt)
        }
    ).toString()

    private companion object {
        const val MAX_RECENT = 15
    }
}

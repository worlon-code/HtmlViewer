package com.worlon.htmlviewer.ui.preview

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.worlon.htmlviewer.Services
import com.worlon.htmlviewer.data.FileItem
import com.worlon.htmlviewer.data.FileProblem
import com.worlon.htmlviewer.data.FileTypes
import com.worlon.htmlviewer.data.TextCodec
import com.worlon.htmlviewer.text.PreviewHtml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** What the web view has to show. A new object means that it has to load again. */
sealed interface Page {
    /** A web page, opened from its own place so that the files beside it load too. */
    class Local(val address: String, val encoding: String) : Page

    /** A page made from Markdown or CSV. [folder] is where its pictures come from, if the app may look there. */
    class Made(val html: String, val folder: String?) : Page
}

data class PreviewState(
    val name: String = "",
    val page: Page? = null,
    val problem: String? = null,
    /** Whether the file can be renamed and deleted. */
    val canManage: Boolean = false,
    val details: FileItem? = null,
    val location: String = ""
)

class PreviewViewModel(
    private val services: Services,
    private val saved: SavedStateHandle
) : ViewModel() {

    private val files = services.files

    var uri: Uri = Uri.parse(saved.get<String>("uri").orEmpty())
        private set

    private val _state = MutableStateFlow(PreviewState())
    val state: StateFlow<PreviewState> = _state

    private var loading: Job? = null
    private var isDark: Boolean? = null

    fun setDark(dark: Boolean) {
        if (isDark == dark) return
        isDark = dark
        load()
    }

    fun load() {
        loading?.cancel()
        loading = viewModelScope.launch {
            val name = withContext(Dispatchers.IO) { files.nameOf(uri) }
            _state.update { it.copy(name = name, canManage = files.canManage(uri)) }
            try {
                val page = when {
                    FileTypes.isMarkdown(name) -> made { PreviewHtml.markdown(it, isDark == true) }
                    FileTypes.isCsv(name) -> made { PreviewHtml.csv(it, isDark == true) }
                    else -> local(name)
                }
                _state.update { it.copy(page = page, problem = null) }
                services.noteOpened(uri)
            } catch (e: FileProblem) {
                _state.update { it.copy(page = null, problem = e.message) }
            }
        }
    }

    private suspend fun made(convert: (String) -> String): Page {
        val text = files.readText(uri).text
        val html = withContext(Dispatchers.Default) { convert(text) }
        return Page.Made(html, if (uri.scheme == "file") uri.toString().substringBeforeLast('/') + "/" else null)
    }

    private suspend fun local(name: String): Page {
        // Cut after a plain letter, because half a character would look like another character set.
        var start = files.readStart(uri, ENOUGH_TO_TELL)
        if (start.size == ENOUGH_TO_TELL) start = start.copyOf(start.indexOfLast { it >= 0 } + 1)
        val decoded = withContext(Dispatchers.Default) { TextCodec.decode(start) }
            ?: throw FileProblem("This is not a web page that the app can read.")
        val address = if (uri.scheme == "file") uri.toString() else withContext(Dispatchers.IO) { copyForViewing(name) }
        return Page.Local(address, decoded.format.charset.name())
    }

    /** The web view can't open a file that another app shares, so it gets a copy that only this app sees. */
    private suspend fun copyForViewing(name: String): String {
        val folder = services.sharedPages
        folder.deleteRecursively()
        folder.mkdirs()
        val file = File(folder, if (FileTypes.isPage(name)) name else "$name.html")
        file.writeBytes(files.readBytes(uri))
        return Uri.fromFile(file).toString()
    }

    fun loadDetails() {
        viewModelScope.launch {
            val item = withContext(Dispatchers.IO) { files.details(uri) }
            _state.update {
                if (item != null) it.copy(details = item, location = files.describe(uri))
                else it.copy(problem = "This file no longer exists.", page = null)
            }
        }
    }

    fun closeDetails() = _state.update { it.copy(details = null) }

    /** Throws a [FileProblem] when it fails. */
    suspend fun rename(newName: String) {
        uri = services.rename(uri, newName)
        saved["uri"] = uri.toString()
        if (FileTypes.hasPreview(newName)) load()
    }

    /** Throws a [FileProblem] when it fails. */
    suspend fun delete() = services.delete(uri)

    private companion object {
        const val ENOUGH_TO_TELL = 1024 * 1024
    }
}

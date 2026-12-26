package com.worlon.htmlviewer.ui.preview

import android.net.Uri
import android.provider.DocumentsContract
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.worlon.htmlviewer.Services
import com.worlon.htmlviewer.data.FileProblem
import com.worlon.htmlviewer.data.FileTypes
import com.worlon.htmlviewer.data.TextCodec
import com.worlon.htmlviewer.text.Csv
import com.worlon.htmlviewer.text.DataViews
import com.worlon.htmlviewer.text.PageLook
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
    /** The folder from Android's picker whose files the page may load, if it is in one. */
    val picked: PickedPages?

    /**
     * A web page, opened from its own place so that the files beside it load too.
     * [isPicked] means that the person chose the character set, which then wins over what the page says.
     */
    class Local(val address: String, val encoding: String, val isPicked: Boolean, override val picked: PickedPages?) : Page

    /**
     * A page made from Markdown, a table or subtitles. [folder] is where its pictures come from, if the app may
     * look there. [place] is the heading that the link to it named.
     */
    class Made(val html: String, val folder: String?, override val picked: PickedPages?, val place: String?) : Page
}

data class PreviewState(
    val name: String = "",
    /** The folder of the file, for below its name. */
    val place: String = "",
    val page: Page? = null,
    val problem: String? = null,
    /** Whether the file can be renamed and deleted. */
    val canManage: Boolean = false,
    /** What stands between the cells, when a table is shown. */
    val separator: Char? = null,
    val isDesktop: Boolean = false,
    /** Whether a link led here from another file, which Back returns to. */
    val canGoBack: Boolean = false,
    /** Set when the file was deleted while it was open. */
    val isGone: Boolean = false
)

class PreviewViewModel(
    private val services: Services,
    private val saved: SavedStateHandle
) : ViewModel() {

    private val files = services.files

    var uri: Uri = Uri.parse(saved.get<String>("uri").orEmpty())
        private set

    /** A file that a link led away from, and the web page that was on screen at that moment. */
    private class Step(val uri: Uri, val address: String?)

    private val trail = ArrayList<Step>(
        saved.get<ArrayList<String>>(TRAIL).orEmpty().map { Step(Uri.parse(it), null) }
    )

    private val _state = MutableStateFlow(PreviewState(canGoBack = trail.isNotEmpty()))
    val state: StateFlow<PreviewState> = _state

    private val _console = MutableStateFlow<List<ConsoleLine>>(emptyList())
    val console: StateFlow<List<ConsoleLine>> = _console

    private var loading: Job? = null
    private var look: PageLook? = null
    private var separator: Char? = null
    private var startAt: String? = null
    private var place: String? = null

    init {
        viewModelScope.launch {
            services.whereabouts.collect { (old, new) -> moved(old, new) }
        }
    }

    private fun moved(old: Uri, new: Uri?) {
        for (index in trail.indices.reversed()) {
            val now = services.newPlace(trail[index].uri, old, new)
            if (now == null) trail.removeAt(index)
            else if (now != trail[index].uri) trail[index] = Step(now, null)
        }
        keepTrail()
        val now = services.newPlace(uri, old, new)
        if (now == null) {
            _state.update { it.copy(isGone = true, page = null, problem = "This file was deleted.") }
        } else if (now != uri) {
            show(now)
            load()
        }
    }

    private fun show(file: Uri) {
        uri = file
        saved["uri"] = file.toString()
        startAt = null
    }

    fun setLook(new: PageLook) {
        if (look == new) return
        look = new
        load()
    }

    fun load() {
        loading?.cancel()
        loading = viewModelScope.launch {
            val name = withContext(Dispatchers.IO) { files.nameOf(uri) }
            val folder = withContext(Dispatchers.IO) { runCatching { files.placeOf(uri) }.getOrDefault("") }
            _state.update { it.copy(name = name, place = folder, canManage = files.canManage(uri), isGone = false) }
            try {
                val colors = look ?: PageLook.LIGHT
                var cut: Char? = null
                val page = when {
                    FileTypes.isMarkdown(name) -> made(name) { PreviewHtml.markdown(it, colors) }
                    FileTypes.isSubtitle(name) -> made(name) { PreviewHtml.subtitles(it, colors) }
                    FileTypes.isJson(name) -> made(name) { DataViews.json(it, colors) }
                    FileTypes.isDbml(name) -> made(name) { DataViews.dbml(it, colors) }
                    FileTypes.isCsv(name) -> made(name) {
                        val used = separator ?: Csv.separatorOf(it)
                        cut = used
                        PreviewHtml.csv(it, colors, used)
                    }
                    else -> local(name)
                }
                _state.update { it.copy(page = page, problem = null, separator = cut) }
                services.noteOpened(uri)
            } catch (e: FileProblem) {
                _state.update { it.copy(page = null, problem = e.message) }
            }
        }
    }

    /** The folder from Android's picker that the open file is in, and the made-up address of the file in it. */
    private suspend fun pickedFolder(): Pair<PickedPages, String>? = withContext(Dispatchers.IO) {
        if (uri.scheme != "content" || !DocumentsContract.isTreeUri(uri)) return@withContext null
        runCatching {
            val pages = PickedPages(files, uri)
            pages.addressOf(uri)?.let { pages to it }
        }.getOrNull()
    }

    private suspend fun made(name: String, convert: (String) -> String): Page {
        val text = services.readText(uri).text
        val html = withContext(Dispatchers.Default) { convert(text) }
        val picked = pickedFolder()
        val folder = when {
            uri.scheme == "file" -> uri.toString().substringBeforeLast('/') + "/"
            picked != null -> picked.second.substringBeforeLast('/') + "/"
            else -> null
        }
        return Page.Made(html, folder, picked?.first, place)
    }

    private suspend fun local(name: String): Page {
        // Cut after a plain letter, because half a character would look like another character set.
        var start = files.readStart(uri, ENOUGH_TO_TELL)
        if (start.size == ENOUGH_TO_TELL) start = start.copyOf(start.indexOfLast { it >= 0 } + 1)
        val chosen = services.pickedCharset(uri)
        val encoding = chosen?.name()
            ?: withContext(Dispatchers.Default) { TextCodec.decode(start) }?.format?.charset?.name()
            ?: throw FileProblem("This is not a web page that the app can read.")
        val picked = if (FileTypes.isPage(name)) pickedFolder() else null
        val address = startAt ?: when {
            uri.scheme == "file" -> uri.toString()
            picked != null -> picked.second
            else -> withContext(Dispatchers.IO) { copyForViewing(name) }
        }
        return Page.Local(address, encoding, chosen != null, picked?.first)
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

    /** A link to a file that has to be turned into a page first. */
    fun follow(address: Uri, webTrail: List<String>) {
        val pages = _state.value.page?.picked
        viewModelScope.launch {
            val target = withContext(Dispatchers.IO) {
                if (address.scheme == "file") {
                    address.path?.let(::File)?.takeIf { it.isFile }?.let(Uri::fromFile)
                } else {
                    pages?.fileAt(address)?.uri
                }
            }
            if (target == null) {
                services.tell("That file isn't there.")
                return@launch
            }
            trail.add(Step(uri, webTrail.lastOrNull()))
            keepTrail()
            show(target)
            place = address.fragment
            separator = null
            clearConsole()
            load()
        }
    }

    /** Back to the file that the link was in. */
    fun back() {
        val step = trail.removeLastOrNull() ?: return
        keepTrail()
        show(step.uri)
        startAt = step.address
        place = null
        separator = null
        load()
    }

    private fun keepTrail() {
        saved[TRAIL] = ArrayList(trail.map { it.uri.toString() })
        _state.update { it.copy(canGoBack = trail.isNotEmpty()) }
    }

    fun setSeparator(choice: Char) {
        separator = choice
        load()
    }

    fun toggleDesktop() = _state.update { it.copy(isDesktop = !it.isDesktop) }

    fun note(line: ConsoleLine) = _console.update { (it + line).takeLast(MAX_CONSOLE_LINES) }

    fun clearConsole() {
        _console.value = emptyList()
    }

    /** Throws a [FileProblem] when it fails. */
    suspend fun rename(newName: String) {
        val new = services.rename(uri, newName)
        if (new != uri) show(new)
        if (FileTypes.hasPreview(newName)) load()
    }

    private companion object {
        const val TRAIL = "trail"
        const val ENOUGH_TO_TELL = 1024 * 1024
        const val MAX_CONSOLE_LINES = 500
    }
}

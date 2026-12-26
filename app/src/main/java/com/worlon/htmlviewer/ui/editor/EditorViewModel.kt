package com.worlon.htmlviewer.ui.editor

import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.worlon.htmlviewer.Services
import com.worlon.htmlviewer.data.Draft
import com.worlon.htmlviewer.data.Drafts
import com.worlon.htmlviewer.data.FileProblem
import com.worlon.htmlviewer.data.FileTypes
import com.worlon.htmlviewer.data.TextCodec
import com.worlon.htmlviewer.data.TextFormat
import com.worlon.htmlviewer.text.Find
import com.worlon.htmlviewer.text.Syntax
import com.worlon.htmlviewer.text.TextEdit
import com.worlon.htmlviewer.text.UndoHistory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class Leave { BACK, PREVIEW }

/** What the editor has to ask. [then] is where the person was going, if they were leaving. */
sealed interface EditorQuestion {
    val then: Leave?

    class Unsaved(override val then: Leave) : EditorQuestion
    class ChangedByOther(override val then: Leave?) : EditorQuestion
    class DoesNotFit(val format: TextFormat, override val then: Leave?) : EditorQuestion
    class NotSaved(val reason: String, override val then: Leave?) : EditorQuestion
}

data class EditorState(
    val name: String = "",
    val isLoading: Boolean = true,
    /** Why there is no text to show. */
    val problem: String? = null,
    val format: TextFormat = TextFormat(Charsets.UTF_8, bom = false, lineBreak = "\n"),
    val size: Long = 0L,
    val isUnsaved: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val line: Int = 1,
    val column: Int = 1,
    /** Where the selection starts, as an offset in the text. */
    val cursor: Int = 0,
    val question: EditorQuestion? = null,
    val message: String? = null,
    /** Set once the editor may close. */
    val leave: Leave? = null
)

class EditorViewModel(
    private val services: Services,
    private val saved: SavedStateHandle
) : ViewModel() {

    private val files = services.files
    private val drafts = services.drafts

    var uri: Uri = Uri.parse(saved.get<String>("uri").orEmpty())
        private set

    private val _state = MutableStateFlow(EditorState())
    val state: StateFlow<EditorState> = _state

    /** The text as it is now. The text field on screen reports each change, so it need not be copied for each letter. */
    private val buffer = StringBuilder()
    private val history = UndoHistory()

    /** Goes up with each change of the text. */
    private val version = MutableStateFlow(0)

    private var savedText = ""

    /** Which content of the file this text was made from. Another content on disk means that someone else changed it. */
    private var baseHash = ""
    private var selection = 0..0
    private var isSaving = false
    private var draftJob: Job? = null
    private val draftLock = Mutex()

    /** Null while the search bar is closed. */
    val query = MutableStateFlow<String?>(null)

    /** The colors for the newest text. They follow a moment after the typing. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val highlights: StateFlow<Highlights> =
        combine(version, query, state) { textVersion, find, now -> Triple(textVersion, find.orEmpty(), now.name) }
            .distinctUntilChanged()
            .mapLatest { (textVersion, find, name) ->
                delay(100)
                val text = buffer.toString()
                withContext(Dispatchers.Default) {
                    Highlights(textVersion, Syntax.tokens(text, name), Find.matches(text, find), find.length)
                }
            }
            .stateIn(viewModelScope, SharingStarted.Eagerly, Highlights(-1))

    /** How the text looks. Null until the settings are read, so that the editor never changes before their eyes. */
    val look: StateFlow<Pair<Int, Boolean>?> =
        combine(services.settings.fontSizeFlow, services.settings.wordWrapFlow) { size, wrap -> size to wrap }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        load()
    }

    fun load() {
        _state.value = EditorState()
        viewModelScope.launch {
            val name = withContext(Dispatchers.IO) { files.nameOf(uri) }
            _state.update { it.copy(name = name) }
            val draft = drafts.read(uri)
            try {
                val loaded = files.readText(uri)
                val longestLine = withContext(Dispatchers.Default) { loaded.text.lineSequence().maxOf { it.length } }
                if (longestLine > MAX_LINE) {
                    throw FileProblem("This file is too large to edit here, because it has a line of $longestLine characters.")
                }
                val hash = Drafts.hash(loaded.bytes)
                show(loaded.text, hash, draft)
                _state.update { it.copy(format = loaded.format, size = loaded.bytes.size.toLong()) }
                services.noteOpened(uri)
            } catch (e: FileProblem) {
                // The file is gone or damaged, but the unsaved text is still here.
                if (draft != null) show("", "", draft)
                else _state.update { it.copy(isLoading = false, problem = e.message) }
            }
        }
    }

    private suspend fun show(text: String, hash: String, draft: Draft?) {
        savedText = text
        baseHash = draft?.baseHash ?: hash
        buffer.setLength(0)
        buffer.append(draft?.text ?: text)
        history.clear()
        selection = 0..0
        version.value++
        val isUnsaved = !savedText.contentEquals(buffer)
        if (draft != null && !isUnsaved) {
            baseHash = hash
            drafts.delete(uri)
        }
        _state.update {
            it.copy(
                isLoading = false,
                problem = null,
                isUnsaved = isUnsaved,
                message = if (isUnsaved) "Your changes from last time are back. They are not saved yet." else null
            )
        }
    }

    // What the text field starts with when the screen is made anew.
    fun currentText(): String = buffer.toString()
    fun currentVersion(): Int = version.value
    fun currentSelection(): IntRange = selection

    fun onEdit(edit: TextEdit) {
        change(edit)
        history.record(edit, SystemClock.uptimeMillis())
        afterChange()
    }

    /** The change that the text field has to make as well, or null when there is nothing to undo. */
    fun undo(): TextEdit? = history.undo()?.also { change(it); afterChange() }
    fun redo(): TextEdit? = history.redo()?.also { change(it); afterChange() }

    private fun change(edit: TextEdit) {
        buffer.replace(edit.start, edit.start + edit.removed.length, edit.inserted)
        version.value++
    }

    private fun afterChange() {
        updateFlags()
        draftJob?.cancel()
        draftJob = viewModelScope.launch {
            delay(400)
            keepDraft()
        }
    }

    private fun updateFlags() {
        val isUnsaved = buffer.length != savedText.length || !savedText.contentEquals(buffer)
        _state.update { it.copy(isUnsaved = isUnsaved, canUndo = history.canUndo, canRedo = history.canRedo) }
    }

    fun onCursor(start: Int, end: Int, line: Int, column: Int) {
        selection = start..end
        _state.update { it.copy(line = line, column = column, cursor = start) }
    }

    /** Called when the app leaves the screen, after which Android may close it without a word. */
    fun onStop() {
        draftJob?.cancel()
        viewModelScope.launch { keepDraft() }
    }

    private suspend fun keepDraft() = draftLock.withLock {
        val now = state.value
        if (now.isLoading || now.problem != null) return@withLock
        if (now.isUnsaved) drafts.write(uri, Draft(baseHash, buffer.toString())) else drafts.delete(uri)
    }

    private suspend fun dropDraft() {
        draftJob?.cancel()
        draftLock.withLock { drafts.delete(uri) }
    }

    // region Find

    /**
     * Where the match after or before the cursor is, going round at the end. Null when there is none.
     * With [stay], a match right at the cursor counts too, which keeps the place while the word is being typed.
     */
    fun find(forward: Boolean, stay: Boolean = false): IntRange? {
        val word = query.value.orEmpty()
        val matches = Find.matches(buffer.toString(), word)
        if (matches.isEmpty()) return null
        val here = selection.first
        val isOnMatch = !stay && here in matches && selection.last == here + word.length
        val start = if (forward) {
            matches.firstOrNull { it > here || (it == here && !isOnMatch) } ?: matches.first()
        } else {
            matches.lastOrNull { it < here } ?: matches.last()
        }
        return start..start + word.length
    }

    // endregion

    // region Saving and leaving

    fun save(then: Leave? = null, overwrite: Boolean = false, asUtf8: Boolean = false) {
        if (isSaving) return
        isSaving = true
        ask(null)
        viewModelScope.launch {
            try {
                val text = buffer.toString()
                val old = state.value.format
                val format = if (asUtf8) utf8(old) else old
                val bytes = withContext(Dispatchers.Default) { TextCodec.encode(text, format) }
                if (bytes == null) {
                    ask(EditorQuestion.DoesNotFit(format, then))
                    return@launch
                }
                if (!overwrite && isChangedOnDisk(bytes)) {
                    ask(EditorQuestion.ChangedByOther(then))
                    return@launch
                }
                files.write(uri, bytes)
                saved(text, bytes, format)
                _state.update { it.copy(leave = then) }
            } catch (e: FileProblem) {
                ask(EditorQuestion.NotSaved(e.message.orEmpty(), then))
            } finally {
                isSaving = false
            }
        }
    }

    private suspend fun isChangedOnDisk(new: ByteArray): Boolean {
        if (!files.exists(uri)) return false
        val now = try {
            files.readBytes(uri)
        } catch (e: FileProblem) {
            return false // writing will tell what is wrong
        }
        return Drafts.hash(now) != baseHash && !now.contentEquals(new)
    }

    /** Saves the text as a new file in the default folder, and goes on with that file. */
    fun saveCopy(then: Leave?) {
        if (isSaving) return
        isSaving = true
        ask(null)
        viewModelScope.launch {
            try {
                val text = buffer.toString()
                val (bytes, format) = withContext(Dispatchers.Default) {
                    val old = state.value.format
                    TextCodec.encode(text, old)?.let { it to old } ?: utf8(old).let { TextCodec.encode(text, it)!! to it }
                }
                val copy = files.saveInto(services.libraryFolder(), state.value.name, bytes)
                dropDraft()
                uri = copy
                saved["uri"] = copy.toString()
                saved(text, bytes, format)
                services.noteOpened(copy)
                val name = files.nameOf(copy)
                _state.update { it.copy(name = name, message = "Saved as ${files.describe(copy)}", leave = then) }
            } catch (e: FileProblem) {
                ask(EditorQuestion.NotSaved(e.message.orEmpty(), then))
            } finally {
                isSaving = false
            }
        }
    }

    private suspend fun saved(text: String, bytes: ByteArray, format: TextFormat) {
        savedText = text
        baseHash = Drafts.hash(bytes)
        _state.update { it.copy(format = format, size = bytes.size.toLong()) }
        updateFlags()
        draftJob?.cancel()
        keepDraft()
    }

    /** With a mark at the start, so that browsers don't take it for the old encoding. */
    private fun utf8(old: TextFormat) =
        TextFormat(Charsets.UTF_8, bom = FileTypes.isPage(state.value.name), lineBreak = old.lineBreak)

    fun requestLeave(to: Leave) {
        if (state.value.isUnsaved) ask(EditorQuestion.Unsaved(to)) else _state.update { it.copy(leave = to) }
    }

    fun discard(then: Leave) {
        ask(null)
        viewModelScope.launch {
            // Counts as saved from here on, so that no draft comes back.
            savedText = buffer.toString()
            updateFlags()
            dropDraft()
            _state.update { it.copy(leave = then) }
        }
    }

    fun ask(question: EditorQuestion?) = _state.update { it.copy(question = question) }

    fun messageShown() = _state.update { it.copy(message = null) }

    fun left() = _state.update { it.copy(leave = null) }

    // endregion

    private companion object {
        /** Android lays out a line as a whole after each letter, which takes too long from here on. */
        const val MAX_LINE = 200_000
    }
}

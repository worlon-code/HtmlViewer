package com.worlon.htmlviewer.ui.editor

import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.worlon.htmlviewer.Services
import com.worlon.htmlviewer.data.CharsetChoices
import com.worlon.htmlviewer.data.Draft
import com.worlon.htmlviewer.data.Drafts
import com.worlon.htmlviewer.data.FileProblem
import com.worlon.htmlviewer.data.FileRepository
import com.worlon.htmlviewer.data.FileTypes
import com.worlon.htmlviewer.data.TextCodec
import com.worlon.htmlviewer.data.TextFormat
import com.worlon.htmlviewer.text.Find
import com.worlon.htmlviewer.text.FindOptions
import com.worlon.htmlviewer.text.Json
import com.worlon.htmlviewer.text.JsonError
import com.worlon.htmlviewer.text.Parts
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.nio.charset.Charset

/** Where the person is going: back, to the preview, or to another file in the list beside this one. */
enum class Leave { BACK, PREVIEW, OTHER }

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
    /** The folder of the file, for below its name. */
    val place: String = "",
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
    /** Where the selection starts, as an offset in the whole text. */
    val cursor: Int = 0,
    /** A large file is shown in parts. */
    val isLarge: Boolean = false,
    val totalLines: Int = 1,
    /** The number of the first line on screen, counted from 0. */
    val firstLine: Int = 0,
    val hasPartBefore: Boolean = false,
    val hasPartAfter: Boolean = false,
    /** Goes up when the text field has to be filled anew. */
    val epoch: Int = 0,
    val question: EditorQuestion? = null,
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

    /** The line to start at, when the editor was opened from a search. */
    private var startLine: Int = saved.get<String>("line")?.toIntOrNull() ?: 0

    private val _state = MutableStateFlow(EditorState())
    val state: StateFlow<EditorState> = _state

    /** The text as it is now. The text field on screen reports each change, so it need not be copied for each letter. */
    private val buffer = StringBuilder()
    private val history = UndoHistory()

    /** The part of [buffer] that the text field holds. */
    private var partStart = 0
    private var partEnd = 0

    /** Goes up with each change of the text. */
    private val version = MutableStateFlow(0)

    private var savedText = ""
    private var savedFormat = TextFormat()

    /** Which content of the file this text was made from. Another content on disk means that someone else changed it. */
    private var baseHash = ""
    private var selection = 0..0
    private var isSaving = false
    private var wasDeleted = false
    private var draftJob: Job? = null
    private val draftLock = Mutex()

    /** Null while the search bar is closed. */
    val query = MutableStateFlow<String?>(null)
    val replacement = MutableStateFlow("")
    val findOptions = MutableStateFlow(FindOptions())

    /** The colors for the newest text. They follow a moment after the typing. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val highlights: StateFlow<Highlights> =
        combine(version, query, findOptions, state.map { it.name to it.epoch }.distinctUntilChanged()) { v, find, options, file ->
            Wanted(v, find.orEmpty(), options, file.first, file.second)
        }
            .distinctUntilChanged()
            .mapLatest { wanted ->
                val isLarge = state.value.isLarge
                delay(if (isLarge) 300L else 100L)
                val text = buffer.toString()
                val from = partStart.coerceIn(0, text.length)
                val to = partEnd.coerceIn(from, text.length)
                withContext(Dispatchers.Default) {
                    val all = Find.matches(text, wanted.query, wanted.options)
                    val length = wanted.query.length
                    Highlights(
                        version = wanted.version,
                        // Large files have no code colours, to keep them quick.
                        tokens = if (isLarge) emptyList() else Syntax.tokens(text, wanted.name),
                        matches = all.filter { it >= from && it + length <= to }.map { it - from },
                        matchLength = length,
                        all = all,
                        epoch = wanted.epoch
                    )
                }
            }
            .stateIn(viewModelScope, SharingStarted.Eagerly, Highlights(-1))

    private data class Wanted(val version: Int, val query: String, val options: FindOptions, val name: String, val epoch: Int)

    /** How the text looks. Null until the settings are read, so that the editor never changes before their eyes. */
    val look: StateFlow<Pair<Int, Boolean>?> =
        combine(services.settings.fontSizeFlow, services.settings.wordWrapFlow) { size, wrap -> size to wrap }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        load()
        viewModelScope.launch {
            services.whereabouts.collect { (old, new) -> moved(old, new) }
        }
    }

    private suspend fun moved(old: Uri, new: Uri?) {
        val now = services.newPlace(uri, old, new)
        if (now == uri) return
        if (now == null) {
            // Changes that are not saved stay on screen, to be saved as a copy.
            if (state.value.isUnsaved) {
                wasDeleted = true
                services.tell("This file was deleted. Save a copy to keep your changes.")
            } else {
                _state.update { it.copy(leave = Leave.BACK) }
            }
            return
        }
        uri = now
        saved["uri"] = now.toString()
        val (name, place) = describe()
        _state.update { it.copy(name = name, place = place) }
    }

    private suspend fun describe(): Pair<String, String> = withContext(Dispatchers.IO) {
        files.nameOf(uri) to runCatching { files.placeOf(uri) }.getOrDefault("")
    }

    fun load() {
        val epoch = _state.value.epoch + 1
        _state.value = EditorState(epoch = epoch)
        viewModelScope.launch {
            val (name, place) = describe()
            _state.update { it.copy(name = name, place = place) }
            val draft = drafts.read(uri)
            try {
                val loaded = services.readText(uri, FileRepository.MAX_EDIT_BYTES)
                val longestLine = withContext(Dispatchers.Default) { loaded.text.lineSequence().maxOf { it.length } }
                if (longestLine > MAX_LINE) {
                    throw FileProblem("This file is too large to edit here, because it has a line of $longestLine characters.")
                }
                val hash = Drafts.hash(loaded.bytes)
                savedFormat = loaded.format
                _state.update {
                    it.copy(
                        format = loaded.format,
                        size = loaded.bytes.size.toLong(),
                        isLarge = loaded.bytes.size > FileRepository.MAX_SHOWN_BYTES
                    )
                }
                show(loaded.text, hash, draft)
                services.noteOpened(uri)
            } catch (e: FileProblem) {
                // The file is gone or damaged, but the unsaved text is still here.
                if (draft != null) show("", "", draft)
                else _state.update { it.copy(isLoading = false, problem = e.message) }
            } catch (e: OutOfMemoryError) {
                _state.update { it.copy(isLoading = false, problem = "This file is too large for the memory of this phone.") }
            }
        }
    }

    private suspend fun show(text: String, hash: String, draft: Draft?) {
        savedText = text
        baseHash = draft?.baseHash ?: hash
        buffer.setLength(0)
        buffer.append(draft?.text ?: text)
        history.clear()
        val isLarge = state.value.isLarge || buffer.length > FileRepository.MAX_SHOWN_BYTES
        val start = if (startLine > 0) Parts.startOfLine(buffer, startLine) else 0
        startLine = 0
        selection = start..start
        _state.update { it.copy(isLarge = isLarge, totalLines = Parts.breaks(buffer) + 1) }
        takePart(start)
        version.value++
        val isUnsaved = !savedText.contentEquals(buffer)
        if (draft != null && !isUnsaved) {
            baseHash = hash
            drafts.delete(uri)
        }
        _state.update { it.copy(isLoading = false, problem = null, isUnsaved = isUnsaved) }
        if (isUnsaved) services.tell("Your changes from last time are back. They are not saved yet.")
    }

    // region Parts

    /** Makes the part with [offset] the one that the text field gets. */
    private fun takePart(offset: Int) {
        val part = if (state.value.isLarge) Parts.at(buffer, offset) else Parts.Part(0, buffer.length, 0)
        partStart = part.start
        partEnd = part.end
        _state.update {
            it.copy(
                firstLine = part.firstLine,
                hasPartBefore = partStart > 0,
                hasPartAfter = partEnd < buffer.length,
                epoch = it.epoch + 1
            )
        }
    }

    /** The next part, or the one before. */
    fun turn(forward: Boolean) {
        val offset = if (forward) partEnd + 1 else partStart - 1
        if (offset < 0 || offset > buffer.length) return
        takePart(offset)
        selection = partStart..partStart
        _state.update { it.copy(cursor = partStart, line = it.firstLine + 1, column = 1) }
    }

    // What the text field starts with when it is made anew.
    fun currentText(): String = buffer.substring(partStart, partEnd)
    fun currentVersion(): Int = version.value
    fun currentSelection(): IntRange = (selection.first - partStart)..(selection.last - partStart)

    /**
     * Selects from [start] to [end] of the whole text. Returns the same as offsets in the text field, or null
     * when the field is filled anew, which then selects by itself.
     */
    fun select(start: Int, end: Int): IntRange? {
        selection = start..end
        if (start < partStart || end > partEnd) {
            takePart(start)
            return null
        }
        return (start - partStart)..(end - partStart)
    }

    fun goToLine(number: Int): IntRange? {
        val start = Parts.startOfLine(buffer, number)
        return select(start, start)
    }

    // endregion

    /** A change that was typed into the text field. */
    fun onEdit(edit: TextEdit) {
        val whole = edit.copy(start = partStart + edit.start)
        change(whole)
        history.record(whole, SystemClock.uptimeMillis())
        afterChange()
    }

    /** The change that the text field has to make as well, or null when it has nothing to do. */
    fun undo(): TextEdit? = history.undo()?.let(::make)
    fun redo(): TextEdit? = history.redo()?.let(::make)

    /** Makes a change that did not come from typing. */
    private fun make(edit: TextEdit): TextEdit? {
        val fits = edit.start >= partStart && edit.start + edit.removed.length <= partEnd
        change(edit)
        val end = edit.start + edit.inserted.length
        selection = end..end
        if (!fits) takePart(edit.start)
        afterChange()
        return if (fits) edit.copy(start = edit.start - partStart) else null
    }

    private fun change(edit: TextEdit) {
        buffer.replace(edit.start, edit.start + edit.removed.length, edit.inserted)
        if (edit.start >= partStart && edit.start + edit.removed.length <= partEnd) {
            partEnd += edit.inserted.length - edit.removed.length
        }
        val lines = Parts.breaks(edit.inserted) - Parts.breaks(edit.removed)
        if (lines != 0) _state.update { it.copy(totalLines = it.totalLines + lines) }
        version.value++
    }

    private fun afterChange() {
        updateFlags()
        draftJob?.cancel()
        draftJob = viewModelScope.launch {
            // Writing a large text takes a while, so it waits for a longer pause.
            delay(if (state.value.isLarge) 2_000L else 400L)
            keepDraft()
        }
    }

    private fun updateFlags() {
        val isUnsaved = state.value.format != savedFormat ||
            buffer.length != savedText.length || !savedText.contentEquals(buffer)
        _state.update { it.copy(isUnsaved = isUnsaved, canUndo = history.canUndo, canRedo = history.canRedo) }
    }

    /** [start] and [end] are offsets in the text field, [line] and [column] count from 1 in it. */
    fun onCursor(start: Int, end: Int, line: Int, column: Int) {
        selection = (partStart + start)..(partStart + end)
        _state.update { it.copy(line = it.firstLine + line, column = column, cursor = partStart + start) }
    }

    /** Called when the app leaves the screen, after which Android may close it without a word. */
    fun onStop() {
        draftJob?.cancel()
        viewModelScope.launch { keepDraft() }
    }

    private suspend fun keepDraft() = draftLock.withLock {
        val now = state.value
        if (now.isLoading || now.problem != null) return@withLock
        try {
            if (now.isUnsaved) drafts.write(uri, Draft(baseHash, buffer.toString())) else drafts.delete(uri)
        } catch (e: OutOfMemoryError) {
            services.tell("There is not enough memory to keep a spare copy. Save soon.")
        }
    }

    private suspend fun dropDraft() {
        draftJob?.cancel()
        draftLock.withLock { drafts.delete(uri) }
    }

    // region Find and replace

    private fun matches(): List<Int> = Find.matches(buffer.toString(), query.value.orEmpty(), findOptions.value)

    /**
     * Where the match after or before the cursor is, going round at the end. Null when there is none.
     * With [stay], a match right at the cursor counts too, which keeps the place while the word is being typed.
     */
    fun find(forward: Boolean, stay: Boolean = false): IntRange? {
        val word = query.value.orEmpty()
        val matches = matches()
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

    /** Replaces the match that is selected. Without one, nothing changes and the next one gets selected instead. */
    fun replaceOne(): TextEdit? {
        val length = query.value.orEmpty().length
        val start = selection.first
        if (length == 0 || selection.last != start + length || start !in matches()) return null
        val edit = TextEdit(start, buffer.substring(start, start + length), replacement.value)
        return replace(edit)
    }

    /** Replaces every match, as one step for Undo. */
    fun replaceAll(): TextEdit? {
        val found = matches()
        val edit = Find.replaceAll(buffer.toString(), found, query.value.orEmpty().length, replacement.value) ?: return null
        services.tell("Replaced ${found.size}")
        return replace(edit)
    }

    private fun replace(edit: TextEdit): TextEdit? {
        history.seal()
        history.record(edit, SystemClock.uptimeMillis())
        history.seal()
        return make(edit)
    }

    // endregion

    /** Puts a JSON text one value to a line, as one step for Undo. */
    fun format(): TextEdit? {
        if (state.value.isLarge) {
            services.tell("This file is too large to format here.")
            return null
        }
        val old = buffer.toString()
        val new = try {
            Json.format(old)
        } catch (e: JsonError) {
            services.tell("Not valid JSON. Line ${e.line}, column ${e.column}: ${e.message}")
            return null
        }
        val edit = TextEdit.between(old, new)
        if (edit == null) {
            services.tell("It is formatted already.")
            return null
        }
        return replace(edit)
    }

    // region Character set

    /** Reads the file again in [charset]. Only without unsaved changes, which would be lost. */
    fun readAgain(charset: Charset) {
        val name = CharsetChoices.labelOf(charset)
        if (state.value.isUnsaved) return services.tell("Save or undo your changes first, so that nothing is lost.")
        viewModelScope.launch {
            try {
                val bytes = files.readBytes(uri, FileRepository.MAX_EDIT_BYTES)
                val fits = withContext(Dispatchers.Default) { TextCodec.decodeAs(bytes, charset) } != null
                if (!fits) return@launch services.tell("This file can't be read as $name without damaging it.")
                services.settings.saveCharset(uri.toString(), charset.name())
                load()
            } catch (e: FileProblem) {
                services.tell(e.message.orEmpty())
            } catch (e: OutOfMemoryError) {
                services.tell("This file is too large for the memory of this phone.")
            }
        }
    }

    /** The next save writes the file in [charset]. */
    fun saveIn(charset: Charset) {
        _state.update { it.copy(format = TextCodec.formatFor(charset, it.format)) }
        updateFlags()
    }

    // endregion

    // region Saving and leaving

    fun save(then: Leave? = null, overwrite: Boolean = false, asUtf8: Boolean = false) {
        if (isSaving) return
        isSaving = true
        ask(null)
        viewModelScope.launch {
            try {
                if (wasDeleted && !files.exists(uri)) {
                    ask(EditorQuestion.NotSaved("The file was deleted.", then))
                    return@launch
                }
                wasDeleted = false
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
                // So that the file is read the same way next time.
                if (format.charset != savedFormat.charset) services.settings.saveCharset(uri.toString(), format.charset.name())
                saved(text, bytes, format)
                _state.update { it.copy(leave = then) }
            } catch (e: FileProblem) {
                ask(EditorQuestion.NotSaved(e.message.orEmpty(), then))
            } catch (e: OutOfMemoryError) {
                ask(EditorQuestion.NotSaved("There is not enough memory to save a file of this size.", then))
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
                wasDeleted = false
                services.settings.saveCharset(copy.toString(), format.charset.name())
                saved(text, bytes, format)
                services.noteOpened(copy)
                services.noteChange()
                val (name, place) = describe()
                _state.update { it.copy(name = name, place = place, leave = then) }
                services.tell("Saved as ${files.describe(copy)}")
            } catch (e: FileProblem) {
                ask(EditorQuestion.NotSaved(e.message.orEmpty(), then))
            } catch (e: OutOfMemoryError) {
                ask(EditorQuestion.NotSaved("There is not enough memory to save a file of this size.", then))
            } finally {
                isSaving = false
            }
        }
    }

    private suspend fun saved(text: String, bytes: ByteArray, format: TextFormat) {
        savedText = text
        savedFormat = format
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
            savedFormat = state.value.format
            updateFlags()
            dropDraft()
            _state.update { it.copy(leave = then) }
        }
    }

    fun ask(question: EditorQuestion?) = _state.update { it.copy(question = question) }

    fun left() = _state.update { it.copy(leave = null) }

    // endregion

    private companion object {
        /** Android lays out a line as a whole after each letter, which takes too long from here on. */
        const val MAX_LINE = 200_000
    }
}

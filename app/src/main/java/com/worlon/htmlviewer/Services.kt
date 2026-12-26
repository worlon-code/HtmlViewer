package com.worlon.htmlviewer

import android.content.Context
import android.net.Uri
import com.worlon.htmlviewer.data.Bin
import com.worlon.htmlviewer.data.Downloads
import com.worlon.htmlviewer.data.Drafts
import com.worlon.htmlviewer.data.FileItem
import com.worlon.htmlviewer.data.FileProblem
import com.worlon.htmlviewer.data.FileRepository
import com.worlon.htmlviewer.data.LoadedText
import com.worlon.htmlviewer.data.Notice
import com.worlon.htmlviewer.data.Notices
import com.worlon.htmlviewer.data.SettingsRepository
import com.worlon.htmlviewer.data.Shortcuts
import com.worlon.htmlviewer.data.Updates
import com.worlon.htmlviewer.ui.common.nameOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.Charset

/** Everything that the screens share. There is one for the whole app, so that a new activity finds it as it was. */
class Services private constructor(context: Context) {
    val files = FileRepository(context)
    val settings = SettingsRepository(context)
    val shortcuts = Shortcuts(settings)
    val drafts = Drafts(context)
    val updates = Updates(context)
    val downloads = Downloads(context)

    /** For work that goes on when its screen closes. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val notices = Notices(scope)
    private val bin = Bin(files, settings) { uri -> forget(uri) }

    private val changeCount = MutableStateFlow(0)

    /** Goes up each time the app itself changes which files there are, so that lists can look again. */
    val changes: StateFlow<Int> = changeCount

    private val moves = MutableSharedFlow<Pair<Uri, Uri?>>(extraBufferCapacity = 64)

    /** Tells an open file where it went: from its old address to the new one, or to null when it was deleted. */
    val whereabouts: SharedFlow<Pair<Uri, Uri?>> = moves

    /** Holds the shared page that is on screen, so that the preview can load it like any other file. */
    val sharedPages = File(context.applicationContext.cacheDir, "shared")

    init {
        scope.launch { bin.emptyLeftovers() }
    }

    fun noteChange() = changeCount.update { it + 1 }

    fun tell(text: String) = notices.show(Notice(text))

    /** Where copies go: the default folder, or the app's own while that one can't be used. */
    suspend fun libraryFolder(): Uri =
        settings.selectedFolderUriFlow.first()?.let(Uri::parse)?.takeIf(files::canUse)
            ?: Uri.fromFile(files.appFolder)

    /** Reads a text in the character set that the person picked for it, if they did. */
    suspend fun readText(uri: Uri, limit: Int = FileRepository.MAX_SHOWN_BYTES): LoadedText =
        files.readText(uri, limit, pickedCharset(uri))

    suspend fun pickedCharset(uri: Uri): Charset? =
        settings.charsetOf(uri.toString())?.let { runCatching { Charset.forName(it) }.getOrNull() }

    /** Puts a file on the list of recent files, if the app can still open it another day. */
    suspend fun noteOpened(uri: Uri) {
        val item = withContext(Dispatchers.IO) { if (files.keepAccess(uri)) files.details(uri) else null }
        if (item != null) shortcuts.opened(item)
    }

    suspend fun rename(uri: Uri, newName: String): Uri {
        val new = files.rename(uri, newName)
        follow(uri, new, newName)
        noteChange()
        return new
    }

    suspend fun move(uri: Uri, folder: Uri): Uri {
        val new = files.move(uri, folder)
        follow(uri, new, withContext(Dispatchers.IO) { files.nameOf(new) })
        noteChange()
        return new
    }

    suspend fun copy(uri: Uri, folder: Uri): Uri = files.copy(uri, folder).also { noteChange() }

    /** Moves or copies everything in [items], and says how it went. Goes on when the screen that asked closes. */
    fun moveAll(items: List<FileItem>, folder: Uri, folderName: String, isCopy: Boolean) {
        scope.launch {
            var problem: String? = null
            val done = items.filter { item ->
                try {
                    if (isCopy) copy(item.uri, folder) else move(item.uri, folder)
                    true
                } catch (e: FileProblem) {
                    problem = problem ?: e.message
                    false
                }
            }
            val word = if (isCopy) "copied" else "moved"
            tell(
                when {
                    problem == null -> "${nameOf(items)} $word to $folderName"
                    done.isEmpty() -> problem.orEmpty()
                    else -> "${done.size} of ${items.size} $word to $folderName. $problem"
                }
            )
        }
    }

    /** Takes everything that the app knows about a file along to its new address. */
    private suspend fun follow(old: Uri, new: Uri, name: String) {
        shortcuts.renamed(old, new, name)
        if (new == old) return
        drafts.move(old, new)
        moves.tryEmit(old to new)
        settings.charsetOf(old.toString())?.let {
            settings.saveCharset(old.toString(), null)
            settings.saveCharset(new.toString(), it)
        }
    }

    /** Deletes with an Undo that shows for a few seconds. */
    suspend fun delete(items: List<FileItem>) {
        val hidden = bin.put(items)
        items.forEach { moves.tryEmit(it.uri to null) }
        noteChange()
        notices.show(
            Notice(
                text = "${nameOf(items)} deleted",
                action = "Undo",
                onAction = {
                    try {
                        bin.undo(hidden)
                    } catch (e: FileProblem) {
                        tell(e.message.orEmpty())
                    }
                    noteChange()
                },
                onGone = { bin.empty(hidden) }
            )
        )
    }

    /** Deletes at once, for places where a file can't be hidden first. */
    suspend fun deleteForGood(items: List<FileItem>) {
        try {
            for (item in items) {
                files.delete(item.uri)
                forget(item.uri)
            }
        } finally {
            noteChange()
        }
    }

    private suspend fun forget(uri: Uri) {
        moves.tryEmit(uri to null)
        shortcuts.deleted(uri)
        drafts.delete(uri)
        settings.saveCharset(uri.toString(), null)
    }

    /** Where a file at [uri] is after a move from [old] to [new], which may have been a folder above it. */
    fun newPlace(uri: Uri, old: Uri, new: Uri?): Uri? = when {
        uri == old -> new
        uri.scheme == "file" && uri.toString().startsWith("$old/") -> new?.let { Uri.parse("$it${uri.toString().removePrefix(old.toString())}") }
        else -> uri
    }

    companion object {
        @Volatile
        private var instance: Services? = null

        fun of(context: Context): Services = instance ?: synchronized(this) {
            instance ?: Services(context.applicationContext).also { instance = it }
        }
    }
}

package com.worlon.htmlviewer.data

import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** A short message at the bottom of the screen, perhaps with one thing to press. */
class Notice(val text: String, val action: String? = null, val onAction: suspend () -> Unit = {}, val onGone: suspend () -> Unit = {})

/** Shows one notice at a time. They belong to the app and not to a screen, so leaving a screen loses none. */
class Notices(private val scope: CoroutineScope) {

    private val shown = MutableStateFlow<Notice?>(null)
    val current: StateFlow<Notice?> = shown
    private var timer: Job? = null

    @Synchronized
    fun show(notice: Notice) {
        end(shown.value)
        shown.value = notice
        timer = scope.launch {
            delay(if (notice.action == null) SHORT_MS else LONG_MS)
            gone(notice)
        }
    }

    @Synchronized
    fun act(notice: Notice) {
        if (shown.value !== notice) return
        timer?.cancel()
        shown.value = null
        scope.launch { notice.onAction() }
    }

    @Synchronized
    fun gone(notice: Notice) {
        if (shown.value !== notice) return
        shown.value = null
        end(notice)
    }

    private fun end(notice: Notice?) {
        timer?.cancel()
        if (notice != null) scope.launch { notice.onGone() }
    }

    private companion object {
        const val SHORT_MS = 4_000L
        const val LONG_MS = 10_000L
    }
}

/**
 * Deletes in two steps. The first only hides the files, so that Undo can bring them back for a few seconds.
 * What is hidden is noted, so that a later start of the app ends what this one could not.
 */
class Bin(
    private val files: FileRepository,
    private val settings: SettingsRepository,
    private val whenDeleted: suspend (Uri) -> Unit
) {
    class Hidden(val item: FileItem, val uri: Uri)

    private val lock = Mutex()

    /** Hides all of [items] or none of them. */
    suspend fun put(items: List<FileItem>): List<Hidden> = lock.withLock {
        val hidden = mutableListOf<Hidden>()
        try {
            for (item in items) {
                val new = Hidden(item, files.hide(item))
                hidden += new
                settings.updateBin { it + new.uri.toString() }
            }
        } catch (e: Exception) {
            withContext(NonCancellable) { bringBack(hidden) }
            throw e
        }
        hidden
    }

    suspend fun undo(hidden: List<Hidden>) = lock.withLock { bringBack(hidden) }

    private suspend fun bringBack(hidden: List<Hidden>) {
        for (entry in hidden) {
            files.restore(entry.uri, entry.item.name)
            settings.updateBin { it - entry.uri.toString() }
        }
    }

    suspend fun empty(hidden: List<Hidden>) = lock.withLock {
        for (entry in hidden) {
            end(entry.uri)
            // Perhaps there is a new file with the old name by now.
            if (!files.exists(entry.item.uri)) whenDeleted(entry.item.uri)
        }
    }

    /** Deletes what was still hidden when the app last closed. */
    suspend fun emptyLeftovers() = lock.withLock {
        settings.binFlow.first().forEach { end(Uri.parse(it)) }
    }

    private suspend fun end(uri: Uri) {
        try {
            if (files.exists(uri)) files.delete(uri)
            settings.updateBin { it - uri.toString() }
        } catch (e: FileProblem) {
            // It stays noted, and the next start of the app tries again.
        }
    }
}

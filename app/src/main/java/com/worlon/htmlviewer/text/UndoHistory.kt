package com.worlon.htmlviewer.text

/** One change: at [start], [removed] made way for [inserted]. */
data class TextEdit(val start: Int, val removed: String, val inserted: String) {
    fun inverse() = TextEdit(start, inserted, removed)

    fun applyTo(text: String): String =
        text.substring(0, start) + inserted + text.substring(start + removed.length)

    companion object {
        /** The smallest single change that turns [old] into [new], or null when they are equal. */
        fun between(old: String, new: String): TextEdit? {
            if (old == new) return null
            val limit = minOf(old.length, new.length)
            var start = 0
            while (start < limit && old[start] == new[start]) start++
            var end = 0
            while (end < limit - start && old[old.length - 1 - end] == new[new.length - 1 - end]) end++
            return TextEdit(start, old.substring(start, old.length - end), new.substring(start, new.length - end))
        }
    }
}

/** Keeps the changes rather than whole copies of the text, and joins letters typed in one go. */
class UndoHistory(private val maxEdits: Int = 1_000, private val maxChars: Int = 4_000_000) {

    private class Entry(var edit: TextEdit, var time: Long, var open: Boolean)

    private val done = ArrayDeque<Entry>()
    private val undone = ArrayDeque<Entry>()

    val canUndo get() = done.isNotEmpty()
    val canRedo get() = undone.isNotEmpty()

    fun clear() {
        done.clear()
        undone.clear()
    }

    /** The next change starts a step of its own, such as around a replace. */
    fun seal() {
        done.lastOrNull()?.open = false
    }

    fun record(edit: TextEdit, now: Long) {
        undone.clear()
        val last = done.lastOrNull()
        val joined = if (last != null && last.open && now - last.time < JOIN_WITHIN_MS) join(last.edit, edit) else null
        if (last != null && joined != null) {
            last.edit = joined
            last.time = now
        } else {
            done.addLast(Entry(edit, now, open = true))
        }
        var chars = done.sumOf { it.edit.removed.length + it.edit.inserted.length }
        while (done.size > 1 && (done.size > maxEdits || chars > maxChars)) {
            val dropped = done.removeFirst().edit
            chars -= dropped.removed.length + dropped.inserted.length
        }
    }

    /** The change to make now, or null when there is nothing left to undo. */
    fun undo(): TextEdit? = move(done, undone)?.inverse()

    fun redo(): TextEdit? = move(undone, done)

    private fun move(from: ArrayDeque<Entry>, to: ArrayDeque<Entry>): TextEdit? {
        val entry = from.removeLastOrNull() ?: return null
        entry.open = false
        to.addLast(entry)
        return entry.edit
    }

    private fun join(a: TextEdit, b: TextEdit): TextEdit? {
        val typing = b.removed.isEmpty() && b.inserted.length == 1 && !b.inserted[0].isWhitespace() &&
            b.start == a.start + a.inserted.length && (a.inserted.isNotEmpty())
        val erasing = b.inserted.isEmpty() && b.removed.length == 1 && a.inserted.isEmpty() &&
            b.start + 1 == a.start
        return when {
            typing -> TextEdit(a.start, a.removed, a.inserted + b.inserted)
            erasing -> TextEdit(b.start, b.removed + a.removed, "")
            else -> null
        }
    }

    private companion object {
        const val JOIN_WITHIN_MS = 1_500L
    }
}

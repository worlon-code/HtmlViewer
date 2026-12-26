package com.worlon.htmlviewer.data

import com.worlon.htmlviewer.text.Find
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

data class SearchOptions(val subfolders: Boolean = false, val inside: Boolean = false, val onlyPages: Boolean = false) {
    /** Whether the open folder's own list is not enough to answer. */
    val looksFurther get() = subfolders || inside
}

/** A line that holds the words, cut to what fits on a row. The words are at [start] in [text]. */
data class LineHit(val line: Int, val text: String, val start: Int, val length: Int)

/** A file or folder that was found, by its name when [line] is null. [folders] lead to it from the searched one. */
data class SearchHit(val item: FileItem, val folders: List<FileItem>, val line: LineHit? = null)

object Search {
    const val MAX_HITS = 300
    private const val MAX_FILES = 20_000
    private const val MAX_DEPTH = 30
    private const val LINES_PER_FILE = 3
    private const val BEFORE = 18
    private const val SHOWN = 90

    /** Looks through [folder] and gives each find as soon as it is there. What can't be read is left out. */
    fun run(files: FileRepository, folder: FileItem, query: String, options: SearchOptions): Flow<SearchHit> = flow {
        val waiting = ArrayDeque(listOf(folder to emptyList<FileItem>()))
        var hits = 0
        var seen = 0
        while (waiting.isNotEmpty() && hits < MAX_HITS && seen < MAX_FILES) {
            currentCoroutineContext().ensureActive()
            val (current, above) = waiting.removeFirst()
            val items = try {
                files.listFiles(current.uri).sortedBy { it.name.lowercase() }
            } catch (e: FileProblem) {
                continue
            }
            for (item in items) {
                currentCoroutineContext().ensureActive()
                seen++
                if (item.isDirectory) {
                    if (options.subfolders && above.size < MAX_DEPTH) waiting += item to above + item
                    if (options.onlyPages) continue
                } else if (options.onlyPages && !FileTypes.isPage(item.name)) {
                    continue
                }
                if (item.name.contains(query, ignoreCase = true)) {
                    emit(SearchHit(item, above))
                    hits++
                }
                if (options.inside && !item.isDirectory && !FileTypes.isPicture(item.name) &&
                    item.size <= FileRepository.MAX_SHOWN_BYTES
                ) {
                    val text = try {
                        files.readText(item.uri).text
                    } catch (e: FileProblem) {
                        continue
                    }
                    for (line in linesWith(text, query)) {
                        emit(SearchHit(item, above, line))
                        hits++
                    }
                }
            }
        }
    }.flowOn(Dispatchers.IO)

    fun linesWith(text: String, query: String, limit: Int = LINES_PER_FILE): List<LineHit> {
        val found = mutableListOf<LineHit>()
        var line = 1
        var counted = 0
        var lineEnd = -1
        for (match in Find.matches(text, query)) {
            if (match < lineEnd) continue // the same line once more
            for (i in counted until match) if (text[i] == '\n') line++
            counted = match
            val lineStart = text.lastIndexOf('\n', match - 1) + 1
            lineEnd = text.indexOf('\n', match).let { if (it < 0) text.length else it }
            val first = (lineStart until match).firstOrNull { !text[it].isWhitespace() } ?: match
            val from = if (match - first > BEFORE) match - BEFORE else first
            val shown = text.substring(from, minOf(lineEnd, from + SHOWN)).replace('\t', ' ')
            val mark = if (from > first) "…" else ""
            val start = match - from + mark.length
            val whole = mark + shown
            found += LineHit(line, whole, start, minOf(query.length, whole.length - start))
            if (found.size == limit) break
        }
        return found
    }
}

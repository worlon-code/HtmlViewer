package com.worlon.htmlviewer.text

/** One line of a subtitle file. The times are kept as the file has them. */
data class Cue(val start: String, val end: String, val text: String)

/** Reads SRT and VTT files, which differ only in small things. */
object Subtitles {

    private val TIMES = Regex("""^\s*((?:\d+:)?\d{1,2}:\d{2}[.,]\d{1,3})\s*-->\s*((?:\d+:)?\d{1,2}:\d{2}[.,]\d{1,3})""")

    fun parse(text: String): List<Cue> {
        val cues = mutableListOf<Cue>()
        val lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        var i = 0
        while (i < lines.size) {
            val times = TIMES.find(lines[i])
            if (times == null) {
                i++ // a number, a name, a note or an empty line
                continue
            }
            i++
            val words = mutableListOf<String>()
            while (i < lines.size && lines[i].isNotBlank() && TIMES.find(lines[i]) == null) words += lines[i++]
            // Without an empty line between them, the number of the next cue is not part of this one.
            if (i < lines.size && lines[i].isNotBlank() && words.lastOrNull()?.trim()?.toIntOrNull() != null) {
                words.removeAt(words.lastIndex)
            }
            cues += Cue(times.groupValues[1], times.groupValues[2], words.joinToString("\n"))
        }
        return cues
    }

    /** The time to a tenth of a second, and without hours when there are none. */
    fun shortTime(time: String): String {
        val whole = time.substringBefore('.').substringBefore(',')
        val tenth = time.drop(whole.length + 1).take(1).ifEmpty { "0" }
        val parts = whole.split(':')
        val shown = if (parts.size == 3 && (parts[0].toIntOrNull() ?: 0) == 0) "${parts[1]}:${parts[2]}" else whole
        return "$shown.$tenth"
    }
}

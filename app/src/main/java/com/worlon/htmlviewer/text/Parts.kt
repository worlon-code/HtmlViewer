package com.worlon.htmlviewer.text

/**
 * Cuts a long text into parts that a text field can hold. Parts end at line breaks, and the break between
 * two parts belongs to neither, so typing at the end of a part can't run into the next one unseen.
 */
object Parts {

    const val SIZE = 200_000

    /** A part from [start] up to [end], whose first line is number [firstLine], counted from 0. */
    data class Part(val start: Int, val end: Int, val firstLine: Int)

    /** The part that holds [offset]. */
    fun at(text: CharSequence, offset: Int, size: Int = SIZE): Part {
        var start = 0
        var line = 0
        while (true) {
            var end = minOf(start.toLong() + size, text.length.toLong()).toInt()
            while (end < text.length && text[end] != '\n') end++
            if (offset <= end || end >= text.length) return Part(start, end, line)
            line += breaks(text, start, end + 1)
            start = end + 1
        }
    }

    fun breaks(text: CharSequence, from: Int = 0, to: Int = text.length): Int {
        var count = 0
        for (i in from until to) if (text[i] == '\n') count++
        return count
    }

    /** Where line [number], counted from 1, starts. A number past the end gives the last line. */
    fun startOfLine(text: CharSequence, number: Int): Int {
        var line = 1
        var start = 0
        var i = 0
        while (line < number && i < text.length) {
            if (text[i] == '\n') {
                line++
                start = i + 1
            }
            i++
        }
        return start
    }
}

package com.worlon.htmlviewer.text

data class FindOptions(val matchCapitals: Boolean = false, val wholeWords: Boolean = false)

object Find {

    /** Where [query] starts in [text], without overlaps. */
    fun matches(text: String, query: String, options: FindOptions = FindOptions()): List<Int> {
        if (query.isEmpty()) return emptyList()
        val found = ArrayList<Int>()
        var i = text.indexOf(query, ignoreCase = !options.matchCapitals)
        while (i >= 0) {
            val counts = !options.wholeWords || isWhole(text, i, query)
            if (counts) found += i
            i = text.indexOf(query, if (counts) i + query.length else i + 1, ignoreCase = !options.matchCapitals)
        }
        return found
    }

    /**
     * One change that puts [replacement] in the place of every match, or null when there is none.
     * As one change, a single Undo takes all of it back.
     */
    fun replaceAll(text: String, matches: List<Int>, length: Int, replacement: String): TextEdit? {
        if (matches.isEmpty()) return null
        val start = matches.first()
        val end = matches.last() + length
        val new = StringBuilder()
        var from = start
        for (match in matches) {
            new.append(text, from, match).append(replacement)
            from = match + length
        }
        return TextEdit(start, text.substring(start, end), new.toString())
    }

    private fun isWhole(text: String, start: Int, query: String): Boolean {
        val end = start + query.length
        val before = start > 0 && isWord(text[start - 1]) && isWord(query.first())
        val after = end < text.length && isWord(text[end]) && isWord(query.last())
        return !before && !after
    }

    private fun isWord(c: Char) = c.isLetterOrDigit() || c == '_'
}

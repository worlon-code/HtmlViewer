package com.worlon.htmlviewer.text

object Csv {

    /** Reads rows as RFC 4180 describes them: quoted cells may hold commas, quotes and line breaks. */
    fun parse(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var wasQuoted = false
        var i = 0

        fun endCell() {
            row.add(cell.toString())
            cell.setLength(0)
            wasQuoted = false
        }

        fun endRow() {
            val empty = row.isEmpty() && cell.isEmpty() && !wasQuoted
            endCell()
            if (!empty) rows.add(row)
            row = mutableListOf()
        }

        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && text.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
                quoted && c == '"' -> quoted = false
                quoted -> cell.append(c)
                // A quote only opens a quoted cell at its start. Elsewhere it is a plain character.
                c == '"' && cell.isBlank() && !wasQuoted -> { cell.setLength(0); quoted = true; wasQuoted = true }
                c == ',' -> endCell()
                c == '\n' || c == '\r' -> {
                    if (c == '\r' && text.getOrNull(i + 1) == '\n') i++
                    endRow()
                }
                else -> cell.append(c)
            }
            i++
        }
        if (row.isNotEmpty() || cell.isNotEmpty() || wasQuoted) endRow()
        return rows
    }
}

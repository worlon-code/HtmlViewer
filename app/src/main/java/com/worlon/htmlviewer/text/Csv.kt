package com.worlon.htmlviewer.text

object Csv {

    /** What can stand between the cells of a table. */
    val SEPARATORS = listOf(',', ';', '\t', '|')

    private const val SAMPLE_ROWS = 20

    /** Reads rows as RFC 4180 describes them: quoted cells may hold separators, quotes and line breaks. */
    fun parse(text: String, separator: Char = ',', maxRows: Int = Int.MAX_VALUE): List<List<String>> {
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

        while (i < text.length && rows.size < maxRows) {
            val c = text[i]
            when {
                quoted && c == '"' && text.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
                quoted && c == '"' -> quoted = false
                quoted -> cell.append(c)
                // A quote only opens a quoted cell at its start. Elsewhere it is a plain character.
                c == '"' && cell.isBlank() && !wasQuoted -> { cell.setLength(0); quoted = true; wasQuoted = true }
                c == separator -> endCell()
                c == '\n' || c == '\r' -> {
                    if (c == '\r' && text.getOrNull(i + 1) == '\n') i++
                    endRow()
                }
                else -> cell.append(c)
            }
            i++
        }
        if (rows.size < maxRows && (row.isNotEmpty() || cell.isNotEmpty() || wasQuoted)) endRow()
        return rows
    }

    /**
     * Finds the separator of a table by trying each one on the first rows. The one that cuts the most rows
     * into the same number of cells wins, and a comma when nothing does.
     */
    fun separatorOf(text: String): Char {
        declared(text)?.let { return it }
        val sample = text.take(64 * 1024)
        return SEPARATORS.map { it to score(parse(sample, it, SAMPLE_ROWS)) }
            .filter { it.second > 0 }
            .maxByOrNull { it.second }?.first ?: ','
    }

    /** The table without the "sep=;" line that Excel can put above it. */
    fun withoutDeclaration(text: String): String =
        if (declared(text) == null) text else text.dropWhile { it != '\n' && it != '\r' }.trimStart('\r', '\n')

    /** Excel can name the separator in a first line such as "sep=;". */
    private fun declared(text: String): Char? {
        if (!text.startsWith("sep=", ignoreCase = true)) return null
        val separator = text.getOrNull(4) ?: return null
        val next = text.getOrNull(5)
        return separator.takeIf { it in SEPARATORS && (next == null || next == '\n' || next == '\r') }
    }

    private fun score(rows: List<List<String>>): Double {
        val (size, count) = rows.groupingBy { it.size }.eachCount().filterKeys { it > 1 }
            .maxByOrNull { it.value * 1_000 + minOf(it.key, 999) } ?: return 0.0
        // How even the rows are counts first, how many cells they have only decides between equals.
        return count.toDouble() / rows.size + minOf(size, 100) / 1_000.0
    }
}

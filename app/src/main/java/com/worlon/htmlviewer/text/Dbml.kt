package com.worlon.htmlviewer.text

/** A database described in DBML, as far as a diagram shows it. */
data class Schema(val tables: List<Table>, val links: List<Link>, val enums: List<EnumType>) {

    data class Table(val name: String, val columns: List<Column>)

    data class Column(
        val name: String,
        val type: String,
        val isKey: Boolean = false,
        val isRequired: Boolean = false,
        val isUnique: Boolean = false,
        /** Set for a column that a link starts at. */
        val isForeign: Boolean = false
    )

    /** From one column to another. [fromMany] and [toMany] say which ends stand for many rows. */
    data class Link(
        val fromTable: Int,
        val fromColumn: Int,
        val toTable: Int,
        val toColumn: Int,
        val fromMany: Boolean,
        val toMany: Boolean
    )

    data class EnumType(val name: String, val values: List<String>)
}

/**
 * Reads tables, their columns, the references between them and enums. What a diagram has no place for, such as
 * notes, indexes and project settings, is passed over, and so is a reference to something that isn't there.
 */
object Dbml {

    private class Token(val text: String, val line: Int, val isQuoted: Boolean = false, val isText: Boolean = false)

    private class Ref(val from: String, val fromColumns: List<String>, val mark: String, val to: String, val toColumns: List<String>)

    fun parse(source: String): Schema = Parser(tokens(source)).read()

    private fun tokens(s: String): List<Token> {
        val out = ArrayList<Token>()
        var i = 0
        var line = 1

        fun skipTo(end: String, from: Int): Int {
            val found = s.indexOf(end, from)
            val stop = if (found < 0) s.length else found + end.length
            for (k in i until stop) if (s[k] == '\n') line++
            return stop
        }

        while (i < s.length) {
            val c = s[i]
            when {
                c == '\n' -> { line++; i++ }
                c.isWhitespace() || c == '\uFEFF' -> i++
                s.startsWith("//", i) -> while (i < s.length && s[i] != '\n') i++
                s.startsWith("/*", i) -> i = skipTo("*/", i + 2)
                s.startsWith("'''", i) -> {
                    val at = line
                    i = skipTo("'''", i + 3)
                    out.add(Token("", at, isText = true))
                }
                c == '\'' || c == '"' || c == '`' -> {
                    val start = ++i
                    while (i < s.length && s[i] != c && s[i] != '\n') i += if (s[i] == '\\') 2 else 1
                    val end = minOf(i, s.length)
                    // Double quotes hold a name; the others hold a text or a formula.
                    out.add(Token(s.substring(start, end), line, isQuoted = c == '"', isText = c != '"'))
                    if (i < s.length && s[i] == c) i++
                }
                s.startsWith("<>", i) -> { out.add(Token("<>", line)); i += 2 }
                c.isLetterOrDigit() || c == '_' || c == '#' -> {
                    val start = i
                    while (i < s.length && (s[i].isLetterOrDigit() || s[i] == '_' || s[i] == '#')) i++
                    out.add(Token(s.substring(start, i), line))
                }
                else -> { out.add(Token(c.toString(), line)); i++ }
            }
        }
        return out
    }

    private class Parser(private val tokens: List<Token>) {
        private var at = 0
        private val tables = ArrayList<Schema.Table>()
        private val aliases = HashMap<String, Int>()
        private val refs = ArrayList<Ref>()
        private val enums = ArrayList<Schema.EnumType>()

        private val more get() = at < tokens.size
        private fun peek(ahead: Int = 0): String = tokens.getOrNull(at + ahead)?.let { if (it.isQuoted || it.isText) "\u0000" else it.text } ?: ""
        private fun next(): Token = tokens[at++]
        private fun take(text: String): Boolean = (peek() == text).also { if (it) at++ }

        fun read(): Schema {
            while (more) {
                val word = next()
                when (word.text.lowercase()) {
                    "table" -> table()
                    "ref" -> ref()
                    "enum" -> enum()
                    else -> {
                        // Project, TableGroup, Note and anything newer: passed over with its block.
                        while (more && peek() != "{" && tokens[at].line == word.line) at++
                        if (peek() == "{") skip("{", "}")
                    }
                }
            }
            return Schema(marked(), links(), enums)
        }

        /** Passes over a pair of brackets and all between them. */
        private fun skip(open: String, close: String) {
            var depth = 0
            while (more) {
                val t = peek()
                at++
                if (t == open) depth++
                if (t == close && --depth == 0) return
            }
        }

        /** A name, which a schema can stand before, such as public.users. */
        private fun name(): String {
            if (!more) return ""
            val name = StringBuilder(next().text)
            while (peek() == "." && peek(1) != "(") {
                at++
                if (more) name.append('.').append(next().text)
            }
            return name.toString()
        }

        private fun table() {
            val name = name()
            var alias: String? = null
            if (peek().equals("as", ignoreCase = true)) {
                at++
                alias = name()
            }
            if (peek() == "[") skip("[", "]")
            if (!take("{")) return
            val columns = ArrayList<Schema.Column>()
            while (more && !take("}")) {
                val first = tokens[at]
                val word = peek().lowercase()
                when {
                    word == "note" && (peek(1) == ":" || peek(1) == "{") -> {
                        at++
                        if (take(":")) at++ else skip("{", "}")
                    }
                    (word == "indexes" || word == "checks") && peek(1) == "{" -> {
                        at++
                        skip("{", "}")
                    }
                    else -> column(name, first.line)?.let { columns.add(it) }
                }
            }
            val index = tables.size
            tables.add(Schema.Table(name, columns))
            aliases[name] = index
            aliases.putIfAbsent(name.substringAfterLast('.'), index)
            if (alias != null) aliases[alias] = index
        }

        private fun column(table: String, line: Int): Schema.Column? {
            val name = next().text
            val type = StringBuilder()
            var depth = 0
            // The type runs to the settings or to the end of the line, such as varchar(255) or int[].
            while (more && tokens[at].line == line && (depth > 0 || peek() != "}")) {
                val t = peek()
                if (depth == 0 && t == "[" && peek(1) != "]") break
                if (t == "(") depth++
                if (t == ")") depth--
                type.append(next().text)
                if (t == ",") type.append(' ')
            }
            var isKey = false
            var isRequired = false
            var isUnique = false
            if (peek() == "[") {
                for (setting in settings()) {
                    val words = setting.joinToString(" ") { it.text.lowercase() }
                    when {
                        words == "pk" || words == "primary key" -> isKey = true
                        words == "not null" -> isRequired = true
                        words == "unique" -> isUnique = true
                        words.startsWith("ref :") && setting.size > 3 -> {
                            val target = setting.drop(3)
                            // table.column, with a schema before it perhaps.
                            val parts = target.filter { it.text != "." }.map { it.text }
                            if (parts.size >= 2) refs.add(
                                Ref(table, listOf(name), setting[2].text, parts.dropLast(1).joinToString("."), listOf(parts.last()))
                            )
                        }
                    }
                }
            }
            return if (name.isEmpty()) null else Schema.Column(name, type.toString(), isKey, isRequired, isUnique)
        }

        /** The comma-separated parts of a [ ] list. */
        private fun settings(): List<List<Token>> {
            val parts = ArrayList<List<Token>>()
            var part = ArrayList<Token>()
            var depth = 0
            while (more) {
                val t = peek()
                val token = next()
                if (t == "[" || t == "(") {
                    if (depth++ == 0) continue
                } else if (t == "]" || t == ")") {
                    if (--depth == 0) break
                } else if (t == "," && depth == 1) {
                    parts.add(part)
                    part = ArrayList()
                    continue
                }
                part.add(token)
            }
            parts.add(part)
            return parts
        }

        private fun ref() {
            // "Ref name: a.b > c.d" or "Ref name { a.b > c.d }"
            while (more && peek() != ":" && peek() != "{") at++
            if (take(":")) {
                refLine()
            } else if (take("{")) {
                while (more && !take("}")) refLine()
            }
        }

        private fun refLine() {
            val (from, fromColumns) = end()
            if (!more) return
            val mark = next().text
            val (to, toColumns) = end()
            if (peek() == "[") skip("[", "]")
            refs.add(Ref(from, fromColumns, mark, to, toColumns))
        }

        /** table.column or table.(one, two) */
        private fun end(): Pair<String, List<String>> {
            val parts = ArrayList<String>()
            if (more) parts.add(next().text)
            while (take(".")) {
                if (take("(")) {
                    val columns = ArrayList<String>()
                    while (more && !take(")")) if (!take(",")) columns.add(next().text)
                    return parts.joinToString(".") to columns
                }
                if (more) parts.add(next().text)
            }
            return parts.dropLast(1).joinToString(".") to listOfNotNull(parts.lastOrNull())
        }

        private fun enum() {
            val name = name()
            if (!take("{")) return
            val values = ArrayList<String>()
            while (more && !take("}")) {
                values.add(next().text)
                if (peek() == "[") skip("[", "]")
            }
            enums.add(Schema.EnumType(name, values))
        }

        private fun links(): List<Schema.Link> = refs.flatMap { ref ->
            val from = aliases[ref.from] ?: return@flatMap emptyList<Schema.Link>()
            val to = aliases[ref.to] ?: return@flatMap emptyList<Schema.Link>()
            if (ref.mark !in MARKS) return@flatMap emptyList<Schema.Link>()
            ref.fromColumns.zip(ref.toColumns).mapNotNull { (a, b) ->
                val x = tables[from].columns.indexOfFirst { it.name == a }
                val y = tables[to].columns.indexOfFirst { it.name == b }
                if (x < 0 || y < 0) null
                else Schema.Link(from, x, to, y, fromMany = ref.mark == ">" || ref.mark == "<>", toMany = ref.mark == "<" || ref.mark == "<>")
            }
        }.distinct()

        /** The tables, with the columns that point elsewhere marked. */
        private fun marked(): List<Schema.Table> {
            val foreign = HashSet<Pair<Int, Int>>()
            for (link in links()) {
                // The column on the "many" side holds the key of the other row.
                if (link.toMany && !link.fromMany) foreign.add(link.toTable to link.toColumn)
                else foreign.add(link.fromTable to link.fromColumn)
            }
            return tables.mapIndexed { t, table ->
                table.copy(columns = table.columns.mapIndexed { c, column -> column.copy(isForeign = (t to c) in foreign) })
            }
        }
    }

    private val MARKS = setOf("<", ">", "-", "<>")
}

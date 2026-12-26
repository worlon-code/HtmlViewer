package com.worlon.htmlviewer.text

import com.worlon.htmlviewer.data.FileNames

enum class TokenType { KEYWORD, NAME, STRING, COMMENT, NUMBER }

data class Token(val start: Int, val end: Int, val type: TokenType)

/** Finds the parts of a text to color. Reads the text once, front to back, so it stays fast. */
object Syntax {

    const val MAX_LENGTH = 300_000

    private val JS_WORDS = (
        "async await break case catch class const continue default delete do else export extends false finally for " +
            "from function if import in instanceof let new null of return static super switch this throw true try " +
            "typeof undefined var void while yield"
        ).split(' ').toSet()

    fun supports(fileName: String): Boolean = FileNames.extension(fileName) in
        setOf("html", "htm", "xhtml", "xml", "js", "mjs", "json", "css", "md", "markdown")

    fun tokens(text: String, fileName: String): List<Token> {
        if (text.length > MAX_LENGTH) return emptyList()
        val out = ArrayList<Token>()
        when (FileNames.extension(fileName)) {
            "html", "htm", "xhtml" -> markup(text, out, scripts = true)
            "xml" -> markup(text, out, scripts = false)
            "js", "mjs", "json" -> script(text, 0, text.length, out)
            "css" -> style(text, 0, text.length, out)
            "md", "markdown" -> markdown(text, out)
        }
        return out
    }

    private fun markup(t: String, out: MutableList<Token>, scripts: Boolean) {
        var i = 0
        while (true) {
            i = t.indexOf('<', i)
            if (i < 0) return
            if (t.startsWith("<!--", i)) {
                val end = after(t, "-->", i + 4)
                out += Token(i, end, TokenType.COMMENT)
                i = end
                continue
            }
            val next = t.getOrNull(i + 1)
            if (next == null || !(next.isLetter() || next == '/' || next == '!' || next == '?')) {
                i++
                continue
            }
            var j = i + 2
            while (j < t.length && (t[j].isLetterOrDigit() || t[j] in "-:_")) j++
            val name = t.substring(i + 1, j).lowercase()
            out += Token(i, j, TokenType.KEYWORD)
            while (j < t.length && t[j] != '>') {
                val c = t[j]
                val s = j
                when {
                    c == '"' || c == '\'' -> {
                        j = after(t, c.toString(), j + 1)
                        out += Token(s, j, TokenType.STRING)
                    }
                    c.isLetter() || c in "@:_" -> {
                        while (j < t.length && (t[j].isLetterOrDigit() || t[j] in "-:_.@")) j++
                        out += Token(s, j, TokenType.NAME)
                    }
                    else -> j++
                }
            }
            if (j < t.length) {
                out += Token(j, j + 1, TokenType.KEYWORD)
                j++
            }
            if (scripts && (name == "script" || name == "style")) {
                val end = t.indexOf("</$name", j, ignoreCase = true).let { if (it < 0) t.length else it }
                if (name == "script") script(t, j, end, out) else style(t, j, end, out)
                j = end
            }
            i = j
        }
    }

    private fun script(t: String, from: Int, to: Int, out: MutableList<Token>) {
        var i = from
        while (i < to) {
            val c = t[i]
            val s = i
            when {
                c == '/' && i + 1 < to && t[i + 1] == '/' -> {
                    i = t.indexOf('\n', i).let { if (it < 0) to else minOf(it, to) }
                    out += Token(s, i, TokenType.COMMENT)
                }
                c == '/' && i + 1 < to && t[i + 1] == '*' -> {
                    i = minOf(after(t, "*/", i + 2), to)
                    out += Token(s, i, TokenType.COMMENT)
                }
                c == '"' || c == '\'' || c == '`' -> {
                    i++
                    while (i < to && t[i] != c && (c == '`' || t[i] != '\n')) i += if (t[i] == '\\') 2 else 1
                    i = minOf(i + 1, to)
                    out += Token(s, i, TokenType.STRING)
                }
                c.isLetter() || c == '_' || c == '$' -> {
                    while (i < to && (t[i].isLetterOrDigit() || t[i] == '_' || t[i] == '$')) i++
                    if (t.substring(s, i) in JS_WORDS) out += Token(s, i, TokenType.KEYWORD)
                }
                c.isDigit() -> {
                    while (i < to && (t[i].isLetterOrDigit() || t[i] == '.')) i++
                    out += Token(s, i, TokenType.NUMBER)
                }
                else -> i++
            }
        }
    }

    private fun style(t: String, from: Int, to: Int, out: MutableList<Token>) {
        var i = from
        var depth = 0
        var inValue = false
        while (i < to) {
            val c = t[i]
            val s = i
            when {
                c == '/' && i + 1 < to && t[i + 1] == '*' -> {
                    i = minOf(after(t, "*/", i + 2), to)
                    out += Token(s, i, TokenType.COMMENT)
                }
                c == '"' || c == '\'' -> {
                    i++
                    while (i < to && t[i] != c && t[i] != '\n') i += if (t[i] == '\\') 2 else 1
                    i = minOf(i + 1, to)
                    out += Token(s, i, TokenType.STRING)
                }
                c == '{' -> { depth++; inValue = false; i++ }
                c == '}' -> { depth = maxOf(0, depth - 1); inValue = false; i++ }
                c == ';' -> { inValue = false; i++ }
                c == ':' && depth > 0 -> { inValue = true; i++ }
                c.isLetter() || c in "-_.#@" || (c.isDigit() && !inValue) -> {
                    i++
                    while (i < to && (t[i].isLetterOrDigit() || t[i] in "-_")) i++
                    if (!inValue) {
                        val isProperty = depth > 0 && c !in ".#@" && nextVisible(t, i, to) == ':'
                        out += Token(s, i, if (isProperty) TokenType.NAME else TokenType.KEYWORD)
                    } else if (c == '#') {
                        out += Token(s, i, TokenType.NUMBER)
                    }
                }
                c.isDigit() -> {
                    while (i < to && (t[i].isLetterOrDigit() || t[i] in ".%")) i++
                    out += Token(s, i, TokenType.NUMBER)
                }
                else -> i++
            }
        }
    }

    private fun markdown(t: String, out: MutableList<Token>) {
        var i = 0
        var fenced = false
        while (i <= t.length) {
            val end = t.indexOf('\n', i).let { if (it < 0) t.length else it }
            val line = t.substring(i, end)
            val trimmed = line.trimStart()
            when {
                trimmed.startsWith("```") -> { fenced = !fenced; out += Token(i, end, TokenType.STRING) }
                fenced -> if (end > i) out += Token(i, end, TokenType.STRING)
                trimmed.startsWith("#") -> out += Token(i, end, TokenType.KEYWORD)
                trimmed.startsWith(">") -> out += Token(i, end, TokenType.COMMENT)
                else -> {
                    var open = line.indexOf('`')
                    while (open >= 0) {
                        val close = line.indexOf('`', open + 1)
                        if (close < 0) break
                        out += Token(i + open, i + close + 1, TokenType.STRING)
                        open = line.indexOf('`', close + 1)
                    }
                }
            }
            i = end + 1
        }
    }

    private fun nextVisible(t: String, from: Int, to: Int): Char? {
        var i = from
        while (i < to && t[i].isWhitespace()) i++
        return if (i < to) t[i] else null
    }

    private fun after(t: String, mark: String, from: Int): Int =
        t.indexOf(mark, minOf(from, t.length)).let { if (it < 0) t.length else it + mark.length }
}

/** Token colors as ARGB, picked to be readable on the editor's light and dark backgrounds. */
object SyntaxColors {
    fun of(type: TokenType, dark: Boolean): Int = when (type) {
        TokenType.KEYWORD -> if (dark) 0xFF80D4D6 else 0xFF00696B
        TokenType.NAME -> if (dark) 0xFFA9C7FF else 0xFF3A5A8C
        TokenType.STRING -> if (dark) 0xFFF2B0D3 else 0xFF9C2F6F
        TokenType.COMMENT -> if (dark) 0xFF9DAAAA else 0xFF5C6868
        TokenType.NUMBER -> if (dark) 0xFFF3C27A else 0xFF8A4B00
    }.toInt()
}

object Find {
    /** Where [query] starts in [text], without overlaps and without looking at capitals. */
    fun matches(text: String, query: String): List<Int> {
        if (query.isEmpty()) return emptyList()
        val found = ArrayList<Int>()
        var i = text.indexOf(query, ignoreCase = true)
        while (i >= 0) {
            found += i
            i = text.indexOf(query, i + query.length, ignoreCase = true)
        }
        return found
    }
}

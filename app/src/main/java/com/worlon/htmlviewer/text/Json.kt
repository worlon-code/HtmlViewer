package com.worlon.htmlviewer.text

/** One value of a JSON text. Numbers and strings keep their exact characters, so that nothing gets changed. */
sealed interface JsonValue {
    class Obj(val entries: List<Pair<String, JsonValue>>) : JsonValue
    class Arr(val items: List<JsonValue>) : JsonValue
    /** [raw] is the string with its quotes and escapes, as it stands in the file. */
    class Str(val raw: String) : JsonValue
    class Num(val raw: String) : JsonValue
    /** true, false or null. */
    class Word(val raw: String) : JsonValue
}

/** Where a text stops being JSON. [line] and [column] count from 1. */
class JsonError(val line: Int, val column: Int, message: String) : Exception(message)

/**
 * Reads JSON as it is written: the order of keys and every digit of a number stay.
 * Object keys are kept raw, with their quotes.
 */
object Json {

    /** Deeper than this is not something a person reads, and would overflow the stack. */
    private const val MAX_DEPTH = 200

    fun parse(text: String): JsonValue {
        val reader = Reader(text)
        reader.space()
        val value = reader.value(0)
        reader.space()
        if (reader.at < text.length) reader.fail("There is more text after the end of the value.")
        return value
    }

    /** The same JSON with one value to a line, indented by two spaces. Throws a [JsonError]. */
    fun format(text: String): String {
        val value = parse(text.removePrefix("\uFEFF"))
        val out = StringBuilder()
        if (text.startsWith('\uFEFF')) out.append('\uFEFF')
        write(value, "", out)
        if (text.endsWith('\n')) out.append('\n')
        return out.toString()
    }

    private fun write(value: JsonValue, indent: String, out: StringBuilder) {
        val inner = "$indent  "
        when (value) {
            is JsonValue.Obj -> {
                if (value.entries.isEmpty()) {
                    out.append("{}")
                    return
                }
                out.append('{')
                value.entries.forEachIndexed { i, (key, child) ->
                    out.append(if (i == 0) "\n" else ",\n").append(inner).append(key).append(": ")
                    write(child, inner, out)
                }
                out.append('\n').append(indent).append('}')
            }
            is JsonValue.Arr -> {
                if (value.items.isEmpty()) {
                    out.append("[]")
                    return
                }
                out.append('[')
                value.items.forEachIndexed { i, child ->
                    out.append(if (i == 0) "\n" else ",\n").append(inner)
                    write(child, inner, out)
                }
                out.append('\n').append(indent).append(']')
            }
            is JsonValue.Str -> out.append(value.raw)
            is JsonValue.Num -> out.append(value.raw)
            is JsonValue.Word -> out.append(value.raw)
        }
    }

    /** What a raw string, with its quotes, stands for. */
    fun unquote(raw: String): String = buildString {
        var i = 1
        val end = raw.length - 1
        while (i < end) {
            val c = raw[i++]
            if (c != '\\') {
                append(c)
                continue
            }
            when (val e = raw[i++]) {
                'n' -> append('\n')
                't' -> append('\t')
                'r' -> append('\r')
                'b' -> append('\b')
                'f' -> append('\u000C')
                'u' -> {
                    append(raw.substring(i, i + 4).toInt(16).toChar())
                    i += 4
                }
                else -> append(e)
            }
        }
    }

    private class Reader(private val text: String) {
        var at = 0

        fun fail(message: String): Nothing {
            val before = text.substring(0, minOf(at, text.length))
            throw JsonError(before.count { it == '\n' } + 1, at - before.lastIndexOf('\n'), message)
        }

        fun space() {
            while (at < text.length && (text[at] == ' ' || text[at] == '\n' || text[at] == '\r' || text[at] == '\t' || (at == 0 && text[at] == '\uFEFF'))) at++
        }

        private fun peek(): Char = if (at < text.length) text[at] else fail("The text ends too early.")

        fun value(depth: Int): JsonValue {
            if (depth > MAX_DEPTH) fail("This is nested too deeply to show.")
            return when (val c = peek()) {
                '{' -> obj(depth)
                '[' -> arr(depth)
                '"' -> JsonValue.Str(string())
                't', 'f', 'n' -> word()
                else -> if (c == '-' || c in '0'..'9') number() else fail("A value was expected here.")
            }
        }

        private fun obj(depth: Int): JsonValue {
            at++
            val entries = ArrayList<Pair<String, JsonValue>>()
            space()
            if (peek() == '}') {
                at++
                return JsonValue.Obj(entries)
            }
            while (true) {
                if (peek() != '"') fail("A key in double quotes was expected here.")
                val key = string()
                space()
                if (peek() != ':') fail("A colon was expected after the key.")
                at++
                space()
                entries.add(key to value(depth + 1))
                space()
                when (peek()) {
                    ',' -> at++
                    '}' -> {
                        at++
                        return JsonValue.Obj(entries)
                    }
                    else -> fail("A comma or } was expected here.")
                }
                space()
            }
        }

        private fun arr(depth: Int): JsonValue {
            at++
            val items = ArrayList<JsonValue>()
            space()
            if (peek() == ']') {
                at++
                return JsonValue.Arr(items)
            }
            while (true) {
                items.add(value(depth + 1))
                space()
                when (peek()) {
                    ',' -> at++
                    ']' -> {
                        at++
                        return JsonValue.Arr(items)
                    }
                    else -> fail("A comma or ] was expected here.")
                }
                space()
            }
        }

        private fun string(): String {
            val start = at
            at++
            while (true) {
                val c = peek()
                if (c == '"') break
                if (c < ' ') fail("A string can't hold a line break or a tab as it is.")
                if (c == '\\') {
                    at++
                    val e = peek()
                    if (e == 'u') {
                        val hex = text.substring(at + 1, minOf(at + 5, text.length))
                        if (hex.length != 4 || hex.any { Character.digit(it, 16) < 0 }) fail("\\u needs four hex digits.")
                        at += 4
                    } else if (e !in "\"\\/bfnrt") {
                        fail("\\$e is not a known escape.")
                    }
                }
                at++
            }
            at++
            return text.substring(start, at)
        }

        private fun word(): JsonValue {
            for (word in listOf("true", "false", "null")) {
                if (text.startsWith(word, at)) {
                    at += word.length
                    return JsonValue.Word(word)
                }
            }
            fail("A value was expected here.")
        }

        private fun number(): JsonValue {
            val match = NUMBER.matchAt(text, at) ?: fail("This is not a number.")
            at += match.value.length
            return JsonValue.Num(match.value)
        }
    }

    private val NUMBER = Regex("""-?(0|[1-9]\d*)(\.\d+)?([eE][+-]?\d+)?""")
}

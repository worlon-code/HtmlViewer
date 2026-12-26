package com.worlon.htmlviewer.text

import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.ext.task.list.items.TaskListItemsExtension
import org.commonmark.node.AbstractVisitor
import org.commonmark.node.Code
import org.commonmark.node.Heading
import org.commonmark.node.Node
import org.commonmark.node.Text
import org.commonmark.parser.Parser
import org.commonmark.renderer.html.AttributeProvider
import org.commonmark.renderer.html.HtmlRenderer

/** The colours that a page made by the app is drawn in. */
enum class PageLook { LIGHT, DARK, BLACK }

/** Turns Markdown, tables and subtitles into a page for the preview. */
object PreviewHtml {

    private const val MAX_ROWS = 5_000
    private val NUMBER = Regex("""^[\s$€£¥₹]*[+\-−]?\d[\d\s.,']*\s*%?$""")

    private val extensions = listOf(
        TablesExtension.create(), StrikethroughExtension.create(), TaskListItemsExtension.create()
    )
    private val parser = Parser.builder().extensions(extensions).build()
    private val renderer = HtmlRenderer.builder()
        .extensions(extensions)
        .escapeHtml(true)
        .sanitizeUrls(true)
        .attributeProviderFactory { HeadingNames() } // a new one for every text
        .build()

    fun markdown(text: String, look: PageLook): String =
        page("<main>${renderer.render(parser.parse(text))}</main>", look)

    /** Shows [text] as a table with the cells cut at [separator], or at the one that fits best when it is null. */
    fun csv(text: String, look: PageLook, separator: Char? = null): String {
        val rows = Csv.parse(Csv.withoutDeclaration(text), separator ?: Csv.separatorOf(text))
        if (rows.isEmpty()) return page("<main><p>This table is empty.</p></main>", look)
        val columns = rows.maxOf { it.size }
        val shown = rows.take(MAX_ROWS)
        val numbers = BooleanArray(columns) { column ->
            val cells = shown.drop(1).mapNotNull { row -> row.getOrNull(column)?.takeIf { it.isNotBlank() } }
            cells.isNotEmpty() && cells.all { NUMBER.matches(it) }
        }
        val body = buildString {
            append("<table class=\"sheet\">")
            shown.forEachIndexed { index, row ->
                val tag = if (index == 0) "th" else "td"
                append("<tr>")
                for (column in 0 until columns) {
                    append(if (numbers[column]) "<$tag class=\"n\">" else "<$tag>")
                    append(escape(row.getOrElse(column) { "" })).append("</$tag>")
                }
                append("</tr>")
            }
            append("</table>")
            if (rows.size > MAX_ROWS) {
                append("<main><p>Showing the first $MAX_ROWS of ${rows.size} rows. The Code tab has them all.</p></main>")
            }
        }
        return page(body, look)
    }

    fun subtitles(text: String, look: PageLook): String {
        val cues = Subtitles.parse(text)
        if (cues.isEmpty()) return page("<main><p>No lines with times were found in this file.</p></main>", look)
        val body = buildString {
            append("<table class=\"cues\">")
            for (cue in cues.take(MAX_ROWS)) {
                append("<tr><td class=\"time\">").append(escape(Subtitles.shortTime(cue.start)))
                append("</td><td>").append(cueText(cue.text)).append("</td></tr>")
            }
            append("</table>")
            if (cues.size > MAX_ROWS) {
                append("<main><p>Showing the first $MAX_ROWS of ${cues.size} lines. The Code tab has them all.</p></main>")
            }
        }
        return page(body, look)
    }

    /** Keeps bold, italic and underlined words, and leaves out the marks for voices, colours and places. */
    private fun cueText(text: String): String = escape(text.replace(Regex("""\{\\[^}]*\}"""), ""))
        .replace(Regex("&lt;(/?[biu])&gt;", RegexOption.IGNORE_CASE)) { "<${it.groupValues[1].lowercase()}>" }
        .replace(Regex("""&lt;/?(?:(?:font|c|v|lang|ruby|rt)\b|\d).*?&gt;""", RegexOption.IGNORE_CASE), "")

    fun escape(text: String): String = buildString(text.length) {
        for (c in text) when (c) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '"' -> append("&quot;")
            '\'' -> append("&#39;")
            else -> append(c)
        }
    }

    fun newPage(fileName: String): String =
        "<!DOCTYPE html>\n<html>\n<head>\n" +
            "<meta charset=\"utf-8\">\n" +
            "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n" +
            "<title>${escape(fileName)}</title>\n</head>\n<body>\n<h1>Hello, World!</h1>\n</body>\n</html>\n"

    /** Gives headings the names that a link such as "#opening-hours" looks for. */
    private class HeadingNames : AttributeProvider {
        private val used = mutableMapOf<String, Int>()

        override fun setAttributes(node: Node, tagName: String, attributes: MutableMap<String, String>) {
            if (node !is Heading) return
            val name = nameFor(textOf(node))
            if (name.isEmpty()) return
            val count = used.getOrDefault(name, 0)
            used[name] = count + 1
            attributes["id"] = if (count == 0) name else "$name-$count"
        }

        private fun textOf(heading: Node): String {
            val text = StringBuilder()
            heading.accept(object : AbstractVisitor() {
                override fun visit(node: Text) { text.append(node.literal) }
                override fun visit(node: Code) { text.append(node.literal) }
            })
            return text.toString()
        }

        private fun nameFor(text: String): String = buildString {
            for (c in text.trim().lowercase()) when {
                c.isLetterOrDigit() || c == '-' || c == '_' -> append(c)
                c == ' ' -> append('-')
            }
        }
    }

    internal fun page(body: String, look: PageLook): String = """<!DOCTYPE html><html><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<style>
:root { color-scheme: ${if (look == PageLook.LIGHT) "light" else "dark"}; ${colors(look)} }
@media print { :root { color-scheme: light; ${colors(PageLook.LIGHT)} --page: #fff; } }
body { font-family: sans-serif; margin: 0; line-height: 1.6; color: var(--text); background: var(--page); overflow-wrap: break-word; }
main { padding: 16px 18px; }
main > :first-child { margin-top: 0; }
a { color: var(--link); }
h1 { font-size: 24px; } h2 { font-size: 19px; } h3 { font-size: 17px; }
h1, h2, h3, h4, h5, h6 { line-height: 1.3; margin: 1.2em 0 .5em; font-weight: 600; }
h1 { border-bottom: 1px solid var(--line); padding-bottom: .4em; }
img { max-width: 100%; }
hr { border: 0; border-top: 1px solid var(--line); }
code { background: var(--panel); padding: .2em .4em; border-radius: 5px; font-family: monospace; }
pre { background: var(--panel); padding: 14px; border-radius: 12px; overflow: auto; }
pre code { padding: 0; }
blockquote { border-left: 3px solid var(--link); padding: 0 1em; margin: 0; color: var(--muted); }
table { border-collapse: collapse; font-size: 14px; }
th, td { padding: 9px 12px; text-align: left; }
main th, main td { border: 1px solid var(--line); }
main th { background: var(--panel); }
li > input[type=checkbox]:first-child { margin-left: -20px; }
li:has(> input[type=checkbox]) { list-style: none; }
.sheet, .cues { min-width: 100%; }
.sheet th, .sheet td, .cues td { white-space: pre-wrap; border-bottom: 1px solid var(--line); vertical-align: top; }
.sheet th { position: sticky; top: 0; background: var(--head); color: var(--on-head); font-weight: 600; border: 0; }
.sheet tr:nth-child(odd) td { background: var(--panel); }
.sheet .n { text-align: right; font-variant-numeric: tabular-nums; }
.cues .time { font-family: monospace; font-size: 13px; line-height: 1.75; color: var(--link); white-space: nowrap; width: 1%; padding-left: 18px; }
</style></head><body>$body</body></html>"""

    private fun colors(look: PageLook): String = when (look) {
        PageLook.LIGHT -> "--text: #131c1c; --muted: #4a5c5c; --page: #f5faf9; --panel: #e9f1f0; --line: #c9d6d5; --link: #00696b; --head: #00696b; --on-head: #fff;"
        PageLook.DARK -> "--text: #dfe8e7; --muted: #a3b5b4; --page: #0e1515; --panel: #1b2626; --line: #364545; --link: #80d4d6; --head: #0b4f51; --on-head: #bff0f0;"
        PageLook.BLACK -> "--text: #dfe8e7; --muted: #a3b5b4; --page: #000; --panel: #101717; --line: #2a3636; --link: #80d4d6; --head: #0b4f51; --on-head: #bff0f0;"
    }
}

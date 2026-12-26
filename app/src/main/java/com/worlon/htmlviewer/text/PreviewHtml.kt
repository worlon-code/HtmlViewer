package com.worlon.htmlviewer.text

import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.ext.task.list.items.TaskListItemsExtension
import org.commonmark.parser.Parser
import org.commonmark.renderer.html.HtmlRenderer

/** Turns Markdown and CSV into a page for the preview. */
object PreviewHtml {

    private const val MAX_ROWS = 5_000

    private val extensions = listOf(
        TablesExtension.create(), StrikethroughExtension.create(), TaskListItemsExtension.create()
    )
    private val parser = Parser.builder().extensions(extensions).build()
    private val renderer = HtmlRenderer.builder()
        .extensions(extensions)
        .escapeHtml(true)
        .sanitizeUrls(true)
        .build()

    fun markdown(text: String, dark: Boolean): String =
        page(renderer.render(parser.parse(text)), dark)

    fun csv(text: String, dark: Boolean): String {
        val rows = Csv.parse(text)
        if (rows.isEmpty()) return page("<p>This table is empty.</p>", dark)
        val columns = rows.maxOf { it.size }
        val body = buildString {
            append("<table>")
            rows.take(MAX_ROWS).forEachIndexed { index, row ->
                val tag = if (index == 0) "th" else "td"
                append("<tr>")
                for (column in 0 until columns) {
                    append("<$tag>").append(escape(row.getOrElse(column) { "" })).append("</$tag>")
                }
                append("</tr>")
            }
            append("</table>")
            if (rows.size > MAX_ROWS) {
                append("<p>Showing the first $MAX_ROWS of ${rows.size} rows. The Code tab has them all.</p>")
            }
        }
        return page(body, dark)
    }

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

    private fun page(body: String, dark: Boolean): String {
        val c = if (dark) DARK else LIGHT
        return """<!DOCTYPE html><html><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<style>
:root { color-scheme: ${if (dark) "dark" else "light"}; }
body { font-family: sans-serif; padding: 16px; margin: 0; line-height: 1.6; color: ${c.text}; background: ${c.page}; overflow-wrap: break-word; }
a { color: ${c.link}; }
h1, h2 { border-bottom: 1px solid ${c.line}; padding-bottom: .3em; }
img { max-width: 100%; }
hr { border: 0; border-top: 1px solid ${c.line}; }
code { background: ${c.panel}; padding: .2em .4em; border-radius: 3px; font-family: monospace; }
pre { background: ${c.panel}; padding: 16px; border-radius: 6px; overflow: auto; }
pre code { padding: 0; }
blockquote { border-left: .25em solid ${c.line}; padding: 0 1em; margin: 0; }
table { border-collapse: collapse; font-size: 14px; }
th, td { border: 1px solid ${c.line}; padding: 8px 10px; text-align: left; white-space: pre-wrap; }
th { background: ${c.head}; color: ${c.onHead}; }
tr:nth-child(even) td { background: ${c.panel}; }
</style></head><body>$body</body></html>"""
    }

    private class Colors(
        val text: String, val page: String, val panel: String,
        val line: String, val link: String, val head: String, val onHead: String
    )

    private val LIGHT = Colors("#191c1c", "#ffffff", "#f1f4f4", "#c4cccc", "#00696b", "#00696b", "#ffffff")
    private val DARK = Colors("#e0e3e3", "#191c1c", "#262b2b", "#4b5656", "#80d4d6", "#004f50", "#ffffff")
}

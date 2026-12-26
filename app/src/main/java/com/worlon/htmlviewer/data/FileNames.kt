package com.worlon.htmlviewer.data

object FileNames {

    private const val FORBIDDEN = "\\/:*?\"<>|"
    private const val MAX_BYTES = 240

    /** Says what is wrong with a name the person typed, or returns null when it is fine. */
    fun problemWith(name: String): String? {
        val bad = name.firstOrNull { it in FORBIDDEN || it.code < 32 }
        return when {
            name.isBlank() -> "Please enter a name."
            name == "." || name == ".." -> "A name can't be only dots."
            bad != null && bad.code < 32 -> "A name can't contain line breaks."
            bad != null -> "A name can't contain $bad"
            name.toByteArray().size > MAX_BYTES -> "That name is too long."
            else -> null
        }
    }

    /** Makes a plain file name out of whatever another app calls its file. */
    fun clean(name: String?): String {
        val last = name.orEmpty().substringAfterLast('/').substringAfterLast('\\')
        val safe = last.map { if (it in FORBIDDEN || it.code < 32) '_' else it }.joinToString("").trim()
        if (safe.trim('.').isEmpty()) return "untitled.txt"
        if (safe.toByteArray().size <= MAX_BYTES) return safe
        val extension = extension(safe).take(20)
        return safe.take(50) + if (extension.isEmpty()) "" else ".$extension"
    }

    /** The name itself, or "name (1).ext" and so on when it is taken. */
    fun unique(name: String, isTaken: (String) -> Boolean): String {
        if (!isTaken(name)) return name
        val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
        val base = name.substring(0, dot)
        val end = name.substring(dot)
        return generateSequence(1) { it + 1 }.map { "$base ($it)$end" }.first { !isTaken(it) }
    }

    fun extension(name: String): String = name.substringAfterLast('.', "").lowercase()
}

/** What the app knows about kinds of files, by their extension. */
object FileTypes {

    private val MIME = mapOf(
        "html" to "text/html", "htm" to "text/html", "xhtml" to "application/xhtml+xml",
        "css" to "text/css", "js" to "text/javascript", "mjs" to "text/javascript",
        "json" to "application/json", "xml" to "text/xml", "csv" to "text/csv",
        "md" to "text/markdown", "markdown" to "text/markdown", "txt" to "text/plain",
        "srt" to "application/x-subrip", "vtt" to "text/vtt"
    )
    private val PAGES = setOf("html", "htm", "xhtml")
    private val MARKDOWN = setOf("md", "markdown")

    fun mimeType(name: String): String? = MIME[FileNames.extension(name)]
    fun isPage(name: String) = FileNames.extension(name) in PAGES
    fun isMarkdown(name: String) = FileNames.extension(name) in MARKDOWN
    fun isCsv(name: String) = FileNames.extension(name) == "csv"
    fun hasPreview(name: String) = isPage(name) || isMarkdown(name) || isCsv(name)
}

package com.worlon.htmlviewer.data

object FileNames {

    private const val FORBIDDEN = "\\/:*?\"<>|"
    private const val MAX_BYTES = 240
    private const val BIN_MARK = ".deleted-"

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

    /** A name for something that waits in the bin. It keeps its ending, so that its type stays the same. */
    fun binned(name: String, now: Long): String = clean("$BIN_MARK$now-$name")

    fun isBinned(name: String): Boolean = name.startsWith(BIN_MARK)

    fun extension(name: String): String = name.substringAfterLast('.', "").lowercase()
}

/** What the app knows about kinds of files, by their extension. */
object FileTypes {

    private val MIME = mapOf(
        "html" to "text/html", "htm" to "text/html", "xhtml" to "application/xhtml+xml",
        "css" to "text/css", "js" to "text/javascript", "mjs" to "text/javascript",
        "json" to "application/json", "xml" to "text/xml", "csv" to "text/csv", "tsv" to "text/tab-separated-values",
        "md" to "text/markdown", "markdown" to "text/markdown", "txt" to "text/plain",
        "srt" to "application/x-subrip", "vtt" to "text/vtt", "dbml" to "text/plain"
    )
    private val PAGES = setOf("html", "htm", "xhtml")
    private val MARKDOWN = setOf("md", "markdown")
    private val SUBTITLES = setOf("srt", "vtt")
    private val PICTURES = setOf("jpg", "jpeg", "png", "gif", "webp", "svg", "bmp", "ico", "avif")

    fun mimeType(name: String): String? = MIME[FileNames.extension(name)]
    fun isPage(name: String) = FileNames.extension(name) in PAGES
    fun isMarkdown(name: String) = FileNames.extension(name) in MARKDOWN
    fun isCsv(name: String) = FileNames.extension(name).let { it == "csv" || it == "tsv" }
    fun isSubtitle(name: String) = FileNames.extension(name) in SUBTITLES
    fun isPicture(name: String) = FileNames.extension(name) in PICTURES
    fun isJson(name: String) = FileNames.extension(name) == "json"
    fun isDbml(name: String) = FileNames.extension(name) == "dbml"
    fun hasPreview(name: String) =
        isPage(name) || isMarkdown(name) || isCsv(name) || isSubtitle(name) || isJson(name) || isDbml(name)

    /** What a kind of file is called on the Details screen. */
    fun label(name: String, isDirectory: Boolean = false): String {
        val extension = FileNames.extension(name)
        return when {
            isDirectory -> "Folder"
            isPage(name) -> "Web page"
            isMarkdown(name) -> "Markdown text"
            isCsv(name) -> "Table"
            isSubtitle(name) -> "Subtitles"
            isDbml(name) -> "Database schema"
            isPicture(name) -> "Picture"
            extension == "css" -> "Style sheet"
            extension == "js" || extension == "mjs" -> "Script"
            extension == "json" -> "JSON data"
            extension == "xml" -> "XML data"
            extension == "txt" || extension == "log" -> "Text"
            extension.isEmpty() -> "File"
            else -> "${extension.uppercase()} file"
        }
    }
}

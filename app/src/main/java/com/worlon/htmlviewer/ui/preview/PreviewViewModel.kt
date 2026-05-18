package com.worlon.htmlviewer.ui.preview

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.worlon.htmlviewer.data.FileItem
import com.worlon.htmlviewer.data.FileRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class PreviewViewModel(
    private val fileRepository: FileRepository,
    private val fileUri: Uri
) : ViewModel() {

    private val _htmlContent = MutableStateFlow<String>("")
    val htmlContent: StateFlow<String> = _htmlContent.asStateFlow()

    private val _fileName = MutableStateFlow("")
    val fileName: StateFlow<String> = _fileName.asStateFlow()

    private val _fileItem = MutableStateFlow<FileItem?>(null)
    val fileItem: StateFlow<FileItem?> = _fileItem.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    init {
        _fileName.value = fileRepository.getFileName(fileUri)
        _fileItem.value = fileRepository.getFileDetails(fileUri)
        loadPreviewContent()
    }

    fun loadPreviewContent() {
        viewModelScope.launch {
            _isLoading.value = true
            try {
                val rawText = fileRepository.readFileContent(fileUri)
                val ext = _fileName.value.substringAfterLast('.', "").lowercase()
                
                val html = when (ext) {
                    "md" -> renderMarkdown(rawText)
                    "csv" -> renderCsv(rawText)
                    else -> rawText
                }
                _htmlContent.value = html
            } catch (e: Exception) {
                _htmlContent.value = "<h3>Error loading preview:</h3><p>${e.message}</p>"
            } finally {
                _isLoading.value = false
            }
        }
    }

    private fun renderMarkdown(md: String): String {
        val lines = md.split("\n")
        val htmlBuilder = StringBuilder()
        htmlBuilder.append("<!DOCTYPE html><html><head><meta name='viewport' content='width=device-width, initial-scale=1.0'><style>")
        htmlBuilder.append("body { font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif; padding: 16px; line-height: 1.6; color: #333; }")
        htmlBuilder.append("h1, h2, h3 { border-bottom: 1px solid #eaecef; padding-bottom: 0.3em; }")
        htmlBuilder.append("code { background-color: rgba(27,31,35,0.05); padding: 0.2em 0.4em; border-radius: 3px; font-family: monospace; }")
        htmlBuilder.append("pre { background-color: #f6f8fa; padding: 16px; border-radius: 6px; overflow: auto; }")
        htmlBuilder.append("pre code { background-color: transparent; padding: 0; }")
        htmlBuilder.append("blockquote { border-left: 0.25em solid #dfe2e5; color: #6a737d; padding: 0 1em; margin: 0; }")
        htmlBuilder.append("</style></head><body>")

        var insideList = false
        var insideCodeBlock = false

        for (line in lines) {
            val l = line.trim()

            if (l.startsWith("```")) {
                if (insideCodeBlock) {
                    htmlBuilder.append("</code></pre>")
                    insideCodeBlock = false
                } else {
                    htmlBuilder.append("<pre><code>")
                    insideCodeBlock = true
                }
                continue
            }

            if (insideCodeBlock) {
                htmlBuilder.append(escapeHtml(line)).append("\n")
                continue
            }

            if (l.startsWith("# ")) {
                htmlBuilder.append("<h1>").append(parseMarkdownInline(l.substring(2))).append("</h1>")
                continue
            }
            if (l.startsWith("## ")) {
                htmlBuilder.append("<h2>").append(parseMarkdownInline(l.substring(3))).append("</h2>")
                continue
            }
            if (l.startsWith("### ")) {
                htmlBuilder.append("<h3>").append(parseMarkdownInline(l.substring(4))).append("</h3>")
                continue
            }

            if (l.startsWith("* ") || l.startsWith("- ")) {
                if (!insideList) {
                    htmlBuilder.append("<ul>")
                    insideList = true
                }
                htmlBuilder.append("<li>").append(parseMarkdownInline(l.substring(2))).append("</li>")
                continue
            } else if (insideList && !l.startsWith("* ") && !l.startsWith("- ")) {
                htmlBuilder.append("</ul>")
                insideList = false
            }

            if (l.startsWith("> ")) {
                htmlBuilder.append("<blockquote><p>").append(parseMarkdownInline(l.substring(2))).append("</p></blockquote>")
                continue
            }

            if (l.isEmpty()) {
                htmlBuilder.append("<br/>")
            } else {
                htmlBuilder.append("<p>").append(parseMarkdownInline(line)).append("</p>")
            }
        }

        if (insideList) {
            htmlBuilder.append("</ul>")
        }

        htmlBuilder.append("</body></html>")
        return htmlBuilder.toString()
    }

    private fun parseMarkdownInline(text: String): String {
        var parsed = escapeHtml(text)
        
        val boldRegex = "\\*\\*(.*?)\\*\\*".toRegex()
        parsed = boldRegex.replace(parsed) { "<strong>${it.groupValues[1]}</strong>" }

        val italicRegex = "\\*(.*?)\\*".toRegex()
        parsed = italicRegex.replace(parsed) { "<em>${it.groupValues[1]}</em>" }

        val codeRegex = "`(.*?)`".toRegex()
        parsed = codeRegex.replace(parsed) { "<code>${it.groupValues[1]}</code>" }

        return parsed
    }

    private fun renderCsv(csv: String): String {
        val lines = csv.split("\n")
        val htmlBuilder = StringBuilder()
        htmlBuilder.append("<!DOCTYPE html><html><head><meta name='viewport' content='width=device-width, initial-scale=1.0'><style>")
        htmlBuilder.append("body { font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif; padding: 12px; }")
        htmlBuilder.append("table { border-collapse: collapse; width: 100%; font-size: 14px; margin-top: 8px; }")
        htmlBuilder.append("th, td { border: 1px solid #ddd; padding: 10px; text-align: left; }")
        htmlBuilder.append("th { background-color: #00696B; color: white; font-weight: bold; }")
        htmlBuilder.append("tr:nth-child(even) { background-color: #f2f2f2; }")
        htmlBuilder.append("</style></head><body><table>")

        var isHeader = true
        for (line in lines) {
            if (line.trim().isEmpty()) continue
            val cols = parseCsvLine(line)
            htmlBuilder.append("<tr>")
            for (col in cols) {
                val tag = if (isHeader) "th" else "td"
                htmlBuilder.append("<$tag>").append(escapeHtml(col)).append("</$tag>")
            }
            htmlBuilder.append("</tr>")
            isHeader = false
        }

        htmlBuilder.append("</table></body></html>")
        return htmlBuilder.toString()
    }

    private fun parseCsvLine(line: String): List<String> {
        val result = mutableListOf<String>()
        var curVal = StringBuilder()
        var inQuotes = false
        for (ch in line) {
            if (inQuotes) {
                if (ch == '\"') {
                    inQuotes = false
                } else {
                    curVal.append(ch)
                }
            } else {
                if (ch == '\"') {
                    inQuotes = true
                } else if (ch == ',') {
                    result.add(curVal.toString())
                    curVal = StringBuilder()
                } else {
                    curVal.append(ch)
                }
            }
        }
        result.add(curVal.toString())
        return result
    }

    private fun escapeHtml(text: String): String {
        return text.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")
    }

    fun deleteFile(onDeleted: (Boolean) -> Unit) {
        viewModelScope.launch {
            val success = fileRepository.delete(fileUri)
            onDeleted(success)
        }
    }

    fun renameFile(newName: String) {
        viewModelScope.launch {
            val newUri = fileRepository.rename(fileUri, newName)
            if (newUri != null) {
                _fileName.value = newName
                _fileItem.value = fileRepository.getFileDetails(newUri)
            }
        }
    }
}

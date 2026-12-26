package com.worlon.htmlviewer.text

import java.io.ByteArrayOutputStream
import java.util.Base64

/** Reads the content of an address such as "data:text/plain,hello". */
object DataUrl {

    fun bytesOf(url: String): ByteArray? {
        if (!url.startsWith("data:", ignoreCase = true)) return null
        val comma = url.indexOf(',')
        if (comma < 0) return null
        val content = unescape(url.substring(comma + 1).substringBefore('#'))
        if (!url.substring(0, comma).endsWith(";base64", ignoreCase = true)) return content
        return try {
            Base64.getMimeDecoder().decode(content)
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    private fun unescape(text: String): ByteArray {
        val out = ByteArrayOutputStream(text.length)
        val bytes = text.toByteArray()
        var i = 0
        while (i < bytes.size) {
            val code = if (bytes[i] == '%'.code.toByte() && i + 2 < bytes.size) {
                String(bytes, i + 1, 2, Charsets.US_ASCII).toIntOrNull(16)
            } else null
            if (code != null) {
                out.write(code)
                i += 3
            } else {
                out.write(bytes[i].toInt())
                i++
            }
        }
        return out.toByteArray()
    }
}

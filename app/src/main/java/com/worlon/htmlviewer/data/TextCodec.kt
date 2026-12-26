package com.worlon.htmlviewer.data

import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** How a text file is stored, so that it can be written back the same way. */
data class TextFormat(
    val charset: Charset = Charsets.UTF_8,
    val bom: Boolean = false,
    val lineBreak: String = "\n"
) {
    val label: String
        get() = charset.name().uppercase() + when (lineBreak) {
            "\r\n" -> " CRLF"
            "\r" -> " CR"
            else -> ""
        }
}

/** [text] uses "\n" for line breaks, except in files that mix kinds: those keep their characters. */
data class DecodedText(val text: String, val format: TextFormat)

object TextCodec {

    private val WINDOWS_1252: Charset = Charset.forName("windows-1252")
    private val DECLARED = Regex(
        """(?:<meta[^>]{0,200}?charset\s*=\s*["']?|<\?xml[^>]{0,200}?encoding\s*=\s*["']|@charset\s+["'])\s*([A-Za-z0-9_:.\-]+)""",
        RegexOption.IGNORE_CASE
    )

    /** Returns null when the bytes are not text, such as a picture. */
    fun decode(bytes: ByteArray): DecodedText? {
        val (charset, skip) = detect(bytes) ?: return null
        val raw = decodeStrict(bytes, skip, charset) ?: String(bytes, skip, bytes.size - skip, charset)
        val lineBreak = lineBreakOf(raw)
        val text = if (lineBreak == "\n") raw else raw.replace(lineBreak, "\n")
        return DecodedText(text, TextFormat(charset, skip > 0, lineBreak))
    }

    /** Returns null when the format's character set can't hold every character of [text]. */
    fun encode(text: String, format: TextFormat): ByteArray? {
        val raw = if (format.lineBreak == "\n") {
            text
        } else {
            text.replace("\r\n", "\n").replace("\n", format.lineBreak)
        }
        val body = try {
            val buffer = format.charset.newEncoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .encode(CharBuffer.wrap(raw))
            ByteArray(buffer.remaining()).also { buffer.get(it) }
        } catch (e: CharacterCodingException) {
            return null
        }
        return if (format.bom) bomOf(format.charset) + body else body
    }

    private fun detect(bytes: ByteArray): Pair<Charset, Int>? {
        fun starts(vararg b: Int) = bytes.size >= b.size && b.indices.all { bytes[it] == b[it].toByte() }
        if (starts(0xEF, 0xBB, 0xBF)) return Charsets.UTF_8 to 3
        // Checked before UTF-16, whose mark is the start of this one.
        if (starts(0xFF, 0xFE, 0, 0) || starts(0, 0, 0xFE, 0xFF)) return null
        if (starts(0xFF, 0xFE)) return Charsets.UTF_16LE to 2
        if (starts(0xFE, 0xFF)) return Charsets.UTF_16BE to 2

        if (bytes.any { it == 0.toByte() }) return utf16WithoutMark(bytes)?.let { it to 0 }
        if (decodeStrict(bytes, 0, Charsets.UTF_8) != null) return Charsets.UTF_8 to 0
        if (looksBinary(bytes)) return null

        val declared = DECLARED.find(String(bytes, 0, minOf(bytes.size, 2048), Charsets.ISO_8859_1))
            ?.groupValues?.get(1)
            ?.let { runCatching { Charset.forName(it) }.getOrNull() }
        if (declared != null && declared != Charsets.UTF_8 && survivesRoundTrip(bytes, declared)) {
            return declared to 0
        }
        if (survivesRoundTrip(bytes, WINDOWS_1252)) return WINDOWS_1252 to 0
        // Every byte has a character here, so nothing is lost whatever the file is.
        return Charsets.ISO_8859_1 to 0
    }

    private fun utf16WithoutMark(bytes: ByteArray): Charset? {
        val pairs = minOf(bytes.size, 4096) / 2
        if (bytes.size % 2 != 0 || pairs == 0) return null
        var even = 0
        var odd = 0
        for (i in 0 until pairs) {
            if (bytes[2 * i] == 0.toByte()) even++
            if (bytes[2 * i + 1] == 0.toByte()) odd++
        }
        val charset = when {
            odd > pairs * 0.7 && even == 0 -> Charsets.UTF_16LE
            even > pairs * 0.7 && odd == 0 -> Charsets.UTF_16BE
            else -> return null
        }
        return charset.takeIf { survivesRoundTrip(bytes, it) }
    }

    /** Text has hardly any control characters; pictures and archives have plenty. */
    private fun looksBinary(bytes: ByteArray): Boolean {
        val length = minOf(bytes.size, 8192)
        val control = (0 until length).count {
            val b = bytes[it].toInt()
            b in 0..31 && b != 9 && b != 10 && b != 12 && b != 13 && b != 27
        }
        return control > length / 100
    }

    private fun decodeStrict(bytes: ByteArray, offset: Int, charset: Charset): String? = try {
        charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes, offset, bytes.size - offset))
            .toString()
    } catch (e: CharacterCodingException) {
        null
    }

    private fun survivesRoundTrip(bytes: ByteArray, charset: Charset): Boolean {
        if (!charset.canEncode()) return false
        val text = decodeStrict(bytes, 0, charset) ?: return false
        return encode(text, TextFormat(charset))?.contentEquals(bytes) == true
    }

    private fun lineBreakOf(text: String): String {
        var crlf = 0
        var cr = 0
        var lf = 0
        var i = 0
        while (i < text.length) {
            when (text[i]) {
                '\r' -> if (i + 1 < text.length && text[i + 1] == '\n') { crlf++; i++ } else cr++
                '\n' -> lf++
            }
            i++
        }
        return when {
            crlf > 0 && cr == 0 && lf == 0 -> "\r\n"
            cr > 0 && crlf == 0 && lf == 0 -> "\r"
            else -> "\n"
        }
    }

    private fun bomOf(charset: Charset): ByteArray = when (charset) {
        Charsets.UTF_16LE -> byteArrayOf(0xFF.toByte(), 0xFE.toByte())
        Charsets.UTF_16BE -> byteArrayOf(0xFE.toByte(), 0xFF.toByte())
        else -> byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
    }
}

package com.worlon.htmlviewer

import com.worlon.htmlviewer.data.TextCodec
import com.worlon.htmlviewer.data.TextFormat
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.charset.Charset
import kotlin.random.Random

class TextCodecTest {

    private fun keepsEveryByte(bytes: ByteArray, text: String? = null): TextFormat {
        val decoded = TextCodec.decode(bytes)!!
        if (text != null) assertEquals(text, decoded.text)
        assertArrayEquals(bytes, TextCodec.encode(decoded.text, decoded.format))
        return decoded.format
    }

    @Test fun plain() = assertEquals(TextFormat(), keepsEveryByte("a\nb\n".toByteArray(), "a\nb\n"))
    @Test fun empty() = assertEquals(TextFormat(), keepsEveryByte(ByteArray(0), ""))
    @Test fun windowsLineBreaks() = assertEquals("\r\n", keepsEveryByte("a\r\nb\r\n".toByteArray(), "a\nb\n").lineBreak)
    @Test fun oldMacLineBreaks() = assertEquals("\r", keepsEveryByte("a\rb".toByteArray(), "a\nb").lineBreak)
    @Test fun mixedLineBreaks() { keepsEveryByte("a\r\nb\nc\rd".toByteArray(), "a\r\nb\nc\rd") }
    @Test fun utf8WithMark() { keepsEveryByte(byteArrayOf(-17, -69, -65) + "é".toByteArray(), "é") }

    @Test fun utf16() {
        keepsEveryByte(byteArrayOf(-1, -2) + "héllo\r\n".toByteArray(Charsets.UTF_16LE), "héllo\n")
        keepsEveryByte(byteArrayOf(-2, -1) + "héllo".toByteArray(Charsets.UTF_16BE), "héllo")
        keepsEveryByte("hello there".toByteArray(Charsets.UTF_16LE), "hello there")
        keepsEveryByte("hello there".toByteArray(Charsets.UTF_16BE), "hello there")
    }

    @Test fun westernEncoding() {
        val windows = Charset.forName("windows-1252")
        assertEquals(windows, keepsEveryByte("café – “quoted”".toByteArray(windows), "café – “quoted”").charset)
    }

    @Test fun declaredEncoding() {
        val sjis = Charset.forName("Shift_JIS")
        val page = "<meta charset=\"Shift_JIS\"><p>日本語のページ</p>"
        assertEquals(sjis, keepsEveryByte(page.toByteArray(sjis), page).charset)
    }

    @Test fun picturesAreNotText() {
        assertNull(TextCodec.decode(Random(1).nextBytes(50_000)))
        assertNull(TextCodec.decode(byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10, 0, 0, 0, 13)))
    }

    @Test fun aCharacterTheEncodingLacksIsReported() {
        val format = TextCodec.decode("café".toByteArray(Charset.forName("windows-1252")))!!.format
        assertNull(TextCodec.encode("café 日本", format))
    }

    @Test fun pastedLineBreaksAreNotDoubled() =
        assertArrayEquals("a\r\nb\r\n".toByteArray(), TextCodec.encode("a\r\nb\n", TextFormat(lineBreak = "\r\n")))

    @Test fun everyByteSurvivesWhateverTheText() {
        val random = Random(7)
        repeat(300) {
            val bytes = ByteArray(random.nextInt(1, 200)) { random.nextInt(32, 256).toByte() }
            TextCodec.decode(bytes)?.let { assertArrayEquals(bytes, TextCodec.encode(it.text, it.format)) }
        }
    }
}

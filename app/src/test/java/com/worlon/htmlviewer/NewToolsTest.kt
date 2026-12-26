package com.worlon.htmlviewer

import com.worlon.htmlviewer.data.CharsetChoices
import com.worlon.htmlviewer.data.FileNames
import com.worlon.htmlviewer.data.FileTypes
import com.worlon.htmlviewer.data.Search
import com.worlon.htmlviewer.data.TextCodec
import com.worlon.htmlviewer.data.TextFormat
import com.worlon.htmlviewer.text.Csv
import com.worlon.htmlviewer.text.Cue
import com.worlon.htmlviewer.text.Find
import com.worlon.htmlviewer.text.FindOptions
import com.worlon.htmlviewer.text.Subtitles
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset

class NewToolsTest {

    // region Tables

    @Test
    fun findsTheSeparatorOfATable() {
        assertEquals(',', Csv.separatorOf("name,price\nMasala chai,20\n"))
        assertEquals(';', Csv.separatorOf("name;price\nMasala chai;20,50\nGinger chai;25,00\n"))
        assertEquals('\t', Csv.separatorOf("name\tprice\nMasala chai, hot\t20\n"))
        assertEquals('|', Csv.separatorOf("a|b\n1|2\n"))
        assertEquals(',', Csv.separatorOf("just one column\nand another row"))
        assertEquals(',', Csv.separatorOf(""))
    }

    @Test
    fun separatorsInsideQuotesDoNotCount() {
        assertEquals(',', Csv.separatorOf("a,b\n\"x;y;z\",2\n\"p;q;r\",3\n"))
        assertEquals(listOf(listOf("a;b", "c")), Csv.parse("\"a;b\";c", ';'))
    }

    @Test
    fun aTableCanNameItsSeparator() {
        val text = "sep=;\r\na;b\r\n1;2"
        assertEquals(';', Csv.separatorOf(text))
        assertEquals("a;b\r\n1;2", Csv.withoutDeclaration(text))
        assertEquals("separate,b", Csv.withoutDeclaration("separate,b"))
    }

    // endregion

    // region Subtitles

    @Test
    fun readsSrt() {
        val text = "1\r\n00:00:01,000 --> 00:00:03,500\r\nHello\r\nthere\r\n\r\n2\r\n00:01:04,000 --> 00:01:06,000\r\nBye\r\n"
        assertEquals(
            listOf(Cue("00:00:01,000", "00:00:03,500", "Hello\nthere"), Cue("00:01:04,000", "00:01:06,000", "Bye")),
            Subtitles.parse(text)
        )
    }

    @Test
    fun readsVttWithNotesAndSettings() {
        val text = "WEBVTT\n\nNOTE made by hand\n\nintro\n00:01.000 --> 00:03.000 align:start\nHi\n"
        assertEquals(listOf(Cue("00:01.000", "00:03.000", "Hi")), Subtitles.parse(text))
    }

    @Test
    fun readsSrtWithoutEmptyLines() {
        val text = "1\n00:00:01,000 --> 00:00:02,000\nOne\n2\n00:00:03,000 --> 00:00:04,000\nTwo"
        assertEquals(listOf("One", "Two"), Subtitles.parse(text).map { it.text })
    }

    @Test
    fun shortensTimes() {
        assertEquals("01:04.0", Subtitles.shortTime("00:01:04,000"))
        assertEquals("01:02:03.5", Subtitles.shortTime("01:02:03.500"))
        assertEquals("00:01.0", Subtitles.shortTime("00:01.000"))
    }

    // endregion

    // region Find and replace

    @Test
    fun findsWithCapitalsAndWholeWords() {
        val text = "Chai chai chair _chai chai"
        assertEquals(listOf(0, 5, 10, 17, 22), Find.matches(text, "chai"))
        assertEquals(listOf(5, 10, 17, 22), Find.matches(text, "chai", FindOptions(matchCapitals = true)))
        assertEquals(listOf(0, 5, 22), Find.matches(text, "chai", FindOptions(wholeWords = true)))
    }

    @Test
    fun replacesEveryMatchInOneChange() {
        val text = "a chai, b chai, c"
        val edit = Find.replaceAll(text, Find.matches(text, "chai"), 4, "tea")!!
        assertEquals("a tea, b tea, c", edit.applyTo(text))
        assertEquals(text, edit.inverse().applyTo(edit.applyTo(text)))
        assertNull(Find.replaceAll(text, emptyList(), 4, "tea"))
    }

    @Test
    fun showsTheLineOfAFind() {
        val text = "<html>\n    <p>one two</p>\n\n" + "x".repeat(100) + " two and two\n"
        val hits = Search.linesWith(text, "TWO")
        assertEquals(listOf(2, 4), hits.map { it.line })
        assertEquals("<p>one two</p>", hits[0].text)
        for (hit in hits) assertEquals("two", hit.text.substring(hit.start, hit.start + hit.length))
        assertTrue(hits[1].text.startsWith("…"))
    }

    // endregion

    // region Character sets

    @Test
    fun readsInAPickedCharacterSet() {
        val japanese = Charset.forName("Shift_JIS")
        val bytes = "お茶\r\nです".toByteArray(japanese)
        val read = TextCodec.decodeAs(bytes, japanese)!!
        assertEquals("お茶\nです", read.text)
        assertArrayEquals(bytes, TextCodec.encode(read.text, read.format))
    }

    @Test
    fun refusesACharacterSetThatWouldDamageTheFile() {
        assertNull(TextCodec.decodeAs(byteArrayOf(0x41, 0xE9.toByte(), 0x42), Charsets.UTF_8))
        assertNull(TextCodec.decodeAs("abc".toByteArray(), Charsets.UTF_16LE))
    }

    @Test
    fun savesInAPickedCharacterSet() {
        val format = TextCodec.formatFor(Charsets.UTF_16LE, TextFormat())
        val bytes = TextCodec.encode("chai ₹20", format)!!
        assertEquals("chai ₹20", TextCodec.decode(bytes)!!.text)
        assertEquals("chai ₹20", TextCodec.decodeAs(bytes, Charsets.UTF_16LE)!!.text)
        assertNull(TextCodec.encode("chai ₹20", TextCodec.formatFor(Charset.forName("Big5"), TextFormat())))
    }

    @Test
    fun namesTheCharacterSets() {
        assertEquals("UTF-16", CharsetChoices.labelOf(Charsets.UTF_16BE))
        assertEquals("Windows-1252", CharsetChoices.labelOf(Charset.forName("windows-1252")))
        assertNotNull(CharsetChoices.all.find { it.label == "Shift_JIS" })
    }

    // endregion

    @Test
    fun aNameInTheBinKeepsItsEnding() {
        val name = FileNames.binned("prices.csv", 5)
        assertTrue(FileNames.isBinned(name))
        assertEquals("csv", FileNames.extension(name))
        assertTrue(FileNames.isBinned(FileNames.binned("x".repeat(239) + ".html", 5)))
        assertFalse(FileNames.isBinned("deleted.txt"))
    }

    @Test
    fun knowsWhichFilesHaveAPreview() {
        assertTrue(listOf("a.html", "a.MD", "a.csv", "a.tsv", "a.srt", "a.vtt").all(FileTypes::hasPreview))
        assertFalse(FileTypes.hasPreview("a.txt"))
    }
}

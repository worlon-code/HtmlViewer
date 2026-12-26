package com.worlon.htmlviewer

import com.worlon.htmlviewer.text.Csv
import com.worlon.htmlviewer.text.Find
import com.worlon.htmlviewer.text.PageLook
import com.worlon.htmlviewer.text.PreviewHtml
import com.worlon.htmlviewer.text.Syntax
import com.worlon.htmlviewer.text.SyntaxColors
import com.worlon.htmlviewer.text.TextEdit
import com.worlon.htmlviewer.text.TokenType
import com.worlon.htmlviewer.text.UndoHistory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow
import kotlin.random.Random

class TextToolsTest {

    @Test fun csv() {
        assertEquals(
            listOf(listOf("a", "b, c", "say \"hi\""), listOf("1", "two\nlines", "")),
            Csv.parse("a,\"b, c\",\"say \"\"hi\"\"\"\r\n1,\"two\nlines\",\n\n")
        )
        assertEquals(listOf(listOf("5\" pipe", "x")), Csv.parse("5\" pipe,x"))
        assertEquals(emptyList<List<String>>(), Csv.parse(""))
        assertEquals(listOf(listOf("")), Csv.parse("\"\""))
    }

    @Test fun markdown() {
        val html = PreviewHtml.markdown(
            "# One\n#### Four\n\n1. a\n2. b\n   - c\n\n[link](https://example.com) ~~old~~\n\n| A |\n|---|\n| c |\n\nline one\nline two\n",
            PageLook.LIGHT
        )
        for (part in listOf("<h4 id=\"four\">Four</h4>", "<ol>", "href=\"https://example.com\">link</a>", "<del>old</del>", "<td>c</td>", "line one\nline two")) {
            assertTrue("$part is missing", html.contains(part))
        }
    }

    @Test fun textInAPreviewNeverRunsAsCode() {
        val bad = "<script>alert(1)</script>"
        assertFalse(PreviewHtml.markdown("$bad\n\n[x](javascript:alert(1))", PageLook.DARK).let { "<script" in it || "javascript:" in it })
        assertFalse(PreviewHtml.csv("a\n$bad", PageLook.DARK).contains("<script"))
        assertFalse(PreviewHtml.newPage("</title>$bad").contains("<script"))
    }

    @Test fun undoAndRedo() {
        val history = UndoHistory()
        var text = ""
        val random = Random(3)
        val states = mutableListOf(text)
        repeat(200) {
            val at = random.nextInt(text.length + 1)
            val to = random.nextInt(at, minOf(text.length, at + 4) + 1)
            val next = text.substring(0, at) + "xy\n".take(random.nextInt(4)) + text.substring(to)
            TextEdit.between(text, next)?.let {
                assertEquals(next, it.applyTo(text))
                history.record(it, now = states.size * 10_000L)
                text = next
                states += text
            }
        }
        val last = text
        for (expected in states.dropLast(1).reversed()) {
            text = history.undo()!!.applyTo(text)
            assertEquals(expected, text)
        }
        assertNull(history.undo())
        while (history.canRedo) text = history.redo()!!.applyTo(text)
        assertEquals(last, text)
    }

    @Test fun lettersTypedTogetherAreUndoneTogether() {
        val history = UndoHistory()
        var text = ""
        "hello you".forEachIndexed { i, c ->
            history.record(TextEdit(i, "", c.toString()), now = i * 100L)
            text += c
        }
        text = history.undo()!!.applyTo(text)
        assertEquals("hello", text)
        text = history.undo()!!.applyTo(text)
        assertEquals("", text)
    }

    @Test fun find() {
        assertEquals(listOf(0, 4, 8), Find.matches("Cat cat CAT", "cat"))
        assertEquals(listOf(0, 2), Find.matches("aaaa", "aa"))
        assertEquals(emptyList<Int>(), Find.matches("abc", ""))
    }

    private fun kinds(text: String, name: String) =
        Syntax.tokens(text, name).map { text.substring(it.start, it.end) to it.type }

    @Test fun colors() {
        val page = kinds("<!-- <b> --><a href=\"x>y\">if</a><script>// if\nlet s = 'let';</script>", "a.html")
        assertTrue("<!-- <b> -->" to TokenType.COMMENT in page)
        assertTrue("\"x>y\"" to TokenType.STRING in page)
        assertTrue("// if" to TokenType.COMMENT in page)
        assertTrue("let" to TokenType.KEYWORD in page)
        assertTrue("'let'" to TokenType.STRING in page)
        val css = kinds("a:hover{color:#fff;margin:0 2px}", "a.css")
        assertTrue("color" to TokenType.NAME in css)
        assertTrue("#fff" to TokenType.NUMBER in css)
    }

    @Test fun halfWrittenCodeNeverFails() {
        val random = Random(5)
        val parts = listOf("<", ">", "<!--", "\"", "'", "`", "\\", "/*", "//", "<script>", "</", "{", "}", ":", "#", "\n", "```", "a", "1")
        repeat(3_000) {
            val text = List(random.nextInt(12)) { parts.random(random) }.joinToString("")
            for (name in listOf("a.html", "a.js", "a.css", "a.md", "a.xml")) {
                for (token in Syntax.tokens(text, name)) {
                    assertTrue("$name: $text", token.start in 0..token.end && token.end <= text.length)
                }
            }
        }
    }

    @Test fun colorsAreReadableOnTheirBackground() {
        for (type in TokenType.values()) {
            assertTrue("$type on light", contrast(SyntaxColors.of(type, false), 0xFFFAFDFC.toInt()) >= 4.5)
            assertTrue("$type on dark", contrast(SyntaxColors.of(type, true), 0xFF191C1C.toInt()) >= 4.5)
        }
    }

    private fun contrast(a: Int, b: Int): Double {
        fun light(color: Int): Double {
            fun part(shift: Int) = ((color shr shift and 255) / 255.0).let { if (it <= 0.03928) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
            return 0.2126 * part(16) + 0.7152 * part(8) + 0.0722 * part(0)
        }
        val (high, low) = listOf(light(a), light(b)).sortedDescending()
        return (high + 0.05) / (low + 0.05)
    }
}

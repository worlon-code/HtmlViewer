package com.worlon.htmlviewer

import com.worlon.htmlviewer.text.Parts
import com.worlon.htmlviewer.text.TextEdit
import com.worlon.htmlviewer.text.UndoHistory
import org.junit.Assert.assertEquals
import org.junit.Test

class PartsTest {

    private val text = "one\ntwo\nthree\nfour\nfive"

    @Test
    fun cutsAtLineBreaksAndLeavesNothingElseOut() {
        val parts = generateSequence(Parts.at(text, 0, 5)) {
            if (it.end >= text.length) null else Parts.at(text, it.end + 1, 5)
        }.toList()
        assertEquals(text, parts.joinToString("\n") { text.substring(it.start, it.end) })
        assertEquals(listOf("one\ntwo", "three", "four\nfive"), parts.map { text.substring(it.start, it.end) })
        assertEquals(listOf(0, 2, 3), parts.map { it.firstLine })
    }

    @Test
    fun aShortTextIsOnePart() {
        assertEquals(Parts.Part(0, text.length, 0), Parts.at(text, 9))
        assertEquals(Parts.Part(0, 0, 0), Parts.at("", 0))
    }

    @Test
    fun findsTheStartOfALine() {
        assertEquals(0, Parts.startOfLine(text, 1))
        assertEquals(8, Parts.startOfLine(text, 3))
        assertEquals(19, Parts.startOfLine(text, 99))
        assertEquals(4, Parts.breaks(text))
    }

    @Test
    fun aSealedStepIsNotJoined() {
        val history = UndoHistory()
        history.record(TextEdit(0, "", "a"), 0)
        history.seal()
        history.record(TextEdit(1, "", "b"), 1)
        assertEquals(TextEdit(1, "b", ""), history.undo())
    }
}

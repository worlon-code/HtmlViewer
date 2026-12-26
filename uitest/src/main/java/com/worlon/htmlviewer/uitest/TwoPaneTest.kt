package com.worlon.htmlviewer.uitest

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The list beside the open file, on tablets and unfolded phones. Skipped on a narrow screen. */
@RunWith(AndroidJUnit4::class)
class TwoPaneTest : ScreenTest() {

    @Before
    fun onlyOnAWideScreen() = assumeTrue(app.isWide)

    private fun folder() {
        app.freshStart(); app.openTestFolder()
    }

    @Test
    fun the_list_stays_beside_the_open_file() {
        app.put("one.html", "<p>first page</p>")
        app.put("two.txt", "second file")
        folder()
        app.tapText("one.html")
        app.find(app.containing("first page"), 20_000)
        app.tapText("two.txt")
        app.find(app.containing("Ln 1"))
        assertEquals("second file", app.editorText())
    }

    @Test
    fun picking_another_file_asks_about_unsaved_changes() {
        val file = app.put("a.txt", "old")
        app.put("b.txt", "other")
        folder()
        app.tapText("a.txt"); app.find(app.containing("Ln 1"))
        app.typeInEditor("not saved yet")
        app.tapText("b.txt")
        app.find(app.containing("Save your changes"))
        app.tapText("Keep editing")
        assertEquals("not saved yet", app.editorText())
        app.tapText("b.txt")
        app.tapText("Leave without saving")
        app.find(app.containing("Ln 1"))
        assertTrue(app.has(app.text("other"), WAIT))
        assertEquals("old", file.readText())
    }

    @Test
    fun the_list_folds_away_and_comes_back() {
        app.put("one.txt", "1")
        app.put("two.txt", "2")
        folder()
        app.tapText("one.txt"); app.find(app.containing("Ln 1"))
        app.tapDesc("Hide the list")
        assertTrue(app.gone(app.text("two.txt")))
        app.tapDesc("Show the list")
        app.find(app.text("two.txt"))
    }
}

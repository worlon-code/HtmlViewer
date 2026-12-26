package com.worlon.htmlviewer.uitest

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The tools that came with the new look. */
@RunWith(AndroidJUnit4::class)
class FeatureTest : ScreenTest() {

    private fun folder() {
        app.freshStart(); app.openTestFolder()
    }

    private fun openInEditor(name: String) {
        folder()
        app.tapText(name)
        app.find(app.containing("Ln 1"), 20_000)
    }

    @Test
    fun undo_brings_a_deleted_file_back() {
        val file = app.put("one.txt", "keep me")
        folder()
        app.openMenuFor("one.txt"); app.menuItem("Delete")
        app.tapText("Undo")
        app.find(app.text("one.txt"))
        assertEquals("keep me", file.readText())
    }

    @Test
    fun several_files_are_deleted_together() {
        val a = app.put("a.txt", "1")
        val b = app.put("b.txt", "2")
        val c = app.put("c.txt", "3")
        folder()
        app.find(app.text("a.txt")).longClick()
        app.tapText("b.txt")
        app.find(app.text("2 selected"))
        app.tapText("Delete")
        assertTrue(app.gone(app.text("a.txt")))
        assertFalse(a.exists())
        assertFalse(b.exists())
        assertTrue(c.exists())
    }

    @Test
    fun a_file_moves_into_a_folder() {
        val file = app.put("one.txt", "moved")
        File(app.testFolder, "sub").mkdirs()
        folder()
        app.openMenuFor("one.txt"); app.menuItem("Move")
        app.tapLowest("sub")
        app.tapText("Move to sub")
        assertTrue(app.gone(app.text("one.txt")))
        assertFalse(file.exists())
        assertEquals("moved", File(app.testFolder, "sub/one.txt").readText())
    }

    @Test
    fun search_finds_words_inside_files() {
        app.put("sub/notes.txt", "first\nthe needle is here\n")
        folder()
        app.openSearch(); app.type("needle")
        app.tapText("Inside files")
        app.find(app.containing("line 2"), 20_000)
    }

    @Test
    fun replace_all_is_one_step_for_undo() {
        val file = app.put("a.txt", "chai and chai")
        openInEditor("a.txt")
        app.tapDesc("Find")
        val boxes = app.device.findObjects(By.clazz("android.widget.EditText")).sortedBy { it.visibleBounds.top }
        boxes[0].text = "chai"
        Thread.sleep(500)
        app.device.findObjects(By.clazz("android.widget.EditText")).sortedBy { it.visibleBounds.top }[1].text = "tea"
        app.tapText("All")
        app.find(app.text("Not saved yet"))
        assertEquals("tea and tea", app.editorText())
        app.tapDesc("Undo"); Thread.sleep(800)
        assertEquals("chai and chai", app.editorText())
        assertEquals("chai and chai", file.readText())
    }

    @Test
    fun go_to_line() {
        app.put("long.txt", (1..400).joinToString("\n") { "line $it" })
        openInEditor("long.txt")
        app.tap(app.containing("Ln 1"))
        app.find(app.containing("Line, 1 to 400"))
        // The box is the small text field; the large one behind it is the file.
        app.device.findObjects(By.clazz("android.widget.EditText")).minByOrNull { it.visibleBounds.height() }!!.text = "250"
        Thread.sleep(500)
        app.tapText("Go")
        app.find(app.containing("Ln 250"))
    }

    /** Editing one part must leave every other byte of the file as it was. */
    @Test
    fun a_large_file_is_edited_in_parts() {
        val original = (1..60_000).joinToString("\r\n", postfix = "\r\n") { "$it " + "x".repeat(60) }
        val file = app.put("big.log", original)
        folder()
        app.tapText("big.log")
        app.find(app.containing("Large file"), 30_000)
        app.tapDesc("Next part")
        Thread.sleep(1_500)
        val e = app.editor().visibleBounds
        app.device.click(e.centerX(), e.centerY())
        Thread.sleep(1_500)
        app.shell("input text ZZZ")
        app.find(app.text("Not saved yet"), 20_000)
        app.tapText("Save")
        assertTrue(app.gone(app.text("Not saved yet")))
        val saved = file.readText()
        assertEquals("The letters are not there once", 1, Regex("ZZZ").findAll(saved).count())
        assertEquals("Something else changed too", original, saved.replace("ZZZ", ""))
    }

    @Test
    fun the_next_save_uses_the_picked_character_set() {
        val file = app.put("a.txt", "plain words")
        openInEditor("a.txt")
        app.tapText("UTF-8")
        app.tapText("Save in")
        app.tapText("UTF-16")
        app.tapText("Save")
        assertTrue(app.gone(app.text("Not saved yet")))
        assertArrayEquals(byteArrayOf(-1, -2) + "plain words".toByteArray(Charsets.UTF_16LE), file.readBytes())
    }

    @Test
    fun a_table_with_semicolons_shows_in_columns() {
        app.put("prices.csv", "Item;Price\nGinger chai;15,50\n")
        folder()
        app.tapText("prices.csv")
        app.find(app.text("Ginger chai"), 20_000)
        app.find(app.containing("Semicolon"))
    }

    @Test
    fun subtitles_show_with_their_times() {
        app.put("movie.srt", "1\n00:00:01,000 --> 00:00:02,000\nHello there\n")
        folder()
        app.tapText("movie.srt")
        app.find(app.containing("Hello there"), 20_000)
        app.find(app.containing("00:01.0"))
    }

    @Test
    fun the_console_shows_what_went_wrong() {
        app.put("page.html", "<p>page</p><script>console.error('boom from the page')</script>")
        folder()
        app.tapText("page.html")
        app.tap(app.desc("Console, 1 errors"), 20_000)
        app.find(app.containing("boom from the page"))
    }

    @Test
    fun save_copy_from_the_preview() {
        app.put("aaa_copy.html", "<p>copy me</p>")
        folder()
        app.tapText("aaa_copy.html"); app.find(app.containing("copy me"), 20_000)
        // Beside the preview, the rows of the list have menus too. The preview's is the one at the right.
        app.device.findObjects(app.desc("Menu")).maxByOrNull { it.visibleBounds.right }!!.click()
        app.tapText("Save copy")
        app.tap(app.matching("copy to .*"))
        Thread.sleep(2_000)
        assertEquals("<p>copy me</p>", File(app.storage, "aaa_copy.html").readText())
        assertTrue(File(app.testFolder, "aaa_copy.html").exists())
    }
}

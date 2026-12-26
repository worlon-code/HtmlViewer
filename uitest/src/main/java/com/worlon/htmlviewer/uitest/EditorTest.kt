package com.worlon.htmlviewer.uitest

import android.graphics.Rect
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class EditorTest : ScreenTest() {

    private fun open(name: String) {
        app.freshStart(); app.openTestFolder()
        app.tapText(name)
        app.find(app.containing("Ln 1"))
    }

    private fun save() {
        app.tapDesc("Save")
        Thread.sleep(1_500)
    }

    @Test
    fun edit_and_save() {
        val file = app.put("a.txt", "old")
        open("a.txt")
        app.typeInEditor("new text")
        app.find(app.text("a.txt *"))
        save()
        app.find(app.text("a.txt"))
        assertEquals("new text", file.readText())
    }

    @Test
    fun back_asks_before_dropping_changes() {
        app.put("a.txt", "old")
        open("a.txt")
        app.typeInEditor("work I have not saved")
        app.tapDesc("Back")
        assertTrue("Changes were dropped without a question", app.has(app.containing("unsaved"), WAIT))
    }

    @Test
    fun system_back_asks_before_dropping_changes() {
        app.put("a.txt", "old")
        open("a.txt")
        app.typeInEditor("work I have not saved")
        app.device.pressBack()
        if (!app.has(app.containing("unsaved"), SHORT)) app.device.pressBack() // the first closes the keyboard
        assertTrue("Changes were dropped without a question", app.has(app.containing("unsaved"), WAIT))
    }

    @Test
    fun preview_tab_does_not_drop_changes() {
        app.put("a.html", "<p>old words</p>")
        app.freshStart(); app.openTestFolder()
        app.tapText("a.html"); app.tapText("Code")
        app.find(app.containing("Ln 1"))
        app.typeInEditor("<p>new words</p>")
        app.tapText("Preview")
        if (app.has(app.containing("unsaved"), SHORT)) app.tapText("Save")
        assertTrue("The preview shows the old page", app.has(app.containing("new words"), WAIT))
        app.tapText("Code"); app.find(app.containing("Ln 1"))
        assertTrue("The changes are gone", app.editorText().contains("new words"))
    }

    @Test
    fun saving_keeps_windows_line_endings_and_the_last_line_break() {
        val file = app.put("win.txt", "one\r\ntwo\r\n")
        open("win.txt")
        val shown = app.editorText()
        app.typeInEditor(shown.replace("one", "ONE"))
        save()
        assertArrayEquals("ONE\r\ntwo\r\n".toByteArray(), file.readBytes())
    }

    @Test
    fun saving_keeps_accents_in_an_older_encoding() {
        val latin = Charsets.ISO_8859_1
        val file = app.put("latin.txt", "caf\u00e9 one".toByteArray(latin))
        open("latin.txt")
        assertTrue("Accents are shown wrongly", app.editorText().contains("caf\u00e9"))
        app.typeInEditor("caf\u00e9 two")
        save()
        assertArrayEquals("caf\u00e9 two".toByteArray(latin), file.readBytes())
    }

    @Test
    fun saving_keeps_utf16() {
        val file = app.put("u16.txt", byteArrayOf(-1, -2) + "h\u00e9llo".toByteArray(Charsets.UTF_16LE))
        open("u16.txt")
        assertTrue(app.editorText().contains("h\u00e9llo"))
        app.typeInEditor("bye")
        save()
        assertArrayEquals(byteArrayOf(-1, -2) + "bye".toByteArray(Charsets.UTF_16LE), file.readBytes())
    }

    @Test
    fun undo_back_to_an_empty_file() {
        app.put("empty.txt", "")
        open("empty.txt")
        app.typeInEditor("abc")
        app.tapDesc("Undo"); Thread.sleep(800)
        assertFalse("The text is still there after undo", app.editorText().contains("abc"))
        app.tapDesc("Redo"); Thread.sleep(800)
        assertTrue(app.editorText().contains("abc"))
    }

    @Test
    fun undo_keeps_the_place_in_the_file() {
        app.put("a.txt", "one\ntwo\nthree")
        open("a.txt")
        app.typeInEditor("one\ntwo\nthree and more")
        app.find(app.containing("Ln 3"))
        app.tapDesc("Undo"); Thread.sleep(800)
        assertTrue("Undo jumped to the top", app.has(app.containing("Ln 3")))
    }

    @Test
    fun a_file_with_twelve_thousand_lines_opens() {
        app.put("long.txt", (1..12_000).joinToString("\n") { "line $it" })
        app.freshStart(); app.openTestFolder()
        app.tapText("long.txt")
        assertTrue(app.has(app.containing("Ln 1"), 20_000))
        Thread.sleep(3_000)
        assertFalse("The app crashed", app.crashed())
        assertEquals("The app closed", APP, app.inFront())
        assertTrue("The editor closed", app.has(app.containing("Ln 1")))
    }

    @Test
    fun word_wrap_setting_changes_the_editor() {
        app.put("wide.txt", "word ".repeat(400))
        app.freshStart()
        app.openTestFolder(); app.tapText("wide.txt"); app.find(app.containing("Ln 1"))
        val on = app.picture()
        app.device.pressBack()
        if (app.has(app.desc("Sort"))) app.device.pressBack()
        app.openSettings()
        app.scrollTo(app.text("Word Wrap"))
        app.device.findObject(androidx.test.uiautomator.By.checkable(true)).click()
        app.tapDesc("Home")
        app.openTestFolder(); app.tapText("wide.txt"); app.find(app.containing("Ln 1"))
        val off = app.picture()
        assertTrue("Word wrap makes no difference", app.difference(on, off, app.middleOfScreen()) > 0.02)
    }

    @Test
    fun font_size_setting_changes_the_editor() {
        app.put("text.txt", (1..60).joinToString("\n") { "line $it of the file" })
        app.freshStart()
        app.openTestFolder(); app.tapText("text.txt"); app.find(app.containing("Ln 1"))
        val normal = app.picture()
        app.device.pressBack()
        if (app.has(app.desc("Sort"))) app.device.pressBack()
        app.openSettings()
        app.scrollTo(app.containing("Editor Font Size"))
        val slider = app.find(androidx.test.uiautomator.By.clazz("android.widget.SeekBar"))
        val b: Rect = slider.visibleBounds
        app.device.click(b.right - 30, b.centerY())
        Thread.sleep(1_000)
        app.tapDesc("Home")
        app.openTestFolder(); app.tapText("text.txt"); app.find(app.containing("Ln 1"))
        assertTrue("Font size makes no difference", app.difference(normal, app.picture(), app.middleOfScreen()) > 0.02)
    }

    @Test
    fun a_failed_save_is_reported() {
        app.put("sub/a.txt", "old")
        app.freshStart(); app.openTestFolder()
        app.tapText("sub"); app.tapText("a.txt"); app.find(app.containing("Ln 1"))
        app.typeInEditor("new")
        File(app.testFolder, "sub").deleteRecursively()
        app.tapDesc("Save")
        assertTrue("Nothing says that the save failed", app.has(app.matching(".*(not saved|couldn't save).*"), WAIT))
    }

    @Test
    fun find_moves_to_the_match() {
        app.put("long.txt", (1..400).joinToString("\n") { if (it == 300) "the needle is here" else "line $it" })
        open("long.txt")
        app.tapDesc("Find")
        val box = app.device.findObjects(androidx.test.uiautomator.By.clazz("android.widget.EditText"))
            .minByOrNull { it.visibleBounds.height() }!!
        box.text = "needle"
        Thread.sleep(500)
        assertTrue("There is no way to go to the next match", app.has(app.desc("Next match")))
        app.tapDesc("Next match")
        assertTrue("The cursor did not move to the match", app.has(app.containing("Ln 300"), WAIT))
    }

    @Test
    fun unsaved_text_survives_a_change_to_dark_mode() {
        app.put("a.txt", "old")
        open("a.txt")
        app.typeInEditor("work I have not saved")
        app.shell("cmd uimode night yes"); Thread.sleep(3_000)
        app.find(app.containing("Ln "))
        assertTrue("The unsaved text is gone", app.editorText().contains("work I have not saved"))
    }

    @Test
    fun unsaved_text_survives_rotation() {
        app.put("a.txt", "old")
        open("a.txt")
        app.typeInEditor("work I have not saved")
        app.device.setOrientationLeft(); Thread.sleep(3_000)
        val kept = app.editorText().contains("work I have not saved")
        app.device.setOrientationNatural()
        assertTrue(kept)
    }

    @Test
    fun unsaved_text_survives_when_android_closes_the_app() {
        val file = app.put("a.txt", "old")
        open("a.txt")
        app.typeInEditor("work I have not saved")
        Thread.sleep(1_500)
        app.killInBackgroundAndReturn()
        app.find(app.containing("Ln "), 20_000)
        assertTrue("The unsaved text is gone", app.editorText().contains("work I have not saved"))
        assertEquals("old", file.readText())
    }

    @Test
    fun a_missing_file_is_explained() {
        val file = app.put("gone.txt", "1")
        app.freshStart(); app.openTestFolder()
        app.find(app.text("gone.txt"))
        file.delete()
        app.tapText("gone.txt")
        assertTrue("An empty editor opens instead", app.has(app.matching(".*(couldn't open|no longer|not found).*"), WAIT))
    }

    @Test
    fun a_change_made_by_another_app_is_not_overwritten_silently() {
        val file = app.put("a.txt", "old")
        open("a.txt")
        app.typeInEditor("mine")
        Thread.sleep(1_500)
        file.writeText("written by another app")
        app.tapDesc("Save")
        assertTrue("The other change was overwritten", app.has(app.containing("changed"), WAIT))
        assertEquals("written by another app", file.readText())
    }

    @Test
    fun the_keyboard_does_not_cover_the_line_being_typed() {
        app.put("long.txt", (1..80).joinToString("\n") { "line $it" })
        open("long.txt")
        val e = app.editor().visibleBounds
        app.device.click(e.centerX(), e.bottom - 40)
        Thread.sleep(2_500)
        app.shell("input text ZZZ")
        Thread.sleep(1_000)
        assertNotNull(app.find(app.containing("Ln ")))
        val status = app.find(app.containing("Ln ")).visibleBounds
        val keyboardTop = Regex("mInputShown=true").containsMatchIn(app.shell("dumpsys input_method"))
        if (keyboardTop) assertTrue("The status bar is behind the keyboard", status.bottom < app.device.displayHeight * 0.85)
    }

    @Test
    fun the_keyboard_does_not_autocorrect_code() {
        app.put("a.js", "let a = 1")
        open("a.js")
        app.editor().click(); Thread.sleep(2_000)
        val type = Regex("inputType=0x([0-9a-f]+)").findAll(app.shell("dumpsys input_method"))
            .map { it.groupValues[1].toLong(16) }.filter { it != 0L }.toList()
        assertTrue("No input type found", type.isNotEmpty())
        assertTrue("Autocorrect is on (${type.map { it.toString(16) }})", type.all { it and 0x8000L == 0L })
    }
}

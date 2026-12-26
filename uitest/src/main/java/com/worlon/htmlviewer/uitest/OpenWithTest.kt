package com.worlon.htmlviewer.uitest

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class OpenWithTest : ScreenTest() {

    private val page = "<h1>shared page</h1>".toByteArray()

    @Test
    fun view_a_shared_page() {
        app.grantStorage()
        app.openFromAnotherApp("aaa_shared.html", page, "text/html")
        app.tapText("View Rendered")
        app.find(app.containing("shared page"), 20_000)
    }

    @Test
    fun view_the_same_page_a_second_time() {
        app.grantStorage()
        repeat(2) {
            app.openFromAnotherApp("aaa_shared.html", page, "text/html")
            app.tapText("View Rendered")
            assertTrue("Nothing opened on try ${it + 1}", app.has(app.containing("shared page"), 15_000))
            app.shell("am force-stop $APP")
        }
    }

    @Test
    fun viewing_leaves_no_copies_behind() {
        app.grantStorage()
        app.openFromAnotherApp("aaa_shared.html", page, "text/html")
        app.tapText("View Rendered")
        app.find(app.containing("shared page"), 20_000)
        val copies = app.storage.list()!!.filter { it.contains("aaa_shared") }
        assertEquals("Copies in the storage folder", emptyList<String>(), copies)
    }

    @Test
    fun a_saved_copy_has_the_same_bytes() {
        val bytes = "caf\u00e9\r\nend\r\n".toByteArray(Charsets.ISO_8859_1)
        app.grantStorage()
        app.openFromAnotherApp("aaa_shared.txt", bytes, "text/plain")
        app.tapText("Save Copy to Library"); Thread.sleep(3_000)
        assertArrayEquals(bytes, File(app.storage, "aaa_shared.txt").readBytes())
    }

    @Test
    fun saving_a_copy_twice_keeps_both() {
        app.grantStorage()
        listOf("first", "second").forEach {
            app.openFromAnotherApp("aaa_shared.txt", it.toByteArray(), "text/plain")
            app.tapText("Save Copy to Library"); Thread.sleep(3_000)
            app.shell("am force-stop $APP")
        }
        val contents = app.storage.listFiles()!!.filter { it.name.startsWith("aaa_shared") }.map { it.readText() }
        assertEquals(setOf("first", "second"), contents.toSet())
    }

    @Test
    fun editing_a_shared_file_saves_to_that_file_when_allowed() {
        app.grantStorage()
        app.openFromAnotherApp("aaa_shared.txt", "old".toByteArray(), "text/plain", writable = true)
        app.tapText("Open in Editor"); app.find(app.containing("Ln 1"), 20_000)
        app.typeInEditor("edited"); app.tapDesc("Save"); Thread.sleep(2_000)
        assertEquals("edited", File(SharedFilesProvider.folder(app.context), "aaa_shared.txt").readText())
    }

    @Test
    fun the_question_does_not_come_back_after_a_theme_change() {
        app.grantStorage()
        app.openFromAnotherApp("aaa_shared.html", page, "text/html")
        app.tapText("Cancel"); Thread.sleep(500)
        app.shell("cmd uimode night yes"); Thread.sleep(3_000)
        assertFalse(app.has(app.containing("How would you like"), SHORT))
    }

    @Test
    fun subtitle_files_are_offered_to_the_app() {
        val missing = listOf("application/x-subrip", "text/vtt").filterNot { type ->
            app.shell("cmd package query-activities --brief -a android.intent.action.VIEW -t $type -d content://x/y").contains(APP)
        }
        assertEquals("Not offered for", emptyList<String>(), missing)
    }
}

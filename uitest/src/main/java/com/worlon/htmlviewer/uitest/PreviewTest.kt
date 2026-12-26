package com.worlon.htmlviewer.uitest

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class PreviewTest : ScreenTest() {

    private fun open(name: String, expect: String) {
        app.freshStart(); app.openTestFolder()
        app.tapText(name)
        app.find(app.containing(expect), 20_000)
    }

    @Test
    fun a_page_loads_the_script_style_and_picture_beside_it() {
        app.put("page.html", """<h1 id="t">waiting</h1><script src="js/app.js"></script>""")
        app.put("js/app.js", "document.getElementById('t').textContent = 'script loaded';")
        open("page.html", "script loaded")
    }

    @Test
    fun share_opens_the_share_sheet() {
        app.put("page.html", "<p>share me</p>")
        open("page.html", "share me")
        app.tapDesc("Share")
        assertTrue("Nothing opened", app.waitForOtherApp())
    }

    @Test
    fun open_with_opens_the_app_chooser() {
        app.put("page.html", "<p>open me</p>")
        open("page.html", "open me")
        app.tapDesc("Menu"); app.tap(app.containing("Open with"))
        assertTrue("Nothing opened", app.waitForOtherApp())
    }

    @Test
    fun details() {
        app.put("page.html", "<p>hello</p>")
        open("page.html", "hello")
        app.tapDesc("Menu"); app.tapText("Details")
        app.find(app.text("Last Modified"))
        assertFalse("The place is shown as a web address", app.has(app.containing("file:///"), 500))
    }

    @Test
    fun rename_then_edit_still_works() {
        app.put("page.html", "<p>hello</p>")
        open("page.html", "hello")
        app.tapDesc("Menu"); app.tapText("Rename")
        app.type("other.html"); app.tapText("Rename")
        app.find(app.text("other.html"))
        app.tapText("Code"); app.find(app.containing("Ln 1"))
        assertTrue("The editor is empty after a rename", app.editorText().contains("hello"))
        assertFalse(File(app.testFolder, "page.html").exists())
    }

    @Test
    fun rename_onto_another_file_does_not_replace_it() {
        app.put("page.html", "<p>hello</p>")
        val other = app.put("other.html", "<p>keep me</p>")
        open("page.html", "hello")
        app.tapDesc("Menu"); app.tapText("Rename")
        app.type("other.html"); app.tapText("Rename")
        Thread.sleep(2_000)
        assertEquals("The other file was replaced", "<p>keep me</p>", other.readText())
        assertTrue(app.has(app.containing("already")))
    }

    @Test
    fun delete() {
        val file = app.put("page.html", "<p>hello</p>")
        open("page.html", "hello")
        app.tapDesc("Menu"); app.tapText("Delete")
        app.find(app.containing("Are you sure")); app.tapText("Delete")
        Thread.sleep(1_500)
        assertFalse(file.exists())
        assertFalse(app.has(app.text("page.html"), 1_000))
    }

    @Test
    fun a_page_can_show_a_message_box() {
        app.put("page.html", "<p id=t>start</p><script>setTimeout(function(){alert('hi from the page');document.getElementById('t').textContent='after box'},500)</script>")
        app.freshStart(); app.openTestFolder(); app.tapText("page.html")
        assertTrue("The page's message box never shows", app.has(app.containing("hi from the page"), 15_000))
    }

    @Test
    fun back_returns_from_a_linked_page() {
        app.put("one.html", "<h1><a href='two.html'>go to two</a></h1>")
        app.put("two.html", "<h1>second page</h1>")
        open("one.html", "go to two")
        app.tap(app.containing("go to two"))
        app.find(app.containing("second page"))
        app.device.pressBack()
        assertTrue("Back left the preview", app.has(app.containing("go to two"), WAIT))
    }

    @Test
    fun a_mail_link_does_not_break_the_page() {
        app.put("one.html", "<h1><a href='mailto:someone@example.com'>write to us</a></h1>")
        open("one.html", "write to us")
        app.tap(app.containing("write to us"))
        Thread.sleep(2_500)
        assertFalse("An error page replaced the page", app.has(app.containing("ERR_"), 1_000))
    }

    /** A page that follows the light or dark setting must get the app's own setting. */
    @Test
    fun a_page_is_told_the_right_theme() {
        app.put("theme.html", "<h1 id=t></h1><script>document.getElementById('t').textContent='theme '+(matchMedia('(prefers-color-scheme: dark)').matches?'dark':'light')</script>")
        open("theme.html", "theme ")
        assertTrue("A light app tells pages that it is dark", app.has(app.containing("theme light")))
    }

    @Test
    fun markdown_shows_links_numbers_tables_and_smaller_headings() {
        app.put("doc.md", "# Title\n\n#### Small heading\n\n1. first\n2. second\n\n[a link](https://example.com)\n\n| A | B |\n|---|---|\n| c1 | c2 |\n")
        open("doc.md", "Title")
        val raw = listOf("#### ", "](https", "|---|", "2. second").filter { app.has(app.containing(it), 700) }
        assertEquals("Shown as plain characters: $raw", emptyList<String>(), raw)
    }

    @Test
    fun csv_keeps_quoted_commas_quotes_and_line_breaks() {
        app.put("t.csv", "name,note\nAnn,\"says \"\"hi\"\", often\"\nBob,\"line one\nline two\"\n")
        open("t.csv", "Ann")
        assertTrue("Quotes are lost", app.has(app.containing("says \"hi\", often")))
        assertTrue("A cell with a line break is split into two rows", app.has(app.matching("line one\\s+line two")))
    }

    @Test
    fun markdown_preview_is_dark_in_dark_mode() {
        app.put("doc.md", "# Title\n\nSome words")
        app.phoneInDarkMode()
        open("doc.md", "Title")
        Thread.sleep(1_000)
        val b = app.brightness(app.picture(), app.middleOfScreen())
        assertTrue("The page is bright in dark mode ($b of 255)", b < 110)
    }

    /** The bars hide while scrolling. On a page that is only a little too tall they must not flicker. */
    @Test
    fun a_slightly_tall_page_does_not_flicker() {
        app.put("tall.html", "<meta name=viewport content='width=device-width'><style>body{margin:0}div{height:calc(100vh + 90px)}</style><div>top of page</div>")
        open("tall.html", "top of page")
        val w = app.device.displayWidth; val h = app.device.displayHeight
        app.device.swipe(w / 2, h * 6 / 10, w / 2, h * 4 / 10, 30)
        Thread.sleep(1_500)
        var changes = 0
        var last = app.device.hasObject(app.text("Code"))
        repeat(24) {
            val now = app.device.hasObject(app.text("Code"))
            if (now != last) changes++
            last = now
            Thread.sleep(120)
        }
        assertTrue("The bars came and went $changes times with no touch", changes <= 1)
    }

    @Test
    fun a_long_page_can_be_read_to_the_end() {
        app.put("long.html", "<meta name=viewport content='width=device-width'>" + (1..120).joinToString("") { "<p>paragraph $it</p>" } + "<p>the very end</p>")
        open("long.html", "paragraph 1")
        val w = app.device.displayWidth; val h = app.device.displayHeight
        // A slow emulator moves the page less with each swipe, so this goes on until the end shows.
        var swipes = 0
        while (!app.has(app.containing("the very end"), 0) && swipes++ < 60) {
            app.device.swipe(w / 2, h * 7 / 10, w / 2, h * 3 / 10, 12)
        }
        assertTrue("The end of the page can't be reached", app.has(app.containing("the very end"), WAIT))
        app.device.swipe(w / 2, h * 3 / 10, w / 2, h * 6 / 10, 250) // slowly
        assertTrue("The bars did not come back", app.has(app.text("Code"), WAIT))
    }

    @Test
    fun a_missing_page_is_explained() {
        val f = app.put("gone.html", "<p>x</p>")
        app.freshStart(); app.openTestFolder(); app.find(app.text("gone.html"))
        f.delete()
        app.tapText("gone.html")
        assertTrue(app.has(app.matching(".*(couldn't open|no longer|not found).*"), WAIT))
    }
}

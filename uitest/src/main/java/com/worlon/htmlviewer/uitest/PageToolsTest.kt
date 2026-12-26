package com.worlon.htmlviewer.uitest

import android.os.Build
import android.os.Environment
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** What a page can do in the preview, and the choices that the app remembers. */
@RunWith(AndroidJUnit4::class)
class PageToolsTest : ScreenTest() {

    private fun open(name: String, expect: String) {
        app.freshStart(); app.openTestFolder()
        app.tapText(name)
        app.find(app.containing(expect), 20_000)
    }

    /**
     * The web view doesn't tell tests the words of a link that fills its paragraph, so this taps the
     * place below the heading where the link is drawn.
     */
    private fun tapLink(heading: String) {
        Thread.sleep(1_000)
        val title = app.device.findObjects(app.text(heading)).maxByOrNull { it.visibleBounds.top }!!.visibleBounds
        val density = app.context.resources.displayMetrics.density
        app.device.click(title.left + (30 * density).toInt(), title.bottom + (35 * density).toInt())
    }

    @Test
    fun print_opens_android_printing() {
        app.put("page.html", "<h1>print me</h1>")
        open("page.html", "print me")
        app.tapDesc("Menu"); app.tapText("Print or save as PDF")
        assertTrue("The print screen did not open", app.waitForOtherApp())
        assertTrue(app.has(By.pkg("com.android.printspooler"), WAIT))
        Thread.sleep(4_000)
        app.shot("proof-46-print")
        app.device.pressBack()
    }

    @Test
    fun desktop_view_makes_the_page_1280_wide() {
        app.put(
            "wide.html",
            "<meta name=viewport content='width=device-width'><h1 id=w style='font-size:8vw'></h1>" +
                "<script>function s(){document.getElementById('w').textContent='width '+innerWidth}s();setInterval(s,500)</script>"
        )
        open("wide.html", "width ")
        app.shot("proof-48-phone-width")
        app.tapDesc("Show as on a computer")
        app.find(app.containing("width 1280"), 20_000)
        app.find(app.containing("Shown as on a computer"))
        app.shot("proof-48-desktop-width")
    }

    @Test
    fun a_page_gets_the_file_that_was_chosen() {
        app.put("data.txt", "hello from the folder")
        app.put(
            "ask.html",
            "<meta name=viewport content='width=device-width'><p>pick one</p><input type=file id=f><p id=out>nothing yet</p>" +
                "<script>f.onchange=function(){var file=f.files[0],r=new FileReader();" +
                "r.onload=function(){out.textContent='got '+file.name+': '+r.result};r.readAsText(file)}</script>"
        )
        open("ask.html", "pick one")
        app.tap(app.matching("choose file.*"))
        app.find(app.text("The page asks for a file"))
        app.shot("proof-49-question")
        app.tapText("From this folder")
        app.tapText("data.txt")
        app.find(app.containing("got data.txt: hello from the folder"), 20_000)
        app.shot("proof-49-page-got-it")
    }

    @Test
    fun a_download_is_saved_after_asking() {
        assumeTrue(Build.VERSION.SDK_INT >= 29)
        @Suppress("DEPRECATION")
        val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        app.shell("rm -f ${downloads.path}/aaa_receipt.txt")
        app.put(
            "shop.html",
            "<meta name=viewport content='width=device-width'><h1><a href='data:text/plain,receipt%201042' " +
                "download='aaa_receipt.txt'>Download receipt</a></h1>"
        )
        open("shop.html", "Download receipt")
        app.tap(app.containing("Download receipt"))
        app.find(app.text("Save this download?"))
        app.shot("proof-50-question")
        app.tapText("Save")
        app.find(app.containing("Saved aaa_receipt"), 20_000)
        app.shot("proof-50-saved")
        assertEquals("receipt 1042", File(downloads, "aaa_receipt.txt").readText())
        app.shell("rm -f ${downloads.path}/aaa_receipt.txt")
    }

    @Test
    fun a_page_can_get_a_file_from_androids_picker() {
        app.put("aaa_picked.txt", "hello from the picker")
        app.put(
            "ask.html",
            "<meta name=viewport content='width=device-width'><p>pick one</p><input type=file id=f><p id=out>nothing yet</p>" +
                "<script>f.onchange=function(){var file=f.files[0],r=new FileReader();" +
                "r.onload=function(){out.textContent='got '+file.name+': '+r.result};r.readAsText(file)}</script>"
        )
        open("ask.html", "pick one")
        app.tap(app.matching("choose file.*"))
        app.tapText("From the phone")
        assertTrue(app.waitForOtherApp())
        Thread.sleep(3_000)
        app.shot("proof-49-android-picker")
        app.tap(app.text("aaa_picked.txt"))
        app.find(app.containing("got aaa_picked.txt: hello from the picker"), 20_000)
        app.shot("proof-49-picker-result")
    }

    /** A file on the internet goes to Android's own download manager. Needs a network. */
    @Test
    fun a_download_from_the_internet_uses_androids_downloads() {
        assumeTrue(Build.VERSION.SDK_INT >= 29)
        @Suppress("DEPRECATION")
        val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        app.shell("rm -f ${downloads.path}/HtmlViewer-0.0.5.zip")
        app.put(
            "web.html",
            "<meta name=viewport content='width=device-width'><h1><a " +
                "href='https://github.com/worlon-code/HtmlViewer/archive/refs/tags/v0.0.5.zip'>Get the source</a></h1>"
        )
        open("web.html", "Get the source")
        app.tap(app.containing("Get the source"))
        app.find(app.text("Save this download?"), 40_000)
        app.shot("proof-50-web-question")
        app.tapText("Save")
        app.find(app.containing("Downloading HtmlViewer"), 20_000)
        val file = File(downloads, "HtmlViewer-0.0.5.zip")
        var waited = 0
        while (file.length() == 0L && waited++ < 60) Thread.sleep(1_000)
        assertTrue("Nothing was downloaded", file.length() > 0)
        app.device.openNotification()
        Thread.sleep(2_000)
        app.shot("proof-50-web-notification")
        app.device.pressBack()
        app.shell("rm -f ${file.path}")
    }

    /** Without access to all files, so that only Android's folder picker can have handed the files over. */
    @Test
    fun a_page_in_a_picked_folder_loads_the_files_beside_it() {
        assumeTrue(Build.VERSION.SDK_INT >= 30)
        app.put(
            "page.html",
            "<meta name=viewport content='width=device-width'><link rel=stylesheet href='css/s.css'>" +
                "<h1 id=t>waiting</h1><img id=i src='img/dot.svg' width=120><p id=s></p><p id=p></p><script src='js/a.js'></script>"
        )
        app.put("css/s.css", "body { background: #fff3c4 } #t { color: rgb(1, 2, 3) }")
        app.put(
            "js/a.js",
            "t.textContent='script loaded';onload=function(){" +
                "s.textContent=getComputedStyle(t).color=='rgb(1, 2, 3)'?'style loaded':'no style';" +
                "p.textContent=i.naturalWidth>0?'picture loaded':'no picture'}"
        )
        app.put("img/dot.svg", "<svg xmlns='http://www.w3.org/2000/svg' width='40' height='40'><circle cx='20' cy='20' r='18' fill='teal'/></svg>")
        app.shell("appops set $APP MANAGE_EXTERNAL_STORAGE deny")
        app.shell("am start -n $APP/.MainActivity -a android.intent.action.MAIN -c android.intent.category.LAUNCHER")
        app.tap(app.text("One folder"), 20_000)
        assertTrue(app.waitForOtherApp())
        app.tap(app.text("AAA_test"))
        Thread.sleep(1_500)
        app.tap(app.matching("use this folder"))
        app.tap(app.matching("allow"))
        app.tapText("page.html")
        app.find(app.containing("script loaded"), 20_000)
        app.find(app.containing("style loaded"), 20_000)
        app.find(app.containing("picture loaded"), 20_000)
        app.shot("proof-51-picked-folder")
    }

    @Test
    fun links_between_markdown_files_open_as_pages() {
        app.put("a.md", "# First\n\n[go to second](sub/b.md)\n")
        app.put("sub/b.md", "# Second\n\n- a list item\n")
        open("a.md", "First")
        app.shot("proof-52-first")
        tapLink("First")
        app.find(app.text("b.md"), 20_000)
        app.find(app.containing("a list item"), 20_000)
        assertTrue("Shown as plain text", !app.has(app.containing("# Second"), 700))
        app.shot("proof-52-second")
        app.device.pressBack()
        app.find(app.text("a.md"), 20_000)
        app.find(app.containing("First"), 20_000)
    }

    @Test
    fun sorting_and_view_are_kept_after_a_restart() {
        app.put("big.txt", "x".repeat(5_000)); app.put("small.txt", "x")
        app.freshStart(); app.openTestFolder()
        app.tapDesc("Sort"); app.tapText("Size, smallest first")
        app.tapDesc("Show as a grid")
        Thread.sleep(1_500)
        app.shot("proof-55-before")
        app.shell("am force-stop $APP"); app.start()
        app.openTestFolder()
        app.find(app.text("Size, smallest first"))
        app.find(app.desc("Show as a list"))
        app.shot("proof-55-after-restart")
    }

    @Test
    fun a_file_can_be_read_again_in_another_character_set() {
        val japanese = charset("Shift_JIS")
        val words = "\u304a\u8336\u3067\u3059"
        val bytes = words.toByteArray(japanese)
        val file = app.put("tea.txt", bytes)
        app.freshStart(); app.openTestFolder()
        app.tapText("tea.txt"); app.find(app.containing("Ln 1"))
        assertTrue("Guessed right without help", app.editorText() != words)
        app.shot("proof-57-guessed")
        app.tapText("Windows-1252")
        app.find(app.text("Read again as"))
        app.tapText("Shift_JIS")
        app.find(app.text("Shift_JIS"), 20_000)
        Thread.sleep(1_000)
        assertEquals(words, app.editorText())
        app.shot("proof-57-read-again")
        assertArrayEquals("Reading must not change the file", bytes, file.readBytes())
    }
}

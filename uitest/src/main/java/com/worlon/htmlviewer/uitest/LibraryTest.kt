package com.worlon.htmlviewer.uitest

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.random.Random

@RunWith(AndroidJUnit4::class)
class LibraryTest : ScreenTest() {

    @Test
    fun home_shows_files_that_are_in_the_default_folder() {
        File(app.storage, "aaa_root_page.html").writeText("<h1>Root</h1>")
        app.freshStart()
        assertNotNull(app.scrollTo(app.text("aaa_root_page.html")))
    }

    @Test
    fun rename_from_the_file_menu() {
        app.put("one.txt", "1")
        app.freshStart(); app.openTestFolder()
        app.openMenuFor("one.txt"); app.menuItem("Rename")
        app.type("two.txt")
        app.tapText("Rename")
        app.find(app.text("two.txt"))
        assertTrue(File(app.testFolder, "two.txt").exists())
        assertFalse(File(app.testFolder, "one.txt").exists())
    }

    @Test
    fun details_from_the_file_menu() {
        app.put("one.txt", "12345")
        app.freshStart(); app.openTestFolder()
        app.openMenuFor("one.txt"); app.menuItem("Details")
        app.find(app.text("Changed"))
        app.find(app.containing("5 B"))
    }

    @Test
    fun delete_from_the_file_menu() {
        val file = app.put("one.txt", "1")
        app.freshStart(); app.openTestFolder()
        app.openMenuFor("one.txt"); app.menuItem("Delete")
        app.find(app.text("one.txt deleted"))
        assertTrue(app.gone(app.text("one.txt")))
        assertFalse(file.exists())
    }

    /** Asking to delete one file must never lead to a question about another. */
    @Test
    fun a_menu_choice_never_carries_over_to_another_file() {
        // Only a folder with files in it asks before it goes.
        app.put("first/x.txt", "1"); app.put("second.txt", "2")
        app.freshStart(); app.openTestFolder()
        app.openMenuFor("first"); app.menuItem("Delete")
        app.find(app.containing("will be deleted"))
        app.tapText("Cancel")
        app.openMenuFor("second.txt")
        assertFalse(
            "Opening the menu of second.txt asks to delete something",
            app.has(app.containing("will be deleted"))
        )
        assertTrue(File(app.testFolder, "first/x.txt").exists())
        assertTrue(File(app.testFolder, "second.txt").exists())
    }

    @Test
    fun rename_onto_an_existing_name_keeps_both_files() {
        val a = app.put("a.txt", "content of a")
        val b = app.put("b.txt", "content of b")
        app.freshStart(); app.openTestFolder()
        app.openMenuFor("a.txt"); app.menuItem("Rename")
        app.type("b.txt"); app.tapText("Rename")
        app.find(app.containing("already"))
        assertEquals("content of b", b.readText())
        assertEquals("content of a", a.readText())
    }

    @Test
    fun rename_does_not_move_a_file_out_of_its_folder() {
        val a = app.put("a.txt", "content of a")
        app.freshStart(); app.openTestFolder()
        app.openMenuFor("a.txt"); app.menuItem("Rename")
        app.type("../aaa_moved.txt"); app.tapText("Rename")
        assertTrue(app.has(app.containing("can't"), WAIT))
        assertTrue(a.exists())
        assertFalse(File(app.storage, "aaa_moved.txt").exists())
    }

    @Test
    fun deleting_a_folder_with_files_says_so_and_works() {
        app.put("sub/x.txt", "1"); app.put("sub/deep/y.txt", "2")
        app.freshStart(); app.openTestFolder()
        app.openMenuFor("sub"); app.menuItem("Delete")
        app.find(app.containing("2 files"))
        app.tapText("Delete")
        assertTrue(app.gone(app.text("sub")))
        assertFalse(File(app.testFolder, "sub").exists())
    }

    @Test
    fun back_from_a_file_returns_to_its_folder() {
        app.put("one.txt", "1")
        app.freshStart(); app.openTestFolder()
        app.tapText("one.txt")
        app.find(app.containing("Ln 1"))
        app.device.pressBack()
        assertTrue("Back did not return to the folder", app.has(app.text("one.txt"), WAIT))
    }

    @Test
    fun names_sort_without_looking_at_capitals() {
        listOf("apple.txt", "Banana.txt", "cherry.txt").forEach { app.put(it, "1") }
        app.freshStart(); app.openTestFolder()
        val order = listOf("apple.txt", "Banana.txt", "cherry.txt")
            .sortedBy { app.find(app.text(it)).visibleBounds.top }
        assertEquals(listOf("apple.txt", "Banana.txt", "cherry.txt"), order)
    }

    @Test
    fun search_ends_when_a_found_folder_is_opened() {
        app.put("inside.txt", "1")
        app.freshStart()
        app.openSearch(); app.type("AAA_te")
        app.device.pressBack() // closes the keyboard
        if (!app.has(app.text("AAA_test"), SHORT)) app.start()
        app.tap(By.text("AAA_test").clazz("android.widget.TextView"))
        assertTrue("The folder looks empty", app.has(app.text("inside.txt"), WAIT))
    }

    @Test
    fun creating_a_file_that_exists_says_so() {
        val file = app.put("index.html", "my page")
        app.freshStart(); app.openTestFolder()
        app.tapNew(); app.tapText("Web page"); app.tapText("Create")
        app.find(app.containing("already"))
        assertEquals("my page", file.readText())
    }

    @Test
    fun creating_a_file_and_a_folder() {
        app.freshStart(); app.openTestFolder()
        app.tapNew(); app.tapText("Web page")
        app.type("page.html"); app.tapText("Create")
        app.find(app.text("page.html"))
        app.tapNew(); app.tapLowest("Folder")
        app.type("things"); app.tapText("Create")
        app.find(app.text("things"))
        assertTrue(File(app.testFolder, "page.html").readText().contains("Hello, World!"))
        assertTrue(File(app.testFolder, "things").isDirectory)
    }

    @Test
    fun a_file_made_on_home_is_visible_there() {
        app.freshStart()
        app.tapNew(); app.tapText("Web page")
        app.type("aaa_new.html"); app.tapText("Create")
        assertNotNull(app.scrollTo(app.text("aaa_new.html")))
    }

    @Test
    fun recent_files_show_their_real_type_and_time() {
        app.put("style.css", "a{}").setLastModified(1_600_000_000_000)
        app.freshStart(); app.openTestFolder()
        app.tapText("style.css"); app.find(app.containing("Ln 1"))
        app.backToStart()
        app.tab("Library"); app.find(app.text("style.css"))
        assertFalse("Shows a made-up time", app.has(app.containing("2 mins ago"), 500))
        assertFalse("Calls a CSS file HTML", app.has(app.text("HTML"), 500))
    }

    @Test
    fun a_deleted_file_leaves_the_recent_list() {
        val file = app.put("gone.txt", "1")
        app.freshStart(); app.openTestFolder()
        app.tapText("gone.txt"); app.find(app.containing("Ln 1"))
        app.backToStart()
        file.delete()
        app.tab("Library")
        assertFalse(app.has(app.text("gone.txt")))
    }

    @Test
    fun an_empty_library_explains_itself() {
        app.freshStart()
        app.tab("Library")
        assertTrue(app.has(app.containing("star")))
    }

    @Test
    fun dark_mode_makes_the_file_list_dark() {
        app.phoneInDarkMode()
        app.freshStart()
        val home = app.brightness(app.picture(), app.middleOfScreen())
        assertTrue("Home is bright in dark mode ($home of 255)", home < 110)
    }

    @Test
    fun every_button_on_home_does_something() {
        app.freshStart()
        val menu = app.device.findObjects(app.desc("Menu")).firstOrNull { it.visibleBounds.top < 300 && it.visibleBounds.left < 100 }
        if (menu != null) {
            val before = app.picture()
            menu.click(); Thread.sleep(1_500)
            assertTrue(
                "The menu button at the top left does nothing",
                app.difference(before, app.picture(), app.middleOfScreen()) > 0.05
            )
        }
    }

    @Test
    fun the_add_button_is_only_shown_with_files() {
        app.freshStart()
        // The rail of a tablet keeps its button on every tab.
        assumeTrue(!app.isWide)
        app.openSettings()
        assertFalse(app.hasNewButton())
    }

    /** A picture or a video opened as text is damaged as soon as it is saved. */
    @Test
    fun a_file_that_is_not_text_does_not_open_as_text() {
        val bytes = Random(1).nextBytes(60_000)
        val file = app.put("photo.jpg", bytes)
        app.freshStart(); app.openTestFolder()
        app.tapText("photo.jpg")
        assertTrue(app.has(app.containing("not a text file"), WAIT))
        assertArrayEquals(bytes, file.readBytes())
    }

    @Test
    fun a_very_large_file_does_not_crash_the_app() {
        val line = "0123456789".repeat(10) + "\n"
        app.put("huge.txt", ByteArray(0)).outputStream().bufferedWriter().use { w ->
            repeat(1_500_000) { w.write(line) }
        }
        app.freshStart(); app.openTestFolder()
        app.tapText("huge.txt")
        val explained = app.has(app.containing("too large"), 20_000)
        assertFalse("The app crashed", app.crashed())
        assertEquals("The app closed", APP, app.inFront())
        assertTrue("No explanation is shown", explained)
    }

    @Test
    fun files_with_unusual_names_open() {
        val names = listOf("50% off.txt", "c# notes.txt", "a%20b.txt", "what?.txt", "it's ünï 日本.txt")
        names.forEachIndexed { i, n -> app.put(n.replace("?", ""), "marker$i") }
        app.freshStart(); app.openTestFolder()
        val failures = names.mapIndexedNotNull { i, n ->
            app.tapText(n.replace("?", ""))
            app.find(app.containing("Ln 1"))
            val ok = app.has(app.containing("marker$i"), SHORT)
            app.device.pressBack()
            if (app.has(app.text("AAA_test")) && !app.has(app.desc("Back"), 500)) app.openTestFolder()
            if (ok) null else n
        }
        assertEquals("Opened empty: $failures", emptyList<String>(), failures)
    }

    @Test
    fun grid_view_and_sort_menu() {
        app.put("big.txt", "x".repeat(5_000)); app.put("small.txt", "x")
        app.freshStart(); app.openTestFolder()
        app.tapDesc("Sort"); app.tapText("Size, smallest first")
        Thread.sleep(500)
        assertTrue(app.find(app.text("small.txt")).visibleBounds.top < app.find(app.text("big.txt")).visibleBounds.top)
        app.tapDesc("Show as a grid")
        app.find(app.text("small.txt"))
    }

    @Test
    fun view_and_sort_choices_survive_opening_a_file() {
        app.put("big.txt", "x".repeat(5_000)); app.put("small.txt", "x")
        app.freshStart(); app.openTestFolder()
        app.tapDesc("Sort"); app.tapText("Size, smallest first")
        app.tapText("big.txt"); app.find(app.containing("Ln 1")); app.device.pressBack()
        app.find(app.desc("Back"), WAIT)
        assertTrue(app.find(app.text("small.txt")).visibleBounds.top < app.find(app.text("big.txt")).visibleBounds.top)
    }

    @Test
    fun starred_folder_shows_in_the_library() {
        app.freshStart()
        app.openMenuFor("AAA_test"); app.menuItem("Star")
        app.tab("Library")
        app.find(app.text("Starred folders"))
        app.tapText("AAA_test")
        app.find(app.desc("Back"))
    }
}

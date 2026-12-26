package com.worlon.htmlviewer.uitest

import android.graphics.Rect
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class SettingsTest : ScreenTest() {

    private fun version() = app.context.packageManager.getPackageInfo(APP, 0).versionName

    @Test
    fun shows_the_real_version() {
        app.freshStart(); app.openSettings()
        app.scrollTo(app.containing("Current Version"))
        assertTrue("Wrong version", app.has(app.containing("Current Version: ${version()}")))
    }

    /** The check has to ask GitHub, so without a network it must say that it could not. */
    @Test
    fun update_check_without_a_network_says_so() {
        app.freshStart(); app.openSettings()
        app.shell("svc wifi disable"); app.shell("svc data disable")
        try {
            Thread.sleep(4_000)
            app.scrollTo(app.text("Check for Updates")).click()
            assertTrue("It claims an answer with no network", app.has(app.matching(".*couldn't check.*"), 40_000))
        } finally {
            app.shell("svc wifi enable"); app.shell("svc data enable"); Thread.sleep(5_000)
        }
    }

    @Test
    fun update_check_never_offers_an_older_version() {
        app.freshStart(); app.openSettings()
        app.scrollTo(app.text("Check for Updates")).click()
        app.find(app.matching(".*(up to date|Update available|couldn't check).*"), 40_000)
        assertFalse("Offers 0.0.2 to a newer app", app.has(app.containing("0.0.2"), 500))
    }

    @Test
    fun choosing_a_default_screen_stays_in_settings() {
        app.freshStart(); app.openSettings()
        app.tapText("Default Screen"); app.tap(app.containing("Library (Starred"))
        Thread.sleep(1_500)
        assertTrue("Settings closed by itself", app.has(app.text("Appearance")))
        app.shell("am force-stop $APP"); app.start()
        assertTrue("Default screen was not used", app.has(app.matching(".*star.*"), WAIT))
    }

    @Test
    fun every_font_size_can_be_chosen() {
        app.freshStart(); app.openSettings()
        app.scrollTo(app.containing("Editor Font Size"))
        val b: Rect = app.find(By.clazz("android.widget.SeekBar")).visibleBounds
        val seen = sortedSetOf<Int>()
        val left = b.left + 25; val width = b.width() - 50
        for (i in 0..14) {
            app.device.click(left + width * i / 14, b.centerY()); Thread.sleep(350)
            Regex("\\((\\d+) sp\\)").find(app.find(app.containing("Editor Font Size")).text)
                ?.let { seen += it.groupValues[1].toInt() }
        }
        assertEquals((10..24).toList(), seen.toList())
    }

    @Test
    fun the_folder_is_shown_in_plain_words() {
        app.freshStart(); app.openSettings()
        assertFalse(app.has(app.containing("file:///"), 1_000))
    }

    @Test
    fun there_is_one_title_bar_and_no_dead_back_button() {
        app.freshStart(); app.openSettings()
        val back = app.device.findObject(app.desc("Back"))
        if (back != null) {
            back.click(); Thread.sleep(1_000)
            assertFalse("The back arrow does nothing", app.has(app.text("Appearance"), 500))
        }
    }

    @Test
    fun themes() {
        app.freshStart(); app.openSettings()
        for (name in listOf("Dark Mode", "AMOLED Dark Mode", "Light Mode")) {
            app.tapText("Theme"); app.tapText(name); Thread.sleep(800)
            val b = app.brightness(app.picture(), app.middleOfScreen())
            app.shot("settings-$name")
            if (name == "Light Mode") assertTrue("$name $b", b > 150) else assertTrue("$name $b", b < 110)
        }
    }

    /** Picks a folder in Android's own picker, then works in it. */
    @Test
    fun a_folder_chosen_in_the_picker_is_used_at_once_and_works() {
        app.put("inner/in_picked.html", "<p>picked folder page</p>")
        app.freshStart(); app.openSettings()
        app.tapText("Change Default Folder")
        assertTrue(app.waitForOtherApp())
        pickTestFolder()
        app.find(app.text("Appearance"))
        app.tapDesc("Home")
        assertTrue("Home still shows the old folder", app.has(app.text("inner"), WAIT))
        app.shot("picked-home")
        app.tapDesc("Add New"); app.tapText("New Custom File"); app.type("made.srt"); app.tapText("Create")
        Thread.sleep(2_000)
        assertTrue("A new file was not made", File(app.testFolder, "made.srt").exists())
        app.tapText("inner"); app.tapText("in_picked.html")
        assertTrue("A file in a subfolder does not open", app.has(app.containing("picked folder page"), WAIT))
    }

    private fun pickTestFolder() {
        val d = app.device
        if (!app.has(app.text("AAA_test"), 4_000)) {
            // Android 10 hides the phone's own storage at first.
            d.findObject(By.desc("More options"))?.click()
            if (app.has(app.matching("show internal storage"), 2_000)) app.tap(app.matching("show internal storage")) else d.pressBack()
            Thread.sleep(1_000)
            d.findObject(By.desc("Show roots"))?.click()
            Thread.sleep(1_500)
            d.findObjects(app.matching(".*(sdk|emulator|Android SDK|internal|Pixel).*")).lastOrNull()?.click()
        }
        app.find(app.text("AAA_test")).click()
        Thread.sleep(1_500)
        app.shot("picker")
        app.tap(app.matching("(use this folder|select|allow access to .*)"))
        if (app.has(app.matching("allow"), 4_000)) app.tap(app.matching("allow"))
        app.device.wait(androidx.test.uiautomator.Until.hasObject(By.pkg(APP)), WAIT)
    }
}

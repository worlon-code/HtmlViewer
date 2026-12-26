package com.worlon.htmlviewer.uitest

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SetupTest : ScreenTest() {

    private fun startWithoutPermission() {
        if (Build.VERSION.SDK_INT >= 30) app.shell("appops set $APP MANAGE_EXTERNAL_STORAGE deny")
        app.shell("am start -n $APP/.MainActivity -a android.intent.action.MAIN -c android.intent.category.LAUNCHER")
    }

    @Test
    fun first_start_explains_and_offers_a_choice() {
        startWithoutPermission()
        assertTrue("The Setup screen is not shown", app.has(app.text("Grant Full Storage Access"), 20_000))
    }

    @Test
    fun the_app_can_be_used_without_full_access() {
        startWithoutPermission()
        app.tap(app.matching("(use default sandbox folder|use the app's own folder)"), 20_000)
        app.tapDesc("Add New"); app.tapText("New HTML File"); app.tapText("Create")
        app.tapText("index.html")
        app.find(app.containing("Hello, World!"), 20_000)
    }

    /** Saying no in Android's settings must not send the person straight back there. */
    @Test
    fun saying_no_does_not_trap_the_person() {
        assumeTrue(Build.VERSION.SDK_INT >= 30)
        startWithoutPermission()
        if (app.has(app.text("Grant Full Storage Access"), 15_000)) app.tapText("Grant Full Storage Access")
        assertTrue(app.waitForOtherApp(20_000))
        Thread.sleep(2_000)
        app.device.pressBack()
        Thread.sleep(4_000)
        assertTrue(
            "The app opened Android's settings again by itself",
            app.device.wait(Until.hasObject(By.pkg(APP)), 5_000) == true && app.inFront() == APP
        )
    }

    @Test
    fun permission_taken_away_later_returns_to_setup() {
        app.freshStart()
        app.shell("am force-stop $APP")
        if (Build.VERSION.SDK_INT >= 30) app.shell("appops set $APP MANAGE_EXTERNAL_STORAGE deny")
        else app.shell("pm revoke $APP android.permission.READ_EXTERNAL_STORAGE")
        startWithoutPermission()
        assertTrue(app.has(app.text("Grant Full Storage Access"), 20_000))
    }
}

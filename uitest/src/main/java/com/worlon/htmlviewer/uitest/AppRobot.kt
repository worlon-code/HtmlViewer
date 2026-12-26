package com.worlon.htmlviewer.uitest

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import java.io.File
import java.util.regex.Pattern

const val APP = "com.worlon.htmlviewer"
const val APP_NAME = "HTML Viewer & Editor"
/** Long, because an emulator that has just started can take more than ten seconds to show a change. */
const val WAIT = 30_000L
const val SHORT = 2_500L

/** Drives the installed app from outside, the way a person would. */
class AppRobot {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    val context: Context = instrumentation.context
    val device: UiDevice = UiDevice.getInstance(instrumentation)

    /** The folder that the app shows on Home. */
    val storage: File = Environment.getExternalStorageDirectory()

    /** Sorted to the top of Home, so it is on screen without scrolling. */
    val testFolder = File(storage, "AAA_test")

    fun shell(command: String): String = device.executeShellCommand(command)

    // Starting and stopping

    /** Turns on the phone's dark mode, and skips the test on a phone that can't do it from here. */
    fun phoneInDarkMode() {
        shell("cmd uimode night yes")
        Thread.sleep(500)
        assumeTrue("This phone can't switch to dark mode from a test", shell("cmd uimode night").contains("yes"))
    }

    /** On a slow emulator Android's own home screen can hang, and the box about it covers every app. */
    private fun closeBoxAboutAnotherApp() {
        val box = device.findObject(containing("isn't responding")) ?: return
        if (box.text.startsWith(APP_NAME)) return
        (device.findObject(text("Close app")) ?: device.findObject(text("Wait")))?.click()
        SystemClock.sleep(1_000)
        lookAgain()
    }

    fun reset() {
        shell("cmd uimode night no")
        shell("am force-stop $APP")
        shell("pm clear $APP")
        // Clearing also takes the app off the list of recent apps, and Android ends the app for
        // that a moment later. An app started before then is the one that gets ended, and never shows.
        SystemClock.sleep(2_000)
        testFolder.deleteRecursively()
        storage.listFiles()?.filter { it.name.startsWith("aaa_") }?.forEach { it.deleteRecursively() }
        assertTrue("Test folder could not be made", testFolder.mkdirs())
        device.setOrientationNatural()
    }

    fun grantStorage() {
        if (Build.VERSION.SDK_INT >= 30) {
            shell("appops set $APP MANAGE_EXTERNAL_STORAGE allow")
        } else {
            shell("pm grant $APP android.permission.READ_EXTERNAL_STORAGE")
            shell("pm grant $APP android.permission.WRITE_EXTERNAL_STORAGE")
        }
    }

    fun start() {
        // Without -W, which now and then never returns on Android 14.
        shell("am start -n $APP/.MainActivity -a android.intent.action.MAIN -c android.intent.category.LAUNCHER")
        assertTrue("The app did not come to the front", has(By.pkg(APP), 30_000))
    }

    fun freshStart() {
        grantStorage()
        start()
        find(text("AAA_test"), 30_000)
    }

    /** What Android does to a background app when it needs the memory. */
    fun killInBackgroundAndReturn() {
        device.pressHome()
        SystemClock.sleep(2_000)
        shell("am kill $APP")
        SystemClock.sleep(1_000)
        assertTrue("The app process is still alive", shell("pidof $APP").isBlank())
        start()
    }

    // Files

    fun put(name: String, content: String) = put(name, content.toByteArray())

    fun put(name: String, bytes: ByteArray): File =
        File(testFolder, name).apply { parentFile!!.mkdirs(); writeBytes(bytes) }

    // Finding things

    fun text(value: String): BySelector = By.text(value)
    fun containing(value: String): BySelector =
        By.text(Pattern.compile(".*" + Pattern.quote(value) + ".*", Pattern.DOTALL or Pattern.CASE_INSENSITIVE))
    fun matching(regex: String): BySelector =
        By.text(Pattern.compile(regex, Pattern.DOTALL or Pattern.CASE_INSENSITIVE))
    /** Only in the app itself, because the phone's own keys are called Back and Home as well. */
    fun desc(value: String): BySelector = By.desc(value).pkg(APP)

    /**
     * Android remembers what was on the screen for tests, and on a busy emulator that memory can
     * stay behind the real screen. Setting the service info again makes it forget.
     */
    private fun lookAgain() {
        instrumentation.uiAutomation.serviceInfo = instrumentation.uiAutomation.serviceInfo
    }

    private fun <T : Any> waitFor(timeout: Long, look: () -> T?): T? {
        val end = SystemClock.uptimeMillis() + timeout
        while (true) {
            lookAgain()
            try {
                closeBoxAboutAnotherApp()
                look()?.let { return it }
            } catch (e: StaleObjectException) {
                // The screen changed while it was read.
            }
            if (SystemClock.uptimeMillis() >= end) return null
            SystemClock.sleep(200)
        }
    }

    fun find(selector: BySelector, timeout: Long = WAIT): UiObject2 =
        waitFor(timeout) { device.findObject(selector) }
            ?: throw AssertionError("Not on screen: $selector\nOn screen: ${visibleText()}")

    fun has(selector: BySelector, timeout: Long = SHORT): Boolean =
        waitFor(timeout) { device.findObject(selector) } != null

    fun gone(selector: BySelector, timeout: Long = WAIT): Boolean =
        waitFor(timeout) { if (device.hasObject(selector)) null else true } == true

    /** Finds a thing that has stopped moving, because a dialog slides up when the keyboard opens. */
    private fun findAtRest(selector: BySelector, timeout: Long): UiObject2 {
        var before = find(selector, timeout).visibleBounds
        repeat(10) {
            SystemClock.sleep(250)
            val thing = find(selector, timeout)
            if (thing.visibleBounds == before) return thing
            before = thing.visibleBounds
        }
        return find(selector, timeout)
    }

    fun visibleText(): List<String> = try {
        lookAgain()
        device.findObjects(By.text(Pattern.compile(".+", Pattern.DOTALL)))
            .mapNotNull { it.text?.take(80) }.take(60)
    } catch (e: StaleObjectException) {
        listOf("(screen was changing)")
    }

    // Doing things

    fun tap(selector: BySelector, timeout: Long = WAIT) {
        retryStale { findAtRest(selector, timeout).click() }
        device.waitForIdle(1_000)
    }

    fun tapText(value: String) = tap(text(value))
    fun tapDesc(value: String) = tap(desc(value))

    fun openTestFolder() {
        tapText("AAA_test")
        find(desc("Back"))
        SystemClock.sleep(500)
    }

    /** Opens the three-dot menu on the row that shows [name]. */
    fun openMenuFor(name: String) {
        retryStale {
            val row = findAtRest(text(name), WAIT).visibleBounds
            val button = device.findObjects(desc("Menu"))
                .minByOrNull { kotlin.math.abs(it.visibleBounds.centerY() - row.centerY()) }
                ?: throw AssertionError("No menu button beside $name")
            button.click()
        }
        device.waitForIdle(1_000)
    }

    fun menuItem(value: String) = tapText(value)

    /** Closes an open menu, and waits until taps reach the screen behind it again. */
    fun closeMenu(anItem: String) {
        device.pressBack()
        assertTrue("The menu did not close", gone(text(anItem)))
        SystemClock.sleep(500)
    }

    /** From a file in the test folder, back to the first screen. */
    fun backToStart() {
        device.pressBack()
        find(text("AAA_test"))
        SystemClock.sleep(700)
        if (has(desc("Back"), 0)) device.pressBack()
        assertTrue("Back did not lead to the first screen", gone(desc("Back")))
        find(text("Settings"))
    }

    fun field(): UiObject2 = find(By.clazz("android.widget.EditText"))

    /** The large text area of the editor. */
    fun editor(): UiObject2 {
        find(By.clazz("android.widget.EditText"))
        return device.findObjects(By.clazz("android.widget.EditText"))
            .maxByOrNull { it.visibleBounds.height() }!!
    }

    fun type(value: String) {
        retryStale { field().text = value }
        device.waitForIdle(1_000)
    }

    fun typeInEditor(value: String) {
        retryStale { editor().text = value }
        device.waitForIdle(1_000)
        SystemClock.sleep(300)
    }

    fun editorText(): String = editor().text ?: ""

    fun scrollTo(selector: BySelector): UiObject2 {
        repeat(12) {
            waitFor(300) { device.findObject(selector) }?.let { return it }
            retryStale<Unit> {
                val area = device.findObject(By.scrollable(true)) ?: return@retryStale
                area.setGestureMargin(120); area.scroll(Direction.DOWN, 0.6f)
            }
        }
        return find(selector, SHORT)
    }

    fun openSettings() {
        tab("Settings")
        find(text("Look"))
    }

    // The new screens

    private val widthDp get() = context.resources.configuration.screenWidthDp
    /** Whether the list stands beside the open file. */
    val isWide get() = widthDp >= 670 && context.resources.configuration.screenHeightDp >= 480
    private val hasRail get() = isWide && widthDp >= 1000

    /** The tab's own name, which can be on screen a second time as a title. */
    private fun tabAmong(found: List<UiObject2>): UiObject2? =
        if (hasRail) found.minByOrNull { it.visibleBounds.left } else found.maxByOrNull { it.visibleBounds.top }

    fun tab(name: String) {
        retryStale {
            find(text(name))
            tabAmong(device.findObjects(text(name)))!!.click()
        }
        device.waitForIdle(1_000)
    }

    /** A choice in a sheet that has the same name as a tab behind it. */
    fun tapNotTab(name: String) {
        retryStale {
            findAtRest(text(name), WAIT)
            val all = device.findObjects(text(name))
            val tab = tabAmong(all)?.visibleBounds
            (all.firstOrNull { it.visibleBounds != tab } ?: all.first()).click()
        }
        device.waitForIdle(1_000)
    }

    /** The one lowest on the screen, such as a button of a box that has a namesake in the bar above it. */
    fun tapLowest(value: String) {
        retryStale {
            findAtRest(text(value), WAIT)
            device.findObjects(text(value)).maxByOrNull { it.visibleBounds.top }!!.click()
        }
        device.waitForIdle(1_000)
    }

    /** The button for a new file or folder. It has words on a phone, and only a sign in the rail. */
    fun tapNew() {
        if (has(desc("New"), SHORT)) tapDesc("New") else tapText("New")
    }

    fun hasNewButton(timeout: Long = 1_000): Boolean = has(desc("New"), timeout) || has(text("New"), 0)

    /** The first screen has a search field to tap, and the others a button. */
    fun openSearch() {
        if (has(desc("Search"), SHORT)) tapDesc("Search") else tapText("Search files")
    }

    fun inFront(): String = device.currentPackageName ?: ""

    fun waitForOtherApp(timeout: Long = WAIT): Boolean {
        val end = SystemClock.uptimeMillis() + timeout
        while (SystemClock.uptimeMillis() < end) {
            if (inFront() != APP) return true
            SystemClock.sleep(250)
        }
        return false
    }

    fun crashed(): Boolean = has(matching(Pattern.quote(APP_NAME) + ".*(stopping|stopped|responding).*"), 700)

    // Pictures

    fun shot(name: String): File {
        device.waitForIdle(1_000)
        val dir = File(context.getExternalFilesDir(null), "shots").apply { mkdirs() }
        return File(dir, "$name.png").also { device.takeScreenshot(it) }
    }

    fun picture(): Bitmap {
        device.waitForIdle(1_000)
        SystemClock.sleep(500)
        return instrumentation.uiAutomation.takeScreenshot()
    }

    /** Average brightness from 0 (black) to 255 (white) inside [area]. */
    fun brightness(picture: Bitmap, area: Rect): Int {
        var sum = 0L
        var count = 0
        for (y in area.top until area.bottom step 7) for (x in area.left until area.right step 7) {
            val p = picture.getPixel(x, y)
            sum += ((p shr 16 and 0xff) * 299 + (p shr 8 and 0xff) * 587 + (p and 0xff) * 114) / 1000
            count++
        }
        return (sum / count).toInt()
    }

    fun middleOfScreen(): Rect = Rect(
        device.displayWidth / 10, device.displayHeight / 4,
        device.displayWidth * 9 / 10, device.displayHeight * 3 / 4
    )

    /** Share of sampled pixels in [area] that differ between two pictures. */
    fun difference(a: Bitmap, b: Bitmap, area: Rect): Double {
        var changed = 0
        var count = 0
        for (y in area.top until area.bottom step 3) for (x in area.left until area.right step 3) {
            if (a.getPixel(x, y) != b.getPixel(x, y)) changed++
            count++
        }
        return changed.toDouble() / count
    }

    // Opening files from another app

    fun openFromAnotherApp(name: String, bytes: ByteArray, type: String, writable: Boolean = false) {
        File(SharedFilesProvider.folder(context), name).writeBytes(bytes)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(SharedFilesProvider.uriFor(name, type), type)
            .setPackage(APP)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (writable) intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        context.startActivity(intent)
        assertTrue("The app did not open", has(By.pkg(APP), 30_000))
    }

    /** The screen can change between finding a thing and touching it. */
    private fun <T> retryStale(action: () -> T): T {
        repeat(8) {
            try {
                return action()
            } catch (e: StaleObjectException) {
                SystemClock.sleep(500)
            }
        }
        return action()
    }
}

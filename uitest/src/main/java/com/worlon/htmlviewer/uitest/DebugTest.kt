package com.worlon.htmlviewer.uitest

import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DebugTest : ScreenTest() {
    private fun round(n: Int) {
        val t0 = SystemClock.uptimeMillis()
        fun say(s: String) = Log.e("DBG", "round $n ${SystemClock.uptimeMillis() - t0} ms $s")
        app.put("a.txt", "old"); app.freshStart(); app.openTestFolder(); app.tapText("a.txt"); app.find(app.containing("Ln 1"))
        say("opened")
        val e = app.editor(); say("editor found")
        e.text = "new text"; say("typed")
        app.shot("dbg-$n-a"); say("picture taken")
        repeat(8) {
            val seen = app.device.hasObject(app.text("a.txt *")); say("check $it seen=$seen")
            Thread.sleep(250)
        }
        app.shot("dbg-$n-b")
        val found = app.has(app.text("a.txt *"), 30_000); say("found=$found ${app.visibleText()}")
    }
    @Test fun rounds() { repeat(5) { round(it) } }
}

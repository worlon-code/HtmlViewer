package com.worlon.htmlviewer.uitest

import android.util.Log
import androidx.test.uiautomator.By
import org.junit.Test

class StartTest {
    private val app = AppRobot()
    private fun loop(name: String, before: () -> Unit) {
        var bad = 0
        repeat(30) { i ->
            before()
            app.shell("am start -n $APP/.MainActivity -a android.intent.action.MAIN -c android.intent.category.LAUNCHER")
            if (!app.has(By.pkg(APP), 15_000)) {
                bad++
                Log.e("HANG", "$name start $i pid ${app.shell("pidof $APP").trim()}")
                Thread.sleep(25_000)
                Log.e("HANGEND", "$name start $i shown later: ${app.has(By.pkg(APP), 0)} pid ${app.shell("pidof $APP").trim()} front ${app.inFront()}")
            }
        }
        Log.e("RESULT", "$name: $bad of 30 stuck")
    }
    @Test fun a_like_the_tests() = loop("reset") { app.reset(); app.grantStorage() }
    @Test fun b_with_a_pause() = loop("reset+pause") { app.reset(); Thread.sleep(2_000); app.grantStorage(); Thread.sleep(1_000) }
    @Test fun c_only_stopped() = loop("stop") { app.shell("am force-stop $APP") }
}

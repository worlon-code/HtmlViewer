package com.worlon.htmlviewer.uitest

import android.util.Log
import androidx.test.uiautomator.By
import org.junit.Test

class StartTest {
    private val app = AppRobot()
    private fun loop(name: String, before: () -> Unit) {
        var bad = 0
        repeat(60) { i ->
            before()
            app.shell("am start -n $APP/.MainActivity -a android.intent.action.MAIN -c android.intent.category.LAUNCHER")
            if (!app.has(By.pkg(APP), 10_000)) {
                bad++
                Log.e("HANG", "$name start $i pid ${app.shell("pidof $APP").trim()}")
                Thread.sleep(8_000)
                Log.e("HANGEND", "$name start $i shown later: ${app.has(By.pkg(APP), 0)} pid ${app.shell("pidof $APP").trim()} front ${app.inFront()}")
            }
        }
        Log.e("RESULT", "$name: $bad of 60 stuck")
    }
    @Test fun a_like_the_tests() = loop("reset") { app.reset(); app.grantStorage() }
    @Test fun b_after_clear() = loop("pause after clear") { app.reset(); Thread.sleep(2_000); app.grantStorage() }
    @Test fun c_after_grant() = loop("pause after grant") { app.reset(); app.grantStorage(); Thread.sleep(2_000) }
}

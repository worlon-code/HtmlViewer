package com.worlon.htmlviewer.uitest

import org.junit.Before
import org.junit.Rule
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/** Starts every test from a clean app and keeps a picture of how it ended. */
abstract class ScreenTest {
    val app = AppRobot()

    @get:Rule
    val pictures = object : TestWatcher() {
        override fun succeeded(description: Description) = keep("ok", description)
        override fun failed(e: Throwable, description: Description) = keep("FAILED", description)
        private fun keep(result: String, d: Description) {
            runCatching { app.shot("$result-${d.testClass.simpleName}-${d.methodName}") }
        }
    }

    @Before
    fun cleanApp() = app.reset()
}

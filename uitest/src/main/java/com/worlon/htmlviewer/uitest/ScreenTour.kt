package com.worlon.htmlviewer.uitest

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

/** Walks through the screens and keeps a picture of each, to look at by eye. */
@RunWith(AndroidJUnit4::class)
class ScreenTour : ScreenTest() {

    private fun fill() {
        app.put("index.html", "<!DOCTYPE html>\n<html>\n<head>\n<title>Sample</title>\n<style>h1 { color: teal; }</style>\n</head>\n<body>\n<h1>Sample page</h1>\n<p class=\"intro\">A page with <b>bold</b> words.</p>\n</body>\n</html>\n")
        app.put("notes.md", "# Notes\n\nSome *slanted* and **bold** words, and `code`.\n\n1. first\n2. second\n   - inner\n\n> a quote\n\n| Name | Size |\n|---|---|\n| one | 1 |\n\n```\nlet a = 1;\n```\n")
        app.put("table.csv", "Name,City,Note\nAnn,Pune,\"a, b\"\nBob,Delhi,ok\n")
        app.put("app.js", "// say hello\nconst name = \"World\";\nfunction hello() {\n  return 'Hello ' + name;\n}\n")
        app.put("style.css", "/* main */\n.intro {\n  color: #333;\n  margin: 0 auto;\n}\n")
        app.put("movie.srt", "1\n00:00:01,000 --> 00:00:02,000\nHello\n")
        app.put("folder/inside.txt", "x")
    }

    private fun tour(prefix: String) {
        app.shot("$prefix-01-home")
        app.openTestFolder(); app.shot("$prefix-02-folder")
        app.tapDesc("Toggle View Mode"); Thread.sleep(500); app.shot("$prefix-03-grid"); app.tapDesc("Toggle View Mode")
        app.openMenuFor("app.js"); app.shot("$prefix-04-file-menu"); app.device.pressBack()
        app.tapText("index.html"); app.find(app.containing("Sample page"), 20_000); app.shot("$prefix-05-preview-html")
        app.tapDesc("Menu"); app.shot("$prefix-06-preview-menu"); app.device.pressBack()
        app.tapText("Code"); app.find(app.containing("Ln 1")); app.shot("$prefix-07-editor-html")
        app.tapDesc("Find"); Thread.sleep(800); app.shot("$prefix-08-editor-find")
        app.shell("am force-stop $APP"); app.start(); app.find(app.text("AAA_test"), 20_000)
        for ((name, words) in listOf("notes.md" to "slanted", "table.csv" to "Pune", "app.js" to "Ln 1", "style.css" to "Ln 1", "movie.srt" to "Ln 1")) {
            app.openTestFolder(); app.tapText(name); app.find(app.containing(words), 20_000); Thread.sleep(700)
            app.shot("$prefix-09-${name.replace('.', '-')}")
            app.shell("am force-stop $APP"); app.start(); app.find(app.text("AAA_test"), 20_000)
        }
        app.tapDesc("Library"); app.find(app.text("Recent files")); app.shot("$prefix-10-library")
        app.openSettings(); app.shot("$prefix-11-settings")
        app.scrollTo(app.containing("Current Version")); app.shot("$prefix-12-settings-end")
        assertFalse(app.crashed())
    }

    @Test
    fun light() { fill(); app.freshStart(); tour("light") }

    @Test
    fun dark() { fill(); app.phoneInDarkMode(); app.freshStart(); tour("dark") }

    @Test
    fun sideways() {
        fill(); app.freshStart()
        app.device.setOrientationLeft(); Thread.sleep(2_000)
        app.shot("sideways-01-home")
        app.openTestFolder(); app.shot("sideways-02-folder")
        app.scrollTo(app.text("index.html")).click()
        app.find(app.containing("Sample page"), 20_000); app.shot("sideways-03-preview")
        app.device.setOrientationNatural()
    }
}

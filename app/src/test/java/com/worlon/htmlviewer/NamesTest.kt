package com.worlon.htmlviewer

import com.worlon.htmlviewer.data.FileNames
import com.worlon.htmlviewer.data.FileTypes
import com.worlon.htmlviewer.data.Version
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NamesTest {

    @Test fun goodNames() {
        for (name in listOf("a.txt", "50% off.html", "c# notes", ".htaccess", "日本.md")) assertNull(name, FileNames.problemWith(name))
    }

    @Test fun badNames() {
        for (name in listOf("", "  ", ".", "..", "a/b", "../a", "a\\b", "a\nb", "a?", "x".repeat(300))) {
            assertNotNull(name, FileNames.problemWith(name))
        }
    }

    @Test fun aNameFromAnotherAppIsAlwaysUsable() {
        for (name in listOf(null, "", "..", "a/b/c.txt", "a:b?.html", "x".repeat(500) + ".html", "...")) {
            assertNull("$name", FileNames.problemWith(FileNames.clean(name)))
        }
        assertEquals("c.txt", FileNames.clean("a/b/c.txt"))
        assertTrue(FileNames.clean("日".repeat(400) + ".html").endsWith(".html"))
    }

    @Test fun uniqueNames() {
        val taken = setOf("a.html", "a (1).html", "folder")
        assertEquals("a (2).html", FileNames.unique("a.html") { it in taken })
        assertEquals("folder (1)", FileNames.unique("folder") { it in taken })
        assertEquals("b.html", FileNames.unique("b.html") { it in taken })
    }

    @Test fun types() {
        assertEquals("text/html", FileTypes.mimeType("INDEX.HTML"))
        assertEquals("text/vtt", FileTypes.mimeType("a b#%.vtt"))
        assertNull(FileTypes.mimeType("photo.jpg"))
        assertTrue(FileTypes.hasPreview("page.xhtml"))
        assertFalse(FileTypes.hasPreview("app.js"))
    }

    @Test fun versions() {
        assertTrue(Version.isNewer("v0.0.10", "0.0.9"))
        assertTrue(Version.isNewer("1.0", "0.9.9"))
        assertFalse(Version.isNewer("v0.0.3", "0.0.3"))
        assertFalse(Version.isNewer("0.0.2", "0.0.3"))
        assertFalse(Version.isNewer("nightly", "0.0.3"))
    }
}

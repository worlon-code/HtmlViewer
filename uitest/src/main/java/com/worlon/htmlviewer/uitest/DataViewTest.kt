package com.worlon.htmlviewer.uitest

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The JSON tree, tidying JSON in the editor, and the DBML diagram. */
@RunWith(AndroidJUnit4::class)
class DataViewTest : ScreenTest() {

    private val compact = """{"shop":"Chai","open":true,"menu":[{"name":"Ginger chai","price":15},{"name":"Filter coffee","price":20}]}"""

    private val schema = """
        Table users {
          id int [pk]
          name varchar(80) [not null]
          email varchar [unique]
        }
        Table orders {
          id int [pk]
          user_id int [ref: > users.id]
          placed_at timestamp
        }
        Table items {
          id int [pk]
          order_id int [not null]
          product_id int
          qty int
        }
        Table products {
          id int [pk]
          title varchar
          price decimal(8,2)
        }
        Ref: items.order_id > orders.id
        Ref: items.product_id > products.id
    """.trimIndent()

    private fun open(name: String) {
        app.freshStart(); app.openTestFolder()
        app.tapText(name)
    }

    @Test
    fun json_opens_as_a_tree() {
        app.put("shop.json", compact)
        open("shop.json")
        app.find(app.containing("Ginger chai"), 20_000)
        app.find(app.containing("menu"))
        app.shot("view-json-tree")
        app.tapText("Close all")
        assertTrue("The tree did not fold", app.gone(app.containing("Ginger chai")))
        app.tapText("Open all")
        app.find(app.containing("Ginger chai"))
    }

    @Test
    fun json_search_opens_the_branch_and_a_tap_copies() {
        app.put("shop.json", compact)
        open("shop.json")
        app.find(app.containing("Ginger chai"), 20_000)
        app.tapText("Close all")
        assertTrue(app.gone(app.containing("Filter coffee")))
        app.type("Filter")
        app.find(app.containing("Filter coffee"))
        app.shot("view-json-search")
        // The message goes away by itself, and a busy emulator can be too slow to see it the first time.
        val copied = app.containing("Copied the value of $.menu[1].name")
        var seen = false
        var tries = 0
        while (!seen && tries++ < 4) {
            app.tap(app.containing("Filter coffee"))
            seen = app.has(copied, 6_000)
        }
        assertTrue("Nothing says that the value was copied", seen)
    }

    @Test
    fun broken_json_says_where() {
        app.put("bad.json", "{\n  \"a\": 1,\n  oops\n}")
        open("bad.json")
        app.find(app.containing("not valid JSON"), 20_000)
        app.find(app.containing("Line 3"))
        app.shot("view-json-error")
    }

    @Test
    fun format_tidies_json_and_undo_takes_it_back() {
        val file = app.put("shop.json", compact)
        open("shop.json")
        app.tapText("Code")
        app.find(app.containing("Ln 1"))
        app.tapText("Format")
        app.find(app.text("Not saved yet"))
        assertTrue(app.editorText().startsWith("{\n  \"shop\": \"Chai\",\n"))
        app.shot("view-json-formatted")
        app.tapDesc("Undo"); Thread.sleep(800)
        assertEquals(compact, app.editorText())
        assertEquals("Formatting alone must not write the file", compact, file.readText())
    }

    @Test
    fun dbml_shows_its_tables() {
        app.put("shop.dbml", schema)
        open("shop.dbml")
        app.find(app.containing("4 tables, 3 links"), 20_000)
        for (table in listOf("users", "orders", "items", "products")) app.find(app.text(table))
        Thread.sleep(1_000)
        app.shot("view-dbml")
        app.tap(app.text("orders"))
        Thread.sleep(1_000)
        app.shot("view-dbml-picked")
    }
}

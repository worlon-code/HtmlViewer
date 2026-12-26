package com.worlon.htmlviewer

import com.worlon.htmlviewer.data.FileTypes
import com.worlon.htmlviewer.text.DataViews
import com.worlon.htmlviewer.text.Dbml
import com.worlon.htmlviewer.text.Json
import com.worlon.htmlviewer.text.JsonError
import com.worlon.htmlviewer.text.PageLook
import com.worlon.htmlviewer.text.Schema
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DataViewsTest {

    @Test
    fun formattingKeepsOrderDigitsAndEscapes() {
        val text = """{"z":12345678901234567890,"a":[1.50,-2e+3,true,null],"s":"a\n\u00e9\/","e":{},"l":[]}""" + "\n"
        val expected = """{
  "z": 12345678901234567890,
  "a": [
    1.50,
    -2e+3,
    true,
    null
  ],
  "s": "a\n\u00e9\/",
  "e": {},
  "l": []
}
"""
        assertEquals(expected, Json.format(text))
        assertEquals(expected, Json.format(expected))
    }

    @Test
    fun saysWhereJsonGoesWrong() {
        val error = assertThrows(JsonError::class.java) { Json.parse("{\n  \"a\": 1,\n  b: 2\n}") }
        assertEquals(3, error.line)
        assertEquals(3, error.column)
        for (bad in listOf("", "[1,]", "{\"a\" 1}", "01", "\"open", "[1] 2", "[".repeat(5_000))) {
            assertThrows(bad, JsonError::class.java) { Json.parse(bad) }
        }
    }

    @Test
    fun unquotesStrings() {
        assertEquals("a\"b\\c\nd\u00e9", Json.unquote("\"a\\\"b\\\\c\\nd\\u00e9\""))
    }

    @Test
    fun aJsonPageNeverRunsWhatTheFileHolds() {
        val page = DataViews.json("""{"<script>x()</script>":"</div><img onerror=y()>"}""", PageLook.LIGHT)
        assertFalse(page.contains("<script>x()"))
        assertFalse(page.contains("<img onerror"))
    }

    private val schema = """
        // a shop
        Project shop { database_type: 'PostgreSQL' }
        Table users as U {
          id int [pk, increment]
          email varchar(255) [not null, unique, note: 'a, b']
          Note: 'people'
        }
        Table public.orders [headercolor: #fff] {
          id int [primary key]
          user_id int [ref: > users.id]
          state order_state [default: 'new']
          tags text[]
          total decimal(10,2)
          indexes { (user_id, state) [name: 'x'] }
        }
        Table "order items" {
          order_id int
          line int
        }
        Enum order_state { new paid [note: 'x'] "sent out" }
        Ref: "order items".order_id > orders.id [delete: cascade]
        Ref named { U.id < "order items".line }
        Ref: missing.id > users.id
        TableGroup g { users orders }
    """.trimIndent()

    @Test
    fun readsTablesColumnsAndLinks() {
        val read = Dbml.parse(schema)
        assertEquals(listOf("users", "public.orders", "order items"), read.tables.map { it.name })
        val users = read.tables[0].columns
        assertEquals(listOf("id", "email"), users.map { it.name })
        assertEquals("varchar(255)", users[1].type)
        assertTrue(users[0].isKey)
        assertTrue(users[1].isRequired && users[1].isUnique)
        val orders = read.tables[1].columns
        assertEquals(listOf("id", "user_id", "state", "tags", "total"), orders.map { it.name })
        assertEquals("text[]", orders[3].type)
        assertEquals("decimal(10, 2)", orders[4].type)
        assertEquals(
            listOf(
                Schema.Link(1, 1, 0, 0, fromMany = true, toMany = false),
                Schema.Link(2, 0, 1, 0, fromMany = true, toMany = false),
                Schema.Link(0, 0, 2, 1, fromMany = false, toMany = true)
            ),
            read.links
        )
        assertTrue(orders[1].isForeign)
        assertTrue(read.tables[2].columns[1].isForeign)
        assertFalse(users[0].isForeign)
        assertEquals(listOf("new", "paid", "sent out"), read.enums.single().values)
    }

    @Test
    fun brokenDbmlDoesNotCrash() {
        for (text in listOf("", "Table", "Table a {", "Table a { id", "Ref:", "Ref: a.b >", "Enum {", "[[[ } } {", "Table a { id int [ref: >")) {
            Dbml.parse(text)
            DataViews.dbml(text, PageLook.DARK)
        }
    }

    @Test
    fun aDiagramNeverRunsWhatTheFileHolds() {
        val page = DataViews.dbml("Table \"<img onerror=y()>\" { \"</div>\" int }", PageLook.LIGHT)
        assertFalse(page.contains("<img onerror"))
    }

    @Test
    fun jsonAndDbmlHaveAPreview() {
        assertTrue(FileTypes.hasPreview("a.json") && FileTypes.hasPreview("b.DBML"))
    }
}

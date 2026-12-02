package dev.browsery.app.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiActionsTest {
    @Test fun jsonParsesNestedArraysAndNumbers() {
        val r = Json.parseAt("{\"a\":[[1,2.5],[3,4]],\"b\":{\"c\":true,\"d\":null},\"e\":\"x\\ny\"}")
        assertNotNull(r)
        val m = r!!.first as Map<*, *>
        val a = m["a"] as List<*>
        assertEquals(2, a.size)
        assertEquals(listOf(1L, 2.5), a[0])
        assertEquals(true, (m["b"] as Map<*, *>)["c"])
        assertEquals("x\ny", m["e"])
    }

    @Test fun jsonRejectsBrokenInput() {
        assertNull(Json.parseAt("{\"a\":[1,2"))
        assertNull(Json.parseAt("{\"a\" 1}"))
        assertNull(Json.parseAt("{\"a\":\"belum"))
        assertNull(Json.parseAt("{\"a\":bukan}"))
    }

    @Test fun jsonDepthIsLimited() {
        val deep = "[".repeat(40) + "]".repeat(40)
        assertNull(Json.parseAt(deep))
    }

    @Test fun parsesDrawWithStrokes() {
        val l = AiActions.parse("{\"say\":\"gambar\",\"action\":\"draw\",\"strokes\":[[[10,20],[30,40.5]],[[1,1],[2,2],[3,3]]]}")
        assertEquals(1, l.size)
        val c = l[0]
        assertEquals("draw", c.type)
        assertEquals(2, c.strokes.size)
        assertEquals(listOf(30.0, 40.5), c.strokes[0][1])
    }

    @Test fun singleStrokeFromPointsAndShortStrokesDropped() {
        val l = AiActions.parse("{\"action\":\"draw\",\"points\":[[0,0],[5,5]]}")
        assertEquals(1, l[0].strokes.size)
        val m = AiActions.parse("{\"action\":\"draw\",\"strokes\":[[[1,1]],[[1,1],[2,2]]]}")
        assertEquals(1, m[0].strokes.size)
    }

    @Test fun parsesCoordinatesKeysMediaAndAliases() {
        val l = AiActions.parse(
            "{\"action\":\"clickxy\",\"x\":120,\"y\":\"340.5\"}\n{\"action\":\"double_click\",\"x\":1,\"y\":2}\n" +
                "{\"action\":\"press\",\"key\":\"ArrowDown\"}\n{\"action\":\"media\",\"op\":\"SEEK\",\"value\":30}",
        )
        assertEquals(listOf("clickxy", "clickxy", "key", "media"), l.map { it.type })
        assertEquals(120.0, l[0].x)
        assertEquals(340.5, l[0].y)
        assertEquals(1, l[0].count)
        assertEquals(2, l[1].count)
        assertEquals("ArrowDown", l[2].key)
        assertEquals("seek", l[3].op)
        assertEquals(30.0, l[3].value)
    }

    @Test fun parsesBrowserAndTabActions() {
        val l = AiActions.parse(
            "{\"action\":\"tab_switch\",\"n\":2}\n{\"action\":\"open_page\",\"page\":\"settings\"}\n{\"action\":\"new_tab\"}",
        )
        assertEquals(listOf("tab_switch", "open_page", "tab_new"), l.map { it.type })
        assertEquals(2, l[0].n)
        assertEquals("settings", l[1].page)
    }

    @Test fun parsesWrappedActionsAndLimitsToMax() {
        val w = AiActions.parse("{\"actions\":[{\"action\":\"wait\"},{\"action\":\"back\"}]}")
        assertEquals(listOf("wait", "back"), w.map { it.type })
        val many = AiActions.parse((1..9).joinToString("\n") { "{\"action\":\"wait\"}" })
        assertEquals(AiActions.MAX, many.size)
    }

    @Test fun rejectsUnknownAndGarbage() {
        assertTrue(AiActions.parse("{\"action\":\"format_disk\"}").isEmpty())
        assertTrue(AiActions.parse("tidak ada json").isEmpty())
        assertTrue(AiActions.parse("{\"say\":\"tanpa aksi\"}").isEmpty())
    }

    @Test fun ignoresThinkBlocksAndFences() {
        val l = AiActions.parse("<think>{\"action\":\"wait\"}</think>\n```json\n{\"action\":\"done\",\"answer\":\"ok\"}\n```")
        assertEquals(1, l.size)
        assertEquals("ok", l[0].answer)
    }
}

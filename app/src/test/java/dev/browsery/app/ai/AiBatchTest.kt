package dev.browsery.app.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiBatchTest {
    @Test fun parsesSeveralObjectsInOrder() {
        val raw = "{\"action\":\"type\",\"id\":1,\"text\":\"a\"}\n{\"action\":\"scroll\",\"dir\":\"down\"}\n{\"action\":\"click\",\"id\":2}"
        val l = AiBatch.parseActions(raw)
        assertEquals(listOf("type", "scroll", "click"), l.map { it.type })
        assertEquals(2, l[2].id)
    }

    @Test fun parsesWrappedActionsArray() {
        val raw = "{\"actions\":[{\"action\":\"type\",\"id\":3,\"text\":\"x\"},{\"action\":\"click\",\"id\":4}]}"
        val l = AiBatch.parseActions(raw)
        assertEquals(listOf("type", "click"), l.map { it.type })
    }

    @Test fun limitsToMax() {
        val one = "{\"action\":\"wait\"}"
        val l = AiBatch.parseActions((1..9).joinToString("\n") { one })
        assertEquals(AiBatch.MAX, l.size)
    }

    @Test fun bracesInsideStringsDoNotBreakScanning() {
        val l = AiBatch.parseActions("{\"say\":\"a } b { c\",\"action\":\"scroll\"}")
        assertEquals(1, l.size)
        assertEquals("a } b { c", l[0].say)
    }

    @Test fun ignoresThinkingAndGarbage() {
        assertTrue(AiBatch.parseActions("tidak ada json").isEmpty())
        assertTrue(AiBatch.parseActions("{\"action\":\"rm_rf\"}").isEmpty())
        val l = AiBatch.parseActions("<think>{\"action\":\"wait\"}</think>{\"action\":\"back\"}")
        assertEquals(listOf("back"), l.map { it.type })
    }
}

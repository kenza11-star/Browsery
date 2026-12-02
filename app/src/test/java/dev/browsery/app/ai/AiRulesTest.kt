package dev.browsery.app.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiRulesTest {
    @Test fun planParsesNumberedAndBulletLines() {
        val p = AgentPlan.parse("1. Buka situs\n2) Cari produk\n- Klik hasil\nteks bebas")
        assertEquals(listOf("Buka situs", "Cari produk", "Klik hasil"), p)
    }

    @Test fun planIsLimitedToSeven() {
        val p = AgentPlan.parse((1..12).joinToString("\n") { "$it. langkah $it" })
        assertEquals(7, p.size)
    }

    @Test fun memoryRejectsSecrets() {
        assertTrue(MemoryRules.acceptable("Saya suka kopi hitam"))
        assertFalse(MemoryRules.acceptable("password saya abc123"))
        assertFalse(MemoryRules.acceptable("kode OTP 123456"))
        assertFalse(MemoryRules.acceptable("4111111111111111"))
        assertFalse(MemoryRules.acceptable("ab"))
    }

    @Test fun memoryBlockListsNotesAndProfile() {
        val b = MemoryRules.block(listOf("suka kopi"), mapOf("nama" to "Budi", "email" to ""))
        assertTrue(b.contains("- suka kopi"))
        assertTrue(b.contains("nama: Budi"))
        assertFalse(b.contains("email"))
        assertEquals("", MemoryRules.block(emptyList(), emptyMap()))
    }

    @Test fun htmlToTextStripsScriptsAndTags() {
        assertEquals("Halo dunia", WatchLogic.htmlToText("<p>Halo&nbsp;<b>dunia</b></p><script>x()</script>"))
    }

    @Test fun watchWithoutKeywordNotifiesOnlyOnChange() {
        val a = WatchLogic.evaluate(null, null, "harga 100", null)
        assertFalse(a.notify)
        assertFalse(WatchLogic.evaluate(a.hash, false, "harga 100", null).notify)
        assertTrue(WatchLogic.evaluate(a.hash, false, "harga 90", null).notify)
    }

    @Test fun watchWithKeywordNotifiesWhenItAppears() {
        val first = WatchLogic.evaluate(null, null, "stok habis", "tersedia")
        assertFalse(first.notify)
        val second = WatchLogic.evaluate(first.hash, first.has, "Stok TERSEDIA lagi", "tersedia")
        assertTrue(second.notify)
        assertFalse(WatchLogic.evaluate(second.hash, second.has, "masih tersedia", "tersedia").notify)
    }

    @Test fun watchUrlMustBePublicHttps() {
        assertTrue(WatchLogic.allowedUrl("https://example.com/x"))
        assertFalse(WatchLogic.allowedUrl("http://example.com"))
        assertFalse(WatchLogic.allowedUrl("https://localhost/"))
        assertFalse(WatchLogic.allowedUrl("https://192.168.1.2/"))
        assertFalse(WatchLogic.allowedUrl("https://10.0.0.1/"))
        assertFalse(WatchLogic.allowedUrl("https://example/"))
    }

    @Test fun parsesNewActions() {
        val l = AiActions.parse(
            "{\"action\":\"ask\",\"text\":\"Ukuran?\"}\n{\"action\":\"watch\",\"url\":\"https://a.com\",\"text\":\"ada\",\"value\":30,\"step\":2}\n" +
                "{\"action\":\"read\",\"value\":6000}\n{\"action\":\"screenshot\"}",
        )
        assertEquals(listOf("ask", "watch", "read", "look"), l.map { it.type })
        assertEquals("Ukuran?", l[0].text)
        assertEquals(2, l[1].step)
        assertEquals(30.0, l[1].value)
        assertEquals(6000.0, l[2].value)
        assertNull(l[3].step)
    }
}

package dev.browsery.app.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiProtocolTest {
    @Test fun flatJsonParsesScalarsAndEscapes() {
        val m = FlatJson.parse("{\"say\":\"Halo \\\"dunia\\\"\\nbaris\",\"id\":3,\"submit\":true,\"x\":null,\"f\":1.5}")!!
        assertEquals("Halo \"dunia\"\nbaris", m["say"])
        assertEquals(3L, m["id"])
        assertEquals(true, m["submit"])
        assertNull(m["x"])
        assertEquals(1.5, m["f"])
    }

    @Test fun flatJsonSkipsNestedAndHandlesUnicode() {
        val m = FlatJson.parse("{\"a\":{\"b\":[1,{\"c\":\"}\"}]},\"t\":\"\\u0041x\"}")!!
        assertEquals("Ax", m["t"])
        assertTrue(m.containsKey("a"))
    }

    @Test fun flatJsonRejectsGarbage() {
        assertNull(FlatJson.parse("tidak ada json"))
        assertNull(FlatJson.parse("{\"a\":"))
        assertNull(FlatJson.parse("{\"a\":\"belum selesai"))
    }

    @Test fun parseActionFromFencedAndThinkingOutput() {
        val raw = "<think>mikir {\"action\":\"done\"}</think>\n```json\n{\"say\":\"klik\",\"action\":\"CLICK\",\"id\":\"7\"}\n```"
        val a = AiProtocol.parseAction(raw)!!
        assertEquals("click", a.type)
        assertEquals(7, a.id)
        assertEquals("klik", a.say)
    }

    @Test fun parseActionTypeAndDone() {
        val t = AiProtocol.parseAction("{\"action\":\"type\",\"id\":2,\"text\":\"kucing\",\"submit\":true}")!!
        assertEquals("kucing", t.text)
        assertTrue(t.submit)
        val d = AiProtocol.parseAction("{\"action\":\"done\",\"answer\":\"Selesai\"}")!!
        assertEquals("Selesai", d.answer)
    }

    @Test fun parseActionRejectsUnknown() {
        assertNull(AiProtocol.parseAction("{\"action\":\"format_disk\"}"))
        assertNull(AiProtocol.parseAction("{\"say\":\"tanpa aksi\"}"))
        assertNull(AiProtocol.parseAction("bukan json"))
    }

    @Test fun endpointRequiresHttps() {
        assertEquals("https://api.groq.com/openai/v1/chat/completions", AiProtocol.endpoint("https://api.groq.com/openai/v1"))
        assertEquals("https://a.example/v1/chat/completions", AiProtocol.endpoint(" https://a.example/v1/ "))
        assertEquals("https://a.example/v1/chat/completions", AiProtocol.endpoint("https://a.example/v1/chat/completions"))
        assertNull(AiProtocol.endpoint("http://localhost:11434/v1"))
        assertNull(AiProtocol.endpoint("api.groq.com"))
        assertNull(AiProtocol.endpoint("https://a b.example"))
        assertNull(AiProtocol.endpoint(""))
    }

    @Test fun presetsAreValidOrCustom() {
        AiProtocol.PRESETS.filter { it.url.isNotEmpty() }.forEach { assertNotNull(it.name, AiProtocol.endpoint(it.url)) }
    }

    @Test fun sensitiveActionsNeedConfirmation() {
        listOf("Bayar sekarang", "Checkout", "Delete account", "Kirim pesan", "Sign in", "Log in").forEach {
            assertTrue(it, AiProtocol.isSensitive(it))
        }
        listOf("Beranda", "Cari", "Selanjutnya", "Kategori").forEach { assertFalse(it, AiProtocol.isSensitive(it)) }
    }

    @Test fun foreignSchemesAreBlocked() {
        listOf("tel:+62812", "javascript:alert(1)", "intent://x", "file:///etc/passwd", "mailto:a@b.c").forEach {
            assertTrue(it, AiProtocol.isForeignScheme(it))
        }
        listOf("https://a.com", "http://a.com", "kucing lucu", "example.com:8080/x", "localhost:3000").forEach {
            assertFalse(it, AiProtocol.isForeignScheme(it))
        }
    }
}

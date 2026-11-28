package dev.browsery.app.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class IconLinksTest {
    @Test
    fun prefersAppleTouchAndResolvesRelative() {
        val html = """<html><head>
            <link rel="shortcut icon" href="/favicon-32.png">
            <link href='/apple.png' rel='apple-touch-icon'>
            <link rel="stylesheet" href="/a.css">
            </head>"""
        assertEquals(
            listOf("https://example.com/apple.png", "https://example.com/favicon-32.png"),
            IconLinks.parse(html, "https://example.com/"),
        )
    }

    @Test
    fun rejectsNonHttpsAndMissingHref() {
        val html = """<link rel="icon" href="http://example.com/a.png"><link rel="icon"><link rel="icon" href="//cdn.example.com/i.png">"""
        assertEquals(listOf("https://cdn.example.com/i.png"), IconLinks.parse(html, "https://example.com/"))
    }
}

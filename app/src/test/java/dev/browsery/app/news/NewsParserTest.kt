package dev.browsery.app.news

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NewsParserTest {
    private val xml = """<?xml version="1.0"?><rss><channel><title>x</title>
        <item><title><![CDATA[Claude &amp; friends: new LLM]]></title><link>https://a.example/1</link>
          <pubDate>Sun, 29 Nov 2026 10:00:00 +0000</pubDate></item>
        <item><title>Rust &#8217;26 &amp; Kotlin</title><link>https://a.example/2</link>
          <pubDate>Sun, 29 Nov 2026 11:00:00 GMT</pubDate></item>
        <item><title>HTTP link ditolak</title><link>http://a.example/3</link></item>
        <item><title></title><link>https://a.example/4</link></item>
        </channel></rss>"""

    @Test fun parsesItemsAndDecodes() {
        val l = NewsParser.parseRss("T", xml)
        assertEquals(2, l.size)
        assertEquals("Claude & friends: new LLM", l[0].title)
        assertEquals("Rust ’" + "26 & Kotlin", l[1].title)
        assertTrue(l[1].time > l[0].time)
    }

    @Test fun mergeDedupesAndSortsNewestFirst() {
        val a = NewsItem("A", "old", "https://x/1", 100)
        val b = NewsItem("B", "new", "https://x/2", 200)
        val dup = NewsItem("C", "dup", "https://x/1", 300)
        val m = NewsParser.merge(listOf(listOf(a, b), listOf(dup)))
        assertEquals(listOf("https://x/2", "https://x/1"), m.map { it.url })
    }

    @Test fun timeAgoIndonesian() {
        assertEquals("baru saja", NewsParser.timeAgo(1000, 20_000))
        assertEquals("5 mnt lalu", NewsParser.timeAgo(1, 1 + 5 * 60_000L))
        assertEquals("3 jam lalu", NewsParser.timeAgo(1, 1 + 3 * 3_600_000L))
        assertEquals("2 hari lalu", NewsParser.timeAgo(1, 1 + 2 * 86_400_000L))
        assertEquals("", NewsParser.timeAgo(0, 5))
    }

    @Test fun filterMatchesKeywords() {
        fun i(t: String, s: String = "X") = NewsItem(s, t, "https://x/", 1)
        assertTrue(NewsFilter.matches(i("OpenAI releases new model"), NewsTab.AI))
        assertFalse(NewsFilter.matches(i("Maintain your garden"), NewsTab.AI))
        assertTrue(NewsFilter.matches(i("Why Rust compilers are fast"), NewsTab.CODE))
        assertTrue(NewsFilter.matches(i("Anything", "GitHub"), NewsTab.GITHUB))
        assertTrue(NewsFilter.matches(i("GitHub Actions update"), NewsTab.GITHUB))
        assertTrue(NewsFilter.matches(i("whatever"), NewsTab.ALL))
    }
}

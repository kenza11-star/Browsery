package dev.browsery.app.news

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NewsSourcesTest {
    private fun ids(l: List<NewsSource>) = l.map { it.id }.toSet()

    @Test fun sourcesAreUniqueAndHttps() {
        assertEquals(NewsSources.ALL.size, ids(NewsSources.ALL).size)
        assertEquals(NewsSources.ALL.size, NewsSources.ALL.map { it.name }.toSet().size)
        assertTrue(NewsSources.ALL.all { it.url.startsWith("https://") })
    }

    @Test fun autoFollowsTopics() {
        val r = ids(NewsSources.auto(setOf(Topic.SECURITY), "US"))
        assertEquals(setOf("lobsters", "krebs", "bleeping"), r)
        assertTrue(ids(NewsSources.auto(setOf(Topic.AI), "US")).contains("tcai"))
        assertTrue(NewsSources.auto(emptySet(), "ID").isEmpty())
    }

    @Test fun autoIncludesLocalOnlyForMatchingRegion() {
        val id = ids(NewsSources.auto(setOf(Topic.TECH), "id"))
        assertTrue("cnnid" in id && "antara" in id)
        val us = ids(NewsSources.auto(setOf(Topic.TECH), "US"))
        assertFalse("cnnid" in us || "antara" in us)
        assertFalse("antara" in ids(NewsSources.auto(Topic.entries.toSet(), "")))
    }

    @Test fun manualUsesChosenIdsOnly() {
        assertEquals(setOf("dev", "krebs"), ids(NewsSources.manual(setOf("dev", "krebs", "tidak-ada"))))
        assertTrue(NewsSources.manual(emptySet()).isEmpty())
        assertTrue(NewsSources.DEFAULT_MANUAL.all { id -> NewsSources.ALL.any { it.id == id } })
    }
}

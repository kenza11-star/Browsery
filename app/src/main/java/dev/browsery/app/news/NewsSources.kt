package dev.browsery.app.news

enum class Topic(val label: String) {
    AI("AI"),
    CODE("Pemrograman"),
    GITHUB("GitHub & open source"),
    SECURITY("Keamanan"),
    TECH("Teknologi umum"),
}

/** [region] = kode negara ISO (mis. "ID") untuk sumber lokal; null = sumber global. */
data class NewsSource(
    val id: String,
    val name: String,
    val url: String,
    val topics: Set<Topic>,
    val region: String? = null,
)

/** Daftar sumber (semua umpan RSS 2.0 publik, HTTPS) dan aturan pemilihan Auto/Manual. Murni, bisa diuji di JVM. */
object NewsSources {
    val ALL: List<NewsSource> = listOf(
        NewsSource("hn", "Hacker News", "https://news.ycombinator.com/rss", setOf(Topic.CODE, Topic.AI, Topic.TECH)),
        NewsSource("github", "GitHub", "https://github.blog/feed/", setOf(Topic.GITHUB, Topic.CODE, Topic.AI)),
        NewsSource("dev", "DEV", "https://dev.to/feed", setOf(Topic.CODE)),
        NewsSource("lobsters", "Lobsters", "https://lobste.rs/rss", setOf(Topic.CODE, Topic.SECURITY)),
        NewsSource("ars", "Ars Technica", "https://feeds.arstechnica.com/arstechnica/technology-lab", setOf(Topic.TECH)),
        NewsSource("tcai", "TechCrunch AI", "https://techcrunch.com/category/artificial-intelligence/feed/", setOf(Topic.AI)),
        NewsSource("krebs", "Krebs on Security", "https://krebsonsecurity.com/feed/", setOf(Topic.SECURITY)),
        NewsSource("bleeping", "BleepingComputer", "https://www.bleepingcomputer.com/feed/", setOf(Topic.SECURITY, Topic.TECH)),
        NewsSource("cnnid", "CNN Indonesia Teknologi", "https://www.cnnindonesia.com/teknologi/rss", setOf(Topic.TECH, Topic.AI), "ID"),
        NewsSource("antara", "Antara Tekno", "https://www.antaranews.com/rss/tekno.xml", setOf(Topic.TECH), "ID"),
    )

    /** Pilihan awal mode Manual. */
    val DEFAULT_MANUAL: Set<String> = setOf("hn", "github", "dev", "lobsters", "ars")

    /** Auto: sumber yang topiknya dipilih; sumber lokal hanya ikut bila wilayah perangkat cocok. */
    fun auto(topics: Set<Topic>, region: String): List<NewsSource> {
        val r = region.trim().uppercase()
        return ALL.filter { (it.region == null || it.region == r) && it.topics.any { t -> t in topics } }
    }

    fun manual(ids: Set<String>): List<NewsSource> = ALL.filter { it.id in ids }
}

package dev.browsery.app.news

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

data class NewsItem(val source: String, val title: String, val url: String, val time: Long)

/** Pengurai RSS 2.0 sederhana (tanpa pustaka tambahan, bisa diuji di JVM). Item tanpa judul/tautan https dibuang. */
object NewsParser {
    private val ITEM = Regex("<item[\\s>].*?</item>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))

    private fun tag(block: String, name: String): String? {
        val m = Regex("<$name(?:\\s[^>]*)?>(.*?)</$name>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            .find(block) ?: return null
        var v = m.groupValues[1].trim()
        val cdata = Regex("^<!\\[CDATA\\[(.*)]]>$", RegexOption.DOT_MATCHES_ALL).find(v)
        if (cdata != null) v = cdata.groupValues[1].trim()
        return v
    }

    fun parseRss(source: String, xml: String, limit: Int = 25): List<NewsItem> {
        val out = ArrayList<NewsItem>()
        for (m in ITEM.findAll(xml)) {
            if (out.size >= limit) break
            val block = m.value
            val title = tag(block, "title")?.let { decode(stripTags(it)) }?.trim().orEmpty()
            val link = tag(block, "link")?.let { decode(it).trim() }.orEmpty()
            if (title.isEmpty() || !link.startsWith("https://")) continue
            val time = tag(block, "pubDate")?.let { parseDate(it) } ?: 0L
            out.add(NewsItem(source, title, link, time))
        }
        return out
    }

    fun parseDate(s: String): Long? {
        for (p in listOf("EEE, dd MMM yyyy HH:mm:ss Z", "EEE, dd MMM yyyy HH:mm:ss z", "dd MMM yyyy HH:mm:ss Z")) {
            try {
                val f = SimpleDateFormat(p, Locale.US)
                f.timeZone = TimeZone.getTimeZone("UTC")
                return f.parse(s.trim())?.time
            } catch (e: Exception) {
                // coba format berikutnya
            }
        }
        return null
    }

    private fun stripTags(s: String) = s.replace(Regex("<[^>]+>"), "")

    fun decode(s: String): String {
        var r = s
        r = Regex("&#x([0-9a-fA-F]+);").replace(r) { m -> m.groupValues[1].toInt(16).toChar().toString() }
        r = Regex("&#(\\d+);").replace(r) { m -> m.groupValues[1].toInt().toChar().toString() }
        return r.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
            .replace("&apos;", "'").replace("&nbsp;", " ").replace("&amp;", "&")
    }

    /** Gabungkan: buang tautan ganda, urut terbaru dulu (tanpa tanggal di akhir), batasi jumlah. */
    fun merge(lists: List<List<NewsItem>>, limit: Int = 60): List<NewsItem> {
        val seen = HashSet<String>()
        return lists.flatten()
            .filter { seen.add(it.url) }
            .sortedByDescending { it.time }
            .take(limit)
    }

    fun timeAgo(time: Long, now: Long): String {
        if (time <= 0L) return ""
        val s = ((now - time) / 1000).coerceAtLeast(0)
        return when {
            s < 60 -> "baru saja"
            s < 3600 -> "${s / 60} mnt lalu"
            s < 86400 -> "${s / 3600} jam lalu"
            else -> "${s / 86400} hari lalu"
        }
    }
}

enum class NewsTab { ALL, AI, CODE, GITHUB }

/** Penyaring judul berbasis kata kunci (pencocokan sederhana, bukan klasifikasi cerdas). */
object NewsFilter {
    private val ai = Regex(
        "\\b(ai|a\\.i\\.|llm|llms|gpt|chatgpt|claude|gemini|openai|anthropic|deepseek|mistral|copilot|neural|machine learning|agents?|diffusion)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val code = Regex(
        "\\b(code|coding|programming|programmer|developer|software|compiler|rust|python|kotlin|java|javascript|typescript|golang|go|c\\+\\+|api|sdk|open source|linux|framework|library|database|sql|devops|android|web)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val github = Regex("\\b(github|git|pull request|actions|copilot)\\b", RegexOption.IGNORE_CASE)

    fun matches(item: NewsItem, tab: NewsTab): Boolean = when (tab) {
        NewsTab.ALL -> true
        NewsTab.AI -> ai.containsMatchIn(item.title)
        NewsTab.CODE -> code.containsMatchIn(item.title)
        NewsTab.GITHUB -> github.containsMatchIn(item.title) || item.source == "GitHub"
    }
}

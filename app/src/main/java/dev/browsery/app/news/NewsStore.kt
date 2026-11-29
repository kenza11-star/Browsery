package dev.browsery.app.news

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Berita IT langsung dari umpan RSS publik, diambil perangkat sendiri (tanpa server Browsery, tanpa akun).
 * "Real time" = disegarkan berkala saat beranda tampil (tiap 5 menit) dan lewat tombol segarkan; bukan push.
 * Hanya HTTPS, tanpa cookie, tanpa pelacak; judul dan tautan saja. Tersimpan di filesDir agar tampil saat luring.
 * Permintaan hanya berisi alamat umpan publik; tidak ada data pengguna yang dikirim. Dapat dimatikan di Pengaturan.
 */
class NewsStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("news", Context.MODE_PRIVATE)
    private val cacheFile = File(context.filesDir, "news.cache")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .followSslRedirects(false)
        .build()

    // JvmName: setter privat bawaan akan bentrok dengan fun setEnabled di bawah.
    @set:JvmName("assignEnabled")
    var enabled by mutableStateOf(prefs.getBoolean("enabled", true))
        private set
    var items by mutableStateOf(loadCache())
        private set
    var loading by mutableStateOf(false)
        private set
    var updatedAt by mutableStateOf(prefs.getLong("updated", 0L))
        private set
    var failed by mutableStateOf(false)
        private set

    fun setEnabled(v: Boolean) {
        enabled = v
        prefs.edit().putBoolean("enabled", v).apply()
    }

    /** Ambil ulang bila data lebih tua dari [maxAgeMs] (0 = paksa). */
    fun refresh(maxAgeMs: Long = 0L) {
        if (!enabled || loading) return
        if (maxAgeMs > 0 && System.currentTimeMillis() - updatedAt < maxAgeMs && items.isNotEmpty()) return
        loading = true
        scope.launch {
            val results = FEEDS.map { (name, url) ->
                async(Dispatchers.IO) {
                    try {
                        fetch(name, url)
                    } catch (e: Exception) {
                        null
                    }
                }
            }.map { it.await() }
            val merged = NewsParser.merge(results.filterNotNull())
            withContext(Dispatchers.Main) {
                if (merged.isNotEmpty()) {
                    items = merged
                    updatedAt = System.currentTimeMillis()
                    prefs.edit().putLong("updated", updatedAt).apply()
                    saveCache(merged)
                    failed = false
                } else {
                    failed = true
                }
                loading = false
            }
        }
    }

    private fun fetch(name: String, url: String): List<NewsItem>? {
        val req = Request.Builder().url(url)
            .header("User-Agent", "Mozilla/5.0 (Android 14; Mobile; rv:159.0) Gecko/159.0 Firefox/159.0")
            .header("Accept", "application/rss+xml, application/xml, text/xml")
            .build()
        client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) return null
            val body = r.body ?: return null
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            body.byteStream().use { ins ->
                while (out.size() < MAX_BYTES) {
                    val n = ins.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                }
            }
            return NewsParser.parseRss(name, String(out.toByteArray(), Charsets.UTF_8))
        }
    }

    private fun saveCache(list: List<NewsItem>) {
        try {
            val tmp = File(context.filesDir, "news.cache.tmp")
            tmp.writeText(list.joinToString("\n") { "${it.source}\t${it.time}\t${it.url}\t${it.title.replace('\t', ' ').replace('\n', ' ')}" })
            tmp.renameTo(cacheFile)
        } catch (e: Exception) {
            // cache hanya akselerasi
        }
    }

    private fun loadCache(): List<NewsItem> = try {
        if (!cacheFile.exists()) {
            emptyList()
        } else {
            cacheFile.readLines().mapNotNull { line ->
                val p = line.split('\t', limit = 4)
                if (p.size < 4 || !p[2].startsWith("https://")) null else NewsItem(p[0], p[3], p[2], p[1].toLongOrNull() ?: 0L)
            }
        }
    } catch (e: Exception) {
        emptyList()
    }

    private companion object {
        const val MAX_BYTES = 1_500_000
        val FEEDS = listOf(
            "Hacker News" to "https://news.ycombinator.com/rss",
            "GitHub" to "https://github.blog/feed/",
            "DEV" to "https://dev.to/feed",
            "Lobsters" to "https://lobste.rs/rss",
            "Ars Technica" to "https://feeds.arstechnica.com/arstechnica/technology-lab",
        )
    }
}

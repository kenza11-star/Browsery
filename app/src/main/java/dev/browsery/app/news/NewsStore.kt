package dev.browsery.app.news

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.util.Locale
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
 * Mode Auto memilih sumber dari topik yang dicentang + wilayah perangkat (Locale, bukan GPS/izin lokasi);
 * mode Manual memakai sumber yang dicentang. Hanya HTTPS; judul dan tautan saja; tersimpan di filesDir (luring).
 * Permintaan hanya berisi alamat umpan publik; tidak ada data pengguna yang dikirim.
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

    /** Kode negara dari pengaturan wilayah perangkat. */
    val region: String = Locale.getDefault().country.orEmpty()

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

    /** true = Auto (topik + wilayah), false = Manual (sumber dicentang). */
    var auto by mutableStateOf(prefs.getBoolean("auto", true))
        private set
    var topics by mutableStateOf(loadTopics())
        private set
    var manual by mutableStateOf(prefs.getStringSet("manual", NewsSources.DEFAULT_MANUAL)?.toSet() ?: NewsSources.DEFAULT_MANUAL)
        private set

    /** Bagian berita disembunyikan (hanya judul bagian yang tampil). */
    var collapsed by mutableStateOf(prefs.getBoolean("collapsed", false))
        private set

    private var again = false

    fun activeSources(): List<NewsSource> = if (auto) NewsSources.auto(topics, region) else NewsSources.manual(manual)

    /** Berita dari sumber aktif saja (perubahan pilihan langsung berlaku tanpa menunggu unduhan). */
    val visibleItems: List<NewsItem>
        get() {
            val names = activeSources().map { it.name }.toSet()
            return items.filter { it.source in names }
        }

    fun setEnabled(v: Boolean) {
        enabled = v
        prefs.edit().putBoolean("enabled", v).apply()
    }

    fun collapse(v: Boolean) {
        collapsed = v
        prefs.edit().putBoolean("collapsed", v).apply()
    }

    fun useAuto(v: Boolean) {
        auto = v
        prefs.edit().putBoolean("auto", v).apply()
        refresh()
    }

    fun toggleTopic(t: Topic) {
        topics = if (t in topics) topics - t else topics + t
        prefs.edit().putStringSet("topics", topics.map { it.name }.toSet()).apply()
        refresh()
    }

    fun toggleSource(id: String) {
        manual = if (id in manual) manual - id else manual + id
        prefs.edit().putStringSet("manual", manual).apply()
        refresh()
    }

    /** Ambil ulang bila data lebih tua dari [maxAgeMs] (0 = paksa). */
    fun refresh(maxAgeMs: Long = 0L) {
        if (!enabled) return
        if (loading) {
            if (maxAgeMs == 0L) again = true
            return
        }
        if (maxAgeMs > 0 && System.currentTimeMillis() - updatedAt < maxAgeMs && items.isNotEmpty()) return
        val sources = activeSources()
        if (sources.isEmpty()) return
        loading = true
        scope.launch {
            val results = sources.map { s ->
                async(Dispatchers.IO) {
                    try {
                        fetch(s.name, s.url)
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
                if (again) {
                    again = false
                    refresh()
                }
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

    private fun loadTopics(): Set<Topic> {
        val saved = prefs.getStringSet("topics", null) ?: return Topic.entries.toSet()
        return saved.mapNotNull { n -> Topic.entries.firstOrNull { it.name == n } }.toSet()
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
    }
}

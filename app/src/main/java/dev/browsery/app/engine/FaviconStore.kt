package dev.browsery.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Ikon situs untuk pintasan. Diambil langsung dari situs itu sendiri (HTTPS saja, tanpa layanan pihak ketiga):
 * tag <link rel="icon"> di halaman utamanya, lalu /favicon.ico. Hasil disimpan di berkas lokal (filesDir/favicons)
 * dan tidak pernah disinkronkan. Sertifikat tidak valid = gagal (tidak dilewati). SVG tidak didukung -> huruf awal.
 */
object FaviconStore {
    private const val MAX_PAGE = 128 * 1024
    private const val MAX_ICON = 256 * 1024
    private const val SIZE = 128
    private val mem = LruCache<String, Bitmap>(48)
    private val failed = HashSet<String>()

    fun hostOf(url: String): String? {
        val u = runCatching { Uri.parse(url) }.getOrNull() ?: return null
        val scheme = u.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return null
        return u.host?.lowercase()?.takeIf { it.isNotEmpty() }
    }

    suspend fun load(context: Context, url: String): Bitmap? {
        val host = hostOf(url) ?: return null
        mem.get(host)?.let { return it }
        return withContext(Dispatchers.IO) {
            val dir = File(context.filesDir, "favicons")
            val file = File(dir, host.replace(Regex("[^a-z0-9.-]"), "_") + ".png")
            if (file.exists()) {
                BitmapFactory.decodeFile(file.path)?.let { mem.put(host, it); return@withContext it }
            }
            if (synchronized(failed) { host in failed }) return@withContext null
            val bmp = try { fetch(host) } catch (e: Exception) { null }
            if (bmp == null) {
                synchronized(failed) { failed.add(host) }
                return@withContext null
            }
            try {
                dir.mkdirs()
                file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            } catch (e: Exception) {
                // cache gagal ditulis: ikon tetap dipakai dari memori
            }
            mem.put(host, bmp)
            bmp
        }
    }

    private fun fetch(host: String): Bitmap? {
        val base = "https://$host/"
        val candidates = ArrayList<String>()
        val page = get(base, MAX_PAGE)
        if (page != null) candidates.addAll(IconLinks.parse(String(page, Charsets.UTF_8), base))
        candidates.add(base + "favicon.ico")
        for (c in candidates.distinct().take(4)) {
            if (c.substringBefore('?').lowercase().endsWith(".svg")) continue
            val data = get(c, MAX_ICON) ?: continue
            val bmp = BitmapFactory.decodeByteArray(data, 0, data.size) ?: continue
            if (bmp.width < 8 || bmp.height < 8) continue
            return if (bmp.width > SIZE || bmp.height > SIZE) {
                val s = SIZE.toFloat() / maxOf(bmp.width, bmp.height)
                Bitmap.createScaledBitmap(bmp, (bmp.width * s).toInt().coerceAtLeast(1), (bmp.height * s).toInt().coerceAtLeast(1), true)
            } else {
                bmp
            }
        }
        return null
    }

    private fun get(url: String, max: Int): ByteArray? {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 5000
            c.readTimeout = 5000
            c.instanceFollowRedirects = true
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) Browsery")
            if (c.responseCode !in 200..299) return null
            if (c.url.protocol != "https") return null
            return c.inputStream.use { readLimited(it, max) }
        } finally {
            c.disconnect()
        }
    }

    private fun readLimited(input: InputStream, max: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (out.size() < max) {
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, minOf(n, max - out.size()))
        }
        return out.toByteArray()
    }
}

object IconLinks {
    /** href dari <link rel="...icon...">; apple-touch-icon didahulukan (resolusi lebih baik). Hanya HTTPS. */
    fun parse(html: String, base: String): List<String> {
        val apple = ArrayList<String>()
        val other = ArrayList<String>()
        val tag = Regex("<link\\b[^>]*>", RegexOption.IGNORE_CASE)
        val rel = Regex("\\brel\\s*=\\s*[\"']([^\"']*)[\"']", RegexOption.IGNORE_CASE)
        val href = Regex("\\bhref\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
        for (m in tag.findAll(html)) {
            val t = m.value
            val r = rel.find(t)?.groupValues?.get(1)?.lowercase() ?: continue
            if (!r.contains("icon")) continue
            val h = href.find(t)?.groupValues?.get(1)?.trim() ?: continue
            val abs = try { URL(URL(base), h).toString() } catch (e: Exception) { continue }
            if (!abs.startsWith("https://")) continue
            if (r.contains("apple-touch")) apple.add(abs) else other.add(abs)
        }
        return apple + other
    }
}

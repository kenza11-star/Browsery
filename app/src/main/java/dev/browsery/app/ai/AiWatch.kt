package dev.browsery.app.ai

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.mutableStateListOf
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

data class Watch(
    val id: String,
    val url: String,
    val keyword: String,
    val everyMin: Int,
    val lastHash: String?,
    val lastHas: Boolean?,
    val lastCheck: Long,
)

/** Daftar pantauan di SharedPreferences. Dipakai UI dan worker; setiap operasi membaca ulang dari disk. */
class WatchStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("ai_watch", Context.MODE_PRIVATE)
    val items = mutableStateListOf<Watch>()

    init {
        reload()
    }

    private fun load(): MutableList<Watch> {
        val out = ArrayList<Watch>()
        try {
            val a = JSONArray(prefs.getString("list", "[]"))
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                out.add(
                    Watch(
                        o.getString("id"),
                        o.getString("url"),
                        o.optString("kw"),
                        o.optInt("min", 30),
                        if (o.has("h")) o.getString("h") else null,
                        if (o.has("has")) o.getBoolean("has") else null,
                        o.optLong("t", 0L),
                    ),
                )
            }
        } catch (e: Exception) {
            // data rusak diabaikan
        }
        return out
    }

    private fun save(l: List<Watch>) {
        val a = JSONArray()
        l.forEach { w ->
            val o = JSONObject().put("id", w.id).put("url", w.url).put("kw", w.keyword).put("min", w.everyMin).put("t", w.lastCheck)
            w.lastHash?.let { o.put("h", it) }
            w.lastHas?.let { o.put("has", it) }
            a.put(o)
        }
        prefs.edit().putString("list", a.toString()).apply()
        items.clear()
        items.addAll(l)
    }

    fun reload() {
        synchronized(LOCK) {
            val l = load()
            items.clear()
            items.addAll(l)
        }
    }

    fun snapshot(): List<Watch> = synchronized(LOCK) { load() }

    fun add(url: String, keyword: String, minutes: Int): Boolean = synchronized(LOCK) {
        val l = load()
        if (l.size >= 8 || l.any { it.url == url && it.keyword == keyword }) return@synchronized false
        l.add(Watch(UUID.randomUUID().toString(), url, keyword.take(60), minutes.coerceIn(15, 1440), null, null, 0L))
        save(l)
        true
    }

    fun remove(id: String) {
        synchronized(LOCK) { save(load().filter { it.id != id }) }
    }

    fun removeByUrl(url: String): Int = synchronized(LOCK) {
        val l = load()
        val keep = l.filter { it.url != url }
        save(keep)
        l.size - keep.size
    }

    fun mark(id: String, hash: String, has: Boolean, t: Long) {
        synchronized(LOCK) {
            save(load().map { if (it.id == id) it.copy(lastHash = hash, lastHas = has, lastCheck = t) else it })
        }
    }

    private companion object {
        val LOCK = Any()
    }
}

class WatchWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val store = WatchStore(applicationContext)
        val now = System.currentTimeMillis()
        for (w in store.snapshot()) {
            if (now - w.lastCheck < (w.everyMin - 1) * 60_000L) continue
            val text = fetchText(w.url) ?: continue
            val v = WatchLogic.evaluate(w.lastHash, w.lastHas, text, w.keyword)
            store.mark(w.id, v.hash, v.has, now)
            if (v.notify) Watcher.notify(applicationContext, w, v.message)
        }
        Result.success()
    }

    /** GET https saja; pengalihan diikuti manual (maks 3) dan hanya ke host publik https. Tanpa cookie/login/JavaScript. */
    private fun fetchText(url: String): String? {
        var u = url
        for (hop in 0..3) {
            try {
                val req = Request.Builder().url(u).header("User-Agent", "Mozilla/5.0 (Android) Browsery-Watch").build()
                http.newCall(req).execute().use { r ->
                    if (r.isRedirect) {
                        val loc = r.header("Location")?.let { r.request.url.resolve(it)?.toString() }
                        if (loc == null || !WatchLogic.allowedUrl(loc)) return null
                        u = loc
                    } else {
                        return if (r.isSuccessful) WatchLogic.htmlToText(r.peekBody(600_000).string()) else null
                    }
                }
            } catch (e: Exception) {
                return null
            }
        }
        return null
    }

    private companion object {
        val http: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .followRedirects(false)
                .followSslRedirects(false)
                .build()
        }
    }
}

object Watcher {
    private const val NAME = "ai_watch"
    private const val CHANNEL = "ai_watch"

    fun ensure(ctx: Context, hasAny: Boolean) {
        val wm = WorkManager.getInstance(ctx.applicationContext)
        if (!hasAny) {
            wm.cancelUniqueWork(NAME)
            return
        }
        val req = PeriodicWorkRequestBuilder<WatchWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        wm.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    @SuppressLint("MissingPermission")
    fun notify(ctx: Context, w: Watch, msg: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val nm = NotificationManagerCompat.from(ctx)
        nm.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_DEFAULT).setName("Pantauan halaman").build(),
        )
        val launch = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)
        val pi = launch?.let {
            PendingIntent.getActivity(ctx, w.id.hashCode(), it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Browsery: pantauan")
            .setContentText((msg + " " + w.url).take(120))
            .setStyle(NotificationCompat.BigTextStyle().bigText(msg + "\n" + w.url))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        nm.notify(w.id.hashCode(), n)
    }
}

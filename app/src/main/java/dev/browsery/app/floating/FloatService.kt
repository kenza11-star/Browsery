package dev.browsery.app.floating

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.core.app.NotificationCompat
import dev.browsery.app.BrowseryApp
import dev.browsery.app.browser.TabManager

/**
 * Pengelola jendela browser mengambang (maksimal [FloatMath.MAX_WINDOWS]). Berjalan sebagai foreground service agar
 * jendela tetap hidup saat Browsery di latar. Setiap jendela menampilkan satu TAB biasa dari [TabManager]: menutup
 * jendela tidak menutup tabnya, tab tetap ada di daftar tab Browsery. Jendela tidak dipulihkan bila proses dihentikan.
 */
class FloatService : Service(), FloatWindow.Host {
    private val windows = ArrayList<FloatWindow>()
    private lateinit var wm: WindowManager
    private lateinit var tabs: TabManager
    private var userAdjusted = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        tabs = (application as BrowseryApp).tabs
        tabs.dockListener = { id -> dock(id) }
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Jendela mengambang", NotificationManager.IMPORTANCE_LOW))
        val n = buildNotification()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, n)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_OPEN -> open(intent.getStringExtra(EXTRA_URL))
            ACTION_TILE -> tile()
            ACTION_CLOSE_ALL -> closeAll()
        }
        if (windows.isEmpty()) {
            stopSelf()
        } else {
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(NOTIF_ID, buildNotification())
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        closeAll()
        tabs.dockListener = null
        super.onDestroy()
    }

    private fun open(url: String?) {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Izin \"Tampil di atas aplikasi lain\" belum diberikan.", Toast.LENGTH_LONG).show()
            return
        }
        if (windows.size >= FloatMath.MAX_WINDOWS) {
            Toast.makeText(this, "Maksimal ${FloatMath.MAX_WINDOWS} jendela mengambang.", Toast.LENGTH_SHORT).show()
            return
        }
        val dm = resources.displayMetrics
        val top = statusBar()
        val step = (24 * dm.density).toInt()
        val start = FloatMath.cascade(windows.size, dm.widthPixels, dm.heightPixels, top, step)
        val (id, controller) = tabs.openFloatTab(url)
        val w = FloatWindow(this, wm, controller, id, start, this)
        windows.add(w)
        // Selama belum diatur manual, susun otomatis agar semua jendela memenuhi layar tanpa tumpang tindih.
        if (!userAdjusted && windows.size >= 2) tile()
    }

    private fun statusBar(): Int {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else (24 * resources.displayMetrics.density).toInt()
    }

    private fun tile() {
        val dm = resources.displayMetrics
        val gap = (4 * dm.density).toInt()
        val boxes = FloatMath.tile(windows.size, dm.widthPixels, dm.heightPixels, gap, statusBar())
        windows.forEachIndexed { i, w -> boxes.getOrNull(i)?.let { w.setBox(it) } }
        userAdjusted = false
    }

    private fun closeAll() {
        windows.toList().forEach {
            it.close()
            tabs.unpin(it.tabId)
        }
        windows.clear()
    }

    /** Tab dibuka/ditutup dari Browsery: tutup jendela mengambangnya (tabnya sendiri tidak ditutup di sini). */
    private fun dock(tabId: String) {
        windows.firstOrNull { it.tabId == tabId }?.let { onClose(it) }
    }

    override fun onClose(w: FloatWindow) {
        windows.remove(w)
        w.close()
        tabs.unpin(w.tabId)
        if (windows.isEmpty()) {
            stopSelf()
        } else {
            if (!userAdjusted) tile()
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(NOTIF_ID, buildNotification())
        }
    }

    override fun onTile() = tile()

    override fun onAdjusted() {
        userAdjusted = true
    }

    private fun buildNotification(): Notification {
        fun svc(action: String, code: Int): PendingIntent = PendingIntent.getService(
            this,
            code,
            Intent(this, FloatService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val launch = packageManager.getLaunchIntentForPackage(packageName)
        val open = launch?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Jendela mengambang: ${windows.size}/${FloatMath.MAX_WINDOWS}")
            .setContentText("Tab tetap ada di Browsery setelah jendela ditutup")
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(0, "Susun", svc(ACTION_TILE, 1))
            .addAction(0, "Tutup semua", svc(ACTION_CLOSE_ALL, 2))
            .build()
    }

    companion object {
        private const val CHANNEL = "float_windows"
        private const val NOTIF_ID = 4107
        const val ACTION_OPEN = "dev.browsery.app.float.OPEN"
        const val ACTION_TILE = "dev.browsery.app.float.TILE"
        const val ACTION_CLOSE_ALL = "dev.browsery.app.float.CLOSE_ALL"
        const val EXTRA_URL = "url"

        /**
         * Membuka satu jendela mengambang (sebagai tab baru). Bila izin "Tampil di atas aplikasi lain" belum ada, membuka
         * layar izin sistem dan mengembalikan false (ketuk menu lagi setelah mengizinkan).
         */
        fun open(ctx: Context, url: String?): Boolean {
            if (!Settings.canDrawOverlays(ctx)) {
                Toast.makeText(
                    ctx,
                    "Izinkan \"Tampil di atas aplikasi lain\" untuk Browsery, lalu ketuk Jendela mengambang lagi.",
                    Toast.LENGTH_LONG,
                ).show()
                ctx.startActivity(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + ctx.packageName))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
                return false
            }
            ctx.startForegroundService(Intent(ctx, FloatService::class.java).setAction(ACTION_OPEN).putExtra(EXTRA_URL, url))
            return true
        }
    }
}

package dev.browsery.app.floating

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import dev.browsery.app.browser.BrowserController
import dev.browsery.app.browser.isDesktop
import dev.browsery.app.browser.setDesktop
import org.mozilla.geckoview.GeckoView

/**
 * Satu jendela browser mengambang di atas aplikasi lain (WindowManager, izin "Tampil di atas aplikasi lain").
 * Memiliki BrowserController/GeckoSession sendiri (tab biasa, bukan privat; tidak masuk riwayat). Geser lewat bilah
 * judul, ubah ukuran lewat pojok kanan bawah; GeckoView otomatis menata ulang halaman mengikuti ukuran jendela.
 * Jendela tidak menerima fokus keyboard sampai disentuh, agar aplikasi di belakangnya tetap bisa dipakai.
 */
class FloatWindow(
    private val ctx: Context,
    private val wm: WindowManager,
    val controller: BrowserController,
    start: Box,
    private val host: Host,
    url: String?,
) {
    interface Host {
        fun onClose(w: FloatWindow)
        fun onTile()
        fun onAdjusted()
    }

    private val dm get() = ctx.resources.displayMetrics
    private val handler = Handler(Looper.getMainLooper())
    private var focusable = false
    private var maximized = false
    private var restore: Box? = null
    private var closed = false

    private fun dp(v: Int): Int = (v * dm.density + 0.5f).toInt()

    private val lp = WindowManager.LayoutParams(
        start.w,
        start.h,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        x = start.x
        y = start.y
        softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
    }

    private inner class FloatRoot(c: Context) : FrameLayout(c) {
        override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
            if (ev.actionMasked == MotionEvent.ACTION_DOWN) setFocusable(true)
            return super.dispatchTouchEvent(ev)
        }

        override fun onTouchEvent(ev: MotionEvent): Boolean {
            if (ev.actionMasked == MotionEvent.ACTION_OUTSIDE) setFocusable(false)
            return super.onTouchEvent(ev)
        }

        override fun dispatchKeyEvent(e: KeyEvent): Boolean {
            if (e.keyCode == KeyEvent.KEYCODE_BACK) {
                if (e.action == KeyEvent.ACTION_UP) {
                    if (controller.state.canGoBack) controller.goBack() else setFocusable(false)
                }
                return true
            }
            return super.dispatchKeyEvent(e)
        }
    }

    private val root = FloatRoot(ctx)
    private val title = TextView(ctx)
    private val urlField = EditText(ctx)
    private val progress = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal)
    private val gv = GeckoView(ctx)

    private fun button(label: String, onClick: () -> Unit): TextView = TextView(ctx).apply {
        text = label
        textSize = 14f
        setTextColor(TEXT)
        gravity = Gravity.CENTER
        layoutParams = LinearLayout.LayoutParams(dp(34), LinearLayout.LayoutParams.MATCH_PARENT)
        setOnClickListener { onClick() }
    }

    private val btnBack = button("◀") { controller.goBack() }
    private val btnReload = button("⟳") { if (controller.state.isLoading) controller.stop() else controller.reload() }
    private val btnDesktop = button("🖥") { controller.setDesktop(!controller.isDesktop()) }
    private val btnTile = button("⊞") { host.onTile() }
    private val btnMax = button("⛶") { toggleMax() }
    private val btnClose = button("✕") { host.onClose(this) }

    private val ticker = object : Runnable {
        override fun run() {
            if (closed) return
            refresh()
            handler.postDelayed(this, 400)
        }
    }

    init {
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(BG)
                setStroke(dp(1), Color.argb(120, 124, 212, 255))
            }
        }
        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(BAR)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(34))
        }
        title.apply {
            textSize = 12f
            setTextColor(TEXT)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), 0, dp(4), 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        }
        header.addView(title)
        listOf(btnBack, btnReload, btnDesktop, btnTile, btnMax, btnClose).forEach { header.addView(it) }

        urlField.apply {
            setSingleLine(true)
            textSize = 12f
            setTextColor(TEXT)
            setHintTextColor(Color.argb(130, 234, 247, 255))
            hint = "Cari atau ketik alamat"
            setBackgroundColor(FIELD)
            setPadding(dp(8), 0, dp(8), 0)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            setSelectAllOnFocus(true)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(32))
            setOnEditorActionListener { v, actionId, ev ->
                if (actionId == EditorInfo.IME_ACTION_GO || ev?.keyCode == KeyEvent.KEYCODE_ENTER) {
                    controller.submit(v.text.toString())
                    hideIme()
                    clearFocus()
                    true
                } else {
                    false
                }
            }
        }

        progress.apply {
            max = 100
            progressTintList = android.content.res.ColorStateList.valueOf(ACCENT)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(3))
            visibility = View.GONE
        }

        controller.attach()
        gv.setSession(controller.session)
        gv.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)

        col.addView(header)
        col.addView(urlField)
        col.addView(progress)
        col.addView(gv)
        root.addView(col, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        root.addView(resizeHandle(), FrameLayout.LayoutParams(dp(36), dp(36), Gravity.BOTTOM or Gravity.END))

        installDrag()
        applyAdaptive()
        wm.addView(root, lp)
        controller.submit(url?.takeIf { it.isNotBlank() } ?: "about:blank")
        handler.post(ticker)
    }

    private fun resizeHandle(): View = TextView(ctx).apply {
        text = "◢"
        textSize = 18f
        setTextColor(Color.argb(220, 124, 212, 255))
        gravity = Gravity.BOTTOM or Gravity.END
        setPadding(0, 0, dp(4), dp(2))
        setBackgroundColor(Color.argb(40, 0, 0, 0))
        var sx = 0f
        var sy = 0f
        var w0 = 0
        var h0 = 0
        setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    sx = e.rawX
                    sy = e.rawY
                    w0 = lp.width
                    h0 = lp.height
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    maximized = false
                    lp.width = (w0 + (e.rawX - sx)).toInt().coerceIn(minOf(dp(MIN_W), dm.widthPixels), maxOf(dp(MIN_W), dm.widthPixels - lp.x))
                    lp.height = (h0 + (e.rawY - sy)).toInt().coerceIn(minOf(dp(MIN_H), dm.heightPixels), maxOf(dp(MIN_H), dm.heightPixels - lp.y))
                    update()
                    applyAdaptive()
                    host.onAdjusted()
                    true
                }
                MotionEvent.ACTION_UP -> {
                    v.performClick()
                    true
                }
                else -> true
            }
        }
    }

    private fun installDrag() {
        var sx = 0f
        var sy = 0f
        var ox = 0
        var oy = 0
        title.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    sx = e.rawX
                    sy = e.rawY
                    ox = lp.x
                    oy = lp.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = (ox + (e.rawX - sx)).toInt().coerceIn(0, maxOf(0, dm.widthPixels - lp.width))
                    lp.y = (oy + (e.rawY - sy)).toInt().coerceIn(0, maxOf(0, dm.heightPixels - lp.height))
                    update()
                    host.onAdjusted()
                    true
                }
                MotionEvent.ACTION_UP -> {
                    v.performClick()
                    true
                }
                else -> true
            }
        }
    }

    private fun update() {
        if (closed) return
        try {
            wm.updateViewLayout(root, lp)
        } catch (e: IllegalArgumentException) {
            // jendela sudah dilepas
        }
    }

    private fun applyAdaptive() {
        val narrow = lp.width < dp(300)
        btnBack.visibility = if (narrow) View.GONE else View.VISIBLE
        btnTile.visibility = if (narrow) View.GONE else View.VISIBLE
    }

    private fun hideIme() {
        val imm = ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(root.windowToken, 0)
    }

    /** Fokus keyboard hanya saat jendela disentuh; sentuhan di luar mengembalikan fokus ke aplikasi di belakang. */
    private fun setFocusable(on: Boolean) {
        if (focusable == on || closed) return
        focusable = on
        lp.flags = if (on) {
            lp.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        } else {
            lp.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        update()
        if (!on) {
            hideIme()
            urlField.clearFocus()
        }
    }

    private fun statusBar(): Int {
        val id = ctx.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) ctx.resources.getDimensionPixelSize(id) else dp(24)
    }

    private fun toggleMax() {
        if (!maximized) {
            restore = box()
            maximized = true
            val top = statusBar()
            apply(Box(0, top, dm.widthPixels, dm.heightPixels - top))
        } else {
            maximized = false
            restore?.let { apply(it) }
        }
        btnMax.text = if (maximized) "❐" else "⛶"
        host.onAdjusted()
    }

    private fun refresh() {
        val st = controller.state
        title.text = st.title.ifBlank { st.host ?: "Jendela" }
        if (!urlField.hasFocus()) {
            val u = st.displayUrl
            if (urlField.text.toString() != u) urlField.setText(u)
        }
        progress.visibility = if (st.isLoading) View.VISIBLE else View.GONE
        progress.progress = st.progress
        btnBack.alpha = if (st.canGoBack) 1f else 0.35f
        btnReload.text = if (st.isLoading) "✕" else "⟳"
        btnDesktop.setTextColor(if (controller.isDesktop()) ACCENT else TEXT)
    }

    fun box(): Box = Box(lp.x, lp.y, lp.width, lp.height)

    /** Menetapkan posisi/ukuran (dipakai susun rapi); jendela keluar dari mode maksimal. */
    fun setBox(b: Box) {
        maximized = false
        btnMax.text = "⛶"
        apply(FloatMath.clampBox(b, dm.widthPixels, dm.heightPixels, dp(MIN_W), dp(MIN_H)))
    }

    private fun apply(b: Box) {
        lp.x = b.x
        lp.y = b.y
        lp.width = b.w
        lp.height = b.h
        update()
        applyAdaptive()
    }

    fun close() {
        if (closed) return
        closed = true
        handler.removeCallbacks(ticker)
        hideIme()
        try {
            gv.releaseSession()
        } catch (e: Exception) {
            // sudah dilepas
        }
        controller.close()
        try {
            wm.removeView(root)
        } catch (e: IllegalArgumentException) {
            // sudah dilepas
        }
    }

    companion object {
        const val MIN_W = 180
        const val MIN_H = 150
        private val BG = Color.parseColor("#14151A")
        private val BAR = Color.parseColor("#1E1F26")
        private val FIELD = Color.parseColor("#101116")
        private val TEXT = Color.parseColor("#EAF7FF")
        private val ACCENT = Color.parseColor("#7CD4FF")
    }
}

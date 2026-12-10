package dev.browsery.app.floating

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.browsery.app.browser.BrowserController
import dev.browsery.app.browser.isDesktop
import dev.browsery.app.browser.setDesktop
import org.mozilla.geckoview.GeckoView
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Ikon vektor sederhana (digambar dengan Path/Canvas) agar tajam di ukuran berapa pun dan tidak memakai emoji. */
internal class FloatIcon(ctx: Context, kind: Kind) : View(ctx) {
    enum class Kind { BACK, RELOAD, STOP, DESKTOP, MAX, RESTORE, TILE, CLOSE }

    var kind: Kind = kind
        set(v) {
            if (field != v) {
                field = v
                invalidate()
            }
        }
    var tint: Int = Color.parseColor("#EAF7FF")
        set(v) {
            if (field != v) {
                field = v
                invalidate()
            }
        }

    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 2.1f
    }
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(46, 255, 255, 255) }

    init {
        isClickable = true
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (isPressed) canvas.drawCircle(w / 2, h / 2, min(w, h) / 2.2f, bg)
        val s = min(w, h) * 0.52f / 24f
        canvas.save()
        canvas.translate(w / 2 - 12 * s, h / 2 - 12 * s)
        canvas.scale(s, s)
        stroke.color = tint
        val p = stroke
        when (kind) {
            Kind.BACK -> {
                canvas.drawLine(15f, 5f, 8f, 12f, p)
                canvas.drawLine(8f, 12f, 15f, 19f, p)
            }
            Kind.CLOSE, Kind.STOP -> {
                canvas.drawLine(6f, 6f, 18f, 18f, p)
                canvas.drawLine(18f, 6f, 6f, 18f, p)
            }
            Kind.RELOAD -> {
                val r = 6.6f
                val start = -50f
                val sweep = 290f
                canvas.drawArc(RectF(12 - r, 12 - r, 12 + r, 12 + r), start, sweep, false, p)
                val a = Math.toRadians((start + sweep).toDouble())
                val tx = 12f + r * cos(a).toFloat()
                val ty = 12f + r * sin(a).toFloat()
                val dir = a + Math.PI / 2
                for (d in doubleArrayOf(-0.6, 0.6)) {
                    val b = dir + Math.PI + d
                    canvas.drawLine(tx, ty, tx + 4.4f * cos(b).toFloat(), ty + 4.4f * sin(b).toFloat(), p)
                }
            }
            Kind.DESKTOP -> {
                canvas.drawRoundRect(RectF(3f, 5f, 21f, 16f), 2.2f, 2.2f, p)
                canvas.drawLine(12f, 16f, 12f, 20f, p)
                canvas.drawLine(8f, 20f, 16f, 20f, p)
            }
            Kind.MAX -> canvas.drawRoundRect(RectF(5f, 5f, 19f, 19f), 2.6f, 2.6f, p)
            Kind.RESTORE -> {
                canvas.drawRoundRect(RectF(8f, 8f, 19f, 19f), 2.4f, 2.4f, p)
                canvas.drawLine(5f, 15f, 5f, 5f, p)
                canvas.drawLine(5f, 5f, 15f, 5f, p)
            }
            Kind.TILE -> {
                canvas.drawRoundRect(RectF(4f, 4f, 10.5f, 10.5f), 1.6f, 1.6f, p)
                canvas.drawRoundRect(RectF(13.5f, 4f, 20f, 10.5f), 1.6f, 1.6f, p)
                canvas.drawRoundRect(RectF(4f, 13.5f, 10.5f, 20f), 1.6f, 1.6f, p)
                canvas.drawRoundRect(RectF(13.5f, 13.5f, 20f, 20f), 1.6f, 1.6f, p)
            }
        }
        canvas.restore()
    }
}

/** Strip bawah: pegangan ubah ukuran (bisa ditarik di mana saja pada strip). */
internal class FloatGrip(ctx: Context) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(90, 234, 247, 255)
        strokeCap = Paint.Cap.ROUND
    }

    override fun onDraw(canvas: Canvas) {
        val d = resources.displayMetrics.density
        val w = width.toFloat()
        val h = height.toFloat()
        p.style = Paint.Style.FILL
        canvas.drawRoundRect(RectF(w / 2 - 18 * d, h / 2 - 2 * d, w / 2 + 18 * d, h / 2 + 2 * d), 2 * d, 2 * d, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.6f * d
        val x = w - 8 * d
        val y = h - 6 * d
        canvas.drawLine(x, y - 9 * d, x - 9 * d, y, p)
        canvas.drawLine(x, y - 4.5f * d, x - 4.5f * d, y, p)
    }
}

/**
 * Satu jendela browser mengambang di atas aplikasi lain (WindowManager, izin "Tampil di atas aplikasi lain").
 * Menampilkan sesi sebuah TAB milik TabManager ([tabId]); menutup jendela hanya melepas tampilan, tabnya tetap ada di
 * Browsery. Geser lewat bilah judul, ubah ukuran lewat strip bawah; GeckoView otomatis menata ulang halaman mengikuti
 * ukuran jendela. Jendela menerima fokus keyboard saat disentuh; sentuhan di luar mengembalikan fokus ke aplikasi lain.
 */
class FloatWindow(
    private val ctx: Context,
    private val wm: WindowManager,
    val controller: BrowserController,
    val tabId: String,
    start: Box,
    private val host: Host,
) {
    interface Host {
        fun onClose(w: FloatWindow)
        fun onTile()
        fun onAdjusted()
    }

    private val dm get() = ctx.resources.displayMetrics
    private val handler = Handler(Looper.getMainLooper())
    private var windowFocusable = false
    private var maximized = false
    private var restore: Box? = null
    private var preIme: Box? = null
    private var closed = false
    private var anim: ValueAnimator? = null

    private fun dp(v: Int): Int = (v * dm.density + 0.5f).toInt()
    private fun dpf(v: Float): Float = v * dm.density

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
        // Android 11+: jendela diatur sendiri lewat inset keyboard; di bawahnya biarkan sistem menyesuaikan.
        softInputMode = if (Build.VERSION.SDK_INT >= 30) {
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
        } else {
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }
    }

    private inner class FloatRoot(c: Context) : FrameLayout(c) {
        override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> this@FloatWindow.setWindowFocusable(true)
                MotionEvent.ACTION_OUTSIDE -> {
                    this@FloatWindow.setWindowFocusable(false)
                    return true
                }
            }
            return super.dispatchTouchEvent(ev)
        }

        override fun dispatchKeyEvent(e: KeyEvent): Boolean {
            if (e.keyCode == KeyEvent.KEYCODE_BACK) {
                if (e.action == KeyEvent.ACTION_UP) {
                    if (controller.state.canGoBack) controller.goBack() else this@FloatWindow.setWindowFocusable(false)
                }
                return true
            }
            return super.dispatchKeyEvent(e)
        }

        override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
            super.onWindowFocusChanged(hasWindowFocus)
            if (hasWindowFocus) this@FloatWindow.gainedFocus()
        }
    }

    private val root = FloatRoot(ctx)
    private val title = TextView(ctx)
    private val urlField = EditText(ctx)
    private val progress = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal)
    private val gv = GeckoView(ctx)
    private val header = LinearLayout(ctx)

    private val btnBack = FloatIcon(ctx, FloatIcon.Kind.BACK)
    private val btnReload = FloatIcon(ctx, FloatIcon.Kind.RELOAD)
    private val btnDesktop = FloatIcon(ctx, FloatIcon.Kind.DESKTOP)
    private val btnTile = FloatIcon(ctx, FloatIcon.Kind.TILE)
    private val btnMax = FloatIcon(ctx, FloatIcon.Kind.MAX)
    private val btnClose = FloatIcon(ctx, FloatIcon.Kind.CLOSE)

    private val ticker = object : Runnable {
        override fun run() {
            if (closed) return
            refresh()
            handler.postDelayed(this, 400)
        }
    }

    private fun setup(b: FloatIcon, desc: String, onClick: () -> Unit) {
        b.contentDescription = desc
        b.layoutParams = LinearLayout.LayoutParams(dp(36), LinearLayout.LayoutParams.MATCH_PARENT)
        b.setOnClickListener { onClick() }
        header.addView(b)
    }

    init {
        val radius = dpf(16f)
        root.clipToOutline = true
        root.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, radius)
            }
        }
        root.foreground = GradientDrawable().apply {
            setColor(Color.TRANSPARENT)
            cornerRadius = radius
            setStroke(dp(1), Color.argb(46, 255, 255, 255))
        }

        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
        }

        header.apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(BAR)
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(40))
        }
        title.apply {
            textSize = 12.5f
            setTextColor(TEXT)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), 0, dp(6), 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        }
        header.addView(title)
        setup(btnBack, "Kembali") { controller.goBack() }
        setup(btnReload, "Muat ulang") { if (controller.state.isLoading) controller.stop() else controller.reload() }
        setup(btnDesktop, "Situs desktop") { controller.setDesktop(!controller.isDesktop()) }
        setup(btnTile, "Susun jendela") { host.onTile() }
        setup(btnMax, "Maksimalkan") { toggleMax() }
        setup(btnClose, "Tutup") { host.onClose(this) }
        val drag = dragListener()
        header.setOnTouchListener(drag)
        title.setOnTouchListener(drag)

        val urlRow = LinearLayout(ctx).apply {
            setBackgroundColor(BAR)
            setPadding(dp(8), 0, dp(8), dp(6))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(42))
        }
        urlField.apply {
            setSingleLine(true)
            textSize = 13f
            setTextColor(TEXT)
            setHintTextColor(Color.argb(120, 234, 247, 255))
            hint = "Cari atau ketik alamat"
            background = GradientDrawable().apply {
                setColor(FIELD)
                cornerRadius = dpf(18f)
            }
            setPadding(dp(14), 0, dp(14), 0)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            setSelectAllOnFocus(true)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT)
            setOnEditorActionListener { v, actionId, ev ->
                if (actionId == EditorInfo.IME_ACTION_GO || ev?.keyCode == KeyEvent.KEYCODE_ENTER) {
                    controller.submit(v.text.toString())
                    hideIme()
                    v.clearFocus()
                    gv.requestFocus()
                    true
                } else {
                    false
                }
            }
            setOnFocusChangeListener { v, has ->
                if (has) handler.postDelayed({ showIme(v) }, 120)
            }
        }
        urlRow.addView(urlField)

        progress.apply {
            max = 100
            progressTintList = android.content.res.ColorStateList.valueOf(ACCENT)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(2))
            visibility = View.INVISIBLE
        }

        controller.attach()
        gv.setSession(controller.session)
        gv.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)

        val grip = FloatGrip(ctx).apply {
            setBackgroundColor(BAR)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(26))
            contentDescription = "Ubah ukuran"
            setOnTouchListener(resizeListener())
        }

        col.addView(header)
        col.addView(urlRow)
        col.addView(progress)
        col.addView(gv)
        col.addView(grip)
        root.addView(col, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            onIme(insets.isVisible(WindowInsetsCompat.Type.ime()), insets.getInsets(WindowInsetsCompat.Type.ime()).bottom)
            insets
        }

        applyAdaptive()
        root.alpha = 0f
        root.scaleX = 0.92f
        root.scaleY = 0.92f
        wm.addView(root, lp)
        root.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(200).setInterpolator(DecelerateInterpolator()).start()
        handler.post(ticker)
    }

    private fun dragListener(): View.OnTouchListener {
        var sx = 0f
        var sy = 0f
        var ox = 0
        var oy = 0
        return View.OnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    anim?.cancel()
                    preIme = null
                    sx = e.rawX
                    sy = e.rawY
                    ox = lp.x
                    oy = lp.y
                    root.animate().alpha(0.9f).setDuration(100).start()
                }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = (ox + (e.rawX - sx)).toInt().coerceIn(0, maxOf(0, dm.widthPixels - lp.width))
                    lp.y = (oy + (e.rawY - sy)).toInt().coerceIn(0, maxOf(0, dm.heightPixels - lp.height))
                    update()
                    host.onAdjusted()
                }
                MotionEvent.ACTION_UP -> {
                    root.animate().alpha(1f).setDuration(140).start()
                    v.performClick()
                }
                MotionEvent.ACTION_CANCEL -> root.animate().alpha(1f).setDuration(140).start()
            }
            true
        }
    }

    private fun resizeListener(): View.OnTouchListener {
        var sx = 0f
        var sy = 0f
        var w0 = 0
        var h0 = 0
        return View.OnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    anim?.cancel()
                    preIme = null
                    sx = e.rawX
                    sy = e.rawY
                    w0 = lp.width
                    h0 = lp.height
                    root.animate().alpha(0.9f).setDuration(100).start()
                }
                MotionEvent.ACTION_MOVE -> {
                    maximized = false
                    btnMax.kind = FloatIcon.Kind.MAX
                    lp.width = (w0 + (e.rawX - sx)).toInt()
                        .coerceIn(minOf(dp(MIN_W), dm.widthPixels), maxOf(dp(MIN_W), dm.widthPixels - lp.x))
                    lp.height = (h0 + (e.rawY - sy)).toInt()
                        .coerceIn(minOf(dp(MIN_H), dm.heightPixels), maxOf(dp(MIN_H), dm.heightPixels - lp.y))
                    update()
                    applyAdaptive()
                    host.onAdjusted()
                }
                MotionEvent.ACTION_UP -> {
                    root.animate().alpha(1f).setDuration(140).start()
                    v.performClick()
                }
                MotionEvent.ACTION_CANCEL -> root.animate().alpha(1f).setDuration(140).start()
            }
            true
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
        val w = lp.width
        btnBack.visibility = if (w < dp(330)) View.GONE else View.VISIBLE
        btnTile.visibility = if (w < dp(330)) View.GONE else View.VISIBLE
        btnDesktop.visibility = if (w < dp(240)) View.GONE else View.VISIBLE
    }

    private fun imm(): InputMethodManager? = ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager

    private fun hideIme() {
        imm()?.hideSoftInputFromWindow(root.windowToken, 0)
    }

    private fun showIme(v: View) {
        if (!closed) imm()?.showSoftInput(v, InputMethodManager.SHOW_IMPLICIT)
    }

    /** Fokus keyboard hanya saat jendela disentuh; sentuhan di luar mengembalikan fokus ke aplikasi di belakangnya. */
    private fun setWindowFocusable(on: Boolean) {
        if (windowFocusable == on || closed) return
        windowFocusable = on
        lp.flags = if (on) {
            lp.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        } else {
            lp.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        update()
        if (!on) {
            hideIme()
            urlField.clearFocus()
            preIme?.let { animateTo(it, 200) }
            preIme = null
        }
    }

    /** Jendela baru mendapat fokus: arahkan fokus ke halaman agar kolom input di situs langsung memunculkan keyboard. */
    private fun gainedFocus() {
        if (closed) return
        if (!urlField.hasFocus()) gv.requestFocus()
    }

    /** Keyboard muncul: naikkan (dan bila perlu pendekkan) jendela supaya tidak tertutup; kembali setelah keyboard hilang. */
    private fun onIme(visible: Boolean, overlap: Int) {
        if (closed) return
        if (visible && overlap > 0) {
            if (preIme != null) return
            val b = box()
            preIme = b
            val top = statusBar()
            var y = b.y - overlap
            var h = b.h
            if (y < top) {
                h = (b.h - (top - y)).coerceAtLeast(minOf(dp(MIN_H), b.h))
                y = top
            }
            animateTo(Box(b.x, y, b.w, h), 160)
        } else if (!visible) {
            preIme?.let { animateTo(it, 200) }
            preIme = null
        }
    }

    private fun statusBar(): Int {
        val id = ctx.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) ctx.resources.getDimensionPixelSize(id) else dp(24)
    }

    private fun toggleMax() {
        preIme = null
        if (!maximized) {
            restore = box()
            maximized = true
            val top = statusBar()
            animateTo(Box(0, top, dm.widthPixels, dm.heightPixels - top))
        } else {
            maximized = false
            restore?.let { animateTo(it) }
        }
        btnMax.kind = if (maximized) FloatIcon.Kind.RESTORE else FloatIcon.Kind.MAX
        host.onAdjusted()
    }

    private fun refresh() {
        val st = controller.state
        title.text = st.title.ifBlank { st.host ?: "Jendela" }
        if (!urlField.hasFocus()) {
            val u = st.displayUrl
            if (urlField.text.toString() != u) urlField.setText(u)
        }
        progress.visibility = if (st.isLoading) View.VISIBLE else View.INVISIBLE
        progress.progress = st.progress
        btnBack.alpha = if (st.canGoBack) 1f else 0.35f
        btnReload.kind = if (st.isLoading) FloatIcon.Kind.STOP else FloatIcon.Kind.RELOAD
        btnDesktop.tint = if (controller.isDesktop()) ACCENT else TEXT
    }

    fun box(): Box = Box(lp.x, lp.y, lp.width, lp.height)

    /** Menetapkan posisi/ukuran dengan animasi halus (dipakai susun rapi); jendela keluar dari mode maksimal. */
    fun setBox(b: Box) {
        maximized = false
        preIme = null
        btnMax.kind = FloatIcon.Kind.MAX
        animateTo(FloatMath.clampBox(b, dm.widthPixels, dm.heightPixels, dp(MIN_W), dp(MIN_H)))
    }

    private fun lerp(a: Int, b: Int, t: Float): Int = (a + (b - a) * t).toInt()

    private fun animateTo(b: Box, ms: Long = 240) {
        if (closed) return
        anim?.cancel()
        val f = box()
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = ms
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { v ->
                val t = v.animatedValue as Float
                lp.x = lerp(f.x, b.x, t)
                lp.y = lerp(f.y, b.y, t)
                lp.width = lerp(f.w, b.w, t)
                lp.height = lerp(f.h, b.h, t)
                update()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    applyAdaptive()
                }
            })
            start()
        }
    }

    /** Melepas tampilan jendela. Sesi/tab TIDAK ditutup: tab tetap ada di Browsery. */
    fun close() {
        if (closed) return
        closed = true
        anim?.cancel()
        handler.removeCallbacks(ticker)
        hideIme()
        try {
            gv.releaseSession()
        } catch (e: Exception) {
            // sudah dilepas
        }
        root.animate().alpha(0f).scaleX(0.92f).scaleY(0.92f).setDuration(140).withEndAction {
            try {
                wm.removeView(root)
            } catch (e: IllegalArgumentException) {
                // sudah dilepas
            }
        }.start()
    }

    companion object {
        const val MIN_W = 180
        const val MIN_H = 150
        private val BG = Color.parseColor("#121317")
        private val BAR = Color.parseColor("#1B1C22")
        private val FIELD = Color.parseColor("#262831")
        private val TEXT = Color.parseColor("#EAF7FF")
        private val ACCENT = Color.parseColor("#7CD4FF")
    }
}

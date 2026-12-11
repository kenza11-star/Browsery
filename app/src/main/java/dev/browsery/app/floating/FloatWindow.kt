package dev.browsery.app.floating

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.TextUtils
import android.view.Choreographer
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.browsery.app.browser.BrowserController
import dev.browsery.app.browser.isDesktop
import dev.browsery.app.browser.setDesktop
import org.mozilla.geckoview.GeckoView
import kotlin.math.abs
import kotlin.math.min

/**
 * Satu jendela browser mengambang di atas aplikasi lain (WindowManager, izin "Tampil di atas aplikasi lain").
 * Menampilkan sesi sebuah TAB milik TabManager ([tabId]); menutup jendela hanya melepas tampilan, tabnya tetap ada di
 * Browsery. Tampilan minimal: bilah geser tipis + tombol titik tiga yang membuka panel menu kustom (alamat, tombol aksi,
 * transparansi, tutup). Di mode mobile, halaman selalu diatur selebar [MOBILE_W] dp (seperti HP biasa) lalu diperkecil
 * agar pas di jendela yang lebih sempit, sehingga tampilannya tidak padat. Jendela bisa diciutkan menjadi gelembung,
 * dikunci, dan posisinya diingat per slot.
 */
class FloatWindow(
    private val ctx: Context,
    private val wm: WindowManager,
    val controller: BrowserController,
    val tabId: String,
    val slot: Int,
    start: Box,
    private val host: Host,
    private val prefs: FloatPrefs,
) {
    interface Host {
        fun onClose(w: FloatWindow)
        fun onTile()
        fun onAdjusted()
        fun onDock(w: FloatWindow)
    }

    private val dm get() = ctx.resources.displayMetrics
    private val handler = Handler(Looper.getMainLooper())
    private var windowFocusable = false
    private var maximized = false
    private var minimized = false
    private var locked = false
    private var panelOpen = false
    private var restore: Box? = null
    private var preBubble: Box? = null
    private var preIme: Box? = null
    private var closed = false
    private var anim: ValueAnimator? = null
    private var alphaValue = prefs.alpha(slot)
    private var pendingUpdate = false
    private var lastDesktop = false

    val isMinimized: Boolean get() = minimized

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
        alpha = alphaValue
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
                MotionEvent.ACTION_DOWN -> if (!minimized) this@FloatWindow.setWindowFocusable(true)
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
                    when {
                        panelOpen -> this@FloatWindow.closePanel()
                        controller.state.canGoBack -> controller.goBack()
                        else -> this@FloatWindow.setWindowFocusable(false)
                    }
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

    /** ScrollView yang tingginya dibatasi sisa ruang jendela, supaya panel tidak keluar dari jendela kecil. */
    private inner class PanelScroll(c: Context) : ScrollView(c) {
        override fun onMeasure(widthSpec: Int, heightSpec: Int) {
            val max = (lp.height - dp(64)).coerceAtLeast(dp(120))
            super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST))
        }
    }

    private inner class Cell(kind: FloatIcon.Kind, label: String, onClick: () -> Unit) {
        val icon = FloatIcon(ctx, kind).apply {
            isClickable = false
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(28))
        }
        val label = TextView(ctx).apply {
            this.text = label
            textSize = 10.5f
            setTextColor(DIM)
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val view = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, dp(58), 1f)
            background = StateListDrawable().apply {
                addState(
                    intArrayOf(android.R.attr.state_pressed),
                    GradientDrawable().apply {
                        setColor(Color.argb(40, 255, 255, 255))
                        cornerRadius = dpf(14f)
                    },
                )
                addState(intArrayOf(), ColorDrawable(Color.TRANSPARENT))
            }
            isClickable = true
            setOnClickListener { onClick() }
            addView(icon)
            addView(this@Cell.label)
        }

        fun tint(c: Int) {
            icon.tint = c
            label.setTextColor(if (c == TEXT) DIM else c)
        }
    }

    private val root = FloatRoot(ctx)
    private val fg = GradientDrawable()
    private val col = LinearLayout(ctx)
    private val grabBar = LinearLayout(ctx)
    private val progress = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal)
    private val gv = GeckoView(ctx)
    private val gvBox = FrameLayout(ctx)
    private val scrim = View(ctx)
    private val panelScroll = PanelScroll(ctx)
    private val panelTitle = TextView(ctx)
    private val urlField = EditText(ctx)
    private val opacityValue = TextView(ctx)
    private val slider = FloatSlider(ctx)
    private val bubble = FloatBubble(ctx)
    private val lockBadge = FloatIcon(ctx, FloatIcon.Kind.LOCK)
    private val moreBtn = FloatIcon(ctx, FloatIcon.Kind.MORE)
    private val grip = FloatGrip(ctx)

    private val cBack = Cell(FloatIcon.Kind.BACK, "Kembali") { if (controller.state.canGoBack) controller.goBack(); closePanel() }
    private val cReload = Cell(FloatIcon.Kind.RELOAD, "Muat ulang") {
        if (controller.state.isLoading) controller.stop() else controller.reload()
        closePanel()
    }
    private val cDesktop = Cell(FloatIcon.Kind.DESKTOP, "Desktop") {
        controller.setDesktop(!controller.isDesktop())
        fitPage()
        refreshPanel()
    }
    private val cTile = Cell(FloatIcon.Kind.TILE, "Susun") { closePanel(); host.onTile() }
    private val cMax = Cell(FloatIcon.Kind.MAX, "Maksimal") { closePanel(); toggleMax() }
    private val cLock = Cell(FloatIcon.Kind.UNLOCK, "Kunci") { toggleLock() }
    private val cBubble = Cell(FloatIcon.Kind.BUBBLE, "Ciutkan") { minimize() }
    private val cDock = Cell(FloatIcon.Kind.DOCK, "Ke Browsery") { closePanel(); host.onDock(this) }
    private val allCells = listOf(cBack, cReload, cDesktop, cTile, cMax, cLock, cBubble, cDock)

    private val ticker = object : Runnable {
        override fun run() {
            if (closed) return
            refresh()
            handler.postDelayed(this, 400)
        }
    }

    private fun row(vararg cells: Cell): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(6) }
        cells.forEach { addView(it.view) }
    }

    init {
        val radius = dpf(16f)
        // Sudut dibulatkan hanya pada bilah atas/bawah dan garis tepi; seluruh jendela TIDAK di-clip agar surface halaman ringan.
        fg.setColor(Color.TRANSPARENT)
        fg.cornerRadius = radius
        fg.setStroke(dp(1), Color.argb(46, 255, 255, 255))
        root.foreground = fg

        col.orientation = LinearLayout.VERTICAL
        col.setBackgroundColor(Color.TRANSPARENT)

        // Bilah geser tipis: pil di tengah, titik tiga di kanan, gembok (bila terkunci) di kiri.
        grabBar.apply {
            orientation = LinearLayout.HORIZONTAL
            background = GradientDrawable().apply {
                setColor(BAR)
                cornerRadii = floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f)
            }
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(28))
        }
        val leftBox = FrameLayout(ctx).apply { layoutParams = LinearLayout.LayoutParams(dp(40), LinearLayout.LayoutParams.MATCH_PARENT) }
        lockBadge.apply {
            tint = ACCENT
            visibility = View.GONE
            contentDescription = "Buka kunci"
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            setOnClickListener { toggleLock() }
        }
        leftBox.addView(lockBadge)
        val pill = FloatPill(ctx).apply { layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f) }
        moreBtn.apply {
            contentDescription = "Menu jendela"
            layoutParams = LinearLayout.LayoutParams(dp(40), LinearLayout.LayoutParams.MATCH_PARENT)
            setOnClickListener { if (panelOpen) closePanel() else openPanel() }
        }
        grabBar.addView(leftBox)
        grabBar.addView(pill)
        grabBar.addView(moreBtn)
        val drag = dragListener()
        grabBar.setOnTouchListener(drag)
        pill.setOnTouchListener(drag)

        progress.apply {
            max = 100
            progressTintList = ColorStateList.valueOf(ACCENT)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(2))
            visibility = View.INVISIBLE
        }

        controller.attach()
        gv.setSession(controller.session)
        gvBox.setBackgroundColor(BG)
        gvBox.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        gv.pivotX = 0f
        gv.pivotY = 0f
        gvBox.addView(gv, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        gvBox.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or2, ob ->
            if (r - l != or2 - ol || b - t != ob - ot) gvBox.post { fitPage() }
        }

        grip.apply {
            background = GradientDrawable().apply {
                setColor(BAR)
                cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, radius, radius, radius, radius)
            }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(22))
            contentDescription = "Ubah ukuran"
            setOnTouchListener(resizeListener())
        }

        col.addView(grabBar)
        col.addView(progress)
        col.addView(gvBox)
        col.addView(grip)
        root.addView(col, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        // Lapisan gelap di belakang panel; ketuk untuk menutup panel.
        scrim.apply {
            background = GradientDrawable().apply {
                setColor(Color.argb(110, 0, 0, 0))
                cornerRadius = radius
            }
            visibility = View.GONE
            setOnClickListener { closePanel() }
        }
        root.addView(scrim, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        buildPanel()
        root.addView(
            panelScroll,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT)
                .apply { setMargins(dp(8), dp(32), dp(8), 0) },
        )

        bubble.apply {
            visibility = View.GONE
            contentDescription = "Buka jendela"
            setOnTouchListener(bubbleListener())
        }
        root.addView(bubble, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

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

    /**
     * Mode mobile: halaman diatur selebar [MOBILE_W] dp lalu diperkecil (skala) agar pas di jendela yang lebih sempit,
     * jadi situs memakai tata letak HP biasa, bukan tata letak sempit yang padat. Jendela yang sudah selebar itu atau
     * lebih, dan mode desktop, tidak diskalakan.
     */
    private fun fitPage() {
        if (closed) return
        val w = gvBox.width
        val h = gvBox.height
        if (w <= 0 || h <= 0) return
        val minW = dp(MOBILE_W)
        val scale = if (controller.isDesktop()) 1f else min(1f, w / minW.toFloat())
        val g = gv.layoutParams as FrameLayout.LayoutParams
        val nw = if (scale < 1f) minW else FrameLayout.LayoutParams.MATCH_PARENT
        val nh = if (scale < 1f) (h / scale).toInt() else FrameLayout.LayoutParams.MATCH_PARENT
        if (g.width != nw || g.height != nh) {
            g.width = nw
            g.height = nh
            gv.layoutParams = g
        }
        gv.pivotX = 0f
        gv.pivotY = 0f
        gv.scaleX = scale
        gv.scaleY = scale
    }

    private fun buildPanel() {
        panelScroll.apply {
            visibility = View.GONE
            isVerticalScrollBarEnabled = false
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F2171821"))
                cornerRadius = dpf(18f)
                setStroke(dp(1), Color.argb(46, 255, 255, 255))
            }
        }
        val pc = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(12), dp(10), dp(12))
        }
        panelTitle.apply {
            textSize = 12f
            setTextColor(DIM)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(4), 0, dp(4), 0)
        }
        urlField.apply {
            setSingleLine(true)
            textSize = 13.5f
            setTextColor(TEXT)
            setHintTextColor(Color.argb(120, 234, 247, 255))
            hint = "Cari atau ketik alamat"
            background = GradientDrawable().apply {
                setColor(FIELD)
                cornerRadius = dpf(20f)
                setStroke(dp(1), Color.argb(30, 255, 255, 255))
            }
            setPadding(dp(16), 0, dp(16), 0)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            setSelectAllOnFocus(true)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(42))
                .apply { topMargin = dp(6) }
            setOnEditorActionListener { v, actionId, ev ->
                if (actionId == EditorInfo.IME_ACTION_GO || ev?.keyCode == KeyEvent.KEYCODE_ENTER) {
                    controller.submit(v.text.toString())
                    closePanel()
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
        val opacityHead = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(12) }
            setPadding(dp(4), 0, dp(4), 0)
        }
        val opacityLabel = TextView(ctx).apply {
            text = "Transparansi"
            textSize = 11.5f
            setTextColor(DIM)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        opacityValue.apply {
            textSize = 11.5f
            setTextColor(ACCENT)
        }
        opacityHead.addView(opacityLabel)
        opacityHead.addView(opacityValue)
        slider.apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(32))
            value = (alphaValue - FloatPrefs.MIN_ALPHA) / (1f - FloatPrefs.MIN_ALPHA)
            onChange = { v ->
                alphaValue = FloatPrefs.MIN_ALPHA + v * (1f - FloatPrefs.MIN_ALPHA)
                lp.alpha = alphaValue
                update()
                updateOpacityLabel()
            }
            onDone = { prefs.saveAlpha(slot, alphaValue) }
        }
        updateOpacityLabel()
        val closeBtn = TextView(ctx).apply {
            text = "Tutup jendela"
            textSize = 13.5f
            setTextColor(Color.parseColor("#FF8F8F"))
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = StateListDrawable().apply {
                addState(
                    intArrayOf(android.R.attr.state_pressed),
                    GradientDrawable().apply {
                        setColor(Color.argb(90, 255, 92, 92))
                        cornerRadius = dpf(16f)
                    },
                )
                addState(
                    intArrayOf(),
                    GradientDrawable().apply {
                        setColor(Color.argb(46, 255, 92, 92))
                        cornerRadius = dpf(16f)
                    },
                )
            }
            isClickable = true
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44))
                .apply { topMargin = dp(10) }
            setOnClickListener { host.onClose(this@FloatWindow) }
        }
        val note = TextView(ctx).apply {
            text = "Tab tetap ada di Browsery"
            textSize = 10.5f
            setTextColor(Color.argb(120, 234, 247, 255))
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(6) }
        }
        pc.addView(panelTitle)
        pc.addView(urlField)
        pc.addView(row(cBack, cReload, cDesktop, cTile).also { (it.layoutParams as LinearLayout.LayoutParams).topMargin = dp(10) })
        pc.addView(row(cMax, cLock, cBubble, cDock))
        pc.addView(opacityHead)
        pc.addView(slider)
        pc.addView(closeBtn)
        pc.addView(note)
        panelScroll.addView(pc)
    }

    private fun updateOpacityLabel() {
        opacityValue.text = "${(alphaValue * 100).toInt()}%"
    }

    private fun openPanel() {
        if (panelOpen || minimized || closed) return
        panelOpen = true
        refreshPanel()
        scrim.visibility = View.VISIBLE
        scrim.alpha = 0f
        scrim.animate().alpha(1f).setDuration(140).start()
        panelScroll.visibility = View.VISIBLE
        panelScroll.alpha = 0f
        panelScroll.translationY = -dpf(10f)
        panelScroll.animate().alpha(1f).translationY(0f).setDuration(170).setInterpolator(DecelerateInterpolator()).start()
    }

    private fun closePanel() {
        if (!panelOpen) return
        panelOpen = false
        hideIme()
        urlField.clearFocus()
        scrim.animate().alpha(0f).setDuration(120).withEndAction { if (!panelOpen) scrim.visibility = View.GONE }.start()
        panelScroll.animate().alpha(0f).translationY(-dpf(10f)).setDuration(130)
            .withEndAction { if (!panelOpen) panelScroll.visibility = View.GONE }.start()
    }

    private fun refreshPanel() {
        val st = controller.state
        panelTitle.text = st.title.ifBlank { st.host ?: "Halaman kosong" }
        if (!urlField.hasFocus()) {
            val u = st.displayUrl
            if (urlField.text.toString() != u) urlField.setText(u)
        }
        cBack.view.alpha = if (st.canGoBack) 1f else 0.38f
        cReload.icon.kind = if (st.isLoading) FloatIcon.Kind.STOP else FloatIcon.Kind.RELOAD
        cReload.label.text = if (st.isLoading) "Henti" else "Muat ulang"
        cDesktop.tint(if (controller.isDesktop()) ACCENT else TEXT)
        cMax.icon.kind = if (maximized) FloatIcon.Kind.RESTORE else FloatIcon.Kind.MAX
        cMax.label.text = if (maximized) "Pulihkan" else "Maksimal"
        cLock.icon.kind = if (locked) FloatIcon.Kind.LOCK else FloatIcon.Kind.UNLOCK
        cLock.label.text = if (locked) "Buka kunci" else "Kunci"
        cLock.tint(if (locked) ACCENT else TEXT)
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
                    if (!locked) root.animate().alpha(0.9f).setDuration(100).start()
                }
                MotionEvent.ACTION_MOVE -> if (!locked) {
                    lp.x = (ox + (e.rawX - sx)).toInt().coerceIn(0, maxOf(0, dm.widthPixels - lp.width))
                    lp.y = (oy + (e.rawY - sy)).toInt().coerceIn(0, maxOf(0, dm.heightPixels - lp.height))
                    update()
                    host.onAdjusted()
                }
                MotionEvent.ACTION_UP -> {
                    root.animate().alpha(1f).setDuration(140).start()
                    saveGeometry()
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
                    if (!locked) root.animate().alpha(0.9f).setDuration(100).start()
                }
                MotionEvent.ACTION_MOVE -> if (!locked) {
                    maximized = false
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
                    saveGeometry()
                    v.performClick()
                }
                MotionEvent.ACTION_CANCEL -> root.animate().alpha(1f).setDuration(140).start()
            }
            true
        }
    }

    private fun bubbleListener(): View.OnTouchListener {
        var sx = 0f
        var sy = 0f
        var ox = 0
        var oy = 0
        var moved = false
        val slop = ViewConfiguration.get(ctx).scaledTouchSlop
        return View.OnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    anim?.cancel()
                    sx = e.rawX
                    sy = e.rawY
                    ox = lp.x
                    oy = lp.y
                    moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!moved && (abs(e.rawX - sx) > slop || abs(e.rawY - sy) > slop)) moved = true
                    if (moved) {
                        lp.x = (ox + (e.rawX - sx)).toInt().coerceIn(0, maxOf(0, dm.widthPixels - lp.width))
                        lp.y = (oy + (e.rawY - sy)).toInt().coerceIn(0, maxOf(0, dm.heightPixels - lp.height))
                        update()
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) {
                        animateTo(FloatMath.snapBubble(box(), dm.widthPixels, dm.heightPixels, dp(8), statusBar()), 200)
                    } else {
                        v.performClick()
                        expand()
                    }
                }
            }
            true
        }
    }

    private fun saveGeometry() {
        if (closed || minimized || maximized || preIme != null || locked) return
        prefs.saveBox(slot, box())
    }

    /** Menerapkan perubahan layout jendela paling banyak sekali per frame (menggabungkan banyak sentuhan/animasi). */
    private fun update() {
        if (closed || pendingUpdate) return
        pendingUpdate = true
        Choreographer.getInstance().postFrameCallback {
            pendingUpdate = false
            applyLayout()
        }
    }

    private fun applyLayout() {
        if (closed) return
        fg.cornerRadius = min(dpf(16f), min(lp.width, lp.height) / 2f)
        fg.alpha = if (minimized) 0 else 255
        try {
            wm.updateViewLayout(root, lp)
        } catch (e: IllegalArgumentException) {
            // jendela sudah dilepas
        }
    }

    private fun applyAdaptive() {
        val labels = lp.width >= dp(250)
        allCells.forEach {
            it.label.visibility = if (labels) View.VISIBLE else View.GONE
            (it.view.layoutParams as LinearLayout.LayoutParams).height = if (labels) dp(58) else dp(42)
            it.view.requestLayout()
        }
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
        applyLayout()
        if (!on) {
            hideIme()
            urlField.clearFocus()
            preIme?.let { animateTo(it, 200, instantSize = true) }
            preIme = null
        }
    }

    /** Jendela baru mendapat fokus: arahkan fokus ke halaman agar kolom input di situs langsung memunculkan keyboard. */
    private fun gainedFocus() {
        if (closed) return
        if (!urlField.hasFocus()) gv.requestFocus()
    }

    /**
     * Keyboard muncul: naikkan (dan bila perlu pendekkan) jendela supaya tidak tertutup; kembali setelah keyboard hilang.
     * Ukuran berubah langsung (tanpa animasi) agar halaman tidak menata ulang berkali-kali saat mengetik.
     */
    private fun onIme(visible: Boolean, overlap: Int) {
        if (closed || minimized) return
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
            animateTo(Box(b.x, y, b.w, h), 160, instantSize = true)
        } else if (!visible) {
            preIme?.let { animateTo(it, 200, instantSize = true) }
            preIme = null
        }
    }

    private fun statusBar(): Int {
        val id = ctx.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) ctx.resources.getDimensionPixelSize(id) else dp(24)
    }

    private fun toggleMax() {
        if (locked || minimized) return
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
        host.onAdjusted()
    }

    private fun toggleLock() {
        locked = !locked
        lockBadge.visibility = if (locked) View.VISIBLE else View.GONE
        grip.alpha = if (locked) 0.3f else 1f
        refreshPanel()
    }

    /** Ciutkan jadi gelembung bulat yang menempel ke tepi layar. */
    private fun minimize() {
        if (minimized || closed) return
        closePanel()
        preBubble = if (maximized) restore ?: box() else box()
        maximized = false
        preIme = null
        minimized = true
        setWindowFocusable(false)
        col.visibility = View.GONE
        bubble.visibility = View.VISIBLE
        animateTo(FloatMath.bubbleBox(box(), dm.widthPixels, dm.heightPixels, dp(BUBBLE), dp(8), statusBar()), 240)
    }

    private fun expand() {
        if (!minimized || closed) return
        minimized = false
        bubble.visibility = View.GONE
        col.visibility = View.VISIBLE
        val target = preBubble?.let {
            FloatMath.clampBox(it, dm.widthPixels, dm.heightPixels, dp(MIN_W), dp(MIN_H))
        } ?: Box(dp(16), statusBar() + dp(16), (dm.widthPixels * 0.9f).toInt(), (dm.heightPixels * 0.45f).toInt())
        animateTo(target, 240)
    }

    private fun refresh() {
        val st = controller.state
        progress.visibility = if (st.isLoading && !minimized) View.VISIBLE else View.INVISIBLE
        progress.progress = st.progress
        val d = controller.isDesktop()
        if (d != lastDesktop) {
            lastDesktop = d
            fitPage()
        }
        if (minimized) {
            val letter = (st.host ?: "").removePrefix("www.").firstOrNull()?.uppercaseChar()?.toString() ?: "•"
            bubble.set(letter, st.isLoading, st.progress)
        }
        if (panelOpen) refreshPanel()
    }

    fun box(): Box = Box(lp.x, lp.y, lp.width, lp.height)

    /** Menetapkan posisi/ukuran dengan animasi halus (dipakai susun rapi); jendela keluar dari mode maksimal. */
    fun setBox(b: Box) {
        if (locked || minimized) return
        maximized = false
        preIme = null
        animateTo(FloatMath.clampBox(b, dm.widthPixels, dm.heightPixels, dp(MIN_W), dp(MIN_H)))
    }

    private fun lerp(a: Int, b: Int, t: Float): Int = (a + (b - a) * t).toInt()

    /** [instantSize]: ukuran langsung berubah ke tujuan, hanya posisi yang dianimasikan (menghindari tata ulang halaman tiap frame). */
    private fun animateTo(b: Box, ms: Long = 240, instantSize: Boolean = false) {
        if (closed) return
        anim?.cancel()
        if (instantSize) {
            lp.width = b.w
            lp.height = b.h
        }
        val f = box()
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = ms
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { v ->
                val t = v.animatedValue as Float
                lp.x = lerp(f.x, b.x, t)
                lp.y = lerp(f.y, b.y, t)
                if (!instantSize) {
                    lp.width = lerp(f.w, b.w, t)
                    lp.height = lerp(f.h, b.h, t)
                }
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
        saveGeometry()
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
        const val MIN_W = 220
        const val MIN_H = 150
        private const val MOBILE_W = 412
        private const val BUBBLE = 56
        private val BG = Color.parseColor("#121317")
        private val BAR = Color.parseColor("#1B1C22")
        private val FIELD = Color.parseColor("#262831")
        private val TEXT = Color.parseColor("#EAF7FF")
        private val DIM = Color.argb(170, 234, 247, 255)
        private val ACCENT = Color.parseColor("#7CD4FF")
    }
}

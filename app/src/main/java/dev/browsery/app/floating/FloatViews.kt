package dev.browsery.app.floating

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Ikon vektor sederhana (digambar dengan Canvas) agar tajam di ukuran berapa pun dan tidak memakai emoji. */
internal class FloatIcon(ctx: Context, kind: Kind) : View(ctx) {
    enum class Kind { BACK, RELOAD, STOP, DESKTOP, MAX, RESTORE, TILE, CLOSE, MORE, LOCK, UNLOCK, BUBBLE, DOCK }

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
            Kind.MORE -> {
                p.style = Paint.Style.FILL
                canvas.drawCircle(12f, 5.5f, 1.9f, p)
                canvas.drawCircle(12f, 12f, 1.9f, p)
                canvas.drawCircle(12f, 18.5f, 1.9f, p)
                p.style = Paint.Style.STROKE
            }
            Kind.LOCK -> {
                canvas.drawRoundRect(RectF(6f, 11f, 18f, 20f), 2.2f, 2.2f, p)
                canvas.drawArc(RectF(8.5f, 4f, 15.5f, 13f), 180f, 180f, false, p)
                canvas.drawLine(8.5f, 8.5f, 8.5f, 11f, p)
                canvas.drawLine(15.5f, 8.5f, 15.5f, 11f, p)
            }
            Kind.UNLOCK -> {
                canvas.drawRoundRect(RectF(6f, 11f, 18f, 20f), 2.2f, 2.2f, p)
                canvas.drawArc(RectF(8.5f, 2.5f, 15.5f, 11.5f), 180f, 180f, false, p)
                canvas.drawLine(8.5f, 7f, 8.5f, 11f, p)
            }
            Kind.BUBBLE -> {
                canvas.drawCircle(12f, 12f, 8.2f, p)
                canvas.drawLine(8f, 12f, 16f, 12f, p)
            }
            Kind.DOCK -> {
                canvas.drawLine(10f, 5f, 5f, 5f, p)
                canvas.drawLine(5f, 5f, 5f, 19f, p)
                canvas.drawLine(5f, 19f, 19f, 19f, p)
                canvas.drawLine(19f, 19f, 19f, 14f, p)
                canvas.drawLine(11f, 13f, 20f, 4f, p)
                canvas.drawLine(14f, 4f, 20f, 4f, p)
                canvas.drawLine(20f, 4f, 20f, 10f, p)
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
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.6f * d
        val x = w - 8 * d
        val y = h - 5 * d
        canvas.drawLine(x, y - 9 * d, x - 9 * d, y, p)
        canvas.drawLine(x, y - 4.5f * d, x - 4.5f * d, y, p)
    }
}

/** Pil kecil di tengah bilah geser. */
internal class FloatPill(ctx: Context) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(110, 234, 247, 255) }

    override fun onDraw(canvas: Canvas) {
        val d = resources.displayMetrics.density
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.drawRoundRect(RectF(w / 2 - 20 * d, h / 2 - 2 * d, w / 2 + 20 * d, h / 2 + 2 * d), 2 * d, 2 * d, p)
    }
}

/** Gelembung bulat saat jendela diciutkan: huruf pertama situs + cincin kemajuan muat. */
internal class FloatBubble(ctx: Context) : View(ctx) {
    private var letter = "•"
    private var loading = false
    private var progress = 0
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1B1C22") }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.argb(60, 255, 255, 255)
    }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#7CD4FF")
    }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#EAF7FF")
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }

    fun set(l: String, isLoading: Boolean, p: Int) {
        if (l != letter || isLoading != loading || p != progress) {
            letter = l
            loading = isLoading
            progress = p
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val d = resources.displayMetrics.density
        val cx = width / 2f
        val cy = height / 2f
        val sw = 2.2f * d
        val r = min(width, height) / 2f - sw
        if (r <= 0f) return
        canvas.drawCircle(cx, cy, r, fill)
        ring.strokeWidth = sw
        canvas.drawCircle(cx, cy, r, ring)
        if (loading) {
            arc.strokeWidth = sw
            canvas.drawArc(RectF(cx - r, cy - r, cx + r, cy + r), -90f, 360f * progress.coerceIn(4, 100) / 100f, false, arc)
        }
        txt.textSize = r * 0.95f
        val fm = txt.fontMetrics
        canvas.drawText(letter, cx, cy - (fm.ascent + fm.descent) / 2f, txt)
    }
}

/** Slider transparansi bergaya kustom (trek tipis + pegangan bulat). Nilai 0..1. */
internal class FloatSlider(ctx: Context) : View(ctx) {
    var value = 1f
        set(v) {
            field = v.coerceIn(0f, 1f)
            invalidate()
        }
    var onChange: ((Float) -> Unit)? = null
    var onDone: (() -> Unit)? = null
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(60, 255, 255, 255) }
    private val fillP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#7CD4FF") }
    private val thumb = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }

    private fun pad(): Float = 12 * resources.displayMetrics.density

    override fun onDraw(canvas: Canvas) {
        val d = resources.displayMetrics.density
        val pad = pad()
        val cy = height / 2f
        val x0 = pad
        val x1 = width - pad
        val x = x0 + (x1 - x0) * value
        canvas.drawRoundRect(RectF(x0, cy - 2 * d, x1, cy + 2 * d), 2 * d, 2 * d, track)
        canvas.drawRoundRect(RectF(x0, cy - 2 * d, x, cy + 2 * d), 2 * d, 2 * d, fillP)
        canvas.drawCircle(x, cy, 8 * d, thumb)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val pad = pad()
                val span = (width - 2 * pad).coerceAtLeast(1f)
                value = (e.x - pad) / span
                onChange?.invoke(value)
            }
            MotionEvent.ACTION_UP -> {
                onDone?.invoke()
                performClick()
            }
            MotionEvent.ACTION_CANCEL -> onDone?.invoke()
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()
}

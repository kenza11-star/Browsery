package dev.browsery.app.floating

import android.content.Context

/** Posisi/ukuran dan transparansi terakhir tiap slot jendela mengambang (0..3), disimpan lokal di perangkat. */
class FloatPrefs(ctx: Context) {
    private val p = ctx.getSharedPreferences("float_windows", Context.MODE_PRIVATE)

    fun box(slot: Int): Box? {
        if (!p.contains("w$slot")) return null
        return Box(p.getInt("x$slot", 0), p.getInt("y$slot", 0), p.getInt("w$slot", 0), p.getInt("h$slot", 0))
            .takeIf { it.w > 0 && it.h > 0 }
    }

    fun saveBox(slot: Int, b: Box) {
        p.edit().putInt("x$slot", b.x).putInt("y$slot", b.y).putInt("w$slot", b.w).putInt("h$slot", b.h).apply()
    }

    fun alpha(slot: Int): Float = p.getFloat("a$slot", 1f).coerceIn(MIN_ALPHA, 1f)

    fun saveAlpha(slot: Int, a: Float) {
        p.edit().putFloat("a$slot", a.coerceIn(MIN_ALPHA, 1f)).apply()
    }

    companion object {
        const val MIN_ALPHA = 0.3f
    }
}

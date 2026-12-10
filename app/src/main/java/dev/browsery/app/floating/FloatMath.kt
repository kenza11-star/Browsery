package dev.browsery.app.floating

/** Kotak jendela dalam piksel layar. */
data class Box(val x: Int, val y: Int, val w: Int, val h: Int)

/** Perhitungan tata letak jendela mengambang (murni, tanpa Android agar teruji). Satu jendela = satu tab. */
object FloatMath {
    const val MAX_WINDOWS = 4

    /** Memastikan kotak berada di dalam layar dan tidak lebih kecil dari ukuran minimum (selama layar cukup). */
    fun clampBox(b: Box, sw: Int, sh: Int, minW: Int, minH: Int): Box {
        val w = b.w.coerceIn(minOf(minW, sw), sw)
        val h = b.h.coerceIn(minOf(minH, sh), sh)
        return Box(b.x.coerceIn(0, sw - w), b.y.coerceIn(0, sh - h), w, h)
    }

    /**
     * Menyusun [n] jendela agar memenuhi layar tanpa tumpang tindih. 1 = penuh; 2 = atas/bawah (potret) atau kiri/kanan
     * (lanskap); 3-4 = kisi 2 kolom, jendela ganjil terakhir selebar layar. [top] = tinggi bilah status.
     */
    fun tile(n: Int, sw: Int, sh: Int, gap: Int, top: Int): List<Box> {
        if (n <= 0) return emptyList()
        val ax = gap
        val ay = top + gap
        val aw = sw - 2 * gap
        val ah = sh - top - 2 * gap
        if (n == 1) return listOf(Box(ax, ay, aw, ah))
        if (n == 2) {
            return if (sh >= sw) {
                val h = (ah - gap) / 2
                listOf(Box(ax, ay, aw, h), Box(ax, ay + h + gap, aw, ah - h - gap))
            } else {
                val w = (aw - gap) / 2
                listOf(Box(ax, ay, w, ah), Box(ax + w + gap, ay, aw - w - gap, ah))
            }
        }
        val rows = (n + 1) / 2
        val cw = (aw - gap) / 2
        val ch = (ah - gap * (rows - 1)) / rows
        val out = ArrayList<Box>()
        for (i in 0 until n) {
            val r = i / 2
            val c = i % 2
            val y = ay + r * (ch + gap)
            val last = i == n - 1 && n % 2 == 1
            if (last) {
                out.add(Box(ax, y, aw, ch))
            } else {
                out.add(Box(ax + c * (cw + gap), y, if (c == 0) cw else aw - cw - gap, ch))
            }
        }
        return out
    }

    /** Posisi awal berjenjang untuk jendela ke-[index]: 90% lebar, separuh tinggi. */
    fun cascade(index: Int, sw: Int, sh: Int, top: Int, step: Int): Box {
        val w = (sw * 0.9f).toInt()
        val h = ((sh - top) * 0.5f).toInt()
        val x = ((sw - w) / 2 + index * step).coerceAtMost(sw - w)
        val y = (top + step + index * step).coerceAtMost(sh - h)
        return Box(x, y, w, h)
    }

    /** Gelembung (jendela diciutkan) berukuran [size], menempel ke tepi kiri/kanan terdekat dari titik tengah [from]. */
    fun bubbleBox(from: Box, sw: Int, sh: Int, size: Int, margin: Int, top: Int): Box {
        val cx = from.x + from.w / 2
        val x = if (cx < sw / 2) margin else sw - size - margin
        val y = from.y.coerceIn(top, maxOf(top, sh - size - margin))
        return Box(x, y, size, size)
    }

    /** Menempelkan gelembung [b] ke tepi terdekat setelah digeser. */
    fun snapBubble(b: Box, sw: Int, sh: Int, margin: Int, top: Int): Box = bubbleBox(b, sw, sh, b.w, margin, top)
}

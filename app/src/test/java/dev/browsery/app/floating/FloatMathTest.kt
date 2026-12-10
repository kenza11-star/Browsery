package dev.browsery.app.floating

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatMathTest {
    private fun inside(b: Box, sw: Int, sh: Int) = b.x >= 0 && b.y >= 0 && b.x + b.w <= sw && b.y + b.h <= sh && b.w > 0 && b.h > 0

    private fun overlap(a: Box, b: Box) =
        a.x < b.x + b.w && b.x < a.x + a.w && a.y < b.y + b.h && b.y < a.y + a.h

    @Test fun tileFillsScreenWithoutOverlapForOneToFour() {
        for ((sw, sh) in listOf(1080 to 2400, 2400 to 1080)) {
            for (n in 1..4) {
                val t = FloatMath.tile(n, sw, sh, 8, 80)
                assertEquals(n, t.size)
                t.forEach { assertTrue("n=$n $it", inside(it, sw, sh)) }
                for (i in t.indices) for (j in i + 1 until t.size) assertTrue("n=$n $i/$j", !overlap(t[i], t[j]))
            }
        }
    }

    @Test fun tileSingleUsesWholeArea() {
        val t = FloatMath.tile(1, 1000, 2000, 10, 100)
        assertEquals(Box(10, 110, 980, 1880), t[0])
    }

    @Test fun tileThreeLastSpansFullWidth() {
        val t = FloatMath.tile(3, 1000, 2000, 10, 100)
        assertEquals(980, t[2].w)
        assertTrue(t[0].w < 980)
    }

    @Test fun clampKeepsBoxOnScreenAndAboveMinimum() {
        val b = FloatMath.clampBox(Box(-50, 5000, 20, 20), 1080, 2400, 300, 200)
        assertEquals(300, b.w)
        assertEquals(200, b.h)
        assertEquals(0, b.x)
        assertEquals(2200, b.y)
    }

    @Test fun cascadeStaysInsideScreen() {
        for (i in 0 until FloatMath.MAX_WINDOWS) {
            assertTrue(inside(FloatMath.cascade(i, 1080, 2400, 80, 60), 1080, 2400))
        }
    }

    @Test fun bubbleSticksToNearestEdgeAndStaysOnScreen() {
        val left = FloatMath.bubbleBox(Box(100, 500, 400, 600), 1080, 2400, 160, 24, 80)
        assertEquals(24, left.x)
        assertEquals(160, left.w)
        val right = FloatMath.bubbleBox(Box(600, 500, 400, 600), 1080, 2400, 160, 24, 80)
        assertEquals(1080 - 160 - 24, right.x)
        val low = FloatMath.bubbleBox(Box(0, 2350, 300, 300), 1080, 2400, 160, 24, 80)
        assertTrue(inside(low, 1080, 2400))
        val high = FloatMath.bubbleBox(Box(0, -40, 300, 300), 1080, 2400, 160, 24, 80)
        assertEquals(80, high.y)
    }

    @Test fun snapBubbleKeepsSize() {
        val s = FloatMath.snapBubble(Box(500, 900, 160, 160), 1080, 2400, 24, 80)
        assertEquals(160, s.w)
        assertEquals(160, s.h)
        assertTrue(inside(s, 1080, 2400))
    }
}

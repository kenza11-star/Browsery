package dev.browsery.app.otp

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class QrDecodeTest {
    private val uri = "otpauth://totp/Example:alice@example.com?secret=JBSWY3DPEHPK3PXP&issuer=Example"

    private fun render(text: String, scale: Int, invert: Boolean): Triple<IntArray, Int, Int> {
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0)
        val quiet = 4
        val w = (m.width + quiet * 2) * scale
        val h = (m.height + quiet * 2) * scale
        val px = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val mx = x / scale - quiet
            val my = y / scale - quiet
            val dark = mx in 0 until m.width && my in 0 until m.height && m.get(mx, my)
            val black = if (invert) !dark else dark
            px[y * w + x] = if (black) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        }
        return Triple(px, w, h)
    }

    @Test
    fun decodesRenderedQrAndParsesAsEntry() {
        val (px, w, h) = render(uri, 6, false)
        val text = QrDecode.fromArgb(px, w, h)
        assertEquals(uri, text)
        assertNotNull(OtpUri.parse(text!!))
    }

    @Test
    fun decodesInvertedQr() {
        val (px, w, h) = render(uri, 6, true)
        assertEquals(uri, QrDecode.fromArgb(px, w, h))
    }

    @Test
    fun decodesFromYPlaneWithStride() {
        val (px, w, h) = render(uri, 5, false)
        val stride = w + 16
        val y = ByteArray(stride * h)
        for (r in 0 until h) for (c in 0 until w) y[r * stride + c] = if (px[r * w + c] == 0xFF000000.toInt()) 0 else 255.toByte()
        assertEquals(uri, QrDecode.fromYPlane(y, stride, w, h))
    }

    @Test
    fun blankImageGivesNull() {
        assertNull(QrDecode.fromArgb(IntArray(100 * 100) { 0xFFFFFFFF.toInt() }, 100, 100))
    }
}

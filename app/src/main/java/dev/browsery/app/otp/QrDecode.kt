package dev.browsery.app.otp

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer

/** Pembaca QR (ZXing core, berjalan sepenuhnya di perangkat; tidak ada data yang dikirim). */
object QrDecode {
    private fun reader(hard: Boolean): MultiFormatReader {
        val r = MultiFormatReader()
        val hints = HashMap<DecodeHintType, Any>()
        hints[DecodeHintType.POSSIBLE_FORMATS] = listOf(BarcodeFormat.QR_CODE)
        if (hard) hints[DecodeHintType.TRY_HARDER] = true
        r.setHints(hints)
        return r
    }

    private fun decode(src: LuminanceSource, hard: Boolean): String? = try {
        reader(hard).decodeWithState(BinaryBitmap(HybridBinarizer(src))).text
    } catch (e: Exception) {
        null
    }

    /** Piksel ARGB (mis. dari Bitmap.getPixels). Mencoba normal lalu terbalik (QR terang di latar gelap). */
    fun fromArgb(pixels: IntArray, width: Int, height: Int): String? {
        val src = RGBLuminanceSource(width, height, pixels)
        return decode(src, true) ?: decode(src.invert(), true)
    }

    /** Bidang Y dari frame kamera YUV_420_888. [rowStride] boleh lebih besar dari [width]. */
    fun fromYPlane(y: ByteArray, rowStride: Int, width: Int, height: Int): String? {
        if (y.size < rowStride * (height - 1) + width) return null
        return decode(PlanarYUVLuminanceSource(y, rowStride, height, 0, 0, width, height, false), false)
    }
}

package io.lldab.ossuary.ui.trades

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.random.Random

class QrReaderTest {
    private val stride = 700
    private val width = 640
    private val height = 480

    /** A camera frame's brightness plane (its rows longer than the picture) with [text]'s code in the middle. */
    private fun frame(text: String, dark: Byte = 20, light: Byte = -20): ByteArray {
        val code = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 400, 400)
        return ByteArray(stride * height) { i ->
            val x = i % stride - 120
            val y = i / stride - 40
            if (x in 0 until 400 && y in 0 until 400 && code.get(x, y)) dark else light
        }
    }

    @Test fun readsACodeFromAFrame() {
        val text = "HTTPS://CARDS.EXAMPLE.COM/#L1/412/1.DSK.407.F.NM.EN"
        assertEquals(text, readQr(frame(text), width, height, stride))
    }

    @Test fun aFrameWithoutACodeIsNothing() {
        assertNull(readQr(ByteArray(stride * height), width, height, stride))
        assertNull(readQr(Random(1).nextBytes(stride * height), width, height, stride))
    }

    @Test fun aShortLastRowIsFine() {
        // Android may leave the padding off the last row of a plane
        val full = frame("#L1/1/1.DSK.407.F.NM.EN")
        assertEquals("#L1/1/1.DSK.407.F.NM.EN", readQr(full.copyOf(stride * (height - 1) + width), width, height, stride))
    }
}

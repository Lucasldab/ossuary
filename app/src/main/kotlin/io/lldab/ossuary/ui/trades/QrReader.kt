package io.lldab.ossuary.ui.trades

import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader

private val HINTS = mapOf(DecodeHintType.TRY_HARDER to true)

/** The text of the QR code in a frame's brightness plane ([stride] bytes a row), or null. Read on the phone, by ZXing. */
fun readQr(luma: ByteArray, width: Int, height: Int, stride: Int): String? = try {
    val source = PlanarYUVLuminanceSource(luma, stride, height, 0, 0, width, height, false)
    QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source)), HINTS).text
} catch (e: Exception) {
    null   // no code in this frame, or one damaged beyond reading: the next frame tries again
}

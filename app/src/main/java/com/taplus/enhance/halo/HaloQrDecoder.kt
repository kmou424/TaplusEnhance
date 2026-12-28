// Adapted from HyperHalo's QrCodeDecoder (GPL-3.0). See NOTICE.md.
package com.taplus.enhance.halo

import android.graphics.Bitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer

internal object HaloQrDecoder {
    fun decode(bitmap: Bitmap): String? {
        val scale = 1600f / maxOf(bitmap.width, bitmap.height)
        val working = if (scale >= 1f) bitmap else Bitmap.createScaledBitmap(bitmap,
            (bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1), true)
        try {
            val w = working.width
            val h = working.height
            val pixels = IntArray(w * h)
            working.getPixels(pixels, 0, w, 0, 0, w, h)
            val source = RGBLuminanceSource(w, h, pixels)
            val reader = MultiFormatReader().apply {
                setHints(mapOf(
                    DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                    DecodeHintType.TRY_HARDER to true,
                    DecodeHintType.ALSO_INVERTED to true,
                    DecodeHintType.CHARACTER_SET to "UTF-8"
                ))
            }
            for (binarizer in listOf(HybridBinarizer(source), GlobalHistogramBinarizer(source))) {
                try {
                    reader.decodeWithState(BinaryBitmap(binarizer)).text?.takeIf { it.isNotBlank() }?.let { return it }
                } catch (_: NotFoundException) {
                    reader.reset()
                }
            }
            return null
        } finally {
            if (working !== bitmap) working.recycle()
        }
    }
}

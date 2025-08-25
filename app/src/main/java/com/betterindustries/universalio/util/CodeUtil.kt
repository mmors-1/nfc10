package com.betterindustries.universalio.util

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.util.*

object CodeUtil {
    /**
     * Generate QR code bitmap
     * @param content Content to encode in QR code
     * @param width Width of the QR code
     * @param height Height of the QR code
     * @param logo Logo to place in the center (can be null)
     * @return QR code bitmap or null if generation fails
     */
    fun createQRImage(content: String, width: Int, height: Int, logo: Bitmap?): Bitmap? {
        return try {
            val hints = EnumMap<EncodeHintType, Any>(EncodeHintType::class.java).apply {
                put(EncodeHintType.CHARACTER_SET, "UTF-8")
                put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.H)
                put(EncodeHintType.MARGIN, 1)
            }

            val bitMatrix = QRCodeWriter().encode(
                content,
                BarcodeFormat.QR_CODE,
                width,
                height,
                hints
            )

            val pixels = IntArray(width * height)
            for (y in 0 until height) {
                for (x in 0 until width) {
                    pixels[y * width + x] = if (bitMatrix[x, y]) Color.BLACK else Color.WHITE
                }
            }

            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bitmap.setPixels(pixels, 0, width, 0, 0, width, height)

            // Add logo if provided
            logo?.let {
                addLogoToQRCode(bitmap, it)
            }

            bitmap
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun addLogoToQRCode(qrBitmap: Bitmap, logoBitmap: Bitmap) {
        val logoSize = qrBitmap.width / 5 // Logo size is 1/5th of QR code
        val logoX = (qrBitmap.width - logoSize) / 2
        val logoY = (qrBitmap.height - logoSize) / 2

        // Scale logo to fit
        val scaledLogo = Bitmap.createScaledBitmap(logoBitmap, logoSize, logoSize, false)

        // Create canvas and draw
        val canvas = android.graphics.Canvas(qrBitmap)
        canvas.drawBitmap(
            scaledLogo,
            logoX.toFloat(),
            logoY.toFloat(),
            android.graphics.Paint()
        )
    }
}

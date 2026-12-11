package com.example.myapplication.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import com.example.myapplication.data.entity.CompanySettings
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.io.File
import java.net.URLEncoder
import java.util.Locale

object UpiQrHelper {

    fun buildUpiPaymentUri(
        upiId: String,
        payeeName: String,
        amount: Double? = null,
        note: String? = null
    ): String {
        val cleanId = upiId.trim()
        val cleanName = payeeName.trim().ifBlank { "SAI INFOTECH" }
        val params = mutableListOf(
            "pa=${encode(cleanId)}",
            "pn=${encode(cleanName)}",
            "cu=INR"
        )
        if (amount != null && amount > 0.0) {
            params.add("am=${String.format(Locale.US, "%.2f", amount)}")
        }
        if (!note.isNullOrBlank()) {
            params.add("tn=${encode(note.trim())}")
        }
        return "upi://pay?${params.joinToString("&")}"
    }

    fun hasUploadedQr(settings: CompanySettings?): Boolean {
        val path = settings?.upiQrPath?.trim().orEmpty()
        return path.isNotBlank() && File(path).exists()
    }

    fun hasUpiDisplayContent(settings: CompanySettings?): Boolean {
        if (settings == null || !settings.upiEnabled) return false
        return settings.upiId.isNotBlank() || hasUploadedQr(settings)
    }

    fun resolvePayeeName(settings: CompanySettings?): String {
        return settings?.upiName?.trim()?.ifBlank {
            settings.businessName.trim().ifBlank { "SAI INFOTECH" }
        } ?: "SAI INFOTECH"
    }

    /**
     * Resolves the UPI QR bitmap for printing/display:
     * 1. Uses the user's uploaded UPI QR code image if present.
     * 2. Otherwise auto-generates a crisp scannable UPI QR bitmap from the configured UPI ID.
     */
    fun resolveUpiQrBitmap(
        settings: CompanySettings?,
        amount: Double? = null,
        note: String? = null,
        sizePx: Int = 360
    ): Bitmap? {
        if (settings == null || !settings.upiEnabled) return null

        val uploadedPath = settings.upiQrPath?.trim().orEmpty()
        if (uploadedPath.isNotBlank()) {
            val file = File(uploadedPath)
            if (file.exists()) {
                val decoded = BitmapFactory.decodeFile(file.absolutePath)
                if (decoded != null) return decoded
            }
        }

        val cleanUpiId = settings.upiId.trim()
        if (cleanUpiId.isBlank()) return null

        val uri = buildUpiPaymentUri(
            upiId = cleanUpiId,
            payeeName = resolvePayeeName(settings),
            amount = amount,
            note = note
        )
        return generateQrBitmap(uri, sizePx)
    }

    fun generateQrBitmap(content: String, sizePx: Int = 360): Bitmap? {
        if (content.isBlank() || sizePx <= 0) return null
        return try {
            val hints = mapOf(
                EncodeHintType.MARGIN to 1,
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                EncodeHintType.CHARACTER_SET to "UTF-8"
            )
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val width = matrix.width
            val height = matrix.height
            val pixels = IntArray(width * height)
            for (y in 0 until height) {
                val offset = y * width
                for (x in 0 until width) {
                    pixels[offset + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
                }
            }
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, width, 0, 0, width, height)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun encode(value: String): String {
        return URLEncoder.encode(value, "UTF-8").replace("+", "%20")
    }
}

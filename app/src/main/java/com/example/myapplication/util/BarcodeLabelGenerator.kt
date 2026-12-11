package com.example.myapplication.util

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import com.example.myapplication.data.entity.Product
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.oned.Code128Writer
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil

enum class ThermalBarcodeProtocol(val title: String, val subtitle: String) {
    ESC_POS("ESC/POS", "Receipt Roll"),
    CPCL("CPCL", "Seznik Label"),
    TSPL("TSPL", "Label Mode")
}

data class StickerLabelSize(
    val id: String,
    val label: String,
    val widthMm: Int,
    val heightMm: Int,
    val gapMm: Int = 2
) {
    /**
     * Seznik 632-L58P (203 DPI, 58mm roll) has a 48mm = 384-dot printable head.
     * Width in dots is clamped to 384 and rounded down to a multiple of 8 (byte boundary).
     */
    val widthDots203Dpi: Int
        get() = ((widthMm * 8).coerceIn(160, 384) / 8) * 8

    val heightDots203Dpi: Int
        get() = (heightMm * 8).coerceIn(120, 640)
}

data class BarcodeLabelSpec(
    val productName: String,
    val barcodeValue: String,
    val sellingPrice: Double,
    val unit: String = "PCS",
    val hsn: String = "",
    val copies: Int = 1
)

object BarcodeLabelGenerator {

    val STICKER_SIZE_PRESETS: List<StickerLabelSize> = listOf(
        StickerLabelSize("50x25", "50×25 mm", 50, 25, 2),
        StickerLabelSize("50x30", "50×30 mm", 50, 30, 2),
        StickerLabelSize("40x25", "40×25 mm", 40, 25, 2),
        StickerLabelSize("38x25", "38×25 mm", 38, 25, 2),
        StickerLabelSize("50x38", "50×38 mm", 50, 38, 2),
        StickerLabelSize("58x40", "58×40 mm", 58, 40, 2)
    )

    val DEFAULT_STICKER_SIZE: StickerLabelSize = STICKER_SIZE_PRESETS.first()

    fun findStickerSizeById(id: String?): StickerLabelSize {
        return STICKER_SIZE_PRESETS.firstOrNull { it.id.equals(id, ignoreCase = true) }
            ?: DEFAULT_STICKER_SIZE
    }

    private val inrFormat: NumberFormat
        get() = NumberFormat.getNumberInstance(Locale.Builder().setLanguage("en").setRegion("IN").build()).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }

    /**
     * Returns the product's existing barcode if present, or generates a deterministic,
     * short, scanner-friendly CODE_128 barcode (e.g. SI000042) suitable for 50mm thermal labels.
     */
    fun resolveOrGenerateBarcode(product: Product): String {
        val existing = product.barcode?.trim().orEmpty()
        if (existing.isNotBlank()) return sanitizeBarcodeForCode128(existing)
        val numericPart = if (product.id > 0L) {
            product.id % 1_000_000L
        } else {
            (abs(product.name.trim().lowercase(Locale.US).hashCode()) % 900_000) + 100_000L
        }
        return String.format(Locale.US, "SI%06d", numericPart)
    }

    /**
     * Generates a fresh unique CODE_128 barcode string when the user taps "Regenerate".
     */
    fun generateFreshBarcode(productId: Long = 0L): String {
        val timePart = (System.currentTimeMillis() / 100L) % 100_000L
        val idPart = if (productId > 0L) productId % 100L else (System.nanoTime() and 0x7FL) % 100L
        return String.format(Locale.US, "SI%02d%05d", idPart, timePart)
    }

    /**
     * Ensures the barcode value contains only valid printable ASCII characters for CODE_128.
     */
    fun sanitizeBarcodeForCode128(raw: String): String {
        val cleaned = raw.trim()
            .filter { it.code in 32..126 }
            .take(32)
        return if (cleaned.isNotBlank()) cleaned else generateFreshBarcode()
    }

    /**
     * Generates a crisp black-and-white CODE_128 barcode bitmap using ZXing.
     */
    fun generateBarcodeBitmap(
        code: String,
        widthPx: Int = 520,
        heightPx: Int = 140
    ): Bitmap? {
        val safeCode = sanitizeBarcodeForCode128(code)
        if (widthPx <= 0 || heightPx <= 0) return null
        return try {
            val hints = mapOf(EncodeHintType.MARGIN to 2)
            val matrix = Code128Writer().encode(safeCode, BarcodeFormat.CODE_128, widthPx, heightPx, hints)
            val w = matrix.width
            val h = matrix.height
            val pixels = IntArray(w * h)
            for (y in 0 until h) {
                val offset = y * w
                for (x in 0 until w) {
                    pixels[offset + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
                }
            }
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, w, 0, 0, w, h)
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Renders a crisp 203 DPI monochrome-ready barcode sticker bitmap sized for 50mm / 58mm / 80mm
     * thermal printers. Bars are drawn with nearest-neighbor scaling (no anti-aliasing/blur).
     */
    fun renderThermalLabelBitmap(
        spec: BarcodeLabelSpec,
        businessName: String,
        paperWidthPx: Int = 360,
        includePrice: Boolean = true,
        includeBusinessName: Boolean = true,
        drawCutLine: Boolean = true
    ): Bitmap {
        val isCompact = paperWidthPx <= 384
        val padX = if (isCompact) 14f else 22f
        val contentWidth = (paperWidthPx - padX * 2f).coerceAtLeast(180f)

        val shopPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = if (isCompact) 17f else 21f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val namePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = if (isCompact) 20f else 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val codePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = if (isCompact) 18f else 22f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val pricePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = if (isCompact) 21f else 26f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            strokeWidth = 1.6f
            style = Paint.Style.STROKE
            pathEffect = DashPathEffect(floatArrayOf(8f, 6f), 0f)
        }
        val crispBitmapPaint = Paint().apply {
            isFilterBitmap = false
            isAntiAlias = false
            isDither = false
        }

        val nameLines = wrapText(spec.productName.ifBlank { "Product" }, namePaint, contentWidth).take(2)
        val barcodeHeightPx = if (isCompact) 92 else 112
        val barcodeTargetWidthPx = (contentWidth - 8f).toInt().coerceAtLeast(180)
        val safeCode = sanitizeBarcodeForCode128(spec.barcodeValue)
        val barcodeBitmap = generateBarcodeBitmap(safeCode, barcodeTargetWidthPx, barcodeHeightPx)

        var totalHeight = 18f
        if (includeBusinessName && businessName.isNotBlank()) {
            totalHeight += shopPaint.textSize + 8f
        }
        totalHeight += nameLines.size * (namePaint.textSize + 5f) + 8f
        totalHeight += barcodeHeightPx + 6f
        totalHeight += codePaint.textSize + 8f
        if (includePrice && spec.sellingPrice > 0.0) {
            totalHeight += pricePaint.textSize + 10f
        }
        totalHeight += if (drawCutLine) 26f else 14f

        val heightPx = ceil(totalHeight).toInt().coerceAtLeast(160)
        val output = createBitmap(paperWidthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawColor(Color.WHITE)

        val centerX = paperWidthPx / 2f
        var y = 16f

        if (includeBusinessName && businessName.isNotBlank()) {
            y += shopPaint.textSize
            canvas.drawText(businessName.trim().uppercase(Locale.US), centerX, y, shopPaint)
            y += 8f
        }

        nameLines.forEach { line ->
            y += namePaint.textSize
            canvas.drawText(line, centerX, y, namePaint)
            y += 5f
        }

        y += 6f
        if (barcodeBitmap != null) {
            val drawW = minOf(barcodeBitmap.width.toFloat(), contentWidth)
            val left = (paperWidthPx - drawW) / 2f
            canvas.drawBitmap(
                barcodeBitmap,
                null,
                RectF(left, y, left + drawW, y + barcodeHeightPx),
                crispBitmapPaint
            )
            barcodeBitmap.recycle()
        }
        y += barcodeHeightPx + 6f

        y += codePaint.textSize
        canvas.drawText(safeCode, centerX, y, codePaint)
        y += 8f

        if (includePrice && spec.sellingPrice > 0.0) {
            y += pricePaint.textSize
            val priceStr = "MRP: Rs.${inrFormat.format(spec.sellingPrice)}"
            canvas.drawText(priceStr, centerX, y, pricePaint)
            y += 10f
        }

        if (drawCutLine) {
            y += 10f
            canvas.drawLine(padX, y, paperWidthPx - padX, y, dashPaint)
        }

        return output
    }

    /**
     * Renders a fixed-size 203 DPI die-cut sticker label bitmap (e.g., 50x25mm = 384x200 dots)
     * for CPCL and TSPL label mode on 2-in-1 thermal printers such as the Seznik 632-L58P.
     * Guarantees crisp non-dithered barcode bars and clean margins so nothing clips across gaps.
     */
    fun renderFixedStickerBitmap(
        spec: BarcodeLabelSpec,
        businessName: String,
        widthPx: Int = 384,
        heightPx: Int = 200,
        includePrice: Boolean = true,
        includeBusinessName: Boolean = true
    ): Bitmap {
        val safeW = ((widthPx.coerceIn(160, 576)) / 8) * 8
        val safeH = heightPx.coerceIn(120, 640)
        val output = createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawColor(Color.WHITE)

        val isShort = safeH <= 210
        val padX = if (safeW <= 320) 10f else 14f
        val padY = if (isShort) 6f else 10f
        val contentWidth = (safeW - padX * 2f).coerceAtLeast(120f)
        val centerX = safeW / 2f

        val shopPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = if (isShort) 14f else 17f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val namePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = if (isShort) 17f else 20f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val codePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = if (isShort) 15f else 18f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val pricePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = if (isShort) 17f else 21f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val crispBitmapPaint = Paint().apply {
            isFilterBitmap = false
            isAntiAlias = false
            isDither = false
        }

        val cleanShop = businessName.trim().ifBlank { "SAI INFOTECH" }.uppercase(Locale.US)
        val showShop = includeBusinessName && cleanShop.isNotBlank()
        val showPrice = includePrice && spec.sellingPrice > 0.0
        val maxNameLines = if (safeH >= 240) 2 else 1
        val nameLines = if (maxNameLines == 1) {
            listOf(ellipsize(spec.productName.ifBlank { "Product" }, namePaint, contentWidth))
        } else {
            wrapText(spec.productName.ifBlank { "Product" }, namePaint, contentWidth).take(2)
        }

        val topBlockH = (if (showShop) shopPaint.textSize + 4f else 0f) +
            nameLines.size * (namePaint.textSize + 3f) + 6f
        val bottomBlockH = codePaint.textSize + 4f +
            (if (showPrice) pricePaint.textSize + 6f else 0f)
        val availableBarH = (safeH - padY * 2f - topBlockH - bottomBlockH).toInt().coerceIn(48, 128)
        val barcodeTargetW = (contentWidth - 8f).toInt().coerceAtLeast(120)
        val safeCode = sanitizeBarcodeForCode128(spec.barcodeValue)
        val barcodeBitmap = generateBarcodeBitmap(safeCode, barcodeTargetW, availableBarH)

        var y = padY
        if (showShop) {
            y += shopPaint.textSize
            canvas.drawText(ellipsize(cleanShop, shopPaint, contentWidth), centerX, y, shopPaint)
            y += 4f
        }

        nameLines.forEach { line ->
            y += namePaint.textSize
            canvas.drawText(line, centerX, y, namePaint)
            y += 3f
        }
        y += 4f

        if (barcodeBitmap != null) {
            val drawW = minOf(barcodeBitmap.width.toFloat(), contentWidth)
            val left = (safeW - drawW) / 2f
            canvas.drawBitmap(
                barcodeBitmap,
                null,
                RectF(left, y, left + drawW, y + availableBarH),
                crispBitmapPaint
            )
            barcodeBitmap.recycle()
        }
        y += availableBarH + 3f

        y += codePaint.textSize
        canvas.drawText(safeCode, centerX, y, codePaint)

        if (showPrice) {
            y += pricePaint.textSize + 4f
            canvas.drawText("MRP: Rs.${inrFormat.format(spec.sellingPrice)}", centerX, y, pricePaint)
        }

        return output
    }

    /**
     * Generates a ready-to-save/share/print PDF containing barcode labels.
     * Supports A4 (3x8 grid), A5 (2x6 grid), and 50MM / 58MM / 80MM thermal roll formats.
     */
    fun generateBarcodePdf(
        context: Context,
        specs: List<BarcodeLabelSpec>,
        businessName: String,
        paperSize: String = "A4",
        includePrice: Boolean = true,
        includeBusinessName: Boolean = true
    ): File {
        val expanded = mutableListOf<BarcodeLabelSpec>()
        specs.forEach { spec ->
            val count = spec.copies.coerceIn(1, 500)
            val normalized = spec.copy(
                barcodeValue = sanitizeBarcodeForCode128(spec.barcodeValue),
                copies = 1
            )
            repeat(count) { expanded.add(normalized) }
        }
        if (expanded.isEmpty()) {
            throw IllegalArgumentException("No barcode labels to generate.")
        }

        val normalizedSize = BillPrinterManager.formatPaperSizeLabel(paperSize)
        val document = PdfDocument()
        try {
            if (BillPrinterManager.isThermalPaperSize(normalizedSize)) {
                renderThermalBarcodePdfPages(
                    document = document,
                    labels = expanded,
                    businessName = businessName,
                    paperSize = normalizedSize,
                    includePrice = includePrice,
                    includeBusinessName = includeBusinessName
                )
            } else {
                renderSheetBarcodePdfPages(
                    document = document,
                    labels = expanded,
                    businessName = businessName,
                    isA5 = normalizedSize == "A5",
                    includePrice = includePrice,
                    includeBusinessName = includeBusinessName
                )
            }

            val dir = File(context.filesDir, "barcodes").apply { mkdirs() }
            val safeName = if (specs.size == 1) {
                specs.first().productName
                    .replace(Regex("[^A-Za-z0-9_-]"), "_")
                    .take(28)
                    .ifBlank { "Product" }
            } else {
                "All_Inventory_${specs.size}_Items"
            }
            val sizeTag = normalizedSize.substringBefore(" ").replace(" ", "")
            val file = File(dir, "Barcode_${safeName}_${sizeTag}_${System.currentTimeMillis()}.pdf")
            FileOutputStream(file).use { out -> document.writeTo(out) }
            return file
        } finally {
            document.close()
        }
    }

    private fun renderThermalBarcodePdfPages(
        document: PdfDocument,
        labels: List<BarcodeLabelSpec>,
        businessName: String,
        paperSize: String,
        includePrice: Boolean,
        includeBusinessName: Boolean
    ) {
        val pageWidthPt = when {
            BillPrinterManager.is50mmPaperSize(paperSize) -> 142
            BillPrinterManager.is2InchPaperSize(paperSize) -> 164
            else -> 226
        }
        val renderWidthPx = when {
            BillPrinterManager.is50mmPaperSize(paperSize) -> 360
            BillPrinterManager.is2InchPaperSize(paperSize) -> 384
            else -> 576
        }
        val crispPaint = Paint().apply {
            isFilterBitmap = false
            isAntiAlias = false
        }

        labels.forEachIndexed { index, spec ->
            val bmp = renderThermalLabelBitmap(
                spec = spec,
                businessName = businessName,
                paperWidthPx = renderWidthPx,
                includePrice = includePrice,
                includeBusinessName = includeBusinessName,
                drawCutLine = index < labels.lastIndex
            )
            val pageHeightPt = ((bmp.height.toFloat() / bmp.width.toFloat()) * pageWidthPt)
                .toInt()
                .coerceAtLeast(80)
            val pageInfo = PdfDocument.PageInfo.Builder(pageWidthPt, pageHeightPt, index + 1).create()
            val page = document.startPage(pageInfo)
            page.canvas.drawColor(Color.WHITE)
            page.canvas.drawBitmap(
                bmp,
                null,
                RectF(0f, 0f, pageWidthPt.toFloat(), pageHeightPt.toFloat()),
                crispPaint
            )
            document.finishPage(page)
            bmp.recycle()
        }
    }

    private fun renderSheetBarcodePdfPages(
        document: PdfDocument,
        labels: List<BarcodeLabelSpec>,
        businessName: String,
        isA5: Boolean,
        includePrice: Boolean,
        includeBusinessName: Boolean
    ) {
        val pageWidth = if (isA5) 420 else 595
        val pageHeight = if (isA5) 595 else 842
        val cols = if (isA5) 2 else 3
        val rows = if (isA5) 6 else 8
        val perPage = cols * rows

        val marginX = 22f
        val marginTop = 44f
        val marginBottom = 22f
        val gapX = 10f
        val gapY = 8f

        val cellW = (pageWidth - marginX * 2f - gapX * (cols - 1)) / cols
        val cellH = (pageHeight - marginTop - marginBottom - gapY * (rows - 1)) / rows

        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1A365D")
            textSize = if (isA5) 11f else 13f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#64748B")
            textSize = if (isA5) 8.5f else 9.5f
            textAlign = Paint.Align.RIGHT
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
            pathEffect = DashPathEffect(floatArrayOf(4f, 3f), 0f)
        }
        val shopPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1A365D")
            textSize = 7.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val namePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111827")
            textSize = 8.8f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val codePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111827")
            textSize = 8.2f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val pricePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1A365D")
            textSize = 9.0f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val crispBitmapPaint = Paint().apply {
            isFilterBitmap = false
            isAntiAlias = false
        }

        val totalPages = ((labels.size + perPage - 1) / perPage).coerceAtLeast(1)
        val barcodeCache = mutableMapOf<String, Bitmap?>()

        try {
            for (pageIndex in 0 until totalPages) {
                val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageIndex + 1).create()
                val page = document.startPage(pageInfo)
                val canvas = page.canvas
                canvas.drawColor(Color.WHITE)

                val cleanShop = businessName.trim().ifBlank { "SAI INFOTECH" }
                canvas.drawText(
                    "$cleanShop — Product Barcode Labels",
                    marginX,
                    26f,
                    headerPaint
                )
                canvas.drawText(
                    "Page ${pageIndex + 1} / $totalPages  (${labels.size} labels)",
                    pageWidth - marginX,
                    26f,
                    subHeaderPaint
                )

                val startIdx = pageIndex * perPage
                val endIdx = minOf(startIdx + perPage, labels.size)

                for (i in startIdx until endIdx) {
                    val slot = i - startIdx
                    val col = slot % cols
                    val row = slot / cols
                    val left = marginX + col * (cellW + gapX)
                    val top = marginTop + row * (cellH + gapY)
                    val rect = RectF(left, top, left + cellW, top + cellH)
                    canvas.drawRoundRect(rect, 4f, 4f, borderPaint)

                    val spec = labels[i]
                    val centerX = left + cellW / 2f
                    val innerMaxW = cellW - 12f
                    var y = top + 5f

                    if (includeBusinessName) {
                        y += shopPaint.textSize
                        canvas.drawText(cleanShop.uppercase(Locale.US), centerX, y, shopPaint)
                        y += 2f
                    }

                    val titleLine = ellipsize(spec.productName.ifBlank { "Product" }, namePaint, innerMaxW)
                    y += namePaint.textSize
                    canvas.drawText(titleLine, centerX, y, namePaint)
                    y += 4f

                    val reserveBottom = codePaint.textSize +
                        (if (includePrice && spec.sellingPrice > 0.0) pricePaint.textSize + 6f else 4f) + 6f
                    val barH = (top + cellH - y - reserveBottom).coerceIn(24f, 44f)
                    val barW = (cellW - 18f).coerceAtLeast(80f)

                    val bmp = barcodeCache.getOrPut(spec.barcodeValue) {
                        generateBarcodeBitmap(spec.barcodeValue, 440, 110)
                    }
                    if (bmp != null) {
                        val barLeft = left + (cellW - barW) / 2f
                        canvas.drawBitmap(bmp, null, RectF(barLeft, y, barLeft + barW, y + barH), crispBitmapPaint)
                    }
                    y += barH + 2f

                    y += codePaint.textSize
                    canvas.drawText(spec.barcodeValue, centerX, y, codePaint)

                    if (includePrice && spec.sellingPrice > 0.0) {
                        y += pricePaint.textSize + 2f
                        canvas.drawText(
                            "MRP: ₹${inrFormat.format(spec.sellingPrice)}",
                            centerX,
                            y,
                            pricePaint
                        )
                    }
                }

                document.finishPage(page)
            }
        } finally {
            barcodeCache.values.forEach { it?.recycle() }
            barcodeCache.clear()
        }
    }

    fun savePdfToUri(context: Context, pdfFile: File, targetUri: Uri) {
        val output = context.contentResolver.openOutputStream(targetUri)
            ?: throw IllegalStateException("Unable to write to the selected location.")
        output.use { out ->
            FileInputStream(pdfFile).use { input ->
                input.copyTo(out)
            }
            out.flush()
        }
    }

    fun openPdf(context: Context, pdfFile: File): Boolean {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            pdfFile
        )
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/pdf")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(viewIntent)
            true
        } catch (_: Exception) {
            sharePdf(context, pdfFile, pdfFile.nameWithoutExtension)
            false
        }
    }

    fun sharePdf(context: Context, pdfFile: File, labelTitle: String) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            pdfFile
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Barcode Labels - $labelTitle")
            putExtra(Intent.EXTRA_TEXT, "Product barcode labels PDF generated by SAI INFOTECH Billing.")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, "Share Barcode PDF").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isEmpty()) return listOf("Product")
        val lines = mutableListOf<String>()
        var current = ""
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxWidth) {
                current = candidate
            } else {
                if (current.isNotEmpty()) lines.add(current)
                current = ellipsize(word, paint, maxWidth)
            }
        }
        if (current.isNotEmpty()) lines.add(current)
        return lines
    }

    private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + "...") > maxWidth) {
            end--
        }
        return text.substring(0, end) + "..."
    }
}

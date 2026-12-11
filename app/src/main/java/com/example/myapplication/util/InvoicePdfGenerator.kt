package com.example.myapplication.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.example.myapplication.R
import com.example.myapplication.data.entity.CompanySettings
import com.example.myapplication.data.model.InvoiceWithItems
import com.example.myapplication.data.model.QuotationWithItems
import com.example.myapplication.data.model.StateType
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

object InvoicePdfGenerator {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 36f

    private val NAVY_HEADER = Color.parseColor("#1F4E79")
    private val BRAND_ORANGE = Color.parseColor("#E67E22")
    private val DIVIDER_BROWN = Color.parseColor("#8B5A2B")
    private val TABLE_BORDER = Color.parseColor("#C5CED6")
    private val TEXT_DARK = Color.parseColor("#111827")
    private val TEXT_BODY = Color.parseColor("#1F2937")

    private data class PrintableRow(
        val description: String,
        val hsn: String,
        val quantity: Double,
        val rate: Double,
        val discount: Double,
        val gstRate: Double
    ) {
        val taxableAmount: Double
            get() = max(0.0, (quantity * rate) - discount)
    }

    fun generateInvoicePdf(
        context: Context,
        invoiceWithItems: InvoiceWithItems,
        settings: CompanySettings?,
        paperSize: String = "A4"
    ): File {
        val inv = invoiceWithItems.invoice
        val rows = invoiceWithItems.items.map {
            PrintableRow(
                description = it.productName,
                hsn = it.hsnCode,
                quantity = it.quantity,
                rate = it.rate,
                discount = it.discountAmount,
                gstRate = it.gstRate
            )
        }
        val hasGst = (inv.cgstAmount + inv.sgstAmount + inv.igstAmount) > 0.001 || rows.any { it.gstRate > 0.0 }
        val resolvedTitle = when {
            inv.isCancelled -> "CANCELLED INVOICE"
            hasGst -> "GST INVOICE"
            else -> "INVOICE"
        }
        return renderDocumentPdf(
            context = context,
            settings = settings,
            docTitle = resolvedTitle,
            numberLabel = "Invoice: ${inv.invoiceNumber}",
            dateLabel = "Date: ${BillingFormatUtils.formatBillDate(inv.date)}",
            extraMetaLine = null,
            billToPrefix = "Bill To: ",
            customerName = inv.customerName.ifBlank { "Walk-in Customer" },
            customerAddress = inv.customerAddress,
            customerMobile = inv.customerMobile,
            customerGstin = inv.customerGstin,
            stateType = inv.stateType,
            rows = rows,
            subTotal = max(0.0, inv.subTotal - inv.totalDiscount),
            discount = inv.totalDiscount,
            cgst = inv.cgstAmount,
            sgst = inv.sgstAmount,
            igst = inv.igstAmount,
            grandTotal = inv.grandTotal,
            paymentMode = inv.paymentMode.ifBlank { "Cash" },
            footerNote = "Thank you for your business!",
            fileBaseName = inv.invoiceNumber,
            paperSize = paperSize
        )
    }

    fun generateQuotationPdf(
        context: Context,
        quotationWithItems: QuotationWithItems,
        settings: CompanySettings?,
        paperSize: String = "A4"
    ): File {
        val quo = quotationWithItems.quotation
        val rows = quotationWithItems.items.map {
            PrintableRow(
                description = it.productName,
                hsn = it.hsnCode,
                quantity = it.quantity,
                rate = it.rate,
                discount = it.discountAmount,
                gstRate = it.gstRate
            )
        }
        return renderDocumentPdf(
            context = context,
            settings = settings,
            docTitle = "QUOTATION",
            numberLabel = "Quote: ${quo.quotationNumber}",
            dateLabel = "Date: ${BillingFormatUtils.formatBillDate(quo.date)}",
            extraMetaLine = "Valid Until: ${BillingFormatUtils.formatBillDate(quo.validityDate)}",
            billToPrefix = "Quotation To: ",
            customerName = quo.customerName.ifBlank { "Enquiry Customer" },
            customerAddress = quo.customerAddress,
            customerMobile = quo.customerMobile,
            customerGstin = quo.customerGstin,
            stateType = quo.stateType,
            rows = rows,
            subTotal = max(0.0, quo.subTotal - quo.totalDiscount),
            discount = quo.totalDiscount,
            cgst = quo.cgstAmount,
            sgst = quo.sgstAmount,
            igst = quo.igstAmount,
            grandTotal = quo.grandTotal,
            paymentMode = null,
            footerNote = "Thank you for your business!",
            fileBaseName = quo.quotationNumber,
            paperSize = paperSize
        )
    }

    private fun renderDocumentPdf(
        context: Context,
        settings: CompanySettings?,
        docTitle: String,
        numberLabel: String,
        dateLabel: String,
        extraMetaLine: String?,
        billToPrefix: String,
        customerName: String,
        customerAddress: String,
        customerMobile: String,
        customerGstin: String,
        stateType: StateType,
        rows: List<PrintableRow>,
        subTotal: Double,
        discount: Double,
        cgst: Double,
        sgst: Double,
        igst: Double,
        grandTotal: Double,
        paymentMode: String?,
        footerNote: String,
        fileBaseName: String,
        paperSize: String = "A4"
    ): File {
        val normalizedSize = paperSize.trim().uppercase()
        if (normalizedSize.startsWith("80MM") || normalizedSize.startsWith("58MM") || normalizedSize.startsWith("50MM")) {
            return renderThermalPdf(
                context = context,
                settings = settings,
                docTitle = docTitle,
                numberLabel = numberLabel,
                dateLabel = dateLabel,
                extraMetaLine = extraMetaLine,
                billToPrefix = billToPrefix,
                customerName = customerName,
                customerAddress = customerAddress,
                customerMobile = customerMobile,
                customerGstin = customerGstin,
                stateType = stateType,
                rows = rows,
                subTotal = subTotal,
                discount = discount,
                cgst = cgst,
                sgst = sgst,
                igst = igst,
                grandTotal = grandTotal,
                paymentMode = paymentMode,
                footerNote = footerNote,
                fileBaseName = fileBaseName,
                is58mm = normalizedSize.startsWith("58MM") || normalizedSize.startsWith("50MM")
            )
        }

        val isA5 = normalizedSize == "A5"
        val outPageW = if (isA5) 420 else PAGE_WIDTH
        val outPageH = if (isA5) 595 else PAGE_HEIGHT
        val scaleFactor = if (isA5) 420f / PAGE_WIDTH.toFloat() else 1f

        val businessName = settings?.businessName?.ifBlank { "SAI INFOTECH" } ?: "SAI INFOTECH"
        val businessAddress = settings?.address?.ifBlank {
            "TC 71/2902, Sree Chithra Road, Vivekananda St, Aryasala,\nThiruvananthapuram, Kerala - 695036"
        } ?: "TC 71/2902, Sree Chithra Road, Vivekananda St, Aryasala,\nThiruvananthapuram, Kerala - 695036"
        val businessPhone = settings?.phone?.ifBlank { "9496056605" } ?: "9496056605"
        val businessGstin = settings?.gstin?.ifBlank { "32GDEPR4446G1ZH" } ?: "32GDEPR4446G1ZH"

        val document = PdfDocument()
        var pageNumber = 1
        var pageInfo = PdfDocument.PageInfo.Builder(outPageW, outPageH, pageNumber).create()
        var page = document.startPage(pageInfo)
        var canvas = page.canvas.apply {
            if (isA5) scale(scaleFactor, scaleFactor)
        }

        val companyTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_DARK
            textSize = 11.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val headerBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_BODY
            textSize = 9.5f
        }
        val docTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_DARK
            textSize = 11.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_DARK
            textSize = 10f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val regularPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_BODY
            textSize = 9.5f
        }
        val tableHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 9.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_DARK
            textSize = 9.2f
        }
        val cellRightPaint = Paint(cellPaint).apply { textAlign = Paint.Align.RIGHT }
        val totalsLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_BODY
            textSize = 10.5f
        }
        val totalsValuePaint = Paint(totalsLabelPaint).apply { textAlign = Paint.Align.RIGHT }
        val grandLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_DARK
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val grandValuePaint = Paint(grandLabelPaint).apply { textAlign = Paint.Align.RIGHT }
        val wordsPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_DARK
            textSize = 10.2f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val centerNotePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_BODY
            textSize = 9.5f
            textAlign = Paint.Align.CENTER
        }
        val rightBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_DARK
            textSize = 9.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        val rightRegularPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_BODY
            textSize = 9.5f
            textAlign = Paint.Align.RIGHT
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val brownLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = DIVIDER_BROWN
            strokeWidth = 1.2f
            style = Paint.Style.STROKE
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TABLE_BORDER
            strokeWidth = 0.8f
            style = Paint.Style.STROKE
        }
        val whiteSeparatorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            strokeWidth = 0.8f
            style = Paint.Style.STROKE
        }

        // 1. Header Section: Logo + Company Details (left) | GST INVOICE meta (right)
        val topY = 44f
        val logoSize = 62f
        val logoLeft = MARGIN + 12f
        val logoTop = topY + 2f
        drawCompanyLogo(context, canvas, settings?.logoPath, logoLeft, logoTop, logoSize)

        val companyLeft = logoLeft + logoSize + 18f
        val rightMetaX = PAGE_WIDTH - MARGIN - 138f
        val companyMaxWidth = rightMetaX - companyLeft - 14f

        var compY = topY + 12f
        canvas.drawText(businessName, companyLeft, compY, companyTitlePaint)
        compY += 13f
        wrapText(businessAddress, headerBodyPaint, companyMaxWidth).forEach { line ->
            canvas.drawText(line, companyLeft, compY, headerBodyPaint)
            compY += 12.5f
        }
        if (businessPhone.isNotBlank()) {
            canvas.drawText("Phone: $businessPhone", companyLeft, compY, headerBodyPaint)
            compY += 12.5f
        }
        if (businessGstin.isNotBlank()) {
            canvas.drawText("GSTIN: $businessGstin", companyLeft, compY, headerBodyPaint)
            compY += 12.5f
        }

        var metaY = topY + 12f
        canvas.drawText(docTitle, rightMetaX, metaY, docTitlePaint)
        metaY += 13.5f
        canvas.drawText(numberLabel, rightMetaX, metaY, headerBodyPaint)
        metaY += 13f
        canvas.drawText(dateLabel, rightMetaX, metaY, headerBodyPaint)
        if (!extraMetaLine.isNullOrBlank()) {
            metaY += 13f
            canvas.drawText(extraMetaLine, rightMetaX, metaY, headerBodyPaint)
        }

        // 2. Warm Brown Divider Line
        var y = max(max(compY, metaY), logoTop + logoSize + 8f) + 6f
        canvas.drawLine(MARGIN, y, PAGE_WIDTH - MARGIN, y, brownLinePaint)
        y += 18f

        // 3. Bill To Section (Clean left-aligned block)
        val prefixWidth = boldPaint.measureText(billToPrefix)
        canvas.drawText(billToPrefix, MARGIN, y, boldPaint)
        canvas.drawText(customerName, MARGIN + prefixWidth, y, regularPaint)
        y += 14f

        if (customerAddress.isNotBlank()) {
            wrapText(customerAddress, regularPaint, PAGE_WIDTH - 2 * MARGIN).forEach { line ->
                canvas.drawText(line, MARGIN, y, regularPaint)
                y += 13.5f
            }
        }
        if (customerMobile.isNotBlank()) {
            canvas.drawText("Phone: $customerMobile", MARGIN, y, regularPaint)
            y += 13.5f
        }
        if (customerGstin.isNotBlank()) {
            canvas.drawText("GSTIN: $customerGstin", MARGIN, y, regularPaint)
            y += 13.5f
        }
        y += 6f

        // 4. Five-Column Bordered Table: SL NO | Description | Qty | Rate | Amount
        val tableLeft = MARGIN
        val tableRight = PAGE_WIDTH - MARGIN
        val xSlEnd = tableLeft + 46f
        val xDescEnd = tableLeft + 292f
        val xQtyEnd = tableLeft + 344f
        val xRateEnd = tableLeft + 434f

        fun drawTableHeader(targetCanvas: Canvas, headerTop: Float): Float {
            val headerH = 26f
            fillPaint.color = NAVY_HEADER
            targetCanvas.drawRect(tableLeft, headerTop, tableRight, headerTop + headerH, fillPaint)

            // Thin white vertical dividers in header
            targetCanvas.drawLine(xSlEnd, headerTop, xSlEnd, headerTop + headerH, whiteSeparatorPaint)
            targetCanvas.drawLine(xDescEnd, headerTop, xDescEnd, headerTop + headerH, whiteSeparatorPaint)
            targetCanvas.drawLine(xQtyEnd, headerTop, xQtyEnd, headerTop + headerH, whiteSeparatorPaint)
            targetCanvas.drawLine(xRateEnd, headerTop, xRateEnd, headerTop + headerH, whiteSeparatorPaint)

            val textY = headerTop + 16.5f
            targetCanvas.drawText("SL NO", tableLeft + 6f, textY, tableHeaderPaint)
            targetCanvas.drawText("Description", xSlEnd + 8f, textY, tableHeaderPaint)
            targetCanvas.drawText("Qty", xDescEnd + 8f, textY, tableHeaderPaint)
            targetCanvas.drawText("Rate", xQtyEnd + 8f, textY, tableHeaderPaint)
            targetCanvas.drawText("Amount", xRateEnd + 8f, textY, tableHeaderPaint)
            return headerTop + headerH
        }

        fun startNewPage() {
            document.finishPage(page)
            pageNumber++
            pageInfo = PdfDocument.PageInfo.Builder(outPageW, outPageH, pageNumber).create()
            page = document.startPage(pageInfo)
            canvas = page.canvas.apply {
                if (isA5) scale(scaleFactor, scaleFactor)
            }
            y = MARGIN
        }

        y = drawTableHeader(canvas, y)

        rows.forEachIndexed { index, row ->
            val descMaxW = (xDescEnd - xSlEnd) - 14f
            val descText = if (row.hsn.isNotBlank()) "${row.description} (HSN: ${row.hsn})" else row.description
            val descLines = wrapText(descText, cellPaint, descMaxW).ifEmpty { listOf(row.description) }
            val rowHeight = max(26f, 12f + descLines.size * 12.5f)

            if (y + rowHeight > PAGE_HEIGHT - 80f) {
                startNewPage()
                y = drawTableHeader(canvas, y)
            }

            // Outer box & vertical lines
            canvas.drawRect(tableLeft, y, tableRight, y + rowHeight, borderPaint)
            canvas.drawLine(xSlEnd, y, xSlEnd, y + rowHeight, borderPaint)
            canvas.drawLine(xDescEnd, y, xDescEnd, y + rowHeight, borderPaint)
            canvas.drawLine(xQtyEnd, y, xQtyEnd, y + rowHeight, borderPaint)
            canvas.drawLine(xRateEnd, y, xRateEnd, y + rowHeight, borderPaint)

            val baseY = y + 16f
            canvas.drawText("${index + 1}", tableLeft + 8f, baseY, cellPaint)
            descLines.forEachIndexed { lineIdx, line ->
                canvas.drawText(line, xSlEnd + 8f, baseY + (lineIdx * 12f), cellPaint)
            }
            canvas.drawText(BillingFormatUtils.formatQuantity(row.quantity), xQtyEnd - 8f, baseY, cellRightPaint)
            canvas.drawText(BillingFormatUtils.formatIndianCurrency(row.rate), xRateEnd - 8f, baseY, cellRightPaint)
            canvas.drawText(BillingFormatUtils.formatIndianCurrency(row.taxableAmount), tableRight - 8f, baseY, cellRightPaint)

            y += rowHeight
        }

        y += 28f

        val hasGst = (cgst + sgst + igst) > 0.001 || rows.any { it.gstRate > 0.0 }
        val hasUpi = UpiQrHelper.hasUpiDisplayContent(settings)
        val requiredFooterSpace = if (hasUpi) 320f else 230f

        // Ensure totals + UPI + footer fit comfortably
        if (y + requiredFooterSpace > PAGE_HEIGHT - MARGIN) {
            startNewPage()
        }

        // 5. Right-aligned Totals Section
        val totalsLabelX = tableLeft + 245f
        val totalsRightX = tableRight - 8f

        canvas.drawText("Subtotal", totalsLabelX, y, totalsLabelPaint)
        canvas.drawText(BillingFormatUtils.formatIndianCurrency(subTotal), totalsRightX, y, totalsValuePaint)
        y += 20f

        if (discount > 0.0) {
            canvas.drawText("Discount", totalsLabelX, y, totalsLabelPaint)
            canvas.drawText("- ${BillingFormatUtils.formatIndianCurrency(discount)}", totalsRightX, y, totalsValuePaint)
            y += 20f
        }

        if (hasGst) {
            val uniformRate = BillingFormatUtils.uniformGstRate(rows.map { it.gstRate })
            if (stateType == StateType.INTRA_STATE) {
                val halfLabel = uniformRate?.let { " (${BillingFormatUtils.formatRatePercent(it / 2.0)})" }.orEmpty()
                canvas.drawText("CGST$halfLabel", totalsLabelX, y, totalsLabelPaint)
                canvas.drawText(BillingFormatUtils.formatIndianCurrency(cgst), totalsRightX, y, totalsValuePaint)
                y += 20f

                canvas.drawText("SGST$halfLabel", totalsLabelX, y, totalsLabelPaint)
                canvas.drawText(BillingFormatUtils.formatIndianCurrency(sgst), totalsRightX, y, totalsValuePaint)
                y += 10f
            } else {
                val igstLabel = uniformRate?.let { " (${BillingFormatUtils.formatRatePercent(it)})" }.orEmpty()
                canvas.drawText("IGST$igstLabel", totalsLabelX, y, totalsLabelPaint)
                canvas.drawText(BillingFormatUtils.formatIndianCurrency(igst), totalsRightX, y, totalsValuePaint)
                y += 10f
            }
        } else {
            y -= 8f
        }

        canvas.drawLine(totalsLabelX - 6f, y, tableRight, y, brownLinePaint)
        y += 18f

        canvas.drawText("GRAND TOTAL", totalsLabelX, y, grandLabelPaint)
        canvas.drawText(BillingFormatUtils.formatIndianCurrency(grandTotal), totalsRightX, y, grandValuePaint)
        y += 28f

        // 6. Amount in Words & Payment Mode
        val wordsLine = "Amount in Words: ${BillingFormatUtils.toRupeesInWords(grandTotal)}"
        wrapText(wordsLine, wordsPaint, PAGE_WIDTH - 2 * MARGIN).forEach { line ->
            canvas.drawText(line, MARGIN, y, wordsPaint)
            y += 15f
        }

        if (!paymentMode.isNullOrBlank()) {
            y += 4f
            canvas.drawText("Payment Mode: $paymentMode", MARGIN, y, wordsPaint)
            y += 16f
        } else {
            y += 10f
        }

        // 6b. UPI QR & Payment Details (if configured in Settings)
        if (hasUpi && settings != null) {
            if (y + 115f > PAGE_HEIGHT - MARGIN) {
                startNewPage()
            }
            val qrBitmap = UpiQrHelper.resolveUpiQrBitmap(
                settings = settings,
                amount = if (paymentMode != null) grandTotal else null,
                note = fileBaseName,
                sizePx = 320
            )
            val boxTop = y + 4f
            val qrSize = 72f
            val boxH = if (qrBitmap != null) 88f else 50f
            val boxRight = minOf(PAGE_WIDTH - MARGIN, MARGIN + 300f)

            fillPaint.color = Color.parseColor("#F8FAFC")
            canvas.drawRect(MARGIN, boxTop, boxRight, boxTop + boxH, fillPaint)
            canvas.drawRect(MARGIN, boxTop, boxRight, boxTop + boxH, borderPaint)

            var textStartX = MARGIN + 10f
            if (qrBitmap != null) {
                val qrLeft = MARGIN + 8f
                val qrTop = boxTop + (boxH - qrSize) / 2f
                fillPaint.color = Color.WHITE
                canvas.drawRect(qrLeft - 2f, qrTop - 2f, qrLeft + qrSize + 2f, qrTop + qrSize + 2f, fillPaint)
                canvas.drawBitmap(
                    qrBitmap,
                    null,
                    RectF(qrLeft, qrTop, qrLeft + qrSize, qrTop + qrSize),
                    Paint().apply { isFilterBitmap = false }
                )
                qrBitmap.recycle()
                textStartX = qrLeft + qrSize + 12f
            }

            val textMaxW = (boxRight - textStartX) - 10f
            var upiTextY = boxTop + 22f
            canvas.drawText("Scan & Pay via UPI", textStartX, upiTextY, boldPaint)
            upiTextY += 15f
            if (settings.upiId.isNotBlank()) {
                wrapText("UPI ID: ${settings.upiId.trim()}", regularPaint, textMaxW).forEach { line ->
                    canvas.drawText(line, textStartX, upiTextY, regularPaint)
                    upiTextY += 13f
                }
            }
            val payee = UpiQrHelper.resolvePayeeName(settings)
            if (payee.isNotBlank()) {
                wrapText("Payee: $payee", regularPaint, textMaxW).forEach { line ->
                    canvas.drawText(line, textStartX, upiTextY, regularPaint)
                    upiTextY += 13f
                }
            }

            y = boxTop + boxH + 10f
        }

        // 7. Centered Thank You Note
        y += 10f
        canvas.drawText(footerNote, PAGE_WIDTH / 2f, y, centerNotePaint)

        // 8. Signature Row (Customer Signature on left, For SAI INFOTECH / Authorised Signature on right)
        y += 40f
        canvas.drawText("Customer Signature", MARGIN, y, regularPaint)
        canvas.drawLine(MARGIN, y + 10f, MARGIN + 105f, y + 10f, borderPaint)

        canvas.drawText("For $businessName", tableRight, y - 4f, rightBoldPaint)
        canvas.drawText("Authorised Signature", tableRight, y + 9f, rightRegularPaint)

        document.finishPage(page)

        val invoiceDir = File(context.filesDir, "invoices").apply { mkdirs() }
        val safeFileName = fileBaseName.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val pdfFile = File(invoiceDir, "$safeFileName.pdf")
        FileOutputStream(pdfFile).use { output ->
            document.writeTo(output)
        }
        document.close()
        return pdfFile
    }

    private fun renderThermalPdf(
        context: Context,
        settings: CompanySettings?,
        docTitle: String,
        numberLabel: String,
        dateLabel: String,
        extraMetaLine: String?,
        billToPrefix: String,
        customerName: String,
        customerAddress: String,
        customerMobile: String,
        customerGstin: String,
        stateType: StateType,
        rows: List<PrintableRow>,
        subTotal: Double,
        discount: Double,
        cgst: Double,
        sgst: Double,
        igst: Double,
        grandTotal: Double,
        paymentMode: String?,
        footerNote: String,
        fileBaseName: String,
        is58mm: Boolean
    ): File {
        val pageW = if (is58mm) 164 else 226
        val pad = if (is58mm) 8f else 10f
        val contentW = pageW - pad * 2f

        val businessName = settings?.businessName?.ifBlank { "SAI INFOTECH" } ?: "SAI INFOTECH"
        val businessAddress = settings?.address.orEmpty()
        val businessPhone = settings?.phone.orEmpty()
        val businessGstin = settings?.gstin.orEmpty()

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_DARK
            textSize = if (is58mm) 9.5f else 11.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val centerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_BODY
            textSize = if (is58mm) 6.8f else 8f
            textAlign = Paint.Align.CENTER
        }
        val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_DARK
            textSize = if (is58mm) 7.2f else 8.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val regularPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_BODY
            textSize = if (is58mm) 6.8f else 8f
        }
        val rightRegular = Paint(regularPaint).apply { textAlign = Paint.Align.RIGHT }
        val rightBold = Paint(boldPaint).apply { textAlign = Paint.Align.RIGHT }
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY
            strokeWidth = 0.6f
        }

        val lineH = if (is58mm) 9.5f else 11.2f
        val logoFile = settings?.logoPath?.let { File(it) }?.takeIf { it.exists() }
        val logoBitmap = logoFile?.let { BitmapFactory.decodeFile(it.absolutePath) }
            ?: BitmapFactory.decodeResource(context.resources, R.drawable.sai_infotech_logo)
        val hasGst = (cgst + sgst + igst) > 0.001 || rows.any { it.gstRate > 0.0 }
        val hasUpi = UpiQrHelper.hasUpiDisplayContent(settings)
        val upiExtraHeight = if (hasUpi) (if (is58mm) 110 else 130) else 0
        val estimatedHeight = (240 + (if (logoBitmap != null) 46 else 0) + upiExtraHeight + rows.size * 26 + if (customerAddress.isNotBlank()) 24 else 0).coerceAtLeast(320)

        val document = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(pageW, estimatedHeight, 1).create()
        val page = document.startPage(pageInfo)
        val canvas = page.canvas

        var y = pad + 8f
        if (logoBitmap != null && logoBitmap.width > 0 && logoBitmap.height > 0) {
            val maxLogoH = if (is58mm) 36f else 44f
            val scale = minOf((contentW * 0.55f) / logoBitmap.width, maxLogoH / logoBitmap.height)
            val drawW = logoBitmap.width * scale
            val drawH = logoBitmap.height * scale
            val logoLeft = (pageW - drawW) / 2f
            canvas.drawBitmap(logoBitmap, null, RectF(logoLeft, y, logoLeft + drawW, y + drawH), Paint(Paint.FILTER_BITMAP_FLAG))
            logoBitmap.recycle()
            y += drawH + 10f
        }
        canvas.drawText(businessName, pageW / 2f, y, titlePaint)
        y += lineH
        if (businessAddress.isNotBlank()) {
            wrapText(businessAddress, centerPaint, contentW).forEach { line ->
                canvas.drawText(line, pageW / 2f, y, centerPaint)
                y += lineH * 0.9f
            }
        }
        if (businessPhone.isNotBlank()) {
            canvas.drawText("Ph: $businessPhone", pageW / 2f, y, centerPaint)
            y += lineH * 0.9f
        }
        if (businessGstin.isNotBlank()) {
            canvas.drawText("GSTIN: $businessGstin", pageW / 2f, y, centerPaint)
            y += lineH * 0.9f
        }

        y += 2f
        canvas.drawLine(pad, y, pageW - pad, y, linePaint)
        y += lineH
        canvas.drawText(docTitle, pageW / 2f, y, titlePaint)
        y += 4f
        canvas.drawLine(pad, y, pageW - pad, y, linePaint)
        y += lineH

        canvas.drawText(numberLabel, pad, y, boldPaint)
        canvas.drawText(dateLabel.removePrefix("Date: "), pageW - pad, y, rightRegular)
        y += lineH
        if (!extraMetaLine.isNullOrBlank()) {
            canvas.drawText(extraMetaLine, pad, y, regularPaint)
            y += lineH
        }
        canvas.drawText("$billToPrefix$customerName", pad, y, boldPaint)
        y += lineH
        if (customerAddress.isNotBlank()) {
            wrapText(customerAddress, regularPaint, contentW).forEach { line ->
                canvas.drawText(line, pad, y, regularPaint)
                y += lineH * 0.9f
            }
        }
        if (customerMobile.isNotBlank()) {
            canvas.drawText("Phone: $customerMobile", pad, y, regularPaint)
            y += lineH * 0.9f
        }
        if (customerGstin.isNotBlank()) {
            canvas.drawText("GSTIN: $customerGstin", pad, y, regularPaint)
            y += lineH * 0.9f
        }

        y += 2f
        canvas.drawLine(pad, y, pageW - pad, y, linePaint)
        y += lineH
        canvas.drawText("Item / Qty x Rate", pad, y, boldPaint)
        canvas.drawText("Amount", pageW - pad, y, rightBold)
        y += 4f
        canvas.drawLine(pad, y, pageW - pad, y, linePaint)
        y += lineH

        rows.forEachIndexed { idx, row ->
            canvas.drawText("${idx + 1}. ${row.description}", pad, y, boldPaint)
            y += lineH * 0.92f
            val qtyRate = "  ${BillingFormatUtils.formatQuantity(row.quantity)} x ${BillingFormatUtils.formatIndianCurrency(row.rate)}"
            canvas.drawText(qtyRate, pad, y, regularPaint)
            canvas.drawText(BillingFormatUtils.formatIndianCurrency(row.taxableAmount), pageW - pad, y, rightRegular)
            y += lineH
        }

        canvas.drawLine(pad, y, pageW - pad, y, linePaint)
        y += lineH
        canvas.drawText("Subtotal", pad, y, regularPaint)
        canvas.drawText(BillingFormatUtils.formatIndianCurrency(subTotal), pageW - pad, y, rightRegular)
        y += lineH

        if (discount > 0.0) {
            canvas.drawText("Discount", pad, y, regularPaint)
            canvas.drawText("- ${BillingFormatUtils.formatIndianCurrency(discount)}", pageW - pad, y, rightRegular)
            y += lineH
        }

        if (hasGst) {
            val uniformRate = BillingFormatUtils.uniformGstRate(rows.map { it.gstRate })
            if (stateType == StateType.INTRA_STATE) {
                val halfLabel = uniformRate?.let { " (${BillingFormatUtils.formatRatePercent(it / 2.0)})" }.orEmpty()
                canvas.drawText("CGST$halfLabel", pad, y, regularPaint)
                canvas.drawText(BillingFormatUtils.formatIndianCurrency(cgst), pageW - pad, y, rightRegular)
                y += lineH
                canvas.drawText("SGST$halfLabel", pad, y, regularPaint)
                canvas.drawText(BillingFormatUtils.formatIndianCurrency(sgst), pageW - pad, y, rightRegular)
                y += lineH
            } else {
                val igstLabel = uniformRate?.let { " (${BillingFormatUtils.formatRatePercent(it)})" }.orEmpty()
                canvas.drawText("IGST$igstLabel", pad, y, regularPaint)
                canvas.drawText(BillingFormatUtils.formatIndianCurrency(igst), pageW - pad, y, rightRegular)
                y += lineH
            }
        }

        canvas.drawLine(pad, y, pageW - pad, y, linePaint)
        y += lineH
        canvas.drawText("GRAND TOTAL", pad, y, boldPaint)
        canvas.drawText(BillingFormatUtils.formatIndianCurrency(grandTotal), pageW - pad, y, rightBold)
        y += lineH + 2f

        wrapText(BillingFormatUtils.toRupeesInWords(grandTotal), regularPaint, contentW).forEach { line ->
            canvas.drawText(line, pad, y, regularPaint)
            y += lineH * 0.9f
        }
        if (!paymentMode.isNullOrBlank()) {
            canvas.drawText("Payment Mode: $paymentMode", pad, y, boldPaint)
            y += lineH
        }
        if (hasUpi && settings != null) {
            y += 4f
            canvas.drawText("Scan & Pay via UPI", pageW / 2f, y, centerPaint)
            y += 4f
            val qrBitmap = UpiQrHelper.resolveUpiQrBitmap(
                settings = settings,
                amount = if (paymentMode != null) grandTotal else null,
                note = fileBaseName,
                sizePx = 280
            )
            if (qrBitmap != null) {
                val qrDrawSize = if (is58mm) 64f else 82f
                val qrLeft = (pageW - qrDrawSize) / 2f
                canvas.drawBitmap(
                    qrBitmap,
                    null,
                    RectF(qrLeft, y, qrLeft + qrDrawSize, y + qrDrawSize),
                    Paint().apply { isFilterBitmap = false }
                )
                qrBitmap.recycle()
                y += qrDrawSize + lineH
            }
            if (settings.upiId.isNotBlank()) {
                canvas.drawText("UPI: ${settings.upiId.trim()}", pageW / 2f, y, centerPaint)
                y += lineH
            }
        }
        y += 4f
        canvas.drawText(footerNote, pageW / 2f, y, centerPaint)

        document.finishPage(page)

        val invoiceDir = File(context.filesDir, "invoices").apply { mkdirs() }
        val safeFileName = fileBaseName.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val suffix = if (is58mm) "58mm" else "80mm"
        val pdfFile = File(invoiceDir, "${safeFileName}_$suffix.pdf")
        FileOutputStream(pdfFile).use { output ->
            document.writeTo(output)
        }
        document.close()
        return pdfFile
    }

    private fun drawCompanyLogo(
        context: Context,
        canvas: Canvas,
        logoPath: String?,
        left: Float,
        top: Float,
        size: Float
    ) {
        val customBitmap = if (!logoPath.isNullOrBlank()) {
            val file = File(logoPath)
            if (file.exists()) BitmapFactory.decodeFile(file.absolutePath) else null
        } else {
            null
        }
        val bitmap = customBitmap ?: BitmapFactory.decodeResource(context.resources, R.drawable.sai_infotech_logo)
        if (bitmap != null && bitmap.width > 0 && bitmap.height > 0) {
            val scale = minOf(size / bitmap.width.toFloat(), size / bitmap.height.toFloat())
            val drawW = bitmap.width * scale
            val drawH = bitmap.height * scale
            val drawLeft = left + (size - drawW) / 2f
            val drawTop = top + (size - drawH) / 2f
            canvas.drawBitmap(
                bitmap,
                null,
                RectF(drawLeft, drawTop, drawLeft + drawW, drawTop + drawH),
                Paint(Paint.FILTER_BITMAP_FLAG)
            )
            bitmap.recycle()
            return
        }

        // Crisp SAI INFOTECH circular blue & orange emblem
        val cx = left + size / 2f
        val cy = top + size / 2f
        val radius = size / 2f - 2f

        val ringBlue = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = NAVY_HEADER
            style = Paint.Style.STROKE
            strokeWidth = 4.5f
        }
        val ringOrange = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = BRAND_ORANGE
            style = Paint.Style.STROKE
            strokeWidth = 4.5f
        }
        val oval = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
        canvas.drawArc(oval, 130f, 210f, false, ringBlue)
        canvas.drawArc(oval, -20f, 155f, false, ringOrange)

        val fillCircle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#EEF4FA")
            style = Paint.Style.FILL
        }
        canvas.drawCircle(cx, cy, radius - 5f, fillCircle)

        val monogramPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = NAVY_HEADER
            textSize = size * 0.36f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("SI", cx, cy + size * 0.13f, monogramPaint)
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
        } catch (_: ActivityNotFoundException) {
            sharePdf(context, pdfFile, pdfFile.nameWithoutExtension)
            false
        }
    }

    fun sharePdf(context: Context, pdfFile: File, documentNumber: String) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            pdfFile
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Invoice $documentNumber")
            putExtra(Intent.EXTRA_TEXT, "Please find attached $documentNumber.")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, "Share PDF").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        val result = mutableListOf<String>()
        text.lines().forEach { paragraph ->
            val trimmed = paragraph.trim()
            if (trimmed.isEmpty()) return@forEach
            val words = trimmed.split(" ")
            var current = ""
            for (word in words) {
                val candidate = if (current.isEmpty()) word else "$current $word"
                if (paint.measureText(candidate) <= maxWidth) {
                    current = candidate
                } else {
                    if (current.isNotEmpty()) result.add(current)
                    current = word
                }
            }
            if (current.isNotEmpty()) result.add(current)
        }
        return result
    }
}

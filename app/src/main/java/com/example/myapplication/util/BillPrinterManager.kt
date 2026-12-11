package com.example.myapplication.util

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import com.example.myapplication.R
import com.example.myapplication.data.entity.CompanySettings
import com.example.myapplication.data.entity.PrinterConfig
import com.example.myapplication.data.model.InvoiceWithItems
import com.example.myapplication.data.model.PrinterType
import com.example.myapplication.data.model.QuotationWithItems
import com.example.myapplication.data.model.StateType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

data class PairedBluetoothDevice(
    val name: String,
    val macAddress: String
)

object BillPrinterManager {

    private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    private const val SOCKET_TIMEOUT_MS = 5000

    private val ESC_INIT = byteArrayOf(0x1B, 0x40)
    private val ESC_ALIGN_LEFT = byteArrayOf(0x1B, 0x61, 0x00)
    private val ESC_ALIGN_CENTER = byteArrayOf(0x1B, 0x61, 0x01)
    private val ESC_BOLD_ON = byteArrayOf(0x1B, 0x45, 0x01)
    private val ESC_BOLD_OFF = byteArrayOf(0x1B, 0x45, 0x00)
    private val ESC_FONT_A = byteArrayOf(0x1B, 0x4D, 0x00)
    private val ESC_FONT_B = byteArrayOf(0x1B, 0x4D, 0x01)
    private val ESC_DOUBLE_HEIGHT_ON = byteArrayOf(0x1B, 0x21, 0x10)
    private val ESC_DOUBLE_BOTH_ON = byteArrayOf(0x1B, 0x21, 0x30)
    private val ESC_NORMAL_SIZE = byteArrayOf(0x1B, 0x21, 0x00)
    private val ESC_CASH_DRAWER = byteArrayOf(0x1B, 0x70, 0x00, 0x19, 0xFA.toByte())
    private val ESC_FEED_AND_CUT = byteArrayOf(0x1D, 0x56, 0x42, 0x03)

    // Reusable Bluetooth socket when disconnectAfterPrint == false
    private val btLock = Any()
    private var cachedBtMac: String? = null
    private var cachedBtSocket: BluetoothSocket? = null
    private var appResources: android.content.res.Resources? = null

    fun hasBluetoothConnectPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    @SuppressLint("MissingPermission")
    fun getPairedBluetoothDevices(context: Context): List<PairedBluetoothDevice> {
        if (!hasBluetoothConnectPermission(context)) return emptyList()
        val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = btManager?.adapter ?: return emptyList()
        if (!adapter.isEnabled) return emptyList()
        return adapter.bondedDevices
            ?.map { device ->
                PairedBluetoothDevice(
                    name = device.name?.ifBlank { "Bluetooth Device" } ?: "Bluetooth Device",
                    macAddress = device.address.orEmpty()
                )
            }
            ?.filter { it.macAddress.isNotBlank() }
            ?.sortedBy { it.name.lowercase(Locale.US) }
            ?: emptyList()
    }

    fun isBluetoothEnabled(context: Context): Boolean {
        val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        return btManager?.adapter?.isEnabled == true
    }

    fun isThermalPaperSize(paperSize: String): Boolean {
        val norm = paperSize.trim().uppercase(Locale.US)
        return norm.startsWith("80MM") || norm.startsWith("58MM") || norm.startsWith("50MM")
    }

    fun is2InchPaperSize(paperSize: String): Boolean {
        val norm = paperSize.trim().uppercase(Locale.US)
        return norm.startsWith("58MM") || norm.startsWith("50MM")
    }

    fun is50mmPaperSize(paperSize: String): Boolean {
        return paperSize.trim().uppercase(Locale.US).startsWith("50MM")
    }

    fun formatPaperSizeLabel(paperSize: String): String {
        val norm = paperSize.trim().uppercase(Locale.US)
        return when {
            norm == "A5" -> "A5"
            norm.startsWith("80MM") -> "80MM (3 inch)"
            norm.startsWith("50MM") -> "50MM (2 inch)"
            norm.startsWith("58MM") -> "58MM (2 inch)"
            else -> "A4"
        }
    }

    suspend fun printInvoice(
        context: Context,
        invoiceWithItems: InvoiceWithItems,
        settings: CompanySettings?,
        printer: PrinterConfig?,
        fallbackPaperSize: String = "A4"
    ): String {
        appResources = context.applicationContext.resources
        val docNumber = invoiceWithItems.invoice.invoiceNumber
        if (printer == null) {
            val size = formatPaperSizeLabel(fallbackPaperSize)
            val pdfFile = withContext(Dispatchers.IO) {
                InvoicePdfGenerator.generateInvoicePdf(context, invoiceWithItems, settings, size)
            }
            withContext(Dispatchers.Main) {
                printPdfViaSystemPrintManager(context, pdfFile, "Bill_$docNumber", size)
            }
            return "Opened print dialog ($size) for $docNumber"
        }

        val sizeLabel = formatPaperSizeLabel(printer.paperSize)
        return when (printer.type) {
            PrinterType.WIFI -> {
                if (isThermalPaperSize(printer.paperSize) && printer.ipAddress.isNotBlank()) {
                    val bytes = buildInvoicePayload(invoiceWithItems, settings, printer)
                    sendOverTcpIp(printer.ipAddress, printer.port, bytes, printer.printerMode)
                    "Printed $docNumber ($sizeLabel) to Wi-Fi printer '${printer.name}'"
                } else {
                    val pdfFile = withContext(Dispatchers.IO) {
                        InvoicePdfGenerator.generateInvoicePdf(context, invoiceWithItems, settings, sizeLabel)
                    }
                    withContext(Dispatchers.Main) {
                        printPdfViaSystemPrintManager(context, pdfFile, "Bill_$docNumber", sizeLabel)
                    }
                    "Sent $docNumber ($sizeLabel) to Wi-Fi print service (${printer.name})"
                }
            }

            PrinterType.IP -> {
                if (printer.ipAddress.isNotBlank()) {
                    val bytes = buildInvoicePayload(invoiceWithItems, settings, printer)
                    sendOverTcpIp(printer.ipAddress, printer.port, bytes, printer.printerMode)
                    "Printed $docNumber ($sizeLabel) to IP printer '${printer.name}' (${printer.ipAddress}:${printer.port})"
                } else {
                    throw IllegalArgumentException("IP address is missing for printer '${printer.name}'.")
                }
            }

            PrinterType.BLUETOOTH -> {
                if (printer.bluetoothMac.isBlank()) {
                    throw IllegalArgumentException("Bluetooth MAC address is missing for '${printer.name}'.")
                }
                val bytes = buildInvoicePayload(invoiceWithItems, settings, printer)
                sendOverBluetooth(context, printer, bytes)
                "Printed $docNumber ($sizeLabel) to '${printer.name}'"
            }
        }
    }

    suspend fun printQuotation(
        context: Context,
        quotationWithItems: QuotationWithItems,
        settings: CompanySettings?,
        printer: PrinterConfig?,
        fallbackPaperSize: String = "A4"
    ): String {
        appResources = context.applicationContext.resources
        val docNumber = quotationWithItems.quotation.quotationNumber
        if (printer == null) {
            val size = formatPaperSizeLabel(fallbackPaperSize)
            val pdfFile = withContext(Dispatchers.IO) {
                InvoicePdfGenerator.generateQuotationPdf(context, quotationWithItems, settings, size)
            }
            withContext(Dispatchers.Main) {
                printPdfViaSystemPrintManager(context, pdfFile, "Quotation_$docNumber", size)
            }
            return "Opened print dialog ($size) for $docNumber"
        }

        val sizeLabel = formatPaperSizeLabel(printer.paperSize)
        return when (printer.type) {
            PrinterType.WIFI -> {
                if (isThermalPaperSize(printer.paperSize) && printer.ipAddress.isNotBlank()) {
                    val bytes = buildQuotationPayload(quotationWithItems, settings, printer)
                    sendOverTcpIp(printer.ipAddress, printer.port, bytes, printer.printerMode)
                    "Printed $docNumber ($sizeLabel) to Wi-Fi printer '${printer.name}'"
                } else {
                    val pdfFile = withContext(Dispatchers.IO) {
                        InvoicePdfGenerator.generateQuotationPdf(context, quotationWithItems, settings, sizeLabel)
                    }
                    withContext(Dispatchers.Main) {
                        printPdfViaSystemPrintManager(context, pdfFile, "Quotation_$docNumber", sizeLabel)
                    }
                    "Sent $docNumber ($sizeLabel) to Wi-Fi print service (${printer.name})"
                }
            }

            PrinterType.IP -> {
                if (printer.ipAddress.isNotBlank()) {
                    val bytes = buildQuotationPayload(quotationWithItems, settings, printer)
                    sendOverTcpIp(printer.ipAddress, printer.port, bytes, printer.printerMode)
                    "Printed $docNumber ($sizeLabel) to IP printer '${printer.name}' (${printer.ipAddress}:${printer.port})"
                } else {
                    throw IllegalArgumentException("IP address is missing for printer '${printer.name}'.")
                }
            }

            PrinterType.BLUETOOTH -> {
                if (printer.bluetoothMac.isBlank()) {
                    throw IllegalArgumentException("Bluetooth MAC address is missing for '${printer.name}'.")
                }
                val bytes = buildQuotationPayload(quotationWithItems, settings, printer)
                sendOverBluetooth(context, printer, bytes)
                "Printed $docNumber ($sizeLabel) to '${printer.name}'"
            }
        }
    }

    /**
     * Prints one or more product barcode labels either directly to a configured Thermal printer
     * (50MM / 58MM / 80MM over Bluetooth or TCP/IP) supporting ESC/POS Receipt Mode,
     * CPCL Label Mode (Seznik 632-L58P default for gap stickers), and TSPL Label Mode,
     * or via Android's System Print Manager as a formatted PDF.
     */
    suspend fun printBarcodeLabels(
        context: Context,
        labels: List<BarcodeLabelSpec>,
        settings: CompanySettings?,
        printer: PrinterConfig?,
        paperSize: String = "58MM (2 inch)",
        includePrice: Boolean = true,
        includeBusinessName: Boolean = true,
        thermalProtocol: ThermalBarcodeProtocol = ThermalBarcodeProtocol.ESC_POS,
        stickerSize: StickerLabelSize = BarcodeLabelGenerator.DEFAULT_STICKER_SIZE
    ): String {
        if (labels.isEmpty()) {
            throw IllegalArgumentException("No barcode labels selected to print.")
        }
        val businessName = settings?.businessName?.ifBlank { "SAI INFOTECH" } ?: "SAI INFOTECH"
        val sizeLabel = formatPaperSizeLabel(paperSize)
        val totalCopies = labels.sumOf { it.copies.coerceIn(1, 500) }
        val docTitle = if (labels.size == 1) {
            "Barcode_${labels.first().barcodeValue}"
        } else {
            "Barcodes_${labels.size}_Products"
        }

        if (printer == null) {
            val pdfFile = withContext(Dispatchers.IO) {
                BarcodeLabelGenerator.generateBarcodePdf(
                    context = context,
                    specs = labels,
                    businessName = businessName,
                    paperSize = sizeLabel,
                    includePrice = includePrice,
                    includeBusinessName = includeBusinessName
                )
            }
            withContext(Dispatchers.Main) {
                printPdfViaSystemPrintManager(context, pdfFile, docTitle, sizeLabel)
            }
            return "Opened print dialog ($sizeLabel) for $totalCopies barcode label(s)"
        }

        val effectiveSize = when {
            isThermalPaperSize(paperSize) -> sizeLabel
            isThermalPaperSize(printer.paperSize) -> formatPaperSizeLabel(printer.paperSize)
            printer.type == PrinterType.BLUETOOTH || printer.type == PrinterType.IP -> "58MM (2 inch)"
            else -> formatPaperSizeLabel(printer.paperSize)
        }
        val modeTag = when (thermalProtocol) {
            ThermalBarcodeProtocol.ESC_POS -> "$effectiveSize ESC/POS"
            ThermalBarcodeProtocol.CPCL -> "${stickerSize.label} CPCL"
            ThermalBarcodeProtocol.TSPL -> "${stickerSize.label} TSPL"
        }
        return when (printer.type) {
            PrinterType.WIFI -> {
                if (isThermalPaperSize(effectiveSize) && printer.ipAddress.isNotBlank()) {
                    val bytes = buildThermalBarcodePayload(
                        labels = labels,
                        businessName = businessName,
                        paperSize = effectiveSize,
                        printer = printer,
                        includePrice = includePrice,
                        includeBusinessName = includeBusinessName,
                        thermalProtocol = thermalProtocol,
                        stickerSize = stickerSize
                    )
                    sendOverTcpIp(printer.ipAddress, printer.port, bytes, printer.printerMode)
                    "Printed $totalCopies barcode label(s) ($modeTag) to '${printer.name}'"
                } else {
                    val pdfFile = withContext(Dispatchers.IO) {
                        BarcodeLabelGenerator.generateBarcodePdf(
                            context = context,
                            specs = labels,
                            businessName = businessName,
                            paperSize = sizeLabel,
                            includePrice = includePrice,
                            includeBusinessName = includeBusinessName
                        )
                    }
                    withContext(Dispatchers.Main) {
                        printPdfViaSystemPrintManager(context, pdfFile, docTitle, sizeLabel)
                    }
                    "Sent $totalCopies barcode label(s) ($sizeLabel) to '${printer.name}'"
                }
            }

            PrinterType.IP -> {
                if (printer.ipAddress.isBlank()) {
                    throw IllegalArgumentException("IP address is missing for printer '${printer.name}'.")
                }
                val bytes = buildThermalBarcodePayload(
                    labels = labels,
                    businessName = businessName,
                    paperSize = effectiveSize,
                    printer = printer,
                    includePrice = includePrice,
                    includeBusinessName = includeBusinessName,
                    thermalProtocol = thermalProtocol,
                    stickerSize = stickerSize
                )
                sendOverTcpIp(printer.ipAddress, printer.port, bytes, printer.printerMode)
                "Printed $totalCopies barcode label(s) ($modeTag) to '${printer.name}'"
            }

            PrinterType.BLUETOOTH -> {
                if (printer.bluetoothMac.isBlank()) {
                    throw IllegalArgumentException("Bluetooth MAC address is missing for '${printer.name}'.")
                }
                val bytes = buildThermalBarcodePayload(
                    labels = labels,
                    businessName = businessName,
                    paperSize = effectiveSize,
                    printer = printer,
                    includePrice = includePrice,
                    includeBusinessName = includeBusinessName,
                    thermalProtocol = thermalProtocol,
                    stickerSize = stickerSize
                )
                sendOverBluetooth(context, printer, bytes)
                "Printed $totalCopies barcode label(s) ($modeTag) to '${printer.name}'"
            }
        }
    }

    private fun buildThermalBarcodePayload(
        labels: List<BarcodeLabelSpec>,
        businessName: String,
        paperSize: String,
        printer: PrinterConfig,
        includePrice: Boolean,
        includeBusinessName: Boolean,
        thermalProtocol: ThermalBarcodeProtocol,
        stickerSize: StickerLabelSize
    ): ByteArray {
        return when (thermalProtocol) {
            ThermalBarcodeProtocol.ESC_POS -> buildEscPosBarcodePayload(
                labels = labels,
                businessName = businessName,
                paperSize = paperSize,
                printer = printer,
                includePrice = includePrice,
                includeBusinessName = includeBusinessName
            )
            ThermalBarcodeProtocol.CPCL -> buildCpclBarcodePayload(
                labels = labels,
                businessName = businessName,
                stickerSize = stickerSize,
                includePrice = includePrice,
                includeBusinessName = includeBusinessName
            )
            ThermalBarcodeProtocol.TSPL -> buildTsplBarcodePayload(
                labels = labels,
                businessName = businessName,
                stickerSize = stickerSize,
                includePrice = includePrice,
                includeBusinessName = includeBusinessName
            )
        }
    }

    private fun buildEscPosBarcodePayload(
        labels: List<BarcodeLabelSpec>,
        businessName: String,
        paperSize: String,
        printer: PrinterConfig,
        includePrice: Boolean,
        includeBusinessName: Boolean
    ): ByteArray {
        val widthPx = when {
            is50mmPaperSize(paperSize) -> 360
            is2InchPaperSize(paperSize) -> 384
            else -> 576
        }
        val expanded = mutableListOf<BarcodeLabelSpec>()
        labels.forEach { spec ->
            val copies = spec.copies.coerceIn(1, 200)
            repeat(copies) { expanded.add(spec.copy(copies = 1)) }
        }

        return buildReceiptBytes {
            write(ESC_INIT)
            write(ESC_ALIGN_CENTER)
            expanded.forEachIndexed { idx, spec ->
                val bmp = BarcodeLabelGenerator.renderThermalLabelBitmap(
                    spec = spec,
                    businessName = businessName,
                    paperWidthPx = widthPx,
                    includePrice = includePrice,
                    includeBusinessName = includeBusinessName,
                    drawCutLine = idx < expanded.lastIndex
                )
                try {
                    write(encodeBitmapToGsV0Bands(bmp, bandHeight = 32, threshold = 165))
                } finally {
                    bmp.recycle()
                }
                if (idx < expanded.lastIndex) {
                    writeln("")
                }
            }
            applyFooterControls(printer)
        }
    }

    /**
     * CPCL label protocol (Seznik 632-L58P default for die-cut gap stickers in Label Mode).
     * Uses raw binary CG graphics (1 = black, 0 = white), GAP-SENSE / FORM gap alignment, and copies.
     */
    private fun buildCpclBarcodePayload(
        labels: List<BarcodeLabelSpec>,
        businessName: String,
        stickerSize: StickerLabelSize,
        includePrice: Boolean,
        includeBusinessName: Boolean
    ): ByteArray {
        val widthDots = stickerSize.widthDots203Dpi
        val heightDots = stickerSize.heightDots203Dpi
        val widthBytes = (widthDots + 7) / 8

        val out = ByteArrayOutputStream()
        labels.forEach { spec ->
            val copies = spec.copies.coerceIn(1, 200)
            val bmp = BarcodeLabelGenerator.renderFixedStickerBitmap(
                spec = spec,
                businessName = businessName,
                widthPx = widthDots,
                heightPx = heightDots,
                includePrice = includePrice,
                includeBusinessName = includeBusinessName
            )
            val rawBitmap = try {
                encodeBitmapToRaw1Bit(bmp, invertForTspl = false, threshold = 165)
            } finally {
                bmp.recycle()
            }
            out.write("! 0 200 200 $heightDots $copies\r\n".toByteArray(Charsets.US_ASCII))
            out.write("PAGE-WIDTH $widthDots\r\n".toByteArray(Charsets.US_ASCII))
            out.write("GAP-SENSE\r\n".toByteArray(Charsets.US_ASCII))
            out.write("CG $widthBytes $heightDots 0 0 ".toByteArray(Charsets.US_ASCII))
            out.write(rawBitmap)
            out.write("\r\nFORM\r\nPRINT\r\n".toByteArray(Charsets.US_ASCII))
        }
        return out.toByteArray()
    }

    /**
     * TSPL2 label protocol (supported by Seznik 632-L58P in Label Mode).
     * Uses BITMAP with inverted bit polarity (0 = black, 1 = white) and exact mm SIZE + GAP.
     */
    private fun buildTsplBarcodePayload(
        labels: List<BarcodeLabelSpec>,
        businessName: String,
        stickerSize: StickerLabelSize,
        includePrice: Boolean,
        includeBusinessName: Boolean
    ): ByteArray {
        val widthDots = stickerSize.widthDots203Dpi
        val heightDots = stickerSize.heightDots203Dpi
        val widthBytes = (widthDots + 7) / 8

        val out = ByteArrayOutputStream()
        labels.forEach { spec ->
            val copies = spec.copies.coerceIn(1, 200)
            val bmp = BarcodeLabelGenerator.renderFixedStickerBitmap(
                spec = spec,
                businessName = businessName,
                widthPx = widthDots,
                heightPx = heightDots,
                includePrice = includePrice,
                includeBusinessName = includeBusinessName
            )
            val rawBitmap = try {
                encodeBitmapToRaw1Bit(bmp, invertForTspl = true, threshold = 165)
            } finally {
                bmp.recycle()
            }
            val header = buildString {
                append("SIZE ${stickerSize.widthMm} mm, ${stickerSize.heightMm} mm\r\n")
                append("GAP ${stickerSize.gapMm} mm, 0 mm\r\n")
                append("DIRECTION 1\r\n")
                append("REFERENCE 0,0\r\n")
                append("DENSITY 10\r\n")
                append("CLS\r\n")
                append("BITMAP 0,0,$widthBytes,$heightDots,0,")
            }
            out.write(header.toByteArray(Charsets.US_ASCII))
            out.write(rawBitmap)
            out.write("\r\nPRINT 1,$copies\r\n".toByteArray(Charsets.US_ASCII))
        }
        return out.toByteArray()
    }

    /**
     * Packs an ARGB bitmap into raw 1-bit-per-pixel raster bytes.
     * - CPCL / ESC-POS: 1 = black dot, 0 = white paper, right-edge padding = 0.
     * - TSPL2:          0 = black dot, 1 = white paper, right-edge padding = 1.
     */
    internal fun encodeBitmapToRaw1Bit(
        bitmap: Bitmap,
        invertForTspl: Boolean,
        threshold: Int = 165
    ): ByteArray {
        val width = bitmap.width
        val height = bitmap.height
        val widthBytes = (width + 7) / 8
        val result = ByteArray(widthBytes * height)
        val rowPixels = IntArray(width)
        var outIndex = 0

        for (y in 0 until height) {
            bitmap.getPixels(rowPixels, 0, width, 0, y, width, 1)
            for (bx in 0 until widthBytes) {
                var byteVal = if (invertForTspl) 0xFF else 0x00
                for (bit in 0 until 8) {
                    val x = bx * 8 + bit
                    if (x < width) {
                        val c = rowPixels[x]
                        val r = (c shr 16) and 0xFF
                        val g = (c shr 8) and 0xFF
                        val b = c and 0xFF
                        val lum = (0.299 * r + 0.587 * g + 0.114 * b)
                        val isBlack = lum < threshold
                        val mask = 1 shl (7 - bit)
                        if (invertForTspl) {
                            if (isBlack) byteVal = byteVal and mask.inv()
                        } else {
                            if (isBlack) byteVal = byteVal or mask
                        }
                    }
                }
                result[outIndex++] = byteVal.toByte()
            }
        }
        return result
    }

    suspend fun testPrint(
        context: Context,
        printer: PrinterConfig,
        settings: CompanySettings?
    ): String {
        appResources = context.applicationContext.resources
        val sizeLabel = formatPaperSizeLabel(printer.paperSize)
        return when (printer.type) {
            PrinterType.WIFI -> {
                if (isThermalPaperSize(printer.paperSize) && printer.ipAddress.isNotBlank()) {
                    val bytes = buildTestPayload(printer, settings)
                    sendOverTcpIp(printer.ipAddress, printer.port, bytes, printer.printerMode)
                    "Test receipt printed on '${printer.name}'"
                } else {
                    val pdfFile = withContext(Dispatchers.IO) {
                        generateTestPagePdf(context, printer, settings)
                    }
                    withContext(Dispatchers.Main) {
                        printPdfViaSystemPrintManager(context, pdfFile, "TestPrint_${printer.name}", sizeLabel)
                    }
                    "Opened Wi-Fi print preview ($sizeLabel) for '${printer.name}'"
                }
            }

            PrinterType.IP -> {
                if (printer.ipAddress.isBlank()) {
                    throw IllegalArgumentException("IP address is missing for '${printer.name}'.")
                }
                val bytes = buildTestPayload(printer, settings)
                sendOverTcpIp(printer.ipAddress, printer.port, bytes, printer.printerMode)
                "Test receipt printed on '${printer.name}' (${printer.ipAddress}:${printer.port})"
            }

            PrinterType.BLUETOOTH -> {
                if (printer.bluetoothMac.isBlank()) {
                    throw IllegalArgumentException("Bluetooth MAC address is missing for '${printer.name}'.")
                }
                val bytes = buildTestPayload(printer, settings)
                sendOverBluetooth(context, printer, bytes)
                "Test receipt printed on '${printer.name}'"
            }
        }
    }

    /**
     * CONFIG-1 and IMAGE modes render the crisp 203 DPI receipt with Company Logo,
     * ₹ Rupee symbol, and exact 4-column ITEM/QTY/PRICE/TOTAL alignment matching the reference slip.
     * CONFIG-2 uses pure ESC/POS text with the Company Logo printed as raster on top.
     */
    private fun useFullBitmapReceipt(printer: PrinterConfig): Boolean {
        return !printer.printerMode.equals("CONFIG-2", ignoreCase = true)
    }

    private fun buildInvoicePayload(
        data: InvoiceWithItems,
        settings: CompanySettings?,
        printer: PrinterConfig
    ): ByteArray {
        return if (useFullBitmapReceipt(printer)) {
            val inv = data.invoice
            buildReceiptBitmapEscPos(
                settings = settings,
                printer = printer,
                docTitle = if (inv.isCancelled) "CANCELLED INVOICE" else "INVOICE",
                dateTimeLine = formatReceiptDateTime(inv.date),
                docNumberLine = "Invoice ${inv.invoiceNumber}",
                extraLine = null,
                customerName = inv.customerName,
                customerAddress = inv.customerAddress,
                customerPhone = inv.customerMobile,
                customerGstin = inv.customerGstin,
                items = data.items.map {
                    ThermalLineItem(
                        name = it.productName,
                        qty = it.quantity,
                        rate = it.rate,
                        amount = max(0.0, (it.quantity * it.rate) - it.discountAmount),
                        gstRate = it.gstRate
                    )
                },
                stateType = inv.stateType,
                subTotal = max(0.0, inv.subTotal - inv.totalDiscount),
                discount = inv.totalDiscount,
                cgst = inv.cgstAmount,
                sgst = inv.sgstAmount,
                igst = inv.igstAmount,
                grandTotal = inv.grandTotal,
                paymentMode = inv.paymentMode.ifBlank { "Cash" },
                includeUpiQr = true,
                upiAmount = inv.grandTotal,
                upiNote = inv.invoiceNumber
            )
        } else {
            buildInvoiceEscPos(data, settings, printer)
        }
    }

    private fun buildQuotationPayload(
        data: QuotationWithItems,
        settings: CompanySettings?,
        printer: PrinterConfig
    ): ByteArray {
        return if (useFullBitmapReceipt(printer)) {
            val quo = data.quotation
            buildReceiptBitmapEscPos(
                settings = settings,
                printer = printer,
                docTitle = "QUOTATION",
                dateTimeLine = formatReceiptDateTime(quo.date),
                docNumberLine = "Quote ${quo.quotationNumber}",
                extraLine = "Valid Until: ${BillingFormatUtils.formatBillDate(quo.validityDate)}",
                customerName = quo.customerName,
                customerAddress = quo.customerAddress,
                customerPhone = quo.customerMobile,
                customerGstin = quo.customerGstin,
                items = data.items.map {
                    ThermalLineItem(
                        name = it.productName,
                        qty = it.quantity,
                        rate = it.rate,
                        amount = max(0.0, (it.quantity * it.rate) - it.discountAmount),
                        gstRate = it.gstRate
                    )
                },
                stateType = quo.stateType,
                subTotal = max(0.0, quo.subTotal - quo.totalDiscount),
                discount = quo.totalDiscount,
                cgst = quo.cgstAmount,
                sgst = quo.sgstAmount,
                igst = quo.igstAmount,
                grandTotal = quo.grandTotal,
                paymentMode = null,
                includeUpiQr = true,
                upiAmount = null,
                upiNote = quo.quotationNumber
            )
        } else {
            buildQuotationEscPos(data, settings, printer)
        }
    }

    private fun buildTestPayload(printer: PrinterConfig, settings: CompanySettings?): ByteArray {
        return if (useFullBitmapReceipt(printer)) {
            buildReceiptBitmapEscPos(
                settings = settings,
                printer = printer,
                docTitle = "TEST PRINT",
                dateTimeLine = formatReceiptDateTime(System.currentTimeMillis()),
                docNumberLine = "Printer: ${printer.name}",
                extraLine = "${formatPaperSizeLabel(printer.paperSize)} • ${printer.printerMode}",
                customerName = "",
                customerAddress = "",
                customerPhone = "",
                customerGstin = "",
                items = listOf(
                    ThermalLineItem(
                        name = "Sample Item",
                        qty = 1.0,
                        rate = 100.0,
                        amount = 100.0,
                        gstRate = 0.0
                    )
                ),
                stateType = StateType.INTRA_STATE,
                subTotal = 100.0,
                discount = 0.0,
                cgst = 0.0,
                sgst = 0.0,
                igst = 0.0,
                grandTotal = 100.0,
                paymentMode = "Cash",
                includeUpiQr = false
            )
        } else {
            buildTestEscPos(printer, settings)
        }
    }

    private fun formatReceiptDateTime(millis: Long): String {
        val formatter = SimpleDateFormat("dd-MM-yyyy h:mm a", Locale.US)
        return formatter.format(Date(millis))
    }

    private fun findActivity(context: Context): Activity? {
        var current = context
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return null
    }

    private fun printPdfViaSystemPrintManager(
        context: Context,
        pdfFile: File,
        jobName: String,
        paperSize: String = "A4"
    ) {
        val activity = findActivity(context)
            ?: throw IllegalStateException("Unable to open print dialog from current context.")
        val printManager = activity.getSystemService(Context.PRINT_SERVICE) as? PrintManager
            ?: throw IllegalStateException("Android Print Service is not available on this device.")
        val adapter = PdfFilePrintDocumentAdapter(pdfFile, jobName)
        val norm = paperSize.trim().uppercase(Locale.US)
        val mediaSize = when {
            norm == "A5" -> PrintAttributes.MediaSize.ISO_A5
            norm.startsWith("80MM") -> PrintAttributes.MediaSize("THERMAL_80MM", "80MM (3 inch)", 3150, 8000)
            norm.startsWith("50MM") -> PrintAttributes.MediaSize("THERMAL_50MM", "50MM (2 inch)", 1970, 8000)
            norm.startsWith("58MM") -> PrintAttributes.MediaSize("THERMAL_58MM", "58MM (2 inch)", 2280, 8000)
            else -> PrintAttributes.MediaSize.ISO_A4
        }
        val attributes = PrintAttributes.Builder()
            .setMediaSize(mediaSize)
            .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
            .build()
        printManager.print(jobName, adapter, attributes)
    }

    private suspend fun sendOverTcpIp(
        ipAddress: String,
        port: Int,
        data: ByteArray,
        printerMode: String
    ) = withContext(Dispatchers.IO) {
        val safePort = port.takeIf { it in 1..65535 } ?: 9100
        Socket().use { socket ->
            socket.connect(InetSocketAddress(ipAddress.trim(), safePort), SOCKET_TIMEOUT_MS)
            socket.soTimeout = SOCKET_TIMEOUT_MS
            val out = socket.getOutputStream()
            writeChunked(out, data, slowMode = printerMode.equals("CONFIG-2", ignoreCase = true))
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun sendOverBluetooth(
        context: Context,
        printer: PrinterConfig,
        data: ByteArray
    ) = withContext(Dispatchers.IO) {
        if (!hasBluetoothConnectPermission(context)) {
            throw SecurityException("Bluetooth permission is required. Please allow Nearby Devices permission.")
        }
        val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = btManager?.adapter
            ?: throw IllegalStateException("Bluetooth is not supported on this device.")
        if (!adapter.isEnabled) {
            throw IllegalStateException("Bluetooth is turned OFF. Please enable Bluetooth and try again.")
        }

        val normalizedMac = printer.bluetoothMac.trim().uppercase(Locale.US)
        val slowMode = printer.printerMode.equals("CONFIG-2", ignoreCase = true)

        var socket = obtainBluetoothSocket(adapter, normalizedMac, reuseExisting = !printer.disconnectAfterPrint)
        try {
            writeChunked(socket.outputStream, data, slowMode = slowMode)
        } catch (_: IOException) {
            closeCachedBluetoothSocket()
            socket = connectBluetoothWithFallback(adapter, normalizedMac)
            if (!printer.disconnectAfterPrint) {
                synchronized(btLock) {
                    cachedBtMac = normalizedMac
                    cachedBtSocket = socket
                }
            }
            writeChunked(socket.outputStream, data, slowMode = slowMode)
        } finally {
            if (printer.disconnectAfterPrint) {
                delay(500L)
                try {
                    socket.close()
                } catch (_: Exception) {
                }
                synchronized(btLock) {
                    if (cachedBtSocket === socket) {
                        cachedBtSocket = null
                        cachedBtMac = null
                    }
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun obtainBluetoothSocket(
        adapter: BluetoothAdapter,
        mac: String,
        reuseExisting: Boolean
    ): BluetoothSocket {
        if (reuseExisting) {
            synchronized(btLock) {
                val existing = cachedBtSocket
                if (existing != null && cachedBtMac == mac && existing.isConnected) {
                    return existing
                }
            }
        }
        closeCachedBluetoothSocket()
        val fresh = connectBluetoothWithFallback(adapter, mac)
        if (reuseExisting) {
            synchronized(btLock) {
                cachedBtMac = mac
                cachedBtSocket = fresh
            }
        }
        return fresh
    }

    private fun closeCachedBluetoothSocket() {
        synchronized(btLock) {
            try {
                cachedBtSocket?.close()
            } catch (_: Exception) {
            }
            cachedBtSocket = null
            cachedBtMac = null
        }
    }

    @SuppressLint("MissingPermission")
    private fun connectBluetoothWithFallback(adapter: BluetoothAdapter, mac: String): BluetoothSocket {
        try {
            if (adapter.isDiscovering) adapter.cancelDiscovery()
        } catch (_: Exception) {
        }

        val device: BluetoothDevice = adapter.getRemoteDevice(mac)
        val errors = mutableListOf<String>()

        try {
            val s = device.createRfcommSocketToServiceRecord(SPP_UUID)
            s.connect()
            return s
        } catch (e: Exception) {
            errors.add(e.localizedMessage ?: "SPP failed")
        }

        try {
            val s = device.createInsecureRfcommSocketToServiceRecord(SPP_UUID)
            s.connect()
            return s
        } catch (e: Exception) {
            errors.add(e.localizedMessage ?: "Insecure SPP failed")
        }

        try {
            val method = device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
            val s = method.invoke(device, 1) as BluetoothSocket
            s.connect()
            return s
        } catch (e: Exception) {
            errors.add(e.localizedMessage ?: "Channel 1 failed")
        }

        throw IOException(
            "Unable to connect to Bluetooth printer ($mac). Make sure printer is ON and paired. (${errors.lastOrNull()})"
        )
    }

    private suspend fun writeChunked(out: OutputStream, data: ByteArray, slowMode: Boolean) =
        withContext(Dispatchers.IO) {
            val chunkSize = if (slowMode) 64 else 192
            val pauseMs = if (slowMode) 40L else 18L
            var offset = 0
            while (offset < data.size) {
                val len = minOf(chunkSize, data.size - offset)
                out.write(data, offset, len)
                out.flush()
                offset += len
                if (offset < data.size) {
                    delay(pauseMs)
                }
            }
            out.flush()
        }

    private fun charWidthFor(printer: PrinterConfig): Int {
        val is2Inch = is2InchPaperSize(printer.paperSize)
        return when (printer.fontSize.lowercase(Locale.US)) {
            "small" -> if (is2Inch) 42 else 64
            else -> if (is2Inch) 32 else 48
        }
    }

    private fun ByteArrayOutputStream.applyBaseFont(printer: PrinterConfig) {
        when (printer.fontSize.lowercase(Locale.US)) {
            "small" -> {
                write(ESC_NORMAL_SIZE)
                write(ESC_FONT_B)
            }
            "large" -> {
                write(ESC_FONT_A)
                write(ESC_DOUBLE_HEIGHT_ON)
            }
            else -> {
                write(ESC_FONT_A)
                write(ESC_NORMAL_SIZE)
            }
        }
    }

    private fun ByteArrayOutputStream.applyFooterControls(printer: PrinterConfig) {
        if (printer.openCashDrawer) {
            write(ESC_CASH_DRAWER)
        }
        writeln("")
        writeln("")
        writeln("")
        if (printer.autoCut) {
            write(ESC_FEED_AND_CUT)
        } else {
            writeln("")
        }
    }

    private fun resolveLogoBitmap(settings: CompanySettings?): Bitmap? {
        val custom = settings?.logoPath?.let { path ->
            val file = File(path)
            if (file.exists()) BitmapFactory.decodeFile(file.absolutePath) else null
        }
        return custom ?: appResources?.let { BitmapFactory.decodeResource(it, R.drawable.sai_infotech_logo) }
    }

    private fun ByteArrayOutputStream.writeLogoIfAvailable(settings: CompanySettings?, printer: PrinterConfig) {
        val rawLogo = resolveLogoBitmap(settings) ?: return
        val headWidthPx = if (is2InchPaperSize(printer.paperSize)) 384 else 576
        val maxLogoW = if (is2InchPaperSize(printer.paperSize)) 200 else 280
        val maxLogoH = if (is2InchPaperSize(printer.paperSize)) 110 else 140
        val dithered = prepareMonochromeLogo(rawLogo, headWidthPx, maxLogoW, maxLogoH)
        rawLogo.recycle()
        write(ESC_ALIGN_CENTER)
        write(encodeBitmapToGsV0Bands(dithered, bandHeight = 32))
        dithered.recycle()
        writeln("")
    }

    private fun ByteArrayOutputStream.writeUpiQrIfAvailable(
        settings: CompanySettings?,
        printer: PrinterConfig,
        amount: Double?,
        note: String?
    ) {
        if (!UpiQrHelper.hasUpiDisplayContent(settings) || settings == null) return
        val headWidthPx = if (is2InchPaperSize(printer.paperSize)) 384 else 576
        val qrDrawSize = if (is2InchPaperSize(printer.paperSize)) 200 else 240
        write(ESC_ALIGN_CENTER)
        writeln("Scan & Pay via UPI")
        val rawQr = UpiQrHelper.resolveUpiQrBitmap(
            settings = settings,
            amount = amount,
            note = note,
            sizePx = qrDrawSize
        )
        if (rawQr != null) {
            val canvasBmp = createBitmap(headWidthPx, qrDrawSize + 12, Bitmap.Config.ARGB_8888)
            val c = Canvas(canvasBmp)
            c.drawColor(Color.WHITE)
            val qrLeft = (headWidthPx - qrDrawSize) / 2f
            c.drawBitmap(
                rawQr,
                null,
                RectF(qrLeft, 6f, qrLeft + qrDrawSize, 6f + qrDrawSize),
                Paint().apply { isFilterBitmap = false }
            )
            rawQr.recycle()
            write(encodeBitmapToGsV0Bands(canvasBmp, bandHeight = 32, threshold = 155))
            canvasBmp.recycle()
        }
        if (settings.upiId.isNotBlank()) {
            writeln("UPI: ${settings.upiId.trim()}")
        }
    }

    private fun buildInvoiceEscPos(
        data: InvoiceWithItems,
        settings: CompanySettings?,
        printer: PrinterConfig
    ): ByteArray {
        val inv = data.invoice
        val width = charWidthFor(printer)
        val businessName = settings?.businessName?.ifBlank { "SAI INFOTECH" } ?: "SAI INFOTECH"
        val businessAddress = settings?.address.orEmpty()
        val businessPhone = settings?.phone.orEmpty()
        val businessEmail = settings?.email.orEmpty()
        val businessGstin = settings?.gstin.orEmpty()
        val taxableSubTotal = max(0.0, inv.subTotal - inv.totalDiscount)
        val uniformRate = BillingFormatUtils.uniformGstRate(data.items.map { it.gstRate })

        return buildReceiptBytes {
            write(ESC_INIT)
            writeLogoIfAvailable(settings, printer)
            write(ESC_ALIGN_CENTER)
            write(ESC_BOLD_ON)
            write(if (is2InchPaperSize(printer.paperSize)) ESC_DOUBLE_HEIGHT_ON else ESC_DOUBLE_BOTH_ON)
            writeln(businessName.uppercase(Locale.US))
            write(ESC_BOLD_OFF)
            applyBaseFont(printer)

            if (businessAddress.isNotBlank()) {
                wrapPlain(businessAddress.uppercase(Locale.US), width).forEach { writeln(it) }
            }
            if (businessPhone.isNotBlank()) writeln("Tel: $businessPhone")
            if (businessEmail.isNotBlank()) writeln("Email: $businessEmail")
            if (businessGstin.isNotBlank()) writeln("GSTIN: $businessGstin")

            writeln("")
            write(ESC_BOLD_ON)
            writeln(if (inv.isCancelled) "CANCELLED INVOICE" else "INVOICE")
            write(ESC_BOLD_OFF)

            write(ESC_ALIGN_LEFT)
            writeln(formatReceiptDateTime(inv.date))
            writeln("Invoice ${inv.invoiceNumber}")
            if (inv.customerName.isNotBlank()) writeln("Bill To: ${inv.customerName}")
            if (inv.customerMobile.isNotBlank()) writeln("Ph: ${inv.customerMobile}")
            if (inv.customerGstin.isNotBlank()) writeln("GSTIN: ${inv.customerGstin}")
            writeln(separator(width, '-'))

            write(ESC_BOLD_ON)
            writeln(twoCol("ITEM   QTY   PRICE", "TOTAL", width))
            write(ESC_BOLD_OFF)
            writeln(separator(width, '-'))

            data.items.forEach { item ->
                val taxable = max(0.0, (item.quantity * item.rate) - item.discountAmount)
                wrapPlain(item.productName, width).forEach { writeln(it) }
                val left = "       ${BillingFormatUtils.formatQuantity(item.quantity)}     ${formatCompactAmount(item.rate)}"
                writeln(twoCol(left, formatCompactAmount(taxable), width))
            }

            writeln(separator(width, '-'))
            write(ESC_BOLD_ON)
            writeln(twoCol("", "Rs.${formatPlainAmount(taxableSubTotal)}", width))
            write(ESC_BOLD_OFF)
            writeln(separator(width, '-'))

            writeln(twoCol("Items :", data.items.size.toString(), width))
            writeln(twoCol("Sub Total :", "Rs.${formatPlainAmount(taxableSubTotal)}", width))
            if (inv.totalDiscount > 0.0) {
                writeln(twoCol("Discount :", "-Rs.${formatPlainAmount(inv.totalDiscount)}", width))
            }
            if (inv.stateType == StateType.INTRA_STATE) {
                if (inv.cgstAmount > 0.0 || inv.sgstAmount > 0.0) {
                    val halfLabel = uniformRate?.let { " (${BillingFormatUtils.formatRatePercent(it / 2.0)})" }.orEmpty()
                    writeln(twoCol("CGST$halfLabel :", "Rs.${formatPlainAmount(inv.cgstAmount)}", width))
                    writeln(twoCol("SGST$halfLabel :", "Rs.${formatPlainAmount(inv.sgstAmount)}", width))
                }
            } else if (inv.igstAmount > 0.0) {
                val igstLabel = uniformRate?.let { " (${BillingFormatUtils.formatRatePercent(it)})" }.orEmpty()
                writeln(twoCol("IGST$igstLabel :", "Rs.${formatPlainAmount(inv.igstAmount)}", width))
            }

            writeln("")
            write(ESC_ALIGN_CENTER)
            write(ESC_BOLD_ON)
            write(ESC_DOUBLE_HEIGHT_ON)
            writeln("Total : Rs.${formatPlainAmount(inv.grandTotal)}")
            write(ESC_BOLD_OFF)
            applyBaseFont(printer)
            writeln("Payment Mode")
            writeln("${inv.paymentMode.ifBlank { "Cash" }} : ${formatPlainAmount(inv.grandTotal)}")
            writeUpiQrIfAvailable(settings, printer, amount = inv.grandTotal, note = inv.invoiceNumber)
            writeln(separator(width, '-'))
            writeln("Thank You")
            applyFooterControls(printer)
        }
    }

    private fun buildQuotationEscPos(
        data: QuotationWithItems,
        settings: CompanySettings?,
        printer: PrinterConfig
    ): ByteArray {
        val quo = data.quotation
        val width = charWidthFor(printer)
        val businessName = settings?.businessName?.ifBlank { "SAI INFOTECH" } ?: "SAI INFOTECH"
        val businessAddress = settings?.address.orEmpty()
        val businessPhone = settings?.phone.orEmpty()
        val businessEmail = settings?.email.orEmpty()
        val businessGstin = settings?.gstin.orEmpty()
        val taxableSubTotal = max(0.0, quo.subTotal - quo.totalDiscount)
        val uniformRate = BillingFormatUtils.uniformGstRate(data.items.map { it.gstRate })

        return buildReceiptBytes {
            write(ESC_INIT)
            writeLogoIfAvailable(settings, printer)
            write(ESC_ALIGN_CENTER)
            write(ESC_BOLD_ON)
            write(if (is2InchPaperSize(printer.paperSize)) ESC_DOUBLE_HEIGHT_ON else ESC_DOUBLE_BOTH_ON)
            writeln(businessName.uppercase(Locale.US))
            write(ESC_BOLD_OFF)
            applyBaseFont(printer)

            if (businessAddress.isNotBlank()) {
                wrapPlain(businessAddress.uppercase(Locale.US), width).forEach { writeln(it) }
            }
            if (businessPhone.isNotBlank()) writeln("Tel: $businessPhone")
            if (businessEmail.isNotBlank()) writeln("Email: $businessEmail")
            if (businessGstin.isNotBlank()) writeln("GSTIN: $businessGstin")

            writeln("")
            write(ESC_BOLD_ON)
            writeln("QUOTATION")
            write(ESC_BOLD_OFF)

            write(ESC_ALIGN_LEFT)
            writeln(formatReceiptDateTime(quo.date))
            writeln("Quote ${quo.quotationNumber}")
            writeln("Valid Until: ${BillingFormatUtils.formatBillDate(quo.validityDate)}")
            if (quo.customerName.isNotBlank()) writeln("To: ${quo.customerName}")
            if (quo.customerMobile.isNotBlank()) writeln("Ph: ${quo.customerMobile}")
            if (quo.customerGstin.isNotBlank()) writeln("GSTIN: ${quo.customerGstin}")
            writeln(separator(width, '-'))

            write(ESC_BOLD_ON)
            writeln(twoCol("ITEM   QTY   PRICE", "TOTAL", width))
            write(ESC_BOLD_OFF)
            writeln(separator(width, '-'))

            data.items.forEach { item ->
                val taxable = max(0.0, (item.quantity * item.rate) - item.discountAmount)
                wrapPlain(item.productName, width).forEach { writeln(it) }
                val left = "       ${BillingFormatUtils.formatQuantity(item.quantity)}     ${formatCompactAmount(item.rate)}"
                writeln(twoCol(left, formatCompactAmount(taxable), width))
            }

            writeln(separator(width, '-'))
            write(ESC_BOLD_ON)
            writeln(twoCol("", "Rs.${formatPlainAmount(taxableSubTotal)}", width))
            write(ESC_BOLD_OFF)
            writeln(separator(width, '-'))

            writeln(twoCol("Items :", data.items.size.toString(), width))
            writeln(twoCol("Sub Total :", "Rs.${formatPlainAmount(taxableSubTotal)}", width))
            if (quo.totalDiscount > 0.0) {
                writeln(twoCol("Discount :", "-Rs.${formatPlainAmount(quo.totalDiscount)}", width))
            }
            if (quo.stateType == StateType.INTRA_STATE) {
                if (quo.cgstAmount > 0.0 || quo.sgstAmount > 0.0) {
                    val halfLabel = uniformRate?.let { " (${BillingFormatUtils.formatRatePercent(it / 2.0)})" }.orEmpty()
                    writeln(twoCol("CGST$halfLabel :", "Rs.${formatPlainAmount(quo.cgstAmount)}", width))
                    writeln(twoCol("SGST$halfLabel :", "Rs.${formatPlainAmount(quo.sgstAmount)}", width))
                }
            } else if (quo.igstAmount > 0.0) {
                val igstLabel = uniformRate?.let { " (${BillingFormatUtils.formatRatePercent(it)})" }.orEmpty()
                writeln(twoCol("IGST$igstLabel :", "Rs.${formatPlainAmount(quo.igstAmount)}", width))
            }

            writeln("")
            write(ESC_ALIGN_CENTER)
            write(ESC_BOLD_ON)
            write(ESC_DOUBLE_HEIGHT_ON)
            writeln("Total : Rs.${formatPlainAmount(quo.grandTotal)}")
            write(ESC_BOLD_OFF)
            applyBaseFont(printer)
            writeUpiQrIfAvailable(settings, printer, amount = null, note = quo.quotationNumber)
            writeln(separator(width, '-'))
            writeln("Thank You")
            applyFooterControls(printer)
        }
    }

    private fun buildTestEscPos(printer: PrinterConfig, settings: CompanySettings?): ByteArray {
        val width = charWidthFor(printer)
        val businessName = settings?.businessName?.ifBlank { "SAI INFOTECH" } ?: "SAI INFOTECH"
        return buildReceiptBytes {
            write(ESC_INIT)
            writeLogoIfAvailable(settings, printer)
            write(ESC_ALIGN_CENTER)
            write(ESC_BOLD_ON)
            write(ESC_DOUBLE_HEIGHT_ON)
            writeln(businessName.uppercase(Locale.US))
            write(ESC_BOLD_OFF)
            applyBaseFont(printer)
            writeln(separator(width, '-'))
            writeln("PRINTER TEST PAGE")
            writeln(separator(width, '-'))
            write(ESC_ALIGN_LEFT)
            writeln("Printer : ${printer.name}")
            writeln("Size    : ${formatPaperSizeLabel(printer.paperSize)}")
            writeln("Mode    : ${printer.printerMode}")
            writeln("Font    : ${printer.fontSize}")
            writeln(separator(width, '-'))
            write(ESC_ALIGN_CENTER)
            writeln("Thank You")
            applyFooterControls(printer)
        }
    }

    private data class ThermalLineItem(
        val name: String,
        val qty: Double,
        val rate: Double,
        val amount: Double,
        val gstRate: Double
    )

    /**
     * Renders a razor-sharp 203 DPI thermal receipt matching the 50mm/58mm/80mm reference layout:
     *   - Centered Company Logo (Floyd-Steinberg dithered for clean thermal shading)
     *   - Centered Business Name, Address, Tel, Email, GSTIN
     *   - Centered INVOICE / QUOTATION heading
     *   - Date/Time + Invoice Number + Customer Details
     *   - Dashed dividers + exact 4-column table (ITEM | QTY | PRICE | TOTAL)
     *   - Right-aligned Sub Total / Items / GST block
     *   - Centered big Total : ₹ ...
     *   - Centered Payment Mode + Thank You
     *
     * Encoded as 32-row GS v 0 horizontal bands so Seznik 50mm/58mm printers never drop buffer data.
     */
    private fun buildReceiptBitmapEscPos(
        settings: CompanySettings?,
        printer: PrinterConfig,
        docTitle: String,
        dateTimeLine: String,
        docNumberLine: String,
        extraLine: String?,
        customerName: String,
        customerAddress: String,
        customerPhone: String,
        customerGstin: String,
        items: List<ThermalLineItem>,
        stateType: StateType,
        subTotal: Double,
        discount: Double,
        cgst: Double,
        sgst: Double,
        igst: Double,
        grandTotal: Double,
        paymentMode: String?,
        includeUpiQr: Boolean = true,
        upiAmount: Double? = null,
        upiNote: String? = null
    ): ByteArray {
        val is2Inch = is2InchPaperSize(printer.paperSize)
        val is50mm = is50mmPaperSize(printer.paperSize)
        val headWidthPx = if (is2Inch) 384 else 576
        // 50mm 2-inch roll uses generous 18px side margins inside the 384px print head for crisp centering
        val pad = when {
            is50mm -> 18f
            is2Inch -> 12f
            else -> 16f
        }
        val leftX = pad
        val rightX = headWidthPx - pad
        val contentW = rightX - leftX
        val centerX = headWidthPx / 2f

        val fontScale = when (printer.fontSize.lowercase(Locale.US)) {
            "small" -> 0.88f
            "large" -> 1.14f
            else -> 1.0f
        }
        val base = (if (is2Inch) 20f else 25f) * fontScale

        val businessTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = (if (is2Inch) 31f else 38f) * fontScale
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val headerSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = (if (is2Inch) 19f else 23f) * fontScale
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
        }
        val emailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = (if (is2Inch) 16.5f else 20f) * fontScale
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
        }
        val docTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = (if (is2Inch) 25f else 30f) * fontScale
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = (if (is2Inch) 18.5f else 22f) * fontScale
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val metaBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = (if (is2Inch) 20.5f else 24f) * fontScale
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val colHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = (if (is2Inch) 19.5f else 23f) * fontScale
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val colHeaderCenterPaint = Paint(colHeaderPaint).apply { textAlign = Paint.Align.CENTER }
        val colHeaderRightPaint = Paint(colHeaderPaint).apply { textAlign = Paint.Align.RIGHT }

        val itemNamePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = base
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val cellCenterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = base
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
        }
        val cellRightPaint = Paint(cellCenterPaint).apply { textAlign = Paint.Align.RIGHT }
        val subtotalRightBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = (if (is2Inch) 22f else 26f) * fontScale
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        val summaryLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = (if (is2Inch) 19f else 22f) * fontScale
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            textAlign = Paint.Align.RIGHT
        }
        val summaryValuePaint = Paint(summaryLabelPaint)
        val grandTotalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = (if (is2Inch) 28f else 34f) * fontScale
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val centerRegularPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = (if (is2Inch) 19.5f else 23f) * fontScale
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
        }
        val dashedLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            strokeWidth = 2f
            style = Paint.Style.STROKE
            pathEffect = DashPathEffect(floatArrayOf(8f, 7f), 0f)
        }

        // Load company logo for thermal top header (custom or built-in SAI INFOTECH logo)
        val rawLogo: Bitmap? = resolveLogoBitmap(settings)
        val ditheredLogo: Bitmap? = rawLogo?.let { logo ->
            val maxW = if (is2Inch) 210 else 280
            val maxH = if (is2Inch) 125 else 155
            prepareMonochromeLogo(logo, headWidthPx, maxW, maxH).also { logo.recycle() }
        }

        val businessName = (settings?.businessName?.ifBlank { "SAI INFOTECH" } ?: "SAI INFOTECH").uppercase(Locale.US)
        val businessAddress = settings?.address.orEmpty()
        val businessPhone = settings?.phone.orEmpty()
        val businessEmail = settings?.email.orEmpty()
        val businessGstin = settings?.gstin.orEmpty()

        val hasUpi = includeUpiQr && UpiQrHelper.hasUpiDisplayContent(settings)
        val lineH = base + 9f
        val estimatedHeight = 900 + (if (hasUpi) 340 else 0) + items.size * (lineH * 3.2f).roundToInt()
        val textBitmap = createBitmap(headWidthPx, estimatedHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(textBitmap)
        canvas.drawColor(Color.WHITE)

        var y = 16f

        // 1. Centered Business Name (wrapped cleanly)
        wrapCanvasText(businessName, businessTitlePaint, contentW).forEach { line ->
            y += businessTitlePaint.textSize
            canvas.drawText(line, centerX, y, businessTitlePaint)
            y += 6f
        }

        // 2. Address, Tel, Email, GSTIN (centered)
        y += 4f
        if (businessAddress.isNotBlank()) {
            wrapCanvasText(businessAddress.uppercase(Locale.US), headerSubPaint, contentW).forEach { line ->
                y += headerSubPaint.textSize + 5f
                canvas.drawText(line, centerX, y, headerSubPaint)
            }
        }
        if (businessPhone.isNotBlank()) {
            y += headerSubPaint.textSize + 6f
            canvas.drawText("Tel: $businessPhone", centerX, y, headerSubPaint)
        }
        if (businessEmail.isNotBlank()) {
            wrapCanvasText("Email: $businessEmail", emailPaint, contentW).forEach { line ->
                y += emailPaint.textSize + 5f
                canvas.drawText(line, centerX, y, emailPaint)
            }
        }
        if (businessGstin.isNotBlank()) {
            y += emailPaint.textSize + 5f
            canvas.drawText("GSTIN: $businessGstin", centerX, y, emailPaint)
        }

        // 3. Centered INVOICE / QUOTATION heading
        y += 14f + docTitlePaint.textSize
        canvas.drawText(docTitle, centerX, y, docTitlePaint)
        y += 16f

        // 4. Date/Time, Invoice Number & Customer Info (left-aligned)
        y += metaPaint.textSize + 4f
        canvas.drawText(dateTimeLine, leftX, y, metaPaint)

        y += metaBoldPaint.textSize + 6f
        canvas.drawText(docNumberLine, leftX, y, metaBoldPaint)

        if (!extraLine.isNullOrBlank()) {
            y += metaPaint.textSize + 5f
            canvas.drawText(extraLine, leftX, y, metaPaint)
        }

        val cleanCustomer = customerName.trim()
        if (cleanCustomer.isNotBlank() && !cleanCustomer.equals("Walk-in Customer", ignoreCase = true)) {
            y += metaPaint.textSize + 5f
            canvas.drawText("Bill To: $cleanCustomer", leftX, y, metaPaint)
            if (customerAddress.isNotBlank()) {
                wrapCanvasText(customerAddress, metaPaint, contentW).forEach { line ->
                    y += metaPaint.textSize + 4f
                    canvas.drawText(line, leftX, y, metaPaint)
                }
            }
            if (customerPhone.isNotBlank()) {
                y += metaPaint.textSize + 4f
                canvas.drawText("Ph: $customerPhone", leftX, y, metaPaint)
            }
            if (customerGstin.isNotBlank()) {
                y += metaPaint.textSize + 4f
                canvas.drawText("GSTIN: $customerGstin", leftX, y, metaPaint)
            }
        }

        // 5. 4-Column Table Header: ITEM | QTY | PRICE | TOTAL
        val qtyCenterX = leftX + contentW * 0.42f
        val priceCenterX = leftX + contentW * 0.67f
        val totalRightX = rightX

        y += 12f
        canvas.drawLine(leftX, y, rightX, y, dashedLinePaint)
        y += colHeaderPaint.textSize + 8f
        canvas.drawText("ITEM", leftX, y, colHeaderPaint)
        canvas.drawText("QTY", qtyCenterX, y, colHeaderCenterPaint)
        canvas.drawText("PRICE", priceCenterX, y, colHeaderCenterPaint)
        canvas.drawText("TOTAL", totalRightX, y, colHeaderRightPaint)
        y += 10f
        canvas.drawLine(leftX, y, rightX, y, dashedLinePaint)

        // 6. Item Rows (Name on row 1, QTY / PRICE / TOTAL aligned cleanly on row 2)
        items.forEach { item ->
            wrapCanvasText(item.name, itemNamePaint, contentW).forEach { line ->
                y += itemNamePaint.textSize + 8f
                canvas.drawText(line, leftX, y, itemNamePaint)
            }
            y += cellCenterPaint.textSize + 6f
            canvas.drawText(BillingFormatUtils.formatQuantity(item.qty), qtyCenterX, y, cellCenterPaint)
            canvas.drawText(formatCompactAmount(item.rate), priceCenterX, y, cellCenterPaint)
            canvas.drawText(formatCompactAmount(item.amount), totalRightX, y, cellRightPaint)
            y += 6f
        }

        // 7. Dashed line -> Right-aligned subtotal highlight -> Dashed line
        y += 8f
        canvas.drawLine(leftX, y, rightX, y, dashedLinePaint)
        y += subtotalRightBoldPaint.textSize + 10f
        canvas.drawText(BillingFormatUtils.formatIndianCurrency(subTotal), rightX, y, subtotalRightBoldPaint)
        y += 12f
        canvas.drawLine(leftX, y, rightX, y, dashedLinePaint)

        // 8. Right-aligned Summary Block (Items :, Sub Total :, CGST :, SGST :)
        val colonX = leftX + contentW * 0.56f
        val uniformRate = BillingFormatUtils.uniformGstRate(items.map { it.gstRate })

        fun drawSummaryRow(label: String, value: String) {
            y += summaryLabelPaint.textSize + 8f
            canvas.drawText("$label :", colonX, y, summaryLabelPaint)
            canvas.drawText(value, rightX, y, summaryValuePaint)
        }

        drawSummaryRow("Items", items.size.toString())
        drawSummaryRow("Sub Total", BillingFormatUtils.formatIndianCurrency(subTotal))
        if (discount > 0.0) {
            drawSummaryRow("Discount", "- ${BillingFormatUtils.formatIndianCurrency(discount)}")
        }
        if (stateType == StateType.INTRA_STATE) {
            if (cgst > 0.0 || sgst > 0.0) {
                val halfLabel = uniformRate?.let { " (${BillingFormatUtils.formatRatePercent(it / 2.0)})" }.orEmpty()
                drawSummaryRow("CGST$halfLabel", BillingFormatUtils.formatIndianCurrency(cgst))
                drawSummaryRow("SGST$halfLabel", BillingFormatUtils.formatIndianCurrency(sgst))
            }
        } else if (igst > 0.0) {
            val igstLabel = uniformRate?.let { " (${BillingFormatUtils.formatRatePercent(it)})" }.orEmpty()
            drawSummaryRow("IGST$igstLabel", BillingFormatUtils.formatIndianCurrency(igst))
        }

        // 9. Centered Large Bold Total
        y += 16f + grandTotalPaint.textSize
        canvas.drawText("Total : ${BillingFormatUtils.formatIndianCurrency(grandTotal)}", centerX, y, grandTotalPaint)

        // 10. Centered Payment Mode
        if (!paymentMode.isNullOrBlank()) {
            y += 12f + centerRegularPaint.textSize
            canvas.drawText("Payment Mode", centerX, y, centerRegularPaint)
            y += 8f + centerRegularPaint.textSize
            canvas.drawText("$paymentMode : ${formatPlainAmount(grandTotal)}", centerX, y, centerRegularPaint)
        }

        // 10b. Centered UPI QR & UPI ID (if configured in Settings)
        if (hasUpi && settings != null) {
            y += 14f
            canvas.drawLine(leftX, y, rightX, y, dashedLinePaint)
            y += 10f + metaBoldPaint.textSize
            canvas.drawText("Scan & Pay via UPI", centerX, y, Paint(metaBoldPaint).apply { textAlign = Paint.Align.CENTER })
            y += 10f

            val qrDrawSize = if (is2Inch) 196f else 240f
            val qrBitmap = UpiQrHelper.resolveUpiQrBitmap(
                settings = settings,
                amount = upiAmount,
                note = upiNote,
                sizePx = qrDrawSize.roundToInt()
            )
            if (qrBitmap != null) {
                val qrLeft = centerX - (qrDrawSize / 2f)
                canvas.drawBitmap(
                    qrBitmap,
                    null,
                    RectF(qrLeft, y, qrLeft + qrDrawSize, y + qrDrawSize),
                    Paint().apply { isFilterBitmap = false }
                )
                qrBitmap.recycle()
                y += qrDrawSize + 8f
            }
            if (settings.upiId.isNotBlank()) {
                wrapCanvasText("UPI: ${settings.upiId.trim()}", emailPaint, contentW).forEach { line ->
                    y += emailPaint.textSize + 5f
                    canvas.drawText(line, centerX, y, emailPaint)
                }
            }
        }

        // 11. Bottom Dashed Line + Centered Thank You
        y += 14f
        canvas.drawLine(leftX, y, rightX, y, dashedLinePaint)
        y += 12f + centerRegularPaint.textSize
        canvas.drawText("Thank You", centerX, y, centerRegularPaint)
        y += 22f

        val finalHeight = y.roundToInt().coerceIn(100, textBitmap.height)
        val croppedText = Bitmap.createBitmap(textBitmap, 0, 0, headWidthPx, finalHeight)
        textBitmap.recycle()

        val textRaster = encodeBitmapToGsV0Bands(croppedText, bandHeight = 32, threshold = 175)
        croppedText.recycle()

        return buildReceiptBytes {
            write(ESC_INIT)
            write(ESC_ALIGN_CENTER)
            if (ditheredLogo != null) {
                write(encodeBitmapToGsV0Bands(ditheredLogo, bandHeight = 32, threshold = 128))
                ditheredLogo.recycle()
            }
            write(textRaster)
            applyFooterControls(printer)
        }
    }

    /**
     * Composites the logo over pure white (handling transparent PNGs) and applies
     * Floyd-Steinberg error-diffusion dithering so colored logos print cleanly on 203 DPI thermal paper.
     */
    private fun prepareMonochromeLogo(
        source: Bitmap,
        canvasWidthPx: Int,
        maxLogoWidth: Int,
        maxLogoHeight: Int
    ): Bitmap {
        val scale = minOf(
            maxLogoWidth.toFloat() / source.width.coerceAtLeast(1).toFloat(),
            maxLogoHeight.toFloat() / source.height.coerceAtLeast(1).toFloat()
        )
        val drawW = (source.width * scale).roundToInt().coerceAtLeast(16)
        val drawH = (source.height * scale).roundToInt().coerceAtLeast(16)
        val totalH = drawH + 14
        val out = createBitmap(canvasWidthPx, totalH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)

        val left = (canvasWidthPx - drawW) / 2f
        canvas.drawBitmap(source, null, RectF(left, 6f, left + drawW, 6f + drawH), Paint(Paint.FILTER_BITMAP_FLAG))

        // Floyd-Steinberg dithering to pure black/white
        val pixels = IntArray(canvasWidthPx * totalH)
        out.getPixels(pixels, 0, canvasWidthPx, 0, 0, canvasWidthPx, totalH)
        val gray = FloatArray(pixels.size) { i ->
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            (0.299f * r + 0.587f * g + 0.114f * b)
        }

        for (y in 0 until totalH) {
            for (x in 0 until canvasWidthPx) {
                val idx = y * canvasWidthPx + x
                val oldVal = gray[idx]
                val newVal = if (oldVal < 185f) 0f else 255f
                val err = oldVal - newVal
                pixels[idx] = if (newVal == 0f) Color.BLACK else Color.WHITE

                if (x + 1 < canvasWidthPx) gray[idx + 1] += err * 7f / 16f
                if (y + 1 < totalH) {
                    val nextRow = (y + 1) * canvasWidthPx
                    if (x - 1 >= 0) gray[nextRow + x - 1] += err * 3f / 16f
                    gray[nextRow + x] += err * 5f / 16f
                    if (x + 1 < canvasWidthPx) gray[nextRow + x + 1] += err * 1f / 16f
                }
            }
        }
        out.setPixels(pixels, 0, canvasWidthPx, 0, 0, canvasWidthPx, totalH)
        return out
    }

    /**
     * Encodes a monochrome bitmap into multiple small GS v 0 bands (e.g. 32 pixel rows per band)
     * so 50mm / 58mm Bluetooth thermal printers like Seznik 632-L58P never overflow their RAM buffer.
     */
    private fun encodeBitmapToGsV0Bands(
        bitmap: Bitmap,
        bandHeight: Int = 32,
        threshold: Int = 165
    ): ByteArray {
        val width = bitmap.width
        val height = bitmap.height
        val widthBytes = (width + 7) / 8
        val out = ByteArrayOutputStream()
        val rowPixels = IntArray(width)

        var yStart = 0
        while (yStart < height) {
            val h = minOf(bandHeight, height - yStart)
            // GS v 0 m xL xH yL yH
            out.write(
                byteArrayOf(
                    0x1D, 0x76, 0x30, 0x00,
                    (widthBytes and 0xFF).toByte(),
                    ((widthBytes shr 8) and 0xFF).toByte(),
                    (h and 0xFF).toByte(),
                    ((h shr 8) and 0xFF).toByte()
                )
            )
            for (y in yStart until (yStart + h)) {
                bitmap.getPixels(rowPixels, 0, width, 0, y, width, 1)
                for (bx in 0 until widthBytes) {
                    var byteVal = 0
                    for (bit in 0 until 8) {
                        val x = bx * 8 + bit
                        if (x < width) {
                            val c = rowPixels[x]
                            val r = (c shr 16) and 0xFF
                            val g = (c shr 8) and 0xFF
                            val b = c and 0xFF
                            val lum = (0.299 * r + 0.587 * g + 0.114 * b)
                            if (lum < threshold) {
                                byteVal = byteVal or (1 shl (7 - bit))
                            }
                        }
                    }
                    out.write(byteVal)
                }
            }
            yStart += h
        }
        return out.toByteArray()
    }

    private fun wrapCanvasText(text: String, paint: Paint, maxWidth: Float): List<String> {
        val result = mutableListOf<String>()
        text.lines().forEach { paragraph ->
            val words = paragraph.trim().split(" ").filter { it.isNotBlank() }
            if (words.isEmpty()) return@forEach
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

    private fun generateTestPagePdf(
        context: Context,
        printer: PrinterConfig,
        settings: CompanySettings?
    ): File {
        val businessName = settings?.businessName?.ifBlank { "SAI INFOTECH" } ?: "SAI INFOTECH"
        val document = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
        val page = document.startPage(pageInfo)
        val canvas = page.canvas

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1F4E79")
            textSize = 20f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1F2937")
            textSize = 13f
        }

        var y = 72f
        canvas.drawText(businessName, 48f, y, titlePaint)
        y += 32f
        canvas.drawText("Printer Connection Test Page", 48f, y, bodyPaint)
        y += 28f
        canvas.drawText("Printer Name: ${printer.name}", 48f, y, bodyPaint)
        y += 22f
        canvas.drawText("Printer Type: ${printer.type.displayName}", 48f, y, bodyPaint)
        y += 22f
        canvas.drawText("Paper Size: ${formatPaperSizeLabel(printer.paperSize)}", 48f, y, bodyPaint)
        if (printer.ipAddress.isNotBlank()) {
            y += 22f
            canvas.drawText("IP / Port: ${printer.ipAddress}:${printer.port}", 48f, y, bodyPaint)
        }
        y += 34f
        canvas.drawText("If you can read this page, your printer is ready for Bills & Quotations.", 48f, y, bodyPaint)

        document.finishPage(page)
        val dir = File(context.filesDir, "invoices").apply { mkdirs() }
        val file = File(dir, "printer_test_page.pdf")
        FileOutputStream(file).use { out -> document.writeTo(out) }
        document.close()
        return file
    }

    private fun buildReceiptBytes(block: ByteArrayOutputStream.() -> Unit): ByteArray {
        return ByteArrayOutputStream().apply(block).toByteArray()
    }

    private fun ByteArrayOutputStream.writeln(line: String) {
        val sanitized = line
            .replace("₹", "Rs.")
            .replace("•", "-")
            .replace("–", "-")
            .replace("—", "-")
            .map { if (it.code in 32..126) it else ' ' }
            .joinToString("")
        write(sanitized.toByteArray(Charsets.US_ASCII))
        write('\n'.code)
    }

    private fun separator(width: Int, char: Char): String = char.toString().repeat(width)

    private fun formatPlainAmount(amount: Double): String =
        String.format(Locale.US, "%.2f", amount)

    private fun formatCompactAmount(amount: Double): String =
        if (amount % 1.0 == 0.0) amount.toLong().toString() else String.format(Locale.US, "%.2f", amount)

    private fun twoCol(left: String, right: String, width: Int): String {
        val cleanLeft = left.replace("₹", "Rs.")
        val cleanRight = right.replace("₹", "Rs.")
        val spaceCount = width - cleanLeft.length - cleanRight.length
        return if (spaceCount >= 1) {
            cleanLeft + " ".repeat(spaceCount) + cleanRight
        } else {
            val maxLeft = (width - cleanRight.length - 1).coerceAtLeast(1)
            cleanLeft.take(maxLeft) + " " + cleanRight
        }
    }

    private fun wrapPlain(text: String, width: Int): List<String> {
        val result = mutableListOf<String>()
        text.lines().forEach { line ->
            val words = line.trim().split(" ").filter { it.isNotBlank() }
            if (words.isEmpty()) return@forEach
            var current = ""
            for (word in words) {
                val candidate = if (current.isEmpty()) word else "$current $word"
                if (candidate.length <= width) {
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

    private class PdfFilePrintDocumentAdapter(
        private val pdfFile: File,
        private val documentName: String
    ) : PrintDocumentAdapter() {

        override fun onLayout(
            oldAttributes: PrintAttributes?,
            newAttributes: PrintAttributes,
            cancellationSignal: CancellationSignal?,
            callback: LayoutResultCallback,
            extras: Bundle?
        ) {
            if (cancellationSignal?.isCanceled == true) {
                callback.onLayoutCancelled()
                return
            }
            val info = PrintDocumentInfo.Builder("$documentName.pdf")
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                .build()
            callback.onLayoutFinished(info, true)
        }

        override fun onWrite(
            pages: Array<out PageRange>?,
            destination: ParcelFileDescriptor,
            cancellationSignal: CancellationSignal?,
            callback: WriteResultCallback
        ) {
            try {
                FileInputStream(pdfFile).use { input ->
                    FileOutputStream(destination.fileDescriptor).use { output ->
                        val buffer = ByteArray(8192)
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            if (cancellationSignal?.isCanceled == true) {
                                callback.onWriteCancelled()
                                return
                            }
                            output.write(buffer, 0, read)
                        }
                        output.flush()
                    }
                }
                callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            } catch (e: Exception) {
                callback.onWriteFailed(e.localizedMessage ?: "Failed to write PDF to printer")
            }
        }
    }
}

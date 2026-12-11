package com.example.myapplication.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.data.entity.PrinterConfig
import com.example.myapplication.data.model.InvoiceWithItems
import com.example.myapplication.data.model.PrinterType
import com.example.myapplication.data.model.QuotationWithItems
import com.example.myapplication.data.repository.BillingRepository
import com.example.myapplication.util.BarcodeLabelGenerator
import com.example.myapplication.util.BarcodeLabelSpec
import com.example.myapplication.util.BillPrinterManager
import com.example.myapplication.util.StickerLabelSize
import com.example.myapplication.util.ThermalBarcodeProtocol
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class PrinterViewModel(
    private val repository: BillingRepository
) : ViewModel() {

    val printers: StateFlow<List<PrinterConfig>> = repository.getAllPrinters()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val defaultPrinter: StateFlow<PrinterConfig?> = repository.getDefaultPrinter()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _isPrinting = MutableStateFlow(false)
    val isPrinting: StateFlow<Boolean> = _isPrinting.asStateFlow()

    private val _defaultPaperSize = MutableStateFlow("A4")
    val defaultPaperSize: StateFlow<String> = _defaultPaperSize.asStateFlow()

    private val _userMessage = MutableStateFlow<String?>(null)
    val userMessage: StateFlow<String?> = _userMessage.asStateFlow()

    fun loadDefaultPaperSize(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_DEFAULT_PAPER_SIZE, "A4") ?: "A4"
        _defaultPaperSize.value = BillPrinterManager.formatPaperSizeLabel(saved)
    }

    fun setDefaultPaperSize(context: Context, paperSize: String) {
        val formatted = BillPrinterManager.formatPaperSizeLabel(paperSize)
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_DEFAULT_PAPER_SIZE, formatted).apply()
        _defaultPaperSize.value = formatted
        _userMessage.value = "Default print size set to $formatted"
    }

    fun savePrinter(printer: PrinterConfig, onSaved: (PrinterConfig) -> Unit = {}) {
        viewModelScope.launch {
            try {
                if (printer.name.isBlank()) {
                    _userMessage.value = "Printer name is required."
                    return@launch
                }
                when (printer.type) {
                    PrinterType.IP -> {
                        if (printer.ipAddress.isBlank()) {
                            _userMessage.value = "Please enter the IP address for IP printer."
                            return@launch
                        }
                    }
                    PrinterType.BLUETOOTH -> {
                        if (printer.bluetoothMac.isBlank()) {
                            _userMessage.value = "Please select or enter a Bluetooth device MAC address."
                            return@launch
                        }
                    }
                    PrinterType.WIFI -> Unit
                }

                val formattedSize = BillPrinterManager.formatPaperSizeLabel(printer.paperSize)
                val savedId = repository.savePrinter(
                    printer.copy(
                        name = printer.name.trim(),
                        ipAddress = printer.ipAddress.trim(),
                        bluetoothMac = printer.bluetoothMac.trim().uppercase(),
                        paperSize = formattedSize
                    )
                )
                val saved = printer.copy(
                    id = savedId,
                    name = printer.name.trim(),
                    ipAddress = printer.ipAddress.trim(),
                    bluetoothMac = printer.bluetoothMac.trim().uppercase(),
                    paperSize = formattedSize
                )
                _userMessage.value = "Printer '${saved.name}' saved ($formattedSize)!"
                onSaved(saved)
            } catch (e: Exception) {
                _userMessage.value = "Error saving printer: ${e.localizedMessage}"
            }
        }
    }

    fun deletePrinter(printer: PrinterConfig) {
        viewModelScope.launch {
            try {
                repository.deletePrinter(printer)
                _userMessage.value = "Printer '${printer.name}' deleted."
            } catch (e: Exception) {
                _userMessage.value = "Error deleting printer: ${e.localizedMessage}"
            }
        }
    }

    fun setDefaultPrinter(printerId: Long) {
        viewModelScope.launch {
            try {
                repository.setDefaultPrinter(printerId)
                _userMessage.value = "Default printer updated."
            } catch (e: Exception) {
                _userMessage.value = "Error updating default printer: ${e.localizedMessage}"
            }
        }
    }

    fun printInvoice(
        context: Context,
        invoiceWithItems: InvoiceWithItems,
        printer: PrinterConfig?,
        paperSizeOverride: String? = null
    ) {
        viewModelScope.launch {
            _isPrinting.value = true
            try {
                val settings = repository.getSettingsSync()
                val effectiveSize = paperSizeOverride ?: _defaultPaperSize.value
                val effectivePrinter = if (printer != null && paperSizeOverride != null) {
                    printer.copy(paperSize = paperSizeOverride)
                } else {
                    printer
                }
                val resultMsg = BillPrinterManager.printInvoice(
                    context = context,
                    invoiceWithItems = invoiceWithItems,
                    settings = settings,
                    printer = effectivePrinter,
                    fallbackPaperSize = effectiveSize
                )
                _userMessage.value = resultMsg
            } catch (e: Exception) {
                _userMessage.value = "Print failed: ${e.localizedMessage ?: "Check printer connection"}"
            } finally {
                _isPrinting.value = false
            }
        }
    }

    fun printQuotation(
        context: Context,
        quotationWithItems: QuotationWithItems,
        printer: PrinterConfig?,
        paperSizeOverride: String? = null
    ) {
        viewModelScope.launch {
            _isPrinting.value = true
            try {
                val settings = repository.getSettingsSync()
                val effectiveSize = paperSizeOverride ?: _defaultPaperSize.value
                val effectivePrinter = if (printer != null && paperSizeOverride != null) {
                    printer.copy(paperSize = paperSizeOverride)
                } else {
                    printer
                }
                val resultMsg = BillPrinterManager.printQuotation(
                    context = context,
                    quotationWithItems = quotationWithItems,
                    settings = settings,
                    printer = effectivePrinter,
                    fallbackPaperSize = effectiveSize
                )
                _userMessage.value = resultMsg
            } catch (e: Exception) {
                _userMessage.value = "Print failed: ${e.localizedMessage ?: "Check printer connection"}"
            } finally {
                _isPrinting.value = false
            }
        }
    }

    fun testPrint(context: Context, printer: PrinterConfig) {
        viewModelScope.launch {
            _isPrinting.value = true
            try {
                val settings = repository.getSettingsSync()
                val resultMsg = BillPrinterManager.testPrint(context, printer, settings)
                _userMessage.value = resultMsg
            } catch (e: Exception) {
                _userMessage.value = "Test print failed: ${e.localizedMessage ?: "Check printer connection"}"
            } finally {
                _isPrinting.value = false
            }
        }
    }

    fun getSavedBarcodeProtocol(context: Context): ThermalBarcodeProtocol {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_BARCODE_PROTOCOL, ThermalBarcodeProtocol.ESC_POS.name)
        return runCatching { ThermalBarcodeProtocol.valueOf(raw ?: ThermalBarcodeProtocol.ESC_POS.name) }
            .getOrDefault(ThermalBarcodeProtocol.ESC_POS)
    }

    fun saveBarcodeProtocol(context: Context, protocol: ThermalBarcodeProtocol) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_BARCODE_PROTOCOL, protocol.name).apply()
    }

    fun getSavedStickerSize(context: Context): StickerLabelSize {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return BarcodeLabelGenerator.findStickerSizeById(prefs.getString(KEY_BARCODE_STICKER_SIZE, null))
    }

    fun saveStickerSize(context: Context, size: StickerLabelSize) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_BARCODE_STICKER_SIZE, size.id).apply()
    }

    fun printBarcodeLabels(
        context: Context,
        labels: List<BarcodeLabelSpec>,
        printer: PrinterConfig?,
        paperSize: String,
        includePrice: Boolean = true,
        includeBusinessName: Boolean = true,
        thermalProtocol: ThermalBarcodeProtocol = ThermalBarcodeProtocol.ESC_POS,
        stickerSize: StickerLabelSize = BarcodeLabelGenerator.DEFAULT_STICKER_SIZE,
        onResult: (String) -> Unit = {}
    ) {
        saveBarcodeProtocol(context, thermalProtocol)
        saveStickerSize(context, stickerSize)
        viewModelScope.launch {
            _isPrinting.value = true
            try {
                val settings = repository.getSettingsSync()
                val resolvedPrinter = printer ?: if (BillPrinterManager.isThermalPaperSize(paperSize)) {
                    printers.value.firstOrNull { it.type == PrinterType.BLUETOOTH && it.isDefault }
                        ?: printers.value.firstOrNull { it.type == PrinterType.BLUETOOTH }
                        ?: printers.value.firstOrNull { BillPrinterManager.isThermalPaperSize(it.paperSize) }
                } else {
                    null
                }
                val resultMsg = BillPrinterManager.printBarcodeLabels(
                    context = context,
                    labels = labels,
                    settings = settings,
                    printer = resolvedPrinter,
                    paperSize = paperSize,
                    includePrice = includePrice,
                    includeBusinessName = includeBusinessName,
                    thermalProtocol = thermalProtocol,
                    stickerSize = stickerSize
                )
                _userMessage.value = resultMsg
                onResult(resultMsg)
            } catch (e: Exception) {
                val msg = "Barcode print failed: ${e.localizedMessage ?: "Check printer connection"}"
                _userMessage.value = msg
                onResult(msg)
            } finally {
                _isPrinting.value = false
            }
        }
    }

    fun clearUserMessage() {
        _userMessage.value = null
    }

    companion object {
        private const val PREFS_NAME = "sai_printer_prefs"
        private const val KEY_DEFAULT_PAPER_SIZE = "default_paper_size"
        private const val KEY_BARCODE_PROTOCOL = "barcode_thermal_protocol"
        private const val KEY_BARCODE_STICKER_SIZE = "barcode_sticker_size"
    }
}

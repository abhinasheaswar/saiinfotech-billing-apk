package com.example.myapplication.ui.components

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.data.entity.PrinterConfig
import com.example.myapplication.data.entity.Product
import com.example.myapplication.data.model.PrinterType
import com.example.myapplication.ui.theme.SaiOrange
import com.example.myapplication.ui.theme.SaiOrangeContainer
import com.example.myapplication.ui.theme.SaiPrimaryBlue
import com.example.myapplication.ui.theme.SaiPrimaryBlueContainer
import com.example.myapplication.ui.theme.StockNormalGreen
import com.example.myapplication.util.BarcodeLabelGenerator
import com.example.myapplication.util.BarcodeLabelSpec
import com.example.myapplication.util.BillPrinterManager
import com.example.myapplication.util.PairedBluetoothDevice
import com.example.myapplication.util.StickerLabelSize
import com.example.myapplication.util.ThermalBarcodeProtocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private val BARCODE_PAPER_OPTIONS = listOf(
    "50MM (2 inch)",
    "58MM (2 inch)",
    "80MM (3 inch)",
    "A4",
    "A5"
)

private fun findPreferredThermalPrinter(
    printers: List<PrinterConfig>,
    defaultPrinter: PrinterConfig?
): PrinterConfig? {
    return printers.firstOrNull { it.type == PrinterType.BLUETOOTH && it.isDefault }
        ?: printers.firstOrNull { it.type == PrinterType.BLUETOOTH }
        ?: printers.firstOrNull { it.type == PrinterType.IP && BillPrinterManager.isThermalPaperSize(it.paperSize) }
        ?: printers.firstOrNull { BillPrinterManager.isThermalPaperSize(it.paperSize) }
        ?: defaultPrinter
        ?: printers.firstOrNull()
}

private fun defaultThermalSizeFor(printer: PrinterConfig?): String {
    if (printer != null && BillPrinterManager.isThermalPaperSize(printer.paperSize)) {
        return BillPrinterManager.formatPaperSizeLabel(printer.paperSize)
    }
    return "50MM (2 inch)"
}

/**
 * Interactive dialog for generating a scannable CODE_128 barcode for a single inventory product,
 * saving it as a PDF (to Downloads / Documents or Share/Open), and printing directly on a
 * Bluetooth / IP thermal printer (50mm / 58mm / 80mm) or system A4/A5 printer.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProductBarcodeDialog(
    product: Product,
    businessName: String,
    printers: List<PrinterConfig>,
    defaultPrinter: PrinterConfig?,
    isPrinting: Boolean,
    initialThermalProtocol: ThermalBarcodeProtocol = ThermalBarcodeProtocol.ESC_POS,
    initialStickerSize: StickerLabelSize = BarcodeLabelGenerator.DEFAULT_STICKER_SIZE,
    onSaveBarcodeToProduct: (String) -> Unit,
    onSaveBluetoothPrinter: (PrinterConfig, (PrinterConfig) -> Unit) -> Unit,
    onPrintLabels: (
        specs: List<BarcodeLabelSpec>,
        printer: PrinterConfig?,
        paperSize: String,
        includePrice: Boolean,
        includeBusinessName: Boolean,
        thermalProtocol: ThermalBarcodeProtocol,
        stickerSize: StickerLabelSize
    ) -> Unit,
    onFeedback: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val preferredThermal = remember(printers, defaultPrinter) {
        findPreferredThermalPrinter(printers, defaultPrinter)
    }

    val initialCode = remember(product.id, product.barcode) {
        BarcodeLabelGenerator.resolveOrGenerateBarcode(product)
    }
    var barcodeText by remember(product.id) { mutableStateOf(initialCode) }
    var copies by remember(product.id) { mutableIntStateOf(1) }
    var includePrice by remember { mutableStateOf(true) }
    var includeBusinessName by remember { mutableStateOf(true) }
    var thermalProtocol by remember(product.id) { mutableStateOf(initialThermalProtocol) }
    var stickerSize by remember(product.id) { mutableStateOf(initialStickerSize) }
    var userPickedPrinterManually by remember(product.id) { mutableStateOf(false) }
    var selectedPrinter by remember(product.id) { mutableStateOf(preferredThermal) }
    var selectedPaperSize by remember(product.id) {
        mutableStateOf(defaultThermalSizeFor(preferredThermal))
    }
    var isBusyPdf by remember { mutableStateOf(false) }
    var pendingSavePdfFile by remember { mutableStateOf<File?>(null) }
    var pendingPrintAfterPermission by remember { mutableStateOf(false) }
    var pendingOpenBtPickerAfterPermission by remember { mutableStateOf(false) }
    var showPairedBtPicker by remember { mutableStateOf(false) }
    var pairedBtDevices by remember { mutableStateOf<List<PairedBluetoothDevice>>(emptyList()) }
    var printImmediatelyAfterBtPick by remember { mutableStateOf(false) }

    // Keep selectedPrinter synced to the Bluetooth thermal printer when Room emits asynchronously
    LaunchedEffect(printers, defaultPrinter) {
        if (!userPickedPrinterManually) {
            val best = findPreferredThermalPrinter(printers, defaultPrinter)
            selectedPrinter = best
            if (best != null && BillPrinterManager.isThermalPaperSize(best.paperSize)) {
                selectedPaperSize = BillPrinterManager.formatPaperSizeLabel(best.paperSize)
            }
        }
    }

    // Auto-save generated barcode to product if product didn't have one yet
    LaunchedEffect(product.id) {
        if (product.barcode.isNullOrBlank()) {
            onSaveBarcodeToProduct(initialCode)
        }
    }

    val safeCode = remember(barcodeText) {
        if (barcodeText.isBlank()) initialCode
        else BarcodeLabelGenerator.sanitizeBarcodeForCode128(barcodeText)
    }

    val previewBitmap = remember(safeCode) {
        BarcodeLabelGenerator.generateBarcodeBitmap(safeCode, widthPx = 560, heightPx = 136)
    }

    fun currentSpec(): BarcodeLabelSpec = BarcodeLabelSpec(
        productName = product.name,
        barcodeValue = safeCode,
        sellingPrice = product.sellingPrice,
        unit = product.unit,
        hsn = product.hsn,
        copies = copies.coerceIn(1, 200)
    )

    val savePdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { targetUri ->
        val tempFile = pendingSavePdfFile
        pendingSavePdfFile = null
        if (targetUri != null && tempFile != null) {
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        BarcodeLabelGenerator.savePdfToUri(context, tempFile, targetUri)
                    }
                    onFeedback("Barcode PDF saved successfully!")
                } catch (e: Exception) {
                    onFeedback("Failed to save PDF: ${e.localizedMessage}")
                }
            }
        }
    }

    fun loadPairedBluetoothAndOpenPicker(autoPrintAfterPick: Boolean) {
        printImmediatelyAfterBtPick = autoPrintAfterPick
        if (!BillPrinterManager.isBluetoothEnabled(context)) {
            onFeedback("Please turn ON Bluetooth to connect your thermal printer.")
            return
        }
        pairedBtDevices = BillPrinterManager.getPairedBluetoothDevices(context)
        showPairedBtPicker = true
    }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants.values.all { it }
        if (granted) {
            when {
                pendingOpenBtPickerAfterPermission -> {
                    pendingOpenBtPickerAfterPermission = false
                    loadPairedBluetoothAndOpenPicker(printImmediatelyAfterBtPick)
                }
                pendingPrintAfterPermission -> {
                    pendingPrintAfterPermission = false
                    onSaveBarcodeToProduct(safeCode)
                    onPrintLabels(
                        listOf(currentSpec()),
                        selectedPrinter,
                        selectedPaperSize,
                        includePrice,
                        includeBusinessName,
                        thermalProtocol,
                        stickerSize
                    )
                }
            }
        } else {
            pendingPrintAfterPermission = false
            pendingOpenBtPickerAfterPermission = false
            onFeedback("Bluetooth permission is required to print on your Bluetooth thermal printer.")
        }
    }

    fun openPairedBluetoothPicker(autoPrintAfterPick: Boolean) {
        printImmediatelyAfterBtPick = autoPrintAfterPick
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            !BillPrinterManager.hasBluetoothConnectPermission(context)
        ) {
            pendingOpenBtPickerAfterPermission = true
            btPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.BLUETOOTH_CONNECT,
                    Manifest.permission.BLUETOOTH_SCAN
                )
            )
            return
        }
        loadPairedBluetoothAndOpenPicker(autoPrintAfterPick)
    }

    fun triggerPrint() {
        onSaveBarcodeToProduct(safeCode)
        val isThermalSize = BillPrinterManager.isThermalPaperSize(selectedPaperSize)

        val targetPrinter = when {
            selectedPrinter?.type == PrinterType.BLUETOOTH || selectedPrinter?.type == PrinterType.IP -> selectedPrinter
            selectedPrinter?.type == PrinterType.WIFI && isThermalSize && selectedPrinter!!.ipAddress.isNotBlank() -> selectedPrinter
            isThermalSize -> {
                val savedBt = printers.firstOrNull { it.type == PrinterType.BLUETOOTH }
                if (savedBt != null) {
                    selectedPrinter = savedBt
                    savedBt
                } else if (!userPickedPrinterManually) {
                    openPairedBluetoothPicker(autoPrintAfterPick = true)
                    return
                } else {
                    selectedPrinter
                }
            }
            else -> selectedPrinter
        }

        if (targetPrinter?.type == PrinterType.BLUETOOTH &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            !BillPrinterManager.hasBluetoothConnectPermission(context)
        ) {
            pendingPrintAfterPermission = true
            btPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.BLUETOOTH_CONNECT,
                    Manifest.permission.BLUETOOTH_SCAN
                )
            )
            return
        }

        onPrintLabels(
            listOf(currentSpec()),
            targetPrinter,
            selectedPaperSize,
            includePrice,
            includeBusinessName,
            thermalProtocol,
            stickerSize
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.QrCode2,
                    contentDescription = null,
                    tint = SaiOrange
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Product Barcode Label",
                        fontWeight = FontWeight.Bold,
                        color = SaiPrimaryBlue,
                        fontSize = 18.sp
                    )
                    Text(
                        text = product.name,
                        fontSize = 12.sp,
                        color = Color.Gray,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Live Scannable Label Preview Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    border = BorderStroke(1.dp, Color(0xFFCBD5E1))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (includeBusinessName) {
                            Text(
                                text = businessName.ifBlank { "SAI INFOTECH" }.uppercase(Locale.US),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = SaiPrimaryBlue
                            )
                        }
                        Text(
                            text = product.name,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF111827),
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        if (previewBitmap != null) {
                            Image(
                                bitmap = previewBitmap.asImageBitmap(),
                                contentDescription = "Barcode $safeCode",
                                contentScale = ContentScale.FillWidth,
                                filterQuality = FilterQuality.None,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(74.dp)
                                    .background(Color.White)
                                    .padding(horizontal = 6.dp)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(64.dp)
                                    .border(1.dp, Color.LightGray, RoundedCornerShape(6.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Enter valid barcode text", fontSize = 12.sp, color = Color.Gray)
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = safeCode,
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF111827)
                        )
                        if (includePrice && product.sellingPrice > 0.0) {
                            Text(
                                text = "MRP: ₹${String.format(Locale.US, "%.2f", product.sellingPrice)}",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = SaiPrimaryBlue
                            )
                        }
                    }
                }

                // Editable Barcode Field + Regenerate + Save
                OutlinedTextField(
                    value = barcodeText,
                    onValueChange = { barcodeText = it },
                    label = { Text("Barcode Code (CODE 128)") },
                    singleLine = true,
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    val fresh = BarcodeLabelGenerator.generateFreshBarcode(product.id)
                                    barcodeText = fresh
                                    onSaveBarcodeToProduct(fresh)
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Generate New Barcode",
                                    tint = SaiOrange
                                )
                            }
                            IconButton(
                                onClick = { onSaveBarcodeToProduct(safeCode) }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Save,
                                    contentDescription = "Save Barcode to Product",
                                    tint = StockNormalGreen
                                )
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = SaiPrimaryBlue)
                )

                // Copies Selector
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Label Copies",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = SaiPrimaryBlue
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { if (copies > 1) copies-- },
                            modifier = Modifier
                                .size(32.dp)
                                .background(SaiPrimaryBlueContainer, RoundedCornerShape(8.dp))
                        ) {
                            Icon(Icons.Default.Remove, contentDescription = "Decrease", tint = SaiPrimaryBlue, modifier = Modifier.size(16.dp))
                        }
                        Text(
                            text = copies.toString(),
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = SaiPrimaryBlue,
                            modifier = Modifier.padding(horizontal = 14.dp)
                        )
                        IconButton(
                            onClick = { if (copies < 200) copies++ },
                            modifier = Modifier
                                .size(32.dp)
                                .background(SaiPrimaryBlueContainer, RoundedCornerShape(8.dp))
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Increase", tint = SaiPrimaryBlue, modifier = Modifier.size(16.dp))
                        }
                    }
                }

                // Quick Copy Presets
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val stockQty = product.currentStock.toInt().coerceIn(1, 200)
                    val presets = buildList {
                        add(1 to "1")
                        add(2 to "2")
                        add(5 to "5")
                        add(10 to "10")
                        if (stockQty > 1 && stockQty !in listOf(2, 5, 10)) {
                            add(stockQty to "Stock ($stockQty)")
                        } else {
                            add(24 to "24")
                        }
                    }
                    presets.forEach { (qty, label) ->
                        FilterChip(
                            selected = copies == qty,
                            onClick = { copies = qty },
                            label = { Text(label, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SaiOrange,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }

                // Paper / Thermal Size Selector
                Text(
                    text = "Paper / Thermal Label Size",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = SaiPrimaryBlue
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    BARCODE_PAPER_OPTIONS.forEach { size ->
                        FilterChip(
                            selected = selectedPaperSize == size,
                            onClick = {
                                selectedPaperSize = size
                                if (BillPrinterManager.isThermalPaperSize(size)) {
                                    // Auto-switch to saved Bluetooth/thermal printer when picking thermal paper size
                                    val bt = printers.firstOrNull { it.type == PrinterType.BLUETOOTH }
                                    if (bt != null && selectedPrinter?.type != PrinterType.BLUETOOTH) {
                                        selectedPrinter = bt
                                    }
                                }
                            },
                            label = { Text(size, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SaiPrimaryBlue,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }

                // Target Printer Selector (ALWAYS visible — Bluetooth Thermal first + direct Paired BT picker!)
                Text(
                    text = "Print To (Bluetooth Thermal / Printer)",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = SaiPrimaryBlue
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // Show Bluetooth printers first so thermal printer is always prominent
                    val sortedPrinters = remember(printers) {
                        printers.sortedBy {
                            when (it.type) {
                                PrinterType.BLUETOOTH -> 0
                                PrinterType.IP -> 1
                                PrinterType.WIFI -> 2
                            }
                        }
                    }
                    sortedPrinters.forEach { printer ->
                        val isSel = selectedPrinter?.id == printer.id
                        FilterChip(
                            selected = isSel,
                            onClick = {
                                userPickedPrinterManually = true
                                selectedPrinter = printer
                                selectedPaperSize = if (printer.type == PrinterType.BLUETOOTH) {
                                    defaultThermalSizeFor(printer)
                                } else {
                                    BillPrinterManager.formatPaperSizeLabel(printer.paperSize)
                                }
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = printerTypeIcon(printer.type),
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )
                            },
                            label = {
                                val tag = if (printer.type == PrinterType.BLUETOOTH) " (BT)" else ""
                                Text("${printer.name}$tag", fontSize = 11.sp)
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SaiOrangeContainer,
                                selectedLabelColor = SaiPrimaryBlue
                            )
                        )
                    }

                    // Always offer 1-tap Paired Bluetooth Thermal Printer picker!
                    FilterChip(
                        selected = false,
                        onClick = { openPairedBluetoothPicker(autoPrintAfterPick = false) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Bluetooth,
                                contentDescription = null,
                                tint = SaiPrimaryBlue,
                                modifier = Modifier.size(14.dp)
                            )
                        },
                        label = {
                            Text(
                                text = if (printers.none { it.type == PrinterType.BLUETOOTH }) {
                                    "Connect Bluetooth Thermal"
                                } else {
                                    "Pick Bluetooth"
                                },
                                fontSize = 11.sp
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = SaiPrimaryBlueContainer,
                            labelColor = SaiPrimaryBlue
                        )
                    )

                    FilterChip(
                        selected = selectedPrinter == null,
                        onClick = {
                            userPickedPrinterManually = true
                            selectedPrinter = null
                        },
                        label = { Text("System / A4 Print", fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SaiPrimaryBlueContainer,
                            selectedLabelColor = SaiPrimaryBlue
                        )
                    )
                }

                // Seznik 2-in-1 Thermal Mode (Receipt ESC/POS vs Sticker Label CPCL / TSPL)
                if (selectedPrinter?.type == PrinterType.BLUETOOTH || selectedPrinter?.type == PrinterType.IP) {
                    Text(
                        text = "Thermal Printer Mode (Seznik 2-in-1)",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = SaiPrimaryBlue
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ThermalBarcodeProtocol.entries.forEach { proto ->
                            FilterChip(
                                selected = thermalProtocol == proto,
                                onClick = { thermalProtocol = proto },
                                label = { Text("${proto.title} (${proto.subtitle})", fontSize = 11.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SaiOrange,
                                    selectedLabelColor = Color.White
                                )
                            )
                        }
                    }

                    if (thermalProtocol != ThermalBarcodeProtocol.ESC_POS) {
                        Text(
                            text = "Sticker Label Size (Gap Roll)",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = SaiPrimaryBlue
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            BarcodeLabelGenerator.STICKER_SIZE_PRESETS.forEach { preset ->
                                FilterChip(
                                    selected = stickerSize.id == preset.id,
                                    onClick = { stickerSize = preset },
                                    label = { Text(preset.label, fontSize = 11.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = SaiPrimaryBlue,
                                        selectedLabelColor = Color.White
                                    )
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = SaiOrangeContainer.copy(alpha = 0.65f)
                        ) {
                            Text(
                                text = "Seznik 632-L58P: press Power 3× quickly on the printer to switch between Receipt Mode (ESC/POS) and Label Mode (CPCL/TSPL).",
                                fontSize = 10.5.sp,
                                color = SaiPrimaryBlue,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                // Compact Label Content Toggles
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = includePrice,
                            onCheckedChange = { includePrice = it },
                            colors = CheckboxDefaults.colors(checkedColor = SaiOrange)
                        )
                        Text("Show Price", fontSize = 12.sp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = includeBusinessName,
                            onCheckedChange = { includeBusinessName = it },
                            colors = CheckboxDefaults.colors(checkedColor = SaiOrange)
                        )
                        Text("Shop Name", fontSize = 12.sp)
                    }
                }

                HorizontalDivider()

                // PDF Actions Row: Save PDF + Open PDF + Share PDF
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            if (isBusyPdf) return@OutlinedButton
                            isBusyPdf = true
                            onSaveBarcodeToProduct(safeCode)
                            scope.launch {
                                try {
                                    val pdf = withContext(Dispatchers.IO) {
                                        BarcodeLabelGenerator.generateBarcodePdf(
                                            context = context,
                                            specs = listOf(currentSpec()),
                                            businessName = businessName,
                                            paperSize = selectedPaperSize,
                                            includePrice = includePrice,
                                            includeBusinessName = includeBusinessName
                                        )
                                    }
                                    pendingSavePdfFile = pdf
                                    savePdfLauncher.launch(pdf.name)
                                } catch (e: Exception) {
                                    onFeedback("PDF generation failed: ${e.localizedMessage}")
                                } finally {
                                    isBusyPdf = false
                                }
                            }
                        },
                        enabled = !isBusyPdf,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Download,
                            contentDescription = null,
                            tint = SaiPrimaryBlue,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save PDF", color = SaiPrimaryBlue, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }

                    OutlinedButton(
                        onClick = {
                            if (isBusyPdf) return@OutlinedButton
                            isBusyPdf = true
                            onSaveBarcodeToProduct(safeCode)
                            scope.launch {
                                try {
                                    val pdf = withContext(Dispatchers.IO) {
                                        BarcodeLabelGenerator.generateBarcodePdf(
                                            context = context,
                                            specs = listOf(currentSpec()),
                                            businessName = businessName,
                                            paperSize = selectedPaperSize,
                                            includePrice = includePrice,
                                            includeBusinessName = includeBusinessName
                                        )
                                    }
                                    BarcodeLabelGenerator.openPdf(context, pdf)
                                } catch (e: Exception) {
                                    onFeedback("Failed to open PDF: ${e.localizedMessage}")
                                } finally {
                                    isBusyPdf = false
                                }
                            }
                        },
                        enabled = !isBusyPdf,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PictureAsPdf,
                            contentDescription = "Open PDF",
                            tint = SaiOrange,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            if (isBusyPdf) return@OutlinedButton
                            isBusyPdf = true
                            onSaveBarcodeToProduct(safeCode)
                            scope.launch {
                                try {
                                    val pdf = withContext(Dispatchers.IO) {
                                        BarcodeLabelGenerator.generateBarcodePdf(
                                            context = context,
                                            specs = listOf(currentSpec()),
                                            businessName = businessName,
                                            paperSize = selectedPaperSize,
                                            includePrice = includePrice,
                                            includeBusinessName = includeBusinessName
                                        )
                                    }
                                    BarcodeLabelGenerator.sharePdf(context, pdf, product.name)
                                } catch (e: Exception) {
                                    onFeedback("Failed to share PDF: ${e.localizedMessage}")
                                } finally {
                                    isBusyPdf = false
                                }
                            }
                        },
                        enabled = !isBusyPdf,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = "Share PDF",
                            tint = SaiPrimaryBlue,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Primary Thermal Print CTA
                Button(
                    onClick = { triggerPrint() },
                    enabled = !isPrinting && !isBusyPdf,
                    colors = ButtonDefaults.buttonColors(containerColor = SaiOrange),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                ) {
                    if (isPrinting) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Printing...", color = Color.White, fontWeight = FontWeight.Bold)
                    } else {
                        Icon(
                            imageVector = if (selectedPrinter?.type == PrinterType.BLUETOOTH) Icons.Default.Bluetooth else Icons.Default.Print,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        val btnLabel = when {
                            selectedPrinter?.type == PrinterType.BLUETOOTH -> {
                                val modeTag = if (thermalProtocol == ThermalBarcodeProtocol.ESC_POS) {
                                    "$selectedPaperSize ESC/POS"
                                } else {
                                    "${stickerSize.label} ${thermalProtocol.title}"
                                }
                                "Print • ${selectedPrinter!!.name} ($modeTag)"
                            }
                            selectedPrinter != null ->
                                "Print • ${selectedPrinter!!.name} ($selectedPaperSize)"
                            BillPrinterManager.isThermalPaperSize(selectedPaperSize) ->
                                "Select Bluetooth Thermal Printer"
                            else ->
                                "Print ($selectedPaperSize)"
                        }
                        Text(
                            text = btnLabel,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = Color.Gray)
            }
        }
    )

    if (showPairedBtPicker) {
        PairedBluetoothThermalPickerDialog(
            devices = pairedBtDevices,
            onRefresh = {
                pairedBtDevices = BillPrinterManager.getPairedBluetoothDevices(context)
            },
            onSelectDevice = { device ->
                showPairedBtPicker = false
                val paperForBt = if (BillPrinterManager.isThermalPaperSize(selectedPaperSize)) {
                    selectedPaperSize
                } else {
                    "50MM (2 inch)"
                }
                val newConfig = PrinterConfig(
                    name = device.name,
                    type = PrinterType.BLUETOOTH,
                    bluetoothMac = device.macAddress,
                    paperSize = paperForBt,
                    printerMode = "CONFIG-1",
                    isDefault = printers.isEmpty()
                )
                onSaveBluetoothPrinter(newConfig) { saved ->
                    userPickedPrinterManually = true
                    selectedPrinter = saved
                    selectedPaperSize = paperForBt
                    if (printImmediatelyAfterBtPick) {
                        printImmediatelyAfterBtPick = false
                        onSaveBarcodeToProduct(safeCode)
                        onPrintLabels(
                            listOf(currentSpec()),
                            saved,
                            paperForBt,
                            includePrice,
                            includeBusinessName,
                            thermalProtocol,
                            stickerSize
                        )
                    }
                }
            },
            onDismiss = {
                showPairedBtPicker = false
                printImmediatelyAfterBtPick = false
            }
        )
    }
}

/**
 * Bulk dialog to generate barcodes for ALL visible inventory items at once,
 * save as a multi-page PDF sticker sheet (A4/A5/Thermal), or print directly on Bluetooth thermal printer.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BulkInventoryBarcodesDialog(
    products: List<Product>,
    businessName: String,
    printers: List<PrinterConfig>,
    defaultPrinter: PrinterConfig?,
    isPrinting: Boolean,
    initialThermalProtocol: ThermalBarcodeProtocol = ThermalBarcodeProtocol.ESC_POS,
    initialStickerSize: StickerLabelSize = BarcodeLabelGenerator.DEFAULT_STICKER_SIZE,
    onPrepareProductsWithBarcodes: (List<Product>, (List<Product>) -> Unit) -> Unit,
    onSaveBluetoothPrinter: (PrinterConfig, (PrinterConfig) -> Unit) -> Unit,
    onPrintLabels: (
        specs: List<BarcodeLabelSpec>,
        printer: PrinterConfig?,
        paperSize: String,
        includePrice: Boolean,
        includeBusinessName: Boolean,
        thermalProtocol: ThermalBarcodeProtocol,
        stickerSize: StickerLabelSize
    ) -> Unit,
    onFeedback: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val preferredThermal = remember(printers, defaultPrinter) {
        findPreferredThermalPrinter(printers, defaultPrinter)
    }

    var matchStockQty by remember { mutableStateOf(false) }
    var copiesPerProductText by remember { mutableStateOf("1") }
    var includePrice by remember { mutableStateOf(true) }
    var includeBusinessName by remember { mutableStateOf(true) }
    var thermalProtocol by remember { mutableStateOf(initialThermalProtocol) }
    var stickerSize by remember { mutableStateOf(initialStickerSize) }
    var userPickedPrinterManually by remember { mutableStateOf(false) }
    var selectedPrinter by remember { mutableStateOf(preferredThermal) }
    var selectedPaperSize by remember {
        mutableStateOf(
            if (preferredThermal?.type == PrinterType.BLUETOOTH) {
                defaultThermalSizeFor(preferredThermal)
            } else {
                "50MM (2 inch)"
            }
        )
    }
    var isBusyPdf by remember { mutableStateOf(false) }
    var pendingSavePdfFile by remember { mutableStateOf<File?>(null) }
    var showPairedBtPicker by remember { mutableStateOf(false) }
    var pairedBtDevices by remember { mutableStateOf<List<PairedBluetoothDevice>>(emptyList()) }
    var printImmediatelyAfterBtPick by remember { mutableStateOf(false) }
    var pendingOpenBtPickerAfterPermission by remember { mutableStateOf(false) }

    LaunchedEffect(printers, defaultPrinter) {
        if (!userPickedPrinterManually) {
            val best = findPreferredThermalPrinter(printers, defaultPrinter)
            selectedPrinter = best
            if (best != null && BillPrinterManager.isThermalPaperSize(best.paperSize)) {
                selectedPaperSize = BillPrinterManager.formatPaperSizeLabel(best.paperSize)
            }
        }
    }

    val copiesPerProduct = copiesPerProductText.toIntOrNull()?.coerceIn(1, 50) ?: 1
    val totalLabelsCount = remember(products, matchStockQty, copiesPerProduct) {
        products.sumOf { prod ->
            if (matchStockQty) prod.currentStock.toInt().coerceIn(1, 50) else copiesPerProduct
        }
    }

    fun buildSpecs(resolvedProducts: List<Product>): List<BarcodeLabelSpec> {
        return resolvedProducts.map { prod ->
            BarcodeLabelSpec(
                productName = prod.name,
                barcodeValue = BarcodeLabelGenerator.resolveOrGenerateBarcode(prod),
                sellingPrice = prod.sellingPrice,
                unit = prod.unit,
                hsn = prod.hsn,
                copies = if (matchStockQty) prod.currentStock.toInt().coerceIn(1, 50) else copiesPerProduct
            )
        }
    }

    val savePdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { targetUri ->
        val tempFile = pendingSavePdfFile
        pendingSavePdfFile = null
        if (targetUri != null && tempFile != null) {
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        BarcodeLabelGenerator.savePdfToUri(context, tempFile, targetUri)
                    }
                    onFeedback("All Inventory Barcodes PDF saved!")
                } catch (e: Exception) {
                    onFeedback("Failed to save PDF: ${e.localizedMessage}")
                }
            }
        }
    }

    fun loadPairedBluetoothAndOpenPicker(autoPrintAfterPick: Boolean) {
        printImmediatelyAfterBtPick = autoPrintAfterPick
        if (!BillPrinterManager.isBluetoothEnabled(context)) {
            onFeedback("Please turn ON Bluetooth to connect your thermal printer.")
            return
        }
        pairedBtDevices = BillPrinterManager.getPairedBluetoothDevices(context)
        showPairedBtPicker = true
    }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants.values.all { it }) {
            if (pendingOpenBtPickerAfterPermission) {
                pendingOpenBtPickerAfterPermission = false
                loadPairedBluetoothAndOpenPicker(printImmediatelyAfterBtPick)
            } else {
                onPrepareProductsWithBarcodes(products) { resolved ->
                    onPrintLabels(
                        buildSpecs(resolved),
                        selectedPrinter,
                        selectedPaperSize,
                        includePrice,
                        includeBusinessName,
                        thermalProtocol,
                        stickerSize
                    )
                }
            }
        } else {
            pendingOpenBtPickerAfterPermission = false
            onFeedback("Bluetooth permission is required for Bluetooth thermal printing.")
        }
    }

    fun openPairedBluetoothPicker(autoPrintAfterPick: Boolean) {
        printImmediatelyAfterBtPick = autoPrintAfterPick
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            !BillPrinterManager.hasBluetoothConnectPermission(context)
        ) {
            pendingOpenBtPickerAfterPermission = true
            btPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.BLUETOOTH_CONNECT,
                    Manifest.permission.BLUETOOTH_SCAN
                )
            )
            return
        }
        loadPairedBluetoothAndOpenPicker(autoPrintAfterPick)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = "All Inventory Barcodes",
                    fontWeight = FontWeight.Bold,
                    color = SaiPrimaryBlue,
                    fontSize = 18.sp
                )
                Text(
                    text = "${products.size} products • $totalLabelsCount total labels",
                    fontSize = 12.sp,
                    color = Color.Gray
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = SaiPrimaryBlueContainer
                ) {
                    Text(
                        text = "Missing barcodes are automatically generated and saved to each product & synced to Neon DB.",
                        fontSize = 11.sp,
                        color = SaiPrimaryBlue,
                        modifier = Modifier.padding(10.dp)
                    )
                }

                // Quantity mode chips
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = !matchStockQty,
                        onClick = { matchStockQty = false },
                        label = { Text("Fixed Copies", fontSize = 12.sp) },
                        modifier = Modifier.weight(1f),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SaiPrimaryBlue,
                            selectedLabelColor = Color.White
                        )
                    )
                    FilterChip(
                        selected = matchStockQty,
                        onClick = { matchStockQty = true },
                        label = { Text("Match Stock Qty", fontSize = 12.sp) },
                        modifier = Modifier.weight(1f),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SaiOrange,
                            selectedLabelColor = Color.White
                        )
                    )
                }

                if (!matchStockQty) {
                    OutlinedTextField(
                        value = copiesPerProductText,
                        onValueChange = { copiesPerProductText = it.filter { ch -> ch.isDigit() }.take(2) },
                        label = { Text("Copies per Product") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Text(
                    text = "Label Sheet / Thermal Size",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = SaiPrimaryBlue
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    BARCODE_PAPER_OPTIONS.forEach { size ->
                        FilterChip(
                            selected = selectedPaperSize == size,
                            onClick = {
                                selectedPaperSize = size
                                if (BillPrinterManager.isThermalPaperSize(size)) {
                                    val bt = printers.firstOrNull { it.type == PrinterType.BLUETOOTH }
                                    if (bt != null && selectedPrinter?.type != PrinterType.BLUETOOTH) {
                                        selectedPrinter = bt
                                    }
                                }
                            },
                            label = { Text(size, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SaiPrimaryBlue,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }

                // Target Printer Selector
                Text(
                    text = "Print To (Bluetooth Thermal / Printer)",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = SaiPrimaryBlue
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val sortedPrinters = remember(printers) {
                        printers.sortedBy {
                            when (it.type) {
                                PrinterType.BLUETOOTH -> 0
                                PrinterType.IP -> 1
                                PrinterType.WIFI -> 2
                            }
                        }
                    }
                    sortedPrinters.forEach { printer ->
                        val isSel = selectedPrinter?.id == printer.id
                        FilterChip(
                            selected = isSel,
                            onClick = {
                                userPickedPrinterManually = true
                                selectedPrinter = printer
                                selectedPaperSize = if (printer.type == PrinterType.BLUETOOTH) {
                                    defaultThermalSizeFor(printer)
                                } else {
                                    BillPrinterManager.formatPaperSizeLabel(printer.paperSize)
                                }
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = printerTypeIcon(printer.type),
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )
                            },
                            label = {
                                val tag = if (printer.type == PrinterType.BLUETOOTH) " (BT)" else ""
                                Text("${printer.name}$tag", fontSize = 11.sp)
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SaiOrangeContainer,
                                selectedLabelColor = SaiPrimaryBlue
                            )
                        )
                    }

                    FilterChip(
                        selected = false,
                        onClick = { openPairedBluetoothPicker(autoPrintAfterPick = false) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Bluetooth,
                                contentDescription = null,
                                tint = SaiPrimaryBlue,
                                modifier = Modifier.size(14.dp)
                            )
                        },
                        label = {
                            Text(
                                text = if (printers.none { it.type == PrinterType.BLUETOOTH }) {
                                    "Connect Bluetooth Thermal"
                                } else {
                                    "Pick Bluetooth"
                                },
                                fontSize = 11.sp
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = SaiPrimaryBlueContainer,
                            labelColor = SaiPrimaryBlue
                        )
                    )

                    FilterChip(
                        selected = selectedPrinter == null,
                        onClick = {
                            userPickedPrinterManually = true
                            selectedPrinter = null
                        },
                        label = { Text("System / A4 Print", fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SaiPrimaryBlueContainer,
                            selectedLabelColor = SaiPrimaryBlue
                        )
                    )
                }

                if (selectedPrinter?.type == PrinterType.BLUETOOTH || selectedPrinter?.type == PrinterType.IP) {
                    Text(
                        text = "Thermal Printer Mode (Seznik 2-in-1)",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = SaiPrimaryBlue
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ThermalBarcodeProtocol.entries.forEach { proto ->
                            FilterChip(
                                selected = thermalProtocol == proto,
                                onClick = { thermalProtocol = proto },
                                label = { Text("${proto.title} (${proto.subtitle})", fontSize = 11.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SaiOrange,
                                    selectedLabelColor = Color.White
                                )
                            )
                        }
                    }

                    if (thermalProtocol != ThermalBarcodeProtocol.ESC_POS) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            BarcodeLabelGenerator.STICKER_SIZE_PRESETS.forEach { preset ->
                                FilterChip(
                                    selected = stickerSize.id == preset.id,
                                    onClick = { stickerSize = preset },
                                    label = { Text(preset.label, fontSize = 11.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = SaiPrimaryBlue,
                                        selectedLabelColor = Color.White
                                    )
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = includePrice,
                            onCheckedChange = { includePrice = it },
                            colors = CheckboxDefaults.colors(checkedColor = SaiOrange)
                        )
                        Text("Price", fontSize = 12.sp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = includeBusinessName,
                            onCheckedChange = { includeBusinessName = it },
                            colors = CheckboxDefaults.colors(checkedColor = SaiOrange)
                        )
                        Text("Shop Name", fontSize = 12.sp)
                    }
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            if (isBusyPdf || products.isEmpty()) return@OutlinedButton
                            isBusyPdf = true
                            onPrepareProductsWithBarcodes(products) { resolved ->
                                scope.launch {
                                    try {
                                        val pdf = withContext(Dispatchers.IO) {
                                            BarcodeLabelGenerator.generateBarcodePdf(
                                                context = context,
                                                specs = buildSpecs(resolved),
                                                businessName = businessName,
                                                paperSize = selectedPaperSize,
                                                includePrice = includePrice,
                                                includeBusinessName = includeBusinessName
                                            )
                                        }
                                        pendingSavePdfFile = pdf
                                        savePdfLauncher.launch(pdf.name)
                                    } catch (e: Exception) {
                                        onFeedback("Bulk PDF failed: ${e.localizedMessage}")
                                    } finally {
                                        isBusyPdf = false
                                    }
                                }
                            }
                        },
                        enabled = !isBusyPdf && products.isNotEmpty(),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, tint = SaiPrimaryBlue, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save PDF", color = SaiPrimaryBlue, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }

                    OutlinedButton(
                        onClick = {
                            if (isBusyPdf || products.isEmpty()) return@OutlinedButton
                            isBusyPdf = true
                            onPrepareProductsWithBarcodes(products) { resolved ->
                                scope.launch {
                                    try {
                                        val pdf = withContext(Dispatchers.IO) {
                                            BarcodeLabelGenerator.generateBarcodePdf(
                                                context = context,
                                                specs = buildSpecs(resolved),
                                                businessName = businessName,
                                                paperSize = selectedPaperSize,
                                                includePrice = includePrice,
                                                includeBusinessName = includeBusinessName
                                            )
                                        }
                                        BarcodeLabelGenerator.sharePdf(context, pdf, "Inventory Barcodes")
                                    } catch (e: Exception) {
                                        onFeedback("Share PDF failed: ${e.localizedMessage}")
                                    } finally {
                                        isBusyPdf = false
                                    }
                                }
                            }
                        },
                        enabled = !isBusyPdf && products.isNotEmpty(),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = "Share PDF", tint = SaiOrange, modifier = Modifier.size(18.dp))
                    }
                }

                Button(
                    onClick = {
                        if (products.isEmpty()) return@Button
                        val isThermalSize = BillPrinterManager.isThermalPaperSize(selectedPaperSize)
                        val targetPrinter = when {
                            selectedPrinter?.type == PrinterType.BLUETOOTH || selectedPrinter?.type == PrinterType.IP -> selectedPrinter
                            isThermalSize -> {
                                val savedBt = printers.firstOrNull { it.type == PrinterType.BLUETOOTH }
                                if (savedBt != null) {
                                    selectedPrinter = savedBt
                                    savedBt
                                } else if (!userPickedPrinterManually) {
                                    openPairedBluetoothPicker(autoPrintAfterPick = true)
                                    return@Button
                                } else {
                                    selectedPrinter
                                }
                            }
                            else -> selectedPrinter
                        }

                        if (targetPrinter?.type == PrinterType.BLUETOOTH &&
                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                            !BillPrinterManager.hasBluetoothConnectPermission(context)
                        ) {
                            btPermissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.BLUETOOTH_CONNECT,
                                    Manifest.permission.BLUETOOTH_SCAN
                                )
                            )
                            return@Button
                        }
                        onPrepareProductsWithBarcodes(products) { resolved ->
                            onPrintLabels(
                                buildSpecs(resolved),
                                targetPrinter,
                                selectedPaperSize,
                                includePrice,
                                includeBusinessName,
                                thermalProtocol,
                                stickerSize
                            )
                        }
                    },
                    enabled = !isPrinting && !isBusyPdf && products.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = SaiOrange),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                ) {
                    Icon(
                        imageVector = if (selectedPrinter?.type == PrinterType.BLUETOOTH) Icons.Default.Bluetooth else Icons.Default.Print,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = when {
                            selectedPrinter?.type == PrinterType.BLUETOOTH ->
                                "Print All • ${selectedPrinter!!.name} (${thermalProtocol.title})"
                            selectedPrinter != null ->
                                "Print All • ${selectedPrinter!!.name}"
                            BillPrinterManager.isThermalPaperSize(selectedPaperSize) ->
                                "Select Bluetooth Thermal Printer"
                            else ->
                                "Print All ($selectedPaperSize)"
                        },
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = Color.Gray)
            }
        }
    )

    if (showPairedBtPicker) {
        PairedBluetoothThermalPickerDialog(
            devices = pairedBtDevices,
            onRefresh = {
                pairedBtDevices = BillPrinterManager.getPairedBluetoothDevices(context)
            },
            onSelectDevice = { device ->
                showPairedBtPicker = false
                val paperForBt = if (BillPrinterManager.isThermalPaperSize(selectedPaperSize)) {
                    selectedPaperSize
                } else {
                    "58MM (2 inch)"
                }
                val newConfig = PrinterConfig(
                    name = device.name,
                    type = PrinterType.BLUETOOTH,
                    bluetoothMac = device.macAddress,
                    paperSize = paperForBt,
                    printerMode = "CONFIG-1",
                    isDefault = printers.isEmpty()
                )
                onSaveBluetoothPrinter(newConfig) { saved ->
                    userPickedPrinterManually = true
                    selectedPrinter = saved
                    selectedPaperSize = paperForBt
                    if (printImmediatelyAfterBtPick) {
                        printImmediatelyAfterBtPick = false
                        onPrepareProductsWithBarcodes(products) { resolved ->
                            onPrintLabels(
                                buildSpecs(resolved),
                                saved,
                                paperForBt,
                                includePrice,
                                includeBusinessName,
                                thermalProtocol,
                                stickerSize
                            )
                        }
                    }
                }
            },
            onDismiss = {
                showPairedBtPicker = false
                printImmediatelyAfterBtPick = false
            }
        )
    }
}

@Composable
private fun PairedBluetoothThermalPickerDialog(
    devices: List<PairedBluetoothDevice>,
    onRefresh: () -> Unit,
    onSelectDevice: (PairedBluetoothDevice) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Bluetooth, contentDescription = null, tint = SaiPrimaryBlue)
                Text(
                    text = "Select Bluetooth Thermal Printer",
                    fontWeight = FontWeight.Bold,
                    color = SaiPrimaryBlue,
                    fontSize = 16.sp
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (devices.isEmpty()) {
                    Text(
                        text = "No paired Bluetooth devices found. Pair your thermal printer in Android Bluetooth Settings, turn it ON, and tap Refresh.",
                        fontSize = 13.sp,
                        color = Color.Gray
                    )
                } else {
                    Text(
                        text = "Tap your Bluetooth thermal printer to connect & print directly:",
                        fontSize = 12.sp,
                        color = Color.DarkGray
                    )
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 260.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(devices, key = { it.macAddress }) { device ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFFF7F9FC),
                                border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectDevice(device) }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Bluetooth,
                                        contentDescription = null,
                                        tint = SaiOrange,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = device.name,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            color = SaiPrimaryBlue
                                        )
                                        Text(
                                            text = device.macAddress,
                                            fontSize = 11.sp,
                                            color = Color.Gray
                                        )
                                    }
                                    Text(
                                        text = "Select",
                                        color = SaiOrange,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onRefresh) {
                Icon(Icons.Default.Refresh, contentDescription = null, tint = SaiPrimaryBlue, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Refresh", color = SaiPrimaryBlue, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = Color.Gray)
            }
        }
    )
}

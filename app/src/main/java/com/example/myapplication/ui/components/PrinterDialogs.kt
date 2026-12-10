package com.example.myapplication.ui.components

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.filled.BluetoothSearching
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.data.entity.PrinterConfig
import com.example.myapplication.data.model.PrinterType
import com.example.myapplication.ui.theme.SaiOrange
import com.example.myapplication.ui.theme.SaiOrangeContainer
import com.example.myapplication.ui.theme.SaiPrimaryBlue
import com.example.myapplication.ui.theme.SaiPrimaryBlueContainer
import com.example.myapplication.ui.theme.StockNormalGreen
import com.example.myapplication.util.BillPrinterManager
import com.example.myapplication.util.PairedBluetoothDevice

val INVOICE_PAPER_SIZES = listOf(
    "A4",
    "A5",
    "80MM (3 inch)",
    "58MM (2 inch)",
    "50MM (2 inch)"
)

private val PrintSizeButtonNavy = Color(0xFF28557A)

fun printerTypeIcon(type: PrinterType): ImageVector = when (type) {
    PrinterType.WIFI -> Icons.Default.Wifi
    PrinterType.BLUETOOTH -> Icons.Default.Bluetooth
    PrinterType.IP -> Icons.Default.Router
}

fun printerSubtitle(printer: PrinterConfig): String {
    val sizeLabel = BillPrinterManager.formatPaperSizeLabel(printer.paperSize)
    val detail = when (printer.type) {
        PrinterType.WIFI -> {
            if (printer.ipAddress.isNotBlank()) "${printer.ipAddress}:${printer.port}" else "Android Wi-Fi Print Service"
        }
        PrinterType.BLUETOOTH -> printer.bluetoothMac.ifBlank { "Bluetooth Printer" }
        PrinterType.IP -> "${printer.ipAddress}:${printer.port}"
    }
    return "$sizeLabel - ${printer.printerMode} • $detail"
}

/**
 * Matches the "Choose print size -> Select invoice paper size" radio dialog
 * with A4, A5, 80mm Thermal, 58mm Thermal and the navy Continue button.
 */
@Composable
fun ChoosePrintSizeDialog(
    initialPaperSize: String,
    onContinue: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedSize by remember(initialPaperSize) {
        mutableStateOf(BillPrinterManager.formatPaperSizeLabel(initialPaperSize))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Choose print size",
                    fontSize = 13.sp,
                    color = Color.Gray,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "Select invoice paper size",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF1F2937)
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                INVOICE_PAPER_SIZES.forEach { sizeOption ->
                    val isSelected = selectedSize == sizeOption
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedSize = sizeOption }
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = { selectedSize = sizeOption },
                            colors = RadioButtonDefaults.colors(
                                selectedColor = PrintSizeButtonNavy,
                                unselectedColor = Color.Gray
                            )
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = sizeOption,
                            fontSize = 15.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            color = Color(0xFF1F2937)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Button(
                    onClick = { onContinue(selectedSize) },
                    colors = ButtonDefaults.buttonColors(containerColor = PrintSizeButtonNavy),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier
                        .width(150.dp)
                        .height(44.dp)
                ) {
                    Text(
                        text = "Continue",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp
                    )
                }
            }
        },
        dismissButton = null
    )
}

@Composable
fun SelectedPrinterSelectorCard(
    selectedPrinter: PrinterConfig?,
    onSelectPrinterClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onSelectPrinterClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(SaiPrimaryBlueContainer, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = selectedPrinter?.let { printerTypeIcon(it.type) } ?: Icons.Default.Print,
                    contentDescription = null,
                    tint = SaiPrimaryBlue,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Selected Printer",
                    fontSize = 11.sp,
                    color = Color.Gray,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = selectedPrinter?.name ?: "System / Wi-Fi Print",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = SaiPrimaryBlue
                )
                Text(
                    text = selectedPrinter?.let { printerSubtitle(it) }
                        ?: "Tap to choose Wi-Fi, Bluetooth or IP printer",
                    fontSize = 11.sp,
                    color = Color.DarkGray
                )
            }
            OutlinedButton(
                onClick = onSelectPrinterClick,
                shape = RoundedCornerShape(8.dp)
            ) {
                Text("Select", color = SaiOrange, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
    }
}

@Composable
fun SelectPrinterDialog(
    title: String = "Select Printer",
    printers: List<PrinterConfig>,
    selectedPrinterId: Long? = null,
    onSelectPrinter: (PrinterConfig?) -> Unit,
    onAddNewPrinter: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold, color = SaiPrimaryBlue) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (printers.isEmpty()) {
                    Text(
                        text = "No saved printers yet. Add a Wi-Fi, Bluetooth, or IP printer, or use System Wi-Fi Print below.",
                        fontSize = 13.sp,
                        color = Color.Gray
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 260.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(printers, key = { it.id }) { printer ->
                            val isSelected = selectedPrinterId == printer.id
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSelected) SaiPrimaryBlueContainer else Color(0xFFF7F9FC),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectPrinter(printer) }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = printerTypeIcon(printer.type),
                                        contentDescription = null,
                                        tint = SaiPrimaryBlue,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = printer.name,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp,
                                                color = SaiPrimaryBlue
                                            )
                                            if (printer.isDefault) {
                                                Surface(
                                                    color = SaiOrangeContainer,
                                                    shape = RoundedCornerShape(4.dp)
                                                ) {
                                                    Text(
                                                        text = "DEFAULT",
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = SaiOrange,
                                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = printerSubtitle(printer),
                                            fontSize = 11.sp,
                                            color = Color.DarkGray
                                        )
                                    }
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Default.CheckCircle,
                                            contentDescription = "Selected",
                                            tint = StockNormalGreen,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (selectedPrinterId == null) SaiPrimaryBlueContainer else Color(0xFFF7F9FC),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectPrinter(null) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Wifi,
                            contentDescription = null,
                            tint = SaiOrange,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "System / Wi-Fi Print (PDF)",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = SaiPrimaryBlue
                            )
                            Text(
                                text = "Print via Android Print Service using default paper size",
                                fontSize = 11.sp,
                                color = Color.Gray
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onAddNewPrinter,
                colors = ButtonDefaults.buttonColors(containerColor = SaiOrange)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                Spacer(modifier = Modifier.width(4.dp))
                Text("Add Printer", color = Color.White, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddEditPrinterDialog(
    initialPrinter: PrinterConfig? = null,
    initialPaperSize: String = "80mm Thermal",
    onDismiss: () -> Unit,
    onSave: (PrinterConfig) -> Unit
) {
    val context = LocalContext.current

    // Step 0: Choose print size (A4 / A5 / 80mm Thermal / 58mm Thermal -> Continue)
    // Step 1: Configure Wi-Fi / Bluetooth / IP Printer details
    var step by remember(initialPrinter) { mutableIntStateOf(if (initialPrinter == null) 0 else 1) }

    var paperSize by remember(initialPrinter, initialPaperSize) {
        mutableStateOf(
            BillPrinterManager.formatPaperSizeLabel(initialPrinter?.paperSize ?: initialPaperSize)
        )
    }
    var printerType by remember(initialPrinter) {
        mutableStateOf(
            initialPrinter?.type ?: if (BillPrinterManager.isThermalPaperSize(paperSize)) {
                PrinterType.BLUETOOTH
            } else {
                PrinterType.WIFI
            }
        )
    }
    var name by remember(initialPrinter) { mutableStateOf(initialPrinter?.name ?: "") }
    var ipAddress by remember(initialPrinter) { mutableStateOf(initialPrinter?.ipAddress ?: "") }
    var portText by remember(initialPrinter) { mutableStateOf((initialPrinter?.port ?: 9100).toString()) }
    var bluetoothMac by remember(initialPrinter) { mutableStateOf(initialPrinter?.bluetoothMac ?: "") }
    var isDefault by remember(initialPrinter) { mutableStateOf(initialPrinter?.isDefault ?: false) }

    var validationError by remember { mutableStateOf<String?>(null) }
    var pairedDevices by remember { mutableStateOf<List<PairedBluetoothDevice>>(emptyList()) }
    var showPairedDevicesPicker by remember { mutableStateOf(false) }
    var bluetoothHint by remember { mutableStateOf<String?>(null) }

    fun loadPairedBluetoothDevices() {
        if (!BillPrinterManager.isBluetoothEnabled(context)) {
            bluetoothHint = "Bluetooth is OFF. Turn on Bluetooth and pair your printer in Android Settings first."
            pairedDevices = emptyList()
            showPairedDevicesPicker = true
            return
        }
        val list = BillPrinterManager.getPairedBluetoothDevices(context)
        pairedDevices = list
        bluetoothHint = if (list.isEmpty()) {
            "No paired Bluetooth printers found. Pair your printer in phone Bluetooth settings first."
        } else {
            null
        }
        showPairedDevicesPicker = true
    }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions.values.all { it }
        if (granted || BillPrinterManager.hasBluetoothConnectPermission(context)) {
            loadPairedBluetoothDevices()
        } else {
            bluetoothHint = "Bluetooth permission denied. Allow Nearby Devices permission or enter MAC manually."
        }
    }

    if (step == 0) {
        ChoosePrintSizeDialog(
            initialPaperSize = paperSize,
            onContinue = { chosenSize ->
                paperSize = chosenSize
                if (initialPrinter == null) {
                    printerType = if (BillPrinterManager.isThermalPaperSize(chosenSize)) {
                        PrinterType.BLUETOOTH
                    } else {
                        PrinterType.WIFI
                    }
                }
                step = 1
            },
            onDismiss = onDismiss
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (initialPrinter == null) "Add Printer" else "Edit Printer",
                fontWeight = FontWeight.Bold,
                color = SaiPrimaryBlue
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Selected Paper Size banner with quick Change button
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = SaiPrimaryBlueContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { step = 0 }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Invoice Paper Size", fontSize = 11.sp, color = Color.DarkGray)
                            Text(
                                text = paperSize,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = SaiPrimaryBlue
                            )
                        }
                        Text(
                            text = "Change",
                            color = SaiOrange,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }

                Text("Printer Connection Type", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = SaiPrimaryBlue)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrinterType.entries.forEach { type ->
                        FilterChip(
                            selected = printerType == type,
                            onClick = {
                                printerType = type
                                validationError = null
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = printerTypeIcon(type),
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text(type.displayName) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SaiPrimaryBlue,
                                selectedLabelColor = Color.White,
                                selectedLeadingIconColor = Color.White
                            )
                        )
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        validationError = null
                    },
                    label = { Text("Printer Name *") },
                    placeholder = {
                        Text(
                            when (printerType) {
                                PrinterType.WIFI -> "e.g., Office Wi-Fi ($paperSize)"
                                PrinterType.BLUETOOTH -> "e.g., Counter BT ($paperSize)"
                                PrinterType.IP -> "e.g., LAN IP Printer ($paperSize)"
                            }
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                when (printerType) {
                    PrinterType.WIFI -> {
                        val isThermal = BillPrinterManager.isThermalPaperSize(paperSize)
                        Text(
                            text = if (!isThermal) {
                                "$paperSize Wi-Fi printing uses Android's built-in Wi-Fi / Mopria Print Service."
                            } else {
                                "Enter the Wi-Fi thermal printer's IP & Port (default 9100), or leave blank to use Android Print Service."
                            },
                            fontSize = 11.5.sp,
                            color = Color.Gray
                        )
                        if (isThermal) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = ipAddress,
                                    onValueChange = { ipAddress = it },
                                    label = { Text("Wi-Fi IP (optional)") },
                                    placeholder = { Text("192.168.1.100") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1.5f)
                                )
                                OutlinedTextField(
                                    value = portText,
                                    onValueChange = { portText = it },
                                    label = { Text("Port") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.weight(0.8f)
                                )
                            }
                        }
                    }

                    PrinterType.IP -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = ipAddress,
                                onValueChange = {
                                    ipAddress = it
                                    validationError = null
                                },
                                label = { Text("IP Address *") },
                                placeholder = { Text("192.168.1.100") },
                                singleLine = true,
                                modifier = Modifier.weight(1.5f)
                            )
                            OutlinedTextField(
                                value = portText,
                                onValueChange = { portText = it },
                                label = { Text("Port") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(0.8f)
                            )
                        }
                        Text(
                            text = "Connects directly to TCP/IP ESC/POS thermal printers (standard port: 9100).",
                            fontSize = 11.5.sp,
                            color = Color.Gray
                        )
                    }

                    PrinterType.BLUETOOTH -> {
                        Button(
                            onClick = {
                                if (BillPrinterManager.hasBluetoothConnectPermission(context)) {
                                    loadPairedBluetoothDevices()
                                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    btPermissionLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.BLUETOOTH_CONNECT,
                                            Manifest.permission.BLUETOOTH_SCAN
                                        )
                                    )
                                } else {
                                    loadPairedBluetoothDevices()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = SaiPrimaryBlue),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.BluetoothSearching,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = Color.White
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Select Paired Bluetooth Printer", color = Color.White, fontSize = 13.sp)
                        }

                        OutlinedTextField(
                            value = bluetoothMac,
                            onValueChange = {
                                bluetoothMac = it
                                validationError = null
                            },
                            label = { Text("Bluetooth MAC Address *") },
                            placeholder = { Text("AA:BB:CC:DD:EE:FF") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        bluetoothHint?.let { hint ->
                            Text(text = hint, fontSize = 11.5.sp, color = SaiOrange)
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { isDefault = !isDefault }
                ) {
                    Checkbox(
                        checked = isDefault,
                        onCheckedChange = { isDefault = it },
                        colors = CheckboxDefaults.colors(checkedColor = SaiOrange)
                    )
                    Text("Set as Default Printer", fontSize = 13.sp, color = SaiPrimaryBlue, fontWeight = FontWeight.Medium)
                }

                validationError?.let { err ->
                    Text(text = err, color = Color(0xFFD32F2F), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmedName = name.trim()
                    val trimmedIp = ipAddress.trim()
                    val trimmedMac = bluetoothMac.trim().uppercase()
                    val parsedPort = portText.toIntOrNull()?.takeIf { it in 1..65535 } ?: 9100

                    when {
                        trimmedName.isBlank() -> {
                            validationError = "Please enter a printer name."
                        }
                        printerType == PrinterType.IP && trimmedIp.isBlank() -> {
                            validationError = "Please enter the printer IP address."
                        }
                        printerType == PrinterType.BLUETOOTH && trimmedMac.isBlank() -> {
                            validationError = "Please pick a paired Bluetooth printer or enter its MAC address."
                        }
                        else -> {
                            onSave(
                                PrinterConfig(
                                    id = initialPrinter?.id ?: 0L,
                                    name = trimmedName,
                                    type = printerType,
                                    ipAddress = if (printerType == PrinterType.BLUETOOTH) "" else trimmedIp,
                                    port = parsedPort,
                                    bluetoothMac = if (printerType == PrinterType.BLUETOOTH) trimmedMac else "",
                                    paperSize = paperSize,
                                    isDefault = isDefault
                                )
                            )
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = PrintSizeButtonNavy)
            ) {
                Text("Save Printer", color = Color.White, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { step = 0 }) { Text("Paper Size") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )

    if (showPairedDevicesPicker) {
        AlertDialog(
            onDismissRequest = { showPairedDevicesPicker = false },
            title = { Text("Paired Bluetooth Devices", fontWeight = FontWeight.Bold, color = SaiPrimaryBlue) },
            text = {
                if (pairedDevices.isEmpty()) {
                    Text(
                        text = bluetoothHint ?: "No paired Bluetooth devices found.",
                        fontSize = 13.sp,
                        color = Color.Gray
                    )
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                        items(pairedDevices, key = { it.macAddress }) { device ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (name.isBlank()) name = device.name
                                        bluetoothMac = device.macAddress
                                        validationError = null
                                        bluetoothHint = null
                                        showPairedDevicesPicker = false
                                    }
                                    .padding(vertical = 10.dp)
                            ) {
                                Text(device.name, fontWeight = FontWeight.Bold, color = SaiPrimaryBlue, fontSize = 14.sp)
                                Text(device.macAddress, fontSize = 12.sp, color = Color.Gray)
                            }
                            HorizontalDivider()
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showPairedDevicesPicker = false }) { Text("Close") }
            }
        )
    }
}

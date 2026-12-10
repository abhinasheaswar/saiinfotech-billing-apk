package com.example.myapplication.ui.screens.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Print
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.data.entity.PrinterConfig
import com.example.myapplication.data.model.PrinterType
import com.example.myapplication.ui.components.printerTypeIcon
import com.example.myapplication.ui.theme.SaiOrange
import com.example.myapplication.ui.theme.SaiPrimaryBlue
import com.example.myapplication.ui.theme.StockLowRed
import com.example.myapplication.ui.theme.StockNormalGreen
import com.example.myapplication.ui.viewmodel.PrinterViewModel
import com.example.myapplication.util.BillPrinterManager
import com.example.myapplication.util.PairedBluetoothDevice

private val SetupTopBarBlue = Color(0xFF0E4785)
private val SetupSurfaceCard = Color(0xFFF6F7F9)
private val SetupGreenDot = Color(0xFF2E9E5B)

private val PRINTER_SIZE_OPTIONS = listOf(
    "50MM (2 inch)",
    "58MM (2 inch)",
    "80MM (3 inch)",
    "A4",
    "A5"
)

private val PRINTER_MODE_OPTIONS = listOf(
    "CONFIG-1",
    "CONFIG-2",
    "IMAGE"
)

private val FONT_SIZE_OPTIONS = listOf(
    "Small",
    "Medium",
    "Large"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrinterSetupScreen(
    printerViewModel: PrinterViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val printers by printerViewModel.printers.collectAsState()
    val defaultPrinter by printerViewModel.defaultPrinter.collectAsState()
    val isPrinting by printerViewModel.isPrinting.collectAsState()
    val userMessage by printerViewModel.userMessage.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    // null = List Screen; non-null = Add/Edit Form Screen (id == 0L for new)
    var editingFormPrinter by remember { mutableStateOf<PrinterConfig?>(null) }
    var printerToDelete by remember { mutableStateOf<PrinterConfig?>(null) }

    LaunchedEffect(userMessage) {
        userMessage?.let {
            snackbarHostState.showSnackbar(it)
            printerViewModel.clearUserMessage()
        }
    }

    BackHandler(enabled = editingFormPrinter != null) {
        editingFormPrinter = null
    }

    val currentForm = editingFormPrinter
    if (currentForm != null) {
        ThermalPrinterFormScreen(
            initialPrinter = currentForm,
            isPrinting = isPrinting,
            snackbarHostState = snackbarHostState,
            onNavigateBack = { editingFormPrinter = null },
            onTestPrint = { previewConfig ->
                printerViewModel.testPrint(context, previewConfig)
            },
            onSave = { updated ->
                printerViewModel.savePrinter(updated) {
                    editingFormPrinter = null
                }
            },
            modifier = modifier
        )
        return
    }

    val activeDefault = defaultPrinter ?: printers.firstOrNull()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Thermal Printer Setup",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 19.sp
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SetupTopBarBlue)
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = modifier
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(Color.White)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Default Printer",
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = Color(0xFF1F2937)
            )

            if (activeDefault != null) {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = SetupSurfaceCard),
                    elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { editingFormPrinter = activeDefault }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = printerTypeIcon(activeDefault.type),
                                contentDescription = null,
                                tint = Color(0xFF111827),
                                modifier = Modifier.size(34.dp)
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = activeDefault.name,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    color = Color(0xFF111827)
                                )
                                Text(
                                    text = printerAddressLine(activeDefault),
                                    fontSize = 13.sp,
                                    color = Color(0xFF4B5563)
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Box(
                                    modifier = Modifier
                                        .size(11.dp)
                                        .clip(CircleShape)
                                        .background(SetupGreenDot)
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = BillPrinterManager.formatPaperSizeLabel(activeDefault.paperSize),
                                    fontSize = 12.sp,
                                    color = Color(0xFF374151),
                                    textAlign = TextAlign.End
                                )
                                Text(
                                    text = activeDefault.printerMode,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = Color(0xFF374151),
                                    textAlign = TextAlign.End
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = { printerViewModel.testPrint(context, activeDefault) },
                            enabled = !isPrinting,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Default.Print,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp),
                                tint = SetupTopBarBlue
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isPrinting) "Printing..." else "Test Print",
                                color = SetupTopBarBlue,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            } else {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = SetupSurfaceCard),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "No default printer configured yet. Tap 'Add Printer +' below to connect your Bluetooth, Wi-Fi, or IP printer.",
                        fontSize = 13.sp,
                        color = Color.Gray,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }

            HorizontalDivider(color = Color(0xFFE5E7EB))

            // Saved Printers List
            printers.forEach { printer ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.White,
                    shadowElevation = 1.dp,
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE5E7EB)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { editingFormPrinter = printer }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = printerTypeIcon(printer.type),
                            contentDescription = null,
                            tint = Color(0xFF111827),
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = printer.name,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = Color(0xFF111827)
                            )
                            Text(
                                text = printerAddressLine(printer),
                                fontSize = 12.5.sp,
                                color = Color(0xFF4B5563)
                            )
                            Text(
                                text = "${BillPrinterManager.formatPaperSizeLabel(printer.paperSize)}-${printer.printerMode}",
                                fontSize = 12.5.sp,
                                color = Color(0xFF4B5563)
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { editingFormPrinter = printer },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = "Edit Printer",
                                        tint = Color(0xFF2B6CB0),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { printerToDelete = printer },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = "Delete Printer",
                                        tint = StockLowRed,
                                        modifier = Modifier.size(21.dp)
                                    )
                                }
                            }
                            Text(
                                text = if (printer.isDefault) "Default" else "Set Default",
                                color = if (printer.isDefault) SetupTopBarBlue else SaiOrange,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                modifier = Modifier
                                    .clickable {
                                        if (!printer.isDefault) {
                                            printerViewModel.setDefaultPrinter(printer.id)
                                        }
                                    }
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            // Add Printer + Card (matching screenshot)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color.White,
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE5E7EB)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        editingFormPrinter = PrinterConfig(
                            id = 0L,
                            name = "",
                            type = PrinterType.BLUETOOTH,
                            paperSize = "50MM (2 inch)",
                            printerMode = "CONFIG-1",
                            fontSize = "Medium",
                            autoPrint = false,
                            openCashDrawer = false,
                            disconnectAfterPrint = true,
                            autoCut = false,
                            isDefault = printers.isEmpty()
                        )
                    }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Print,
                        contentDescription = null,
                        tint = Color(0xFF111827),
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Text(
                        text = "Add Printer",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp,
                        color = Color(0xFF111827),
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Add Printer",
                        tint = Color(0xFF111827),
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }
    }

    printerToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { printerToDelete = null },
            title = { Text("Delete Printer?", fontWeight = FontWeight.Bold, color = SaiPrimaryBlue) },
            text = { Text("Remove '${target.name}' from saved printers?") },
            confirmButton = {
                TextButton(onClick = {
                    printerViewModel.deletePrinter(target)
                    printerToDelete = null
                }) {
                    Text("Delete", color = StockLowRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { printerToDelete = null }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ThermalPrinterFormScreen(
    initialPrinter: PrinterConfig,
    isPrinting: Boolean,
    snackbarHostState: SnackbarHostState,
    onNavigateBack: () -> Unit,
    onTestPrint: (PrinterConfig) -> Unit,
    onSave: (PrinterConfig) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isEditing = initialPrinter.id != 0L

    var printerType by remember(initialPrinter) { mutableStateOf(initialPrinter.type) }
    var printerName by remember(initialPrinter) { mutableStateOf(initialPrinter.name) }
    var bluetoothMac by remember(initialPrinter) { mutableStateOf(initialPrinter.bluetoothMac) }
    var ipAddress by remember(initialPrinter) { mutableStateOf(initialPrinter.ipAddress) }
    var portText by remember(initialPrinter) { mutableStateOf(initialPrinter.port.toString()) }
    var printerSize by remember(initialPrinter) {
        mutableStateOf(BillPrinterManager.formatPaperSizeLabel(initialPrinter.paperSize))
    }
    var printerMode by remember(initialPrinter) {
        mutableStateOf(initialPrinter.printerMode.ifBlank { "CONFIG-1" })
    }
    var fontSize by remember(initialPrinter) {
        mutableStateOf(initialPrinter.fontSize.ifBlank { "Medium" })
    }
    var enableAutoPrint by remember(initialPrinter) { mutableStateOf(initialPrinter.autoPrint) }
    var openCashDrawer by remember(initialPrinter) { mutableStateOf(initialPrinter.openCashDrawer) }
    var disconnectAfterPrint by remember(initialPrinter) { mutableStateOf(initialPrinter.disconnectAfterPrint) }
    var autoCut by remember(initialPrinter) { mutableStateOf(initialPrinter.autoCut) }

    var validationError by remember { mutableStateOf<String?>(null) }
    var showBtPicker by remember { mutableStateOf(false) }
    var pairedDevices by remember { mutableStateOf<List<PairedBluetoothDevice>>(emptyList()) }
    var btHint by remember { mutableStateOf<String?>(null) }

    fun openPairedBluetoothPicker() {
        if (!BillPrinterManager.isBluetoothEnabled(context)) {
            btHint = "Bluetooth is OFF. Turn on Bluetooth and pair your thermal printer in phone settings first."
            pairedDevices = emptyList()
            showBtPicker = true
            return
        }
        val devices = BillPrinterManager.getPairedBluetoothDevices(context)
        pairedDevices = devices
        btHint = if (devices.isEmpty()) {
            "No paired Bluetooth devices found. Pair 'Seznik 2in1 Printer' in phone Bluetooth settings first."
        } else {
            null
        }
        showBtPicker = true
    }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        if (granted.values.all { it } || BillPrinterManager.hasBluetoothConnectPermission(context)) {
            openPairedBluetoothPicker()
        } else {
            btHint = "Allow Bluetooth / Nearby Devices permission to select paired printers."
            showBtPicker = true
        }
    }

    fun requestBluetoothAndPick() {
        if (BillPrinterManager.hasBluetoothConnectPermission(context)) {
            openPairedBluetoothPicker()
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            btPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.BLUETOOTH_CONNECT,
                    Manifest.permission.BLUETOOTH_SCAN
                )
            )
        } else {
            openPairedBluetoothPicker()
        }
    }

    fun buildCurrentConfig(): PrinterConfig? {
        val trimmedName = printerName.trim()
        val trimmedMac = bluetoothMac.trim().uppercase()
        val trimmedIp = ipAddress.trim()
        val parsedPort = portText.toIntOrNull()?.takeIf { it in 1..65535 } ?: 9100

        when {
            printerType == PrinterType.BLUETOOTH && trimmedMac.isBlank() -> {
                validationError = "Please tap 'change' to select your Bluetooth printer."
                return null
            }
            printerType == PrinterType.IP && trimmedIp.isBlank() -> {
                validationError = "Please enter the IP address for IP printer."
                return null
            }
            trimmedName.isBlank() -> {
                validationError = "Please enter a printer name."
                return null
            }
        }
        validationError = null
        return initialPrinter.copy(
            name = trimmedName,
            type = printerType,
            ipAddress = if (printerType == PrinterType.BLUETOOTH) "" else trimmedIp,
            port = parsedPort,
            bluetoothMac = if (printerType == PrinterType.BLUETOOTH) trimmedMac else "",
            paperSize = printerSize,
            printerMode = printerMode,
            fontSize = fontSize,
            autoPrint = enableAutoPrint,
            openCashDrawer = openCashDrawer,
            disconnectAfterPrint = disconnectAfterPrint,
            autoCut = autoCut
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Thermal Printer Setup",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 19.sp
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SetupTopBarBlue)
            )
        },
        bottomBar = {
            Surface(color = Color.White, shadowElevation = 4.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            buildCurrentConfig()?.let { onTestPrint(it) }
                        },
                        enabled = !isPrinting,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                    ) {
                        Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(18.dp), tint = SetupTopBarBlue)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Test Print", color = SetupTopBarBlue, fontWeight = FontWeight.Bold)
                    }

                    Button(
                        onClick = {
                            buildCurrentConfig()?.let { onSave(it) }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = SetupTopBarBlue),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1.3f)
                            .height(50.dp)
                    ) {
                        Text(
                            text = if (isEditing) "Update" else "Save Printer",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = modifier
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(Color.White)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Connection Type Selector (Bluetooth / Wi-Fi / IP)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrinterType.entries.forEach { type ->
                    FilterChip(
                        selected = printerType == type,
                        onClick = {
                            printerType = type
                            validationError = null
                            if (!isEditing) {
                                printerSize = when (type) {
                                    PrinterType.BLUETOOTH -> "50MM (2 inch)"
                                    PrinterType.IP -> "80MM (3 inch)"
                                    PrinterType.WIFI -> "A4"
                                }
                            }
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
                            selectedContainerColor = SetupTopBarBlue,
                            selectedLabelColor = Color.White,
                            selectedLeadingIconColor = Color.White
                        )
                    )
                }
            }

            // Printer Size Dropdown
            SetupDropdownRow(
                label = "Printer Size :",
                selectedValue = printerSize,
                options = PRINTER_SIZE_OPTIONS,
                onSelect = { printerSize = it }
            )

            // Printer Mode Dropdown
            SetupDropdownRow(
                label = "Printer Mode :",
                selectedValue = printerMode,
                options = PRINTER_MODE_OPTIONS,
                onSelect = { printerMode = it }
            )

            // Font Size Dropdown
            SetupDropdownRow(
                label = "Font size :",
                selectedValue = fontSize,
                options = FONT_SIZE_OPTIONS,
                onSelect = { fontSize = it }
            )

            // Toggles matching Photo 3
            SetupToggleRow(
                label = "Enable Auto Print :",
                checked = enableAutoPrint,
                onCheckedChange = { enableAutoPrint = it }
            )
            SetupToggleRow(
                label = "Open Cash Drawer :",
                checked = openCashDrawer,
                onCheckedChange = { openCashDrawer = it }
            )
            SetupToggleRow(
                label = "Disconnect after every print :",
                checked = disconnectAfterPrint,
                onCheckedChange = { disconnectAfterPrint = it }
            )
            SetupToggleRow(
                label = "Auto-Cut after printing :",
                checked = autoCut,
                onCheckedChange = { autoCut = it }
            )

            Spacer(modifier = Modifier.height(4.dp))

            // Device Selector Card matching Photo 3 (Seznik 2in1 Printer / MAC + change)
            when (printerType) {
                PrinterType.BLUETOOTH -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color.White,
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE5E7EB)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { requestBluetoothAndPick() }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Print,
                                contentDescription = null,
                                tint = Color(0xFF111827),
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = printerName.ifBlank { "Select Bluetooth Printer" },
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = Color(0xFF111827)
                                )
                                Text(
                                    text = bluetoothMac.ifBlank { "Tap 'change' to pick paired printer" },
                                    fontSize = 12.5.sp,
                                    color = Color(0xFF4B5563)
                                )
                            }
                            Text(
                                text = "change",
                                color = SetupTopBarBlue,
                                fontWeight = FontWeight.Medium,
                                fontSize = 14.sp,
                                modifier = Modifier
                                    .clickable { requestBluetoothAndPick() }
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                            )
                        }
                    }

                    OutlinedTextField(
                        value = printerName,
                        onValueChange = {
                            printerName = it
                            validationError = null
                        },
                        label = { Text("Printer Display Name") },
                        placeholder = { Text("e.g., Seznik 2in1 Printer") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                PrinterType.IP -> {
                    OutlinedTextField(
                        value = printerName,
                        onValueChange = {
                            printerName = it
                            validationError = null
                        },
                        label = { Text("Printer Name *") },
                        placeholder = { Text("e.g., Counter IP Printer") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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
                }

                PrinterType.WIFI -> {
                    OutlinedTextField(
                        value = printerName,
                        onValueChange = {
                            printerName = it
                            validationError = null
                        },
                        label = { Text("Wi-Fi Printer Name *") },
                        placeholder = { Text("e.g., Office Wi-Fi Printer") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (BillPrinterManager.isThermalPaperSize(printerSize)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = ipAddress,
                                onValueChange = { ipAddress = it },
                                label = { Text("Wi-Fi Thermal IP (optional)") },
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
                    } else {
                        Text(
                            text = "Uses Android Wi-Fi / Mopria Print Service for $printerSize GST invoices and quotations.",
                            fontSize = 12.sp,
                            color = Color.Gray
                        )
                    }
                }
            }

            validationError?.let { err ->
                Text(
                    text = err,
                    color = StockLowRed,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    if (showBtPicker) {
        AlertDialog(
            onDismissRequest = { showBtPicker = false },
            title = { Text("Paired Bluetooth Printers", fontWeight = FontWeight.Bold, color = SaiPrimaryBlue) },
            text = {
                if (pairedDevices.isEmpty()) {
                    Text(
                        text = btHint ?: "No paired Bluetooth devices found.",
                        fontSize = 13.sp,
                        color = Color.Gray
                    )
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 280.dp)) {
                        items(pairedDevices, key = { it.macAddress }) { device ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        printerName = device.name
                                        bluetoothMac = device.macAddress
                                        validationError = null
                                        showBtPicker = false
                                    }
                                    .padding(vertical = 10.dp)
                            ) {
                                Text(device.name, fontWeight = FontWeight.Bold, color = SaiPrimaryBlue, fontSize = 15.sp)
                                Text(device.macAddress, fontSize = 12.5.sp, color = Color.Gray)
                            }
                            HorizontalDivider()
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { requestBluetoothAndPick() }) {
                    Text("Refresh", color = SaiOrange, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBtPicker = false }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun SetupDropdownRow(
    label: String,
    selectedValue: String,
    options: List<String>,
    onSelect: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 15.sp,
            color = Color(0xFF1F2937),
            modifier = Modifier.weight(1f)
        )
        Box(modifier = Modifier.weight(1.1f)) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color.White,
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE5E7EB)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = true }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = selectedValue,
                        fontSize = 14.sp,
                        color = Color(0xFF111827)
                    )
                    Icon(
                        imageVector = Icons.Default.ArrowDropDown,
                        contentDescription = null,
                        tint = Color.Gray
                    )
                }
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                options.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option) },
                        onClick = {
                            onSelect(option)
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SetupToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 15.sp,
            color = Color(0xFF1F2937),
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedTrackColor = StockNormalGreen,
                checkedThumbColor = Color.White
            )
        )
    }
}

private fun printerAddressLine(printer: PrinterConfig): String = when (printer.type) {
    PrinterType.BLUETOOTH -> printer.bluetoothMac.ifBlank { "Bluetooth Printer" }
    PrinterType.IP -> "${printer.ipAddress}:${printer.port}"
    PrinterType.WIFI -> if (printer.ipAddress.isNotBlank()) "${printer.ipAddress}:${printer.port}" else "Wi-Fi Print Service"
}

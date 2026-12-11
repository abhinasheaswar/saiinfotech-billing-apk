package com.example.myapplication.ui.screens.settings

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarOutline
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.R
import com.example.myapplication.data.entity.CompanySettings
import com.example.myapplication.data.entity.PrinterConfig
import com.example.myapplication.ui.components.AddEditPrinterDialog
import com.example.myapplication.ui.components.ChoosePrintSizeDialog
import com.example.myapplication.ui.components.printerSubtitle
import com.example.myapplication.ui.components.printerTypeIcon
import com.example.myapplication.ui.theme.SaiOrange
import com.example.myapplication.ui.theme.SaiOrangeContainer
import com.example.myapplication.ui.theme.SaiPrimaryBlue
import com.example.myapplication.ui.theme.SaiPrimaryBlueContainer
import com.example.myapplication.ui.theme.StockLowRed
import com.example.myapplication.ui.theme.StockNormalGreen
import com.example.myapplication.ui.viewmodel.PrinterViewModel
import com.example.myapplication.ui.viewmodel.SettingsViewModel
import com.example.myapplication.util.UpiQrHelper
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    printerViewModel: PrinterViewModel,
    onNavigateBack: () -> Unit,
    onOpenPrinterSetup: () -> Unit,
    loggedInUsername: String = "",
    onLogout: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val existingSettings by viewModel.companySettings.collectAsState()
    val neonConfig by viewModel.neonServerConfig.collectAsState()
    val cloudSyncState by viewModel.cloudSyncState.collectAsState()
    val userMessage by viewModel.userMessage.collectAsState()
    val printers by printerViewModel.printers.collectAsState()
    val defaultPaperSize by printerViewModel.defaultPaperSize.collectAsState()
    val printerMessage by printerViewModel.userMessage.collectAsState()
    val isPrinting by printerViewModel.isPrinting.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    var showAddPrinterDialog by remember { mutableStateOf(false) }
    var showChoosePrintSizeDialog by remember { mutableStateOf(false) }
    var editingPrinter by remember { mutableStateOf<PrinterConfig?>(null) }
    var printerToDelete by remember { mutableStateOf<PrinterConfig?>(null) }

    var neonEnabled by remember(neonConfig) { mutableStateOf(neonConfig.enabled) }
    var neonDatabaseUrl by remember(neonConfig) { mutableStateOf(neonConfig.databaseUrl) }
    var neonApiKey by remember(neonConfig) { mutableStateOf(neonConfig.apiKey) }
    var showDatabaseUrl by remember { mutableStateOf(false) }
    var showApiKey by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        printerViewModel.loadDefaultPaperSize(context)
    }

    var initialized by remember { mutableStateOf(false) }
    var businessName by remember { mutableStateOf("SAI INFOTECH") }
    var gstin by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var invoicePrefix by remember { mutableStateOf("INV-2026-") }
    var quotationPrefix by remember { mutableStateOf("QUO-2026-") }
    var defaultGstRate by remember { mutableDoubleStateOf(18.0) }
    var termsAndConditions by remember { mutableStateOf("") }
    var bankDetailsEnabled by remember { mutableStateOf(true) }
    var bankName by remember { mutableStateOf("") }
    var accountNumber by remember { mutableStateOf("") }
    var ifscCode by remember { mutableStateOf("") }
    var branch by remember { mutableStateOf("") }
    var upiEnabled by remember { mutableStateOf(true) }
    var upiId by remember { mutableStateOf("") }
    var upiName by remember { mutableStateOf("") }

    var pendingRestoreUri by remember { mutableStateOf<Uri?>(null) }

    val gstOptions = listOf(0.0, 5.0, 12.0, 18.0, 28.0)

    LaunchedEffect(existingSettings) {
        val current = existingSettings
        if (current != null && !initialized) {
            businessName = current.businessName
            gstin = current.gstin
            phone = current.phone
            email = current.email
            address = current.address
            invoicePrefix = current.invoicePrefix
            quotationPrefix = current.quotationPrefix
            defaultGstRate = current.defaultGstRate
            termsAndConditions = current.termsAndConditions
            bankDetailsEnabled = current.bankDetailsEnabled
            bankName = current.bankName
            accountNumber = current.accountNumber
            ifscCode = current.ifscCode
            branch = current.branch
            upiEnabled = current.upiEnabled
            upiId = current.upiId
            upiName = current.upiName
            initialized = true
        }
    }

    LaunchedEffect(userMessage) {
        userMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearUserMessage()
        }
    }

    LaunchedEffect(printerMessage) {
        printerMessage?.let {
            snackbarHostState.showSnackbar(it)
            printerViewModel.clearUserMessage()
        }
    }

    val logoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            viewModel.saveLogoFromUri(context, uri)
        }
    }

    val upiQrPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            viewModel.saveUpiQrFromUri(context, uri)
            upiEnabled = true
        }
    }

    val backupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            viewModel.exportBackup(context, uri)
        }
    }

    val restoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingRestoreUri = uri
        }
    }

    fun persistSettings() {
        viewModel.saveNeonServerConfig(
            enabled = neonEnabled,
            databaseUrl = neonDatabaseUrl,
            apiKey = neonApiKey
        )
        val base = existingSettings ?: CompanySettings()
        viewModel.saveSettings(
            base.copy(
                id = 1L,
                businessName = businessName.trim(),
                gstin = gstin.trim(),
                phone = phone.trim(),
                email = email.trim(),
                address = address.trim(),
                invoicePrefix = invoicePrefix.trim().ifBlank { "INV-2026-" },
                quotationPrefix = quotationPrefix.trim().ifBlank { "QUO-2026-" },
                defaultGstRate = defaultGstRate,
                termsAndConditions = termsAndConditions.trim(),
                bankDetailsEnabled = bankDetailsEnabled,
                bankName = bankName.trim(),
                accountNumber = accountNumber.trim(),
                ifscCode = ifscCode.trim(),
                branch = branch.trim(),
                upiEnabled = upiEnabled,
                upiId = upiId.trim(),
                upiName = upiName.trim()
            ),
            onComplete = onNavigateBack
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Settings", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        Text("Business Profile, Invoice & Backup", color = SaiOrangeContainer, fontSize = 12.sp)
                    }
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
                actions = {
                    IconButton(onClick = { persistSettings() }) {
                        Icon(
                            imageVector = Icons.Default.Save,
                            contentDescription = "Save Settings",
                            tint = Color.White
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SaiPrimaryBlue)
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = modifier
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Business Logo Card (for Billing & Quotations)
            val currentLogoPath = existingSettings?.logoPath
            val logoBitmap = remember(currentLogoPath) {
                currentLogoPath?.let { path ->
                    val file = File(path)
                    if (file.exists()) BitmapFactory.decodeFile(file.absolutePath) else null
                }
            }

            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Business Logo (Bills & Quotations)",
                        fontWeight = FontWeight.Bold,
                        color = SaiPrimaryBlue,
                        fontSize = 15.sp
                    )
                    Text(
                        text = "Upload your company logo to display on Bills, Quotations, and generated PDFs.",
                        fontSize = 12.sp,
                        color = Color.Gray
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(76.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(SaiPrimaryBlueContainer)
                                .border(1.dp, Color.LightGray, RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (logoBitmap != null) {
                                Image(
                                    bitmap = logoBitmap.asImageBitmap(),
                                    contentDescription = "Company Logo",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(6.dp)
                                )
                            } else {
                                Image(
                                    painter = painterResource(id = R.drawable.sai_infotech_logo),
                                    contentDescription = "Default SAI INFOTECH Logo",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(6.dp)
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { logoPickerLauncher.launch("image/*") },
                                colors = ButtonDefaults.buttonColors(containerColor = SaiPrimaryBlue),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AddPhotoAlternate,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = Color.White
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (logoBitmap != null) "Change Logo" else "Choose Logo",
                                    color = Color.White
                                )
                            }

                            if (logoBitmap != null) {
                                OutlinedButton(
                                    onClick = { viewModel.removeLogo() },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = StockLowRed
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Remove Logo", color = StockLowRed)
                                }
                            }
                        }
                    }
                }
            }

            // Cloud Database Server Card (Neon PostgreSQL + Stock Sync)
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val badgeColor = when {
                                    !neonEnabled -> Color.Gray
                                    cloudSyncState.lastError != null -> StockLowRed
                                    cloudSyncState.isConnected -> StockNormalGreen
                                    else -> SaiPrimaryBlue
                                }
                                Icon(
                                    imageVector = when {
                                        !neonEnabled || cloudSyncState.lastError != null -> Icons.Default.CloudOff
                                        cloudSyncState.isConnected -> Icons.Default.CloudDone
                                        else -> Icons.Default.CloudSync
                                    },
                                    contentDescription = null,
                                    tint = badgeColor,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Cloud Database (Neon PostgreSQL)",
                                    fontWeight = FontWeight.Bold,
                                    color = SaiPrimaryBlue,
                                    fontSize = 15.sp
                                )
                            }
                            Text(
                                text = cloudSyncState.lastError ?: cloudSyncState.statusText,
                                fontSize = 12.sp,
                                color = if (cloudSyncState.lastError != null) StockLowRed else Color.Gray
                            )
                        }
                        Switch(
                            checked = neonEnabled,
                            onCheckedChange = { neonEnabled = it },
                            colors = SwitchDefaults.colors(checkedTrackColor = SaiOrange)
                        )
                    }

                    OutlinedTextField(
                        value = neonDatabaseUrl,
                        onValueChange = { neonDatabaseUrl = it },
                        label = { Text("PostgreSQL DATABASE_URL") },
                        singleLine = true,
                        visualTransformation = if (showDatabaseUrl) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showDatabaseUrl = !showDatabaseUrl }) {
                                Icon(
                                    imageVector = if (showDatabaseUrl) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = "Toggle URL visibility"
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = neonApiKey,
                        onValueChange = { neonApiKey = it },
                        label = { Text("Sync API Secret Key") },
                        singleLine = true,
                        visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showApiKey = !showApiKey }) {
                                Icon(
                                    imageVector = if (showApiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = "Toggle API key visibility"
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                viewModel.saveNeonServerConfig(neonEnabled, neonDatabaseUrl, neonApiKey)
                                viewModel.testNeonConnection(neonDatabaseUrl)
                            },
                            enabled = !cloudSyncState.isSyncing,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CloudSync,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = SaiPrimaryBlue
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Test Server", color = SaiPrimaryBlue)
                        }

                        Button(
                            onClick = {
                                viewModel.syncWithNeonNow(neonEnabled, neonDatabaseUrl, neonApiKey)
                            },
                            enabled = !cloudSyncState.isSyncing && neonEnabled,
                            colors = ButtonDefaults.buttonColors(containerColor = SaiPrimaryBlue),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (cloudSyncState.isSyncing) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Syncing...", color = Color.White)
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Sync,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = Color.White
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Sync Now", color = Color.White)
                            }
                        }
                    }
                }
            }

            // Printers Card (Wi-Fi, Bluetooth & IP Printers)
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Printers (Wi-Fi, Bluetooth & IP)",
                                fontWeight = FontWeight.Bold,
                                color = SaiPrimaryBlue,
                                fontSize = 15.sp
                            )
                            Text(
                                text = "Configure printers to select while billing & creating quotations",
                                fontSize = 12.sp,
                                color = Color.Gray
                            )
                        }
                        Button(
                            onClick = onOpenPrinterSetup,
                            colors = ButtonDefaults.buttonColors(containerColor = SaiOrange),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Setup", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }

                    // Default Invoice Paper Size selector (A4 / A5 / 80MM / 58MM)
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = SaiPrimaryBlueContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Invoice Paper Size",
                                    fontSize = 11.5.sp,
                                    color = Color.DarkGray
                                )
                                Text(
                                    text = defaultPaperSize,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = SaiPrimaryBlue
                                )
                            }
                            Button(
                                onClick = { showChoosePrintSizeDialog = true },
                                colors = ButtonDefaults.buttonColors(containerColor = SaiPrimaryBlue),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text("Choose Print Size", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = onOpenPrinterSetup,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp), tint = SaiPrimaryBlue)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Thermal & Wi-Fi / IP Printer Setup",
                            color = SaiPrimaryBlue,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp
                        )
                    }

                    if (printers.isEmpty()) {
                        Text(
                            text = "No printers added yet. Tap '+ Add' to connect a Wi-Fi, Bluetooth, or IP printer.",
                            fontSize = 12.5.sp,
                            color = Color.Gray
                        )
                    } else {
                        printers.forEach { printer ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFFF7F9FC),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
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
                                                    color = SaiPrimaryBlue,
                                                    fontSize = 14.sp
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
                                                fontSize = 11.5.sp,
                                                color = Color.DarkGray
                                            )
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        OutlinedButton(
                                            onClick = { printerViewModel.testPrint(context, printer) },
                                            enabled = !isPrinting,
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(15.dp), tint = SaiPrimaryBlue)
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Test Print", fontSize = 12.sp, color = SaiPrimaryBlue)
                                        }
                                        if (!printer.isDefault) {
                                            IconButton(onClick = { printerViewModel.setDefaultPrinter(printer.id) }) {
                                                Icon(Icons.Default.StarOutline, contentDescription = "Set Default", tint = SaiOrange)
                                            }
                                        } else {
                                            Icon(
                                                imageVector = Icons.Default.Star,
                                                contentDescription = "Default Printer",
                                                tint = SaiOrange,
                                                modifier = Modifier.padding(horizontal = 8.dp)
                                            )
                                        }
                                        IconButton(onClick = {
                                            editingPrinter = printer
                                            showAddPrinterDialog = true
                                        }) {
                                            Icon(Icons.Default.Edit, contentDescription = "Edit Printer", tint = SaiPrimaryBlue)
                                        }
                                        IconButton(onClick = { printerToDelete = printer }) {
                                            Icon(Icons.Default.Delete, contentDescription = "Delete Printer", tint = StockLowRed)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Business Profile Card
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Business Profile", fontWeight = FontWeight.Bold, color = SaiPrimaryBlue, fontSize = 15.sp)

                    OutlinedTextField(
                        value = businessName,
                        onValueChange = { businessName = it },
                        label = { Text("Business Name *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = gstin,
                        onValueChange = { gstin = it },
                        label = { Text("GSTIN") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text("Phone Number") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it },
                        label = { Text("Email") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = address,
                        onValueChange = { address = it },
                        label = { Text("Business Address") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Invoice & GST Settings Card
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Invoice & Tax Defaults", fontWeight = FontWeight.Bold, color = SaiPrimaryBlue, fontSize = 15.sp)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = invoicePrefix,
                            onValueChange = { invoicePrefix = it },
                            label = { Text("Invoice Prefix") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = quotationPrefix,
                            onValueChange = { quotationPrefix = it },
                            label = { Text("Quotation Prefix") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Text("Default GST Rate", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = SaiPrimaryBlue)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        gstOptions.forEach { rate ->
                            FilterChip(
                                selected = defaultGstRate == rate,
                                onClick = { defaultGstRate = rate },
                                label = { Text("${rate.toInt()}%") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SaiPrimaryBlue,
                                    selectedLabelColor = Color.White
                                )
                            )
                        }
                    }

                    OutlinedTextField(
                        value = termsAndConditions,
                        onValueChange = { termsAndConditions = it },
                        label = { Text("Invoice Terms & Conditions") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // UPI Payment Details & QR Code Card
            val currentUpiQrPath = existingSettings?.upiQrPath
            val uploadedUpiQrBitmap = remember(currentUpiQrPath) {
                currentUpiQrPath?.let { path ->
                    val file = File(path)
                    if (file.exists()) BitmapFactory.decodeFile(file.absolutePath) else null
                }
            }
            val generatedUpiQrBitmap = remember(upiId, upiName, businessName, uploadedUpiQrBitmap) {
                if (uploadedUpiQrBitmap != null || upiId.isBlank()) {
                    null
                } else {
                    val payee = upiName.trim().ifBlank { businessName.trim().ifBlank { "SAI INFOTECH" } }
                    val uri = UpiQrHelper.buildUpiPaymentUri(upiId = upiId, payeeName = payee)
                    UpiQrHelper.generateQrBitmap(uri, sizePx = 280)
                }
            }
            val previewQrBitmap = uploadedUpiQrBitmap ?: generatedUpiQrBitmap

            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "UPI Payment Details & QR Code",
                                fontWeight = FontWeight.Bold,
                                color = SaiPrimaryBlue,
                                fontSize = 15.sp
                            )
                            Text(
                                text = "Upload UPI QR image or enter UPI ID to print on bills & PDFs",
                                fontSize = 12.sp,
                                color = Color.Gray
                            )
                        }
                        Switch(
                            checked = upiEnabled,
                            onCheckedChange = { upiEnabled = it },
                            colors = SwitchDefaults.colors(checkedTrackColor = SaiOrange)
                        )
                    }

                    if (upiEnabled) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(90.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.White)
                                    .border(1.dp, Color.LightGray, RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (previewQrBitmap != null) {
                                    Image(
                                        bitmap = previewQrBitmap.asImageBitmap(),
                                        contentDescription = "UPI QR Code",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(4.dp)
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.QrCode2,
                                        contentDescription = "No UPI QR",
                                        tint = Color.Gray,
                                        modifier = Modifier.size(44.dp)
                                    )
                                }
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { upiQrPickerLauncher.launch("image/*") },
                                    colors = ButtonDefaults.buttonColors(containerColor = SaiPrimaryBlue),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.AddPhotoAlternate,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                        tint = Color.White
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (uploadedUpiQrBitmap != null) "Change UPI QR" else "Upload UPI QR",
                                        color = Color.White
                                    )
                                }

                                if (uploadedUpiQrBitmap != null) {
                                    OutlinedButton(
                                        onClick = { viewModel.removeUpiQr() },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = StockLowRed
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Remove QR Image", color = StockLowRed)
                                    }
                                } else if (generatedUpiQrBitmap != null) {
                                    Text(
                                        text = "Auto-generated QR from UPI ID",
                                        fontSize = 11.sp,
                                        color = StockNormalGreen,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = upiId,
                            onValueChange = { upiId = it },
                            label = { Text("UPI ID (e.g. saiinfotech@okicici)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = upiName,
                            onValueChange = { upiName = it },
                            label = { Text("UPI Payee Name (optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Bank Details Card
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Bank Details on Invoice PDF", fontWeight = FontWeight.Bold, color = SaiPrimaryBlue, fontSize = 15.sp)
                            Text("Display bank info on generated bills", fontSize = 12.sp, color = Color.Gray)
                        }
                        Switch(
                            checked = bankDetailsEnabled,
                            onCheckedChange = { bankDetailsEnabled = it },
                            colors = SwitchDefaults.colors(checkedTrackColor = SaiOrange)
                        )
                    }

                    if (bankDetailsEnabled) {
                        OutlinedTextField(
                            value = bankName,
                            onValueChange = { bankName = it },
                            label = { Text("Bank Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = accountNumber,
                            onValueChange = { accountNumber = it },
                            label = { Text("Account Number") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = ifscCode,
                                onValueChange = { ifscCode = it },
                                label = { Text("IFSC Code") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = branch,
                                onValueChange = { branch = it },
                                label = { Text("Branch") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // Backup & Restore Card
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Data Backup & Restore", fontWeight = FontWeight.Bold, color = SaiPrimaryBlue, fontSize = 15.sp)
                    Text(
                        text = "Export a ZIP backup of your database or restore from a previous backup.",
                        fontSize = 12.sp,
                        color = Color.Gray
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { backupLauncher.launch("sai_infotech_backup.zip") },
                            colors = ButtonDefaults.buttonColors(containerColor = SaiPrimaryBlue),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Backup, contentDescription = null, modifier = Modifier.size(18.dp), tint = Color.White)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Backup", color = Color.White)
                        }
                        OutlinedButton(
                            onClick = { restoreLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(18.dp), tint = SaiOrange)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Restore", color = SaiPrimaryBlue)
                        }
                    }
                }
            }

            Button(
                onClick = { persistSettings() },
                colors = ButtonDefaults.buttonColors(containerColor = SaiOrange),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Icon(Icons.Default.Save, contentDescription = null, tint = Color.White)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Save Settings", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }

            if (loggedInUsername.isNotBlank()) {
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Account Session",
                                fontWeight = FontWeight.Bold,
                                color = SaiPrimaryBlue,
                                fontSize = 14.sp
                            )
                            Text(
                                text = "Signed in as $loggedInUsername",
                                fontSize = 12.sp,
                                color = Color.Gray
                            )
                        }
                        OutlinedButton(
                            onClick = onLogout,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Logout,
                                contentDescription = null,
                                tint = StockLowRed,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Sign Out", color = StockLowRed, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    pendingRestoreUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingRestoreUri = null },
            title = { Text("Restore Backup?", fontWeight = FontWeight.Bold, color = SaiPrimaryBlue) },
            text = { Text("Restoring will overwrite your current database with the selected backup file. Continue?") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.restoreBackup(context, uri)
                    pendingRestoreUri = null
                }) {
                    Text("Restore", color = StockLowRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestoreUri = null }) { Text("Cancel") }
            }
        )
    }

    if (showChoosePrintSizeDialog) {
        ChoosePrintSizeDialog(
            initialPaperSize = defaultPaperSize,
            onContinue = { chosenSize ->
                printerViewModel.setDefaultPaperSize(context, chosenSize)
                showChoosePrintSizeDialog = false
            },
            onDismiss = { showChoosePrintSizeDialog = false }
        )
    }

    if (showAddPrinterDialog) {
        AddEditPrinterDialog(
            initialPrinter = editingPrinter,
            initialPaperSize = defaultPaperSize,
            onDismiss = {
                showAddPrinterDialog = false
                editingPrinter = null
            },
            onSave = { config ->
                printerViewModel.savePrinter(config) {
                    showAddPrinterDialog = false
                    editingPrinter = null
                }
            }
        )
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

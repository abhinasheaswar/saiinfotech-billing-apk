package com.example.myapplication.ui.screens.invoice

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.data.entity.Customer
import com.example.myapplication.data.entity.PrinterConfig
import com.example.myapplication.data.entity.Product
import com.example.myapplication.data.model.InvoiceWithItems
import com.example.myapplication.data.model.StateType
import com.example.myapplication.ui.components.AddEditPrinterDialog
import com.example.myapplication.ui.components.SelectPrinterDialog
import com.example.myapplication.ui.components.SelectedPrinterSelectorCard
import com.example.myapplication.ui.theme.CardBorderLight
import com.example.myapplication.ui.theme.SaiOrange
import com.example.myapplication.ui.theme.SaiOrangeContainer
import com.example.myapplication.ui.theme.SaiPrimaryBlue
import com.example.myapplication.ui.theme.SaiPrimaryBlueContainer
import com.example.myapplication.ui.theme.StockLowRed
import com.example.myapplication.ui.theme.StockNormalGreen
import com.example.myapplication.ui.viewmodel.BillDraftItem
import com.example.myapplication.ui.viewmodel.InvoiceViewModel
import com.example.myapplication.ui.viewmodel.PrinterViewModel
import com.example.myapplication.util.TextAutoCorrector
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.max

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CreateInvoiceScreen(
    viewModel: InvoiceViewModel,
    printerViewModel: PrinterViewModel,
    onNavigateBack: () -> Unit,
    onViewBillDetails: (Long) -> Unit,
    onScanBarcodeToBill: () -> Unit = {},
    onOpenBillingCart: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val products by viewModel.products.collectAsState()
    val customers by viewModel.customers.collectAsState()
    val draftItems by viewModel.cartItems.collectAsState()
    val draftHeader by viewModel.draftHeader.collectAsState()
    val userMessage by viewModel.userMessage.collectAsState()
    val printers by printerViewModel.printers.collectAsState()
    val defaultPrinter by printerViewModel.defaultPrinter.collectAsState()
    val printerMessage by printerViewModel.userMessage.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }

    val invoiceNumber = draftHeader.invoiceNumber
    val selectedCustomerId = draftHeader.customerId
    val customerName = draftHeader.customerName
    val customerMobile = draftHeader.customerMobile
    val customerAddress = draftHeader.customerAddress
    val customerGstin = draftHeader.customerGstin
    val isGstBill = draftHeader.isGstBill
    val stateType = draftHeader.stateType
    val paymentMode = draftHeader.paymentMode
    val amountPaidText = draftHeader.amountPaidText
    val notes = draftHeader.notes

    var selectedPrinter by remember { mutableStateOf<PrinterConfig?>(null) }
    var printerSelectionInitialized by remember { mutableStateOf(false) }
    var showPrinterPicker by remember { mutableStateOf(false) }
    var showAddPrinterDialog by remember { mutableStateOf(false) }

    var showCustomerPicker by remember { mutableStateOf(false) }
    var showAddCustomerDialog by remember { mutableStateOf(false) }
    var prefillNewCustomerName by remember { mutableStateOf("") }
    var showProductPicker by remember { mutableStateOf(false) }
    var showCustomItemDialog by remember { mutableStateOf(false) }
    var prefillCustomItemName by remember { mutableStateOf("") }
    var savedInvoiceForPdf by remember { mutableStateOf<InvoiceWithItems?>(null) }

    var isLookingUpPhone by remember { mutableStateOf(false) }
    var autoFilledCustomerName by remember { mutableStateOf<String?>(null) }
    var lastAutoFilledDigits by remember { mutableStateOf("") }

    val paymentModes = listOf("Cash", "UPI", "Card", "Bank Transfer", "Credit")

    LaunchedEffect(invoiceNumber) {
        if (invoiceNumber.isBlank()) {
            val generated = viewModel.getNextInvoiceNumber()
            viewModel.updateDraftHeader {
                if (it.invoiceNumber.isBlank()) it.copy(invoiceNumber = generated) else it
            }
        }
    }

    // Auto-fetch & auto-fill customer details from DB (Room + Neon) when typing phone number
    LaunchedEffect(customerMobile) {
        val digits = TextAutoCorrector.normalizePhoneDigits(customerMobile)
        if (digits.length < 7) {
            isLookingUpPhone = false
            if (autoFilledCustomerName != null && digits != lastAutoFilledDigits) {
                autoFilledCustomerName = null
            }
            return@LaunchedEffect
        }
        if (digits == lastAutoFilledDigits && selectedCustomerId != null) return@LaunchedEffect
        delay(250)
        isLookingUpPhone = true
        val matched = viewModel.findCustomerByPhone(customerMobile)
        isLookingUpPhone = false
        if (matched != null) {
            viewModel.updateDraftHeader {
                it.copy(
                    customerId = matched.id,
                    customerName = matched.name,
                    customerAddress = matched.address,
                    customerGstin = matched.gstin
                )
            }
            autoFilledCustomerName = matched.name
            lastAutoFilledDigits = digits
        } else {
            autoFilledCustomerName = null
        }
    }

    val phoneSuggestions = remember(customerMobile, customers, selectedCustomerId) {
        val digits = TextAutoCorrector.normalizePhoneDigits(customerMobile)
        if (digits.length < 3 || selectedCustomerId != null) {
            emptyList()
        } else {
            customers.filter { c ->
                val cDigits = TextAutoCorrector.normalizePhoneDigits(c.mobile)
                cDigits.contains(digits)
            }.take(4)
        }
    }

    LaunchedEffect(defaultPrinter, printers) {
        if (!printerSelectionInitialized && (defaultPrinter != null || printers.isNotEmpty())) {
            selectedPrinter = defaultPrinter ?: printers.firstOrNull()
            printerSelectionInitialized = true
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

    val effectiveDraftItems = if (isGstBill) {
        draftItems
    } else {
        draftItems.map { it.copy(gstRate = 0.0) }
    }
    val subTotal = effectiveDraftItems.sumOf { it.quantity * it.rate }
    val totalDiscount = effectiveDraftItems.sumOf { it.discountAmount.coerceIn(0.0, it.quantity * it.rate) }
    val totalTax = if (isGstBill) effectiveDraftItems.sumOf { it.gstAmount() } else 0.0
    val cgst = if (isGstBill && stateType == StateType.INTRA_STATE) totalTax / 2.0 else 0.0
    val sgst = if (isGstBill && stateType == StateType.INTRA_STATE) totalTax / 2.0 else 0.0
    val igst = if (isGstBill && stateType == StateType.INTER_STATE) totalTax else 0.0
    val grandTotal = max(0.0, subTotal - totalDiscount) + totalTax

    fun submitBill(openPdfImmediately: Boolean, printImmediately: Boolean = false) {
        val paid = amountPaidText.toDoubleOrNull() ?: if (paymentMode == "Credit") 0.0 else grandTotal
        viewModel.saveInvoice(
            invoiceNumber = invoiceNumber,
            customerId = selectedCustomerId,
            customerName = customerName,
            customerMobile = customerMobile,
            customerAddress = customerAddress,
            customerGstin = customerGstin,
            stateType = stateType,
            draftItems = effectiveDraftItems,
            amountPaid = paid,
            paymentMode = paymentMode,
            notes = notes
        ) { saved ->
            val shouldAutoPrint = printImmediately || (selectedPrinter?.autoPrint == true)
            when {
                shouldAutoPrint -> {
                    printerViewModel.printInvoice(context, saved, selectedPrinter)
                    savedInvoiceForPdf = saved
                }
                openPdfImmediately -> {
                    viewModel.generateAndOpenPdf(context, saved)
                    savedInvoiceForPdf = saved
                }
                else -> {
                    onViewBillDetails(saved.invoice.id)
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Create Bill / Invoice", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 19.sp)
                        Text(invoiceNumber.ifBlank { "Generating..." }, color = SaiOrangeContainer, fontSize = 12.sp)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                },
                actions = {
                    IconButton(onClick = onOpenBillingCart) {
                        Icon(Icons.Default.ShoppingCart, contentDescription = "Billing Cart", tint = Color.White)
                    }
                    IconButton(onClick = onScanBarcodeToBill) {
                        Icon(Icons.Default.QrCodeScanner, contentDescription = "Scan Barcode", tint = SaiOrange)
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
            // Invoice & Customer Card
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
                    Text("Bill & Customer Details", fontWeight = FontWeight.Bold, color = SaiPrimaryBlue, fontSize = 15.sp)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { showCustomerPicker = true },
                            colors = ButtonDefaults.buttonColors(containerColor = SaiPrimaryBlue),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.PersonSearch, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Select Customer", color = Color.White, fontSize = 13.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                prefillNewCustomerName = customerName
                                showAddCustomerDialog = true
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp), tint = SaiOrange)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("New Customer", color = SaiPrimaryBlue, fontSize = 13.sp)
                        }
                    }

                    OutlinedTextField(
                        value = invoiceNumber,
                        onValueChange = { newVal -> viewModel.updateDraftHeader { it.copy(invoiceNumber = newVal) } },
                        label = { Text("Invoice Number") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = customerMobile,
                        onValueChange = { newVal ->
                            val digits = TextAutoCorrector.normalizePhoneDigits(newVal)
                            val resetId = digits != lastAutoFilledDigits
                            if (resetId) {
                                autoFilledCustomerName = null
                            }
                            viewModel.updateDraftHeader {
                                it.copy(
                                    customerMobile = newVal,
                                    customerId = if (resetId) null else it.customerId
                                )
                            }
                        },
                        label = { Text("Customer Phone (auto-fills details from DB)") },
                        leadingIcon = {
                            Icon(Icons.Default.Phone, contentDescription = null, tint = SaiPrimaryBlue)
                        },
                        trailingIcon = {
                            when {
                                isLookingUpPhone -> CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = SaiOrange,
                                    modifier = Modifier.size(18.dp)
                                )
                                autoFilledCustomerName != null -> Icon(
                                    Icons.Default.CheckCircle,
                                    contentDescription = "Auto-filled",
                                    tint = StockNormalGreen
                                )
                            }
                        },
                        supportingText = autoFilledCustomerName?.let { matchedName ->
                            {
                                Text(
                                    text = "Auto-filled from database: $matchedName",
                                    color = StockNormalGreen,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (phoneSuggestions.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = SaiPrimaryBlueContainer.copy(alpha = 0.65f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                Text(
                                    text = "Matching customers (tap to auto-fill):",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = SaiPrimaryBlue
                                )
                                phoneSuggestions.forEach { suggested ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                viewModel.updateDraftHeader {
                                                    it.copy(
                                                        customerId = suggested.id,
                                                        customerName = suggested.name,
                                                        customerMobile = suggested.mobile,
                                                        customerAddress = suggested.address,
                                                        customerGstin = suggested.gstin
                                                    )
                                                }
                                                autoFilledCustomerName = suggested.name
                                                lastAutoFilledDigits = TextAutoCorrector.normalizePhoneDigits(suggested.mobile)
                                            }
                                            .padding(vertical = 6.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(suggested.name, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = SaiPrimaryBlue)
                                            if (suggested.address.isNotBlank()) {
                                                Text(suggested.address, fontSize = 11.sp, color = Color.DarkGray)
                                            }
                                        }
                                        Text(suggested.mobile, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = SaiOrange)
                                    }
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = customerName,
                        onValueChange = { newVal ->
                            viewModel.updateDraftHeader { it.copy(customerName = newVal, customerId = null) }
                        },
                        label = { Text("Customer Name (blank = Walk-in)") },
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Words,
                            autoCorrectEnabled = true
                        ),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = customerAddress,
                        onValueChange = { newVal -> viewModel.updateDraftHeader { it.copy(customerAddress = newVal) } },
                        label = { Text("Customer Address") },
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            autoCorrectEnabled = true
                        ),
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = customerGstin,
                        onValueChange = { newVal ->
                            viewModel.updateDraftHeader { it.copy(customerGstin = newVal.uppercase(Locale.US)) }
                        },
                        label = { Text("Customer GSTIN (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text("Bill Type", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = SaiPrimaryBlue)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = isGstBill,
                            onClick = { viewModel.updateDraftHeader { it.copy(isGstBill = true) } },
                            label = { Text("GST Bill") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SaiPrimaryBlue,
                                selectedLabelColor = Color.White
                            )
                        )
                        FilterChip(
                            selected = !isGstBill,
                            onClick = { viewModel.updateDraftHeader { it.copy(isGstBill = false) } },
                            label = { Text("Non-GST Bill") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SaiOrange,
                                selectedLabelColor = Color.White
                            )
                        )
                    }

                    if (isGstBill) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            FilterChip(
                                selected = stateType == StateType.INTRA_STATE,
                                onClick = { viewModel.updateDraftHeader { it.copy(stateType = StateType.INTRA_STATE) } },
                                label = { Text("Intra-State (CGST+SGST)", fontSize = 12.sp, maxLines = 1) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SaiPrimaryBlue,
                                    selectedLabelColor = Color.White
                                )
                            )
                            FilterChip(
                                selected = stateType == StateType.INTER_STATE,
                                onClick = { viewModel.updateDraftHeader { it.copy(stateType = StateType.INTER_STATE) } },
                                label = { Text("Inter-State (IGST)", fontSize = 12.sp, maxLines = 1) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SaiPrimaryBlue,
                                    selectedLabelColor = Color.White
                                )
                            )
                        }
                    }
                }
            }

            // Bill Items Card
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, CardBorderLight),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Bill Items / Cart (${draftItems.size})",
                        fontWeight = FontWeight.Bold,
                        color = SaiPrimaryBlue,
                        fontSize = 14.5.sp
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onOpenBillingCart,
                            colors = ButtonDefaults.buttonColors(containerColor = SaiPrimaryBlue),
                            shape = RoundedCornerShape(9.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.ShoppingCart, contentDescription = null, modifier = Modifier.size(15.dp), tint = Color.White)
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Cart Picker", color = Color.White, fontSize = 12.sp, maxLines = 1, softWrap = false)
                        }
                        Button(
                            onClick = onScanBarcodeToBill,
                            colors = ButtonDefaults.buttonColors(containerColor = SaiOrange),
                            shape = RoundedCornerShape(9.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(15.dp), tint = Color.White)
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Scan Barcode", color = Color.White, fontSize = 12.sp, maxLines = 1, softWrap = false)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { showProductPicker = true },
                            shape = RoundedCornerShape(9.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Inventory2, contentDescription = null, modifier = Modifier.size(15.dp), tint = SaiPrimaryBlue)
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Quick Pick", color = SaiPrimaryBlue, fontSize = 12.sp, maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = {
                                prefillCustomItemName = ""
                                showCustomItemDialog = true
                            },
                            shape = RoundedCornerShape(9.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(15.dp), tint = SaiOrange)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Custom Item", color = SaiPrimaryBlue, fontSize = 12.sp, maxLines = 1, softWrap = false)
                        }
                    }

                    if (draftItems.isEmpty()) {
                        Text(
                            text = "No items added yet. Use 'Cart Picker', 'Scan Barcode', 'Quick Pick', or 'Custom Item'.",
                            color = Color.Gray,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    } else {
                        draftItems.forEachIndexed { index, item ->
                            BillDraftItemRow(
                                item = item,
                                isGstBill = isGstBill,
                                onUpdate = { updated -> viewModel.updateCartItem(item.localId, updated) },
                                onRemove = { viewModel.removeCartItem(item.localId) }
                            )
                            if (index < draftItems.lastIndex) {
                                HorizontalDivider(color = Color.LightGray.copy(alpha = 0.4f))
                            }
                        }
                    }
                }
            }

            // Summary & Payment Card
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (isGstBill) "Tax & Payment Summary" else "Bill & Payment Summary",
                        fontWeight = FontWeight.Bold,
                        color = SaiPrimaryBlue,
                        fontSize = 15.sp
                    )

                    SummaryLine("Sub Total", subTotal)
                    if (totalDiscount > 0.0) {
                        SummaryLine("Discount", -totalDiscount)
                    }
                    if (isGstBill) {
                        if (stateType == StateType.INTRA_STATE) {
                            SummaryLine("CGST", cgst)
                            SummaryLine("SGST", sgst)
                        } else {
                            SummaryLine("IGST", igst)
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Grand Total", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = SaiPrimaryBlue)
                        Text(
                            text = "₹${String.format(Locale.US, "%.2f", grandTotal)}",
                            fontWeight = FontWeight.Bold,
                            fontSize = 19.sp,
                            color = StockNormalGreen
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Text("Payment Mode", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = SaiPrimaryBlue)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        paymentModes.forEach { mode ->
                            FilterChip(
                                selected = paymentMode == mode,
                                onClick = {
                                    viewModel.updateDraftHeader {
                                        it.copy(
                                            paymentMode = mode,
                                            amountPaidText = if (mode == "Credit") "0" else it.amountPaidText
                                        )
                                    }
                                },
                                label = { Text(mode) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SaiOrange,
                                    selectedLabelColor = Color.White
                                )
                            )
                        }
                    }

                    OutlinedTextField(
                        value = amountPaidText,
                        onValueChange = { newVal -> viewModel.updateDraftHeader { it.copy(amountPaidText = newVal) } },
                        label = { Text("Amount Paid (₹) (blank = Full Paid)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val full = String.format(Locale.US, "%.2f", grandTotal)
                                viewModel.updateDraftHeader { it.copy(amountPaidText = full) }
                            },
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("Full Paid", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = { viewModel.updateDraftHeader { it.copy(amountPaidText = "0") } },
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("Unpaid (Credit)", fontSize = 12.sp)
                        }
                    }

                    OutlinedTextField(
                        value = notes,
                        onValueChange = { newVal -> viewModel.updateDraftHeader { it.copy(notes = newVal) } },
                        label = { Text("Notes (optional)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Printer Selection Card (Wi-Fi / Bluetooth / IP)
            SelectedPrinterSelectorCard(
                selectedPrinter = selectedPrinter,
                onSelectPrinterClick = { showPrinterPicker = true }
            )

            // Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { submitBill(openPdfImmediately = false) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                ) {
                    Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp), tint = SaiPrimaryBlue)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Save", color = SaiPrimaryBlue, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }

                Button(
                    onClick = { submitBill(openPdfImmediately = true) },
                    colors = ButtonDefaults.buttonColors(containerColor = SaiPrimaryBlue),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1.1f)
                        .height(50.dp)
                ) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp), tint = Color.White)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("PDF", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }

                Button(
                    onClick = { submitBill(openPdfImmediately = false, printImmediately = true) },
                    colors = ButtonDefaults.buttonColors(containerColor = SaiOrange),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1.3f)
                        .height(50.dp)
                ) {
                    Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(18.dp), tint = Color.White)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Save & Print", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showCustomerPicker) {
        CustomerPickerDialog(
            customers = customers,
            onDismiss = { showCustomerPicker = false },
            onSelect = { customer ->
                viewModel.updateDraftHeader {
                    it.copy(
                        customerId = customer.id,
                        customerName = customer.name,
                        customerMobile = customer.mobile,
                        customerAddress = customer.address,
                        customerGstin = customer.gstin
                    )
                }
                showCustomerPicker = false
            },
            onAddNewCustomer = { searchText ->
                showCustomerPicker = false
                prefillNewCustomerName = searchText
                showAddCustomerDialog = true
            }
        )
    }

    if (showAddCustomerDialog) {
        BillQuickAddCustomerDialog(
            initialName = prefillNewCustomerName,
            onDismiss = { showAddCustomerDialog = false },
            onSave = { name, mobile, address, gstin ->
                viewModel.addNewCustomer(name, mobile, address, gstin) { savedCustomer ->
                    viewModel.updateDraftHeader {
                        it.copy(
                            customerId = savedCustomer.id,
                            customerName = savedCustomer.name,
                            customerMobile = savedCustomer.mobile,
                            customerAddress = savedCustomer.address,
                            customerGstin = savedCustomer.gstin
                        )
                    }
                    showAddCustomerDialog = false
                }
            }
        )
    }

    if (showProductPicker) {
        ProductPickerDialog(
            products = products,
            onDismiss = { showProductPicker = false },
            onSelect = { product ->
                viewModel.addProductToCart(product, 1.0)
                showProductPicker = false
            },
            onCreateNewProduct = { queryName ->
                showProductPicker = false
                prefillCustomItemName = TextAutoCorrector.correctProductName(queryName)
                showCustomItemDialog = true
            }
        )
    }

    if (showCustomItemDialog) {
        CustomItemDialog(
            initialName = prefillCustomItemName,
            existingProducts = products,
            onDismiss = {
                showCustomItemDialog = false
                prefillCustomItemName = ""
            },
            onAdd = { name, hsn, qty, rate, disc, gst, openingStock ->
                viewModel.resolveOrCreateProductForBill(
                    rawName = name,
                    hsn = hsn,
                    rate = rate,
                    gstRate = gst,
                    initialStock = openingStock
                ) { resolvedProduct, _ ->
                    viewModel.addOrMergeCustomItemToCart(
                        product = resolvedProduct,
                        hsn = hsn,
                        qty = qty,
                        rate = rate,
                        discount = disc,
                        gstRate = gst
                    )
                    showCustomItemDialog = false
                    prefillCustomItemName = ""
                }
            }
        )
    }

    savedInvoiceForPdf?.let { saved ->
        AlertDialog(
            onDismissRequest = {
                savedInvoiceForPdf = null
                onNavigateBack()
            },
            title = { Text("Bill Saved!", fontWeight = FontWeight.Bold, color = SaiPrimaryBlue) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Invoice: ${saved.invoice.invoiceNumber}", fontWeight = FontWeight.SemiBold)
                    Text("Customer: ${saved.invoice.customerName}")
                    Text(
                        text = "Grand Total: ₹${String.format(Locale.US, "%.2f", saved.invoice.grandTotal)}",
                        fontWeight = FontWeight.Bold,
                        color = StockNormalGreen
                    )
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = { showPrinterPicker = true },
                        colors = ButtonDefaults.buttonColors(containerColor = SaiOrange)
                    ) {
                        Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Print", color = Color.White)
                    }
                    Button(
                        onClick = { viewModel.generateAndOpenPdf(context, saved) },
                        colors = ButtonDefaults.buttonColors(containerColor = SaiPrimaryBlue)
                    ) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("PDF", color = Color.White)
                    }
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { viewModel.generateAndSharePdf(context, saved) }) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp), tint = SaiOrange)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Share", color = SaiOrange)
                    }
                    TextButton(onClick = {
                        savedInvoiceForPdf = null
                        onNavigateBack()
                    }) {
                        Text("Done")
                    }
                }
            }
        )
    }

    if (showPrinterPicker) {
        SelectPrinterDialog(
            title = if (savedInvoiceForPdf != null) "Select Printer to Print Bill" else "Select Printer for Billing",
            printers = printers,
            selectedPrinterId = selectedPrinter?.id,
            onSelectPrinter = { chosen ->
                selectedPrinter = chosen
                showPrinterPicker = false
                savedInvoiceForPdf?.let { saved ->
                    printerViewModel.printInvoice(context, saved, chosen)
                }
            },
            onAddNewPrinter = {
                showPrinterPicker = false
                showAddPrinterDialog = true
            },
            onDismiss = { showPrinterPicker = false }
        )
    }

    if (showAddPrinterDialog) {
        AddEditPrinterDialog(
            onDismiss = { showAddPrinterDialog = false },
            onSave = { config ->
                printerViewModel.savePrinter(config) { saved ->
                    selectedPrinter = saved
                    showAddPrinterDialog = false
                }
            }
        )
    }
}

@Composable
private fun BillDraftItemRow(
    item: BillDraftItem,
    isGstBill: Boolean,
    onUpdate: (BillDraftItem) -> Unit,
    onRemove: () -> Unit
) {
    var rateText by remember(item.localId, item.rate) { mutableStateOf(String.format(Locale.US, "%.2f", item.rate)) }
    var discText by remember(item.localId, item.discountAmount) {
        mutableStateOf(if (item.discountAmount == 0.0) "" else String.format(Locale.US, "%.2f", item.discountAmount))
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(item.productName, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = SaiPrimaryBlue)
                val meta = buildList {
                    if (item.hsnCode.isNotBlank()) add("HSN: ${item.hsnCode}")
                    if (isGstBill) add("GST ${item.gstRate.toInt()}%")
                }.joinToString(" • ")
                if (meta.isNotBlank()) {
                    Text(meta, fontSize = 11.sp, color = Color.Gray)
                }
            }
            val displayLineTotal = if (isGstBill) item.lineTotal() else item.taxableAmount
            Text(
                text = "₹${String.format(Locale.US, "%.2f", displayLineTotal)}",
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = SaiPrimaryBlue
            )
            IconButton(onClick = onRemove) {
                Icon(Icons.Default.Delete, contentDescription = "Remove Item", tint = StockLowRed, modifier = Modifier.size(20.dp))
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .background(SaiPrimaryBlueContainer, RoundedCornerShape(8.dp))
                    .padding(horizontal = 4.dp)
            ) {
                IconButton(
                    onClick = {
                        if (item.quantity > 1.0) onUpdate(item.copy(quantity = item.quantity - 1.0))
                    },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(Icons.Default.Remove, contentDescription = "Decrease Qty", modifier = Modifier.size(16.dp))
                }
                Text(
                    text = if (item.quantity % 1.0 == 0.0) item.quantity.toInt().toString() else String.format(Locale.US, "%.1f", item.quantity),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
                IconButton(
                    onClick = { onUpdate(item.copy(quantity = item.quantity + 1.0)) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Increase Qty", modifier = Modifier.size(16.dp))
                }
            }

            OutlinedTextField(
                value = rateText,
                onValueChange = { text ->
                    rateText = text
                    text.toDoubleOrNull()?.let { onUpdate(item.copy(rate = it)) }
                },
                label = { Text("Rate") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )

            OutlinedTextField(
                value = discText,
                onValueChange = { text ->
                    discText = text
                    onUpdate(item.copy(discountAmount = text.toDoubleOrNull() ?: 0.0))
                },
                label = { Text("Disc ₹") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.weight(0.8f)
            )
        }
    }
}

@Composable
private fun SummaryLine(label: String, amount: Double) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontSize = 14.sp, color = Color.DarkGray)
        Text(
            text = "₹${String.format(Locale.US, "%.2f", amount)}",
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun CustomerPickerDialog(
    customers: List<Customer>,
    onDismiss: () -> Unit,
    onSelect: (Customer) -> Unit,
    onAddNewCustomer: (String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(customers, query) {
        if (query.isBlank()) customers
        else customers.filter {
            it.name.contains(query, ignoreCase = true) ||
                it.mobile.contains(query, ignoreCase = true) ||
                it.address.contains(query, ignoreCase = true) ||
                it.gstin.contains(query, ignoreCase = true)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select Customer", fontWeight = FontWeight.Bold, color = SaiPrimaryBlue) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search name, address, GSTIN...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (filtered.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (customers.isEmpty()) "No customers saved yet." else "No matching customer found.",
                            color = Color.Gray,
                            fontSize = 13.sp
                        )
                        Button(
                            onClick = { onAddNewCustomer(query.trim()) },
                            colors = ButtonDefaults.buttonColors(containerColor = SaiOrange),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add New Customer", color = Color.White)
                        }
                    }
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                        items(filtered, key = { it.id }) { customer ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelect(customer) }
                                    .padding(vertical = 10.dp)
                            ) {
                                Text(customer.name, fontWeight = FontWeight.SemiBold, color = SaiPrimaryBlue)
                                if (customer.address.isNotBlank()) {
                                    Text(customer.address, fontSize = 12.sp, color = Color.DarkGray)
                                }
                                val subInfo = listOfNotNull(
                                    customer.mobile.takeIf { it.isNotBlank() }?.let { "Ph: $it" },
                                    customer.gstin.takeIf { it.isNotBlank() }?.let { "GSTIN: $it" }
                                ).joinToString(" • ")
                                if (subInfo.isNotBlank()) {
                                    Text(subInfo, fontSize = 11.sp, color = Color.Gray)
                                }
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onAddNewCustomer(query.trim()) },
                colors = ButtonDefaults.buttonColors(containerColor = SaiOrange)
            ) {
                Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Add New", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun BillQuickAddCustomerDialog(
    initialName: String,
    onDismiss: () -> Unit,
    onSave: (name: String, mobile: String, address: String, gstin: String) -> Unit
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    var mobile by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var gstin by remember { mutableStateOf("") }
    var nameError by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add New Customer", fontWeight = FontWeight.Bold, color = SaiPrimaryBlue) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        nameError = false
                    },
                    label = { Text("Customer Name *") },
                    isError = nameError,
                    supportingText = if (nameError) {
                        { Text("Customer name is required") }
                    } else null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = mobile,
                    onValueChange = { mobile = it },
                    label = { Text("Phone Number") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text("Address") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = gstin,
                    onValueChange = { gstin = it },
                    label = { Text("GST Number (GSTIN)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isBlank()) {
                        nameError = true
                    } else {
                        onSave(name.trim(), mobile.trim(), address.trim(), gstin.trim())
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = SaiOrange)
            ) {
                Text("Save & Select", color = Color.White, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun ProductPickerDialog(
    products: List<Product>,
    onDismiss: () -> Unit,
    onSelect: (Product) -> Unit,
    onCreateNewProduct: (String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val correctedQuery = remember(query) { TextAutoCorrector.correctProductName(query) }
    val filtered = remember(products, query, correctedQuery) {
        if (query.isBlank()) products
        else {
            val direct = products.filter {
                it.name.contains(query, ignoreCase = true) ||
                    it.name.contains(correctedQuery, ignoreCase = true) ||
                    it.hsn.contains(query, ignoreCase = true) ||
                    (it.barcode?.contains(query, ignoreCase = true) == true)
            }
            if (direct.isNotEmpty()) direct
            else listOfNotNull(TextAutoCorrector.findBestInventoryMatch(query, products))
        }
    }
    val hasExactMatch = remember(products, query, correctedQuery) {
        query.isBlank() || products.any {
            it.name.equals(query.trim(), ignoreCase = true) ||
                it.name.equals(correctedQuery, ignoreCase = true)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Product to Bill", fontWeight = FontWeight.Bold, color = SaiPrimaryBlue) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search or type new product...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        autoCorrectEnabled = true
                    ),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (query.isNotBlank() && !hasExactMatch) {
                    Button(
                        onClick = { onCreateNewProduct(correctedQuery.ifBlank { query.trim() }) },
                        colors = ButtonDefaults.buttonColors(containerColor = SaiOrange),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Create & Add \"$correctedQuery\"",
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }
                }
                if (filtered.isEmpty()) {
                    Text(
                        text = "Not in inventory yet. Tap above to automatically create and add it.",
                        color = Color.Gray,
                        fontSize = 12.5.sp
                    )
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 280.dp)) {
                        items(filtered, key = { it.id }) { product ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelect(product) }
                                    .padding(vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(product.name, fontWeight = FontWeight.SemiBold, color = SaiPrimaryBlue)
                                    Text(
                                        text = "Stock: ${product.currentStock.toInt()} ${product.unit} • GST ${product.gstRate.toInt()}%",
                                        fontSize = 12.sp,
                                        color = if (product.currentStock <= product.lowStockThreshold) StockLowRed else Color.Gray
                                    )
                                }
                                Text(
                                    text = "₹${String.format(Locale.US, "%.2f", product.sellingPrice)}",
                                    fontWeight = FontWeight.Bold,
                                    color = SaiOrange
                                )
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomItemDialog(
    initialName: String,
    existingProducts: List<Product>,
    onDismiss: () -> Unit,
    onAdd: (name: String, hsn: String, qty: Double, rate: Double, disc: Double, gst: Double, openingStock: Double) -> Unit
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    var hsn by remember { mutableStateOf("") }
    var qty by remember { mutableStateOf("1") }
    var rate by remember { mutableStateOf("") }
    var discount by remember { mutableStateOf("0") }
    var openingStock by remember { mutableStateOf("") }
    var gstRate by remember { mutableDoubleStateOf(18.0) }
    val gstOptions = listOf(0.0, 5.0, 12.0, 18.0, 28.0)

    val correctedName = remember(name) { TextAutoCorrector.correctProductName(name) }
    val matchedInventory = remember(name, existingProducts) {
        TextAutoCorrector.findBestInventoryMatch(name, existingProducts)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Item / Auto-Create Product", fontWeight = FontWeight.Bold, color = SaiPrimaryBlue) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Item / Product Name *") },
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        autoCorrectEnabled = true
                    ),
                    supportingText = if (name.isNotBlank()) {
                        {
                            when {
                                matchedInventory != null -> Text(
                                    text = "Matched inventory: ${matchedInventory.name} (Stock: ${matchedInventory.currentStock.toInt()} ${matchedInventory.unit})",
                                    color = StockNormalGreen,
                                    fontSize = 11.5.sp
                                )
                                correctedName != name.trim() -> Text(
                                    text = "Auto-correct: \"$correctedName\" • Will auto-create in inventory",
                                    color = SaiPrimaryBlue,
                                    fontSize = 11.5.sp
                                )
                                else -> Text(
                                    text = "Not in inventory — will be auto-created & synced",
                                    color = SaiOrange,
                                    fontSize = 11.5.sp
                                )
                            }
                        }
                    } else null,
                    singleLine = true
                )
                OutlinedTextField(value = hsn, onValueChange = { hsn = it }, label = { Text("HSN / SAC Code") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = qty,
                        onValueChange = { qty = it },
                        label = { Text("Qty") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = rate,
                        onValueChange = { rate = it },
                        label = { Text("Rate (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1.3f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = discount,
                        onValueChange = { discount = it },
                        label = { Text("Discount (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    if (matchedInventory == null) {
                        OutlinedTextField(
                            value = openingStock,
                            onValueChange = { openingStock = it },
                            label = { Text("Opening Stock") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Text("GST Rate", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = SaiPrimaryBlue)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    gstOptions.forEach { option ->
                        FilterChip(
                            selected = gstRate == option,
                            onClick = { gstRate = option },
                            label = { Text("${option.toInt()}%") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SaiPrimaryBlue,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsedQty = qty.toDoubleOrNull()?.takeIf { it > 0.0 } ?: 1.0
                    val parsedRate = rate.toDoubleOrNull() ?: matchedInventory?.sellingPrice ?: 0.0
                    val parsedDisc = discount.toDoubleOrNull() ?: 0.0
                    val parsedStock = openingStock.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
                    if (name.isNotBlank()) {
                        onAdd(correctedName.ifBlank { name.trim() }, hsn.trim(), parsedQty, parsedRate, parsedDisc, gstRate, parsedStock)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = SaiOrange)
            ) {
                Text(if (matchedInventory == null) "Create & Add" else "Add", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

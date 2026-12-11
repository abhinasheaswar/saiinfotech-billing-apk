package com.example.myapplication.ui.screens.invoice

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.data.model.InvoiceWithItems
import com.example.myapplication.data.model.PaymentStatus
import com.example.myapplication.ui.components.AddEditPrinterDialog
import com.example.myapplication.ui.components.SelectPrinterDialog
import com.example.myapplication.ui.theme.CardBorderLight
import com.example.myapplication.ui.theme.SaiOrange
import com.example.myapplication.ui.theme.SaiOrangeContainer
import com.example.myapplication.ui.theme.SaiPrimaryBlue
import com.example.myapplication.ui.theme.StockLowOrange
import com.example.myapplication.ui.theme.StockLowRed
import com.example.myapplication.ui.theme.StockNormalGreen
import com.example.myapplication.ui.viewmodel.InvoiceViewModel
import com.example.myapplication.ui.viewmodel.PrinterViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InvoiceListScreen(
    viewModel: InvoiceViewModel,
    printerViewModel: PrinterViewModel,
    onNavigateToCreateBill: () -> Unit,
    onNavigateToBillDetail: (Long) -> Unit,
    onOpenCart: () -> Unit = {},
    onScanBarcodeToBill: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val invoices by viewModel.invoices.collectAsState()
    val cartItems by viewModel.cartItems.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val userMessage by viewModel.userMessage.collectAsState()
    val printers by printerViewModel.printers.collectAsState()
    val defaultPrinter by printerViewModel.defaultPrinter.collectAsState()
    val printerMessage by printerViewModel.userMessage.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }
    var invoiceToCancel by remember { mutableStateOf<InvoiceWithItems?>(null) }
    var invoiceToDelete by remember { mutableStateOf<InvoiceWithItems?>(null) }
    var invoiceToPrint by remember { mutableStateOf<InvoiceWithItems?>(null) }
    var showAddPrinterDialog by remember { mutableStateOf(false) }
    val dateFormatter = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US) }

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

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Bills & Invoices", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.5.sp)
                        Text("Create GST Bills & Export PDF", color = SaiOrangeContainer, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                actions = {
                    IconButton(onClick = onOpenCart) {
                        BadgedBox(
                            badge = {
                                if (cartItems.isNotEmpty()) {
                                    Badge(containerColor = SaiOrange, contentColor = Color.White) {
                                        Text(cartItems.size.toString(), fontSize = 10.sp)
                                    }
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.ShoppingCart,
                                contentDescription = "Billing Cart",
                                tint = Color.White
                            )
                        }
                    }
                    IconButton(onClick = onScanBarcodeToBill) {
                        Icon(
                            imageVector = Icons.Default.QrCodeScanner,
                            contentDescription = "Scan Barcode to Cart",
                            tint = Color.White
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SaiPrimaryBlue)
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onNavigateToCreateBill,
                containerColor = SaiOrange,
                contentColor = Color.White,
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("New Bill", fontWeight = FontWeight.Bold) }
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
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { viewModel.onSearchQueryChanged(it) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                placeholder = { Text("Search by invoice # or customer...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = SaiPrimaryBlue) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { viewModel.onSearchQueryChanged("") }) {
                            Icon(Icons.Default.Clear, contentDescription = "Clear")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp)
            )

            if (invoices.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ReceiptLong,
                            contentDescription = null,
                            tint = Color.Gray,
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = if (searchQuery.isNotBlank()) "No bills match '$searchQuery'" else "No bills created yet",
                            color = Color.Gray,
                            fontSize = 16.sp
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = onNavigateToCreateBill,
                            colors = ButtonDefaults.buttonColors(containerColor = SaiOrange)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, tint = Color.White)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Create First Bill", color = Color.White)
                        }
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(invoices, key = { it.invoice.id }) { item ->
                        InvoiceCard(
                            invoiceWithItems = item,
                            formattedDate = dateFormatter.format(Date(item.invoice.date)),
                            onOpenDetail = { onNavigateToBillDetail(item.invoice.id) },
                            onPrint = { invoiceToPrint = item },
                            onGeneratePdf = { viewModel.generateAndOpenPdf(context, item) },
                            onSharePdf = { viewModel.generateAndSharePdf(context, item) },
                            onCancel = { invoiceToCancel = item },
                            onDelete = { invoiceToDelete = item }
                        )
                    }
                }
            }
        }
    }

    invoiceToCancel?.let { target ->
        AlertDialog(
            onDismissRequest = { invoiceToCancel = null },
            title = { Text("Cancel Bill", fontWeight = FontWeight.Bold, color = SaiPrimaryBlue) },
            text = {
                Text(
                    "Cancel invoice ${target.invoice.invoiceNumber}? Product stock and customer balance will be restored."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.cancelInvoice(target.invoice.id)
                    invoiceToCancel = null
                }) {
                    Text("Cancel Bill", color = StockLowRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { invoiceToCancel = null }) { Text("Keep") }
            }
        )
    }

    invoiceToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { invoiceToDelete = null },
            title = { Text("Delete Bill Permanently", fontWeight = FontWeight.Bold, color = StockLowRed) },
            text = {
                Text(
                    "Delete invoice ${target.invoice.invoiceNumber} permanently from this device, cloud database, and all synced devices?" +
                        if (!target.invoice.isCancelled) "\n\nProduct stock and customer balance will be restored." else ""
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteInvoice(target.invoice.id)
                    invoiceToDelete = null
                }) {
                    Text("Delete", color = StockLowRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { invoiceToDelete = null }) { Text("Cancel") }
            }
        )
    }

    invoiceToPrint?.let { target ->
        SelectPrinterDialog(
            title = "Select Printer for ${target.invoice.invoiceNumber}",
            printers = printers,
            selectedPrinterId = defaultPrinter?.id,
            onSelectPrinter = { chosen ->
                invoiceToPrint = null
                printerViewModel.printInvoice(context, target, chosen)
            },
            onAddNewPrinter = {
                showAddPrinterDialog = true
            },
            onDismiss = { invoiceToPrint = null }
        )
    }

    if (showAddPrinterDialog) {
        AddEditPrinterDialog(
            onDismiss = { showAddPrinterDialog = false },
            onSave = { config ->
                printerViewModel.savePrinter(config) { saved ->
                    showAddPrinterDialog = false
                    invoiceToPrint?.let { target ->
                        invoiceToPrint = null
                        printerViewModel.printInvoice(context, target, saved)
                    }
                }
            }
        )
    }
}

@Composable
private fun InvoiceCard(
    invoiceWithItems: InvoiceWithItems,
    formattedDate: String,
    onOpenDetail: () -> Unit,
    onPrint: () -> Unit,
    onGeneratePdf: () -> Unit,
    onSharePdf: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit
) {
    val invoice = invoiceWithItems.invoice
    val (statusLabel, statusBg, statusColor) = when {
        invoice.isCancelled -> Triple("CANCELLED", Color(0xFFFDE8E8), StockLowRed)
        invoice.paymentStatus == PaymentStatus.PAID -> Triple("PAID", Color(0xFFE6F4EA), StockNormalGreen)
        invoice.paymentStatus == PaymentStatus.PARTIAL -> Triple("PARTIAL", SaiOrangeContainer, StockLowOrange)
        else -> Triple("UNPAID", Color(0xFFFDE8E8), StockLowRed)
    }

    Card(
        shape = RoundedCornerShape(11.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, CardBorderLight),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenDetail)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = invoice.invoiceNumber,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = SaiPrimaryBlue,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = invoice.customerName,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$formattedDate • ${invoiceWithItems.items.size} item(s)",
                        fontSize = 11.sp,
                        color = Color.Gray,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "₹${String.format(Locale.US, "%.2f", invoice.grandTotal)}",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.5.sp,
                        color = SaiPrimaryBlue,
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Surface(color = statusBg, shape = RoundedCornerShape(6.dp)) {
                        Text(
                            text = statusLabel,
                            color = statusColor,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onPrint,
                    colors = ButtonDefaults.buttonColors(containerColor = SaiOrange),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 5.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color.White)
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("Print", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                }

                Button(
                    onClick = onGeneratePdf,
                    colors = ButtonDefaults.buttonColors(containerColor = SaiPrimaryBlue),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 5.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color.White)
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("PDF", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                }

                OutlinedButton(
                    onClick = onSharePdf,
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 5.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(14.dp), tint = SaiOrange)
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("Share", color = SaiPrimaryBlue, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                }

                if (!invoice.isCancelled) {
                    IconButton(onClick = onCancel, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.Cancel, contentDescription = "Cancel Bill", tint = StockLowOrange, modifier = Modifier.size(19.dp))
                    }
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete Bill", tint = StockLowRed, modifier = Modifier.size(19.dp))
                }
            }
        }
    }
}

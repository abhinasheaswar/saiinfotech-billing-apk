package com.example.myapplication.ui.screens.quotation

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.data.model.QuotationStatus
import com.example.myapplication.data.model.QuotationWithItems
import com.example.myapplication.ui.components.AddEditPrinterDialog
import com.example.myapplication.ui.components.SelectPrinterDialog
import com.example.myapplication.ui.theme.SaiOrange
import com.example.myapplication.ui.theme.SaiOrangeContainer
import com.example.myapplication.ui.theme.SaiPrimaryBlue
import com.example.myapplication.ui.theme.SaiPrimaryBlueContainer
import com.example.myapplication.ui.theme.StockLowOrange
import com.example.myapplication.ui.theme.StockLowRed
import com.example.myapplication.ui.theme.StockNormalGreen
import com.example.myapplication.ui.viewmodel.PrinterViewModel
import com.example.myapplication.ui.viewmodel.QuotationViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuotationListScreen(
    viewModel: QuotationViewModel,
    printerViewModel: PrinterViewModel,
    onNavigateToCreateQuotation: () -> Unit,
    onConvertedToBill: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val quotations by viewModel.quotations.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val selectedStatus by viewModel.selectedStatus.collectAsState()
    val userMessage by viewModel.userMessage.collectAsState()
    val printers by printerViewModel.printers.collectAsState()
    val defaultPrinter by printerViewModel.defaultPrinter.collectAsState()
    val printerMessage by printerViewModel.userMessage.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }
    var quotationToConvert by remember { mutableStateOf<QuotationWithItems?>(null) }
    var quotationToDelete by remember { mutableStateOf<QuotationWithItems?>(null) }
    var quotationToPrint by remember { mutableStateOf<QuotationWithItems?>(null) }
    var showAddPrinterDialog by remember { mutableStateOf(false) }
    val dateFormatter = remember { SimpleDateFormat("dd MMM yyyy", Locale.US) }

    val statusFilters: List<Pair<QuotationStatus?, String>> = listOf(
        null to "All",
        QuotationStatus.PENDING to "Pending",
        QuotationStatus.ACCEPTED to "Accepted",
        QuotationStatus.CONVERTED to "Converted",
        QuotationStatus.REJECTED to "Rejected"
    )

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
                        Text("Enquiry Quotations", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        Text("Create Estimates, Share PDF & Convert to Bill", color = SaiOrangeContainer, fontSize = 12.sp)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SaiPrimaryBlue)
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onNavigateToCreateQuotation,
                containerColor = SaiOrange,
                contentColor = Color.White,
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("New Quotation", fontWeight = FontWeight.Bold) }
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
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                placeholder = { Text("Search by quote # or enquiry name...") },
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

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(statusFilters) { (status, label) ->
                    FilterChip(
                        selected = selectedStatus == status,
                        onClick = { viewModel.onStatusFilterChanged(status) },
                        label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SaiPrimaryBlue,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }

            if (quotations.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.Description,
                            contentDescription = null,
                            tint = Color.Gray,
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = if (searchQuery.isNotBlank()) "No quotations match '$searchQuery'" else "No enquiry quotations yet",
                            color = Color.Gray,
                            fontSize = 16.sp
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = onNavigateToCreateQuotation,
                            colors = ButtonDefaults.buttonColors(containerColor = SaiOrange)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, tint = Color.White)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Create Quotation", color = Color.White)
                        }
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(quotations, key = { it.quotation.id }) { item ->
                        QuotationCard(
                            quotationWithItems = item,
                            dateText = dateFormatter.format(Date(item.quotation.date)),
                            validUntilText = dateFormatter.format(Date(item.quotation.validityDate)),
                            onPrint = { quotationToPrint = item },
                            onGeneratePdf = { viewModel.generateAndOpenPdf(context, item) },
                            onSharePdf = { viewModel.generateAndSharePdf(context, item) },
                            onConvertToBill = { quotationToConvert = item },
                            onMarkStatus = { newStatus -> viewModel.updateStatus(item.quotation.id, newStatus) },
                            onDelete = { quotationToDelete = item }
                        )
                    }
                }
            }
        }
    }

    quotationToConvert?.let { target ->
        AlertDialog(
            onDismissRequest = { quotationToConvert = null },
            title = { Text("Convert to Bill?", fontWeight = FontWeight.Bold, color = SaiPrimaryBlue) },
            text = {
                Text(
                    "Convert quotation ${target.quotation.quotationNumber} for '${target.quotation.customerName}' into a GST Bill? This will deduct product stock and create an invoice."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.convertToInvoice(target.quotation.id) {
                            quotationToConvert = null
                            onConvertedToBill()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SaiOrange)
                ) {
                    Text("Convert to Bill", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { quotationToConvert = null }) { Text("Cancel") }
            }
        )
    }

    quotationToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { quotationToDelete = null },
            title = { Text("Delete Quotation", fontWeight = FontWeight.Bold, color = SaiPrimaryBlue) },
            text = { Text("Delete quotation ${target.quotation.quotationNumber}?") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteQuotation(target.quotation)
                    quotationToDelete = null
                }) {
                    Text("Delete", color = StockLowRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { quotationToDelete = null }) { Text("Cancel") }
            }
        )
    }

    quotationToPrint?.let { target ->
        SelectPrinterDialog(
            title = "Select Printer for ${target.quotation.quotationNumber}",
            printers = printers,
            selectedPrinterId = defaultPrinter?.id,
            onSelectPrinter = { chosen ->
                quotationToPrint = null
                printerViewModel.printQuotation(context, target, chosen)
            },
            onAddNewPrinter = {
                showAddPrinterDialog = true
            },
            onDismiss = { quotationToPrint = null }
        )
    }

    if (showAddPrinterDialog) {
        AddEditPrinterDialog(
            onDismiss = { showAddPrinterDialog = false },
            onSave = { config ->
                printerViewModel.savePrinter(config) { saved ->
                    showAddPrinterDialog = false
                    quotationToPrint?.let { target ->
                        quotationToPrint = null
                        printerViewModel.printQuotation(context, target, saved)
                    }
                }
            }
        )
    }
}

@Composable
private fun QuotationCard(
    quotationWithItems: QuotationWithItems,
    dateText: String,
    validUntilText: String,
    onPrint: () -> Unit,
    onGeneratePdf: () -> Unit,
    onSharePdf: () -> Unit,
    onConvertToBill: () -> Unit,
    onMarkStatus: (QuotationStatus) -> Unit,
    onDelete: () -> Unit
) {
    val quotation = quotationWithItems.quotation
    val (statusBg, statusColor) = when (quotation.status) {
        QuotationStatus.PENDING -> SaiOrangeContainer to StockLowOrange
        QuotationStatus.ACCEPTED -> Color(0xFFE6F4EA) to StockNormalGreen
        QuotationStatus.CONVERTED -> SaiPrimaryBlueContainer to SaiPrimaryBlue
        QuotationStatus.REJECTED -> Color(0xFFFDE8E8) to StockLowRed
    }

    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = quotation.quotationNumber,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = SaiPrimaryBlue
                    )
                    Text(
                        text = quotation.customerName,
                        fontWeight = FontWeight.Medium,
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (quotation.customerAddress.isNotBlank()) {
                        Text(
                            text = quotation.customerAddress,
                            fontSize = 12.sp,
                            color = Color.Gray,
                            maxLines = 1
                        )
                    }
                    if (quotation.customerGstin.isNotBlank()) {
                        Text(
                            text = "GSTIN: ${quotation.customerGstin}",
                            fontSize = 11.sp,
                            color = Color.Gray
                        )
                    }
                    Text(
                        text = "$dateText • Valid till $validUntilText",
                        fontSize = 12.sp,
                        color = Color.Gray
                    )
                    Text(
                        text = "${quotationWithItems.items.size} item(s)",
                        fontSize = 12.sp,
                        color = Color.Gray
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "₹${String.format(Locale.US, "%.2f", quotation.grandTotal)}",
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = SaiPrimaryBlue
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(color = statusBg, shape = RoundedCornerShape(6.dp)) {
                        Text(
                            text = quotation.status.name,
                            color = statusColor,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            if (quotation.status == QuotationStatus.PENDING) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = { onMarkStatus(QuotationStatus.ACCEPTED) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text("Mark Accepted", color = StockNormalGreen, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(
                        onClick = { onMarkStatus(QuotationStatus.REJECTED) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text("Mark Rejected", color = StockLowRed, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onPrint,
                    colors = ButtonDefaults.buttonColors(containerColor = SaiOrange),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(15.dp), tint = Color.White)
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("Print", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                }

                Button(
                    onClick = onGeneratePdf,
                    colors = ButtonDefaults.buttonColors(containerColor = SaiPrimaryBlue),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    modifier = Modifier.weight(0.95f)
                ) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(15.dp), tint = Color.White)
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("PDF", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                }

                OutlinedButton(
                    onClick = onSharePdf,
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(15.dp), tint = SaiOrange)
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("Share", color = SaiPrimaryBlue, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                }

                if (quotation.status != QuotationStatus.CONVERTED && quotation.status != QuotationStatus.REJECTED) {
                    Button(
                        onClick = onConvertToBill,
                        colors = ButtonDefaults.buttonColors(containerColor = StockNormalGreen),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        modifier = Modifier.weight(1.1f)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = null, modifier = Modifier.size(15.dp), tint = Color.White)
                        Spacer(modifier = Modifier.width(3.dp))
                        Text("To Bill", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete Quotation", tint = StockLowRed, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

package com.example.myapplication.ui.screens.invoice

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.R
import com.example.myapplication.data.model.InvoiceWithItems
import com.example.myapplication.data.model.StateType
import com.example.myapplication.ui.components.AddEditPrinterDialog
import com.example.myapplication.ui.components.SelectPrinterDialog
import com.example.myapplication.ui.theme.SaiOrange
import com.example.myapplication.ui.theme.SaiOrangeContainer
import com.example.myapplication.ui.theme.SaiPrimaryBlue
import com.example.myapplication.ui.theme.StockLowRed
import com.example.myapplication.ui.viewmodel.InvoiceViewModel
import com.example.myapplication.ui.viewmodel.PrinterViewModel
import com.example.myapplication.util.BillingFormatUtils
import com.example.myapplication.util.UpiQrHelper
import java.io.File
import kotlin.math.max

private val BillNavyHeader = Color(0xFF1F4E79)
private val BillDividerBrown = Color(0xFF8B5A2B)
private val BillTableBorder = Color(0xFFC5CED6)
private val BillTextDark = Color(0xFF111827)
private val BillTextBody = Color(0xFF1F2937)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InvoiceDetailScreen(
    viewModel: InvoiceViewModel,
    printerViewModel: PrinterViewModel,
    invoiceId: Long,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val settings by viewModel.companySettings.collectAsState()
    val userMessage by viewModel.userMessage.collectAsState()
    val printers by printerViewModel.printers.collectAsState()
    val defaultPrinter by printerViewModel.defaultPrinter.collectAsState()
    val printerMessage by printerViewModel.userMessage.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    var invoiceWithItems by remember(invoiceId) { mutableStateOf<InvoiceWithItems?>(null) }
    var showPrinterPicker by remember { mutableStateOf(false) }
    var showAddPrinterDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(invoiceId) {
        invoiceWithItems = viewModel.getInvoiceWithItems(invoiceId)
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

    val businessName = settings?.businessName?.ifBlank { "SAI INFOTECH" } ?: "SAI INFOTECH"
    val businessAddress = settings?.address?.ifBlank {
        "TC 71/2902, Sree Chithra Road, Vivekananda St, Aryasala,\nThiruvananthapuram, Kerala - 695036"
    } ?: "TC 71/2902, Sree Chithra Road, Vivekananda St, Aryasala,\nThiruvananthapuram, Kerala - 695036"
    val businessPhone = settings?.phone?.ifBlank { "9496056605" } ?: "9496056605"
    val businessGstin = settings?.gstin?.ifBlank { "32GDEPR4446G1ZH" } ?: "32GDEPR4446G1ZH"

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Bill Details", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 19.sp)
                        Text(
                            text = invoiceWithItems?.invoice?.invoiceNumber ?: "Invoice",
                            color = SaiOrangeContainer,
                            fontSize = 12.sp
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                },
                actions = {
                    invoiceWithItems?.let { data ->
                        IconButton(onClick = { showPrinterPicker = true }) {
                            Icon(Icons.Default.Print, contentDescription = "Print Bill", tint = Color.White)
                        }
                        IconButton(onClick = { viewModel.generateAndOpenPdf(context, data) }) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = "Generate PDF", tint = Color.White)
                        }
                        IconButton(onClick = { viewModel.generateAndSharePdf(context, data) }) {
                            Icon(Icons.Default.Share, contentDescription = "Share PDF", tint = Color.White)
                        }
                        IconButton(onClick = { showDeleteConfirm = true }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete Bill", tint = Color.White)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SaiPrimaryBlue)
            )
        },
        bottomBar = {
            invoiceWithItems?.let { data ->
                Surface(shadowElevation = 6.dp, color = Color.White) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { viewModel.generateAndSharePdf(context, data) },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp), tint = SaiOrange)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Share", color = SaiPrimaryBlue, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                        Button(
                            onClick = { viewModel.generateAndOpenPdf(context, data) },
                            colors = ButtonDefaults.buttonColors(containerColor = SaiPrimaryBlue),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp), tint = Color.White)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("PDF", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                        Button(
                            onClick = { showPrinterPicker = true },
                            colors = ButtonDefaults.buttonColors(containerColor = SaiOrange),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1.2f)
                                .height(48.dp)
                        ) {
                            Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(18.dp), tint = Color.White)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Print", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = modifier
    ) { innerPadding ->
        val data = invoiceWithItems
        if (data == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = SaiPrimaryBlue)
            }
        } else {
            val inv = data.invoice
            val items = data.items
            val taxableSubTotal = max(0.0, inv.subTotal - inv.totalDiscount)
            val uniformRate = BillingFormatUtils.uniformGstRate(items.map { it.gstRate })
            val hasGst = (inv.cgstAmount + inv.sgstAmount + inv.igstAmount) > 0.001 || items.any { it.gstRate > 0.0 }
            val hasUpi = UpiQrHelper.hasUpiDisplayContent(settings)
            val upiQrBitmap = remember(settings, inv.grandTotal, inv.invoiceNumber) {
                if (hasUpi) {
                    UpiQrHelper.resolveUpiQrBitmap(
                        settings = settings,
                        amount = inv.grandTotal,
                        note = inv.invoiceNumber,
                        sizePx = 320
                    )
                } else {
                    null
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(Color(0xFFEFF3F8))
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp)
            ) {
                Card(
                    shape = RoundedCornerShape(8.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        // 1. Header: Logo + Company Details | INVOICE Meta
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top
                        ) {
                            SaiEmblemBadge(
                                logoPath = settings?.logoPath,
                                modifier = Modifier.size(54.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1.35f)) {
                                Text(
                                    text = businessName,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = BillTextDark
                                )
                                Text(
                                    text = businessAddress,
                                    fontSize = 9.5.sp,
                                    lineHeight = 12.sp,
                                    color = BillTextBody
                                )
                                if (businessPhone.isNotBlank()) {
                                    Text("Phone: $businessPhone", fontSize = 9.5.sp, color = BillTextBody)
                                }
                                if (businessGstin.isNotBlank()) {
                                    Text("GSTIN: $businessGstin", fontSize = 9.5.sp, color = BillTextBody)
                                }
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(0.95f)) {
                                Text(
                                    text = when {
                                        inv.isCancelled -> "CANCELLED"
                                        hasGst -> "GST INVOICE"
                                        else -> "INVOICE"
                                    },
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.5.sp,
                                    color = BillTextDark
                                )
                                Text(
                                    text = "Invoice: ${inv.invoiceNumber}",
                                    fontSize = 9.5.sp,
                                    color = BillTextBody
                                )
                                Text(
                                    text = "Date: ${BillingFormatUtils.formatBillDate(inv.date)}",
                                    fontSize = 9.5.sp,
                                    color = BillTextBody
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        HorizontalDivider(color = BillDividerBrown, thickness = 1.2.dp)
                        Spacer(modifier = Modifier.height(10.dp))

                        // 2. Bill To Section
                        Text(
                            text = buildAnnotatedString {
                                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = BillTextDark)) {
                                    append("Bill To: ")
                                }
                                withStyle(SpanStyle(color = BillTextBody)) {
                                    append(inv.customerName.ifBlank { "Walk-in Customer" })
                                }
                            },
                            fontSize = 11.sp
                        )
                        if (inv.customerAddress.isNotBlank()) {
                            Text(inv.customerAddress, fontSize = 10.sp, color = BillTextBody)
                        }
                        if (inv.customerMobile.isNotBlank()) {
                            Text("Phone: ${inv.customerMobile}", fontSize = 10.sp, color = BillTextBody)
                        }
                        if (inv.customerGstin.isNotBlank()) {
                            Text("GSTIN: ${inv.customerGstin}", fontSize = 10.sp, color = BillTextBody)
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // 3. 5-Column Bordered Table: SL NO | Description | Qty | Rate | Amount
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(0.8.dp, BillTableBorder)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(BillNavyHeader)
                                    .height(IntrinsicSize.Min),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TableHeaderCell("SL NO", Modifier.weight(0.55f))
                                VerticalDivider(color = Color.White, thickness = 0.8.dp)
                                TableHeaderCell("Description", Modifier.weight(2.15f))
                                VerticalDivider(color = Color.White, thickness = 0.8.dp)
                                TableHeaderCell("Qty", Modifier.weight(0.6f))
                                VerticalDivider(color = Color.White, thickness = 0.8.dp)
                                TableHeaderCell("Rate", Modifier.weight(1.05f))
                                VerticalDivider(color = Color.White, thickness = 0.8.dp)
                                TableHeaderCell("Amount", Modifier.weight(1.1f))
                            }

                            items.forEachIndexed { index, item ->
                                val taxable = max(0.0, (item.quantity * item.rate) - item.discountAmount)
                                HorizontalDivider(color = BillTableBorder, thickness = 0.8.dp)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(IntrinsicSize.Min),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TableBodyCell("${index + 1}", Modifier.weight(0.55f), TextAlign.Start)
                                    VerticalDivider(color = BillTableBorder, thickness = 0.8.dp, modifier = Modifier.fillMaxHeight())
                                    val desc = if (item.hsnCode.isNotBlank()) "${item.productName}\nHSN: ${item.hsnCode}" else item.productName
                                    TableBodyCell(desc, Modifier.weight(2.15f), TextAlign.Start)
                                    VerticalDivider(color = BillTableBorder, thickness = 0.8.dp, modifier = Modifier.fillMaxHeight())
                                    TableBodyCell(BillingFormatUtils.formatQuantity(item.quantity), Modifier.weight(0.6f), TextAlign.End)
                                    VerticalDivider(color = BillTableBorder, thickness = 0.8.dp, modifier = Modifier.fillMaxHeight())
                                    TableBodyCell(BillingFormatUtils.formatIndianCurrency(item.rate), Modifier.weight(1.05f), TextAlign.End)
                                    VerticalDivider(color = BillTableBorder, thickness = 0.8.dp, modifier = Modifier.fillMaxHeight())
                                    TableBodyCell(BillingFormatUtils.formatIndianCurrency(taxable), Modifier.weight(1.1f), TextAlign.End)
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(18.dp))

                        // 4. Right-aligned Totals Section
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Spacer(modifier = Modifier.weight(0.75f))
                            Column(
                                modifier = Modifier.weight(1.25f),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                BillTotalRow("Subtotal", BillingFormatUtils.formatIndianCurrency(taxableSubTotal))
                                if (inv.totalDiscount > 0.0) {
                                    BillTotalRow("Discount", "- ${BillingFormatUtils.formatIndianCurrency(inv.totalDiscount)}")
                                }
                                if (hasGst) {
                                    if (inv.stateType == StateType.INTRA_STATE) {
                                        val halfLabel = uniformRate?.let { " (${BillingFormatUtils.formatRatePercent(it / 2.0)})" }.orEmpty()
                                        BillTotalRow("CGST$halfLabel", BillingFormatUtils.formatIndianCurrency(inv.cgstAmount))
                                        BillTotalRow("SGST$halfLabel", BillingFormatUtils.formatIndianCurrency(inv.sgstAmount))
                                    } else {
                                        val igstLabel = uniformRate?.let { " (${BillingFormatUtils.formatRatePercent(it)})" }.orEmpty()
                                        BillTotalRow("IGST$igstLabel", BillingFormatUtils.formatIndianCurrency(inv.igstAmount))
                                    }
                                }
                                HorizontalDivider(color = BillDividerBrown, thickness = 1.2.dp)
                                BillTotalRow(
                                    label = "GRAND TOTAL",
                                    value = BillingFormatUtils.formatIndianCurrency(inv.grandTotal),
                                    isBold = true
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // 5. Amount in Words & Payment Mode
                        Text(
                            text = "Amount in Words: ${BillingFormatUtils.toRupeesInWords(inv.grandTotal)}",
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = BillTextDark
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Payment Mode: ${inv.paymentMode.ifBlank { "Cash" }}",
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = BillTextDark
                        )

                        if (hasUpi && settings != null) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color(0xFFF8FAFC), RoundedCornerShape(8.dp))
                                    .border(0.8.dp, BillTableBorder, RoundedCornerShape(8.dp))
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (upiQrBitmap != null) {
                                    Image(
                                        bitmap = upiQrBitmap.asImageBitmap(),
                                        contentDescription = "UPI Payment QR",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .size(76.dp)
                                            .background(Color.White, RoundedCornerShape(4.dp))
                                            .padding(3.dp)
                                    )
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        text = "Scan & Pay via UPI",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        color = BillTextDark
                                    )
                                    if (settings?.upiId?.isNotBlank() == true) {
                                        Text(
                                            text = "UPI ID: ${settings?.upiId?.trim()}",
                                            fontSize = 10.sp,
                                            color = BillTextBody
                                        )
                                    }
                                    Text(
                                        text = "Payee: ${UpiQrHelper.resolvePayeeName(settings)}",
                                        fontSize = 9.5.sp,
                                        color = BillTextBody
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(18.dp))

                        // 6. Centered Thank You
                        Text(
                            text = "Thank you for your business!",
                            fontSize = 10.5.sp,
                            color = BillTextBody,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Spacer(modifier = Modifier.height(26.dp))

                        // 7. Signatures Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Column {
                                Text("Customer Signature", fontSize = 10.sp, color = BillTextBody)
                                Spacer(modifier = Modifier.height(6.dp))
                                HorizontalDivider(
                                    color = BillTableBorder,
                                    thickness = 1.dp,
                                    modifier = Modifier.width(100.dp)
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "For $businessName",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp,
                                    color = BillTextDark
                                )
                                Text(
                                    text = "Authorised Signature",
                                    fontSize = 9.5.sp,
                                    color = BillTextBody
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPrinterPicker) {
        val currentData = invoiceWithItems
        if (currentData != null) {
            SelectPrinterDialog(
                title = "Select Printer to Print Bill",
                printers = printers,
                selectedPrinterId = defaultPrinter?.id,
                onSelectPrinter = { chosen ->
                    showPrinterPicker = false
                    printerViewModel.printInvoice(context, currentData, chosen)
                },
                onAddNewPrinter = {
                    showPrinterPicker = false
                    showAddPrinterDialog = true
                },
                onDismiss = { showPrinterPicker = false }
            )
        }
    }

    if (showDeleteConfirm) {
        val currentData = invoiceWithItems
        if (currentData != null) {
            AlertDialog(
                onDismissRequest = { showDeleteConfirm = false },
                title = { Text("Delete Bill Permanently", fontWeight = FontWeight.Bold, color = StockLowRed) },
                text = {
                    Text(
                        "Delete invoice ${currentData.invoice.invoiceNumber} permanently from this device, cloud database, and all synced devices?" +
                            if (!currentData.invoice.isCancelled) "\n\nProduct stock and customer balance will be restored." else ""
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        showDeleteConfirm = false
                        viewModel.deleteInvoice(currentData.invoice.id) {
                            onNavigateBack()
                        }
                    }) {
                        Text("Delete", color = StockLowRed, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
                }
            )
        }
    }

    if (showAddPrinterDialog) {
        AddEditPrinterDialog(
            onDismiss = { showAddPrinterDialog = false },
            onSave = { config ->
                printerViewModel.savePrinter(config) { saved ->
                    showAddPrinterDialog = false
                    invoiceWithItems?.let { data ->
                        printerViewModel.printInvoice(context, data, saved)
                    }
                }
            }
        )
    }
}

@Composable
private fun TableHeaderCell(text: String, modifier: Modifier) {
    Text(
        text = text,
        color = Color.White,
        fontWeight = FontWeight.Bold,
        fontSize = 9.5.sp,
        modifier = modifier.padding(horizontal = 5.dp, vertical = 6.dp)
    )
}

@Composable
private fun TableBodyCell(text: String, modifier: Modifier, align: TextAlign) {
    Text(
        text = text,
        color = BillTextDark,
        fontSize = 9.5.sp,
        textAlign = align,
        modifier = modifier.padding(horizontal = 5.dp, vertical = 7.dp)
    )
}

@Composable
private fun BillTotalRow(label: String, value: String, isBold: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontWeight = if (isBold) FontWeight.Bold else FontWeight.Normal,
            fontSize = if (isBold) 12.sp else 11.sp,
            color = if (isBold) BillTextDark else BillTextBody
        )
        Text(
            text = value,
            fontWeight = if (isBold) FontWeight.Bold else FontWeight.Normal,
            fontSize = if (isBold) 12.sp else 11.sp,
            color = if (isBold) BillTextDark else BillTextBody
        )
    }
}

@Composable
private fun SaiEmblemBadge(
    logoPath: String?,
    modifier: Modifier = Modifier
) {
    val logoBitmap = remember(logoPath) {
        logoPath?.let { path ->
            val file = File(path)
            if (file.exists()) BitmapFactory.decodeFile(file.absolutePath) else null
        }
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        if (logoBitmap != null) {
            Image(
                bitmap = logoBitmap.asImageBitmap(),
                contentDescription = "Business Logo",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Image(
                painter = painterResource(id = R.drawable.sai_infotech_logo),
                contentDescription = "SAI INFOTECH Logo",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

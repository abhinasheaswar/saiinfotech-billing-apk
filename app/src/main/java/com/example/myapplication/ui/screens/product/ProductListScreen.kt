package com.example.myapplication.ui.screens.product

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.data.entity.Product
import com.example.myapplication.data.model.StockAdjustmentType
import com.example.myapplication.ui.components.BulkInventoryBarcodesDialog
import com.example.myapplication.ui.components.ProductBarcodeDialog
import com.example.myapplication.ui.theme.CardBorderLight
import com.example.myapplication.ui.theme.SaiOrange
import com.example.myapplication.ui.theme.SaiOrangeContainer
import com.example.myapplication.ui.theme.SaiOrangeDark
import com.example.myapplication.ui.theme.SaiPrimaryBlue
import com.example.myapplication.ui.theme.SaiPrimaryBlueContainer
import com.example.myapplication.ui.theme.StockLowOrange
import com.example.myapplication.ui.theme.StockLowRed
import com.example.myapplication.ui.theme.StockNormalGreen
import com.example.myapplication.ui.viewmodel.PrinterViewModel
import com.example.myapplication.ui.viewmodel.ProductViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductListScreen(
    viewModel: ProductViewModel,
    printerViewModel: PrinterViewModel,
    onNavigateToAddProduct: () -> Unit,
    onNavigateToEditProduct: (Long) -> Unit,
    onNavigateToBarcodeScanner: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val searchQuery by viewModel.searchQuery.collectAsState()
    val selectedCategory by viewModel.selectedCategory.collectAsState()
    val products by viewModel.products.collectAsState()
    val categories by viewModel.allCategories.collectAsState()
    val lowStockCount by viewModel.lowStockCount.collectAsState()
    val userMessage by viewModel.userMessage.collectAsState()
    val cloudSyncState by viewModel.cloudSyncState.collectAsState()
    val companySettings by viewModel.companySettings.collectAsState()
    val printers by printerViewModel.printers.collectAsState()
    val defaultPrinter by printerViewModel.defaultPrinter.collectAsState()
    val isPrinting by printerViewModel.isPrinting.collectAsState()
    val printerMessage by printerViewModel.userMessage.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }
    var selectedProductForStockAdjustment by remember { mutableStateOf<Product?>(null) }
    var selectedProductForBarcode by remember { mutableStateOf<Product?>(null) }
    var showBulkBarcodeDialog by remember { mutableStateOf(false) }
    var productToDelete by remember { mutableStateOf<Product?>(null) }

    LaunchedEffect(userMessage) {
        userMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearUserMessage()
        }
    }

    LaunchedEffect(printerMessage) {
        printerMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            printerViewModel.clearUserMessage()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Stock & Inventory",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.5.sp
                        )
                        Text(
                            text = if (cloudSyncState.isConnected) "Neon Cloud Stock Live" else "SAI INFOTECH Stock Control",
                            color = SaiOrangeContainer,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { viewModel.syncStockFromNeon() },
                        enabled = !cloudSyncState.isSyncing && cloudSyncState.enabled
                    ) {
                        if (cloudSyncState.isSyncing) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.CloudSync,
                                contentDescription = "Sync Stock with Neon",
                                tint = Color.White
                            )
                        }
                    }
                    IconButton(
                        onClick = { showBulkBarcodeDialog = true },
                        enabled = products.isNotEmpty()
                    ) {
                        Icon(
                            imageVector = Icons.Default.QrCode2,
                            contentDescription = "Generate All Barcodes PDF / Print",
                            tint = Color.White
                        )
                    }
                    IconButton(onClick = onNavigateToBarcodeScanner) {
                        Icon(
                            imageVector = Icons.Default.QrCodeScanner,
                            contentDescription = "Scan Barcode",
                            tint = Color.White
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = SaiPrimaryBlue
                )
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onNavigateToAddProduct,
                containerColor = SaiOrange,
                contentColor = Color.White
            ) {
                Icon(imageVector = Icons.Default.Add, contentDescription = "Add Product")
            }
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
            // Stock Overview & Neon Cloud Sync Strip
            val totalStockQty = products.sumOf { it.currentStock }
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(12.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val syncTint = when {
                                !cloudSyncState.enabled -> Color.Gray
                                cloudSyncState.isConnected -> StockNormalGreen
                                else -> SaiPrimaryBlue
                            }
                            Icon(
                                imageVector = Icons.Default.CloudDone,
                                contentDescription = null,
                                tint = syncTint,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "${products.size} Items  •  ${totalStockQty.toInt()} Total Qty",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = SaiPrimaryBlue
                            )
                        }
                        Text(
                            text = when {
                                cloudSyncState.isSyncing -> "Syncing inventory..."
                                cloudSyncState.lastError != null -> "Auto-sync active"
                                else -> cloudSyncState.statusText
                            },
                            fontSize = 11.sp,
                            color = Color.Gray,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = { viewModel.syncStockFromNeon() },
                        enabled = !cloudSyncState.isSyncing && cloudSyncState.enabled,
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Sync,
                            contentDescription = null,
                            tint = SaiOrange,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (cloudSyncState.isSyncing) "Syncing..." else "Sync Stock",
                            color = SaiPrimaryBlue,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            // Low Stock Summary Banner
            AnimatedVisibility(visible = lowStockCount > 0) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = SaiOrangeContainer
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = StockLowRed,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Low Stock Alert!",
                                fontWeight = FontWeight.Bold,
                                color = StockLowRed,
                                fontSize = 14.sp
                            )
                            Text(
                                text = "$lowStockCount items are running low on inventory",
                                fontSize = 12.sp,
                                color = Color.DarkGray
                            )
                        }
                    }
                }
            }

            // Search Bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { viewModel.onSearchQueryChanged(it) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                placeholder = { Text("Search by name, HSN, category or barcode...") },
                leadingIcon = {
                    Icon(imageVector = Icons.Default.Search, contentDescription = null, tint = SaiPrimaryBlue)
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { viewModel.onSearchQueryChanged("") }) {
                            Icon(imageVector = Icons.Default.Clear, contentDescription = "Clear")
                        }
                    } else {
                        IconButton(onClick = onNavigateToBarcodeScanner) {
                            Icon(imageVector = Icons.Default.QrCodeScanner, contentDescription = "Scan", tint = SaiOrange)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SaiPrimaryBlue,
                    unfocusedBorderColor = Color.LightGray,
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface
                )
            )

            // Category Filters
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(categories) { category ->
                    val isSelected = (selectedCategory == category) || (selectedCategory == null && category == "All")
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            viewModel.onCategorySelected(if (category == "All") null else category)
                        },
                        label = { Text(category) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SaiPrimaryBlue,
                            selectedLabelColor = Color.White,
                            containerColor = MaterialTheme.colorScheme.surface,
                            labelColor = SaiPrimaryBlue
                        )
                    )
                }
            }

            // Product List
            if (products.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.Inventory2,
                            contentDescription = null,
                            tint = Color.Gray,
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = if (searchQuery.isNotBlank()) "No products match '$searchQuery'" else "No products found",
                            color = Color.Gray,
                            fontSize = 16.sp
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = onNavigateToAddProduct,
                            colors = ButtonDefaults.buttonColors(containerColor = SaiOrange)
                        ) {
                            Text("Add New Product", color = Color.White)
                        }
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(products, key = { it.id }) { product ->
                        ProductItemCard(
                            product = product,
                            onGenerateBarcode = { selectedProductForBarcode = product },
                            onQuickStockAdjust = { selectedProductForStockAdjustment = product },
                            onEdit = { onNavigateToEditProduct(product.id) },
                            onDelete = { productToDelete = product }
                        )
                    }
                }
            }
        }
    }

    // Single Product Barcode Generator / PDF Export / Thermal Print Dialog
    selectedProductForBarcode?.let { product ->
        ProductBarcodeDialog(
            product = product,
            businessName = companySettings?.businessName?.ifBlank { "SAI INFOTECH" } ?: "SAI INFOTECH",
            printers = printers,
            defaultPrinter = defaultPrinter,
            isPrinting = isPrinting,
            initialThermalProtocol = remember { printerViewModel.getSavedBarcodeProtocol(context) },
            initialStickerSize = remember { printerViewModel.getSavedStickerSize(context) },
            onSaveBarcodeToProduct = { code ->
                viewModel.saveProductBarcode(product, code) { updated ->
                    selectedProductForBarcode = updated
                }
            },
            onSaveBluetoothPrinter = { config, onSaved ->
                printerViewModel.savePrinter(config, onSaved)
            },
            onPrintLabels = { specs, printer, paperSize, includePrice, includeBusinessName, protocol, stickerSize ->
                printerViewModel.printBarcodeLabels(
                    context = context,
                    labels = specs,
                    printer = printer,
                    paperSize = paperSize,
                    includePrice = includePrice,
                    includeBusinessName = includeBusinessName,
                    thermalProtocol = protocol,
                    stickerSize = stickerSize
                )
            },
            onFeedback = { msg -> viewModel.notifyMessage(msg) },
            onDismiss = { selectedProductForBarcode = null }
        )
    }

    // Bulk All-Inventory Barcode Labels PDF / Thermal Print Dialog
    if (showBulkBarcodeDialog) {
        BulkInventoryBarcodesDialog(
            products = products,
            businessName = companySettings?.businessName?.ifBlank { "SAI INFOTECH" } ?: "SAI INFOTECH",
            printers = printers,
            defaultPrinter = defaultPrinter,
            isPrinting = isPrinting,
            initialThermalProtocol = remember { printerViewModel.getSavedBarcodeProtocol(context) },
            initialStickerSize = remember { printerViewModel.getSavedStickerSize(context) },
            onPrepareProductsWithBarcodes = { list, onReady ->
                viewModel.ensureBarcodesForProducts(list, onReady)
            },
            onSaveBluetoothPrinter = { config, onSaved ->
                printerViewModel.savePrinter(config, onSaved)
            },
            onPrintLabels = { specs, printer, paperSize, includePrice, includeBusinessName, protocol, stickerSize ->
                printerViewModel.printBarcodeLabels(
                    context = context,
                    labels = specs,
                    printer = printer,
                    paperSize = paperSize,
                    includePrice = includePrice,
                    includeBusinessName = includeBusinessName,
                    thermalProtocol = protocol,
                    stickerSize = stickerSize
                )
            },
            onFeedback = { msg -> viewModel.notifyMessage(msg) },
            onDismiss = { showBulkBarcodeDialog = false }
        )
    }

    // Stock Management Dialog (Add / Deduct / Set Exact Stock + Reorder Level)
    selectedProductForStockAdjustment?.let { product ->
        QuickStockAdjustmentDialog(
            product = product,
            onDismiss = { selectedProductForStockAdjustment = null },
            onConfirmDelta = { type, qty, reason ->
                viewModel.adjustStock(product.id, type, qty, reason)
                selectedProductForStockAdjustment = null
            },
            onConfirmExact = { newStock, reorderLevel, unitCost, reason ->
                viewModel.setExactStock(product.id, newStock, reorderLevel, unitCost, reason)
                selectedProductForStockAdjustment = null
            }
        )
    }

    // Delete Confirmation Dialog
    productToDelete?.let { product ->
        AlertDialog(
            onDismissRequest = { productToDelete = null },
            title = { Text("Delete Product", fontWeight = FontWeight.Bold, color = SaiPrimaryBlue) },
            text = { Text("Are you sure you want to delete '${product.name}'? This action cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteProduct(product)
                        productToDelete = null
                    }
                ) {
                    Text("Delete", color = StockLowRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { productToDelete = null }) {
                    Text("Cancel", color = Color.Gray)
                }
            }
        )
    }
}

@Composable
fun ProductItemCard(
    product: Product,
    onGenerateBarcode: () -> Unit,
    onQuickStockAdjust: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isLowStock = product.currentStock <= product.lowStockThreshold

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(1.dp, CardBorderLight),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = product.name,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.5.sp,
                        color = SaiPrimaryBlue,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = SaiPrimaryBlueContainer,
                            modifier = Modifier.padding(end = 6.dp)
                        ) {
                            Text(
                                text = product.category,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = SaiPrimaryBlue,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                        if (product.hsn.isNotBlank()) {
                            Text(
                                text = "HSN: ${product.hsn}",
                                fontSize = 11.sp,
                                color = Color.Gray
                            )
                        }
                    }
                }

                // Stock Badge
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (isLowStock) StockLowRed.copy(alpha = 0.15f) else StockNormalGreen.copy(alpha = 0.15f)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        if (isLowStock) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = StockLowRed,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        Text(
                            text = if (isLowStock) "Low: ${product.currentStock.toInt()} ${product.unit}" else "${product.currentStock.toInt()} ${product.unit}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isLowStock) StockLowRed else StockNormalGreen
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Price Details Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background, RoundedCornerShape(8.dp))
                    .padding(8.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(text = "Purchase Price", fontSize = 11.sp, color = Color.Gray)
                    Text(
                        text = "₹${String.format("%.2f", product.purchasePrice)}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Column {
                    Text(text = "Selling Price", fontSize = 11.sp, color = Color.Gray)
                    Text(
                        text = "₹${String.format("%.2f", product.sellingPrice)}",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = SaiOrangeDark
                    )
                }
                Column {
                    Text(text = "GST Rate", fontSize = 11.sp, color = Color.Gray)
                    Text(
                        text = "${product.gstRate.toInt()}%",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SaiPrimaryBlue
                    )
                }
            }

            if (!product.barcode.isNull_or_blank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.QrCodeScanner,
                        contentDescription = null,
                        tint = Color.Gray,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = product.barcode ?: "",
                        fontSize = 11.sp,
                        color = Color.Gray
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onGenerateBarcode,
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = SaiOrangeDark)
                ) {
                    Icon(
                        imageVector = Icons.Default.QrCode2,
                        contentDescription = null,
                        tint = SaiOrange,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Barcode", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }

                Spacer(modifier = Modifier.width(6.dp))

                OutlinedButton(
                    onClick = onQuickStockAdjust,
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = SaiPrimaryBlue)
                ) {
                    Icon(
                        imageVector = Icons.Default.AddCircleOutline,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Stock", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }

                Spacer(modifier = Modifier.width(2.dp))

                IconButton(onClick = onEdit) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Edit Product",
                        tint = SaiPrimaryBlue
                    )
                }

                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Delete Product",
                        tint = StockLowRed
                    )
                }
            }
        }
    }
}

private enum class StockActionMode { ADD, DEDUCT, SET_EXACT }

@Composable
fun QuickStockAdjustmentDialog(
    product: Product,
    onDismiss: () -> Unit,
    onConfirmDelta: (type: StockAdjustmentType, qty: Double, reason: String) -> Unit,
    onConfirmExact: (newStock: Double, reorderLevel: Double?, unitCost: Double?, reason: String) -> Unit
) {
    var mode by remember { mutableStateOf(StockActionMode.ADD) }
    var quantityText by remember { mutableStateOf("") }
    var reorderText by remember {
        mutableStateOf(
            if (product.lowStockThreshold % 1.0 == 0.0) product.lowStockThreshold.toInt().toString()
            else product.lowStockThreshold.toString()
        )
    }
    var unitCostText by remember {
        mutableStateOf(
            if (product.purchasePrice > 0.0) product.purchasePrice.toString() else ""
        )
    }
    var reasonText by remember { mutableStateOf("Stock Update") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val parsedQty = quantityText.toDoubleOrNull() ?: 0.0
    val previewStock = when (mode) {
        StockActionMode.ADD -> product.currentStock + parsedQty
        StockActionMode.DEDUCT -> (product.currentStock - parsedQty).coerceAtLeast(0.0)
        StockActionMode.SET_EXACT -> if (quantityText.isBlank()) product.currentStock else parsedQty
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = "Manage Stock (Neon Sync)",
                    fontWeight = FontWeight.Bold,
                    color = SaiPrimaryBlue,
                    fontSize = 18.sp
                )
                Text(
                    text = product.name,
                    fontSize = 12.sp,
                    color = Color.Gray
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SaiPrimaryBlueContainer, RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Current: ${product.currentStock.toInt()} ${product.unit}",
                        fontWeight = FontWeight.SemiBold,
                        color = SaiPrimaryBlue,
                        fontSize = 13.sp
                    )
                    Text(
                        text = "New: ${previewStock.toInt()} ${product.unit}",
                        fontWeight = FontWeight.Bold,
                        color = SaiOrangeDark,
                        fontSize = 13.sp
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = mode == StockActionMode.ADD,
                        onClick = { mode = StockActionMode.ADD; errorMessage = null },
                        label = { Text("+ Add", fontSize = 12.sp) },
                        modifier = Modifier.weight(1f),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = StockNormalGreen,
                            selectedLabelColor = Color.White
                        )
                    )
                    FilterChip(
                        selected = mode == StockActionMode.DEDUCT,
                        onClick = { mode = StockActionMode.DEDUCT; errorMessage = null },
                        label = { Text("- Deduct", fontSize = 12.sp) },
                        modifier = Modifier.weight(1f),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = StockLowRed,
                            selectedLabelColor = Color.White
                        )
                    )
                    FilterChip(
                        selected = mode == StockActionMode.SET_EXACT,
                        onClick = {
                            mode = StockActionMode.SET_EXACT
                            if (quantityText.isBlank()) {
                                quantityText = product.currentStock.toInt().toString()
                            }
                            errorMessage = null
                        },
                        label = { Text("= Set", fontSize = 12.sp) },
                        modifier = Modifier.weight(1f),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SaiPrimaryBlue,
                            selectedLabelColor = Color.White
                        )
                    )
                }

                if (mode != StockActionMode.SET_EXACT) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(1, 5, 10, 50).forEach { quickVal ->
                            OutlinedButton(
                                onClick = {
                                    val next = (quantityText.toDoubleOrNull() ?: 0.0) + quickVal
                                    quantityText = next.toInt().toString()
                                    errorMessage = null
                                },
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("+$quickVal", fontSize = 11.sp, color = SaiPrimaryBlue)
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = quantityText,
                    onValueChange = {
                        quantityText = it
                        errorMessage = null
                    },
                    label = {
                        Text(
                            when (mode) {
                                StockActionMode.ADD -> "Quantity to Add (${product.unit})"
                                StockActionMode.DEDUCT -> "Quantity to Deduct (${product.unit})"
                                StockActionMode.SET_EXACT -> "Exact Stock Quantity (${product.unit})"
                            }
                        )
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = SaiPrimaryBlue)
                )

                if (mode == StockActionMode.SET_EXACT) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = reorderText,
                            onValueChange = { reorderText = it },
                            label = { Text("Reorder Level") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = unitCostText,
                            onValueChange = { unitCostText = it },
                            label = { Text("Unit Cost (₹)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                OutlinedTextField(
                    value = reasonText,
                    onValueChange = { reasonText = it },
                    label = { Text("Reason / Note") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = SaiPrimaryBlue)
                )

                errorMessage?.let { msg ->
                    Text(text = msg, color = StockLowRed, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val qty = quantityText.toDoubleOrNull()
                    when (mode) {
                        StockActionMode.ADD -> {
                            if (qty == null || qty <= 0.0) {
                                errorMessage = "Enter a quantity greater than 0"
                            } else {
                                onConfirmDelta(StockAdjustmentType.ADD, qty, reasonText.ifBlank { "Stock Added" })
                            }
                        }
                        StockActionMode.DEDUCT -> {
                            if (qty == null || qty <= 0.0) {
                                errorMessage = "Enter a quantity greater than 0"
                            } else {
                                onConfirmDelta(StockAdjustmentType.DEDUCT, qty, reasonText.ifBlank { "Stock Deducted" })
                            }
                        }
                        StockActionMode.SET_EXACT -> {
                            if (qty == null || qty < 0.0) {
                                errorMessage = "Enter a valid stock count (0 or more)"
                            } else {
                                onConfirmExact(
                                    qty,
                                    reorderText.toDoubleOrNull(),
                                    unitCostText.toDoubleOrNull(),
                                    reasonText.ifBlank { "Exact Stock Set" }
                                )
                            }
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = SaiPrimaryBlue)
            ) {
                Text("Save & Sync", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = Color.Gray)
            }
        }
    )
}

private fun String?.isNull_or_blank(): Boolean = this == null || this.trim().isEmpty()

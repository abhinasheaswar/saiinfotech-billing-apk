package com.example.myapplication.ui.screens.invoice

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.data.entity.Product
import com.example.myapplication.ui.theme.CardBorderLight
import com.example.myapplication.ui.theme.SaiOrange
import com.example.myapplication.ui.theme.SaiOrangeContainer
import com.example.myapplication.ui.theme.SaiPrimaryBlue
import com.example.myapplication.ui.theme.SaiPrimaryBlueContainer
import com.example.myapplication.ui.theme.StockLowOrange
import com.example.myapplication.ui.theme.StockLowRed
import com.example.myapplication.ui.theme.StockNormalGreen
import com.example.myapplication.ui.viewmodel.BillDraftItem
import com.example.myapplication.ui.viewmodel.InvoiceViewModel
import com.example.myapplication.util.BarcodeLabelGenerator
import java.util.Locale

private enum class CartViewMode {
    CATALOG,
    IN_CART
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BillingCartScreen(
    viewModel: InvoiceViewModel,
    onScanBarcodeToCart: () -> Unit,
    onProceedToCreateBill: () -> Unit,
    modifier: Modifier = Modifier
) {
    val products by viewModel.products.collectAsState()
    val cartItems by viewModel.cartItems.collectAsState()
    val draftHeader by viewModel.draftHeader.collectAsState()
    val userMessage by viewModel.userMessage.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }
    var searchQuery by remember { mutableStateOf("") }
    var viewMode by remember { mutableStateOf(CartViewMode.CATALOG) }
    var showClearConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(userMessage) {
        userMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearUserMessage()
        }
    }

    val cartQtyByProductId = remember(cartItems) {
        cartItems.mapNotNull { item ->
            item.productId?.let { it to item.quantity }
        }.toMap()
    }

    val filteredProducts = remember(products, searchQuery) {
        val q = searchQuery.trim()
        if (q.isBlank()) {
            products
        } else {
            products.filter { p ->
                p.name.contains(q, ignoreCase = true) ||
                    p.category.contains(q, ignoreCase = true) ||
                    p.hsn.contains(q, ignoreCase = true) ||
                    (p.barcode?.contains(q, ignoreCase = true) == true) ||
                    BarcodeLabelGenerator.resolveOrGenerateBarcode(p).contains(q, ignoreCase = true)
            }
        }
    }

    val totalUnits = remember(cartItems) { cartItems.sumOf { it.quantity } }
    val estimatedTotal = remember(cartItems, draftHeader.isGstBill) {
        cartItems.sumOf { item ->
            if (draftHeader.isGstBill) item.lineTotal() else item.taxableAmount
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Billing Cart",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.5.sp
                        )
                        Text(
                            text = "Pick products or scan barcode to bill fast",
                            color = SaiOrangeContainer,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onScanBarcodeToCart) {
                        Icon(
                            imageVector = Icons.Default.QrCodeScanner,
                            contentDescription = "Scan Barcode to Cart",
                            tint = Color.White
                        )
                    }
                    if (cartItems.isNotEmpty()) {
                        IconButton(onClick = { showClearConfirm = true }) {
                            Icon(
                                imageVector = Icons.Default.DeleteSweep,
                                contentDescription = "Clear Cart",
                                tint = Color.White
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SaiPrimaryBlue)
            )
        },
        bottomBar = {
            if (cartItems.isNotEmpty()) {
                Surface(
                    shadowElevation = 6.dp,
                    border = BorderStroke(1.dp, CardBorderLight),
                    shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp),
                    color = Color.White
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${cartItems.size} item(s) • Qty ${formatCartQty(totalUnits)}",
                                fontSize = 11.sp,
                                color = Color.DarkGray,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "₹${String.format(Locale.US, "%.2f", estimatedTotal)}",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = SaiPrimaryBlue,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        OutlinedButton(
                            onClick = onScanBarcodeToCart,
                            shape = RoundedCornerShape(9.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.QrCodeScanner,
                                contentDescription = "Scan More",
                                tint = SaiOrange,
                                modifier = Modifier.size(17.dp)
                            )
                        }

                        Button(
                            onClick = onProceedToCreateBill,
                            colors = ButtonDefaults.buttonColors(containerColor = SaiOrange),
                            shape = RoundedCornerShape(9.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = "Proceed to Bill",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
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
                .background(MaterialTheme.colorScheme.background)
        ) {
            // Search + Scan Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Search product or barcode...", fontSize = 12.5.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = SaiPrimaryBlue, modifier = Modifier.size(18.dp)) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear", modifier = Modifier.size(18.dp))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp)
                )

                Button(
                    onClick = onScanBarcodeToCart,
                    colors = ButtonDefaults.buttonColors(containerColor = SaiOrange),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 13.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.QrCodeScanner,
                        contentDescription = "Scan Barcode",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Catalog vs In Cart filter chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = viewMode == CartViewMode.CATALOG,
                    onClick = { viewMode = CartViewMode.CATALOG },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Inventory2,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text("Products (${products.size})") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = SaiPrimaryBlue,
                        selectedLabelColor = Color.White,
                        selectedLeadingIconColor = Color.White
                    )
                )
                FilterChip(
                    selected = viewMode == CartViewMode.IN_CART,
                    onClick = { viewMode = CartViewMode.IN_CART },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.ShoppingCart,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text("In Cart (${cartItems.size})") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = SaiOrange,
                        selectedLabelColor = Color.White,
                        selectedLeadingIconColor = Color.White
                    )
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            when (viewMode) {
                CartViewMode.CATALOG -> {
                    if (filteredProducts.isEmpty()) {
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
                                    modifier = Modifier.size(56.dp)
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = if (searchQuery.isNotBlank()) {
                                        "No products match '$searchQuery'"
                                    } else {
                                        "No products in inventory yet"
                                    },
                                    color = Color.Gray,
                                    fontSize = 15.sp
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(filteredProducts, key = { it.id }) { product ->
                                val qtyInCart = cartQtyByProductId[product.id] ?: 0.0
                                CartCatalogProductCard(
                                    product = product,
                                    qtyInCart = qtyInCart,
                                    onAdd = { viewModel.addProductToCart(product, 1.0) },
                                    onDecrement = { viewModel.decrementCartProduct(product.id) }
                                )
                            }
                        }
                    }
                }

                CartViewMode.IN_CART -> {
                    if (cartItems.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = Icons.Default.ShoppingCart,
                                    contentDescription = null,
                                    tint = Color.Gray,
                                    modifier = Modifier.size(60.dp)
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "Your billing cart is empty",
                                    color = Color.Gray,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Select products from the list or scan barcodes to add items.",
                                    color = Color.Gray,
                                    fontSize = 13.sp
                                )
                                Spacer(modifier = Modifier.height(14.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    OutlinedButton(onClick = { viewMode = CartViewMode.CATALOG }) {
                                        Text("Browse Products", color = SaiPrimaryBlue)
                                    }
                                    Button(
                                        onClick = onScanBarcodeToCart,
                                        colors = ButtonDefaults.buttonColors(containerColor = SaiOrange)
                                    ) {
                                        Icon(Icons.Default.QrCodeScanner, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Scan Barcode", color = Color.White)
                                    }
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(cartItems, key = { it.localId }) { item ->
                                CartLineItemCard(
                                    item = item,
                                    isGstBill = draftHeader.isGstBill,
                                    onIncrease = {
                                        viewModel.updateCartItem(item.localId, item.copy(quantity = item.quantity + 1.0))
                                    },
                                    onDecrease = {
                                        if (item.quantity <= 1.0) {
                                            viewModel.removeCartItem(item.localId)
                                        } else {
                                            viewModel.updateCartItem(item.localId, item.copy(quantity = item.quantity - 1.0))
                                        }
                                    },
                                    onRemove = { viewModel.removeCartItem(item.localId) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear Billing Cart", fontWeight = FontWeight.Bold, color = SaiPrimaryBlue) },
            text = { Text("Remove all ${cartItems.size} item(s) from the billing cart?") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.clearCart()
                    showClearConfirm = false
                }) {
                    Text("Clear", color = StockLowRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun CartCatalogProductCard(
    product: Product,
    qtyInCart: Double,
    onAdd: () -> Unit,
    onDecrement: () -> Unit
) {
    val stockColor = when {
        product.currentStock <= 0.0 -> StockLowRed
        product.currentStock <= product.lowStockThreshold -> StockLowOrange
        else -> StockNormalGreen
    }
    val barcodeText = product.barcode?.takeIf { it.isNotBlank() }
        ?: BarcodeLabelGenerator.resolveOrGenerateBarcode(product)

    Card(
        shape = RoundedCornerShape(11.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (qtyInCart > 0.0) SaiPrimaryBlueContainer.copy(alpha = 0.42f) else MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(
            width = if (qtyInCart > 0.0) 1.2.dp else 1.dp,
            color = if (qtyInCart > 0.0) SaiOrange.copy(alpha = 0.65f) else CardBorderLight
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 11.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = product.name,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = SaiPrimaryBlue,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "₹${String.format(Locale.US, "%.2f", product.sellingPrice)}",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = SaiOrange
                    )
                    Text(
                        text = "GST ${product.gstRate.toInt()}%",
                        fontSize = 11.sp,
                        color = Color.Gray
                    )
                    Surface(
                        color = stockColor.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "Stock: ${formatCartQty(product.currentStock)} ${product.unit}",
                            color = stockColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${product.category.ifBlank { "General" }} • Code: $barcodeText",
                    fontSize = 11.sp,
                    color = Color.Gray,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (qtyInCart > 0.0) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .background(SaiPrimaryBlue, RoundedCornerShape(10.dp))
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    IconButton(
                        onClick = onDecrement,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Default.Remove, contentDescription = "Decrease", tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                    Text(
                        text = formatCartQty(qtyInCart),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(horizontal = 6.dp)
                    )
                    IconButton(
                        onClick = onAdd,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Increase", tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                }
            } else {
                Button(
                    onClick = onAdd,
                    colors = ButtonDefaults.buttonColors(containerColor = SaiOrange),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun CartLineItemCard(
    item: BillDraftItem,
    isGstBill: Boolean,
    onIncrease: () -> Unit,
    onDecrease: () -> Unit,
    onRemove: () -> Unit
) {
    val lineTotal = if (isGstBill) item.lineTotal() else item.taxableAmount
    Card(
        shape = RoundedCornerShape(11.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, CardBorderLight),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 11.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.productName,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = SaiPrimaryBlue,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "₹${String.format(Locale.US, "%.2f", item.rate)} × ${formatCartQty(item.quantity)}" +
                        if (isGstBill) " (+${item.gstRate.toInt()}% GST)" else "",
                    fontSize = 12.sp,
                    color = Color.DarkGray
                )
                Text(
                    text = "Total: ₹${String.format(Locale.US, "%.2f", lineTotal)}",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = StockNormalGreen
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .background(SaiPrimaryBlueContainer, RoundedCornerShape(8.dp))
                    .padding(horizontal = 4.dp)
            ) {
                IconButton(onClick = onDecrease, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Remove, contentDescription = "Decrease", tint = SaiPrimaryBlue, modifier = Modifier.size(16.dp))
                }
                Text(
                    text = formatCartQty(item.quantity),
                    fontWeight = FontWeight.Bold,
                    color = SaiPrimaryBlue,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
                IconButton(onClick = onIncrease, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Add, contentDescription = "Increase", tint = SaiPrimaryBlue, modifier = Modifier.size(16.dp))
                }
            }

            IconButton(onClick = onRemove, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Default.Delete, contentDescription = "Remove", tint = StockLowRed, modifier = Modifier.size(20.dp))
            }
        }
    }
}

private fun formatCartQty(qty: Double): String {
    return if (qty % 1.0 == 0.0) qty.toInt().toString() else String.format(Locale.US, "%.1f", qty)
}

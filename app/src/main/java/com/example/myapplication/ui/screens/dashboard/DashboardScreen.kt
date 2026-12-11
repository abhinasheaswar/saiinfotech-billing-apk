package com.example.myapplication.ui.screens.dashboard

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.R
import com.example.myapplication.ui.theme.CardBorderLight
import com.example.myapplication.ui.theme.SaiOrange
import com.example.myapplication.ui.theme.SaiOrangeContainer
import com.example.myapplication.ui.theme.SaiPrimaryBlue
import com.example.myapplication.ui.theme.SaiPrimaryBlueContainer
import com.example.myapplication.ui.theme.SaiPrimaryBlueMid
import com.example.myapplication.ui.theme.StockLowRed
import com.example.myapplication.ui.theme.StockNormalGreen
import com.example.myapplication.ui.theme.SubtleTextGray
import com.example.myapplication.ui.viewmodel.DashboardViewModel
import java.io.File
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel,
    onNavigateToCreateBill: () -> Unit,
    onNavigateToBills: () -> Unit,
    onNavigateToCreateQuotation: () -> Unit,
    onNavigateToProducts: () -> Unit,
    onNavigateToAddProduct: () -> Unit,
    onNavigateToBarcodeScanner: () -> Unit,
    onNavigateToCustomers: () -> Unit,
    onNavigateToSuppliers: () -> Unit,
    onNavigateToExpenses: () -> Unit,
    onNavigateToSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val metrics by viewModel.metrics.collectAsState()
    val settings by viewModel.companySettings.collectAsState()
    val cloudSyncState by viewModel.cloudSyncState.collectAsState()

    val businessName = settings?.businessName?.ifBlank { "SAI INFOTECH" } ?: "SAI INFOTECH"
    val gstin = settings?.gstin?.takeIf { it.isNotBlank() }
    val customLogoBitmap = remember(settings?.logoPath) {
        settings?.logoPath?.let { path ->
            val f = File(path)
            if (f.exists()) BitmapFactory.decodeFile(f.absolutePath) else null
        }
    }

    Scaffold(
        topBar = {
            Box(
                modifier = Modifier.background(
                    Brush.horizontalGradient(
                        colors = listOf(SaiPrimaryBlue, SaiPrimaryBlueMid)
                    )
                )
            ) {
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.White)
                                    .padding(3.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (customLogoBitmap != null) {
                                    Image(
                                        bitmap = customLogoBitmap.asImageBitmap(),
                                        contentDescription = "SAI INFOTECH Logo",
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
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = businessName,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = gstin?.let { "GSTIN: $it" } ?: "Billing & Inventory Dashboard",
                                    color = SaiOrangeContainer,
                                    fontSize = 10.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { viewModel.syncWithCloud() },
                            enabled = !cloudSyncState.isSyncing && cloudSyncState.enabled
                        ) {
                            if (cloudSyncState.isSyncing) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.CloudSync,
                                    contentDescription = "Sync Neon Database",
                                    tint = Color.White,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                        IconButton(onClick = onNavigateToBarcodeScanner) {
                            Icon(
                                imageVector = Icons.Default.QrCodeScanner,
                                contentDescription = "Scan Barcode",
                                tint = Color.White,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        IconButton(onClick = onNavigateToSettings) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = "Settings",
                                tint = Color.White,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent
                    )
                )
            }
        },
        modifier = modifier
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (metrics.lowStockCount > 0) {
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onNavigateToProducts),
                        colors = CardDefaults.cardColors(containerColor = SaiOrangeContainer),
                        border = BorderStroke(1.dp, StockLowRed.copy(alpha = 0.25f)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(StockLowRed.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = StockLowRed,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Low Stock Alert",
                                    fontWeight = FontWeight.Bold,
                                    color = StockLowRed,
                                    fontSize = 13.5.sp
                                )
                                Text(
                                    text = "${metrics.lowStockCount} product(s) need restocking. Tap to view.",
                                    color = Color(0xFF475569),
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            item {
                SectionHeader(title = "Business Overview")
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    MetricCard(
                        title = "Sales Today",
                        value = formatCurrency(metrics.salesToday),
                        icon = Icons.AutoMirrored.Filled.TrendingUp,
                        accentColor = StockNormalGreen,
                        modifier = Modifier.weight(1f),
                        onClick = onNavigateToBills
                    )
                    MetricCard(
                        title = "Monthly Sales",
                        value = formatCurrency(metrics.salesThisMonth),
                        icon = Icons.AutoMirrored.Filled.ReceiptLong,
                        accentColor = SaiPrimaryBlue,
                        modifier = Modifier.weight(1f),
                        onClick = onNavigateToBills
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    MetricCard(
                        title = "Net Profit (Month)",
                        value = formatCurrency(metrics.netProfit),
                        icon = Icons.Default.AccountBalanceWallet,
                        accentColor = if (metrics.netProfit >= 0) StockNormalGreen else StockLowRed,
                        modifier = Modifier.weight(1f)
                    )
                    MetricCard(
                        title = "Expenses (Month)",
                        value = formatCurrency(metrics.totalExpenses),
                        icon = Icons.Default.AccountBalanceWallet,
                        accentColor = SaiOrange,
                        modifier = Modifier.weight(1f),
                        onClick = onNavigateToExpenses
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    MetricCard(
                        title = "To Receive",
                        value = formatCurrency(metrics.customerOutstandingTotal),
                        icon = Icons.Default.People,
                        accentColor = StockNormalGreen,
                        modifier = Modifier.weight(1f),
                        onClick = onNavigateToCustomers
                    )
                    MetricCard(
                        title = "To Pay",
                        value = formatCurrency(metrics.supplierOutstandingTotal),
                        icon = Icons.Default.LocalShipping,
                        accentColor = StockLowRed,
                        modifier = Modifier.weight(1f),
                        onClick = onNavigateToSuppliers
                    )
                }
            }

            item {
                Spacer(modifier = Modifier.height(2.dp))
                SectionHeader(title = "Quick Actions")
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    QuickActionCard(
                        label = "New Bill",
                        icon = Icons.AutoMirrored.Filled.ReceiptLong,
                        containerColor = SaiOrangeContainer,
                        iconTint = SaiOrange,
                        onClick = onNavigateToCreateBill,
                        modifier = Modifier.weight(1f)
                    )
                    QuickActionCard(
                        label = "New Quotation",
                        icon = Icons.Default.Description,
                        containerColor = SaiPrimaryBlueContainer,
                        iconTint = SaiPrimaryBlue,
                        onClick = onNavigateToCreateQuotation,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    QuickActionCard(
                        label = "Add Product",
                        icon = Icons.Default.AddBox,
                        containerColor = SaiPrimaryBlueContainer,
                        iconTint = SaiPrimaryBlue,
                        onClick = onNavigateToAddProduct,
                        modifier = Modifier.weight(1f)
                    )
                    QuickActionCard(
                        label = "Scan Barcode",
                        icon = Icons.Default.QrCodeScanner,
                        containerColor = SaiOrangeContainer,
                        iconTint = SaiOrange,
                        onClick = onNavigateToBarcodeScanner,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    QuickActionCard(
                        label = "Inventory",
                        icon = Icons.Default.Inventory2,
                        containerColor = SaiPrimaryBlueContainer,
                        iconTint = SaiPrimaryBlue,
                        onClick = onNavigateToProducts,
                        modifier = Modifier.weight(1f)
                    )
                    QuickActionCard(
                        label = "Customers",
                        icon = Icons.Default.People,
                        containerColor = SaiOrangeContainer,
                        iconTint = SaiOrange,
                        onClick = onNavigateToCustomers,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .width(3.5.dp)
                .height(14.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(SaiOrange)
        )
        Spacer(modifier = Modifier.width(7.dp))
        Text(
            text = title,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            color = SaiPrimaryBlue,
            letterSpacing = 0.2.sp
        )
    }
}

@Composable
private fun MetricCard(
    title: String,
    value: String,
    icon: ImageVector,
    accentColor: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    Card(
        modifier = if (onClick != null) modifier.clickable(onClick = onClick) else modifier,
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, CardBorderLight),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .background(accentColor.copy(alpha = 0.75f))
            )
            Column(modifier = Modifier.padding(horizontal = 11.dp, vertical = 10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = title,
                        fontSize = 11.sp,
                        color = SubtleTextGray,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(accentColor.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(13.5.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = value,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun QuickActionCard(
    label: String,
    icon: ImageVector,
    containerColor: Color,
    iconTint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, CardBorderLight),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(containerColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(18.5.dp)
                )
            }
            Spacer(modifier = Modifier.width(9.dp))
            Text(
                text = label,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun formatCurrency(amount: Double): String =
    "₹${String.format(Locale.US, "%.2f", amount)}"

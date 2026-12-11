package com.example.myapplication

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.People
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.myapplication.data.auth.AuthManager
import com.example.myapplication.ui.screens.auth.LoginScreen
import com.example.myapplication.ui.screens.customer.CustomerListScreen
import com.example.myapplication.ui.screens.dashboard.DashboardScreen
import com.example.myapplication.ui.screens.expense.ExpenseListScreen
import com.example.myapplication.ui.screens.invoice.BillingCartScreen
import com.example.myapplication.ui.screens.invoice.CreateInvoiceScreen
import com.example.myapplication.ui.screens.invoice.InvoiceDetailScreen
import com.example.myapplication.ui.screens.invoice.InvoiceListScreen
import com.example.myapplication.ui.screens.product.AddEditProductScreen
import com.example.myapplication.ui.screens.product.BarcodeScannerScreen
import com.example.myapplication.ui.screens.product.ProductListScreen
import com.example.myapplication.ui.screens.quotation.CreateQuotationScreen
import com.example.myapplication.ui.screens.quotation.QuotationListScreen
import com.example.myapplication.ui.screens.settings.PrinterSetupScreen
import com.example.myapplication.ui.screens.settings.SettingsScreen
import com.example.myapplication.ui.screens.supplier.SupplierListScreen
import com.example.myapplication.ui.theme.CardBorderLight
import com.example.myapplication.ui.theme.MyApplicationTheme
import com.example.myapplication.ui.theme.SaiOrange
import com.example.myapplication.ui.theme.SaiOrangeContainer
import com.example.myapplication.ui.theme.SaiPrimaryBlue
import com.example.myapplication.ui.theme.SubtleTextGray
import com.example.myapplication.ui.viewmodel.AppViewModelFactory
import com.example.myapplication.ui.viewmodel.CustomerViewModel
import com.example.myapplication.ui.viewmodel.DashboardViewModel
import com.example.myapplication.ui.viewmodel.ExpenseViewModel
import com.example.myapplication.ui.viewmodel.InvoiceViewModel
import com.example.myapplication.ui.viewmodel.PrinterViewModel
import com.example.myapplication.ui.viewmodel.ProductViewModel
import com.example.myapplication.ui.viewmodel.QuotationViewModel
import com.example.myapplication.ui.viewmodel.SettingsViewModel
import com.example.myapplication.ui.viewmodel.SupplierViewModel
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                SaiBillingApp()
            }
        }
    }
}

private enum class MainTab(val label: String, val icon: ImageVector) {
    DASHBOARD("Home", Icons.Default.Dashboard),
    BILLS("Bills", Icons.AutoMirrored.Filled.ReceiptLong),
    PRODUCTS("Products", Icons.Default.Inventory2),
    PARTIES("Parties", Icons.Default.People),
    EXPENSES("Expenses", Icons.Default.AccountBalanceWallet)
}

private enum class BillingSubTab {
    BILLS,
    CART,
    QUOTATIONS
}

private enum class PartySubTab {
    CUSTOMERS,
    SUPPLIERS
}

private sealed interface SubScreen {
    data object None : SubScreen
    data object CreateBill : SubScreen
    data class BillDetail(val invoiceId: Long) : SubScreen
    data object CreateQuotation : SubScreen
    data object Settings : SubScreen
    data object PrinterSetup : SubScreen
    data class AddEditProduct(
        val productId: Long? = null,
        val scannedBarcode: String? = null,
    ) : SubScreen
    data class BarcodeScanner(
        val returnToProductForm: Boolean = false,
        val editProductId: Long? = null,
        val returnToCreateBill: Boolean = false,
        val enableCartMode: Boolean = true,
    ) : SubScreen
}

@OptIn(ExperimentalGetImage::class)
@Composable
fun SaiBillingApp() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val authManager = remember(context) { AuthManager(context.applicationContext) }
    val authSession by authManager.session.collectAsState()
    val factory = remember(context) { AppViewModelFactory.getInstance(context.applicationContext) }

    val dashboardViewModel: DashboardViewModel = viewModel(factory = factory)
    val invoiceViewModel: InvoiceViewModel = viewModel(factory = factory)
    val quotationViewModel: QuotationViewModel = viewModel(factory = factory)
    val productViewModel: ProductViewModel = viewModel(factory = factory)
    val customerViewModel: CustomerViewModel = viewModel(factory = factory)
    val supplierViewModel: SupplierViewModel = viewModel(factory = factory)
    val expenseViewModel: ExpenseViewModel = viewModel(factory = factory)
    val settingsViewModel: SettingsViewModel = viewModel(factory = factory)
    val printerViewModel: PrinterViewModel = viewModel(factory = factory)

    // Auto-sync at app startup & immediately after sign-in, plus periodic background sync
    LaunchedEffect(authSession.isLoggedIn) {
        printerViewModel.loadDefaultPaperSize(context)
        dashboardViewModel.syncWithCloud()
        if (authSession.isLoggedIn) {
            while (true) {
                delay(15_000L)
                dashboardViewModel.autoSyncIfDue(minIntervalMs = 12_000L)
            }
        }
    }

    // Auto-sync whenever the app returns to foreground
    DisposableEffect(lifecycleOwner, authSession.isLoggedIn) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && authSession.isLoggedIn) {
                dashboardViewModel.autoSyncIfDue(minIntervalMs = 5_000L)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (!authSession.isLoggedIn) {
        LoginScreen(
            onLogin = { user, pass, rememberMe ->
                val res = authManager.authenticate(user, pass, rememberMe)
                if (res.isSuccess) {
                    dashboardViewModel.syncWithCloud()
                }
                res
            },
            modifier = Modifier.fillMaxSize()
        )
        return
    }

    var selectedTab by remember { mutableStateOf(MainTab.DASHBOARD) }
    var billingSubTab by remember { mutableStateOf(BillingSubTab.BILLS) }
    var partySubTab by remember { mutableStateOf(PartySubTab.CUSTOMERS) }
    var subScreen by remember { mutableStateOf<SubScreen>(SubScreen.None) }
    val cartItems by invoiceViewModel.cartItems.collectAsState()

    BackHandler(enabled = (subScreen != SubScreen.None) || (selectedTab != MainTab.DASHBOARD)) {
        when (val current = subScreen) {
            is SubScreen.BarcodeScanner -> {
                subScreen = when {
                    current.returnToProductForm -> SubScreen.AddEditProduct(productId = current.editProductId)
                    current.returnToCreateBill -> SubScreen.CreateBill
                    else -> SubScreen.None
                }
            }
            is SubScreen.PrinterSetup -> {
                subScreen = SubScreen.Settings
            }
            is SubScreen.AddEditProduct, SubScreen.CreateBill, is SubScreen.BillDetail, SubScreen.CreateQuotation, SubScreen.Settings -> {
                subScreen = SubScreen.None
            }
            SubScreen.None -> {
                selectedTab = MainTab.DASHBOARD
            }
        }
    }

    when (val current = subScreen) {
        SubScreen.Settings -> {
            SettingsScreen(
                viewModel = settingsViewModel,
                printerViewModel = printerViewModel,
                onNavigateBack = {
                    selectedTab = MainTab.DASHBOARD
                    subScreen = SubScreen.None
                },
                onOpenPrinterSetup = {
                    subScreen = SubScreen.PrinterSetup
                },
                loggedInUsername = authSession.username,
                onLogout = {
                    subScreen = SubScreen.None
                    selectedTab = MainTab.DASHBOARD
                    authManager.logout()
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        SubScreen.PrinterSetup -> {
            PrinterSetupScreen(
                printerViewModel = printerViewModel,
                onNavigateBack = { subScreen = SubScreen.Settings },
                modifier = Modifier.fillMaxSize()
            )
        }

        SubScreen.CreateBill -> {
            CreateInvoiceScreen(
                viewModel = invoiceViewModel,
                printerViewModel = printerViewModel,
                onNavigateBack = { subScreen = SubScreen.None },
                onViewBillDetails = { savedId ->
                    subScreen = SubScreen.BillDetail(savedId)
                },
                onScanBarcodeToBill = {
                    subScreen = SubScreen.BarcodeScanner(
                        returnToProductForm = false,
                        returnToCreateBill = true,
                        enableCartMode = true
                    )
                },
                onOpenBillingCart = {
                    selectedTab = MainTab.BILLS
                    billingSubTab = BillingSubTab.CART
                    subScreen = SubScreen.None
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        is SubScreen.BillDetail -> {
            InvoiceDetailScreen(
                viewModel = invoiceViewModel,
                printerViewModel = printerViewModel,
                invoiceId = current.invoiceId,
                onNavigateBack = { subScreen = SubScreen.None },
                modifier = Modifier.fillMaxSize()
            )
        }

        SubScreen.CreateQuotation -> {
            CreateQuotationScreen(
                viewModel = quotationViewModel,
                printerViewModel = printerViewModel,
                onNavigateBack = { subScreen = SubScreen.None },
                modifier = Modifier.fillMaxSize()
            )
        }

        is SubScreen.AddEditProduct -> {
            AddEditProductScreen(
                viewModel = productViewModel,
                productId = current.productId,
                initialBarcode = current.scannedBarcode,
                onNavigateBack = { subScreen = SubScreen.None },
                onScanBarcode = {
                    subScreen = SubScreen.BarcodeScanner(
                        returnToProductForm = true,
                        editProductId = current.productId,
                        enableCartMode = false
                    )
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        is SubScreen.BarcodeScanner -> {
            BarcodeScannerScreen(
                onBarcodeScanned = { scannedCode ->
                    if (current.returnToProductForm) {
                        subScreen = SubScreen.AddEditProduct(
                            productId = current.editProductId,
                            scannedBarcode = scannedCode
                        )
                    } else {
                        productViewModel.onBarcodeScanned(scannedCode)
                        productViewModel.onSearchQueryChanged(scannedCode)
                        selectedTab = MainTab.PRODUCTS
                        subScreen = SubScreen.None
                    }
                },
                onNavigateBack = {
                    subScreen = when {
                        current.returnToProductForm -> SubScreen.AddEditProduct(productId = current.editProductId)
                        current.returnToCreateBill -> SubScreen.CreateBill
                        else -> SubScreen.None
                    }
                },
                invoiceViewModel = invoiceViewModel,
                enableCartMode = current.enableCartMode && !current.returnToProductForm,
                onOpenCart = {
                    selectedTab = MainTab.BILLS
                    billingSubTab = BillingSubTab.CART
                    subScreen = SubScreen.None
                },
                onProceedToBill = {
                    selectedTab = MainTab.BILLS
                    billingSubTab = BillingSubTab.BILLS
                    subScreen = SubScreen.CreateBill
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        SubScreen.None -> {
            Scaffold(
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    Column {
                        HorizontalDivider(color = CardBorderLight, thickness = 1.dp)
                        NavigationBar(
                            containerColor = Color.White,
                            tonalElevation = 0.dp
                        ) {
                            MainTab.entries.forEach { tab ->
                                NavigationBarItem(
                                    selected = selectedTab == tab,
                                    onClick = { selectedTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = tab.icon,
                                            contentDescription = tab.label,
                                            modifier = Modifier.size(21.dp)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = tab.label,
                                            fontSize = 10.5.sp,
                                            fontWeight = if (selectedTab == tab) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = SaiOrange,
                                        selectedTextColor = SaiPrimaryBlue,
                                        indicatorColor = SaiOrangeContainer,
                                        unselectedIconColor = SubtleTextGray,
                                        unselectedTextColor = SubtleTextGray
                                    )
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = innerPadding.calculateBottomPadding())
                        .consumeWindowInsets(innerPadding)
                ) {
                    when (selectedTab) {
                        MainTab.DASHBOARD -> DashboardScreen(
                            viewModel = dashboardViewModel,
                            onNavigateToCreateBill = {
                                billingSubTab = BillingSubTab.BILLS
                                selectedTab = MainTab.BILLS
                                subScreen = SubScreen.CreateBill
                            },
                            onNavigateToBills = {
                                billingSubTab = BillingSubTab.BILLS
                                selectedTab = MainTab.BILLS
                            },
                            onNavigateToCreateQuotation = {
                                billingSubTab = BillingSubTab.QUOTATIONS
                                selectedTab = MainTab.BILLS
                                subScreen = SubScreen.CreateQuotation
                            },
                            onNavigateToProducts = { selectedTab = MainTab.PRODUCTS },
                            onNavigateToAddProduct = {
                                selectedTab = MainTab.PRODUCTS
                                subScreen = SubScreen.AddEditProduct()
                            },
                            onNavigateToBarcodeScanner = {
                                subScreen = SubScreen.BarcodeScanner(returnToProductForm = false)
                            },
                            onNavigateToCustomers = {
                                partySubTab = PartySubTab.CUSTOMERS
                                selectedTab = MainTab.PARTIES
                            },
                            onNavigateToSuppliers = {
                                partySubTab = PartySubTab.SUPPLIERS
                                selectedTab = MainTab.PARTIES
                            },
                            onNavigateToExpenses = { selectedTab = MainTab.EXPENSES },
                            onNavigateToSettings = { subScreen = SubScreen.Settings }
                        )

                        MainTab.BILLS -> {
                            Column(modifier = Modifier.fillMaxSize()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(SaiPrimaryBlue)
                                        .statusBarsPadding()
                                        .padding(horizontal = 12.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilterChip(
                                        selected = billingSubTab == BillingSubTab.BILLS,
                                        onClick = { billingSubTab = BillingSubTab.BILLS },
                                        shape = RoundedCornerShape(20.dp),
                                        border = FilterChipDefaults.filterChipBorder(
                                            enabled = true,
                                            selected = billingSubTab == BillingSubTab.BILLS,
                                            borderColor = Color.White.copy(alpha = 0.25f)
                                        ),
                                        label = {
                                            Text(
                                                "Bills",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = SaiOrange,
                                            selectedLabelColor = Color.White,
                                            containerColor = Color.White.copy(alpha = 0.14f),
                                            labelColor = Color.White
                                        )
                                    )
                                    FilterChip(
                                        selected = billingSubTab == BillingSubTab.CART,
                                        onClick = { billingSubTab = BillingSubTab.CART },
                                        shape = RoundedCornerShape(20.dp),
                                        border = FilterChipDefaults.filterChipBorder(
                                            enabled = true,
                                            selected = billingSubTab == BillingSubTab.CART,
                                            borderColor = Color.White.copy(alpha = 0.25f)
                                        ),
                                        label = {
                                            Text(
                                                if (cartItems.isNotEmpty()) "Cart (${cartItems.size})" else "Cart",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = SaiOrange,
                                            selectedLabelColor = Color.White,
                                            containerColor = Color.White.copy(alpha = 0.14f),
                                            labelColor = Color.White
                                        )
                                    )
                                    FilterChip(
                                        selected = billingSubTab == BillingSubTab.QUOTATIONS,
                                        onClick = { billingSubTab = BillingSubTab.QUOTATIONS },
                                        shape = RoundedCornerShape(20.dp),
                                        border = FilterChipDefaults.filterChipBorder(
                                            enabled = true,
                                            selected = billingSubTab == BillingSubTab.QUOTATIONS,
                                            borderColor = Color.White.copy(alpha = 0.25f)
                                        ),
                                        label = {
                                            Text(
                                                "Quotations",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = SaiOrange,
                                            selectedLabelColor = Color.White,
                                            containerColor = Color.White.copy(alpha = 0.14f),
                                            labelColor = Color.White
                                        )
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .consumeWindowInsets(WindowInsets.statusBars)
                                ) {
                                    when (billingSubTab) {
                                        BillingSubTab.BILLS -> {
                                            InvoiceListScreen(
                                                viewModel = invoiceViewModel,
                                                printerViewModel = printerViewModel,
                                                onNavigateToCreateBill = { subScreen = SubScreen.CreateBill },
                                                onNavigateToBillDetail = { invoiceId ->
                                                    subScreen = SubScreen.BillDetail(invoiceId)
                                                },
                                                onOpenCart = { billingSubTab = BillingSubTab.CART },
                                                onScanBarcodeToBill = {
                                                    subScreen = SubScreen.BarcodeScanner(
                                                        returnToProductForm = false,
                                                        enableCartMode = true
                                                    )
                                                }
                                            )
                                        }

                                        BillingSubTab.CART -> {
                                            BillingCartScreen(
                                                viewModel = invoiceViewModel,
                                                onScanBarcodeToCart = {
                                                    subScreen = SubScreen.BarcodeScanner(
                                                        returnToProductForm = false,
                                                        enableCartMode = true
                                                    )
                                                },
                                                onProceedToCreateBill = {
                                                    subScreen = SubScreen.CreateBill
                                                }
                                            )
                                        }

                                        BillingSubTab.QUOTATIONS -> {
                                            QuotationListScreen(
                                                viewModel = quotationViewModel,
                                                printerViewModel = printerViewModel,
                                                onNavigateToCreateQuotation = { subScreen = SubScreen.CreateQuotation },
                                                onConvertedToBill = { billingSubTab = BillingSubTab.BILLS }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        MainTab.PRODUCTS -> ProductListScreen(
                            viewModel = productViewModel,
                            printerViewModel = printerViewModel,
                            onNavigateToAddProduct = {
                                subScreen = SubScreen.AddEditProduct()
                            },
                            onNavigateToEditProduct = { productId ->
                                subScreen = SubScreen.AddEditProduct(productId = productId)
                            },
                            onNavigateToBarcodeScanner = {
                                subScreen = SubScreen.BarcodeScanner(returnToProductForm = false)
                            }
                        )

                        MainTab.PARTIES -> {
                            Column(modifier = Modifier.fillMaxSize()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(SaiPrimaryBlue)
                                        .statusBarsPadding()
                                        .padding(horizontal = 12.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilterChip(
                                        selected = partySubTab == PartySubTab.CUSTOMERS,
                                        onClick = { partySubTab = PartySubTab.CUSTOMERS },
                                        shape = RoundedCornerShape(20.dp),
                                        border = FilterChipDefaults.filterChipBorder(
                                            enabled = true,
                                            selected = partySubTab == PartySubTab.CUSTOMERS,
                                            borderColor = Color.White.copy(alpha = 0.25f)
                                        ),
                                        label = {
                                            Text(
                                                "Customers",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = SaiOrange,
                                            selectedLabelColor = Color.White,
                                            containerColor = Color.White.copy(alpha = 0.14f),
                                            labelColor = Color.White
                                        )
                                    )
                                    FilterChip(
                                        selected = partySubTab == PartySubTab.SUPPLIERS,
                                        onClick = { partySubTab = PartySubTab.SUPPLIERS },
                                        shape = RoundedCornerShape(20.dp),
                                        border = FilterChipDefaults.filterChipBorder(
                                            enabled = true,
                                            selected = partySubTab == PartySubTab.SUPPLIERS,
                                            borderColor = Color.White.copy(alpha = 0.25f)
                                        ),
                                        label = {
                                            Text(
                                                "Suppliers",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = SaiOrange,
                                            selectedLabelColor = Color.White,
                                            containerColor = Color.White.copy(alpha = 0.14f),
                                            labelColor = Color.White
                                        )
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .consumeWindowInsets(WindowInsets.statusBars)
                                ) {
                                    if (partySubTab == PartySubTab.CUSTOMERS) {
                                        CustomerListScreen(viewModel = customerViewModel)
                                    } else {
                                        SupplierListScreen(viewModel = supplierViewModel)
                                    }
                                }
                            }
                        }

                        MainTab.EXPENSES -> ExpenseListScreen(viewModel = expenseViewModel)
                    }
                }
            }
        }
    }
}

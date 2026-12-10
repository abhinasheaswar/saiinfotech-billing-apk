package com.example.myapplication.data.remote

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.example.myapplication.data.database.AppDatabase
import com.example.myapplication.data.entity.Customer
import com.example.myapplication.data.entity.CustomerPayment
import com.example.myapplication.data.entity.Expense
import com.example.myapplication.data.entity.Invoice
import com.example.myapplication.data.entity.InvoiceItem
import com.example.myapplication.data.entity.Product
import com.example.myapplication.data.entity.PurchaseInvoice
import com.example.myapplication.data.entity.PurchaseItem
import com.example.myapplication.data.entity.Quotation
import com.example.myapplication.data.entity.QuotationItem
import com.example.myapplication.data.entity.Supplier
import com.example.myapplication.data.entity.SupplierPayment
import com.example.myapplication.data.model.PaymentStatus
import com.example.myapplication.data.model.QuotationStatus
import com.example.myapplication.data.model.StateType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

data class CloudSyncState(
    val enabled: Boolean = true,
    val isSyncing: Boolean = false,
    val isConnected: Boolean = false,
    val lastSyncedAt: Long = 0L,
    val statusText: String = "Ready to sync with Neon DB",
    val lastError: String? = null
)

class NeonSyncManager(
    context: Context,
    private val database: AppDatabase,
    private val client: NeonPostgresClient = NeonPostgresClient()
) {
    private val appContext = context.applicationContext
    private val configStore = NeonConfigStore(appContext)
    private val syncMutex = Mutex()
    private val autoSyncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val hasPendingLocalChanges = AtomicBoolean(false)
    private val lastAutoSyncAttemptMs = AtomicLong(0L)
    private val networkCallbackRegistered = AtomicBoolean(false)

    private val _config = MutableStateFlow(configStore.load())
    val config: StateFlow<NeonServerConfig> = _config.asStateFlow()

    private val _syncState = MutableStateFlow(
        initialStateFrom(_config.value)
    )
    val syncState: StateFlow<CloudSyncState> = _syncState.asStateFlow()

    private val productDao = database.productDao()
    private val customerDao = database.customerDao()
    private val supplierDao = database.supplierDao()
    private val invoiceDao = database.invoiceDao()
    private val invoiceItemDao = database.invoiceItemDao()
    private val quotationDao = database.quotationDao()
    private val quotationItemDao = database.quotationItemDao()
    private val expenseDao = database.expenseDao()

    init {
        registerNetworkReconnectSync()
    }

    private fun registerNetworkReconnectSync() {
        if (!networkCallbackRegistered.compareAndSet(false, true)) return
        try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    autoSyncScope.launch {
                        syncAllIfDue(minIntervalMs = 3_000L, forceIfPending = true)
                    }
                }
            })
        } catch (_: Exception) {
            // Ignore if network callback cannot be registered on older/restricted devices
        }
    }

    private fun isNetworkAvailable(): Boolean {
        return try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            true
        }
    }

    /**
     * Runs a debounced background sync (used on app resume, periodic polling, and network reconnect).
     */
    suspend fun syncAllIfDue(
        minIntervalMs: Long = 10_000L,
        forceIfPending: Boolean = true
    ): Result<String> {
        if (activeConnectionUrl() == null) {
            return Result.success("Auto-sync paused")
        }
        if (!isNetworkAvailable()) {
            return Result.success("Waiting for network")
        }
        val now = System.currentTimeMillis()
        val lastAttempt = lastAutoSyncAttemptMs.get()
        val shouldForce = forceIfPending && hasPendingLocalChanges.get()
        if (!shouldForce && (now - lastAttempt) < minIntervalMs) {
            return Result.success("Recently synced")
        }
        return syncAll()
    }

    private fun initialStateFrom(cfg: NeonServerConfig): CloudSyncState {
        return CloudSyncState(
            enabled = cfg.enabled,
            isSyncing = false,
            isConnected = cfg.lastSyncedAt > 0L,
            lastSyncedAt = cfg.lastSyncedAt,
            statusText = when {
                !cfg.enabled -> "Cloud Sync disabled"
                cfg.lastSyncSummary.isNotBlank() -> cfg.lastSyncSummary
                else -> "Neon PostgreSQL configured"
            },
            lastError = null
        )
    }

    fun getCurrentConfig(): NeonServerConfig = _config.value

    fun updateConfig(enabled: Boolean, databaseUrl: String, apiKey: String): NeonServerConfig {
        val updated = configStore.save(enabled, databaseUrl, apiKey)
        _config.value = updated
        _syncState.value = _syncState.value.copy(
            enabled = updated.enabled,
            statusText = if (updated.enabled) "Server settings saved" else "Cloud Sync disabled",
            lastError = null
        )
        return updated
    }

    private fun activeConnectionUrl(): String? {
        val cfg = _config.value
        if (!cfg.enabled || cfg.databaseUrl.isBlank()) return null
        return cfg.databaseUrl
    }

    suspend fun testConnection(overrideUrl: String? = null): Result<NeonServerStats> {
        val url = (overrideUrl ?: _config.value.databaseUrl).trim()
        if (url.isBlank()) {
            return Result.failure(IllegalArgumentException("Please enter a valid Neon DATABASE_URL."))
        }
        _syncState.value = _syncState.value.copy(
            isSyncing = true,
            statusText = "Testing Neon server connection...",
            lastError = null
        )
        val result = client.testConnection(url)
        result.fold(
            onSuccess = { stats ->
                _syncState.value = _syncState.value.copy(
                    isSyncing = false,
                    isConnected = true,
                    statusText = "Connected to ${stats.databaseName} (${stats.productsCount} products, ${stats.inventoryCount} stock, ${stats.invoicesCount} bills)",
                    lastError = null
                )
            },
            onFailure = { err ->
                _syncState.value = _syncState.value.copy(
                    isSyncing = false,
                    isConnected = false,
                    statusText = "Connection failed",
                    lastError = err.localizedMessage ?: "Unable to connect to Neon"
                )
            }
        )
        return result
    }

    /**
     * Full two-way synchronization between local Room DB and Neon PostgreSQL (`neondb`).
     * Pulls latest data from Neon (including PC Billing entries) and pushes any local-only records.
     */
    suspend fun syncAll(): Result<String> = withContext(Dispatchers.IO) {
        val connUrl = activeConnectionUrl()
            ?: return@withContext Result.failure(IllegalStateException("Neon Cloud Sync is disabled or URL is empty."))

        syncMutex.withLock {
            lastAutoSyncAttemptMs.set(System.currentTimeMillis())
            _syncState.value = _syncState.value.copy(
                isSyncing = true,
                statusText = "Syncing with Neon PostgreSQL...",
                lastError = null
            )

            runCatching {
                val stockSummary = syncProductsAndStockInternal(connUrl)
                val customerCount = syncCustomersInternal(connUrl)
                val supplierCount = syncSuppliersInternal(connUrl)
                val invoiceCount = syncInvoicesInternal(connUrl)
                val quotationCount = syncQuotationsInternal(connUrl)
                val expenseCount = syncExpensesInternal(connUrl)

                hasPendingLocalChanges.set(false)
                val summary = "Synced: $stockSummary, $customerCount customers, $supplierCount suppliers, $invoiceCount bills, $quotationCount quotes, $expenseCount expenses"
                configStore.recordSyncSuccess(summary)
                val refreshed = configStore.load()
                _config.value = refreshed
                _syncState.value = CloudSyncState(
                    enabled = refreshed.enabled,
                    isSyncing = false,
                    isConnected = true,
                    lastSyncedAt = refreshed.lastSyncedAt,
                    statusText = summary,
                    lastError = null
                )
                summary
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "Sync failed"
                _syncState.value = _syncState.value.copy(
                    isSyncing = false,
                    isConnected = false,
                    statusText = "Sync failed",
                    lastError = msg
                )
            }
        }
    }

    /**
     * Fast sync focused specifically on Products & Inventory stock quantities.
     */
    suspend fun syncStockOnly(): Result<String> = withContext(Dispatchers.IO) {
        val connUrl = activeConnectionUrl()
            ?: return@withContext Result.failure(IllegalStateException("Neon Cloud Sync is disabled or URL is empty."))

        syncMutex.withLock {
            _syncState.value = _syncState.value.copy(
                isSyncing = true,
                statusText = "Syncing stock with Neon...",
                lastError = null
            )
            runCatching {
                val stockSummary = syncProductsAndStockInternal(connUrl)
                val summary = "Stock synced: $stockSummary"
                configStore.recordSyncSuccess(summary)
                val refreshed = configStore.load()
                _config.value = refreshed
                _syncState.value = CloudSyncState(
                    enabled = refreshed.enabled,
                    isSyncing = false,
                    isConnected = true,
                    lastSyncedAt = refreshed.lastSyncedAt,
                    statusText = summary,
                    lastError = null
                )
                summary
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "Stock sync failed"
                _syncState.value = _syncState.value.copy(
                    isSyncing = false,
                    isConnected = false,
                    statusText = "Stock sync failed",
                    lastError = msg
                )
            }
        }
    }

    // --- Real-time push hooks called after local Room writes ---

    suspend fun pushProductAndStock(product: Product): Result<Unit> = withContext(Dispatchers.IO) {
        val connUrl = activeConnectionUrl() ?: return@withContext Result.success(Unit)
        runCatching {
            val cleanName = product.name.trim()
            if (cleanName.isEmpty()) return@runCatching
            client.executeTransaction(
                connUrl,
                listOf(
                    NeonStatement(
                        sql = """
                            INSERT INTO products (name, last_rate, updated_at)
                            VALUES ($1, $2, CURRENT_TIMESTAMP)
                            ON CONFLICT (name) DO UPDATE SET
                                last_rate = EXCLUDED.last_rate,
                                updated_at = CURRENT_TIMESTAMP
                        """.trimIndent(),
                        params = listOf(cleanName, product.sellingPrice)
                    ),
                    NeonStatement(
                        sql = """
                            INSERT INTO inventory (product_name, stock_qty, reorder_level, unit, unit_cost, updated_at)
                            VALUES ($1, $2, $3, $4, $5, CURRENT_TIMESTAMP)
                            ON CONFLICT (product_name) DO UPDATE SET
                                stock_qty = EXCLUDED.stock_qty,
                                reorder_level = EXCLUDED.reorder_level,
                                unit = EXCLUDED.unit,
                                unit_cost = EXCLUDED.unit_cost,
                                updated_at = CURRENT_TIMESTAMP
                        """.trimIndent(),
                        params = listOf(
                            cleanName,
                            product.currentStock,
                            product.lowStockThreshold,
                            product.unit.ifBlank { "pcs" },
                            product.purchasePrice
                        )
                    )
                )
            )
            markPushSucceeded("Stock synced: $cleanName (${formatQty(product.currentStock)} ${product.unit})")
        }.onFailure { recordPushError(it) }
    }

    suspend fun deleteProductAndStock(productName: String): Result<Unit> = withContext(Dispatchers.IO) {
        val connUrl = activeConnectionUrl() ?: return@withContext Result.success(Unit)
        runCatching {
            val cleanName = productName.trim()
            if (cleanName.isEmpty()) return@runCatching
            client.executeTransaction(
                connUrl,
                listOf(
                    NeonStatement("DELETE FROM inventory WHERE LOWER(product_name) = LOWER($1)", listOf(cleanName)),
                    NeonStatement("DELETE FROM products WHERE LOWER(name) = LOWER($1)", listOf(cleanName))
                )
            )
            markPushSucceeded("Removed $cleanName from Neon")
        }.onFailure { recordPushError(it) }
    }

    suspend fun pushCustomer(customer: Customer): Result<Unit> = withContext(Dispatchers.IO) {
        val connUrl = activeConnectionUrl() ?: return@withContext Result.success(Unit)
        runCatching {
            val phoneKey = buildCustomerPhoneKey(customer.mobile, customer.name)
            client.executeQuery(
                connUrl,
                sql = """
                    INSERT INTO customers (phone_key, phone, name, address, gstin, updated_at)
                    VALUES ($1, $2, $3, $4, $5, CURRENT_TIMESTAMP)
                    ON CONFLICT (phone_key) DO UPDATE SET
                        phone = EXCLUDED.phone,
                        name = EXCLUDED.name,
                        address = EXCLUDED.address,
                        gstin = EXCLUDED.gstin,
                        updated_at = CURRENT_TIMESTAMP
                """.trimIndent(),
                params = listOf(
                    phoneKey,
                    customer.mobile.trim(),
                    customer.name.trim(),
                    customer.address.trim(),
                    customer.gstin.trim()
                )
            )
            markPushSucceeded("Customer synced: ${customer.name}")
        }.onFailure { recordPushError(it) }
    }

    suspend fun deleteCustomer(customer: Customer): Result<Unit> = withContext(Dispatchers.IO) {
        val connUrl = activeConnectionUrl() ?: return@withContext Result.success(Unit)
        runCatching {
            val phoneKey = buildCustomerPhoneKey(customer.mobile, customer.name)
            client.executeQuery(connUrl, "DELETE FROM customers WHERE phone_key = $1", listOf(phoneKey))
            markPushSucceeded("Removed customer ${customer.name} from Neon")
        }.onFailure { recordPushError(it) }
    }

    suspend fun pushSupplier(supplier: Supplier): Result<Unit> = withContext(Dispatchers.IO) {
        val connUrl = activeConnectionUrl() ?: return@withContext Result.success(Unit)
        runCatching {
            client.executeQuery(
                connUrl,
                sql = """
                    INSERT INTO suppliers (name, phone, gstin, address, notes)
                    VALUES ($1, $2, $3, $4, '')
                    ON CONFLICT (name) DO UPDATE SET
                        phone = EXCLUDED.phone,
                        gstin = EXCLUDED.gstin,
                        address = EXCLUDED.address
                """.trimIndent(),
                params = listOf(
                    supplier.name.trim(),
                    supplier.mobile.trim(),
                    supplier.gstin.trim(),
                    supplier.address.trim()
                )
            )
            markPushSucceeded("Supplier synced: ${supplier.name}")
        }.onFailure { recordPushError(it) }
    }

    suspend fun deleteSupplier(supplierName: String): Result<Unit> = withContext(Dispatchers.IO) {
        val connUrl = activeConnectionUrl() ?: return@withContext Result.success(Unit)
        runCatching {
            client.executeQuery(connUrl, "DELETE FROM suppliers WHERE LOWER(name) = LOWER($1)", listOf(supplierName.trim()))
            markPushSucceeded("Removed supplier $supplierName from Neon")
        }.onFailure { recordPushError(it) }
    }

    suspend fun pushInvoiceAndUpdatedStock(
        invoice: Invoice,
        items: List<InvoiceItem>,
        updatedProducts: List<Product>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val connUrl = activeConnectionUrl() ?: return@withContext Result.success(Unit)
        runCatching {
            val statements = mutableListOf<NeonStatement>()
            statements += buildInvoiceUpsertStatement(invoice, items)

            if (invoice.customerName.isNotBlank() && !invoice.customerName.equals("Walk-in Customer", ignoreCase = true)) {
                val phoneKey = buildCustomerPhoneKey(invoice.customerMobile, invoice.customerName)
                statements += NeonStatement(
                    sql = """
                        INSERT INTO customers (phone_key, phone, name, address, gstin, updated_at)
                        VALUES ($1, $2, $3, $4, $5, CURRENT_TIMESTAMP)
                        ON CONFLICT (phone_key) DO UPDATE SET
                            phone = COALESCE(NULLIF(EXCLUDED.phone, ''), customers.phone),
                            name = COALESCE(NULLIF(EXCLUDED.name, ''), customers.name),
                            address = COALESCE(NULLIF(EXCLUDED.address, ''), customers.address),
                            gstin = COALESCE(NULLIF(EXCLUDED.gstin, ''), customers.gstin),
                            updated_at = CURRENT_TIMESTAMP
                    """.trimIndent(),
                    params = listOf(
                        phoneKey,
                        invoice.customerMobile.trim(),
                        invoice.customerName.trim(),
                        invoice.customerAddress.trim(),
                        invoice.customerGstin.trim()
                    )
                )
            }

            updatedProducts.forEach { prod ->
                statements += buildProductUpsertStatement(prod)
                statements += buildInventoryUpsertStatement(prod)
            }

            client.executeTransaction(connUrl, statements)
            markPushSucceeded("Bill ${invoice.invoiceNumber} & stock synced to Neon")
        }.onFailure { recordPushError(it) }
    }

    suspend fun pushProductsBatch(products: List<Product>, reason: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val connUrl = activeConnectionUrl() ?: return@withContext Result.success(Unit)
            if (products.isEmpty()) return@withContext Result.success(Unit)
            runCatching {
                val statements = buildList {
                    products.forEach { prod ->
                        add(buildProductUpsertStatement(prod))
                        add(buildInventoryUpsertStatement(prod))
                    }
                }
                client.executeTransaction(connUrl, statements)
                markPushSucceeded(reason)
            }.onFailure { recordPushError(it) }
        }

    suspend fun pushPurchaseAndUpdatedStock(
        purchase: PurchaseInvoice,
        items: List<PurchaseItem>,
        updatedProducts: List<Product>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val connUrl = activeConnectionUrl() ?: return@withContext Result.success(Unit)
        runCatching {
            val dateStr = formatDateDdMmYyyy(purchase.invoiceDate)
            val statements = mutableListOf<NeonStatement>()
            items.forEachIndexed { idx, item ->
                val pNo = if (items.size == 1) purchase.purchaseNumber else "${purchase.purchaseNumber}-${idx + 1}"
                statements += NeonStatement(
                    sql = """
                        INSERT INTO purchases (
                            purchase_no, purchase_date, supplier_name, supplier_phone, supplier_gstin,
                            product_name, quantity, unit_cost, total, payment_mode, notes
                        )
                        VALUES ($1, $2, $3, '', $4, $5, $6, $7, $8, 'Cash', $9)
                        ON CONFLICT (purchase_no) DO UPDATE SET
                            quantity = EXCLUDED.quantity,
                            unit_cost = EXCLUDED.unit_cost,
                            total = EXCLUDED.total,
                            notes = EXCLUDED.notes
                    """.trimIndent(),
                    params = listOf(
                        pNo,
                        dateStr,
                        purchase.supplierName,
                        purchase.supplierGstin,
                        item.productName,
                        item.quantity,
                        item.purchasePrice,
                        item.totalAmount,
                        purchase.notes
                    )
                )
            }
            updatedProducts.forEach { prod ->
                statements += buildProductUpsertStatement(prod)
                statements += buildInventoryUpsertStatement(prod)
            }
            if (statements.isNotEmpty()) {
                client.executeTransaction(connUrl, statements)
                markPushSucceeded("Purchase ${purchase.purchaseNumber} & stock synced")
            }
        }.onFailure { recordPushError(it) }
    }

    suspend fun pushExpense(expense: Expense): Result<Unit> = withContext(Dispatchers.IO) {
        val connUrl = activeConnectionUrl() ?: return@withContext Result.success(Unit)
        runCatching {
            val dateStr = formatDateDdMmYyyy(expense.date)
            client.executeQuery(
                connUrl,
                sql = """
                    INSERT INTO expenses (expense_date, category, description, amount, payment_mode, notes)
                    VALUES ($1, $2, $3, $4, $5, $6)
                """.trimIndent(),
                params = listOf(
                    dateStr,
                    expense.category.trim().ifBlank { "General" },
                    expense.title.trim(),
                    expense.amount,
                    expense.paymentMethod.trim().ifBlank { "Cash" },
                    expense.notes.trim()
                )
            )
            markPushSucceeded("Expense synced to Neon")
        }.onFailure { recordPushError(it) }
    }

    suspend fun deleteExpense(expense: Expense): Result<Unit> = withContext(Dispatchers.IO) {
        val connUrl = activeConnectionUrl() ?: return@withContext Result.success(Unit)
        runCatching {
            val dateStr = formatDateDdMmYyyy(expense.date)
            client.executeQuery(
                connUrl,
                sql = """
                    DELETE FROM expenses
                    WHERE expense_date = $1
                      AND LOWER(TRIM(category)) = LOWER(TRIM($2))
                      AND LOWER(TRIM(description)) = LOWER(TRIM($3))
                      AND ABS(amount - $4) < 0.01
                """.trimIndent(),
                params = listOf(
                    dateStr,
                    expense.category.trim().ifBlank { "General" },
                    expense.title.trim(),
                    expense.amount
                )
            )
            markPushSucceeded("Removed expense from Neon")
        }.onFailure { recordPushError(it) }
    }

    suspend fun pushInvoiceCancelled(invoice: Invoice, restoredProducts: List<Product>): Result<Unit> =
        withContext(Dispatchers.IO) {
            val connUrl = activeConnectionUrl() ?: return@withContext Result.success(Unit)
            runCatching {
                val statements = mutableListOf<NeonStatement>()
                val cancelledNotes = if (invoice.notes.contains("[CANCELLED]", ignoreCase = true)) {
                    invoice.notes
                } else {
                    "[CANCELLED] ${invoice.notes}".trim()
                }
                statements += NeonStatement(
                    sql = "UPDATE invoices SET notes = $1, updated_at = CURRENT_TIMESTAMP WHERE invoice_no = $2",
                    params = listOf(cancelledNotes, invoice.invoiceNumber)
                )
                restoredProducts.forEach { prod ->
                    statements += buildProductUpsertStatement(prod)
                    statements += buildInventoryUpsertStatement(prod)
                }
                client.executeTransaction(connUrl, statements)
                markPushSucceeded("Bill ${invoice.invoiceNumber} cancellation & stock synced")
            }.onFailure { recordPushError(it) }
        }

    suspend fun pushQuotation(
        quotation: Quotation,
        items: List<QuotationItem>,
        syncedProducts: List<Product> = emptyList()
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val connUrl = activeConnectionUrl() ?: return@withContext Result.success(Unit)
        runCatching {
            ensureQuotationsTable(connUrl)
            val statements = mutableListOf<NeonStatement>()
            statements += buildQuotationUpsertStatement(quotation, items)

            if (quotation.customerName.isNotBlank() &&
                !quotation.customerName.equals("Enquiry Customer", ignoreCase = true) &&
                !quotation.customerName.equals("Walk-in Customer", ignoreCase = true)
            ) {
                val phoneKey = buildCustomerPhoneKey(quotation.customerMobile, quotation.customerName)
                statements += NeonStatement(
                    sql = """
                        INSERT INTO customers (phone_key, phone, name, address, gstin, updated_at)
                        VALUES ($1, $2, $3, $4, $5, CURRENT_TIMESTAMP)
                        ON CONFLICT (phone_key) DO UPDATE SET
                            phone = COALESCE(NULLIF(EXCLUDED.phone, ''), customers.phone),
                            name = COALESCE(NULLIF(EXCLUDED.name, ''), customers.name),
                            address = COALESCE(NULLIF(EXCLUDED.address, ''), customers.address),
                            gstin = COALESCE(NULLIF(EXCLUDED.gstin, ''), customers.gstin),
                            updated_at = CURRENT_TIMESTAMP
                    """.trimIndent(),
                    params = listOf(
                        phoneKey,
                        quotation.customerMobile.trim(),
                        quotation.customerName.trim(),
                        quotation.customerAddress.trim(),
                        quotation.customerGstin.trim()
                    )
                )
            }

            syncedProducts.forEach { prod ->
                statements += buildProductUpsertStatement(prod)
                statements += buildInventoryUpsertStatement(prod)
            }

            client.executeTransaction(connUrl, statements)
            markPushSucceeded("Quotation ${quotation.quotationNumber} synced to Neon")
        }.onFailure { recordPushError(it) }
    }

    suspend fun pushQuotationStatus(quotationNumber: String, status: QuotationStatus): Result<Unit> =
        withContext(Dispatchers.IO) {
            val connUrl = activeConnectionUrl() ?: return@withContext Result.success(Unit)
            runCatching {
                ensureQuotationsTable(connUrl)
                client.executeQuery(
                    connUrl,
                    sql = "UPDATE quotations SET status = $1, updated_at = CURRENT_TIMESTAMP WHERE quotation_no = $2",
                    params = listOf(status.name, quotationNumber)
                )
                markPushSucceeded("Quotation $quotationNumber status synced")
            }.onFailure { recordPushError(it) }
        }

    suspend fun deleteQuotation(quotationNumber: String): Result<Unit> = withContext(Dispatchers.IO) {
        val connUrl = activeConnectionUrl() ?: return@withContext Result.success(Unit)
        runCatching {
            ensureQuotationsTable(connUrl)
            client.executeQuery(
                connUrl,
                sql = "DELETE FROM quotations WHERE quotation_no = $1",
                params = listOf(quotationNumber)
            )
            markPushSucceeded("Removed quotation $quotationNumber from Neon")
        }.onFailure { recordPushError(it) }
    }

    suspend fun pushSupplierPayment(supplierName: String, payment: SupplierPayment): Result<Unit> =
        withContext(Dispatchers.IO) {
            val connUrl = activeConnectionUrl() ?: return@withContext Result.success(Unit)
            runCatching {
                client.executeQuery(
                    connUrl,
                    sql = """
                        INSERT INTO supplier_payments (supplier_name, payment_date, amount, payment_mode, reference, notes)
                        VALUES ($1, $2, $3, $4, '', $5)
                    """.trimIndent(),
                    params = listOf(
                        supplierName.trim(),
                        formatDateDdMmYyyy(payment.date),
                        payment.amountPaid,
                        payment.paymentMode.trim().ifBlank { "Cash" },
                        payment.notes.trim()
                    )
                )
                markPushSucceeded("Supplier payment synced to Neon")
            }.onFailure { recordPushError(it) }
        }

    suspend fun pushCustomerPayment(customerName: String, payment: CustomerPayment): Result<Unit> =
        withContext(Dispatchers.IO) {
            val connUrl = activeConnectionUrl() ?: return@withContext Result.success(Unit)
            runCatching {
                client.executeQuery(
                    connUrl,
                    sql = """
                        INSERT INTO invoice_payments (invoice_no, payment_date, amount, payment_mode, reference, notes)
                        VALUES ($1, $2, $3, $4, $5, $6)
                    """.trimIndent(),
                    params = listOf(
                        "LEDGER-${payment.customerId}",
                        formatDateDdMmYyyy(payment.date),
                        payment.amountPaid,
                        payment.paymentMode.trim().ifBlank { "Cash" },
                        customerName.trim(),
                        payment.notes.trim()
                    )
                )
                markPushSucceeded("Customer payment synced to Neon")
            }.onFailure { recordPushError(it) }
        }

    /**
     * Live lookup of a customer by phone number directly from Neon PostgreSQL.
     * If found, automatically saves/updates the customer in local Room DB so subsequent lookups are instant.
     */
    suspend fun fetchCustomerByPhone(rawPhone: String): Customer? = withContext(Dispatchers.IO) {
        val connUrl = activeConnectionUrl() ?: return@withContext null
        val digits = rawPhone.filter { it.isDigit() }
        if (digits.length < 7) return@withContext null
        val last10 = if (digits.length >= 10) digits.takeLast(10) else digits
        runCatching {
            val res = client.executeQuery(
                connUrl,
                sql = """
                    SELECT phone_key, phone, name, address, gstin
                    FROM customers
                    WHERE phone_key = $1
                       OR REGEXP_REPLACE(COALESCE(phone, ''), '[^0-9]', '', 'g') = $1
                       OR RIGHT(REGEXP_REPLACE(COALESCE(phone, ''), '[^0-9]', '', 'g'), 10) = $2
                    ORDER BY updated_at DESC NULLS LAST, id DESC
                    LIMIT 1
                """.trimIndent(),
                params = listOf(digits, last10)
            )
            val row = res.rows.firstOrNull() ?: return@runCatching null
            val name = row.getString("name").trim()
            val phone = row.getString("phone").trim().ifBlank { digits }
            val address = row.getString("address").trim()
            val gstin = row.getString("gstin").trim()
            if (name.isBlank() && address.isBlank() && gstin.isBlank()) return@runCatching null

            val localExisting = customerDao.getAllCustomersSync().firstOrNull { c ->
                val cDigits = c.mobile.filter { it.isDigit() }
                cDigits == digits || (cDigits.length >= 10 && digits.length >= 10 && cDigits.takeLast(10) == last10)
            }
            if (localExisting != null) {
                val merged = localExisting.copy(
                    name = name.ifBlank { localExisting.name },
                    mobile = phone.ifBlank { localExisting.mobile },
                    address = address.ifBlank { localExisting.address },
                    gstin = gstin.ifBlank { localExisting.gstin }
                )
                if (merged != localExisting) customerDao.update(merged)
                merged
            } else {
                val inserted = Customer(
                    name = name.ifBlank { phone },
                    mobile = phone,
                    address = address,
                    gstin = gstin
                )
                val id = customerDao.insert(inserted)
                inserted.copy(id = id)
            }
        }.getOrNull()
    }

    // --- Internal two-way sync routines ---

    private suspend fun syncProductsAndStockInternal(connUrl: String): String {
        val remoteRes = client.executeQuery(
            connUrl,
            sql = """
                SELECT
                    COALESCE(p.name, i.product_name) AS name,
                    p.last_rate AS last_rate,
                    i.product_name AS inv_name,
                    i.stock_qty AS stock_qty,
                    i.reorder_level AS reorder_level,
                    i.unit AS unit,
                    i.unit_cost AS unit_cost
                FROM products p
                FULL OUTER JOIN inventory i ON LOWER(TRIM(p.name)) = LOWER(TRIM(i.product_name))
                ORDER BY COALESCE(p.name, i.product_name) ASC
            """.trimIndent()
        )

        val localProducts = productDao.getAllProductsSync()
        val localByKey = localProducts.associateBy { normalizeKey(it.name) }.toMutableMap()
        val remoteInventoryKeys = mutableSetOf<String>()
        val remoteProductKeys = mutableSetOf<String>()

        var pulledCount = 0
        remoteRes.rows.forEach { row ->
            val remoteName = row.getString("name").trim()
            if (remoteName.isBlank()) return@forEach
            val key = normalizeKey(remoteName)
            remoteProductKeys += key

            val hasRemoteInventory = row.hasNonNull("inv_name")
            if (hasRemoteInventory) remoteInventoryKeys += key

            val remoteRate = row.getDouble("last_rate", 0.0)
            val remoteStock = row.getDouble("stock_qty", 0.0)
            val remoteReorder = row.getDouble("reorder_level", 5.0)
            val remoteUnit = row.getString("unit", "PCS").ifBlank { "PCS" }.uppercase(Locale.US)
            val remoteCost = row.getDouble("unit_cost", 0.0)

            val existing = localByKey[key]
            if (existing == null) {
                val inserted = Product(
                    name = remoteName,
                    purchasePrice = remoteCost,
                    sellingPrice = remoteRate,
                    gstRate = 18.0,
                    category = "General",
                    currentStock = if (hasRemoteInventory) remoteStock else 0.0,
                    lowStockThreshold = if (hasRemoteInventory && remoteReorder > 0.0) remoteReorder else 5.0,
                    unit = remoteUnit
                )
                val newId = productDao.insert(inserted)
                localByKey[key] = inserted.copy(id = newId)
                pulledCount++
            } else {
                val updated = existing.copy(
                    sellingPrice = if (remoteRate > 0.0) remoteRate else existing.sellingPrice,
                    purchasePrice = if (hasRemoteInventory && remoteCost > 0.0) remoteCost else existing.purchasePrice,
                    currentStock = if (hasRemoteInventory) remoteStock else existing.currentStock,
                    lowStockThreshold = if (hasRemoteInventory && remoteReorder > 0.0) remoteReorder else existing.lowStockThreshold,
                    unit = if (hasRemoteInventory && remoteUnit.isNotBlank()) remoteUnit else existing.unit
                )
                if (updated != existing) {
                    productDao.update(updated)
                    localByKey[key] = updated
                    pulledCount++
                }
            }
        }

        // Push any local products missing in Neon products or missing an inventory row
        val statementsToPush = mutableListOf<NeonStatement>()
        localByKey.values.forEach { prod ->
            val key = normalizeKey(prod.name)
            if (key !in remoteProductKeys) {
                statementsToPush += buildProductUpsertStatement(prod)
            }
            if (key !in remoteInventoryKeys) {
                statementsToPush += buildInventoryUpsertStatement(prod)
            }
        }
        if (statementsToPush.isNotEmpty()) {
            // Batch in chunks of 40 statements to keep HTTP payloads compact
            statementsToPush.chunked(40).forEach { chunk ->
                client.executeTransaction(connUrl, chunk)
            }
        }

        val totalProducts = localByKey.size
        return "$totalProducts products"
    }

    private suspend fun syncCustomersInternal(connUrl: String): Int {
        val remoteRes = client.executeQuery(
            connUrl,
            sql = "SELECT phone_key, phone, name, address, gstin FROM customers ORDER BY id ASC"
        )
        val localCustomers = customerDao.getAllCustomersSync()
        val localByKey = localCustomers.associateBy {
            buildCustomerPhoneKey(it.mobile, it.name)
        }.toMutableMap()
        val remoteKeys = mutableSetOf<String>()

        remoteRes.rows.forEach { row ->
            val phoneKey = row.getString("phone_key").trim()
            val phone = row.getString("phone").trim()
            val name = row.getString("name").trim()
            val address = row.getString("address").trim()
            val gstin = row.getString("gstin").trim()
            if (name.isBlank() && phone.isBlank()) return@forEach

            val key = phoneKey.ifBlank { buildCustomerPhoneKey(phone, name) }
            remoteKeys += key

            val existing = localByKey[key] ?: localCustomers.firstOrNull {
                it.name.equals(name, ignoreCase = true) && name.isNotBlank()
            }
            if (existing == null) {
                val inserted = Customer(
                    name = name.ifBlank { phone },
                    mobile = phone,
                    address = address,
                    gstin = gstin
                )
                val newId = customerDao.insert(inserted)
                localByKey[key] = inserted.copy(id = newId)
            } else {
                val updated = existing.copy(
                    name = name.ifBlank { existing.name },
                    mobile = phone.ifBlank { existing.mobile },
                    address = address.ifBlank { existing.address },
                    gstin = gstin.ifBlank { existing.gstin }
                )
                if (updated != existing) {
                    customerDao.update(updated)
                    localByKey[key] = updated
                }
            }
        }

        val toPush = localByKey.values
            .filter { buildCustomerPhoneKey(it.mobile, it.name) !in remoteKeys }
            .map { cust ->
                NeonStatement(
                    sql = """
                        INSERT INTO customers (phone_key, phone, name, address, gstin, updated_at)
                        VALUES ($1, $2, $3, $4, $5, CURRENT_TIMESTAMP)
                        ON CONFLICT (phone_key) DO UPDATE SET
                            phone = EXCLUDED.phone,
                            name = EXCLUDED.name,
                            address = EXCLUDED.address,
                            gstin = EXCLUDED.gstin,
                            updated_at = CURRENT_TIMESTAMP
                    """.trimIndent(),
                    params = listOf(
                        buildCustomerPhoneKey(cust.mobile, cust.name),
                        cust.mobile.trim(),
                        cust.name.trim(),
                        cust.address.trim(),
                        cust.gstin.trim()
                    )
                )
            }
        if (toPush.isNotEmpty()) {
            toPush.chunked(40).forEach { client.executeTransaction(connUrl, it) }
        }
        return localByKey.size
    }

    private suspend fun syncSuppliersInternal(connUrl: String): Int {
        val remoteRes = client.executeQuery(
            connUrl,
            sql = "SELECT name, phone, gstin, address FROM suppliers ORDER BY id ASC"
        )
        val localSuppliers = supplierDao.getAllSuppliersSync()
        val localByKey = localSuppliers.associateBy { normalizeKey(it.name) }.toMutableMap()
        val remoteKeys = mutableSetOf<String>()

        remoteRes.rows.forEach { row ->
            val name = row.getString("name").trim()
            if (name.isBlank()) return@forEach
            val key = normalizeKey(name)
            remoteKeys += key
            val phone = row.getString("phone").trim()
            val gstin = row.getString("gstin").trim()
            val address = row.getString("address").trim()

            val existing = localByKey[key]
            if (existing == null) {
                val inserted = Supplier(name = name, mobile = phone, address = address, gstin = gstin)
                val id = supplierDao.insert(inserted)
                localByKey[key] = inserted.copy(id = id)
            } else {
                val updated = existing.copy(
                    mobile = phone.ifBlank { existing.mobile },
                    address = address.ifBlank { existing.address },
                    gstin = gstin.ifBlank { existing.gstin }
                )
                if (updated != existing) {
                    supplierDao.update(updated)
                    localByKey[key] = updated
                }
            }
        }

        val toPush = localByKey.values
            .filter { normalizeKey(it.name) !in remoteKeys }
            .map { sup ->
                NeonStatement(
                    sql = """
                        INSERT INTO suppliers (name, phone, gstin, address, notes)
                        VALUES ($1, $2, $3, $4, '')
                        ON CONFLICT (name) DO UPDATE SET
                            phone = EXCLUDED.phone,
                            gstin = EXCLUDED.gstin,
                            address = EXCLUDED.address
                    """.trimIndent(),
                    params = listOf(sup.name.trim(), sup.mobile.trim(), sup.gstin.trim(), sup.address.trim())
                )
            }
        if (toPush.isNotEmpty()) {
            toPush.chunked(40).forEach { client.executeTransaction(connUrl, it) }
        }
        return localByKey.size
    }

    private suspend fun syncInvoicesInternal(connUrl: String): Int {
        val remoteRes = client.executeQuery(
            connUrl,
            sql = """
                SELECT invoice_no, invoice_date, customer, customer_address, customer_phone,
                       customer_gstin, bill_type, payment_mode, subtotal, gst, total, notes,
                       items, tax_rate, tax_mode, discount_amount
                FROM invoices
                ORDER BY id DESC
                LIMIT 200
            """.trimIndent()
        )

        val remoteNumbers = mutableSetOf<String>()
        remoteRes.rows.forEach { row ->
            val invNo = row.getString("invoice_no").trim()
            if (invNo.isBlank()) return@forEach
            remoteNumbers += invNo

            if (invoiceDao.getInvoiceByNumberSync(invNo) != null) return@forEach

            val dateMillis = parseFlexibleDate(row.getString("invoice_date"))
            val taxMode = row.getString("tax_mode")
            val isInterState = taxMode.contains("IGST", ignoreCase = true) ||
                taxMode.contains("Inter", ignoreCase = true)
            val gstTotal = row.getDouble("gst", 0.0)
            val cgst = if (isInterState) 0.0 else gstTotal / 2.0
            val sgst = if (isInterState) 0.0 else gstTotal / 2.0
            val igst = if (isInterState) gstTotal else 0.0
            val grandTotal = row.getDouble("total", 0.0)
            val taxRate = row.getDouble("tax_rate", 18.0)

            val invoice = Invoice(
                invoiceNumber = invNo,
                date = dateMillis,
                customerName = row.getString("customer", "Walk-in Customer").ifBlank { "Walk-in Customer" },
                customerMobile = row.getString("customer_phone"),
                customerAddress = row.getString("customer_address"),
                customerGstin = row.getString("customer_gstin"),
                stateType = if (isInterState) StateType.INTER_STATE else StateType.INTRA_STATE,
                subTotal = row.getDouble("subtotal", 0.0),
                totalDiscount = row.getDouble("discount_amount", 0.0),
                cgstAmount = cgst,
                sgstAmount = sgst,
                igstAmount = igst,
                grandTotal = grandTotal,
                amountPaid = grandTotal,
                paymentStatus = PaymentStatus.PAID,
                paymentMode = row.getString("payment_mode", "Cash").ifBlank { "Cash" },
                notes = row.getString("notes")
            )
            val insertedInvoiceId = invoiceDao.insertInvoice(invoice)
            val parsedItems = parseNeonInvoiceItems(
                itemsJson = row.getString("items", "[]"),
                invoiceId = insertedInvoiceId,
                taxRate = taxRate,
                isInterState = isInterState
            )
            if (parsedItems.isNotEmpty()) {
                invoiceItemDao.insertItems(parsedItems)
            }
        }

        // Push local-only non-cancelled invoices to Neon
        val localInvoices = invoiceDao.getAllInvoicesWithItemsSync()
        val toPush = localInvoices
            .filter { !it.invoice.isCancelled && it.invoice.invoiceNumber !in remoteNumbers }
            .map { buildInvoiceUpsertStatement(it.invoice, it.items) }
        if (toPush.isNotEmpty()) {
            toPush.chunked(25).forEach { client.executeTransaction(connUrl, it) }
        }
        return invoiceDao.getAllInvoicesWithItemsSync().size
    }

    private suspend fun ensureQuotationsTable(connUrl: String) {
        client.executeQuery(
            connUrl,
            sql = """
                CREATE TABLE IF NOT EXISTS quotations (
                    id SERIAL PRIMARY KEY,
                    quotation_no TEXT UNIQUE NOT NULL,
                    quotation_date TEXT NOT NULL,
                    validity_date TEXT,
                    customer TEXT,
                    customer_phone TEXT,
                    customer_address TEXT,
                    customer_gstin TEXT,
                    tax_mode TEXT,
                    subtotal DOUBLE PRECISION DEFAULT 0,
                    discount_amount DOUBLE PRECISION DEFAULT 0,
                    gst DOUBLE PRECISION DEFAULT 0,
                    total DOUBLE PRECISION DEFAULT 0,
                    status TEXT DEFAULT 'PENDING',
                    terms TEXT,
                    items TEXT DEFAULT '[]',
                    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
                )
            """.trimIndent()
        )
    }

    private suspend fun syncQuotationsInternal(connUrl: String): Int {
        ensureQuotationsTable(connUrl)
        val remoteRes = client.executeQuery(
            connUrl,
            sql = """
                SELECT quotation_no, quotation_date, validity_date, customer, customer_phone,
                       customer_address, customer_gstin, tax_mode, subtotal, discount_amount,
                       gst, total, status, terms, items
                FROM quotations
                ORDER BY id DESC
                LIMIT 200
            """.trimIndent()
        )
        val remoteNumbers = mutableSetOf<String>()
        remoteRes.rows.forEach { row ->
            val qNo = row.getString("quotation_no").trim()
            if (qNo.isBlank()) return@forEach
            remoteNumbers += qNo
            if (quotationDao.getQuotationByNumberSync(qNo) != null) return@forEach

            val dateMillis = parseFlexibleDate(row.getString("quotation_date"))
            val validityMillis = row.getString("validity_date").takeIf { it.isNotBlank() }
                ?.let { parseFlexibleDate(it) }
                ?: (dateMillis + 7L * 24L * 60L * 60L * 1000L)
            val taxMode = row.getString("tax_mode")
            val isInterState = taxMode.contains("IGST", ignoreCase = true) ||
                taxMode.contains("Inter", ignoreCase = true)
            val gstTotal = row.getDouble("gst", 0.0)
            val status = runCatching {
                QuotationStatus.valueOf(row.getString("status", "PENDING").uppercase(Locale.US))
            }.getOrDefault(QuotationStatus.PENDING)

            val quotation = Quotation(
                quotationNumber = qNo,
                date = dateMillis,
                validityDate = validityMillis,
                customerName = row.getString("customer", "Enquiry Customer").ifBlank { "Enquiry Customer" },
                customerMobile = row.getString("customer_phone"),
                customerAddress = row.getString("customer_address"),
                customerGstin = row.getString("customer_gstin"),
                stateType = if (isInterState) StateType.INTER_STATE else StateType.INTRA_STATE,
                subTotal = row.getDouble("subtotal", 0.0),
                totalDiscount = row.getDouble("discount_amount", 0.0),
                cgstAmount = if (isInterState) 0.0 else gstTotal / 2.0,
                sgstAmount = if (isInterState) 0.0 else gstTotal / 2.0,
                igstAmount = if (isInterState) gstTotal else 0.0,
                grandTotal = row.getDouble("total", 0.0),
                status = status,
                termsAndConditions = row.getString("terms")
            )
            val insertedId = quotationDao.insertQuotation(quotation)
            val parsedItems = parseNeonQuotationItems(
                itemsJson = row.getString("items", "[]"),
                quotationId = insertedId,
                isInterState = isInterState
            )
            if (parsedItems.isNotEmpty()) {
                quotationItemDao.insertItems(parsedItems)
            }
        }

        val localQuotations = quotationDao.getAllQuotationsWithItemsSync()
        val toPush = localQuotations
            .filter { it.quotation.quotationNumber !in remoteNumbers }
            .map { buildQuotationUpsertStatement(it.quotation, it.items) }
        if (toPush.isNotEmpty()) {
            toPush.chunked(25).forEach { client.executeTransaction(connUrl, it) }
        }
        return quotationDao.getAllQuotationsWithItemsSync().size
    }

    private suspend fun syncExpensesInternal(connUrl: String): Int {
        val remoteRes = client.executeQuery(
            connUrl,
            sql = "SELECT expense_date, category, description, amount, payment_mode, notes FROM expenses ORDER BY id DESC LIMIT 200"
        )
        val localExpenses = expenseDao.getAllExpensesSync()
        val localFingerprints = localExpenses.map {
            expenseFingerprint(formatDateDdMmYyyy(it.date), it.category, it.title, it.amount)
        }.toMutableSet()
        val remoteFingerprints = mutableSetOf<String>()

        remoteRes.rows.forEach { row ->
            val dateStr = row.getString("expense_date")
            val category = row.getString("category", "General").ifBlank { "General" }
            val desc = row.getString("description").ifBlank { category }
            val amount = row.getDouble("amount", 0.0)
            val mode = row.getString("payment_mode", "Cash").ifBlank { "Cash" }
            val notes = row.getString("notes")
            val fp = expenseFingerprint(dateStr, category, desc, amount)
            remoteFingerprints += fp
            if (fp !in localFingerprints) {
                expenseDao.insert(
                    Expense(
                        title = desc,
                        category = category,
                        amount = amount,
                        date = parseFlexibleDate(dateStr),
                        paymentMethod = mode,
                        notes = notes
                    )
                )
                localFingerprints += fp
            }
        }

        val toPush = localExpenses
            .filter {
                expenseFingerprint(formatDateDdMmYyyy(it.date), it.category, it.title, it.amount) !in remoteFingerprints
            }
            .map { exp ->
                NeonStatement(
                    sql = """
                        INSERT INTO expenses (expense_date, category, description, amount, payment_mode, notes)
                        VALUES ($1, $2, $3, $4, $5, $6)
                    """.trimIndent(),
                    params = listOf(
                        formatDateDdMmYyyy(exp.date),
                        exp.category.ifBlank { "General" },
                        exp.title,
                        exp.amount,
                        exp.paymentMethod.ifBlank { "Cash" },
                        exp.notes
                    )
                )
            }
        if (toPush.isNotEmpty()) {
            toPush.chunked(40).forEach { client.executeTransaction(connUrl, it) }
        }
        return expenseDao.getAllExpensesSync().size
    }

    // --- SQL statement builders & helpers ---

    private fun buildProductUpsertStatement(product: Product): NeonStatement {
        return NeonStatement(
            sql = """
                INSERT INTO products (name, last_rate, updated_at)
                VALUES ($1, $2, CURRENT_TIMESTAMP)
                ON CONFLICT (name) DO UPDATE SET
                    last_rate = EXCLUDED.last_rate,
                    updated_at = CURRENT_TIMESTAMP
            """.trimIndent(),
            params = listOf(product.name.trim(), product.sellingPrice)
        )
    }

    private fun buildInventoryUpsertStatement(product: Product): NeonStatement {
        return NeonStatement(
            sql = """
                INSERT INTO inventory (product_name, stock_qty, reorder_level, unit, unit_cost, updated_at)
                VALUES ($1, $2, $3, $4, $5, CURRENT_TIMESTAMP)
                ON CONFLICT (product_name) DO UPDATE SET
                    stock_qty = EXCLUDED.stock_qty,
                    reorder_level = EXCLUDED.reorder_level,
                    unit = EXCLUDED.unit,
                    unit_cost = EXCLUDED.unit_cost,
                    updated_at = CURRENT_TIMESTAMP
            """.trimIndent(),
            params = listOf(
                product.name.trim(),
                product.currentStock,
                product.lowStockThreshold,
                product.unit.ifBlank { "pcs" },
                product.purchasePrice
            )
        )
    }

    private fun buildInvoiceUpsertStatement(invoice: Invoice, items: List<InvoiceItem>): NeonStatement {
        val gstTotal = invoice.cgstAmount + invoice.sgstAmount + invoice.igstAmount
        val billType = if (gstTotal > 0.0) "GST Invoice" else "Non-GST Invoice"
        val taxMode = if (invoice.stateType == StateType.INTER_STATE) {
            "Inter-state (IGST)"
        } else {
            "Intra-state (CGST + SGST)"
        }
        val avgTaxRate = items.firstOrNull()?.gstRate ?: if (gstTotal > 0.0) 18.0 else 0.0
        val discountPct = if (invoice.subTotal > 0.0) {
            (invoice.totalDiscount / invoice.subTotal) * 100.0
        } else {
            0.0
        }

        val itemsArray = JSONArray()
        items.forEach { item ->
            val lineAmount = item.quantity * item.rate
            itemsArray.put(
                JSONObject().apply {
                    put("description", item.productName)
                    put("qty", item.quantity)
                    put("rate", item.rate)
                    put("amount", lineAmount)
                }
            )
        }

        return NeonStatement(
            sql = """
                INSERT INTO invoices (
                    invoice_no, invoice_date, customer, customer_address, customer_phone,
                    customer_gstin, bill_type, payment_mode, subtotal, gst, total, notes,
                    items, tax_rate, tax_mode, discount_pct, discount_amount, updated_at
                )
                VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11, $12, $13, $14, $15, $16, $17, CURRENT_TIMESTAMP)
                ON CONFLICT (invoice_no) DO UPDATE SET
                    invoice_date = EXCLUDED.invoice_date,
                    customer = EXCLUDED.customer,
                    customer_address = EXCLUDED.customer_address,
                    customer_phone = EXCLUDED.customer_phone,
                    customer_gstin = EXCLUDED.customer_gstin,
                    bill_type = EXCLUDED.bill_type,
                    payment_mode = EXCLUDED.payment_mode,
                    subtotal = EXCLUDED.subtotal,
                    gst = EXCLUDED.gst,
                    total = EXCLUDED.total,
                    notes = EXCLUDED.notes,
                    items = EXCLUDED.items,
                    tax_rate = EXCLUDED.tax_rate,
                    tax_mode = EXCLUDED.tax_mode,
                    discount_pct = EXCLUDED.discount_pct,
                    discount_amount = EXCLUDED.discount_amount,
                    updated_at = CURRENT_TIMESTAMP
            """.trimIndent(),
            params = listOf(
                invoice.invoiceNumber,
                formatDateDdMmYyyy(invoice.date),
                invoice.customerName,
                invoice.customerAddress,
                invoice.customerMobile,
                invoice.customerGstin,
                billType,
                invoice.paymentMode.ifBlank { "Cash" },
                invoice.subTotal,
                gstTotal,
                invoice.grandTotal,
                invoice.notes,
                itemsArray.toString(),
                avgTaxRate,
                taxMode,
                discountPct,
                invoice.totalDiscount
            )
        )
    }

    private fun parseNeonInvoiceItems(
        itemsJson: String,
        invoiceId: Long,
        taxRate: Double,
        isInterState: Boolean
    ): List<InvoiceItem> {
        return try {
            val arr = JSONArray(itemsJson.ifBlank { "[]" })
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val desc = obj.optString("description")
                        .ifBlank { obj.optString("name", "Item ${i + 1}") }
                    val qty = obj.optDouble("qty", obj.optDouble("quantity", 1.0))
                    val rate = obj.optDouble("rate", obj.optDouble("price", 0.0))
                    val taxable = obj.optDouble("amount", qty * rate)
                    val itemTax = taxable * (taxRate / 100.0)
                    add(
                        InvoiceItem(
                            invoiceId = invoiceId,
                            productName = desc,
                            quantity = qty,
                            rate = rate,
                            gstRate = taxRate,
                            cgstAmount = if (isInterState) 0.0 else itemTax / 2.0,
                            sgstAmount = if (isInterState) 0.0 else itemTax / 2.0,
                            igstAmount = if (isInterState) itemTax else 0.0,
                            totalAmount = taxable + itemTax
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun buildQuotationUpsertStatement(
        quotation: Quotation,
        items: List<QuotationItem>
    ): NeonStatement {
        val gstTotal = quotation.cgstAmount + quotation.sgstAmount + quotation.igstAmount
        val taxMode = if (quotation.stateType == StateType.INTER_STATE) {
            "Inter-state (IGST)"
        } else {
            "Intra-state (CGST + SGST)"
        }
        val itemsArray = JSONArray()
        items.forEach { item ->
            itemsArray.put(
                JSONObject().apply {
                    put("description", item.productName)
                    put("hsn", item.hsnCode)
                    put("qty", item.quantity)
                    put("rate", item.rate)
                    put("gstRate", item.gstRate)
                    put("discount", item.discountAmount)
                    put("amount", item.quantity * item.rate)
                }
            )
        }
        return NeonStatement(
            sql = """
                INSERT INTO quotations (
                    quotation_no, quotation_date, validity_date, customer, customer_phone,
                    customer_address, customer_gstin, tax_mode, subtotal, discount_amount,
                    gst, total, status, terms, items, updated_at
                )
                VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11, $12, $13, $14, $15, CURRENT_TIMESTAMP)
                ON CONFLICT (quotation_no) DO UPDATE SET
                    quotation_date = EXCLUDED.quotation_date,
                    validity_date = EXCLUDED.validity_date,
                    customer = EXCLUDED.customer,
                    customer_phone = EXCLUDED.customer_phone,
                    customer_address = EXCLUDED.customer_address,
                    customer_gstin = EXCLUDED.customer_gstin,
                    tax_mode = EXCLUDED.tax_mode,
                    subtotal = EXCLUDED.subtotal,
                    discount_amount = EXCLUDED.discount_amount,
                    gst = EXCLUDED.gst,
                    total = EXCLUDED.total,
                    status = EXCLUDED.status,
                    terms = EXCLUDED.terms,
                    items = EXCLUDED.items,
                    updated_at = CURRENT_TIMESTAMP
            """.trimIndent(),
            params = listOf(
                quotation.quotationNumber,
                formatDateDdMmYyyy(quotation.date),
                formatDateDdMmYyyy(quotation.validityDate),
                quotation.customerName,
                quotation.customerMobile,
                quotation.customerAddress,
                quotation.customerGstin,
                taxMode,
                quotation.subTotal,
                quotation.totalDiscount,
                gstTotal,
                quotation.grandTotal,
                quotation.status.name,
                quotation.termsAndConditions,
                itemsArray.toString()
            )
        )
    }

    private fun parseNeonQuotationItems(
        itemsJson: String,
        quotationId: Long,
        isInterState: Boolean
    ): List<QuotationItem> {
        return try {
            val arr = JSONArray(itemsJson.ifBlank { "[]" })
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val desc = obj.optString("description")
                        .ifBlank { obj.optString("name", "Item ${i + 1}") }
                    val hsn = obj.optString("hsn", "")
                    val qty = obj.optDouble("qty", obj.optDouble("quantity", 1.0))
                    val rate = obj.optDouble("rate", obj.optDouble("price", 0.0))
                    val disc = obj.optDouble("discount", 0.0)
                    val gstRate = obj.optDouble("gstRate", 18.0)
                    val taxable = (qty * rate - disc).coerceAtLeast(0.0)
                    val tax = taxable * (gstRate / 100.0)
                    add(
                        QuotationItem(
                            quotationId = quotationId,
                            productName = desc,
                            hsnCode = hsn,
                            quantity = qty,
                            rate = rate,
                            discountAmount = disc,
                            gstRate = gstRate,
                            cgstAmount = if (isInterState) 0.0 else tax / 2.0,
                            sgstAmount = if (isInterState) 0.0 else tax / 2.0,
                            igstAmount = if (isInterState) tax else 0.0,
                            totalAmount = taxable + tax
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun markPushSucceeded(message: String) {
        configStore.recordSyncSuccess(message)
        val refreshed = configStore.load()
        _config.value = refreshed
        _syncState.value = CloudSyncState(
            enabled = refreshed.enabled,
            isSyncing = false,
            isConnected = true,
            lastSyncedAt = refreshed.lastSyncedAt,
            statusText = message,
            lastError = null
        )
    }

    private fun recordPushError(err: Throwable) {
        hasPendingLocalChanges.set(true)
        _syncState.value = _syncState.value.copy(
            isSyncing = false,
            isConnected = false,
            statusText = "Saved locally (will auto-sync)",
            lastError = err.localizedMessage ?: "Cloud sync error"
        )
    }

    private fun normalizeKey(name: String): String = name.trim().lowercase(Locale.US)

    private fun buildCustomerPhoneKey(phone: String, name: String): String {
        val digits = phone.filter { it.isDigit() }
        return if (digits.isNotBlank()) digits else "name:${normalizeKey(name)}"
    }

    private fun expenseFingerprint(dateStr: String, category: String, desc: String, amount: Double): String {
        val rounded = String.format(Locale.US, "%.2f", abs(amount))
        return "${dateStr.trim()}|${normalizeKey(category)}|${normalizeKey(desc)}|$rounded"
    }

    private fun formatDateDdMmYyyy(millis: Long): String {
        return SimpleDateFormat("dd-MM-yyyy", Locale.US).format(Date(millis))
    }

    private fun parseFlexibleDate(raw: String): Long {
        val clean = raw.trim()
        if (clean.isBlank()) return System.currentTimeMillis()
        val formats = listOf("dd-MM-yyyy", "yyyy-MM-dd", "dd/MM/yyyy", "dd-MM-yyyy HH:mm:ss")
        for (pattern in formats) {
            try {
                val parsed = SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }.parse(clean)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
                // try next pattern
            }
        }
        return System.currentTimeMillis()
    }

    private fun formatQty(qty: Double): String {
        return if (qty % 1.0 == 0.0) qty.toInt().toString() else String.format(Locale.US, "%.2f", qty)
    }
}

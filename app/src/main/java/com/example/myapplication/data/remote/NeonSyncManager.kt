package com.example.myapplication.data.remote

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Base64
import com.example.myapplication.data.database.AppDatabase
import com.example.myapplication.data.entity.CompanySettings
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
import java.io.File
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
    private val hasPendingSettingsPush = AtomicBoolean(false)
    private val tombstoneTriggersEnsured = AtomicBoolean(false)
    private val lastAutoSyncAttemptMs = AtomicLong(0L)
    private val networkCallbackRegistered = AtomicBoolean(false)

    private val _config = MutableStateFlow(configStore.load())
    val config: StateFlow<NeonServerConfig> = _config.asStateFlow()

    private val _syncState = MutableStateFlow(
        initialStateFrom(_config.value)
    )
    val syncState: StateFlow<CloudSyncState> = _syncState.asStateFlow()

    private val settingsDao = database.companySettingsDao()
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
        val shouldForce = forceIfPending && (hasPendingLocalChanges.get() || configStore.hasPendingCloudOperations())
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
                ensureDeletedRecordsTable(connUrl)
                flushPendingDeletesAndClearsInternal(connUrl)
                val tombstones = fetchRemoteTombstonesInternal(connUrl)

                syncCompanySettingsInternal(connUrl)
                val stockSummary = syncProductsAndStockInternal(connUrl, tombstones[ENTITY_PRODUCT].orEmpty())
                val customerCount = syncCustomersInternal(connUrl, tombstones[ENTITY_CUSTOMER].orEmpty())
                val supplierCount = syncSuppliersInternal(connUrl, tombstones[ENTITY_SUPPLIER].orEmpty())
                val invoiceCount = syncInvoicesInternal(connUrl, tombstones[ENTITY_INVOICE].orEmpty())
                val quotationCount = syncQuotationsInternal(connUrl, tombstones[ENTITY_QUOTATION].orEmpty())
                val expenseCount = syncExpensesInternal(connUrl, tombstones[ENTITY_EXPENSE].orEmpty())

                hasPendingLocalChanges.set(configStore.hasPendingCloudOperations())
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
                ensureDeletedRecordsTable(connUrl)
                flushPendingDeletesAndClearsInternal(connUrl)
                val tombstones = fetchRemoteTombstonesInternal(connUrl)
                val stockSummary = syncProductsAndStockInternal(connUrl, tombstones[ENTITY_PRODUCT].orEmpty())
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

    suspend fun pushCompanySettings(settings: CompanySettings): Result<Unit> = withContext(Dispatchers.IO) {
        val connUrl = activeConnectionUrl()
        if (connUrl == null) {
            hasPendingSettingsPush.set(true)
            return@withContext Result.success(Unit)
        }
        runCatching {
            ensureCompanySettingsTable(connUrl)
            val stmt = buildCompanySettingsUpsertStatement(
                settings = settings,
                upiQrBase64 = encodeFileToBase64(settings.upiQrPath)
            )
            client.executeQuery(connUrl, stmt.sql, stmt.params)
            hasPendingSettingsPush.set(false)
            markPushSucceeded("Settings & UPI QR synced to Neon")
        }.onFailure { err ->
            hasPendingSettingsPush.set(true)
            recordPushError(err)
        }
    }

    suspend fun pushProductAndStock(product: Product): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanName = product.name.trim()
        if (cleanName.isEmpty()) return@withContext Result.success(Unit)
        val recordKey = normalizeKey(cleanName)
        configStore.enqueueTombstoneClear(ENTITY_PRODUCT, recordKey)

        val connUrl = activeConnectionUrl() ?: run {
            hasPendingLocalChanges.set(true)
            return@withContext Result.success(Unit)
        }
        syncMutex.withLock {
            runCatching {
                ensureDeletedRecordsTable(connUrl)
                ensureProductsBarcodeColumn(connUrl)
                client.executeTransaction(
                    connUrl,
                    listOf(
                        buildTombstoneDeleteStatement(ENTITY_PRODUCT, recordKey),
                        buildProductUpsertStatement(product),
                        buildInventoryUpsertStatement(product)
                    )
                )
                configStore.removeTombstoneClear(ENTITY_PRODUCT, recordKey)
                markPushSucceeded("Stock synced: $cleanName (${formatQty(product.currentStock)} ${product.unit})")
            }.onFailure { recordPushError(it) }
        }
    }

    suspend fun deleteProductAndStock(productName: String): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanName = productName.trim()
        if (cleanName.isEmpty()) return@withContext Result.success(Unit)
        val recordKey = normalizeKey(cleanName)
        val pending = PendingCloudDelete(
            entityType = ENTITY_PRODUCT,
            recordKey = recordKey,
            payloadJson = JSONObject().put("name", cleanName).toString()
        )
        configStore.enqueuePendingDelete(pending)
        hasPendingLocalChanges.set(true)

        val connUrl = activeConnectionUrl() ?: return@withContext Result.success(Unit)
        syncMutex.withLock {
            runCatching {
                ensureDeletedRecordsTable(connUrl)
                client.executeTransaction(connUrl, buildRemoteDeleteStatements(pending))
                configStore.removePendingDelete(ENTITY_PRODUCT, recordKey)
                markPushSucceeded("Removed $cleanName from cloud & synced devices")
            }.onFailure { recordPushError(it) }
        }
    }

    suspend fun pushCustomer(customer: Customer): Result<Unit> = withContext(Dispatchers.IO) {
        val phoneKey = buildCustomerPhoneKey(customer.mobile, customer.name)
        configStore.enqueueTombstoneClear(ENTITY_CUSTOMER, phoneKey)

        val connUrl = activeConnectionUrl() ?: run {
            hasPendingLocalChanges.set(true)
            return@withContext Result.success(Unit)
        }
        syncMutex.withLock {
            runCatching {
                ensureDeletedRecordsTable(connUrl)
                client.executeTransaction(
                    connUrl,
                    listOf(
                        buildTombstoneDeleteStatement(ENTITY_CUSTOMER, phoneKey),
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
                                phoneKey,
                                customer.mobile.trim(),
                                customer.name.trim(),
                                customer.address.trim(),
                                customer.gstin.trim()
                            )
                        )
                    )
                )
                configStore.removeTombstoneClear(ENTITY_CUSTOMER, phoneKey)
                markPushSucceeded("Customer synced: ${customer.name}")
            }.onFailure { recordPushError(it) }
        }
    }

    suspend fun deleteCustomer(customer: Customer): Result<Unit> = withContext(Dispatchers.IO) {
        val phoneKey = buildCustomerPhoneKey(customer.mobile, customer.name)
        if (phoneKey.isBlank()) return@withContext Result.success(Unit)
        val pending = PendingCloudDelete(
            entityType = ENTITY_CUSTOMER,
            recordKey = phoneKey,
            payloadJson = JSONObject()
                .put("name", customer.name.trim())
                .put("phone", customer.mobile.trim())
                .toString()
        )
        configStore.enqueuePendingDelete(pending)
        hasPendingLocalChanges.set(true)

        val connUrl = activeConnectionUrl() ?: return@withContext Result.success(Unit)
        syncMutex.withLock {
            runCatching {
                ensureDeletedRecordsTable(connUrl)
                client.executeTransaction(connUrl, buildRemoteDeleteStatements(pending))
                configStore.removePendingDelete(ENTITY_CUSTOMER, phoneKey)
                markPushSucceeded("Removed customer ${customer.name} from cloud & synced devices")
            }.onFailure { recordPushError(it) }
        }
    }

    suspend fun pushSupplier(supplier: Supplier): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanName = supplier.name.trim()
        if (cleanName.isEmpty()) return@withContext Result.success(Unit)
        val recordKey = normalizeKey(cleanName)
        configStore.enqueueTombstoneClear(ENTITY_SUPPLIER, recordKey)

        val connUrl = activeConnectionUrl() ?: run {
            hasPendingLocalChanges.set(true)
            return@withContext Result.success(Unit)
        }
        syncMutex.withLock {
            runCatching {
                ensureDeletedRecordsTable(connUrl)
                client.executeTransaction(
                    connUrl,
                    listOf(
                        buildTombstoneDeleteStatement(ENTITY_SUPPLIER, recordKey),
                        NeonStatement(
                            sql = """
                                INSERT INTO suppliers (name, phone, gstin, address, notes)
                                VALUES ($1, $2, $3, $4, '')
                                ON CONFLICT (name) DO UPDATE SET
                                    phone = EXCLUDED.phone,
                                    gstin = EXCLUDED.gstin,
                                    address = EXCLUDED.address
                            """.trimIndent(),
                            params = listOf(
                                cleanName,
                                supplier.mobile.trim(),
                                supplier.gstin.trim(),
                                supplier.address.trim()
                            )
                        )
                    )
                )
                configStore.removeTombstoneClear(ENTITY_SUPPLIER, recordKey)
                markPushSucceeded("Supplier synced: $cleanName")
            }.onFailure { recordPushError(it) }
        }
    }

    suspend fun deleteSupplier(supplierName: String): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanName = supplierName.trim()
        if (cleanName.isEmpty()) return@withContext Result.success(Unit)
        val recordKey = normalizeKey(cleanName)
        val pending = PendingCloudDelete(
            entityType = ENTITY_SUPPLIER,
            recordKey = recordKey,
            payloadJson = JSONObject().put("name", cleanName).toString()
        )
        configStore.enqueuePendingDelete(pending)
        hasPendingLocalChanges.set(true)

        val connUrl = activeConnectionUrl() ?: return@withContext Result.success(Unit)
        syncMutex.withLock {
            runCatching {
                ensureDeletedRecordsTable(connUrl)
                client.executeTransaction(connUrl, buildRemoteDeleteStatements(pending))
                configStore.removePendingDelete(ENTITY_SUPPLIER, recordKey)
                markPushSucceeded("Removed supplier $cleanName from cloud & synced devices")
            }.onFailure { recordPushError(it) }
        }
    }

    suspend fun pushInvoiceAndUpdatedStock(
        invoice: Invoice,
        items: List<InvoiceItem>,
        updatedProducts: List<Product>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val invKey = normalizeKey(invoice.invoiceNumber)
        val clears = mutableListOf<Pair<String, String>>()
        if (invKey.isNotBlank()) {
            clears += ENTITY_INVOICE to invKey
            configStore.enqueueTombstoneClear(ENTITY_INVOICE, invKey)
        }
        val includeCustomer = invoice.customerName.isNotBlank() &&
            !invoice.customerName.equals("Walk-in Customer", ignoreCase = true)
        val customerPhoneKey = if (includeCustomer) {
            buildCustomerPhoneKey(invoice.customerMobile, invoice.customerName)
        } else ""
        if (includeCustomer && customerPhoneKey.isNotBlank()) {
            clears += ENTITY_CUSTOMER to customerPhoneKey
            configStore.enqueueTombstoneClear(ENTITY_CUSTOMER, customerPhoneKey)
        }
        updatedProducts.forEach { prod ->
            val pKey = normalizeKey(prod.name)
            if (pKey.isNotBlank()) {
                clears += ENTITY_PRODUCT to pKey
                configStore.enqueueTombstoneClear(ENTITY_PRODUCT, pKey)
            }
        }

        val connUrl = activeConnectionUrl() ?: run {
            hasPendingLocalChanges.set(true)
            return@withContext Result.success(Unit)
        }
        syncMutex.withLock {
            runCatching {
                ensureDeletedRecordsTable(connUrl)
                ensureProductsBarcodeColumn(connUrl)
                val statements = mutableListOf<NeonStatement>()
                clears.forEach { (type, key) ->
                    statements += buildTombstoneDeleteStatement(type, key)
                }
                statements += buildInvoiceUpsertStatement(invoice, items)

                if (includeCustomer) {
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
                            customerPhoneKey,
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
                clears.forEach { (type, key) -> configStore.removeTombstoneClear(type, key) }
                markPushSucceeded("Bill ${invoice.invoiceNumber} & stock synced to Neon")
            }.onFailure { recordPushError(it) }
        }
    }

    suspend fun deleteInvoice(
        invoice: Invoice,
        restoredProducts: List<Product> = emptyList()
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val invNo = invoice.invoiceNumber.trim()
        if (invNo.isEmpty()) return@withContext Result.success(Unit)
        val recordKey = normalizeKey(invNo)
        val pending = PendingCloudDelete(
            entityType = ENTITY_INVOICE,
            recordKey = recordKey,
            payloadJson = JSONObject().put("invoice_no", invNo).toString()
        )
        configStore.enqueuePendingDelete(pending)
        hasPendingLocalChanges.set(true)

        val connUrl = activeConnectionUrl() ?: return@withContext Result.success(Unit)
        syncMutex.withLock {
            runCatching {
                ensureDeletedRecordsTable(connUrl)
                ensureProductsBarcodeColumn(connUrl)
                val statements = mutableListOf<NeonStatement>()
                statements += buildRemoteDeleteStatements(pending)
                restoredProducts.forEach { prod ->
                    val pKey = normalizeKey(prod.name)
                    if (pKey.isNotBlank()) {
                        statements += buildTombstoneDeleteStatement(ENTITY_PRODUCT, pKey)
                    }
                    statements += buildProductUpsertStatement(prod)
                    statements += buildInventoryUpsertStatement(prod)
                }
                client.executeTransaction(connUrl, statements)
                configStore.removePendingDelete(ENTITY_INVOICE, recordKey)
                markPushSucceeded("Deleted bill $invNo from cloud & synced devices")
            }.onFailure { recordPushError(it) }
        }
    }

    suspend fun pushProductsBatch(products: List<Product>, reason: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            if (products.isEmpty()) return@withContext Result.success(Unit)
            val keys = products.mapNotNull { normalizeKey(it.name).takeIf(String::isNotBlank) }
            keys.forEach { configStore.enqueueTombstoneClear(ENTITY_PRODUCT, it) }

            val connUrl = activeConnectionUrl() ?: run {
                hasPendingLocalChanges.set(true)
                return@withContext Result.success(Unit)
            }
            syncMutex.withLock {
                runCatching {
                    ensureDeletedRecordsTable(connUrl)
                    ensureProductsBarcodeColumn(connUrl)
                    val statements = buildList {
                        keys.forEach { add(buildTombstoneDeleteStatement(ENTITY_PRODUCT, it)) }
                        products.forEach { prod ->
                            add(buildProductUpsertStatement(prod))
                            add(buildInventoryUpsertStatement(prod))
                        }
                    }
                    client.executeTransaction(connUrl, statements)
                    keys.forEach { configStore.removeTombstoneClear(ENTITY_PRODUCT, it) }
                    markPushSucceeded(reason)
                }.onFailure { recordPushError(it) }
            }
        }

    suspend fun pushPurchaseAndUpdatedStock(
        purchase: PurchaseInvoice,
        items: List<PurchaseItem>,
        updatedProducts: List<Product>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val productKeys = updatedProducts.mapNotNull { normalizeKey(it.name).takeIf(String::isNotBlank) }
        productKeys.forEach { configStore.enqueueTombstoneClear(ENTITY_PRODUCT, it) }

        val connUrl = activeConnectionUrl() ?: run {
            hasPendingLocalChanges.set(true)
            return@withContext Result.success(Unit)
        }
        syncMutex.withLock {
            runCatching {
                ensureDeletedRecordsTable(connUrl)
                ensureProductsBarcodeColumn(connUrl)
                val dateStr = formatDateDdMmYyyy(purchase.invoiceDate)
                val statements = mutableListOf<NeonStatement>()
                productKeys.forEach { statements += buildTombstoneDeleteStatement(ENTITY_PRODUCT, it) }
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
                    productKeys.forEach { configStore.removeTombstoneClear(ENTITY_PRODUCT, it) }
                    markPushSucceeded("Purchase ${purchase.purchaseNumber} & stock synced")
                }
            }.onFailure { recordPushError(it) }
        }
    }

    suspend fun pushExpense(expense: Expense): Result<Unit> = withContext(Dispatchers.IO) {
        val dateStr = formatDateDdMmYyyy(expense.date)
        val cleanCategory = expense.category.trim().ifBlank { "General" }
        val cleanTitle = expense.title.trim()
        val fp = expenseFingerprint(dateStr, cleanCategory, cleanTitle, expense.amount)
        configStore.enqueueTombstoneClear(ENTITY_EXPENSE, fp)

        val connUrl = activeConnectionUrl() ?: run {
            hasPendingLocalChanges.set(true)
            return@withContext Result.success(Unit)
        }
        syncMutex.withLock {
            runCatching {
                ensureDeletedRecordsTable(connUrl)
                client.executeTransaction(
                    connUrl,
                    listOf(
                        buildTombstoneDeleteStatement(ENTITY_EXPENSE, fp),
                        NeonStatement(
                            sql = """
                                INSERT INTO expenses (expense_date, category, description, amount, payment_mode, notes)
                                VALUES ($1, $2, $3, $4, $5, $6)
                            """.trimIndent(),
                            params = listOf(
                                dateStr,
                                cleanCategory,
                                cleanTitle,
                                expense.amount,
                                expense.paymentMethod.trim().ifBlank { "Cash" },
                                expense.notes.trim()
                            )
                        )
                    )
                )
                configStore.removeTombstoneClear(ENTITY_EXPENSE, fp)
                markPushSucceeded("Expense synced to Neon")
            }.onFailure { recordPushError(it) }
        }
    }

    suspend fun deleteExpense(expense: Expense): Result<Unit> = withContext(Dispatchers.IO) {
        val dateStr = formatDateDdMmYyyy(expense.date)
        val cleanCategory = expense.category.trim().ifBlank { "General" }
        val cleanTitle = expense.title.trim()
        val fp = expenseFingerprint(dateStr, cleanCategory, cleanTitle, expense.amount)
        val pending = PendingCloudDelete(
            entityType = ENTITY_EXPENSE,
            recordKey = fp,
            payloadJson = JSONObject()
                .put("dateStr", dateStr)
                .put("category", cleanCategory)
                .put("title", cleanTitle)
                .put("amount", expense.amount)
                .toString()
        )
        configStore.enqueuePendingDelete(pending)
        hasPendingLocalChanges.set(true)

        val connUrl = activeConnectionUrl() ?: return@withContext Result.success(Unit)
        syncMutex.withLock {
            runCatching {
                ensureDeletedRecordsTable(connUrl)
                client.executeTransaction(connUrl, buildRemoteDeleteStatements(pending))
                configStore.removePendingDelete(ENTITY_EXPENSE, fp)
                markPushSucceeded("Removed expense from cloud & synced devices")
            }.onFailure { recordPushError(it) }
        }
    }

    suspend fun pushInvoiceCancelled(invoice: Invoice, restoredProducts: List<Product>): Result<Unit> =
        withContext(Dispatchers.IO) {
            val connUrl = activeConnectionUrl() ?: run {
                hasPendingLocalChanges.set(true)
                return@withContext Result.success(Unit)
            }
            syncMutex.withLock {
                runCatching {
                    ensureProductsBarcodeColumn(connUrl)
                    val statements = mutableListOf<NeonStatement>()
                    val cancelledNotes = if (invoice.notes.contains("[CANCELLED]", ignoreCase = true)) {
                        invoice.notes
                    } else {
                        "[CANCELLED] ${invoice.notes}".trim()
                    }
                    statements += NeonStatement(
                        sql = "UPDATE invoices SET notes = $1, updated_at = CURRENT_TIMESTAMP WHERE LOWER(TRIM(invoice_no)) = LOWER(TRIM($2))",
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
        }

    suspend fun pushQuotation(
        quotation: Quotation,
        items: List<QuotationItem>,
        syncedProducts: List<Product> = emptyList()
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val quoKey = normalizeKey(quotation.quotationNumber)
        val clears = mutableListOf<Pair<String, String>>()
        if (quoKey.isNotBlank()) {
            clears += ENTITY_QUOTATION to quoKey
            configStore.enqueueTombstoneClear(ENTITY_QUOTATION, quoKey)
        }
        val includeCustomer = quotation.customerName.isNotBlank() &&
            !quotation.customerName.equals("Enquiry Customer", ignoreCase = true) &&
            !quotation.customerName.equals("Walk-in Customer", ignoreCase = true)
        val customerPhoneKey = if (includeCustomer) {
            buildCustomerPhoneKey(quotation.customerMobile, quotation.customerName)
        } else ""
        if (includeCustomer && customerPhoneKey.isNotBlank()) {
            clears += ENTITY_CUSTOMER to customerPhoneKey
            configStore.enqueueTombstoneClear(ENTITY_CUSTOMER, customerPhoneKey)
        }
        syncedProducts.forEach { prod ->
            val pKey = normalizeKey(prod.name)
            if (pKey.isNotBlank()) {
                clears += ENTITY_PRODUCT to pKey
                configStore.enqueueTombstoneClear(ENTITY_PRODUCT, pKey)
            }
        }

        val connUrl = activeConnectionUrl() ?: run {
            hasPendingLocalChanges.set(true)
            return@withContext Result.success(Unit)
        }
        syncMutex.withLock {
            runCatching {
                ensureDeletedRecordsTable(connUrl)
                ensureQuotationsTable(connUrl)
                ensureProductsBarcodeColumn(connUrl)
                val statements = mutableListOf<NeonStatement>()
                clears.forEach { (type, key) -> statements += buildTombstoneDeleteStatement(type, key) }
                statements += buildQuotationUpsertStatement(quotation, items)

                if (includeCustomer) {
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
                            customerPhoneKey,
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
                clears.forEach { (type, key) -> configStore.removeTombstoneClear(type, key) }
                markPushSucceeded("Quotation ${quotation.quotationNumber} synced to Neon")
            }.onFailure { recordPushError(it) }
        }
    }

    suspend fun pushQuotationStatus(quotationNumber: String, status: QuotationStatus): Result<Unit> =
        withContext(Dispatchers.IO) {
            val connUrl = activeConnectionUrl() ?: run {
                hasPendingLocalChanges.set(true)
                return@withContext Result.success(Unit)
            }
            syncMutex.withLock {
                runCatching {
                    ensureQuotationsTable(connUrl)
                    client.executeQuery(
                        connUrl,
                        sql = "UPDATE quotations SET status = $1, updated_at = CURRENT_TIMESTAMP WHERE LOWER(TRIM(quotation_no)) = LOWER(TRIM($2))",
                        params = listOf(status.name, quotationNumber)
                    )
                    markPushSucceeded("Quotation $quotationNumber status synced")
                }.onFailure { recordPushError(it) }
            }
        }

    suspend fun deleteQuotation(quotationNumber: String): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanNo = quotationNumber.trim()
        if (cleanNo.isEmpty()) return@withContext Result.success(Unit)
        val recordKey = normalizeKey(cleanNo)
        val pending = PendingCloudDelete(
            entityType = ENTITY_QUOTATION,
            recordKey = recordKey,
            payloadJson = JSONObject().put("quotation_no", cleanNo).toString()
        )
        configStore.enqueuePendingDelete(pending)
        hasPendingLocalChanges.set(true)

        val connUrl = activeConnectionUrl() ?: return@withContext Result.success(Unit)
        syncMutex.withLock {
            runCatching {
                ensureDeletedRecordsTable(connUrl)
                ensureQuotationsTable(connUrl)
                client.executeTransaction(connUrl, buildRemoteDeleteStatements(pending))
                configStore.removePendingDelete(ENTITY_QUOTATION, recordKey)
                markPushSucceeded("Removed quotation $cleanNo from cloud & synced devices")
            }.onFailure { recordPushError(it) }
        }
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

    // --- Internal two-way sync routines & cross-device tombstone helpers ---

    private suspend fun ensureDeletedRecordsTable(connUrl: String) {
        if (tombstoneTriggersEnsured.get()) return
        ensureQuotationsTable(connUrl)

        val statements = mutableListOf(
            NeonStatement(
                sql = """
                    CREATE TABLE IF NOT EXISTS deleted_records (
                        entity_type TEXT NOT NULL,
                        record_key TEXT NOT NULL,
                        deleted_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                        PRIMARY KEY (entity_type, record_key)
                    )
                """.trimIndent()
            ),
            NeonStatement(
                sql = """
                    CREATE OR REPLACE FUNCTION sai_extract_tombstone_key(p_table TEXT, p_row JSONB)
                    RETURNS TABLE(entity_type TEXT, record_key TEXT, phone_digits TEXT)
                    LANGUAGE plpgsql
                    AS ${'$'}${'$'}
                    DECLARE
                        v_raw_date TEXT;
                        v_norm_date TEXT;
                        v_cat TEXT;
                        v_desc TEXT;
                        v_amt DOUBLE PRECISION;
                        v_phone_key TEXT;
                        v_digits TEXT;
                    BEGIN
                        IF p_table = 'products' THEN
                            RETURN QUERY SELECT 'product'::TEXT, LOWER(TRIM(COALESCE(p_row->>'name', ''))), ''::TEXT;
                        ELSIF p_table = 'inventory' THEN
                            RETURN QUERY SELECT 'product'::TEXT, LOWER(TRIM(COALESCE(p_row->>'product_name', ''))), ''::TEXT;
                        ELSIF p_table = 'suppliers' THEN
                            RETURN QUERY SELECT 'supplier'::TEXT, LOWER(TRIM(COALESCE(p_row->>'name', ''))), ''::TEXT;
                        ELSIF p_table = 'invoices' THEN
                            RETURN QUERY SELECT 'invoice'::TEXT, LOWER(TRIM(COALESCE(p_row->>'invoice_no', ''))), ''::TEXT;
                        ELSIF p_table = 'quotations' THEN
                            RETURN QUERY SELECT 'quotation'::TEXT, LOWER(TRIM(COALESCE(p_row->>'quotation_no', ''))), ''::TEXT;
                        ELSIF p_table = 'customers' THEN
                            v_digits := REGEXP_REPLACE(COALESCE(p_row->>'phone', ''), '[^0-9]', '', 'g');
                            v_phone_key := LOWER(TRIM(COALESCE(p_row->>'phone_key', '')));
                            IF v_phone_key = '' THEN
                                IF v_digits <> '' THEN
                                    v_phone_key := v_digits;
                                ELSE
                                    v_phone_key := 'name:' || LOWER(TRIM(COALESCE(p_row->>'name', '')));
                                END IF;
                            END IF;
                            RETURN QUERY SELECT 'customer'::TEXT, v_phone_key, v_digits;
                        ELSIF p_table = 'expenses' THEN
                            v_raw_date := TRIM(COALESCE(p_row->>'expense_date', ''));
                            IF v_raw_date ~ '^\d{4}-\d{2}-\d{2}${'$'}' THEN
                                v_norm_date := SUBSTRING(v_raw_date, 9, 2) || '-' || SUBSTRING(v_raw_date, 6, 2) || '-' || SUBSTRING(v_raw_date, 1, 4);
                            ELSE
                                v_norm_date := v_raw_date;
                            END IF;
                            v_cat := LOWER(TRIM(COALESCE(NULLIF(TRIM(COALESCE(p_row->>'category', '')), ''), 'general')));
                            v_desc := LOWER(TRIM(COALESCE(NULLIF(TRIM(COALESCE(p_row->>'description', '')), ''), v_cat)));
                            v_amt := ABS(COALESCE(NULLIF(p_row->>'amount', '')::DOUBLE PRECISION, 0));
                            RETURN QUERY SELECT 'expense'::TEXT,
                                v_norm_date || '|' || v_cat || '|' || v_desc || '|' || TO_CHAR(v_amt, 'FM999999999990.00'),
                                ''::TEXT;
                        END IF;
                    END;
                    ${'$'}${'$'}
                """.trimIndent()
            ),
            NeonStatement(
                sql = """
                    CREATE OR REPLACE FUNCTION sai_tombstone_block_insert()
                    RETURNS TRIGGER
                    LANGUAGE plpgsql
                    AS ${'$'}${'$'}
                    DECLARE
                        v_type TEXT;
                        v_key TEXT;
                        v_digits TEXT;
                    BEGIN
                        SELECT entity_type, record_key, phone_digits
                          INTO v_type, v_key, v_digits
                          FROM sai_extract_tombstone_key(TG_TABLE_NAME, to_jsonb(NEW));

                        IF v_type IS NOT NULL AND v_key IS NOT NULL AND v_key <> '' THEN
                            IF EXISTS (
                                SELECT 1 FROM deleted_records d
                                WHERE d.entity_type = v_type
                                  AND (
                                      d.record_key = v_key
                                      OR (
                                          v_type = 'customer'
                                          AND LENGTH(v_digits) >= 10
                                          AND LENGTH(REGEXP_REPLACE(d.record_key, '[^0-9]', '', 'g')) >= 10
                                          AND RIGHT(REGEXP_REPLACE(d.record_key, '[^0-9]', '', 'g'), 10) = RIGHT(v_digits, 10)
                                      )
                                  )
                            ) THEN
                                RETURN NULL;
                            END IF;
                        END IF;
                        RETURN NEW;
                    END;
                    ${'$'}${'$'}
                """.trimIndent()
            ),
            NeonStatement(
                sql = """
                    CREATE OR REPLACE FUNCTION sai_tombstone_record_delete()
                    RETURNS TRIGGER
                    LANGUAGE plpgsql
                    AS ${'$'}${'$'}
                    DECLARE
                        v_type TEXT;
                        v_key TEXT;
                        v_digits TEXT;
                    BEGIN
                        SELECT entity_type, record_key, phone_digits
                          INTO v_type, v_key, v_digits
                          FROM sai_extract_tombstone_key(TG_TABLE_NAME, to_jsonb(OLD));

                        IF v_type IS NOT NULL AND v_key IS NOT NULL AND v_key <> '' THEN
                            INSERT INTO deleted_records (entity_type, record_key, deleted_at)
                            VALUES (v_type, v_key, CURRENT_TIMESTAMP)
                            ON CONFLICT (entity_type, record_key) DO UPDATE SET
                                deleted_at = CURRENT_TIMESTAMP;
                        END IF;
                        RETURN OLD;
                    END;
                    ${'$'}${'$'}
                """.trimIndent()
            )
        )

        val protectedTables = listOf(
            "products",
            "inventory",
            "customers",
            "suppliers",
            "invoices",
            "quotations",
            "expenses"
        )
        protectedTables.forEach { table ->
            statements += NeonStatement("DROP TRIGGER IF EXISTS trg_sai_block_insert_$table ON $table")
            statements += NeonStatement(
                "CREATE TRIGGER trg_sai_block_insert_$table BEFORE INSERT ON $table FOR EACH ROW EXECUTE FUNCTION sai_tombstone_block_insert()"
            )
            statements += NeonStatement("DROP TRIGGER IF EXISTS trg_sai_record_delete_$table ON $table")
            statements += NeonStatement(
                "CREATE TRIGGER trg_sai_record_delete_$table AFTER DELETE ON $table FOR EACH ROW EXECUTE FUNCTION sai_tombstone_record_delete()"
            )
        }

        client.executeTransaction(connUrl, statements)
        tombstoneTriggersEnsured.set(true)
    }

    private fun buildTombstoneUpsertStatement(entityType: String, recordKey: String): NeonStatement {
        return NeonStatement(
            sql = """
                INSERT INTO deleted_records (entity_type, record_key, deleted_at)
                VALUES ($1, $2, CURRENT_TIMESTAMP)
                ON CONFLICT (entity_type, record_key) DO UPDATE SET
                    deleted_at = CURRENT_TIMESTAMP
            """.trimIndent(),
            params = listOf(entityType, recordKey)
        )
    }

    private fun buildTombstoneDeleteStatement(entityType: String, recordKey: String): NeonStatement {
        return NeonStatement(
            sql = "DELETE FROM deleted_records WHERE entity_type = $1 AND record_key = $2",
            params = listOf(entityType, recordKey)
        )
    }

    private fun buildRemoteDeleteStatements(item: PendingCloudDelete): List<NeonStatement> {
        val payload = runCatching {
            if (item.payloadJson.isNotBlank()) JSONObject(item.payloadJson) else JSONObject()
        }.getOrElse { JSONObject() }

        val statements = mutableListOf<NeonStatement>()
        statements += buildTombstoneUpsertStatement(item.entityType, item.recordKey)

        when (item.entityType) {
            ENTITY_PRODUCT -> {
                val targetName = payload.optString("name", item.recordKey).ifBlank { item.recordKey }
                statements += NeonStatement(
                    "DELETE FROM inventory WHERE LOWER(TRIM(product_name)) = LOWER(TRIM($1))",
                    listOf(targetName)
                )
                statements += NeonStatement(
                    "DELETE FROM products WHERE LOWER(TRIM(name)) = LOWER(TRIM($1))",
                    listOf(targetName)
                )
            }
            ENTITY_CUSTOMER -> {
                val nameHint = payload.optString("name", "")
                val phoneDigits = item.recordKey.filter { it.isDigit() }
                if (item.recordKey.startsWith("name:")) {
                    val fallbackName = nameHint.ifBlank { item.recordKey.removePrefix("name:") }
                    statements += NeonStatement(
                        """
                            DELETE FROM customers
                            WHERE phone_key = $1
                               OR (COALESCE(TRIM(phone), '') = '' AND LOWER(TRIM(name)) = LOWER(TRIM($2)))
                        """.trimIndent(),
                        listOf(item.recordKey, fallbackName)
                    )
                } else if (phoneDigits.length >= 10) {
                    val last10 = phoneDigits.takeLast(10)
                    statements += NeonStatement(
                        """
                            DELETE FROM customers
                            WHERE phone_key = $1
                               OR REGEXP_REPLACE(COALESCE(phone, ''), '[^0-9]', '', 'g') = $1
                               OR RIGHT(REGEXP_REPLACE(COALESCE(phone, ''), '[^0-9]', '', 'g'), 10) = $2
                        """.trimIndent(),
                        listOf(item.recordKey, last10)
                    )
                } else {
                    statements += NeonStatement(
                        """
                            DELETE FROM customers
                            WHERE phone_key = $1
                               OR REGEXP_REPLACE(COALESCE(phone, ''), '[^0-9]', '', 'g') = $1
                        """.trimIndent(),
                        listOf(item.recordKey)
                    )
                }
            }
            ENTITY_SUPPLIER -> {
                val targetName = payload.optString("name", item.recordKey).ifBlank { item.recordKey }
                statements += NeonStatement(
                    "DELETE FROM suppliers WHERE LOWER(TRIM(name)) = LOWER(TRIM($1))",
                    listOf(targetName)
                )
            }
            ENTITY_INVOICE -> {
                val targetNo = payload.optString("invoice_no", item.recordKey).ifBlank { item.recordKey }
                statements += NeonStatement(
                    "DELETE FROM invoices WHERE LOWER(TRIM(invoice_no)) = LOWER(TRIM($1))",
                    listOf(targetNo)
                )
                statements += NeonStatement(
                    "DELETE FROM invoice_payments WHERE LOWER(TRIM(invoice_no)) = LOWER(TRIM($1))",
                    listOf(targetNo)
                )
            }
            ENTITY_QUOTATION -> {
                val targetNo = payload.optString("quotation_no", item.recordKey).ifBlank { item.recordKey }
                statements += NeonStatement(
                    "DELETE FROM quotations WHERE LOWER(TRIM(quotation_no)) = LOWER(TRIM($1))",
                    listOf(targetNo)
                )
            }
            ENTITY_EXPENSE -> {
                val parts = item.recordKey.split("|")
                val dateStr = payload.optString("dateStr", parts.getOrNull(0).orEmpty())
                val category = payload.optString("category", parts.getOrNull(1).orEmpty())
                val title = payload.optString("title", parts.getOrNull(2).orEmpty())
                val amount = if (payload.has("amount")) {
                    payload.optDouble("amount", 0.0)
                } else {
                    parts.getOrNull(3)?.toDoubleOrNull() ?: 0.0
                }
                if (dateStr.isNotBlank() && title.isNotBlank()) {
                    statements += NeonStatement(
                        sql = """
                            DELETE FROM expenses
                            WHERE expense_date = $1
                              AND LOWER(TRIM(category)) = LOWER(TRIM($2))
                              AND LOWER(TRIM(description)) = LOWER(TRIM($3))
                              AND ABS(amount - $4) < 0.01
                        """.trimIndent(),
                        params = listOf(dateStr, category, title, amount)
                    )
                }
            }
        }
        return statements
    }

    private suspend fun flushPendingDeletesAndClearsInternal(connUrl: String) {
        val pendingClears = configStore.getPendingTombstoneClears()
        if (pendingClears.isNotEmpty()) {
            val clearStatements = pendingClears.map { (type, key) ->
                buildTombstoneDeleteStatement(type, key)
            }
            clearStatements.chunked(40).forEach { chunk ->
                client.executeTransaction(connUrl, chunk)
            }
            pendingClears.forEach { (type, key) ->
                configStore.removeTombstoneClear(type, key)
            }
        }

        val pendingDeletes = configStore.getPendingDeletes()
        if (pendingDeletes.isNotEmpty()) {
            if (pendingDeletes.any { it.entityType == ENTITY_QUOTATION }) {
                ensureQuotationsTable(connUrl)
            }
            pendingDeletes.forEach { item ->
                val statements = buildRemoteDeleteStatements(item)
                if (statements.isNotEmpty()) {
                    client.executeTransaction(connUrl, statements)
                }
                configStore.removePendingDelete(item.entityType, item.recordKey)
            }
        }
    }

    private suspend fun fetchRemoteTombstonesInternal(connUrl: String): Map<String, Set<String>> {
        val res = client.executeQuery(
            connUrl,
            sql = "SELECT entity_type, record_key FROM deleted_records"
        )
        val map = mutableMapOf<String, MutableSet<String>>()
        res.rows.forEach { row ->
            val type = row.getString("entity_type").trim().lowercase(Locale.US)
            val key = row.getString("record_key").trim().lowercase(Locale.US)
            if (type.isNotBlank() && key.isNotBlank()) {
                map.getOrPut(type) { mutableSetOf() }.add(key)
            }
        }
        // Defensively merge any remaining local pending deletes
        configStore.getPendingDeletes().forEach { pending ->
            map.getOrPut(pending.entityType.lowercase(Locale.US)) { mutableSetOf() }
                .add(pending.recordKey.lowercase(Locale.US))
        }
        // Exclude any remaining local pending re-creations
        configStore.getPendingTombstoneClears().forEach { (type, key) ->
            map[type.lowercase(Locale.US)]?.remove(key.lowercase(Locale.US))
        }
        return map
    }

    private fun matchesDeletedCustomer(
        phone: String,
        name: String,
        deletedCustomerKeys: Set<String>
    ): Boolean {
        if (deletedCustomerKeys.isEmpty()) return false
        val key = buildCustomerPhoneKey(phone, name).lowercase(Locale.US)
        if (key in deletedCustomerKeys) return true
        val digits = phone.filter { it.isDigit() }
        if (digits.length >= 10) {
            val last10 = digits.takeLast(10)
            if (deletedCustomerKeys.any { deletedKey ->
                    val deletedDigits = deletedKey.filter { it.isDigit() }
                    deletedDigits.length >= 10 && deletedDigits.takeLast(10) == last10
                }
            ) {
                return true
            }
        }
        return false
    }

    private suspend fun ensureProductsBarcodeColumn(connUrl: String) {
        client.executeQuery(
            connUrl,
            sql = "ALTER TABLE products ADD COLUMN IF NOT EXISTS barcode TEXT NOT NULL DEFAULT ''"
        )
    }

    private suspend fun syncProductsAndStockInternal(
        connUrl: String,
        deletedProductKeys: Set<String>
    ): String {
        ensureProductsBarcodeColumn(connUrl)

        // Step 1: Purge locally any products deleted on another device
        val localProducts = productDao.getAllProductsSync()
        val survivingLocalProducts = mutableListOf<Product>()
        localProducts.forEach { prod ->
            val key = normalizeKey(prod.name)
            if (key in deletedProductKeys) {
                productDao.delete(prod)
            } else {
                survivingLocalProducts += prod
            }
        }

        val remoteRes = client.executeQuery(
            connUrl,
            sql = """
                SELECT
                    COALESCE(p.name, i.product_name) AS name,
                    p.last_rate AS last_rate,
                    COALESCE(p.barcode, '') AS barcode,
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

        val localByKey = survivingLocalProducts.associateBy { normalizeKey(it.name) }.toMutableMap()
        val remoteInventoryKeys = mutableSetOf<String>()
        val remoteProductKeys = mutableSetOf<String>()
        val remoteBarcodesByKey = mutableMapOf<String, String>()
        val staleRemoteCleanups = mutableListOf<NeonStatement>()

        remoteRes.rows.forEach { row ->
            val remoteName = row.getString("name").trim()
            if (remoteName.isBlank()) return@forEach
            val key = normalizeKey(remoteName)

            // If tombstoned, never re-import and clean up any stale row left in Neon
            if (key in deletedProductKeys) {
                staleRemoteCleanups += NeonStatement(
                    "DELETE FROM inventory WHERE LOWER(TRIM(product_name)) = LOWER(TRIM($1))",
                    listOf(remoteName)
                )
                staleRemoteCleanups += NeonStatement(
                    "DELETE FROM products WHERE LOWER(TRIM(name)) = LOWER(TRIM($1))",
                    listOf(remoteName)
                )
                return@forEach
            }

            remoteProductKeys += key

            val hasRemoteInventory = row.hasNonNull("inv_name")
            if (hasRemoteInventory) remoteInventoryKeys += key

            val remoteRate = row.getDouble("last_rate", 0.0)
            val remoteBarcode = row.getString("barcode").trim()
            remoteBarcodesByKey[key] = remoteBarcode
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
                    barcode = remoteBarcode.ifBlank { null },
                    unit = remoteUnit
                )
                val newId = productDao.insert(inserted)
                localByKey[key] = inserted.copy(id = newId)
            } else {
                val updated = existing.copy(
                    sellingPrice = if (remoteRate > 0.0) remoteRate else existing.sellingPrice,
                    purchasePrice = if (hasRemoteInventory && remoteCost > 0.0) remoteCost else existing.purchasePrice,
                    currentStock = if (hasRemoteInventory) remoteStock else existing.currentStock,
                    lowStockThreshold = if (hasRemoteInventory && remoteReorder > 0.0) remoteReorder else existing.lowStockThreshold,
                    barcode = remoteBarcode.ifBlank { existing.barcode },
                    unit = if (hasRemoteInventory && remoteUnit.isNotBlank()) remoteUnit else existing.unit
                )
                if (updated != existing) {
                    productDao.update(updated)
                    localByKey[key] = updated
                }
            }
        }

        // Push only non-deleted local products missing in Neon products/inventory or holding a new barcode
        val statementsToPush = mutableListOf<NeonStatement>()
        statementsToPush += staleRemoteCleanups
        localByKey.values.forEach { prod ->
            val key = normalizeKey(prod.name)
            if (key in deletedProductKeys) return@forEach
            val localBarcode = prod.barcode?.trim().orEmpty()
            val remoteBarcode = remoteBarcodesByKey[key].orEmpty()
            if (key !in remoteProductKeys || (localBarcode.isNotBlank() && remoteBarcode.isBlank())) {
                statementsToPush += buildProductUpsertStatement(prod)
            }
            if (key !in remoteInventoryKeys) {
                statementsToPush += buildInventoryUpsertStatement(prod)
            }
        }
        if (statementsToPush.isNotEmpty()) {
            statementsToPush.chunked(40).forEach { chunk ->
                client.executeTransaction(connUrl, chunk)
            }
        }

        val totalProducts = localByKey.size
        return "$totalProducts products"
    }

    private suspend fun syncCustomersInternal(
        connUrl: String,
        deletedCustomerKeys: Set<String>
    ): Int {
        // Step 1: Purge locally any customers deleted on another device
        val localCustomers = customerDao.getAllCustomersSync()
        val survivingLocalCustomers = mutableListOf<Customer>()
        localCustomers.forEach { cust ->
            if (matchesDeletedCustomer(cust.mobile, cust.name, deletedCustomerKeys)) {
                customerDao.delete(cust)
            } else {
                survivingLocalCustomers += cust
            }
        }

        val remoteRes = client.executeQuery(
            connUrl,
            sql = "SELECT phone_key, phone, name, address, gstin FROM customers ORDER BY id ASC"
        )
        val localByKey = survivingLocalCustomers.associateBy {
            buildCustomerPhoneKey(it.mobile, it.name).lowercase(Locale.US)
        }.toMutableMap()
        val remoteKeys = mutableSetOf<String>()
        val staleRemoteCleanups = mutableListOf<NeonStatement>()

        remoteRes.rows.forEach { row ->
            val phoneKey = row.getString("phone_key").trim()
            val phone = row.getString("phone").trim()
            val name = row.getString("name").trim()
            val address = row.getString("address").trim()
            val gstin = row.getString("gstin").trim()
            if (name.isBlank() && phone.isBlank()) return@forEach

            val key = phoneKey.ifBlank { buildCustomerPhoneKey(phone, name) }.lowercase(Locale.US)
            if (key in deletedCustomerKeys || matchesDeletedCustomer(phone, name, deletedCustomerKeys)) {
                staleRemoteCleanups += NeonStatement(
                    "DELETE FROM customers WHERE phone_key = $1",
                    listOf(phoneKey.ifBlank { buildCustomerPhoneKey(phone, name) })
                )
                return@forEach
            }

            remoteKeys += key

            val existing = localByKey[key] ?: survivingLocalCustomers.firstOrNull {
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

        val toPush = mutableListOf<NeonStatement>()
        toPush += staleRemoteCleanups
        localByKey.values
            .filter { cust ->
                val key = buildCustomerPhoneKey(cust.mobile, cust.name).lowercase(Locale.US)
                key !in remoteKeys && !matchesDeletedCustomer(cust.mobile, cust.name, deletedCustomerKeys)
            }
            .forEach { cust ->
                toPush += NeonStatement(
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

    private suspend fun syncSuppliersInternal(
        connUrl: String,
        deletedSupplierKeys: Set<String>
    ): Int {
        // Step 1: Purge locally any suppliers deleted on another device
        val localSuppliers = supplierDao.getAllSuppliersSync()
        val survivingLocalSuppliers = mutableListOf<Supplier>()
        localSuppliers.forEach { sup ->
            if (normalizeKey(sup.name) in deletedSupplierKeys) {
                supplierDao.delete(sup)
            } else {
                survivingLocalSuppliers += sup
            }
        }

        val remoteRes = client.executeQuery(
            connUrl,
            sql = "SELECT name, phone, gstin, address FROM suppliers ORDER BY id ASC"
        )
        val localByKey = survivingLocalSuppliers.associateBy { normalizeKey(it.name) }.toMutableMap()
        val remoteKeys = mutableSetOf<String>()
        val staleRemoteCleanups = mutableListOf<NeonStatement>()

        remoteRes.rows.forEach { row ->
            val name = row.getString("name").trim()
            if (name.isBlank()) return@forEach
            val key = normalizeKey(name)
            if (key in deletedSupplierKeys) {
                staleRemoteCleanups += NeonStatement(
                    "DELETE FROM suppliers WHERE LOWER(TRIM(name)) = LOWER(TRIM($1))",
                    listOf(name)
                )
                return@forEach
            }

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

        val toPush = mutableListOf<NeonStatement>()
        toPush += staleRemoteCleanups
        localByKey.values
            .filter { sup ->
                val key = normalizeKey(sup.name)
                key !in remoteKeys && key !in deletedSupplierKeys
            }
            .forEach { sup ->
                toPush += NeonStatement(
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

    private suspend fun syncInvoicesInternal(
        connUrl: String,
        deletedInvoiceKeys: Set<String>
    ): Int {
        // Step 1: Purge locally any bills/invoices deleted on another device
        invoiceDao.getAllInvoicesWithItemsSync().forEach { localWithItems ->
            val key = normalizeKey(localWithItems.invoice.invoiceNumber)
            if (key in deletedInvoiceKeys) {
                invoiceItemDao.deleteItemsForInvoice(localWithItems.invoice.id)
                invoiceDao.deleteInvoice(localWithItems.invoice)
            }
        }

        val remoteRes = client.executeQuery(
            connUrl,
            sql = """
                SELECT invoice_no, invoice_date, customer, customer_address, customer_phone,
                       customer_gstin, bill_type, payment_mode, subtotal, gst, total, notes,
                       items, tax_rate, tax_mode, discount_amount
                FROM invoices
                ORDER BY id DESC
                LIMIT 500
            """.trimIndent()
        )

        val remoteNumberKeys = mutableSetOf<String>()
        val staleRemoteCleanups = mutableListOf<NeonStatement>()
        remoteRes.rows.forEach { row ->
            val invNo = row.getString("invoice_no").trim()
            if (invNo.isBlank()) return@forEach
            val key = normalizeKey(invNo)

            if (key in deletedInvoiceKeys) {
                staleRemoteCleanups += NeonStatement(
                    "DELETE FROM invoices WHERE LOWER(TRIM(invoice_no)) = LOWER(TRIM($1))",
                    listOf(invNo)
                )
                staleRemoteCleanups += NeonStatement(
                    "DELETE FROM invoice_payments WHERE LOWER(TRIM(invoice_no)) = LOWER(TRIM($1))",
                    listOf(invNo)
                )
                return@forEach
            }

            remoteNumberKeys += key
            val remoteNotes = row.getString("notes")
            val remoteCancelled = remoteNotes.contains("[CANCELLED]", ignoreCase = true)

            val existing = invoiceDao.getInvoiceByNumberSync(invNo)
            if (existing != null) {
                if (remoteCancelled && !existing.isCancelled) {
                    invoiceDao.cancelInvoice(existing.id)
                }
                return@forEach
            }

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
                notes = remoteNotes,
                isCancelled = remoteCancelled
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

        // Push local-only non-cancelled, non-deleted invoices to Neon
        val localInvoices = invoiceDao.getAllInvoicesWithItemsSync()
        val toPush = mutableListOf<NeonStatement>()
        toPush += staleRemoteCleanups
        localInvoices
            .filter { local ->
                val key = normalizeKey(local.invoice.invoiceNumber)
                !local.invoice.isCancelled &&
                    key !in remoteNumberKeys &&
                    key !in deletedInvoiceKeys
            }
            .forEach { toPush += buildInvoiceUpsertStatement(it.invoice, it.items) }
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

    private suspend fun syncQuotationsInternal(
        connUrl: String,
        deletedQuotationKeys: Set<String>
    ): Int {
        ensureQuotationsTable(connUrl)

        // Step 1: Purge locally any quotations deleted on another device
        quotationDao.getAllQuotationsWithItemsSync().forEach { localWithItems ->
            val key = normalizeKey(localWithItems.quotation.quotationNumber)
            if (key in deletedQuotationKeys) {
                quotationItemDao.deleteItemsForQuotation(localWithItems.quotation.id)
                quotationDao.deleteQuotation(localWithItems.quotation)
            }
        }

        val remoteRes = client.executeQuery(
            connUrl,
            sql = """
                SELECT quotation_no, quotation_date, validity_date, customer, customer_phone,
                       customer_address, customer_gstin, tax_mode, subtotal, discount_amount,
                       gst, total, status, terms, items
                FROM quotations
                ORDER BY id DESC
                LIMIT 500
            """.trimIndent()
        )
        val remoteNumberKeys = mutableSetOf<String>()
        val staleRemoteCleanups = mutableListOf<NeonStatement>()
        remoteRes.rows.forEach { row ->
            val qNo = row.getString("quotation_no").trim()
            if (qNo.isBlank()) return@forEach
            val key = normalizeKey(qNo)
            if (key in deletedQuotationKeys) {
                staleRemoteCleanups += NeonStatement(
                    "DELETE FROM quotations WHERE LOWER(TRIM(quotation_no)) = LOWER(TRIM($1))",
                    listOf(qNo)
                )
                return@forEach
            }

            remoteNumberKeys += key
            val status = runCatching {
                QuotationStatus.valueOf(row.getString("status", "PENDING").uppercase(Locale.US))
            }.getOrDefault(QuotationStatus.PENDING)

            val existing = quotationDao.getQuotationByNumberSync(qNo)
            if (existing != null) {
                if (existing.status != status) {
                    quotationDao.updateStatus(existing.id, status, existing.convertedInvoiceId)
                }
                return@forEach
            }

            val dateMillis = parseFlexibleDate(row.getString("quotation_date"))
            val validityMillis = row.getString("validity_date").takeIf { it.isNotBlank() }
                ?.let { parseFlexibleDate(it) }
                ?: (dateMillis + 7L * 24L * 60L * 60L * 1000L)
            val taxMode = row.getString("tax_mode")
            val isInterState = taxMode.contains("IGST", ignoreCase = true) ||
                taxMode.contains("Inter", ignoreCase = true)
            val gstTotal = row.getDouble("gst", 0.0)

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
        val toPush = mutableListOf<NeonStatement>()
        toPush += staleRemoteCleanups
        localQuotations
            .filter { local ->
                val key = normalizeKey(local.quotation.quotationNumber)
                key !in remoteNumberKeys && key !in deletedQuotationKeys
            }
            .forEach { toPush += buildQuotationUpsertStatement(it.quotation, it.items) }
        if (toPush.isNotEmpty()) {
            toPush.chunked(25).forEach { client.executeTransaction(connUrl, it) }
        }
        return quotationDao.getAllQuotationsWithItemsSync().size
    }

    private suspend fun syncExpensesInternal(
        connUrl: String,
        deletedExpenseKeys: Set<String>
    ): Int {
        // Step 1: Purge locally any expenses deleted on another device
        val localExpenses = expenseDao.getAllExpensesSync()
        val survivingLocalExpenses = mutableListOf<Expense>()
        localExpenses.forEach { exp ->
            val fp = expenseFingerprint(formatDateDdMmYyyy(exp.date), exp.category, exp.title, exp.amount)
            if (fp in deletedExpenseKeys) {
                expenseDao.delete(exp)
            } else {
                survivingLocalExpenses += exp
            }
        }

        val remoteRes = client.executeQuery(
            connUrl,
            sql = "SELECT expense_date, category, description, amount, payment_mode, notes FROM expenses ORDER BY id DESC LIMIT 500"
        )
        val localFingerprints = survivingLocalExpenses.map {
            expenseFingerprint(formatDateDdMmYyyy(it.date), it.category, it.title, it.amount)
        }.toMutableSet()
        val remoteFingerprints = mutableSetOf<String>()
        val staleRemoteCleanups = mutableListOf<NeonStatement>()

        remoteRes.rows.forEach { row ->
            val rawDateStr = row.getString("expense_date")
            val parsedDateMillis = parseFlexibleDate(rawDateStr)
            val normalizedDateStr = formatDateDdMmYyyy(parsedDateMillis)
            val category = row.getString("category", "General").ifBlank { "General" }
            val desc = row.getString("description").ifBlank { category }
            val amount = row.getDouble("amount", 0.0)
            val mode = row.getString("payment_mode", "Cash").ifBlank { "Cash" }
            val notes = row.getString("notes")
            val fp = expenseFingerprint(normalizedDateStr, category, desc, amount)
            val rawFp = expenseFingerprint(rawDateStr, category, desc, amount)

            if (fp in deletedExpenseKeys || rawFp in deletedExpenseKeys) {
                staleRemoteCleanups += NeonStatement(
                    sql = """
                        DELETE FROM expenses
                        WHERE expense_date = $1
                          AND LOWER(TRIM(category)) = LOWER(TRIM($2))
                          AND LOWER(TRIM(description)) = LOWER(TRIM($3))
                          AND ABS(amount - $4) < 0.01
                    """.trimIndent(),
                    params = listOf(rawDateStr, category, desc, amount)
                )
                return@forEach
            }

            remoteFingerprints += fp
            if (fp !in localFingerprints) {
                expenseDao.insert(
                    Expense(
                        title = desc,
                        category = category,
                        amount = amount,
                        date = parsedDateMillis,
                        paymentMethod = mode,
                        notes = notes
                    )
                )
                localFingerprints += fp
            }
        }

        val toPush = mutableListOf<NeonStatement>()
        toPush += staleRemoteCleanups
        survivingLocalExpenses
            .filter { exp ->
                val fp = expenseFingerprint(formatDateDdMmYyyy(exp.date), exp.category, exp.title, exp.amount)
                fp !in remoteFingerprints && fp !in deletedExpenseKeys
            }
            .forEach { exp ->
                toPush += NeonStatement(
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
                INSERT INTO products (name, last_rate, barcode, updated_at)
                VALUES ($1, $2, $3, CURRENT_TIMESTAMP)
                ON CONFLICT (name) DO UPDATE SET
                    last_rate = EXCLUDED.last_rate,
                    barcode = CASE
                        WHEN EXCLUDED.barcode <> '' THEN EXCLUDED.barcode
                        ELSE products.barcode
                    END,
                    updated_at = CURRENT_TIMESTAMP
            """.trimIndent(),
            params = listOf(product.name.trim(), product.sellingPrice, product.barcode?.trim().orEmpty())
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

    private suspend fun ensureCompanySettingsTable(connUrl: String) {
        client.executeTransaction(
            connUrl,
            listOf(
                NeonStatement(
                    sql = """
                        CREATE TABLE IF NOT EXISTS company_settings (
                            id INTEGER PRIMARY KEY,
                            business_name TEXT NOT NULL DEFAULT 'SAI INFOTECH',
                            gstin TEXT NOT NULL DEFAULT '',
                            address TEXT NOT NULL DEFAULT '',
                            phone TEXT NOT NULL DEFAULT '',
                            email TEXT NOT NULL DEFAULT '',
                            invoice_prefix TEXT NOT NULL DEFAULT 'INV-2026-',
                            quotation_prefix TEXT NOT NULL DEFAULT 'QUO-2026-',
                            default_gst_rate DOUBLE PRECISION NOT NULL DEFAULT 18.0,
                            terms_and_conditions TEXT NOT NULL DEFAULT '',
                            bank_details_enabled BOOLEAN NOT NULL DEFAULT FALSE,
                            bank_name TEXT NOT NULL DEFAULT '',
                            account_number TEXT NOT NULL DEFAULT '',
                            ifsc_code TEXT NOT NULL DEFAULT '',
                            branch TEXT NOT NULL DEFAULT '',
                            upi_enabled BOOLEAN NOT NULL DEFAULT TRUE,
                            upi_id TEXT NOT NULL DEFAULT '',
                            upi_name TEXT NOT NULL DEFAULT '',
                            upi_qr_base64 TEXT NOT NULL DEFAULT '',
                            updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
                        )
                    """.trimIndent()
                ),
                NeonStatement("ALTER TABLE company_settings ADD COLUMN IF NOT EXISTS upi_enabled BOOLEAN NOT NULL DEFAULT TRUE"),
                NeonStatement("ALTER TABLE company_settings ADD COLUMN IF NOT EXISTS upi_id TEXT NOT NULL DEFAULT ''"),
                NeonStatement("ALTER TABLE company_settings ADD COLUMN IF NOT EXISTS upi_name TEXT NOT NULL DEFAULT ''"),
                NeonStatement("ALTER TABLE company_settings ADD COLUMN IF NOT EXISTS upi_qr_base64 TEXT NOT NULL DEFAULT ''"),
                NeonStatement("ALTER TABLE company_settings ADD COLUMN IF NOT EXISTS bank_details_enabled BOOLEAN NOT NULL DEFAULT FALSE"),
                NeonStatement("ALTER TABLE company_settings ADD COLUMN IF NOT EXISTS bank_name TEXT NOT NULL DEFAULT ''"),
                NeonStatement("ALTER TABLE company_settings ADD COLUMN IF NOT EXISTS account_number TEXT NOT NULL DEFAULT ''"),
                NeonStatement("ALTER TABLE company_settings ADD COLUMN IF NOT EXISTS ifsc_code TEXT NOT NULL DEFAULT ''"),
                NeonStatement("ALTER TABLE company_settings ADD COLUMN IF NOT EXISTS branch TEXT NOT NULL DEFAULT ''")
            )
        )
    }

    private suspend fun syncCompanySettingsInternal(connUrl: String) {
        ensureCompanySettingsTable(connUrl)
        val local = settingsDao.getSettingsSync()

        if (hasPendingSettingsPush.get() && local != null) {
            val stmt = buildCompanySettingsUpsertStatement(
                settings = local,
                upiQrBase64 = encodeFileToBase64(local.upiQrPath)
            )
            client.executeQuery(connUrl, stmt.sql, stmt.params)
            hasPendingSettingsPush.set(false)
            return
        }

        val remoteRes = client.executeQuery(
            connUrl,
            sql = """
                SELECT id, business_name, gstin, address, phone, email,
                       invoice_prefix, quotation_prefix, default_gst_rate,
                       terms_and_conditions, bank_details_enabled, bank_name,
                       account_number, ifsc_code, branch,
                       upi_enabled, upi_id, upi_name, upi_qr_base64
                FROM company_settings
                WHERE id = 1
                LIMIT 1
            """.trimIndent()
        )
        val row = remoteRes.rows.firstOrNull()
        if (row == null) {
            val seed = (local ?: CompanySettings()).copy(id = 1L)
            val stmt = buildCompanySettingsUpsertStatement(
                settings = seed,
                upiQrBase64 = encodeFileToBase64(seed.upiQrPath)
            )
            client.executeQuery(connUrl, stmt.sql, stmt.params)
            return
        }

        val remoteUpiId = row.getString("upi_id").trim()
        val remoteUpiName = row.getString("upi_name").trim()
        val remoteUpiEnabled = row.getBoolean("upi_enabled", true)
        val remoteQrBase64 = row.getString("upi_qr_base64").trim()

        val localHasUpiConfig = local != null && (
            local.upiId.isNotBlank() ||
                local.upiName.isNotBlank() ||
                (!local.upiQrPath.isNullOrBlank() && File(local.upiQrPath).exists())
            )
        if (local != null && remoteUpiId.isBlank() && remoteQrBase64.isBlank() && localHasUpiConfig) {
            val toPush = local.copy(id = 1L)
            val stmt = buildCompanySettingsUpsertStatement(
                settings = toPush,
                upiQrBase64 = encodeFileToBase64(toPush.upiQrPath)
            )
            client.executeQuery(connUrl, stmt.sql, stmt.params)
            return
        }

        val base = local ?: CompanySettings()
        val resolvedQrPath = syncRemoteUpiQrImage(remoteQrBase64, base.upiQrPath)

        val merged = base.copy(
            id = 1L,
            businessName = row.getString("business_name", base.businessName).ifBlank { base.businessName },
            gstin = row.getString("gstin", base.gstin),
            address = row.getString("address", base.address),
            phone = row.getString("phone", base.phone),
            email = row.getString("email", base.email),
            invoicePrefix = row.getString("invoice_prefix", base.invoicePrefix).ifBlank { base.invoicePrefix },
            quotationPrefix = row.getString("quotation_prefix", base.quotationPrefix).ifBlank { base.quotationPrefix },
            defaultGstRate = row.getDouble("default_gst_rate", base.defaultGstRate),
            termsAndConditions = row.getString("terms_and_conditions", base.termsAndConditions),
            bankDetailsEnabled = row.getBoolean("bank_details_enabled", base.bankDetailsEnabled),
            bankName = row.getString("bank_name", base.bankName),
            accountNumber = row.getString("account_number", base.accountNumber),
            ifscCode = row.getString("ifsc_code", base.ifscCode),
            branch = row.getString("branch", base.branch),
            upiEnabled = remoteUpiEnabled,
            upiId = remoteUpiId,
            upiName = remoteUpiName,
            upiQrPath = resolvedQrPath
        )
        if (merged != local) {
            settingsDao.insertOrUpdate(merged)
        }
    }

    private fun buildCompanySettingsUpsertStatement(
        settings: CompanySettings,
        upiQrBase64: String
    ): NeonStatement {
        return NeonStatement(
            sql = """
                INSERT INTO company_settings (
                    id, business_name, gstin, address, phone, email,
                    invoice_prefix, quotation_prefix, default_gst_rate,
                    terms_and_conditions, bank_details_enabled, bank_name,
                    account_number, ifsc_code, branch,
                    upi_enabled, upi_id, upi_name, upi_qr_base64, updated_at
                )
                VALUES (
                    1, $1, $2, $3, $4, $5,
                    $6, $7, $8,
                    $9, $10, $11,
                    $12, $13, $14,
                    $15, $16, $17, $18, CURRENT_TIMESTAMP
                )
                ON CONFLICT (id) DO UPDATE SET
                    business_name = EXCLUDED.business_name,
                    gstin = EXCLUDED.gstin,
                    address = EXCLUDED.address,
                    phone = EXCLUDED.phone,
                    email = EXCLUDED.email,
                    invoice_prefix = EXCLUDED.invoice_prefix,
                    quotation_prefix = EXCLUDED.quotation_prefix,
                    default_gst_rate = EXCLUDED.default_gst_rate,
                    terms_and_conditions = EXCLUDED.terms_and_conditions,
                    bank_details_enabled = EXCLUDED.bank_details_enabled,
                    bank_name = EXCLUDED.bank_name,
                    account_number = EXCLUDED.account_number,
                    ifsc_code = EXCLUDED.ifsc_code,
                    branch = EXCLUDED.branch,
                    upi_enabled = EXCLUDED.upi_enabled,
                    upi_id = EXCLUDED.upi_id,
                    upi_name = EXCLUDED.upi_name,
                    upi_qr_base64 = EXCLUDED.upi_qr_base64,
                    updated_at = CURRENT_TIMESTAMP
            """.trimIndent(),
            params = listOf(
                settings.businessName.trim().ifBlank { "SAI INFOTECH" },
                settings.gstin.trim(),
                settings.address.trim(),
                settings.phone.trim(),
                settings.email.trim(),
                settings.invoicePrefix.trim().ifBlank { "INV-2026-" },
                settings.quotationPrefix.trim().ifBlank { "QUO-2026-" },
                settings.defaultGstRate,
                settings.termsAndConditions,
                settings.bankDetailsEnabled,
                settings.bankName.trim(),
                settings.accountNumber.trim(),
                settings.ifscCode.trim(),
                settings.branch.trim(),
                settings.upiEnabled,
                settings.upiId.trim(),
                settings.upiName.trim(),
                upiQrBase64
            )
        )
    }

    private fun encodeFileToBase64(path: String?): String {
        if (path.isNullOrBlank()) return ""
        return try {
            val file = File(path)
            if (!file.exists() || !file.isFile) return ""
            val bytes = file.readBytes()
            if (bytes.isEmpty()) "" else Base64.encodeToString(bytes, Base64.NO_WRAP)
        } catch (_: Exception) {
            ""
        }
    }

    private fun syncRemoteUpiQrImage(remoteQrBase64: String, existingLocalPath: String?): String? {
        if (remoteQrBase64.isBlank()) {
            if (!existingLocalPath.isNullOrBlank()) {
                runCatching {
                    val f = File(existingLocalPath)
                    if (f.exists()) f.delete()
                }
            }
            return null
        }

        val decodedBytes = try {
            Base64.decode(remoteQrBase64, Base64.DEFAULT)
        } catch (_: Exception) {
            return existingLocalPath
        }
        if (decodedBytes.isEmpty()) return existingLocalPath

        if (!existingLocalPath.isNullOrBlank()) {
            val existingFile = File(existingLocalPath)
            if (existingFile.exists() && runCatching { existingFile.readBytes().contentEquals(decodedBytes) }.getOrDefault(false)) {
                return existingLocalPath
            }
        }

        return try {
            val mediaDir = File(appContext.filesDir, "media").apply { mkdirs() }
            mediaDir.listFiles { file -> file.name.startsWith("upi_qr_") }?.forEach { it.delete() }
            val outFile = File(mediaDir, "upi_qr_cloud_${System.currentTimeMillis()}.png")
            outFile.writeBytes(decodedBytes)
            outFile.absolutePath
        } catch (_: Exception) {
            existingLocalPath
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

    companion object {
        const val ENTITY_PRODUCT = "product"
        const val ENTITY_CUSTOMER = "customer"
        const val ENTITY_SUPPLIER = "supplier"
        const val ENTITY_INVOICE = "invoice"
        const val ENTITY_QUOTATION = "quotation"
        const val ENTITY_EXPENSE = "expense"
    }
}

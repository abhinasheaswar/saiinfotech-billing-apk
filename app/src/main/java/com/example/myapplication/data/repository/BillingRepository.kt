package com.example.myapplication.data.repository

import com.example.myapplication.data.database.AppDatabase
import com.example.myapplication.data.entity.CompanySettings
import com.example.myapplication.data.entity.Customer
import com.example.myapplication.data.entity.CustomerPayment
import com.example.myapplication.data.entity.Expense
import com.example.myapplication.data.entity.Invoice
import com.example.myapplication.data.entity.InvoiceItem
import com.example.myapplication.data.entity.PrinterConfig
import com.example.myapplication.data.entity.Product
import com.example.myapplication.data.entity.PurchaseInvoice
import com.example.myapplication.data.entity.PurchaseItem
import com.example.myapplication.data.entity.Quotation
import com.example.myapplication.data.entity.QuotationItem
import com.example.myapplication.data.entity.StockAdjustment
import com.example.myapplication.data.entity.Supplier
import com.example.myapplication.data.entity.SupplierPayment
import com.example.myapplication.data.model.CategoryExpense
import com.example.myapplication.data.model.DashboardMetrics
import com.example.myapplication.data.model.InvoiceWithItems
import com.example.myapplication.data.model.PaymentStatus
import com.example.myapplication.data.model.PurchaseWithItems
import com.example.myapplication.data.model.QuotationStatus
import com.example.myapplication.data.model.QuotationWithItems
import com.example.myapplication.data.model.StockAdjustmentType
import com.example.myapplication.data.remote.CloudSyncState
import com.example.myapplication.data.remote.NeonServerConfig
import com.example.myapplication.data.remote.NeonServerStats
import com.example.myapplication.data.remote.NeonSyncManager
import com.example.myapplication.util.TextAutoCorrector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

class BillingRepository(
    database: AppDatabase,
    private val neonSyncManager: NeonSyncManager? = null
) {

    private val cloudScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val settingsDao = database.companySettingsDao()
    private val productDao = database.productDao()
    private val customerDao = database.customerDao()
    private val supplierDao = database.supplierDao()
    private val invoiceDao = database.invoiceDao()
    private val invoiceItemDao = database.invoiceItemDao()
    private val quotationDao = database.quotationDao()
    private val quotationItemDao = database.quotationItemDao()
    private val purchaseDao = database.purchaseInvoiceDao()
    private val purchaseItemDao = database.purchaseItemDao()
    private val expenseDao = database.expenseDao()
    private val customerPaymentDao = database.customerPaymentDao()
    private val supplierPaymentDao = database.supplierPaymentDao()
    private val stockAdjustmentDao = database.stockAdjustmentDao()
    private val printerDao = database.printerDao()

    // --- Cloud Sync (Neon PostgreSQL) ---
    val cloudSyncState: StateFlow<CloudSyncState> =
        neonSyncManager?.syncState ?: MutableStateFlow(CloudSyncState(enabled = false)).asStateFlow()

    val neonServerConfig: StateFlow<NeonServerConfig> =
        neonSyncManager?.config ?: MutableStateFlow(NeonServerConfig(enabled = false)).asStateFlow()

    fun updateNeonServerConfig(enabled: Boolean, databaseUrl: String, apiKey: String): NeonServerConfig {
        return neonSyncManager?.updateConfig(enabled, databaseUrl, apiKey)
            ?: NeonServerConfig(enabled = enabled, databaseUrl = databaseUrl, apiKey = apiKey)
    }

    suspend fun testNeonConnection(overrideUrl: String? = null): Result<NeonServerStats> {
        return neonSyncManager?.testConnection(overrideUrl)
            ?: Result.failure(IllegalStateException("Cloud sync manager is not initialized."))
    }

    suspend fun syncWithNeon(): Result<String> {
        return neonSyncManager?.syncAll()
            ?: Result.failure(IllegalStateException("Cloud sync manager is not initialized."))
    }

    suspend fun syncWithNeonIfDue(minIntervalMs: Long = 10_000L): Result<String> {
        return neonSyncManager?.syncAllIfDue(minIntervalMs = minIntervalMs)
            ?: Result.success("Local mode")
    }

    suspend fun syncStockWithNeon(): Result<String> {
        return neonSyncManager?.syncStockOnly()
            ?: Result.failure(IllegalStateException("Cloud sync manager is not initialized."))
    }

    // --- Settings ---
    fun getSettings(): Flow<CompanySettings?> = settingsDao.getSettings()
    suspend fun getSettingsSync(): CompanySettings? = settingsDao.getSettingsSync()
    suspend fun updateSettings(settings: CompanySettings) {
        val normalized = settings.copy(id = 1L)
        settingsDao.insertOrUpdate(normalized)
        cloudScope.launch { neonSyncManager?.pushCompanySettings(normalized) }
    }

    // --- Printers ---
    fun getAllPrinters(): Flow<List<PrinterConfig>> = printerDao.getAllPrinters()
    fun getDefaultPrinter(): Flow<PrinterConfig?> = printerDao.getDefaultPrinter()
    suspend fun getDefaultPrinterSync(): PrinterConfig? = printerDao.getDefaultPrinterSync()

    suspend fun savePrinter(printer: PrinterConfig): Long = withContext(Dispatchers.IO) {
        val shouldBeDefault = printer.isDefault || printerDao.getPrinterCount() == 0
        if (shouldBeDefault) {
            printerDao.clearDefaultFlags()
        }
        val toSave = printer.copy(isDefault = shouldBeDefault)
        if (toSave.id == 0L) {
            printerDao.insert(toSave)
        } else {
            printerDao.update(toSave)
            toSave.id
        }
    }

    suspend fun deletePrinter(printer: PrinterConfig) = withContext(Dispatchers.IO) {
        printerDao.delete(printer)
    }

    suspend fun setDefaultPrinter(printerId: Long) = withContext(Dispatchers.IO) {
        printerDao.setDefaultPrinter(printerId)
    }

    // --- Products ---
    fun getAllProducts(): Flow<List<Product>> = productDao.getAllProducts()
    fun getProductById(id: Long): Flow<Product?> = productDao.getProductById(id)
    suspend fun getProductByIdSync(id: Long): Product? = productDao.getProductByIdSync(id)
    fun searchProducts(query: String): Flow<List<Product>> = productDao.searchProducts(query)
    fun getLowStockProducts(): Flow<List<Product>> = productDao.getLowStockProducts()
    fun getLowStockCount(): Flow<Int> = productDao.getLowStockCount()
    suspend fun getProductByBarcode(barcode: String): Product? = productDao.getProductByBarcode(barcode)

    suspend fun saveProduct(product: Product): Long = withContext(Dispatchers.IO) {
        val cleaned = product.copy(
            name = TextAutoCorrector.correctProductName(product.name).ifBlank { product.name.trim() },
            category = TextAutoCorrector.correctGeneralText(product.category, titleCase = true).ifBlank { "General" },
            unit = product.unit.trim().ifBlank { "PCS" }.uppercase(Locale.US),
            hsn = product.hsn.trim()
        )
        val id = productDao.insert(cleaned)
        val saved = cleaned.copy(id = id)
        cloudScope.launch { neonSyncManager?.pushProductAndStock(saved) }
        id
    }

    suspend fun updateProduct(product: Product) = withContext(Dispatchers.IO) {
        val previous = productDao.getProductByIdSync(product.id)
        val cleaned = product.copy(
            name = TextAutoCorrector.correctProductName(product.name).ifBlank { product.name.trim() },
            category = TextAutoCorrector.correctGeneralText(product.category, titleCase = true).ifBlank { "General" },
            unit = product.unit.trim().ifBlank { "PCS" }.uppercase(Locale.US),
            hsn = product.hsn.trim()
        )
        productDao.update(cleaned)
        cloudScope.launch {
            if (previous != null && !previous.name.trim().equals(cleaned.name.trim(), ignoreCase = true)) {
                neonSyncManager?.deleteProductAndStock(previous.name)
            }
            neonSyncManager?.pushProductAndStock(cleaned)
        }
    }

    suspend fun deleteProduct(product: Product) = withContext(Dispatchers.IO) {
        productDao.delete(product)
        cloudScope.launch { neonSyncManager?.deleteProductAndStock(product.name) }
    }

    /**
     * Auto-corrects the product name, matches against existing inventory (including typo-tolerant
     * fuzzy matching), and automatically creates & syncs a brand-new product in inventory if not found.
     */
    suspend fun resolveOrCreateProduct(
        rawName: String,
        sellingPrice: Double,
        purchasePrice: Double = 0.0,
        hsn: String = "",
        gstRate: Double = 18.0,
        initialStock: Double = 0.0,
        unit: String = "PCS",
        pushImmediately: Boolean = true
    ): Product = withContext(Dispatchers.IO) {
        val correctedName = TextAutoCorrector.correctProductName(rawName).ifBlank { rawName.trim() }
        val allProducts = productDao.getAllProductsSync()
        val matched = TextAutoCorrector.findBestInventoryMatch(correctedName, allProducts)
        if (matched != null) {
            val updated = matched.copy(
                sellingPrice = if (matched.sellingPrice <= 0.0 && sellingPrice > 0.0) sellingPrice else matched.sellingPrice,
                purchasePrice = if (matched.purchasePrice <= 0.0 && purchasePrice > 0.0) purchasePrice else matched.purchasePrice,
                hsn = if (matched.hsn.isBlank() && hsn.isNotBlank()) hsn.trim() else matched.hsn
            )
            if (updated != matched) {
                productDao.update(updated)
                if (pushImmediately) {
                    cloudScope.launch { neonSyncManager?.pushProductAndStock(updated) }
                }
            }
            return@withContext updated
        }

        val created = Product(
            name = correctedName,
            hsn = hsn.trim(),
            purchasePrice = purchasePrice.coerceAtLeast(0.0),
            sellingPrice = sellingPrice.coerceAtLeast(0.0),
            gstRate = gstRate,
            category = "General",
            currentStock = initialStock.coerceAtLeast(0.0),
            lowStockThreshold = 5.0,
            unit = unit.trim().ifBlank { "PCS" }.uppercase(Locale.US)
        )
        val newId = productDao.insert(created)
        val saved = created.copy(id = newId)
        if (pushImmediately) {
            cloudScope.launch { neonSyncManager?.pushProductAndStock(saved) }
        }
        saved
    }

    // --- Customers ---
    fun getAllCustomers(): Flow<List<Customer>> = customerDao.getAllCustomers()
    fun getCustomerById(id: Long): Flow<Customer?> = customerDao.getCustomerById(id)
    suspend fun getCustomerByIdSync(id: Long): Customer? = customerDao.getCustomerByIdSync(id)
    fun searchCustomers(query: String): Flow<List<Customer>> = customerDao.searchCustomers(query)
    fun getTotalCustomerOutstanding(): Flow<Double?> = customerDao.getTotalOutstandingBalance()

    /**
     * Looks up a customer by phone number from local Room DB first, and if not found,
     * queries Neon PostgreSQL directly (caching the matched record locally).
     */
    suspend fun findCustomerByPhone(rawPhone: String): Customer? = withContext(Dispatchers.IO) {
        val digits = TextAutoCorrector.normalizePhoneDigits(rawPhone)
        if (digits.length < 7) return@withContext null

        val localCandidates = customerDao.findCustomersByPhoneDigitsSync(digits.takeLast(minOf(digits.length, 10)))
        val localMatch = localCandidates.firstOrNull { TextAutoCorrector.phonesMatch(it.mobile, rawPhone) }
            ?: customerDao.getAllCustomersSync().firstOrNull { TextAutoCorrector.phonesMatch(it.mobile, rawPhone) }
        if (localMatch != null) return@withContext localMatch

        neonSyncManager?.fetchCustomerByPhone(rawPhone)
    }

    suspend fun saveCustomer(customer: Customer): Long = withContext(Dispatchers.IO) {
        val cleaned = customer.copy(
            name = TextAutoCorrector.correctNameOrAddress(customer.name).ifBlank { customer.name.trim() },
            mobile = customer.mobile.trim(),
            address = TextAutoCorrector.correctNameOrAddress(customer.address),
            gstin = customer.gstin.trim().uppercase(Locale.US)
        )
        val id = customerDao.insert(cleaned)
        val saved = cleaned.copy(id = id)
        cloudScope.launch { neonSyncManager?.pushCustomer(saved) }
        id
    }

    suspend fun updateCustomer(customer: Customer) = withContext(Dispatchers.IO) {
        val previous = customerDao.getCustomerByIdSync(customer.id)
        val cleaned = customer.copy(
            name = TextAutoCorrector.correctNameOrAddress(customer.name).ifBlank { customer.name.trim() },
            mobile = customer.mobile.trim(),
            address = TextAutoCorrector.correctNameOrAddress(customer.address),
            gstin = customer.gstin.trim().uppercase(Locale.US)
        )
        customerDao.update(cleaned)
        cloudScope.launch {
            if (previous != null) {
                val oldDigits = previous.mobile.filter { it.isDigit() }
                val newDigits = cleaned.mobile.filter { it.isDigit() }
                val oldKey = oldDigits.ifBlank { "name:${previous.name.trim().lowercase(Locale.US)}" }
                val newKey = newDigits.ifBlank { "name:${cleaned.name.trim().lowercase(Locale.US)}" }
                if (oldKey != newKey) {
                    neonSyncManager?.deleteCustomer(previous)
                }
            }
            neonSyncManager?.pushCustomer(cleaned)
        }
    }

    suspend fun deleteCustomer(customer: Customer) = withContext(Dispatchers.IO) {
        customerDao.delete(customer)
        cloudScope.launch { neonSyncManager?.deleteCustomer(customer) }
    }

    private suspend fun resolveOrSaveCustomerForDocument(
        customerId: Long?,
        rawName: String,
        rawMobile: String,
        rawAddress: String,
        rawGstin: String
    ): Customer? {
        val cleanName = TextAutoCorrector.correctNameOrAddress(rawName)
        val cleanMobile = rawMobile.trim()
        val cleanAddress = TextAutoCorrector.correctNameOrAddress(rawAddress)
        val cleanGstin = rawGstin.trim().uppercase(Locale.US)

        if (cleanName.isBlank() && cleanMobile.isBlank()) return null
        if (cleanName.equals("Walk-in Customer", ignoreCase = true) ||
            cleanName.equals("Enquiry Customer", ignoreCase = true)
        ) {
            if (cleanMobile.isBlank()) return null
        }

        val existing = customerId?.let { customerDao.getCustomerByIdSync(it) }
            ?: (if (TextAutoCorrector.normalizePhoneDigits(cleanMobile).length >= 7) {
                customerDao.getAllCustomersSync().firstOrNull { TextAutoCorrector.phonesMatch(it.mobile, cleanMobile) }
            } else null)
            ?: (if (cleanName.isNotBlank()) {
                customerDao.getAllCustomersSync().firstOrNull { it.name.equals(cleanName, ignoreCase = true) }
            } else null)

        if (existing != null) {
            val merged = existing.copy(
                name = cleanName.ifBlank { existing.name },
                mobile = cleanMobile.ifBlank { existing.mobile },
                address = cleanAddress.ifBlank { existing.address },
                gstin = cleanGstin.ifBlank { existing.gstin }
            )
            if (merged != existing) {
                customerDao.update(merged)
                cloudScope.launch { neonSyncManager?.pushCustomer(merged) }
            }
            return merged
        }

        val inserted = Customer(
            name = cleanName.ifBlank { cleanMobile },
            mobile = cleanMobile,
            address = cleanAddress,
            gstin = cleanGstin
        )
        val id = customerDao.insert(inserted)
        val saved = inserted.copy(id = id)
        cloudScope.launch { neonSyncManager?.pushCustomer(saved) }
        return saved
    }

    // --- Suppliers ---
    fun getAllSuppliers(): Flow<List<Supplier>> = supplierDao.getAllSuppliers()
    fun getSupplierById(id: Long): Flow<Supplier?> = supplierDao.getSupplierById(id)
    suspend fun getSupplierByIdSync(id: Long): Supplier? = supplierDao.getSupplierByIdSync(id)
    fun searchSuppliers(query: String): Flow<List<Supplier>> = supplierDao.searchSuppliers(query)
    fun getTotalSupplierOutstanding(): Flow<Double?> = supplierDao.getTotalOutstandingBalance()

    suspend fun saveSupplier(supplier: Supplier): Long = withContext(Dispatchers.IO) {
        val cleaned = supplier.copy(
            name = TextAutoCorrector.correctNameOrAddress(supplier.name).ifBlank { supplier.name.trim() },
            mobile = supplier.mobile.trim(),
            address = TextAutoCorrector.correctNameOrAddress(supplier.address),
            gstin = supplier.gstin.trim().uppercase(Locale.US)
        )
        val id = supplierDao.insert(cleaned)
        val saved = cleaned.copy(id = id)
        cloudScope.launch { neonSyncManager?.pushSupplier(saved) }
        id
    }

    suspend fun updateSupplier(supplier: Supplier) = withContext(Dispatchers.IO) {
        val previous = supplierDao.getSupplierByIdSync(supplier.id)
        val cleaned = supplier.copy(
            name = TextAutoCorrector.correctNameOrAddress(supplier.name).ifBlank { supplier.name.trim() },
            mobile = supplier.mobile.trim(),
            address = TextAutoCorrector.correctNameOrAddress(supplier.address),
            gstin = supplier.gstin.trim().uppercase(Locale.US)
        )
        supplierDao.update(cleaned)
        cloudScope.launch {
            if (previous != null && !previous.name.trim().equals(cleaned.name.trim(), ignoreCase = true)) {
                neonSyncManager?.deleteSupplier(previous.name)
            }
            neonSyncManager?.pushSupplier(cleaned)
        }
    }

    suspend fun deleteSupplier(supplier: Supplier) = withContext(Dispatchers.IO) {
        supplierDao.delete(supplier)
        cloudScope.launch { neonSyncManager?.deleteSupplier(supplier.name) }
    }

    // --- Invoices & Items ---
    fun getAllInvoices(): Flow<List<Invoice>> = invoiceDao.getAllInvoices()
    fun getAllInvoicesWithItems(): Flow<List<InvoiceWithItems>> = invoiceDao.getAllInvoicesWithItems()
    fun getInvoiceById(id: Long): Flow<Invoice?> = invoiceDao.getInvoiceById(id)
    fun getInvoiceWithItems(id: Long): Flow<InvoiceWithItems?> = invoiceDao.getInvoiceWithItems(id)
    suspend fun getInvoiceWithItemsSync(id: Long): InvoiceWithItems? = invoiceDao.getInvoiceWithItemsSync(id)
    fun getInvoicesByCustomer(customerId: Long): Flow<List<Invoice>> = invoiceDao.getInvoicesByCustomer(customerId)

    suspend fun generateNextInvoiceNumber(): String = withContext(Dispatchers.IO) {
        val settings = settingsDao.getSettingsSync()
        val prefix = settings?.invoicePrefix ?: "INV-2026-"
        val lastNum = invoiceDao.getLastInvoiceNumber()
        if (lastNum != null && lastNum.startsWith(prefix)) {
            val numericPart = lastNum.substringAfter(prefix).toIntOrNull() ?: 0
            "$prefix${String.format(Locale.US, "%04d", numericPart + 1)}"
        } else {
            "${prefix}0001"
        }
    }

    suspend fun createInvoice(invoice: Invoice, items: List<InvoiceItem>): Long = withContext(Dispatchers.IO) {
        val resolvedCustomer = resolveOrSaveCustomerForDocument(
            customerId = invoice.customerId,
            rawName = invoice.customerName,
            rawMobile = invoice.customerMobile,
            rawAddress = invoice.customerAddress,
            rawGstin = invoice.customerGstin
        )
        val cleanedInvoice = invoice.copy(
            customerId = resolvedCustomer?.id ?: invoice.customerId,
            customerName = resolvedCustomer?.name
                ?: TextAutoCorrector.correctNameOrAddress(invoice.customerName).ifBlank { "Walk-in Customer" },
            customerMobile = resolvedCustomer?.mobile ?: invoice.customerMobile.trim(),
            customerAddress = resolvedCustomer?.address
                ?: TextAutoCorrector.correctNameOrAddress(invoice.customerAddress),
            customerGstin = resolvedCustomer?.gstin ?: invoice.customerGstin.trim().uppercase(Locale.US),
            notes = TextAutoCorrector.correctGeneralText(invoice.notes)
        )

        val invoiceId = invoiceDao.insertInvoice(cleanedInvoice)
        val updatedProductsById = linkedMapOf<Long, Product>()

        // Resolve or automatically create every product in inventory + normalize spelling
        val resolvedItems = items.map { item ->
            val existingById = item.productId?.let { productDao.getProductByIdSync(it) }
            val resolvedProduct = existingById ?: resolveOrCreateProduct(
                rawName = item.productName,
                sellingPrice = item.rate,
                hsn = item.hsnCode,
                gstRate = item.gstRate,
                initialStock = 0.0,
                pushImmediately = false
            )
            item.copy(
                invoiceId = invoiceId,
                productId = resolvedProduct.id,
                productName = resolvedProduct.name,
                hsnCode = item.hsnCode.ifBlank { resolvedProduct.hsn }
            )
        }
        invoiceItemDao.insertItems(resolvedItems)

        // Deduct stock and update customer balance if invoice is not cancelled
        if (!cleanedInvoice.isCancelled) {
            resolvedItems.forEach { item ->
                val pid = item.productId ?: return@forEach
                val currentProd = productDao.getProductByIdSync(pid) ?: return@forEach
                val newStock = max(0.0, currentProd.currentStock - item.quantity)
                productDao.setStock(pid, newStock)
                stockAdjustmentDao.insert(
                    StockAdjustment(
                        productId = pid,
                        date = cleanedInvoice.date,
                        type = StockAdjustmentType.DEDUCT,
                        quantity = item.quantity,
                        reason = "Invoice #${cleanedInvoice.invoiceNumber}"
                    )
                )
                productDao.getProductByIdSync(pid)?.let { updatedProductsById[pid] = it }
            }
            val unpaidAmount = cleanedInvoice.grandTotal - cleanedInvoice.amountPaid
            if (cleanedInvoice.customerId != null && unpaidAmount != 0.0) {
                customerDao.updateOutstanding(cleanedInvoice.customerId, unpaidAmount)
            }
            val savedInvoice = cleanedInvoice.copy(id = invoiceId)
            cloudScope.launch {
                neonSyncManager?.pushInvoiceAndUpdatedStock(
                    savedInvoice,
                    resolvedItems,
                    updatedProductsById.values.toList()
                )
            }
        }
        invoiceId
    }

    suspend fun cancelInvoice(invoiceId: Long) = withContext(Dispatchers.IO) {
        val invoiceWithItems = invoiceDao.getInvoiceWithItemsSync(invoiceId) ?: return@withContext
        if (invoiceWithItems.invoice.isCancelled) return@withContext

        invoiceDao.cancelInvoice(invoiceId)

        val restoredProducts = mutableListOf<Product>()
        // Restore product stock and reduce customer outstanding
        invoiceWithItems.items.forEach { item ->
            val resolvedProductId = item.productId
                ?: productDao.getProductByNameSync(item.productName)?.id
            resolvedProductId?.let { pid ->
                productDao.updateStock(pid, item.quantity)
                stockAdjustmentDao.insert(
                    StockAdjustment(
                        productId = pid,
                        date = System.currentTimeMillis(),
                        type = StockAdjustmentType.ADD,
                        quantity = item.quantity,
                        reason = "Invoice #${invoiceWithItems.invoice.invoiceNumber} Cancelled"
                    )
                )
                productDao.getProductByIdSync(pid)?.let { restoredProducts += it }
            }
        }
        val unpaidAmount = invoiceWithItems.invoice.grandTotal - invoiceWithItems.invoice.amountPaid
        if (invoiceWithItems.invoice.customerId != null && unpaidAmount != 0.0) {
            customerDao.updateOutstanding(invoiceWithItems.invoice.customerId, -unpaidAmount)
        }
        cloudScope.launch {
            neonSyncManager?.pushInvoiceCancelled(invoiceWithItems.invoice, restoredProducts)
        }
    }

    suspend fun deleteInvoice(invoiceId: Long) = withContext(Dispatchers.IO) {
        val invoiceWithItems = invoiceDao.getInvoiceWithItemsSync(invoiceId) ?: return@withContext
        val restoredProducts = mutableListOf<Product>()

        // Restore product stock and customer balance only if the bill was not already cancelled
        if (!invoiceWithItems.invoice.isCancelled) {
            invoiceWithItems.items.forEach { item ->
                val resolvedProductId = item.productId
                    ?: productDao.getProductByNameSync(item.productName)?.id
                resolvedProductId?.let { pid ->
                    productDao.updateStock(pid, item.quantity)
                    stockAdjustmentDao.insert(
                        StockAdjustment(
                            productId = pid,
                            date = System.currentTimeMillis(),
                            type = StockAdjustmentType.ADD,
                            quantity = item.quantity,
                            reason = "Invoice #${invoiceWithItems.invoice.invoiceNumber} Deleted"
                        )
                    )
                    productDao.getProductByIdSync(pid)?.let { restoredProducts += it }
                }
            }
            val unpaidAmount = invoiceWithItems.invoice.grandTotal - invoiceWithItems.invoice.amountPaid
            if (invoiceWithItems.invoice.customerId != null && unpaidAmount != 0.0) {
                customerDao.updateOutstanding(invoiceWithItems.invoice.customerId, -unpaidAmount)
            }
        }

        invoiceItemDao.deleteItemsForInvoice(invoiceId)
        invoiceDao.deleteInvoice(invoiceWithItems.invoice)

        cloudScope.launch {
            neonSyncManager?.deleteInvoice(invoiceWithItems.invoice, restoredProducts)
        }
    }

    // --- Quotations ---
    fun getAllQuotations(): Flow<List<Quotation>> = quotationDao.getAllQuotations()
    fun getAllQuotationsWithItems(): Flow<List<QuotationWithItems>> = quotationDao.getAllQuotationsWithItems()
    fun getQuotationById(id: Long): Flow<Quotation?> = quotationDao.getQuotationById(id)
    fun getQuotationWithItems(id: Long): Flow<QuotationWithItems?> = quotationDao.getQuotationWithItems(id)
    suspend fun getQuotationWithItemsSync(id: Long): QuotationWithItems? = quotationDao.getQuotationWithItemsSync(id)

    suspend fun deleteQuotation(quotation: Quotation) = withContext(Dispatchers.IO) {
        quotationDao.deleteQuotation(quotation)
        cloudScope.launch { neonSyncManager?.deleteQuotation(quotation.quotationNumber) }
    }

    suspend fun generateNextQuotationNumber(): String = withContext(Dispatchers.IO) {
        val settings = settingsDao.getSettingsSync()
        val prefix = settings?.quotationPrefix ?: "QUO-2026-"
        val lastNum = quotationDao.getLastQuotationNumber()
        if (lastNum != null && lastNum.startsWith(prefix)) {
            val numericPart = lastNum.substringAfter(prefix).toIntOrNull() ?: 0
            "$prefix${String.format(Locale.US, "%04d", numericPart + 1)}"
        } else {
            "${prefix}0001"
        }
    }

    suspend fun createQuotation(quotation: Quotation, items: List<QuotationItem>): Long = withContext(Dispatchers.IO) {
        val resolvedCustomer = resolveOrSaveCustomerForDocument(
            customerId = quotation.customerId,
            rawName = quotation.customerName,
            rawMobile = quotation.customerMobile,
            rawAddress = quotation.customerAddress,
            rawGstin = quotation.customerGstin
        )
        val cleanedQuotation = quotation.copy(
            customerId = resolvedCustomer?.id ?: quotation.customerId,
            customerName = resolvedCustomer?.name
                ?: TextAutoCorrector.correctNameOrAddress(quotation.customerName).ifBlank { "Enquiry Customer" },
            customerMobile = resolvedCustomer?.mobile ?: quotation.customerMobile.trim(),
            customerAddress = resolvedCustomer?.address
                ?: TextAutoCorrector.correctNameOrAddress(quotation.customerAddress),
            customerGstin = resolvedCustomer?.gstin ?: quotation.customerGstin.trim().uppercase(Locale.US)
        )

        val quotationId = quotationDao.insertQuotation(cleanedQuotation)
        val syncedProductsById = linkedMapOf<Long, Product>()

        // Auto-create any missing products in inventory (without deducting stock for quotations)
        val resolvedItems = items.map { item ->
            val existingById = item.productId?.let { productDao.getProductByIdSync(it) }
            val resolvedProduct = existingById ?: resolveOrCreateProduct(
                rawName = item.productName,
                sellingPrice = item.rate,
                hsn = item.hsnCode,
                gstRate = item.gstRate,
                initialStock = 0.0,
                pushImmediately = false
            )
            syncedProductsById[resolvedProduct.id] = resolvedProduct
            item.copy(
                quotationId = quotationId,
                productId = resolvedProduct.id,
                productName = resolvedProduct.name,
                hsnCode = item.hsnCode.ifBlank { resolvedProduct.hsn }
            )
        }
        quotationItemDao.insertItems(resolvedItems)

        val savedQuotation = cleanedQuotation.copy(id = quotationId)
        cloudScope.launch {
            neonSyncManager?.pushQuotation(
                savedQuotation,
                resolvedItems,
                syncedProductsById.values.toList()
            )
        }
        quotationId
    }

    suspend fun updateQuotationStatus(quotationId: Long, status: QuotationStatus, convertedInvoiceId: Long? = null) = withContext(Dispatchers.IO) {
        quotationDao.updateStatus(quotationId, status, convertedInvoiceId)
        val quo = quotationDao.getQuotationWithItemsSync(quotationId)?.quotation
        if (quo != null) {
            cloudScope.launch { neonSyncManager?.pushQuotationStatus(quo.quotationNumber, status) }
        }
    }

    suspend fun convertQuotationToInvoice(quotationId: Long): Long = withContext(Dispatchers.IO) {
        val quotationWithItems = quotationDao.getQuotationWithItemsSync(quotationId)
            ?: throw IllegalStateException("Quotation not found")

        val invNumber = generateNextInvoiceNumber()
        val quo = quotationWithItems.quotation

        val newInvoice = Invoice(
            invoiceNumber = invNumber,
            date = System.currentTimeMillis(),
            customerId = quo.customerId,
            customerName = quo.customerName,
            customerMobile = quo.customerMobile,
            customerAddress = quo.customerAddress,
            customerGstin = quo.customerGstin,
            stateType = quo.stateType,
            subTotal = quo.subTotal,
            totalDiscount = quo.totalDiscount,
            cgstAmount = quo.cgstAmount,
            sgstAmount = quo.sgstAmount,
            igstAmount = quo.igstAmount,
            grandTotal = quo.grandTotal,
            amountPaid = 0.0,
            paymentStatus = PaymentStatus.UNPAID,
            paymentMode = "Cash",
            termsAndConditions = quo.termsAndConditions
        )

        val invoiceItems = quotationWithItems.items.map { qItem ->
            InvoiceItem(
                invoiceId = 0L,
                productId = qItem.productId,
                productName = qItem.productName,
                hsnCode = qItem.hsnCode,
                quantity = qItem.quantity,
                rate = qItem.rate,
                discountAmount = qItem.discountAmount,
                gstRate = qItem.gstRate,
                cgstAmount = qItem.cgstAmount,
                sgstAmount = qItem.sgstAmount,
                igstAmount = qItem.igstAmount,
                totalAmount = qItem.totalAmount
            )
        }

        val invoiceId = createInvoice(newInvoice, invoiceItems)
        updateQuotationStatus(quotationId, QuotationStatus.CONVERTED, invoiceId)
        invoiceId
    }

    // --- Purchases ---
    fun getAllPurchases(): Flow<List<PurchaseInvoice>> = purchaseDao.getAllPurchaseInvoices()
    fun getPurchasesBySupplier(supplierId: Long): Flow<List<PurchaseInvoice>> = purchaseDao.getPurchasesBySupplier(supplierId)
    fun getPurchaseWithItems(id: Long): Flow<PurchaseWithItems?> = purchaseDao.getPurchaseWithItems(id)
    suspend fun getPurchaseWithItemsSync(id: Long): PurchaseWithItems? = purchaseDao.getPurchaseWithItemsSync(id)

    suspend fun createPurchase(purchase: PurchaseInvoice, items: List<PurchaseItem>): Long = withContext(Dispatchers.IO) {
        val purchaseId = purchaseDao.insertPurchase(purchase)
        val updatedProductsById = linkedMapOf<Long, Product>()

        val resolvedItems = items.map { item ->
            val existingById = item.productId?.let { productDao.getProductByIdSync(it) }
            val resolvedProduct = existingById ?: resolveOrCreateProduct(
                rawName = item.productName,
                sellingPrice = item.purchasePrice,
                purchasePrice = item.purchasePrice,
                hsn = item.hsnCode,
                gstRate = item.gstRate,
                initialStock = 0.0,
                pushImmediately = false
            )
            item.copy(
                purchaseId = purchaseId,
                productId = resolvedProduct.id,
                productName = resolvedProduct.name
            )
        }
        purchaseItemDao.insertItems(resolvedItems)

        resolvedItems.forEach { item ->
            val pid = item.productId ?: return@forEach
            productDao.updateStock(pid, item.quantity)
            stockAdjustmentDao.insert(
                StockAdjustment(
                    productId = pid,
                    date = purchase.invoiceDate,
                    type = StockAdjustmentType.ADD,
                    quantity = item.quantity,
                    reason = "Purchase #${purchase.purchaseNumber}"
                )
            )
            productDao.getProductByIdSync(pid)?.let { updatedProductsById[pid] = it }
        }

        val unpaid = purchase.grandTotal - purchase.amountPaid
        if (purchase.supplierId != null && unpaid != 0.0) {
            supplierDao.updateOutstanding(purchase.supplierId, unpaid)
        }
        val savedPurchase = purchase.copy(id = purchaseId)
        cloudScope.launch {
            neonSyncManager?.pushPurchaseAndUpdatedStock(
                savedPurchase,
                resolvedItems,
                updatedProductsById.values.toList()
            )
        }
        purchaseId
    }

    // --- Expenses ---
    fun getAllExpenses(): Flow<List<Expense>> = expenseDao.getAllExpenses()
    fun getExpensesForDateRange(startDate: Long, endDate: Long): Flow<List<Expense>> = expenseDao.getExpenseListForDateRange(startDate, endDate)
    fun getExpensesByCategory(startDate: Long, endDate: Long): Flow<List<CategoryExpense>> = expenseDao.getExpensesByCategory(startDate, endDate)

    suspend fun saveExpense(expense: Expense): Long = withContext(Dispatchers.IO) {
        val cleaned = expense.copy(
            title = TextAutoCorrector.correctGeneralText(expense.title, titleCase = true).ifBlank { expense.title.trim() },
            category = TextAutoCorrector.correctGeneralText(expense.category, titleCase = true).ifBlank { "General" },
            notes = TextAutoCorrector.correctGeneralText(expense.notes)
        )
        val id = expenseDao.insert(cleaned)
        cloudScope.launch { neonSyncManager?.pushExpense(cleaned.copy(id = id)) }
        id
    }

    suspend fun deleteExpense(expense: Expense) = withContext(Dispatchers.IO) {
        expenseDao.delete(expense)
        cloudScope.launch { neonSyncManager?.deleteExpense(expense) }
    }

    // --- Customer Payments ---
    fun getCustomerPayments(customerId: Long): Flow<List<CustomerPayment>> = customerPaymentDao.getPaymentsForCustomer(customerId)
    suspend fun addCustomerPayment(payment: CustomerPayment): Long = withContext(Dispatchers.IO) {
        val id = customerPaymentDao.insert(payment)
        customerDao.updateOutstanding(payment.customerId, -payment.amountPaid)
        val customerName = customerDao.getCustomerByIdSync(payment.customerId)?.name ?: "Customer #${payment.customerId}"
        cloudScope.launch { neonSyncManager?.pushCustomerPayment(customerName, payment.copy(id = id)) }
        id
    }

    // --- Supplier Payments ---
    fun getSupplierPayments(supplierId: Long): Flow<List<SupplierPayment>> = supplierPaymentDao.getPaymentsForSupplier(supplierId)
    suspend fun addSupplierPayment(payment: SupplierPayment): Long = withContext(Dispatchers.IO) {
        val id = supplierPaymentDao.insert(payment)
        supplierDao.updateOutstanding(payment.supplierId, -payment.amountPaid)
        val supplierName = supplierDao.getSupplierByIdSync(payment.supplierId)?.name ?: "Supplier #${payment.supplierId}"
        cloudScope.launch { neonSyncManager?.pushSupplierPayment(supplierName, payment.copy(id = id)) }
        id
    }

    // --- Stock Adjustments & Direct Stock Management ---
    fun getStockAdjustmentsForProduct(productId: Long): Flow<List<StockAdjustment>> = stockAdjustmentDao.getAdjustmentsForProduct(productId)

    suspend fun addStockAdjustment(adjustment: StockAdjustment): Long = withContext(Dispatchers.IO) {
        val id = stockAdjustmentDao.insert(adjustment)
        val delta = if (adjustment.type == StockAdjustmentType.ADD) adjustment.quantity else -adjustment.quantity
        productDao.updateStock(adjustment.productId, delta)
        productDao.getProductByIdSync(adjustment.productId)?.let { updated ->
            cloudScope.launch { neonSyncManager?.pushProductAndStock(updated) }
        }
        id
    }

    suspend fun setExactStock(
        productId: Long,
        newStock: Double,
        reorderLevel: Double? = null,
        unitCost: Double? = null,
        reason: String = "Manual Stock Update"
    ) = withContext(Dispatchers.IO) {
        val current = productDao.getProductByIdSync(productId) ?: return@withContext
        val delta = newStock - current.currentStock
        val updated = current.copy(
            currentStock = newStock,
            lowStockThreshold = reorderLevel ?: current.lowStockThreshold,
            purchasePrice = unitCost ?: current.purchasePrice
        )
        productDao.update(updated)
        if (abs(delta) > 0.0001) {
            stockAdjustmentDao.insert(
                StockAdjustment(
                    productId = productId,
                    date = System.currentTimeMillis(),
                    type = if (delta >= 0) StockAdjustmentType.ADD else StockAdjustmentType.DEDUCT,
                    quantity = abs(delta),
                    reason = reason
                )
            )
        }
        cloudScope.launch { neonSyncManager?.pushProductAndStock(updated) }
    }

    // --- Dashboard Metrics & Reports Aggregates ---
    fun getDashboardMetrics(): Flow<DashboardMetrics> {
        val cal = Calendar.getInstance()
        val now = System.currentTimeMillis()

        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        val startOfDay = cal.timeInMillis

        cal.set(Calendar.DAY_OF_MONTH, 1)
        val startOfMonth = cal.timeInMillis

        val salesTodayFlow = invoiceDao.getSalesForDateRange(startOfDay, now)
        val salesMonthFlow = invoiceDao.getSalesForDateRange(startOfMonth, now)
        val purchasesMonthFlow = purchaseDao.getPurchasesForDateRange(startOfMonth, now)
        val expensesMonthFlow = expenseDao.getExpensesForDateRange(startOfMonth, now)
        val lowStockCountFlow = productDao.getLowStockCount()
        val customerOutstandingFlow = customerDao.getTotalOutstandingBalance()
        val supplierOutstandingFlow = supplierDao.getTotalOutstandingBalance()

        return combine<Any?, DashboardMetrics>(
            salesTodayFlow,
            salesMonthFlow,
            purchasesMonthFlow,
            expensesMonthFlow,
            lowStockCountFlow,
            customerOutstandingFlow,
            supplierOutstandingFlow
        ) { arrayOfValues ->
            val sToday = arrayOfValues[0] as? Double ?: 0.0
            val sMonth = arrayOfValues[1] as? Double ?: 0.0
            val pMonth = arrayOfValues[2] as? Double ?: 0.0
            val eMonth = arrayOfValues[3] as? Double ?: 0.0
            val lowStock = arrayOfValues[4] as? Int ?: 0
            val cOut = arrayOfValues[5] as? Double ?: 0.0
            val sOut = arrayOfValues[6] as? Double ?: 0.0
            val grossProfit = sMonth - pMonth
            val netProfit = grossProfit - eMonth

            DashboardMetrics(
                salesToday = sToday,
                salesThisMonth = sMonth,
                grossProfit = grossProfit,
                netProfit = netProfit,
                totalPurchases = pMonth,
                totalExpenses = eMonth,
                lowStockCount = lowStock,
                customerOutstandingTotal = cOut,
                supplierOutstandingTotal = sOut
            )
        }.flowOn(Dispatchers.IO)
    }
}

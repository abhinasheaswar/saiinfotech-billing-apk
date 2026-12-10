package com.example.myapplication.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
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
import com.example.myapplication.data.model.InvoiceWithItems
import com.example.myapplication.data.model.PurchaseWithItems
import com.example.myapplication.data.model.QuotationStatus
import com.example.myapplication.data.model.QuotationWithItems
import kotlinx.coroutines.flow.Flow

@Dao
interface CompanySettingsDao {
    @Query("SELECT * FROM company_settings WHERE id = 1 LIMIT 1")
    fun getSettings(): Flow<CompanySettings?>

    @Query("SELECT * FROM company_settings WHERE id = 1 LIMIT 1")
    suspend fun getSettingsSync(): CompanySettings?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(settings: CompanySettings)
}

@Dao
interface ProductDao {
    @Query("SELECT * FROM products ORDER BY name ASC")
    fun getAllProducts(): Flow<List<Product>>

    @Query("SELECT * FROM products WHERE id = :id LIMIT 1")
    fun getProductById(id: Long): Flow<Product?>

    @Query("SELECT * FROM products WHERE id = :id LIMIT 1")
    suspend fun getProductByIdSync(id: Long): Product?

    @Query("SELECT * FROM products WHERE name LIKE '%' || :query || '%' OR category LIKE '%' || :query || '%' OR hsn LIKE '%' || :query || '%' OR barcode = :query ORDER BY name ASC")
    fun searchProducts(query: String): Flow<List<Product>>

    @Query("SELECT * FROM products WHERE currentStock <= lowStockThreshold ORDER BY currentStock ASC")
    fun getLowStockProducts(): Flow<List<Product>>

    @Query("SELECT COUNT(*) FROM products WHERE currentStock <= lowStockThreshold")
    fun getLowStockCount(): Flow<Int>

    @Query("SELECT * FROM products WHERE barcode = :barcode LIMIT 1")
    suspend fun getProductByBarcode(barcode: String): Product?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(product: Product): Long

    @Update
    suspend fun update(product: Product)

    @Delete
    suspend fun delete(product: Product)

    @Query("SELECT * FROM products ORDER BY name ASC")
    suspend fun getAllProductsSync(): List<Product>

    @Query("SELECT * FROM products WHERE LOWER(TRIM(name)) = LOWER(TRIM(:name)) LIMIT 1")
    suspend fun getProductByNameSync(name: String): Product?

    @Query("UPDATE products SET currentStock = currentStock + :delta WHERE id = :productId")
    suspend fun updateStock(productId: Long, delta: Double)

    @Query("UPDATE products SET currentStock = :newStock WHERE id = :productId")
    suspend fun setStock(productId: Long, newStock: Double)
}

@Dao
interface CustomerDao {
    @Query("SELECT * FROM customers ORDER BY name ASC")
    fun getAllCustomers(): Flow<List<Customer>>

    @Query("SELECT * FROM customers WHERE id = :id LIMIT 1")
    fun getCustomerById(id: Long): Flow<Customer?>

    @Query("SELECT * FROM customers WHERE id = :id LIMIT 1")
    suspend fun getCustomerByIdSync(id: Long): Customer?

    @Query("SELECT * FROM customers WHERE name LIKE '%' || :query || '%' OR mobile LIKE '%' || :query || '%' OR gstin LIKE '%' || :query || '%' ORDER BY name ASC")
    fun searchCustomers(query: String): Flow<List<Customer>>

    @Query("SELECT SUM(outstandingBalance) FROM customers")
    fun getTotalOutstandingBalance(): Flow<Double?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(customer: Customer): Long

    @Update
    suspend fun update(customer: Customer)

    @Delete
    suspend fun delete(customer: Customer)

    @Query("SELECT * FROM customers ORDER BY name ASC")
    suspend fun getAllCustomersSync(): List<Customer>

    @Query("SELECT * FROM customers WHERE REPLACE(REPLACE(REPLACE(REPLACE(mobile, ' ', ''), '-', ''), '+', ''), '(', '') LIKE '%' || :digits || '%' ORDER BY name ASC LIMIT 10")
    suspend fun findCustomersByPhoneDigitsSync(digits: String): List<Customer>

    @Query("UPDATE customers SET outstandingBalance = outstandingBalance + :delta WHERE id = :customerId")
    suspend fun updateOutstanding(customerId: Long, delta: Double)
}

@Dao
interface SupplierDao {
    @Query("SELECT * FROM suppliers ORDER BY name ASC")
    fun getAllSuppliers(): Flow<List<Supplier>>

    @Query("SELECT * FROM suppliers WHERE id = :id LIMIT 1")
    fun getSupplierById(id: Long): Flow<Supplier?>

    @Query("SELECT * FROM suppliers WHERE id = :id LIMIT 1")
    suspend fun getSupplierByIdSync(id: Long): Supplier?

    @Query("SELECT * FROM suppliers WHERE name LIKE '%' || :query || '%' OR mobile LIKE '%' || :query || '%' OR gstin LIKE '%' || :query || '%' ORDER BY name ASC")
    fun searchSuppliers(query: String): Flow<List<Supplier>>

    @Query("SELECT SUM(outstandingBalance) FROM suppliers")
    fun getTotalOutstandingBalance(): Flow<Double?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(supplier: Supplier): Long

    @Update
    suspend fun update(supplier: Supplier)

    @Delete
    suspend fun delete(supplier: Supplier)

    @Query("SELECT * FROM suppliers ORDER BY name ASC")
    suspend fun getAllSuppliersSync(): List<Supplier>

    @Query("UPDATE suppliers SET outstandingBalance = outstandingBalance + :delta WHERE id = :supplierId")
    suspend fun updateOutstanding(supplierId: Long, delta: Double)
}

@Dao
interface InvoiceDao {
    @Query("SELECT * FROM invoices ORDER BY date DESC, id DESC")
    fun getAllInvoices(): Flow<List<Invoice>>

    @Query("SELECT * FROM invoices WHERE id = :id LIMIT 1")
    fun getInvoiceById(id: Long): Flow<Invoice?>

    @Query("SELECT * FROM invoices WHERE id = :id LIMIT 1")
    suspend fun getInvoiceByIdSync(id: Long): Invoice?

    @Transaction
    @Query("SELECT * FROM invoices WHERE id = :id LIMIT 1")
    fun getInvoiceWithItems(id: Long): Flow<InvoiceWithItems?>

    @Transaction
    @Query("SELECT * FROM invoices WHERE id = :id LIMIT 1")
    suspend fun getInvoiceWithItemsSync(id: Long): InvoiceWithItems?

    @Transaction
    @Query("SELECT * FROM invoices ORDER BY date DESC, id DESC")
    fun getAllInvoicesWithItems(): Flow<List<InvoiceWithItems>>

    @Query("SELECT * FROM invoices WHERE customerId = :customerId ORDER BY date DESC")
    fun getInvoicesByCustomer(customerId: Long): Flow<List<Invoice>>

    @Query("SELECT SUM(grandTotal) FROM invoices WHERE isCancelled = 0 AND date >= :startDate AND date <= :endDate")
    fun getSalesForDateRange(startDate: Long, endDate: Long): Flow<Double?>

    @Query("SELECT COUNT(*) FROM invoices WHERE isCancelled = 0 AND date >= :startDate AND date <= :endDate")
    fun getInvoiceCountForDateRange(startDate: Long, endDate: Long): Flow<Int>

    @Query("SELECT * FROM invoices WHERE date >= :startDate AND date <= :endDate ORDER BY date DESC")
    fun getInvoicesForDateRange(startDate: Long, endDate: Long): Flow<List<Invoice>>

    @Query("SELECT invoiceNumber FROM invoices ORDER BY id DESC LIMIT 1")
    suspend fun getLastInvoiceNumber(): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertInvoice(invoice: Invoice): Long

    @Update
    suspend fun updateInvoice(invoice: Invoice)

    @Delete
    suspend fun deleteInvoice(invoice: Invoice)

    @Transaction
    @Query("SELECT * FROM invoices ORDER BY date DESC, id DESC")
    suspend fun getAllInvoicesWithItemsSync(): List<InvoiceWithItems>

    @Query("SELECT * FROM invoices WHERE invoiceNumber = :invoiceNumber LIMIT 1")
    suspend fun getInvoiceByNumberSync(invoiceNumber: String): Invoice?

    @Query("UPDATE invoices SET isCancelled = 1 WHERE id = :invoiceId")
    suspend fun cancelInvoice(invoiceId: Long)
}

@Dao
interface InvoiceItemDao {
    @Query("SELECT * FROM invoice_items WHERE invoiceId = :invoiceId")
    fun getItemsForInvoice(invoiceId: Long): Flow<List<InvoiceItem>>

    @Query("SELECT * FROM invoice_items WHERE invoiceId = :invoiceId")
    suspend fun getItemsForInvoiceSync(invoiceId: Long): List<InvoiceItem>

    @Query("SELECT * FROM invoice_items WHERE invoiceId IN (SELECT id FROM invoices WHERE isCancelled = 0 AND date >= :startDate AND date <= :endDate)")
    suspend fun getItemsForDateRangeSync(startDate: Long, endDate: Long): List<InvoiceItem>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItems(items: List<InvoiceItem>)

    @Query("DELETE FROM invoice_items WHERE invoiceId = :invoiceId")
    suspend fun deleteItemsForInvoice(invoiceId: Long)
}

@Dao
interface QuotationDao {
    @Query("SELECT * FROM quotations ORDER BY date DESC, id DESC")
    fun getAllQuotations(): Flow<List<Quotation>>

    @Transaction
    @Query("SELECT * FROM quotations ORDER BY date DESC, id DESC")
    fun getAllQuotationsWithItems(): Flow<List<QuotationWithItems>>

    @Query("SELECT * FROM quotations WHERE id = :id LIMIT 1")
    fun getQuotationById(id: Long): Flow<Quotation?>

    @Transaction
    @Query("SELECT * FROM quotations WHERE id = :id LIMIT 1")
    fun getQuotationWithItems(id: Long): Flow<QuotationWithItems?>

    @Transaction
    @Query("SELECT * FROM quotations WHERE id = :id LIMIT 1")
    suspend fun getQuotationWithItemsSync(id: Long): QuotationWithItems?

    @Query("SELECT quotationNumber FROM quotations ORDER BY id DESC LIMIT 1")
    suspend fun getLastQuotationNumber(): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQuotation(quotation: Quotation): Long

    @Update
    suspend fun updateQuotation(quotation: Quotation)

    @Query("UPDATE quotations SET status = :status, convertedInvoiceId = :convertedInvoiceId WHERE id = :quotationId")
    suspend fun updateStatus(quotationId: Long, status: QuotationStatus, convertedInvoiceId: Long? = null)

    @Transaction
    @Query("SELECT * FROM quotations ORDER BY date DESC, id DESC")
    suspend fun getAllQuotationsWithItemsSync(): List<QuotationWithItems>

    @Query("SELECT * FROM quotations WHERE quotationNumber = :quotationNumber LIMIT 1")
    suspend fun getQuotationByNumberSync(quotationNumber: String): Quotation?

    @Delete
    suspend fun deleteQuotation(quotation: Quotation)
}

@Dao
interface QuotationItemDao {
    @Query("SELECT * FROM quotation_items WHERE quotationId = :quotationId")
    fun getItemsForQuotation(quotationId: Long): Flow<List<QuotationItem>>

    @Query("SELECT * FROM quotation_items WHERE quotationId = :quotationId")
    suspend fun getItemsForQuotationSync(quotationId: Long): List<QuotationItem>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItems(items: List<QuotationItem>)

    @Query("DELETE FROM quotation_items WHERE quotationId = :quotationId")
    suspend fun deleteItemsForQuotation(quotationId: Long)
}

@Dao
interface PurchaseInvoiceDao {
    @Query("SELECT * FROM purchase_invoices ORDER BY invoiceDate DESC, id DESC")
    fun getAllPurchaseInvoices(): Flow<List<PurchaseInvoice>>

    @Query("SELECT * FROM purchase_invoices WHERE id = :id LIMIT 1")
    fun getPurchaseInvoiceById(id: Long): Flow<PurchaseInvoice?>

    @Transaction
    @Query("SELECT * FROM purchase_invoices WHERE id = :id LIMIT 1")
    fun getPurchaseWithItems(id: Long): Flow<PurchaseWithItems?>

    @Transaction
    @Query("SELECT * FROM purchase_invoices WHERE id = :id LIMIT 1")
    suspend fun getPurchaseWithItemsSync(id: Long): PurchaseWithItems?

    @Query("SELECT * FROM purchase_invoices WHERE supplierId = :supplierId ORDER BY invoiceDate DESC")
    fun getPurchasesBySupplier(supplierId: Long): Flow<List<PurchaseInvoice>>

    @Query("SELECT SUM(grandTotal) FROM purchase_invoices WHERE invoiceDate >= :startDate AND invoiceDate <= :endDate")
    fun getPurchasesForDateRange(startDate: Long, endDate: Long): Flow<Double?>

    @Query("SELECT SUM(grandTotal) FROM purchase_invoices WHERE invoiceDate >= :startDate AND invoiceDate <= :endDate")
    suspend fun getPurchasesForDateRangeSync(startDate: Long, endDate: Long): Double?

    @Query("SELECT purchaseNumber FROM purchase_invoices ORDER BY id DESC LIMIT 1")
    suspend fun getLastPurchaseNumber(): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPurchase(purchase: PurchaseInvoice): Long

    @Update
    suspend fun updatePurchase(purchase: PurchaseInvoice)

    @Delete
    suspend fun deletePurchase(purchase: PurchaseInvoice)
}

@Dao
interface PurchaseItemDao {
    @Query("SELECT * FROM purchase_items WHERE purchaseId = :purchaseId")
    fun getItemsForPurchase(purchaseId: Long): Flow<List<PurchaseItem>>

    @Query("SELECT * FROM purchase_items WHERE purchaseId = :purchaseId")
    suspend fun getItemsForPurchaseSync(purchaseId: Long): List<PurchaseItem>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItems(items: List<PurchaseItem>)

    @Query("DELETE FROM purchase_items WHERE purchaseId = :purchaseId")
    suspend fun deleteItemsForPurchase(purchaseId: Long)
}

@Dao
interface ExpenseDao {
    @Query("SELECT * FROM expenses ORDER BY date DESC, id DESC")
    fun getAllExpenses(): Flow<List<Expense>>

    @Query("SELECT * FROM expenses WHERE id = :id LIMIT 1")
    fun getExpenseById(id: Long): Flow<Expense?>

    @Query("SELECT * FROM expenses WHERE date >= :startDate AND date <= :endDate ORDER BY date DESC")
    fun getExpenseListForDateRange(startDate: Long, endDate: Long): Flow<List<Expense>>

    @Query("SELECT SUM(amount) FROM expenses WHERE date >= :startDate AND date <= :endDate")
    fun getExpensesForDateRange(startDate: Long, endDate: Long): Flow<Double?>

    @Query("SELECT SUM(amount) FROM expenses WHERE date >= :startDate AND date <= :endDate")
    suspend fun getExpensesForDateRangeSync(startDate: Long, endDate: Long): Double?

    @Query("SELECT category, SUM(amount) as totalAmount FROM expenses WHERE date >= :startDate AND date <= :endDate GROUP BY category ORDER BY totalAmount DESC")
    fun getExpensesByCategory(startDate: Long, endDate: Long): Flow<List<CategoryExpense>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(expense: Expense): Long

    @Update
    suspend fun update(expense: Expense)

    @Query("SELECT * FROM expenses ORDER BY date DESC, id DESC")
    suspend fun getAllExpensesSync(): List<Expense>

    @Delete
    suspend fun delete(expense: Expense)
}

@Dao
interface CustomerPaymentDao {
    @Query("SELECT * FROM customer_payments WHERE customerId = :customerId ORDER BY date DESC")
    fun getPaymentsForCustomer(customerId: Long): Flow<List<CustomerPayment>>

    @Query("SELECT SUM(amountPaid) FROM customer_payments WHERE date >= :startDate AND date <= :endDate")
    fun getPaymentsForDateRange(startDate: Long, endDate: Long): Flow<Double?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(payment: CustomerPayment): Long

    @Delete
    suspend fun delete(payment: CustomerPayment)
}

@Dao
interface SupplierPaymentDao {
    @Query("SELECT * FROM supplier_payments WHERE supplierId = :supplierId ORDER BY date DESC")
    fun getPaymentsForSupplier(supplierId: Long): Flow<List<SupplierPayment>>

    @Query("SELECT SUM(amountPaid) FROM supplier_payments WHERE date >= :startDate AND date <= :endDate")
    fun getPaymentsForDateRange(startDate: Long, endDate: Long): Flow<Double?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(payment: SupplierPayment): Long

    @Delete
    suspend fun delete(payment: SupplierPayment)
}

@Dao
interface StockAdjustmentDao {
    @Query("SELECT * FROM stock_adjustments WHERE productId = :productId ORDER BY date DESC")
    fun getAdjustmentsForProduct(productId: Long): Flow<List<StockAdjustment>>

    @Query("SELECT * FROM stock_adjustments ORDER BY date DESC")
    fun getAllAdjustments(): Flow<List<StockAdjustment>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(adjustment: StockAdjustment): Long
}

@Dao
interface PrinterDao {
    @Query("SELECT * FROM printers ORDER BY isDefault DESC, name ASC")
    fun getAllPrinters(): Flow<List<PrinterConfig>>

    @Query("SELECT * FROM printers WHERE isDefault = 1 LIMIT 1")
    fun getDefaultPrinter(): Flow<PrinterConfig?>

    @Query("SELECT * FROM printers WHERE isDefault = 1 LIMIT 1")
    suspend fun getDefaultPrinterSync(): PrinterConfig?

    @Query("SELECT * FROM printers WHERE id = :id LIMIT 1")
    suspend fun getPrinterByIdSync(id: Long): PrinterConfig?

    @Query("SELECT COUNT(*) FROM printers")
    suspend fun getPrinterCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(printer: PrinterConfig): Long

    @Update
    suspend fun update(printer: PrinterConfig)

    @Delete
    suspend fun delete(printer: PrinterConfig)

    @Query("UPDATE printers SET isDefault = 0")
    suspend fun clearDefaultFlags()

    @Query("UPDATE printers SET isDefault = 1 WHERE id = :printerId")
    suspend fun markAsDefault(printerId: Long)

    @Transaction
    suspend fun setDefaultPrinter(printerId: Long) {
        clearDefaultFlags()
        markAsDefault(printerId)
    }
}

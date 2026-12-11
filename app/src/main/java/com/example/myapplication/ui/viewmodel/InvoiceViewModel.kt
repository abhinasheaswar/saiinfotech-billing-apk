package com.example.myapplication.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.data.entity.CompanySettings
import com.example.myapplication.data.entity.Customer
import com.example.myapplication.data.entity.Invoice
import com.example.myapplication.data.entity.InvoiceItem
import com.example.myapplication.data.entity.Product
import com.example.myapplication.data.model.InvoiceWithItems
import com.example.myapplication.data.model.PaymentStatus
import com.example.myapplication.data.model.StateType
import com.example.myapplication.data.repository.BillingRepository
import com.example.myapplication.util.BarcodeLabelGenerator
import com.example.myapplication.util.InvoicePdfGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max

data class BillDraftItem(
    val localId: Long,
    val productId: Long? = null,
    val productName: String,
    val hsnCode: String = "",
    val quantity: Double = 1.0,
    val rate: Double = 0.0,
    val discountAmount: Double = 0.0,
    val gstRate: Double = 18.0
) {
    val taxableAmount: Double
        get() = max(0.0, (quantity * rate) - discountAmount)

    fun gstAmount(): Double = taxableAmount * (gstRate / 100.0)

    fun lineTotal(): Double = taxableAmount + gstAmount()
}

data class BillDraftHeader(
    val invoiceNumber: String = "",
    val customerId: Long? = null,
    val customerName: String = "",
    val customerMobile: String = "",
    val customerAddress: String = "",
    val customerGstin: String = "",
    val isGstBill: Boolean = true,
    val stateType: StateType = StateType.INTRA_STATE,
    val paymentMode: String = "Cash",
    val amountPaidText: String = "",
    val notes: String = ""
)

sealed interface BarcodeCartResult {
    data class Added(
        val product: Product,
        val newQuantity: Double,
        val scannedCode: String
    ) : BarcodeCartResult

    data class NotFound(val scannedCode: String) : BarcodeCartResult
}

class InvoiceViewModel(
    private val repository: BillingRepository
) : ViewModel() {

    private val nextCartLocalId = AtomicLong(1L)

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _userMessage = MutableStateFlow<String?>(null)
    val userMessage: StateFlow<String?> = _userMessage.asStateFlow()

    private val _cartItems = MutableStateFlow<List<BillDraftItem>>(emptyList())
    val cartItems: StateFlow<List<BillDraftItem>> = _cartItems.asStateFlow()

    private val _draftHeader = MutableStateFlow(BillDraftHeader())
    val draftHeader: StateFlow<BillDraftHeader> = _draftHeader.asStateFlow()

    val invoices: StateFlow<List<InvoiceWithItems>> = combine(
        repository.getAllInvoicesWithItems(),
        _searchQuery
    ) { list, query ->
        if (query.isBlank()) {
            list
        } else {
            list.filter {
                it.invoice.invoiceNumber.contains(query, ignoreCase = true) ||
                    it.invoice.customerName.contains(query, ignoreCase = true)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val products: StateFlow<List<Product>> = repository.getAllProducts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val customers: StateFlow<List<Customer>> = repository.getAllCustomers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val companySettings: StateFlow<CompanySettings?> = repository.getSettings()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
    }

    fun updateDraftHeader(transform: (BillDraftHeader) -> BillDraftHeader) {
        _draftHeader.update(transform)
    }

    fun addProductToCart(product: Product, quantity: Double = 1.0): Double {
        val safeQty = if (quantity > 0.0) quantity else 1.0
        var resultingQty = safeQty
        _cartItems.update { current ->
            val existingIndex = current.indexOfFirst { it.productId != null && it.productId == product.id }
            if (existingIndex >= 0) {
                val existing = current[existingIndex]
                resultingQty = existing.quantity + safeQty
                current.toMutableList().apply {
                    this[existingIndex] = existing.copy(quantity = resultingQty)
                }
            } else {
                resultingQty = safeQty
                current + BillDraftItem(
                    localId = nextCartLocalId.getAndIncrement(),
                    productId = product.id,
                    productName = product.name,
                    hsnCode = product.hsn,
                    quantity = safeQty,
                    rate = product.sellingPrice,
                    discountAmount = 0.0,
                    gstRate = product.gstRate
                )
            }
        }
        return resultingQty
    }

    fun decrementCartProduct(productId: Long) {
        _cartItems.update { current ->
            val index = current.indexOfFirst { it.productId == productId }
            if (index < 0) return@update current
            val existing = current[index]
            val mutable = current.toMutableList()
            if (existing.quantity <= 1.0) {
                mutable.removeAt(index)
            } else {
                mutable[index] = existing.copy(quantity = existing.quantity - 1.0)
            }
            mutable
        }
    }

    fun addOrMergeCustomItemToCart(
        product: Product,
        hsn: String,
        qty: Double,
        rate: Double,
        discount: Double,
        gstRate: Double
    ) {
        _cartItems.update { current ->
            val existingIndex = current.indexOfFirst { it.productId != null && it.productId == product.id }
            if (existingIndex >= 0) {
                val existing = current[existingIndex]
                current.toMutableList().apply {
                    this[existingIndex] = existing.copy(
                        quantity = existing.quantity + qty,
                        rate = if (rate > 0.0) rate else existing.rate,
                        discountAmount = existing.discountAmount + discount
                    )
                }
            } else {
                current + BillDraftItem(
                    localId = nextCartLocalId.getAndIncrement(),
                    productId = product.id,
                    productName = product.name,
                    hsnCode = hsn.ifBlank { product.hsn },
                    quantity = qty,
                    rate = if (rate > 0.0) rate else product.sellingPrice,
                    discountAmount = discount,
                    gstRate = gstRate
                )
            }
        }
    }

    fun updateCartItem(localId: Long, updated: BillDraftItem) {
        _cartItems.update { current ->
            current.map { if (it.localId == localId) updated else it }
        }
    }

    fun removeCartItem(localId: Long) {
        _cartItems.update { current -> current.filterNot { it.localId == localId } }
    }

    fun clearCart() {
        _cartItems.value = emptyList()
    }

    fun resetBillDraft() {
        _cartItems.value = emptyList()
        _draftHeader.value = BillDraftHeader()
    }

    suspend fun addProductByBarcodeToCart(rawCode: String): BarcodeCartResult =
        withContext(Dispatchers.IO) {
            val clean = rawCode.trim()
            if (clean.isBlank()) return@withContext BarcodeCartResult.NotFound("")

            val directMatch = repository.getProductByBarcode(clean)
            val matched = directMatch ?: products.value.firstOrNull { product ->
                product.barcode?.trim().equals(clean, ignoreCase = true) ||
                    BarcodeLabelGenerator.resolveOrGenerateBarcode(product).equals(clean, ignoreCase = true)
            } ?: products.value.firstOrNull { product ->
                product.name.trim().equals(clean, ignoreCase = true)
            }

            if (matched != null) {
                val newQty = addProductToCart(matched, 1.0)
                BarcodeCartResult.Added(
                    product = matched,
                    newQuantity = newQty,
                    scannedCode = clean
                )
            } else {
                BarcodeCartResult.NotFound(clean)
            }
        }

    suspend fun getNextInvoiceNumber(): String = repository.generateNextInvoiceNumber()

    suspend fun getInvoiceWithItems(id: Long): InvoiceWithItems? = repository.getInvoiceWithItemsSync(id)

    suspend fun findCustomerByPhone(phone: String): Customer? = repository.findCustomerByPhone(phone)

    fun resolveOrCreateProductForBill(
        rawName: String,
        hsn: String,
        rate: Double,
        gstRate: Double,
        initialStock: Double,
        onResolved: (Product, Boolean) -> Unit
    ) {
        viewModelScope.launch {
            try {
                val existingBefore = products.value.map { it.id }.toSet()
                val product = repository.resolveOrCreateProduct(
                    rawName = rawName,
                    sellingPrice = rate,
                    hsn = hsn,
                    gstRate = gstRate,
                    initialStock = initialStock,
                    pushImmediately = true
                )
                val wasCreated = product.id !in existingBefore
                if (wasCreated) {
                    _userMessage.value = "New product '${product.name}' added to Inventory & synced!"
                }
                onResolved(product, wasCreated)
            } catch (e: Exception) {
                _userMessage.value = "Error adding product: ${e.localizedMessage}"
            }
        }
    }

    fun addNewCustomer(
        name: String,
        mobile: String,
        address: String,
        gstin: String,
        onAdded: (Customer) -> Unit
    ) {
        viewModelScope.launch {
            try {
                if (name.isBlank()) {
                    _userMessage.value = "Customer name is required."
                    return@launch
                }
                val newCustomer = Customer(
                    name = name.trim(),
                    mobile = mobile.trim(),
                    address = address.trim(),
                    gstin = gstin.trim()
                )
                val id = repository.saveCustomer(newCustomer)
                val saved = newCustomer.copy(id = id)
                _userMessage.value = "Customer '${saved.name}' added!"
                onAdded(saved)
            } catch (e: Exception) {
                _userMessage.value = "Error adding customer: ${e.localizedMessage}"
            }
        }
    }

    fun saveInvoice(
        invoiceNumber: String,
        customerId: Long?,
        customerName: String,
        customerMobile: String,
        customerAddress: String,
        customerGstin: String,
        stateType: StateType,
        draftItems: List<BillDraftItem>,
        amountPaid: Double,
        paymentMode: String,
        notes: String,
        onSaved: (InvoiceWithItems) -> Unit
    ) {
        viewModelScope.launch {
            try {
                if (draftItems.isEmpty()) {
                    _userMessage.value = "Please add at least one item to the bill."
                    return@launch
                }
                val finalNumber = invoiceNumber.trim().ifBlank { repository.generateNextInvoiceNumber() }
                val finalCustomer = customerName.trim().ifBlank { "Walk-in Customer" }

                var subTotal = 0.0
                var totalDiscount = 0.0
                var totalCgst = 0.0
                var totalSgst = 0.0
                var totalIgst = 0.0

                val invoiceItems = draftItems.map { draft ->
                    val gross = draft.quantity * draft.rate
                    val discount = draft.discountAmount.coerceIn(0.0, gross)
                    val taxable = max(0.0, gross - discount)
                    val gst = taxable * (draft.gstRate / 100.0)
                    val cgst = if (stateType == StateType.INTRA_STATE) gst / 2.0 else 0.0
                    val sgst = if (stateType == StateType.INTRA_STATE) gst / 2.0 else 0.0
                    val igst = if (stateType == StateType.INTER_STATE) gst else 0.0
                    val total = taxable + gst

                    subTotal += gross
                    totalDiscount += discount
                    totalCgst += cgst
                    totalSgst += sgst
                    totalIgst += igst

                    InvoiceItem(
                        invoiceId = 0L,
                        productId = draft.productId,
                        productName = draft.productName.trim(),
                        hsnCode = draft.hsnCode.trim(),
                        quantity = draft.quantity,
                        rate = draft.rate,
                        discountAmount = discount,
                        gstRate = draft.gstRate,
                        cgstAmount = cgst,
                        sgstAmount = sgst,
                        igstAmount = igst,
                        totalAmount = total
                    )
                }

                val grandTotal = max(0.0, subTotal - totalDiscount) + totalCgst + totalSgst + totalIgst
                val safePaid = amountPaid.coerceIn(0.0, grandTotal)
                val paymentStatus = when {
                    safePaid >= grandTotal - 0.01 -> PaymentStatus.PAID
                    safePaid > 0.0 -> PaymentStatus.PARTIAL
                    else -> PaymentStatus.UNPAID
                }

                val settings = repository.getSettingsSync()
                val invoice = Invoice(
                    invoiceNumber = finalNumber,
                    date = System.currentTimeMillis(),
                    customerId = customerId,
                    customerName = finalCustomer,
                    customerMobile = customerMobile.trim(),
                    customerAddress = customerAddress.trim(),
                    customerGstin = customerGstin.trim(),
                    stateType = stateType,
                    subTotal = subTotal,
                    totalDiscount = totalDiscount,
                    cgstAmount = totalCgst,
                    sgstAmount = totalSgst,
                    igstAmount = totalIgst,
                    grandTotal = grandTotal,
                    amountPaid = safePaid,
                    paymentStatus = paymentStatus,
                    paymentMode = paymentMode.ifBlank { "Cash" },
                    notes = notes.trim(),
                    termsAndConditions = settings?.termsAndConditions.orEmpty()
                )

                val savedId = repository.createInvoice(invoice, invoiceItems)
                val savedWithItems = repository.getInvoiceWithItemsSync(savedId)
                    ?: InvoiceWithItems(
                        invoice = invoice.copy(id = savedId),
                        items = invoiceItems.map { it.copy(invoiceId = savedId) }
                    )

                resetBillDraft()
                _userMessage.value = "Bill $finalNumber saved!"
                onSaved(savedWithItems)
            } catch (e: Exception) {
                _userMessage.value = "Error saving bill: ${e.localizedMessage}"
            }
        }
    }

    fun cancelInvoice(invoiceId: Long) {
        viewModelScope.launch {
            try {
                repository.cancelInvoice(invoiceId)
                _userMessage.value = "Bill cancelled and stock restored."
            } catch (e: Exception) {
                _userMessage.value = "Error cancelling bill: ${e.localizedMessage}"
            }
        }
    }

    fun deleteInvoice(invoiceId: Long, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            try {
                repository.deleteInvoice(invoiceId)
                _userMessage.value = "Bill deleted from device & cloud."
                onDeleted()
            } catch (e: Exception) {
                _userMessage.value = "Error deleting bill: ${e.localizedMessage}"
            }
        }
    }

    fun generateAndOpenPdf(context: Context, invoiceWithItems: InvoiceWithItems) {
        viewModelScope.launch {
            try {
                val pdfFile = generatePdfFile(context, invoiceWithItems)
                val opened = InvoicePdfGenerator.openPdf(context, pdfFile)
                _userMessage.value = if (opened) {
                    "PDF generated: ${pdfFile.name}"
                } else {
                    "PDF saved. Choose an app to view or share."
                }
            } catch (e: Exception) {
                _userMessage.value = "Failed to generate PDF: ${e.localizedMessage}"
            }
        }
    }

    fun generateAndSharePdf(context: Context, invoiceWithItems: InvoiceWithItems) {
        viewModelScope.launch {
            try {
                val pdfFile = generatePdfFile(context, invoiceWithItems)
                InvoicePdfGenerator.sharePdf(context, pdfFile, invoiceWithItems.invoice.invoiceNumber)
            } catch (e: Exception) {
                _userMessage.value = "Failed to share PDF: ${e.localizedMessage}"
            }
        }
    }

    suspend fun generatePdfFile(context: Context, invoiceWithItems: InvoiceWithItems): File =
        withContext(Dispatchers.IO) {
            val settings = repository.getSettingsSync()
            InvoicePdfGenerator.generateInvoicePdf(context, invoiceWithItems, settings)
        }

    fun clearUserMessage() {
        _userMessage.value = null
    }
}

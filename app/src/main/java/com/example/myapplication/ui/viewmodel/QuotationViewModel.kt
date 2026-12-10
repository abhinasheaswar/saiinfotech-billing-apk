package com.example.myapplication.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.data.entity.CompanySettings
import com.example.myapplication.data.entity.Customer
import com.example.myapplication.data.entity.Product
import com.example.myapplication.data.entity.Quotation
import com.example.myapplication.data.entity.QuotationItem
import com.example.myapplication.data.model.QuotationStatus
import com.example.myapplication.data.model.QuotationWithItems
import com.example.myapplication.data.model.StateType
import com.example.myapplication.data.repository.BillingRepository
import com.example.myapplication.util.InvoicePdfGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max

class QuotationViewModel(
    private val repository: BillingRepository
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedStatus = MutableStateFlow<QuotationStatus?>(null)
    val selectedStatus: StateFlow<QuotationStatus?> = _selectedStatus.asStateFlow()

    private val _userMessage = MutableStateFlow<String?>(null)
    val userMessage: StateFlow<String?> = _userMessage.asStateFlow()

    val quotations: StateFlow<List<QuotationWithItems>> = combine(
        repository.getAllQuotationsWithItems(),
        _searchQuery,
        _selectedStatus
    ) { list, query, status ->
        list.filter { item ->
            val matchesStatus = status == null || item.quotation.status == status
            val matchesQuery = query.isBlank() ||
                item.quotation.quotationNumber.contains(query, ignoreCase = true) ||
                item.quotation.customerName.contains(query, ignoreCase = true)
            matchesStatus && matchesQuery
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

    fun onStatusFilterChanged(status: QuotationStatus?) {
        _selectedStatus.value = status
    }

    suspend fun getNextQuotationNumber(): String = repository.generateNextQuotationNumber()

    suspend fun findCustomerByPhone(phone: String): Customer? = repository.findCustomerByPhone(phone)

    fun resolveOrCreateProductForQuotation(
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

    fun saveQuotation(
        quotationNumber: String,
        customerId: Long?,
        customerName: String,
        customerMobile: String,
        customerAddress: String,
        customerGstin: String,
        stateType: StateType,
        validityDays: Int,
        draftItems: List<BillDraftItem>,
        termsAndConditions: String,
        onSaved: (QuotationWithItems) -> Unit
    ) {
        viewModelScope.launch {
            try {
                if (draftItems.isEmpty()) {
                    _userMessage.value = "Please add at least one item to the quotation."
                    return@launch
                }
                val finalNumber = quotationNumber.trim().ifBlank { repository.generateNextQuotationNumber() }
                val finalCustomer = customerName.trim().ifBlank { "Enquiry Customer" }

                var subTotal = 0.0
                var totalDiscount = 0.0
                var totalCgst = 0.0
                var totalSgst = 0.0
                var totalIgst = 0.0

                val quotationItems = draftItems.map { draft ->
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

                    QuotationItem(
                        quotationId = 0L,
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
                val now = System.currentTimeMillis()
                val validityMillis = now + (validityDays.coerceAtLeast(1) * 24L * 60L * 60L * 1000L)
                val settings = repository.getSettingsSync()

                val quotation = Quotation(
                    quotationNumber = finalNumber,
                    date = now,
                    validityDate = validityMillis,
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
                    status = QuotationStatus.PENDING,
                    termsAndConditions = termsAndConditions.trim().ifBlank { settings?.termsAndConditions.orEmpty() }
                )

                val savedId = repository.createQuotation(quotation, quotationItems)
                val savedWithItems = repository.getQuotationWithItemsSync(savedId)
                    ?: QuotationWithItems(
                        quotation = quotation.copy(id = savedId),
                        items = quotationItems.map { it.copy(quotationId = savedId) }
                    )

                _userMessage.value = "Quotation $finalNumber saved!"
                onSaved(savedWithItems)
            } catch (e: Exception) {
                _userMessage.value = "Error saving quotation: ${e.localizedMessage}"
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

    fun updateStatus(quotationId: Long, status: QuotationStatus) {
        viewModelScope.launch {
            try {
                repository.updateQuotationStatus(quotationId, status)
                _userMessage.value = "Quotation marked as ${status.name.lowercase().replaceFirstChar { it.uppercase() }}."
            } catch (e: Exception) {
                _userMessage.value = "Error updating status: ${e.localizedMessage}"
            }
        }
    }

    fun convertToInvoice(quotationId: Long, onConverted: () -> Unit = {}) {
        viewModelScope.launch {
            try {
                repository.convertQuotationToInvoice(quotationId)
                _userMessage.value = "Quotation converted to Bill! Stock updated."
                onConverted()
            } catch (e: Exception) {
                _userMessage.value = "Error converting quotation: ${e.localizedMessage}"
            }
        }
    }

    fun deleteQuotation(quotation: Quotation) {
        viewModelScope.launch {
            try {
                repository.deleteQuotation(quotation)
                _userMessage.value = "Quotation deleted."
            } catch (e: Exception) {
                _userMessage.value = "Error deleting quotation: ${e.localizedMessage}"
            }
        }
    }

    fun generateAndOpenPdf(context: Context, quotationWithItems: QuotationWithItems) {
        viewModelScope.launch {
            try {
                val pdfFile = generatePdfFile(context, quotationWithItems)
                val opened = InvoicePdfGenerator.openPdf(context, pdfFile)
                _userMessage.value = if (opened) {
                    "Quotation PDF generated: ${pdfFile.name}"
                } else {
                    "Quotation PDF saved. Choose an app to view or share."
                }
            } catch (e: Exception) {
                _userMessage.value = "Failed to generate PDF: ${e.localizedMessage}"
            }
        }
    }

    fun generateAndSharePdf(context: Context, quotationWithItems: QuotationWithItems) {
        viewModelScope.launch {
            try {
                val pdfFile = generatePdfFile(context, quotationWithItems)
                InvoicePdfGenerator.sharePdf(context, pdfFile, quotationWithItems.quotation.quotationNumber)
            } catch (e: Exception) {
                _userMessage.value = "Failed to share PDF: ${e.localizedMessage}"
            }
        }
    }

    private suspend fun generatePdfFile(context: Context, quotationWithItems: QuotationWithItems): File =
        withContext(Dispatchers.IO) {
            val settings = repository.getSettingsSync()
            InvoicePdfGenerator.generateQuotationPdf(context, quotationWithItems, settings)
        }

    fun clearUserMessage() {
        _userMessage.value = null
    }
}

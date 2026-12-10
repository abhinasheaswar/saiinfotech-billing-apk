package com.example.myapplication.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.data.entity.PurchaseInvoice
import com.example.myapplication.data.entity.Supplier
import com.example.myapplication.data.entity.SupplierPayment
import com.example.myapplication.data.repository.BillingRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SupplierViewModel(
    private val repository: BillingRepository
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedSupplierId = MutableStateFlow<Long?>(null)
    val selectedSupplierId: StateFlow<Long?> = _selectedSupplierId.asStateFlow()

    private val _userMessage = MutableStateFlow<String?>(null)
    val userMessage: StateFlow<String?> = _userMessage.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val suppliers: StateFlow<List<Supplier>> = _searchQuery.flatMapLatest { query ->
        if (query.isNotBlank()) {
            repository.searchSuppliers(query)
        } else {
            repository.getAllSuppliers()
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val totalOutstandingBalance: StateFlow<Double> = repository.getTotalSupplierOutstanding()
        .map { it ?: 0.0 }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

    @OptIn(ExperimentalCoroutinesApi::class)
    val selectedSupplier: StateFlow<Supplier?> = _selectedSupplierId.flatMapLatest { id ->
        if (id != null) repository.getSupplierById(id) else flowOf(null)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val supplierPurchases: StateFlow<List<PurchaseInvoice>> = _selectedSupplierId.flatMapLatest { id ->
        if (id != null) repository.getPurchasesBySupplier(id) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val supplierPayments: StateFlow<List<SupplierPayment>> = _selectedSupplierId.flatMapLatest { id ->
        if (id != null) repository.getSupplierPayments(id) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
    }

    fun selectSupplier(supplierId: Long?) {
        _selectedSupplierId.value = supplierId
    }

    fun saveSupplier(supplier: Supplier, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            try {
                if (supplier.id == 0L) {
                    val newSupp = supplier.copy(outstandingBalance = supplier.openingBalance)
                    repository.saveSupplier(newSupp)
                    _userMessage.value = "Supplier added successfully!"
                } else {
                    repository.updateSupplier(supplier)
                    _userMessage.value = "Supplier updated successfully!"
                }
                onComplete()
            } catch (e: Exception) {
                _userMessage.value = "Error saving supplier: ${e.localizedMessage}"
            }
        }
    }

    fun deleteSupplier(supplier: Supplier) {
        viewModelScope.launch {
            try {
                repository.deleteSupplier(supplier)
                _userMessage.value = "Supplier deleted!"
            } catch (e: Exception) {
                _userMessage.value = "Error deleting supplier: ${e.localizedMessage}"
            }
        }
    }

    fun recordSupplierPayment(supplierId: Long, amountPaid: Double, paymentMode: String, notes: String, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            try {
                if (amountPaid <= 0.0) {
                    _userMessage.value = "Please enter a valid payment amount."
                    return@launch
                }
                val payment = SupplierPayment(
                    supplierId = supplierId,
                    date = System.currentTimeMillis(),
                    amountPaid = amountPaid,
                    paymentMode = paymentMode,
                    notes = notes
                )
                repository.addSupplierPayment(payment)
                _userMessage.value = "Payment recorded successfully!"
                onComplete()
            } catch (e: Exception) {
                _userMessage.value = "Error recording payment: ${e.localizedMessage}"
            }
        }
    }

    fun clearUserMessage() {
        _userMessage.value = null
    }
}

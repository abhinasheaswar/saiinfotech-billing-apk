package com.example.myapplication.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.data.entity.Customer
import com.example.myapplication.data.entity.CustomerPayment
import com.example.myapplication.data.entity.Invoice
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

class CustomerViewModel(
    private val repository: BillingRepository
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedCustomerId = MutableStateFlow<Long?>(null)
    val selectedCustomerId: StateFlow<Long?> = _selectedCustomerId.asStateFlow()

    private val _userMessage = MutableStateFlow<String?>(null)
    val userMessage: StateFlow<String?> = _userMessage.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val customers: StateFlow<List<Customer>> = _searchQuery.flatMapLatest { query ->
        if (query.isNotBlank()) {
            repository.searchCustomers(query)
        } else {
            repository.getAllCustomers()
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val totalOutstandingBalance: StateFlow<Double> = repository.getTotalCustomerOutstanding()
        .map { it ?: 0.0 }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

    @OptIn(ExperimentalCoroutinesApi::class)
    val selectedCustomer: StateFlow<Customer?> = _selectedCustomerId.flatMapLatest { id ->
        if (id != null) repository.getCustomerById(id) else flowOf(null)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val customerInvoices: StateFlow<List<Invoice>> = _selectedCustomerId.flatMapLatest { id ->
        if (id != null) repository.getInvoicesByCustomer(id) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val customerPayments: StateFlow<List<CustomerPayment>> = _selectedCustomerId.flatMapLatest { id ->
        if (id != null) repository.getCustomerPayments(id) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
    }

    fun selectCustomer(customerId: Long?) {
        _selectedCustomerId.value = customerId
    }

    fun saveCustomer(customer: Customer, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            try {
                if (customer.id == 0L) {
                    val newCust = customer.copy(outstandingBalance = customer.openingBalance)
                    repository.saveCustomer(newCust)
                    _userMessage.value = "Customer added successfully!"
                } else {
                    repository.updateCustomer(customer)
                    _userMessage.value = "Customer updated successfully!"
                }
                onComplete()
            } catch (e: Exception) {
                _userMessage.value = "Error saving customer: ${e.localizedMessage}"
            }
        }
    }

    fun deleteCustomer(customer: Customer) {
        viewModelScope.launch {
            try {
                repository.deleteCustomer(customer)
                _userMessage.value = "Customer deleted!"
            } catch (e: Exception) {
                _userMessage.value = "Error deleting customer: ${e.localizedMessage}"
            }
        }
    }

    fun recordCustomerPayment(customerId: Long, amountPaid: Double, paymentMode: String, notes: String, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            try {
                if (amountPaid <= 0.0) {
                    _userMessage.value = "Please enter a valid payment amount."
                    return@launch
                }
                val payment = CustomerPayment(
                    customerId = customerId,
                    date = System.currentTimeMillis(),
                    amountPaid = amountPaid,
                    paymentMode = paymentMode,
                    notes = notes
                )
                repository.addCustomerPayment(payment)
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

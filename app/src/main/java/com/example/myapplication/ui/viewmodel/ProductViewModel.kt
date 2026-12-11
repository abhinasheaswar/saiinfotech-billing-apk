package com.example.myapplication.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.data.entity.CompanySettings
import com.example.myapplication.data.entity.Product
import com.example.myapplication.data.entity.StockAdjustment
import com.example.myapplication.data.model.StockAdjustmentType
import com.example.myapplication.data.remote.CloudSyncState
import com.example.myapplication.data.repository.BillingRepository
import com.example.myapplication.util.BarcodeLabelGenerator
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ProductViewModel(
    private val repository: BillingRepository
) : ViewModel() {

    val cloudSyncState: StateFlow<CloudSyncState> = repository.cloudSyncState

    val companySettings: StateFlow<CompanySettings?> = repository.getSettings()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedCategory = MutableStateFlow<String?>(null)
    val selectedCategory: StateFlow<String?> = _selectedCategory.asStateFlow()

    private val _scannedBarcode = MutableStateFlow<String?>(null)
    val scannedBarcode: StateFlow<String?> = _scannedBarcode.asStateFlow()

    private val _userMessage = MutableStateFlow<String?>(null)
    val userMessage: StateFlow<String?> = _userMessage.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val products: StateFlow<List<Product>> = combine(_searchQuery, _selectedCategory) { query, category ->
        Pair(query, category)
    }.flatMapLatest { (query, _) ->
        if (query.isNotBlank()) {
            repository.searchProducts(query)
        } else {
            repository.getAllProducts()
        }
    }.combine(_selectedCategory) { list, category ->
        if (category.isNullOrBlank() || category == "All") {
            list
        } else {
            list.filter { it.category.equals(category, ignoreCase = true) }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val lowStockCount: StateFlow<Int> = repository.getLowStockCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val lowStockProducts: StateFlow<List<Product>> = repository.getLowStockProducts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allCategories: StateFlow<List<String>> = repository.getAllProducts()
        .combine(MutableStateFlow(Unit)) { products, _ ->
            val categories = products.map { it.category }.filter { it.isNotBlank() }.distinct().sorted()
            listOf("All") + categories
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), listOf("All"))

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
    }

    fun onCategorySelected(category: String?) {
        _selectedCategory.value = category
    }

    suspend fun getProductById(id: Long): Product? = repository.getProductByIdSync(id)

    fun saveProduct(product: Product, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            try {
                if (product.id == 0L) {
                    repository.saveProduct(product)
                    _userMessage.value = "Product added & synced to Neon DB!"
                } else {
                    repository.updateProduct(product)
                    _userMessage.value = "Product updated & synced to Neon DB!"
                }
                onComplete()
            } catch (e: Exception) {
                _userMessage.value = "Error saving product: ${e.localizedMessage}"
            }
        }
    }

    fun deleteProduct(product: Product) {
        viewModelScope.launch {
            try {
                repository.deleteProduct(product)
                _userMessage.value = "Product deleted!"
            } catch (e: Exception) {
                _userMessage.value = "Error deleting product: ${e.localizedMessage}"
            }
        }
    }

    fun adjustStock(productId: Long, type: StockAdjustmentType, quantity: Double, reason: String) {
        viewModelScope.launch {
            try {
                repository.addStockAdjustment(
                    StockAdjustment(
                        productId = productId,
                        date = System.currentTimeMillis(),
                        type = type,
                        quantity = quantity,
                        reason = reason
                    )
                )
                _userMessage.value = "Stock updated & synced to Neon DB!"
            } catch (e: Exception) {
                _userMessage.value = "Error updating stock: ${e.localizedMessage}"
            }
        }
    }

    fun setExactStock(
        productId: Long,
        newStock: Double,
        reorderLevel: Double?,
        unitCost: Double?,
        reason: String
    ) {
        viewModelScope.launch {
            try {
                repository.setExactStock(
                    productId = productId,
                    newStock = newStock,
                    reorderLevel = reorderLevel,
                    unitCost = unitCost,
                    reason = reason
                )
                _userMessage.value = "Stock saved & synced to Neon DB!"
            } catch (e: Exception) {
                _userMessage.value = "Error saving stock: ${e.localizedMessage}"
            }
        }
    }

    fun syncStockFromNeon() {
        viewModelScope.launch {
            val result = repository.syncStockWithNeon()
            _userMessage.value = result.fold(
                onSuccess = { it },
                onFailure = { "Neon sync failed: ${it.localizedMessage}" }
            )
        }
    }

    fun onBarcodeScanned(barcode: String, onProductFound: ((Product) -> Unit)? = null) {
        _scannedBarcode.value = barcode
        viewModelScope.launch {
            val product = repository.getProductByBarcode(barcode)
            if (product != null) {
                _userMessage.value = "Found product: ${product.name}"
                onProductFound?.invoke(product)
            } else {
                _userMessage.value = "No product found for barcode: $barcode"
            }
        }
    }

    fun saveProductBarcode(product: Product, barcode: String, onSaved: (Product) -> Unit = {}) {
        viewModelScope.launch {
            try {
                val clean = BarcodeLabelGenerator.sanitizeBarcodeForCode128(barcode)
                if (product.barcode == clean) {
                    onSaved(product)
                    return@launch
                }
                val updated = product.copy(barcode = clean)
                repository.updateProduct(updated)
                _userMessage.value = "Barcode '$clean' saved for ${product.name}"
                onSaved(updated)
            } catch (e: Exception) {
                _userMessage.value = "Failed to save barcode: ${e.localizedMessage}"
            }
        }
    }

    fun ensureBarcodesForProducts(
        items: List<Product>,
        onReady: (List<Product>) -> Unit
    ) {
        viewModelScope.launch {
            try {
                val resolved = items.map { product ->
                    val existing = product.barcode?.trim().orEmpty()
                    if (existing.isNotBlank()) {
                        product
                    } else {
                        val generated = BarcodeLabelGenerator.resolveOrGenerateBarcode(product)
                        val updated = product.copy(barcode = generated)
                        repository.updateProduct(updated)
                        updated
                    }
                }
                onReady(resolved)
            } catch (e: Exception) {
                _userMessage.value = "Failed to prepare barcodes: ${e.localizedMessage}"
            }
        }
    }

    fun notifyMessage(message: String) {
        _userMessage.value = message
    }

    fun clearScannedBarcode() {
        _scannedBarcode.value = null
    }

    fun clearUserMessage() {
        _userMessage.value = null
    }
}

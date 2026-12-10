package com.example.myapplication.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.myapplication.data.database.AppDatabase
import com.example.myapplication.data.remote.NeonSyncManager
import com.example.myapplication.data.repository.BillingRepository

class AppViewModelFactory(
    private val repository: BillingRepository
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return when {
            modelClass.isAssignableFrom(DashboardViewModel::class.java) -> {
                DashboardViewModel(repository) as T
            }
            modelClass.isAssignableFrom(InvoiceViewModel::class.java) -> {
                InvoiceViewModel(repository) as T
            }
            modelClass.isAssignableFrom(QuotationViewModel::class.java) -> {
                QuotationViewModel(repository) as T
            }
            modelClass.isAssignableFrom(ProductViewModel::class.java) -> {
                ProductViewModel(repository) as T
            }
            modelClass.isAssignableFrom(CustomerViewModel::class.java) -> {
                CustomerViewModel(repository) as T
            }
            modelClass.isAssignableFrom(SupplierViewModel::class.java) -> {
                SupplierViewModel(repository) as T
            }
            modelClass.isAssignableFrom(ExpenseViewModel::class.java) -> {
                ExpenseViewModel(repository) as T
            }
            modelClass.isAssignableFrom(SettingsViewModel::class.java) -> {
                SettingsViewModel(repository) as T
            }
            modelClass.isAssignableFrom(PrinterViewModel::class.java) -> {
                PrinterViewModel(repository) as T
            }
            else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }

    companion object {
        @Volatile
        private var sharedRepository: BillingRepository? = null

        fun getInstance(context: Context): AppViewModelFactory {
            val appContext = context.applicationContext
            val repo = sharedRepository ?: synchronized(this) {
                sharedRepository ?: run {
                    val db = AppDatabase.getDatabase(appContext)
                    val syncManager = NeonSyncManager(appContext, db)
                    BillingRepository(db, syncManager).also { sharedRepository = it }
                }
            }
            return AppViewModelFactory(repo)
        }
    }
}

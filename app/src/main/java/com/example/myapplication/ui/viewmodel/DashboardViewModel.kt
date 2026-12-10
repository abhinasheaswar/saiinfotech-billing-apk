package com.example.myapplication.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.data.entity.CompanySettings
import com.example.myapplication.data.model.DashboardMetrics
import com.example.myapplication.data.remote.CloudSyncState
import com.example.myapplication.data.repository.BillingRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class DashboardViewModel(
    private val repository: BillingRepository
) : ViewModel() {

    val metrics: StateFlow<DashboardMetrics> = repository.getDashboardMetrics()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DashboardMetrics())

    val companySettings: StateFlow<CompanySettings?> = repository.getSettings()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val cloudSyncState: StateFlow<CloudSyncState> = repository.cloudSyncState

    fun syncWithCloud() {
        viewModelScope.launch {
            repository.syncWithNeon()
        }
    }

    fun autoSyncIfDue(minIntervalMs: Long = 10_000L) {
        viewModelScope.launch {
            repository.syncWithNeonIfDue(minIntervalMs)
        }
    }
}

package com.example.myapplication.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.data.entity.Expense
import com.example.myapplication.data.repository.BillingRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar

class ExpenseViewModel(
    private val repository: BillingRepository
) : ViewModel() {

    private val _selectedCategory = MutableStateFlow<String?>("All")
    val selectedCategory: StateFlow<String?> = _selectedCategory.asStateFlow()

    private val _selectedFilterRange = MutableStateFlow("THIS_MONTH") // "TODAY", "THIS_MONTH", "ALL"
    val selectedFilterRange: StateFlow<String> = _selectedFilterRange.asStateFlow()

    private val _userMessage = MutableStateFlow<String?>(null)
    val userMessage: StateFlow<String?> = _userMessage.asStateFlow()

    val defaultCategories = listOf(
        "All",
        "Rent",
        "Electricity",
        "Salary",
        "Transport",
        "Tea/Snacks",
        "Miscellaneous"
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    val expenses: StateFlow<List<Expense>> = combine(_selectedFilterRange, _selectedCategory) { range, category ->
        Pair(range, category)
    }.flatMapLatest { (range, category) ->
        val flow = when (range) {
            "TODAY" -> {
                val cal = Calendar.getInstance()
                cal.set(Calendar.HOUR_OF_DAY, 0)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                val startOfDay = cal.timeInMillis
                val endOfDay = System.currentTimeMillis()
                repository.getExpensesForDateRange(startOfDay, endOfDay)
            }
            "THIS_MONTH" -> {
                val cal = Calendar.getInstance()
                cal.set(Calendar.DAY_OF_MONTH, 1)
                cal.set(Calendar.HOUR_OF_DAY, 0)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                val startOfMonth = cal.timeInMillis
                val endOfMonth = System.currentTimeMillis()
                repository.getExpensesForDateRange(startOfMonth, endOfMonth)
            }
            else -> repository.getAllExpenses()
        }

        flow.map { list ->
            if (category.isNullOrBlank() || category == "All") {
                list
            } else {
                list.filter { it.category.equals(category, ignoreCase = true) }
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val totalExpenseSummary: StateFlow<Double> = expenses.map { list ->
        list.sumOf { it.amount }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

    fun onCategorySelected(category: String?) {
        _selectedCategory.value = category
    }

    fun onFilterRangeSelected(range: String) {
        _selectedFilterRange.value = range
    }

    fun saveExpense(expense: Expense, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            try {
                if (expense.title.isBlank() || expense.amount <= 0.0) {
                    _userMessage.value = "Please enter a valid title and amount."
                    return@launch
                }
                repository.saveExpense(expense)
                _userMessage.value = if (expense.id == 0L) "Expense added!" else "Expense updated!"
                onComplete()
            } catch (e: Exception) {
                _userMessage.value = "Error saving expense: ${e.localizedMessage}"
            }
        }
    }

    fun deleteExpense(expense: Expense) {
        viewModelScope.launch {
            try {
                repository.deleteExpense(expense)
                _userMessage.value = "Expense deleted!"
            } catch (e: Exception) {
                _userMessage.value = "Error deleting expense: ${e.localizedMessage}"
            }
        }
    }

    fun clearUserMessage() {
        _userMessage.value = null
    }
}

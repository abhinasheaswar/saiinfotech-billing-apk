package com.example.myapplication.data.model

import androidx.room.Embedded
import androidx.room.Relation
import com.example.myapplication.data.entity.Invoice
import com.example.myapplication.data.entity.InvoiceItem
import com.example.myapplication.data.entity.PurchaseInvoice
import com.example.myapplication.data.entity.PurchaseItem
import com.example.myapplication.data.entity.Quotation
import com.example.myapplication.data.entity.QuotationItem

data class InvoiceWithItems(
    @Embedded val invoice: Invoice,
    @Relation(
        parentColumn = "id",
        entityColumn = "invoiceId"
    )
    val items: List<InvoiceItem>
)

data class QuotationWithItems(
    @Embedded val quotation: Quotation,
    @Relation(
        parentColumn = "id",
        entityColumn = "quotationId"
    )
    val items: List<QuotationItem>
)

data class PurchaseWithItems(
    @Embedded val purchase: PurchaseInvoice,
    @Relation(
        parentColumn = "id",
        entityColumn = "purchaseId"
    )
    val items: List<PurchaseItem>
)

data class CategoryExpense(
    val category: String,
    val totalAmount: Double
)

data class DashboardMetrics(
    val salesToday: Double = 0.0,
    val salesThisMonth: Double = 0.0,
    val grossProfit: Double = 0.0,
    val netProfit: Double = 0.0,
    val totalPurchases: Double = 0.0,
    val totalExpenses: Double = 0.0,
    val lowStockCount: Int = 0,
    val customerOutstandingTotal: Double = 0.0,
    val supplierOutstandingTotal: Double = 0.0
)

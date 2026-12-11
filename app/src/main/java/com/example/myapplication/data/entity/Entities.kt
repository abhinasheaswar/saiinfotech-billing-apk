package com.example.myapplication.data.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.myapplication.data.model.PaymentStatus
import com.example.myapplication.data.model.PrinterType
import com.example.myapplication.data.model.QuotationStatus
import com.example.myapplication.data.model.StateType
import com.example.myapplication.data.model.StockAdjustmentType

@Entity(tableName = "company_settings")
data class CompanySettings(
    @PrimaryKey
    val id: Long = 1L,
    val businessName: String = "SAI INFOTECH",
    val gstin: String = "32GDEPR4446G1ZH",
    val address: String = "Main Road, Calicut, Kerala",
    val phone: String = "+91 9876543210",
    val email: String = "info@saiinfotech.com",
    val logoPath: String? = null,
    val invoicePrefix: String = "INV-2026-",
    val quotationPrefix: String = "QUO-2026-",
    val defaultGstRate: Double = 18.0,
    val enablePinLock: Boolean = false,
    val pinHash: String? = null,
    val signaturePath: String? = null,
    val termsAndConditions: String = "1. Goods once sold will not be taken back.\n2. Interest @ 18% p.a. will be charged on overdue payments.",
    val bankDetailsEnabled: Boolean = false,
    val bankName: String = "State Bank of India",
    val accountNumber: String = "1234567890",
    val ifscCode: String = "SBIN0001234",
    val branch: String = "Main Branch",
    val upiEnabled: Boolean = true,
    val upiId: String = "",
    val upiName: String = "",
    val upiQrPath: String? = null,
    val primaryColorHex: String = "#1976D2", // Default brand blue
    val secondaryColorHex: String = "#FF9800" // Default brand orange
)

@Entity(
    tableName = "products",
    indices = [Index(value = ["barcode"]), Index(value = ["category"])]
)
data class Product(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val hsn: String = "",
    val purchasePrice: Double = 0.0,
    val sellingPrice: Double = 0.0,
    val gstRate: Double = 18.0,
    val category: String = "General",
    val currentStock: Double = 0.0,
    val lowStockThreshold: Double = 5.0,
    val barcode: String? = null,
    val imageUri: String? = null,
    val unit: String = "PCS"
)

@Entity(
    tableName = "customers",
    indices = [Index(value = ["mobile"]), Index(value = ["name"])]
)
data class Customer(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val mobile: String = "",
    val address: String = "",
    val gstin: String = "",
    val openingBalance: Double = 0.0,
    val outstandingBalance: Double = 0.0
)

@Entity(
    tableName = "suppliers",
    indices = [Index(value = ["mobile"]), Index(value = ["name"])]
)
data class Supplier(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val mobile: String = "",
    val address: String = "",
    val gstin: String = "",
    val openingBalance: Double = 0.0,
    val outstandingBalance: Double = 0.0
)

@Entity(
    tableName = "invoices",
    indices = [Index(value = ["customerId"]), Index(value = ["invoiceNumber"], unique = true), Index(value = ["date"])]
)
data class Invoice(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val invoiceNumber: String,
    val date: Long = System.currentTimeMillis(),
    val customerId: Long? = null,
    val customerName: String,
    val customerMobile: String = "",
    val customerAddress: String = "",
    val customerGstin: String = "",
    val stateType: StateType = StateType.INTRA_STATE,
    val subTotal: Double = 0.0,
    val totalDiscount: Double = 0.0,
    val cgstAmount: Double = 0.0,
    val sgstAmount: Double = 0.0,
    val igstAmount: Double = 0.0,
    val grandTotal: Double = 0.0,
    val amountPaid: Double = 0.0,
    val paymentStatus: PaymentStatus = PaymentStatus.UNPAID,
    val paymentMode: String = "Cash",
    val notes: String = "",
    val termsAndConditions: String = "",
    val isCancelled: Boolean = false,
    val isReturn: Boolean = false
)

@Entity(
    tableName = "invoice_items",
    foreignKeys = [
        ForeignKey(
            entity = Invoice::class,
            parentColumns = ["id"],
            childColumns = ["invoiceId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["invoiceId"]), Index(value = ["productId"])]
)
data class InvoiceItem(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val invoiceId: Long,
    val productId: Long? = null,
    val productName: String,
    val hsnCode: String = "",
    val quantity: Double = 1.0,
    val rate: Double = 0.0,
    val discountAmount: Double = 0.0,
    val gstRate: Double = 18.0,
    val cgstAmount: Double = 0.0,
    val sgstAmount: Double = 0.0,
    val igstAmount: Double = 0.0,
    val totalAmount: Double = 0.0
)

@Entity(
    tableName = "quotations",
    indices = [Index(value = ["customerId"]), Index(value = ["quotationNumber"], unique = true), Index(value = ["date"])]
)
data class Quotation(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val quotationNumber: String,
    val date: Long = System.currentTimeMillis(),
    val validityDate: Long = System.currentTimeMillis() + (7L * 24 * 60 * 60 * 1000), // Default 7 days
    val customerId: Long? = null,
    val customerName: String,
    val customerMobile: String = "",
    val customerAddress: String = "",
    val customerGstin: String = "",
    val stateType: StateType = StateType.INTRA_STATE,
    val subTotal: Double = 0.0,
    val totalDiscount: Double = 0.0,
    val cgstAmount: Double = 0.0,
    val sgstAmount: Double = 0.0,
    val igstAmount: Double = 0.0,
    val grandTotal: Double = 0.0,
    val status: QuotationStatus = QuotationStatus.PENDING,
    val termsAndConditions: String = "",
    val convertedInvoiceId: Long? = null
)

@Entity(
    tableName = "quotation_items",
    foreignKeys = [
        ForeignKey(
            entity = Quotation::class,
            parentColumns = ["id"],
            childColumns = ["quotationId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["quotationId"]), Index(value = ["productId"])]
)
data class QuotationItem(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val quotationId: Long,
    val productId: Long? = null,
    val productName: String,
    val hsnCode: String = "",
    val quantity: Double = 1.0,
    val rate: Double = 0.0,
    val discountAmount: Double = 0.0,
    val gstRate: Double = 18.0,
    val cgstAmount: Double = 0.0,
    val sgstAmount: Double = 0.0,
    val igstAmount: Double = 0.0,
    val totalAmount: Double = 0.0
)

@Entity(
    tableName = "purchase_invoices",
    indices = [Index(value = ["supplierId"]), Index(value = ["purchaseNumber"]), Index(value = ["invoiceDate"])]
)
data class PurchaseInvoice(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val purchaseNumber: String,
    val invoiceDate: Long = System.currentTimeMillis(),
    val supplierId: Long? = null,
    val supplierName: String,
    val supplierGstin: String = "",
    val subTotal: Double = 0.0,
    val totalGst: Double = 0.0,
    val grandTotal: Double = 0.0,
    val amountPaid: Double = 0.0,
    val paymentStatus: PaymentStatus = PaymentStatus.UNPAID,
    val notes: String = ""
)

@Entity(
    tableName = "purchase_items",
    foreignKeys = [
        ForeignKey(
            entity = PurchaseInvoice::class,
            parentColumns = ["id"],
            childColumns = ["purchaseId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["purchaseId"]), Index(value = ["productId"])]
)
data class PurchaseItem(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val purchaseId: Long,
    val productId: Long? = null,
    val productName: String,
    val hsnCode: String = "",
    val quantity: Double = 1.0,
    val purchasePrice: Double = 0.0,
    val gstRate: Double = 18.0,
    val totalAmount: Double = 0.0
)

@Entity(
    tableName = "expenses",
    indices = [Index(value = ["category"]), Index(value = ["date"])]
)
data class Expense(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val title: String,
    val category: String,
    val amount: Double = 0.0,
    val date: Long = System.currentTimeMillis(),
    val paymentMethod: String = "CASH",
    val notes: String = ""
)

@Entity(
    tableName = "customer_payments",
    indices = [Index(value = ["customerId"]), Index(value = ["date"])]
)
data class CustomerPayment(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val customerId: Long,
    val date: Long = System.currentTimeMillis(),
    val amountPaid: Double = 0.0,
    val paymentMode: String = "CASH",
    val notes: String = ""
)

@Entity(
    tableName = "supplier_payments",
    indices = [Index(value = ["supplierId"]), Index(value = ["date"])]
)
data class SupplierPayment(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val supplierId: Long,
    val date: Long = System.currentTimeMillis(),
    val amountPaid: Double = 0.0,
    val paymentMode: String = "CASH",
    val notes: String = ""
)

@Entity(
    tableName = "stock_adjustments",
    indices = [Index(value = ["productId"]), Index(value = ["date"])]
)
data class StockAdjustment(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val productId: Long,
    val date: Long = System.currentTimeMillis(),
    val type: StockAdjustmentType,
    val quantity: Double,
    val reason: String = ""
)

@Entity(tableName = "printers")
data class PrinterConfig(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val type: PrinterType,
    val ipAddress: String = "",
    val port: Int = 9100,
    val bluetoothMac: String = "",
    val paperSize: String = "58MM (2 inch)",
    val isDefault: Boolean = false,
    val printerMode: String = "CONFIG-1",
    val fontSize: String = "Medium",
    val autoPrint: Boolean = false,
    val openCashDrawer: Boolean = false,
    val disconnectAfterPrint: Boolean = true,
    val autoCut: Boolean = false
)

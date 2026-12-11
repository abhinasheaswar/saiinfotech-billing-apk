package com.example.myapplication.data.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.myapplication.data.converter.Converters
import com.example.myapplication.data.dao.CompanySettingsDao
import com.example.myapplication.data.dao.CustomerDao
import com.example.myapplication.data.dao.CustomerPaymentDao
import com.example.myapplication.data.dao.ExpenseDao
import com.example.myapplication.data.dao.InvoiceDao
import com.example.myapplication.data.dao.InvoiceItemDao
import com.example.myapplication.data.dao.PrinterDao
import com.example.myapplication.data.dao.ProductDao
import com.example.myapplication.data.dao.PurchaseInvoiceDao
import com.example.myapplication.data.dao.PurchaseItemDao
import com.example.myapplication.data.dao.QuotationDao
import com.example.myapplication.data.dao.QuotationItemDao
import com.example.myapplication.data.dao.StockAdjustmentDao
import com.example.myapplication.data.dao.SupplierDao
import com.example.myapplication.data.dao.SupplierPaymentDao
import com.example.myapplication.data.entity.CompanySettings
import com.example.myapplication.data.entity.Customer
import com.example.myapplication.data.entity.CustomerPayment
import com.example.myapplication.data.entity.Expense
import com.example.myapplication.data.entity.Invoice
import com.example.myapplication.data.entity.InvoiceItem
import com.example.myapplication.data.entity.PrinterConfig
import com.example.myapplication.data.entity.Product
import com.example.myapplication.data.entity.PurchaseInvoice
import com.example.myapplication.data.entity.PurchaseItem
import com.example.myapplication.data.entity.Quotation
import com.example.myapplication.data.entity.QuotationItem
import com.example.myapplication.data.entity.StockAdjustment
import com.example.myapplication.data.entity.Supplier
import com.example.myapplication.data.entity.SupplierPayment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [
        CompanySettings::class,
        Product::class,
        Customer::class,
        Supplier::class,
        Invoice::class,
        InvoiceItem::class,
        Quotation::class,
        QuotationItem::class,
        PurchaseInvoice::class,
        PurchaseItem::class,
        Expense::class,
        CustomerPayment::class,
        SupplierPayment::class,
        StockAdjustment::class,
        PrinterConfig::class
    ],
    version = 6,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {

    abstract fun companySettingsDao(): CompanySettingsDao
    abstract fun productDao(): ProductDao
    abstract fun customerDao(): CustomerDao
    abstract fun supplierDao(): SupplierDao
    abstract fun invoiceDao(): InvoiceDao
    abstract fun invoiceItemDao(): InvoiceItemDao
    abstract fun quotationDao(): QuotationDao
    abstract fun quotationItemDao(): QuotationItemDao
    abstract fun purchaseInvoiceDao(): PurchaseInvoiceDao
    abstract fun purchaseItemDao(): PurchaseItemDao
    abstract fun expenseDao(): ExpenseDao
    abstract fun customerPaymentDao(): CustomerPaymentDao
    abstract fun supplierPaymentDao(): SupplierPaymentDao
    abstract fun stockAdjustmentDao(): StockAdjustmentDao
    abstract fun printerDao(): PrinterDao

    companion object {
        const val DATABASE_NAME = "sai_infotech_billing.db"

        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE quotations ADD COLUMN customerMobile TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE quotations ADD COLUMN customerAddress TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE invoices ADD COLUMN customerMobile TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE invoices ADD COLUMN customerAddress TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE invoices ADD COLUMN paymentMode TEXT NOT NULL DEFAULT 'Cash'")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `printers` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `type` TEXT NOT NULL,
                        `ipAddress` TEXT NOT NULL,
                        `port` INTEGER NOT NULL,
                        `bluetoothMac` TEXT NOT NULL,
                        `paperSize` TEXT NOT NULL,
                        `isDefault` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE printers ADD COLUMN printerMode TEXT NOT NULL DEFAULT 'CONFIG-1'")
                db.execSQL("ALTER TABLE printers ADD COLUMN fontSize TEXT NOT NULL DEFAULT 'Medium'")
                db.execSQL("ALTER TABLE printers ADD COLUMN autoPrint INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE printers ADD COLUMN openCashDrawer INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE printers ADD COLUMN disconnectAfterPrint INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE printers ADD COLUMN autoCut INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE company_settings ADD COLUMN upiEnabled INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE company_settings ADD COLUMN upiId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE company_settings ADD COLUMN upiName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE company_settings ADD COLUMN upiQrPath TEXT")
            }
        }

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DATABASE_NAME
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .addCallback(DatabaseCallback())
                    .build()
                INSTANCE = instance
                instance
            }
        }

        private class DatabaseCallback : Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                super.onCreate(db)
                INSTANCE?.let { database ->
                    CoroutineScope(Dispatchers.IO).launch {
                        populateDefaultData(database)
                    }
                }
            }

            private suspend fun populateDefaultData(database: AppDatabase) {
                // Pre-populate default CompanySettings for SAI INFOTECH
                val defaultSettings = CompanySettings(
                    id = 1L,
                    businessName = "SAI INFOTECH",
                    gstin = "32GDEPR4446G1ZH",
                    address = "TC 71/2902, Sree Chithra Road, Vivekananda St, Aryasala,\nThiruvananthapuram, Kerala - 695036",
                    phone = "9496056605",
                    email = "contact@saiinfotech.com",
                    logoPath = null,
                    invoicePrefix = "SAI-26-",
                    quotationPrefix = "QUO-26-",
                    defaultGstRate = 18.0,
                    enablePinLock = false,
                    pinHash = null,
                    signaturePath = null,
                    termsAndConditions = "1. Goods once sold will not be taken back.\n2. Warranty as per manufacturer terms.\n3. Interest @ 18% p.a. on overdue bills.",
                    bankDetailsEnabled = true,
                    bankName = "State Bank of India",
                    accountNumber = "123456789012",
                    ifscCode = "SBIN0001234",
                    branch = "Calicut Main Branch",
                    primaryColorHex = "#1976D2",
                    secondaryColorHex = "#FF9800"
                )
                database.companySettingsDao().insertOrUpdate(defaultSettings)

                // Optional sample data to give a rich experience on first launch
                val sampleProduct1 = Product(
                    name = "Dell Latitude Laptop i5",
                    hsn = "84713010",
                    purchasePrice = 42000.0,
                    sellingPrice = 48500.0,
                    gstRate = 18.0,
                    category = "Laptops",
                    currentStock = 12.0,
                    lowStockThreshold = 3.0,
                    barcode = "8901234567890",
                    unit = "PCS"
                )
                val sampleProduct2 = Product(
                    name = "Logitech Wireless Mouse M235",
                    hsn = "84716060",
                    purchasePrice = 650.0,
                    sellingPrice = 850.0,
                    gstRate = 18.0,
                    category = "Accessories",
                    currentStock = 2.0, // Low stock trigger
                    lowStockThreshold = 5.0,
                    barcode = "8909876543210",
                    unit = "PCS"
                )
                val sampleProduct3 = Product(
                    name = "HP Laserjet Printer 1008a",
                    hsn = "84433210",
                    purchasePrice = 11200.0,
                    sellingPrice = 13900.0,
                    gstRate = 18.0,
                    category = "Printers",
                    currentStock = 8.0,
                    lowStockThreshold = 2.0,
                    barcode = "8905555444333",
                    unit = "PCS"
                )

                database.productDao().insert(sampleProduct1)
                database.productDao().insert(sampleProduct2)
                database.productDao().insert(sampleProduct3)

                val sampleCustomer = Customer(
                    name = "Kerala State Electronics Ltd",
                    mobile = "9447012345",
                    address = "Technopark, Trivandrum, Kerala",
                    gstin = "32AAACK1234A1Z1",
                    openingBalance = 0.0,
                    outstandingBalance = 5500.0
                )
                database.customerDao().insert(sampleCustomer)

                val sampleSupplier = Supplier(
                    name = "Redington India Ltd",
                    mobile = "9847098765",
                    address = "Kochi, Kerala",
                    gstin = "32AAACR5678B1Z2",
                    openingBalance = 0.0,
                    outstandingBalance = 12000.0
                )
                database.supplierDao().insert(sampleSupplier)
            }
        }
    }
}

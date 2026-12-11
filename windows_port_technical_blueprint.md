# SAI INFOTECH Billing — Technical Architecture & Windows Desktop (`.exe`) Port Blueprint

> [!NOTE]
> This technical specification documents the full, up-to-date architecture of the **SAI INFOTECH Billing** Android application (`com.example.myapplication`, `minSdk 24`, `compileSdk/targetSdk 37`) — including **Authentication**, **Continuous Background Auto-Sync**, **Phone-Number Customer Auto-Fill**, **Auto-Create Inventory + Spelling Auto-Correction**, **UPI Payment Details & QR Code Printing**, and **Non-GST Normal-Format Billing** — and maps every subsystem to a standalone **Windows Desktop (`.exe`)** implementation.

---

## 1. Core Architecture & Entry Points

### Application Entry Points
- **Manifest**: [AndroidManifest.xml](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/AndroidManifest.xml)
  - **Application Class**: Default `android.app.Application` (no custom `Application` subclass declared).
  - **Main Launcher Activity**: [`MainActivity`](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/MainActivity.kt#L81-L91) (`android.intent.action.MAIN` + `android.intent.category.LAUNCHER`, `exported="true"`, `windowSoftInputMode="adjustResize"`).
  - **File Sharing Provider**: `androidx.core.content.FileProvider` (`${applicationId}.fileprovider`) backed by [file_paths.xml](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/res/xml/file_paths.xml) for sharing generated invoice/quotation PDFs.
- **Architectural Pattern**: Single-Activity **MVVM + Repository** architecture with Jetpack Compose UI, Kotlin Coroutines/`StateFlow`, Room (SQLite) offline-first persistence, persistent local session authentication ([`AuthManager`](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/data/auth/AuthManager.kt)), and a singleton [`BillingRepository`](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/data/repository/BillingRepository.kt) + [`NeonSyncManager`](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/data/remote/NeonSyncManager.kt) instantiated via [`AppViewModelFactory`](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/viewmodel/ViewModelFactory.kt).

### Navigation Flow & Auto-Sync Lifecycle
Navigation is state-driven inside [`SaiBillingApp`](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/MainActivity.kt#L129-L485), gated by [`AuthManager`](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/data/auth/AuthManager.kt) session state, and backed by continuous auto-sync triggers (startup, login, `ON_RESUME`, 30s periodic loop, network reconnect, and every local write):

```mermaid
flowchart TD
    Launch["MainActivity -> SaiBillingApp()"] --> AuthCheck{"AuthManager: Signed In?"}
    AuthCheck -- No --> Login["LoginScreen (saiinfotech / Samsung@123)"]
    Login -- Success --> Startup
    AuthCheck -- Yes --> Startup["Auto-load Default Paper Size & Full Neon Auto-Sync"]

    Startup --> AutoSync["Background Auto-Sync: 30s Loop + ON_RESUME + Network Reconnect"]
    Startup --> Tabs["Bottom Navigation Bar (5 Tabs)"]

    Tabs --> Home["Home: DashboardScreen (Clean KPIs, No Cloud Warnings)"]
    Tabs --> BillsTab["Bills Tab"]
    Tabs --> ProductsTab["Products: ProductListScreen"]
    Tabs --> PartiesTab["Parties Tab"]
    Tabs --> ExpensesTab["Expenses: ExpenseListScreen"]

    BillsTab --> InvList["InvoiceListScreen"]
    BillsTab --> QuoList["QuotationListScreen"]

    PartiesTab --> CustList["CustomerListScreen"]
    PartiesTab --> SupList["SupplierListScreen"]

    Home --> Settings["SubScreen.Settings -> SettingsScreen (Logo, UPI QR, Cloud, Printers, Sign Out)"]
    Settings --> PrinterSetup["SubScreen.PrinterSetup -> PrinterSetupScreen"]
    Settings -- Sign Out --> Login

    InvList --> CreateBill["SubScreen.CreateBill -> CreateInvoiceScreen (GST / Non-GST)"]
    InvList --> BillDetail["SubScreen.BillDetail -> InvoiceDetailScreen"]
    CreateBill --> BillDetail
    QuoList --> CreateQuo["SubScreen.CreateQuotation -> CreateQuotationScreen (GST / Non-GST)"]

    ProductsTab --> AddEditProd["SubScreen.AddEditProduct -> AddEditProductScreen"]
    ProductsTab --> Scanner["SubScreen.BarcodeScanner -> BarcodeScannerScreen"]
    AddEditProd --> Scanner
```

---

## 2. Core Features & Business Logic

| Domain | Core Capabilities | Primary Classes / Files |
| :--- | :--- | :--- |
| **Authentication & Session Management** | Branded login gate using built-in credentials (`saiinfotech` / `Samsung@123`, case- & space-tolerant username normalization, exact password check), **Keep me signed in** persistence (`SharedPreferences`), immediate cloud sync on login, and **Sign Out** in Settings. | [AuthManager.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/data/auth/AuthManager.kt), [LoginScreen.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/screens/auth/LoginScreen.kt) |
| **GST & Non-GST Billing** | Create invoices with **GST Bill / Non-GST Bill** toggle, auto-incrementing invoice numbers (`INV-2026-0001`), **phone-number customer auto-fetch & auto-fill** (local Room + live Neon lookup), automatic new-customer saving, Intra-state (`CGST + SGST`) vs Inter-state (`IGST`) tax calculation, item/bill discounts, payment status (`PAID`, `PARTIAL`, `UNPAID`), payment modes (`Cash`, `UPI`, `Card`, `Bank Transfer`, `Credit`), amount-in-words (`Indian Rupees`), and invoice cancellation (restores stock, adjusts balance, & marks `[CANCELLED]` in Neon). When **Non-GST** is selected, all item GST rates become `0%`, tax chips/lines are hidden, and **printed PDFs/receipts NEVER mention `"Non-GST"`** — they print normally with clean title **`INVOICE`** and no zero-tax rows. | [InvoiceViewModel.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/viewmodel/InvoiceViewModel.kt), [BillingRepository.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/data/repository/BillingRepository.kt), [BillingFormatUtils.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/util/BillingFormatUtils.kt) |
| **UPI Payment Details & QR Code** | Configurable in Settings (`upiEnabled`, `upiId`, `upiName`, `upiQrPath`): upload any Google Pay / PhonePe / Paytm QR code image (resized to max `512px` PNG in `filesDir/media/upi_qr_*.png`) or enter a UPI ID to auto-generate a scannable dynamic UPI QR via ZXing (`upi://pay?pa=<upiId>&pn=<payee>&cu=INR&am=<grandTotal>&tn=<docNo>`). Rendered cleanly on A4/A5/Thermal PDFs, thermal receipts (`CONFIG-1`/`IMAGE` & `CONFIG-2`), and Bill Details. | [UpiQrHelper.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/util/UpiQrHelper.kt), [SettingsViewModel.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/viewmodel/SettingsViewModel.kt), [SettingsScreen.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/screens/settings/SettingsScreen.kt) |
| **Phone-Number Customer Auto-Fill** | Typing `3+` digits shows instant matching customer suggestion cards; typing `7+` digits triggers debounced lookup (`250ms`) across local Room DB (`findCustomersByPhoneDigitsSync` + normalized phone matching across `+91`, leading `0`, spaces, hyphens) with live fallback to Neon PostgreSQL (`fetchCustomerByPhone`), automatically caching remote matches locally and filling **Name, Address, and GSTIN**. | [BillingRepository.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/data/repository/BillingRepository.kt), [NeonSyncManager.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/data/remote/NeonSyncManager.kt), [CreateInvoiceScreen.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/screens/invoice/CreateInvoiceScreen.kt), [CreateQuotationScreen.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/screens/quotation/CreateQuotationScreen.kt) |
| **Auto-Create Inventory & Spelling Auto-Correction** | Central [`TextAutoCorrector`](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/util/TextAutoCorrector.kt) fixes 140+ common IT/hardware/billing spelling mistakes (`wirless keybord` → `Wireless Keyboard`, `lazerjet tonar cartrige` → `LaserJet Toner Cartridge`), preserves technical acronyms (`USB`, `SSD`, `NVMe`, `HDMI`, `UPS`, `CCTV`, `256GB`), normalizes capitalization across all entities, and runs **Levenshtein fuzzy matching** (`findBestInventoryMatch`) while guarding numeric capacities (`128GB` vs `256GB`). Any item added in Billing, Quotations, or Purchases not yet in inventory is **automatically created** via [`resolveOrCreateProduct`](method://com.example.myapplication.data.repository.BillingRepository#resolveOrCreateProduct), linked for stock tracking, and synced to Neon immediately. | [TextAutoCorrector.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/util/TextAutoCorrector.kt), [BillingRepository.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/data/repository/BillingRepository.kt) |
| **Quotation / Estimate Management** | Create **GST or Non-GST** quotations with validity dates (`7` / `15` / `30` days), phone auto-fill, auto-product creation (without deducting stock until converted), status tracking (`PENDING`, `ACCEPTED`, `REJECTED`, `CONVERTED`), cloud sync to Neon `quotations` table, PDF/thermal print (with UPI QR if enabled), and 1-tap **Convert to Invoice**. | [QuotationViewModel.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/viewmodel/QuotationViewModel.kt), [CreateQuotationScreen.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/screens/quotation/CreateQuotationScreen.kt) |
| **Inventory & Stock Control** | Product catalog with HSN, barcode, category, unit, purchase/selling price, GST rate, current stock, low-stock threshold alerts, barcode lookup, stock adjustment audit ledger (`ADD` / `DEDUCT` / `SET_EXACT` with reorder level & unit cost), safe non-negative stock deduction on billing (`max(0.0, stock - qty)`), and automatic stock restoration on cancellation. | [ProductViewModel.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/viewmodel/ProductViewModel.kt), [ProductListScreen.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/screens/product/ProductListScreen.kt) |
| **Customers & Suppliers (Parties)** | Manage customer & supplier profiles with spell-corrected names/addresses, track opening & outstanding balances, and log customer/supplier payments (auto-pushed to Neon `invoice_payments` and `supplier_payments`). | [CustomerViewModel.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/viewmodel/CustomerViewModel.kt), [SupplierViewModel.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/viewmodel/SupplierViewModel.kt) |
| **Expenses & Dashboard KPIs** | Categorized expense tracking (auto-synced on both insert and delete), real-time dashboard aggregates: Today's Sales, Monthly Sales, Gross/Net Profit, Purchases, Expenses, Low Stock Count, Receivables (`To Receive`), and Payables (`To Pay`). | [ExpenseViewModel.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/viewmodel/ExpenseViewModel.kt), [DashboardViewModel.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/viewmodel/DashboardViewModel.kt) |
| **PDF & Thermal Receipt Printing** | Multi-size PDF generation (`A4`, `A5`, `80MM`, `58MM`, `50MM`) with built-in Sai Infotech logo (or custom override), dynamic title (`GST INVOICE` when tax > 0, clean `INVOICE` for Non-GST bills — never mentioning `"Non-GST"`), conditional GST breakdown, amount in words, **UPI QR + UPI ID block**, and bank details; direct **Bluetooth SPP**, **TCP/IP (port 9100)**, and **Wi-Fi / System Print** thermal printing with 203 DPI Floyd-Steinberg dithered logo, sharp non-dithered UPI QR raster, `GS v 0` 32-row raster banding (`CONFIG-1`/`IMAGE`), and ESC/POS text (`CONFIG-2`). | [InvoicePdfGenerator.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/util/InvoicePdfGenerator.kt), [BillPrinterManager.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/util/BillPrinterManager.kt), [UpiQrHelper.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/util/UpiQrHelper.kt), [PrinterViewModel.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/viewmodel/PrinterViewModel.kt) |
| **Continuous Cloud Auto-Sync & Backup** | Fully automatic two-way sync with **Neon PostgreSQL** across **all** entities (`products`, `inventory`, `customers`, `suppliers`, `invoices`, `quotations`, `expenses`, `purchases`, `invoice_payments`, `supplier_payments`) triggered at startup, login, foreground resume, every 30s, on network reconnect, and immediately on every local create/update/delete, with offline pending-change retry + full local SQLite & media ZIP backup/restore. | [NeonSyncManager.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/data/remote/NeonSyncManager.kt), [BackupRestoreRepository.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/data/repository/BackupRestoreRepository.kt) |

---

## 3. UI Screens & Layouts

All UI is built in **Jetpack Compose (Material 3)** with brand colors defined in [Color.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/theme/Color.kt) (`SaiPrimaryBlue`, `SaiOrange`) and built-in brand logo [sai_infotech_logo.webp](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/res/drawable-nodpi/sai_infotech_logo.webp).

| Screen Composable | File | Purpose | Key Inputs / Outputs |
| :--- | :--- | :--- | :--- |
| `LoginScreen` | [LoginScreen.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/screens/auth/LoginScreen.kt) | Branded sign-in gate displayed before app access when not authenticated. | Inputs: username (`saiinfotech`), password (`Samsung@123` with show/hide toggle), `Keep me signed in` checkbox. Output: authenticated session + immediate cloud sync. |
| `DashboardScreen` | [DashboardScreen.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/screens/dashboard/DashboardScreen.kt) | Clean Home KPI overview with Sai Infotech logo badge, low-stock alert banner, and quick-action tiles (**all cloud sync warning/error banners removed**). | Reads `DashboardMetrics`, `CompanySettings`; TopAppBar has quiet sync trigger, barcode scanner, and Settings shortcuts. |
| `InvoiceListScreen` | [InvoiceListScreen.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/screens/invoice/InvoiceListScreen.kt) | Searchable bill history with payment status badges (`PAID`, `PARTIAL`, `UNPAID`, `CANCELLED`). | Search query; actions: Open Detail, Print, Export PDF, Share, Cancel. |
| `CreateInvoiceScreen` | [CreateInvoiceScreen.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/screens/invoice/CreateInvoiceScreen.kt) | Bill creation form with **Customer Phone first (auto-fetches & auto-fills Name/Address/GSTIN from DB + tap suggestions)**, **GST Bill / Non-GST Bill** toggle (forces `0%` GST and hides tax chips/lines when Non-GST), Product Picker with inline **Create & Add** for missing items, Custom/Auto-Create Item dialog with live spell-correct & optional Opening Stock, payment mode, and printer selector. | Inputs: phone, customer, bill type (GST/Non-GST), items, qty/rate/GST, paid amount, payment mode, printer. Output: auto-saved customer, auto-created products, deducted stock, persisted `Invoice`, instant Neon sync + print/PDF. |
| `InvoiceDetailScreen` | [InvoiceDetailScreen.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/screens/invoice/InvoiceDetailScreen.kt) | Print-accurate visual invoice sheet (Sai Infotech / custom logo, clean `GST INVOICE` or `INVOICE` header without ever showing `"Non-GST"`, Bill To, itemized table, conditional CGST/SGST/IGST totals, amount in words, **UPI Payment QR + UPI ID card**, signature blocks). | Actions: Print, PDF Preview/Export, Share, Cancel Invoice. |
| `QuotationListScreen` | [QuotationListScreen.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/screens/quotation/QuotationListScreen.kt) | Searchable quotation list with status filter/badges. | Actions: Convert to Invoice, Print, Export PDF, Share, Delete (auto-synced to Neon). |
| `CreateQuotationScreen` | [CreateQuotationScreen.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/screens/quotation/CreateQuotationScreen.kt) | Quotation builder with **Customer Phone auto-fill**, **GST / Non-GST** tax toggle, inline **Create & Add** missing products with live spell-correction, validity days (`7`/`15`/`30`), terms, and printer selector. | Inputs: phone, customer, tax type, items, validity, terms, printer. Output: saved `Quotation` + auto-created inventory items + Neon sync. |
| `ProductListScreen` | [ProductListScreen.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/screens/product/ProductListScreen.kt) | Stock & Inventory dashboard with clean auto-sync strip (no alarming red errors), low-stock alerts, search, category filter chips, and **Manage Stock** dialog (`+Add`, `-Deduct`, `=Set Exact`, reorder level, unit cost). | Inputs: search, category, stock adjustments; triggers real-time Neon `inventory` sync. |
| `AddEditProductScreen` | [AddEditProductScreen.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/screens/product/AddEditProductScreen.kt) | Create or edit a product's pricing, HSN, barcode (with scanner launch), GST slab, stock, and low-stock alert, with **live spelling auto-correct preview**. | Inputs: product fields; outputs: spell-corrected Room + Neon `products`/`inventory` upsert. |
| `BarcodeScannerScreen` | [BarcodeScannerScreen.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/screens/product/BarcodeScannerScreen.kt) | Live CameraX + ML Kit barcode/QR scanner with manual barcode entry fallback. | Output: scanned barcode string routed to product lookup or product form. |
| `CustomerListScreen` | [CustomerListScreen.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/screens/customer/CustomerListScreen.kt) | Customer directory with add/edit dialog, outstanding balance display, and payment recording. | Inputs: customer details & payment receipts; auto-corrects spelling & syncs to Neon `customers` / `invoice_payments`. |
| `SupplierListScreen` | [SupplierListScreen.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/screens/supplier/SupplierListScreen.kt) | Supplier directory with add/edit dialog, payables tracking, and supplier payments. | Inputs: supplier details & payouts; auto-corrects spelling & syncs to Neon `suppliers` / `supplier_payments`. |
| `ExpenseListScreen` | [ExpenseListScreen.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/screens/expense/ExpenseListScreen.kt) | Expense ledger with date/category filters, payment modes, and add/delete controls. | Inputs: title, category, amount, payment method, notes; auto-corrects spelling & syncs inserts/deletions to Neon `expenses`. |
| `SettingsScreen` | [SettingsScreen.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/screens/settings/SettingsScreen.kt) | Business logo uploader, Neon PostgreSQL Cloud Server config (`Test Server` & `Sync Now`), Printers summary, Company/GST settings, **UPI Payment Details & QR Code uploader** (image upload + live auto-generated QR preview + UPI ID/Payee Name + toggle), Bank details, ZIP Backup/Restore, and **Account Session / Sign Out** card. | Inputs: business profile, logo image, UPI QR image & UPI ID, Neon URL/API key, backup URI, Sign Out action. |
| `PrinterSetupScreen` | [PrinterSetupScreen.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/screens/settings/PrinterSetupScreen.kt) | Dedicated Thermal & Network Printer configuration (`50MM`, `58MM`, `80MM`, `A4`, `A5`; `CONFIG-1`/`CONFIG-2`/`IMAGE`; font size; auto-print; cash drawer; disconnect-after-print; auto-cut; paired Bluetooth picker; Test Print). | Inputs: printer config; outputs: Room `printers` table + test receipt print. |
| Shared Dialogs | [PrinterDialogs.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/components/PrinterDialogs.kt) | `ChoosePrintSizeDialog`, `SelectedPrinterSelectorCard`, `SelectPrinterDialog`, `AddEditPrinterDialog`. | Reusable printer & paper-size selection UI across Settings, Bills, and Quotations. |

---

## 4. Data Storage & State Management

### Local Storage Layers
1. **Room SQLite Database** ([`AppDatabase`](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/data/database/AppDatabase.kt), file: `sai_infotech_billing.db`, **version 6**, WAL mode):
   - **15 Tables** defined in [Entities.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/data/entity/Entities.kt), queried via 15 DAOs in [Daos.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/data/dao/Daos.kt):
     - `company_settings` (includes `upiEnabled`, `upiId`, `upiName`, `upiQrPath` added via `MIGRATION_5_6`), `products`, `customers`, `suppliers`
     - `invoices`, `invoice_items` (FK cascade on `invoiceId`; Non-GST bills store `gstRate = 0.0`, `cgstAmount = sgstAmount = igstAmount = 0.0` so no extra column is required)
     - `quotations`, `quotation_items` (FK cascade on `quotationId`)
     - `purchase_invoices`, `purchase_items` (FK cascade on `purchaseId`)
     - `expenses`, `customer_payments`, `supplier_payments`, `stock_adjustments`, `printers`
   - Includes phone-digit customer lookup query (`CustomerDao.findCustomersByPhoneDigitsSync`) and full sync snapshot queries (`getAllQuotationsWithItemsSync`, `getQuotationByNumberSync`, etc.).
   - Type converters ([Converters.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/data/converter/Converters.kt)) serialize enums (`StateType`, `PaymentStatus`, `QuotationStatus`, `StockAdjustmentType`, `PrinterType`) as strings.
2. **SharedPreferences**:
   - `sai_auth_prefs` ([AuthManager.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/data/auth/AuthManager.kt)): Stores `is_logged_in` and `logged_in_username`.
   - `sai_neon_server_prefs` ([NeonConfigStore.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/data/remote/NeonConfigStore.kt)): Stores Neon `enabled`, `databaseUrl`, `apiKey`, `lastSyncedAt`, `lastSyncSummary`.
   - `printer_prefs` ([PrinterViewModel.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/viewmodel/PrinterViewModel.kt)): Stores `default_paper_size`.
3. **Internal App File Storage**:
   - `filesDir/media/company_logo_<timestamp>.png` — Uploaded custom company logo (max 512px PNG), with automatic fallback to `R.drawable.sai_infotech_logo`.
   - `filesDir/media/upi_qr_<timestamp>.png` — Uploaded custom UPI QR code image (max 512px PNG), with automatic ZXing dynamic UPI QR fallback when `upiId` is set.
   - `filesDir/invoices/` — Generated invoice/quotation PDFs (`*.pdf`, `*_58mm.pdf`, `*_80mm.pdf`) exposed via `FileProvider`.
   - User-selected `.zip` archive via Storage Access Framework (`BackupRestoreRepository`: bundles `.db`, `-wal`, `-shm`, and `media/` including both company logo and uploaded UPI QR image).

### State Management
- Reactive **unidirectional data flow**: Room DAOs emit Kotlin `Flow<T>` → ViewModels convert to `StateFlow<T>` via `stateIn(..., SharingStarted.WhileSubscribed(5000), ...)` → Compose screens collect via `collectAsState()`.
- Singleton [`NeonSyncManager`](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/data/remote/NeonSyncManager.kt) serializes sync operations with a Kotlin `Mutex`, tracks offline pending writes via `AtomicBoolean`, and coordinates debounced background auto-sync (`syncAllIfDue`).

> [!TIP]
> **Windows Desktop Equivalent**: Use local **SQLite** (e.g., `sqlite3` in Python, `Microsoft.Data.Sqlite` in C#, or `better-sqlite3` in Electron) for instant offline responsiveness + **JSON config file** in `%APPDATA%\SAI_INFOTECH_Billing\config.json` (or `.env`) for login session, Neon credentials, UPI QR/details, and printer preferences.

---

## 5. Networking & External APIs

### Cloud Database API: Neon PostgreSQL SQL-over-HTTPS
- **Client**: [`NeonPostgresClient`](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/data/remote/NeonPostgresClient.kt) using **OkHttp 5.3.2** + `org.json`.
- **Endpoint**: `POST https://<neon-pooler-host>/sql`
  - Configured host: `ep-soft-feather-bi3kuuci-pooler.c-5.ap-southeast-1.aws.neon.tech` (`neondb`, branch `production`).
- **Headers**:
  - `Content-Type: application/json`
  - `Neon-Connection-String: postgresql://<user>:<pass>@<host>/<db>?sslmode=require`
- **Request Formats**:
  - Single parameterized query: `{"query": "SELECT ... WHERE id = $1", "params": [1]}`
  - Atomic multi-statement transaction: `{"queries": [{"query": "...", "params": [...]}, ...]}`
- **Response Format**:
  - Single query: `{"command": "SELECT", "rowCount": N, "fields": [...], "rows": [{...}]}`
  - Transaction: `{"results": [<single-query-response>, ...]}`

### Auto-Sync Triggers (Replicate on Windows Desktop)
1. **App Startup & Login**: Full `syncAll()` immediately on launch / successful sign-in.
2. **Real-Time Write Push**: Every create/update/delete across Company Settings & UPI QR, Products, Stock, Customers, Suppliers, Invoices, Invoice Cancellations, Quotations, Quotation Status/Delete, Purchases, Expenses, Customer Payments, and Supplier Payments pushes asynchronously to Neon.
3. **Periodic Polling (`30s`)**: Background timer runs `syncAllIfDue(minIntervalMs = 25_000)` to pull changes created on other devices (Android ↔ Windows PC).
4. **Window Focus / Resume (`ON_RESUME`)**: Debounced sync (`10s` cooldown) whenever the user switches back to the app.
5. **Network Reconnect**: OS network availability callback triggers `syncAllIfDue(forceIfPending = true)` so queued offline writes flush immediately when internet returns.
6. **Live Phone Lookup**: `fetchCustomerByPhone()` queries Neon `customers` directly on cache miss when typing a 7+ digit phone number during billing/quotation.

### Remote PostgreSQL Schema (Shared Between Android & Windows PC)
| Remote Table | Unique / PK Constraint | Synced Columns & Direction |
| :--- | :--- | :--- |
| `company_settings` | `PK(id)` (`id = 1`) | Auto-created via `CREATE TABLE IF NOT EXISTS`: `business_name`, `gstin`, `address`, `phone`, `email`, `invoice_prefix`, `quotation_prefix`, `default_gst_rate`, `terms_and_conditions`, `bank_details_enabled`, `bank_name`, `account_number`, `ifsc_code`, `branch`, **`upi_enabled`**, **`upi_id`**, **`upi_name`**, **`upi_qr_base64`** (Base64 PNG of uploaded UPI QR image), `updated_at` (**2-way + instant push on save/upload/remove**) |
| `deleted_records` | `PK(entity_type, record_key)` | Auto-created via `CREATE TABLE IF NOT EXISTS`: `entity_type` (`product`, `customer`, `supplier`, `invoice`, `quotation`, `expense`), `record_key` (normalized lowercase key / phone key / expense fingerprint), `deleted_at` (**Cross-device delete tombstones: written on every delete so all other devices purge the deleted record locally and never re-upload it; cleared automatically if a record with the same key is re-created**) |
| `products` | `PK(id)`, `UNIQUE(name)` | `name`, `last_rate`, `barcode`, `updated_at` (**2-way + instant push/delete + tombstone propagation**) |
| `inventory` | `PK(id)`, `UNIQUE(product_name)` | `product_name`, `stock_qty`, `reorder_level`, `unit`, `unit_cost`, `updated_at` (**2-way + instant push/delete + tombstone propagation**) |
| `customers` | `PK(id)`, `UNIQUE(phone_key)` | `phone_key`, `phone`, `name`, `address`, `gstin`, `updated_at` (**2-way + instant push/delete + live phone lookup + tombstone propagation**) |
| `suppliers` | `PK(id)`, `UNIQUE(name)` | `name`, `phone`, `gstin`, `address`, `notes` (**2-way + instant push/delete + tombstone propagation**) |
| `invoices` | `PK(id)`, `UNIQUE(invoice_no)` | `invoice_no`, `invoice_date` (`dd-MM-yyyy`), `customer*`, `bill_type`, `payment_mode`, `subtotal`, `gst`, `total`, `notes`, `items` (JSON array `[{"description","qty","rate","amount"}]`), `tax_rate`, `tax_mode`, `discount_pct`, `discount_amount` (**2-way + instant push + cancellation sync + permanent delete with tombstone propagation**) |
| `quotations` | `PK(id)`, `UNIQUE(quotation_no)` | Auto-created via `CREATE TABLE IF NOT EXISTS`: `quotation_no`, `quotation_date`, `validity_date`, `customer*`, `tax_mode`, `subtotal`, `discount_amount`, `gst`, `total`, `status`, `terms`, `items`, `updated_at` (**2-way + instant push/status/delete + tombstone propagation**) |
| `expenses` | `PK(id)` | `expense_date`, `category`, `description`, `amount`, `payment_mode`, `notes` (**2-way + instant push/delete + tombstone propagation**) |
| `purchases` | `PK(id)`, `UNIQUE(purchase_no)` | `purchase_no`, `purchase_date`, `supplier_*`, `product_name`, `quantity`, `unit_cost`, `total`, `payment_mode`, `notes` (**instant push + stock sync**) |
| `invoice_payments` | `PK(id)` | `invoice_no`, `payment_date`, `amount`, `payment_mode`, `reference`, `notes` (**instant push on customer payment**) |
| `supplier_payments` | `PK(id)` | `supplier_name`, `payment_date`, `amount`, `payment_mode`, `reference`, `notes` (**instant push on supplier payment**) |
| `app_users` | `PK(id)` | Present in Neon schema for multi-user PC Billing accounts (local built-in default: `saiinfotech` / `Samsung@123`). |

### Local Network Sockets
- **Direct Raw TCP/IP Printer Printing**: Raw socket (`java.net.Socket`, default port `9100`, 5s timeout) in [`BillPrinterManager`](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/util/BillPrinterManager.kt) sending ESC/POS & `GS v 0` raster bytes directly to LAN/Wi-Fi thermal printers.

> [!TIP]
> **Windows Desktop Equivalent**: Connect directly to Neon PostgreSQL via standard **TCP PostgreSQL driver** (`psycopg` / `psycopg2` in Python, `Npgsql` in C#, or `pg` in Node/Electron) using the exact same `DATABASE_URL` — or use Neon's `/sql` HTTPS API if corporate firewalls block port `5432`.

---

## 6. Third-Party Libraries & Native Code

Defined in [libs.versions.toml](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/gradle/libs.versions.toml) and [app/build.gradle.kts](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/build.gradle.kts):

| Category | Android Dependency | Native `.so` Bundled? | Windows Desktop Replacement |
| :--- | :--- | :--- | :--- |
| **UI Framework** | Jetpack Compose BOM (`2026.05.01`), Material 3, Navigation 3, Adaptive | No (JVM/Android UI) | Python (`PySide6` / `CustomTkinter` / `Tkinter`), C# (`WPF`/`WinUI 3`), Electron, or Compose Multiplatform for Desktop |
| **Local Database** | Room (`2.8.4`) + KSP compiler | Uses Android system `libsqlite.so` | `sqlite3` (Python stdlib), `SQLAlchemy`, `Microsoft.Data.Sqlite`, or `better-sqlite3` |
| **Networking & JSON** | OkHttp (`5.3.2`), Retrofit (`3.0.0`), Moshi (`1.15.2`), `org.json` | No | `psycopg` / `requests` / `httpx` (Python), `Npgsql` / `HttpClient` (C#), `pg` (Node) |
| **Image Loading** | Coil Compose (`2.7.0`) | No | `Pillow (PIL)` (Python), `System.Drawing` / `SkiaSharp` (C#), Canvas/Sharp (Node) |
| **Barcode Scanning & UPI QR Generation** | ML Kit Barcode Scanning (`17.3.0`), CameraX (`1.6.1`), ZXing Core (`3.5.4` — actively used in [`UpiQrHelper`](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/util/UpiQrHelper.kt) for dynamic UPI QR encoding) | **Yes** (`libbarhopper_v3.so` via ML Kit AAR) | **USB/Bluetooth HID Barcode Scanner** (types directly into focused text field + `Enter`) or OpenCV + `pyzbar`; for UPI QR generation use `qrcode[pil]` / `segno` (Python), `QRCoder` (C#), or `qrcode` (Node) |
| **Spell-Correction & Fuzzy Matching** | Pure Kotlin [`TextAutoCorrector`](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/util/TextAutoCorrector.kt) (zero external deps) | No | Direct 1:1 port of dictionary + acronym rules + Levenshtein matcher (or `rapidfuzz` in Python / `FuzzySharp` in C#) |
| **Preferences** | DataStore (`1.2.1`) / `SharedPreferences` | No | JSON / INI / `.env` config file in `%APPDATA%` |
| **Unused/Optional Deps in Gradle** | `play-services-location`, `accompanist-permissions`, `retrofit` (not actively invoked in Kotlin code) | Play Services stubs | Omit on Windows |

- **Custom NDK/C++ Code**: **None** — this project contains **zero** custom `cpp/`, `CMakeLists.txt`, or `jniLibs/` source files. The only `.so` binaries inside the APK come from transitive AARs (primarily ML Kit barcode scanning).

---

## 7. Android-Specific Hardware / OS Dependencies & Windows Alternatives

| Android Feature / API | Where Used | Windows Desktop (`.exe`) Replacement |
| :--- | :--- | :--- |
| **Bluetooth Classic RFCOMM / SPP (`BluetoothAdapter`, `BluetoothSocket`, `BLUETOOTH_CONNECT`/`SCAN`)** | [BillPrinterManager.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/util/BillPrinterManager.kt), [PrinterSetupScreen.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/screens/settings/PrinterSetupScreen.kt) | Pair Seznik/thermal printer in Windows Bluetooth Settings (exposes a virtual **COM port**, e.g. `COM4`) or install Windows USB/BT printer driver → write ESC/POS & `GS v 0` bytes via `pyserial` (`COMx`), **Win32 Print Spooler (`win32print.WritePrinter` RAW mode)**, or `python-escpos`. |
| **Android `PrintManager` & `PrintDocumentAdapter`** | [BillPrinterManager.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/util/BillPrinterManager.kt) | Windows Print Spooler (`win32print` / `ShellExecute("print")` / SumatraPDF silent print / WPF `PrintDialog`). |
| **Android `PdfDocument` + `android.graphics.Canvas`** | [InvoicePdfGenerator.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/util/InvoicePdfGenerator.kt) | **ReportLab** / **WeasyPrint** (Python — note your existing v14 PC script uses ReportLab + `DejaVuSans.ttf` for `₹` support!), **QuestPDF** (C#), or **Puppeteer/PDFKit** (Node). |
| **Android `Bitmap` Floyd-Steinberg Dithering & Crisp QR Raster** | [BillPrinterManager.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/util/BillPrinterManager.kt), [UpiQrHelper.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/util/UpiQrHelper.kt) | `Pillow` (`img.convert("1", dither=Image.Dither.FLOYDSTEINBERG)` for logos; **nearest-neighbor `Image.NEAREST` + sharp threshold without dithering** for UPI QR codes so thermal receipts remain 100% scannable) + `GS v 0` 32-row banding. |
| **`ConnectivityManager.NetworkCallback` & Activity `ON_RESUME` Auto-Sync** | [NeonSyncManager.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/data/remote/NeonSyncManager.kt), [MainActivity.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/MainActivity.kt) | Background worker thread / `QTimer` (`30s` polling) + Window Focus-In event (`WM_ACTIVATE` / `<FocusIn>`) + lightweight TCP/HTTPS reachability retry when `hasPendingLocalChanges` is set. |
| **CameraX + ML Kit Barcode Scanner (`CAMERA` permission)** | [BarcodeScannerScreen.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/screens/product/BarcodeScannerScreen.kt) | Standard **USB/2.4GHz HID Barcode Scanner** acting as keyboard input on the search/add-item field (recommended for billing desks), with optional webcam support via `opencv-python` + `pyzbar`. |
| **Storage Access Framework (`GetContent`, `CreateDocument`, `OpenDocument`) & `FileProvider` Share Intents** | [SettingsScreen.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/screens/settings/SettingsScreen.kt), [InvoiceDetailScreen.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/ui/screens/invoice/InvoiceDetailScreen.kt) | Native Windows File Dialogs (`tkinter.filedialog` / `QFileDialog` / `OpenFileDialog`) for logo upload, UPI QR image upload, and ZIP backup/restore; `os.startfile()` / Explorer reveal / WhatsApp Web sharing for PDFs. |
| **Runtime Permissions & Edge-to-Edge Window Insets** | [MainActivity.kt](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/MainActivity.kt), [AndroidManifest.xml](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/AndroidManifest.xml) | Not required on Windows desktop; replace bottom navigation bar with a persistent **left sidebar + keyboard shortcuts** (`F1` New Bill, `F2` Stock, `Ctrl+P` Print, `Ctrl+S` Save). |

---

## 8. Exact UI Design System & Screen-by-Screen Visual Blueprint ("Same UI" Specification)

To make the Windows `.exe` look and feel **identical** to the Android app, replicate these exact visual tokens, component proportions, and screen layouts verbatim.

### 8.1 Exact Brand Color Palette (Light & Dark Tokens)

| Token Name | Hex Code | Usage Across UI |
| :--- | :--- | :--- |
| `SaiPrimaryBlue` | `#1A365D` | Top header bar, primary buttons, section titles, primary headings, active text, Login top gradient |
| `SaiPrimaryBlueDark` | `#0F2942` | Deep accent / dark mode primary surfaces |
| `SaiPrimaryBlueLight` | `#2B4C7E` | Subtle hover / secondary blue accents |
| `SaiPrimaryBlueContainer` | `#E2E8F0` | Soft slate-blue container for logo frames, qty steppers, Quick Action tiles, info pills |
| `SaiOrange` | `#ED8936` | Primary CTA buttons (`Login`, `Save & Print`, `Save Settings`, `Setup`), active filter chips, selected nav icons, checked switches |
| `SaiOrangeDark` | `#DD6B20` | Hover state for orange buttons, dark orange badges |
| `SaiOrangeLight` | `#FBD38D` | Soft accent highlights |
| `SaiOrangeContainer` | `#FEEBC8` | Top bar subtitles, active nav indicator pill, Low Stock Alert card background, orange Quick Action tiles, `DEFAULT` printer badge |
| `StockNormalGreen` | `#38A169` | Grand Total amounts, Sales Today / Net Profit / To Receive accents, `PAID` badge, "Auto-filled from database" checkmark |
| `StockLowRed` | `#E53E3E` | Low Stock Alert icon/title, `To Pay` / negative profit, Delete / Sign Out buttons, error banners |
| `SurfaceLight` (App BG) | `#F8FAFC` | Main window/page background behind cards (`#EFF3F8` behind printed bill preview sheet) |
| `CardSurface` | `#FFFFFF` | All content cards (`12px–14px` corner radius, subtle `2px` drop shadow or `1px solid #E2E8F0`) |
| `TextPrimary` | `#1E293B` | Primary body text & card values (`#111827` on printed bill sheets) |
| `TextSecondary` | `#64748B` / `#6B7280` | Subtitles, labels, helper captions |
| `BillNavyHeader` | `#1F4E79` | Invoice / PDF table header background (`SL NO | Description | Qty | Rate | Amount`) |
| `BillDividerBrown` | `#8B5A2B` | Warm brown horizontal rule under invoice header & above `GRAND TOTAL` (`1.2px`) |
| `BillTableBorder` | `#C5CED6` | Crisp `0.8px–1px` borders around invoice table & UPI QR box |

### 8.2 Typography, Shapes & Spacing
- **Font Family**: Clean modern sans-serif (`Segoe UI` on Windows / `Inter` / `DejaVu Sans` for PDF `₹` Rupee glyph rendering).
- **Header Title**: `19–20px Bold` White (`#FFFFFF`) with `11–12px` subtitle in `#FEEBC8`.
- **Section Heading**: `15–16px Bold` `#1A365D`.
- **KPI Card Value**: `18–20px Bold` `#1E293B`; label `12px Medium` `#64748B`.
- **Card Corner Radius**: `12px` standard cards, `14px` dashboard KPI/action cards, `20px` login card.
- **Button Corner Radius**: `10px–12px`, height `44–52px`, bold `13–16px` text with leading icon.
- **Input Fields**: Outlined text inputs (`10–12px` corner radius, floating/top labels, leading icons for search/phone/user/lock, clear focus ring in `#1A365D`).
- **Spacing**: `16px` page padding, `12–14px` vertical card gap, `12px` grid gutter, `14px` internal card padding.

### 8.3 Window Shell & Navigation ("Same UI" Adapted Cleanly for Desktop)
- **Top App Bar (`56–64px`, `#1A365D`)**:
  - Left: Rounded `38×38px` white badge (`8px` radius, `3px` padding) containing the **Sai Infotech logo**, followed by **`SAI INFOTECH`** (`19px Bold White`) and **`GSTIN: 32GDEPR4446G1ZH`** (`11px #FEEBC8`).
  - Right: Subtle white icon buttons — **Sync** (shows small white spinner while syncing), **Barcode Search**, and **Settings (gear)**.
- **Primary Navigation (5 Main Tabs — exact same labels, icons & active pill styling)**:
  - Render as a sleek white left navigation rail/sidebar (`200px` wide, `#FFFFFF`, `1px solid #E2E8F0` right border) or bottom bar matching the Android app:
    1. **Home** (`Dashboard`)
    2. **Bills** (`ReceiptLong` — contains segmented top bar with `#ED8936` active pill chips: **`Bills`** | **`Quotations`**)
    3. **Products** (`Inventory2`)
    4. **Parties** (`People` — contains segmented top bar chips: **`Customers`** | **`Suppliers`**)
    5. **Expenses** (`AccountBalanceWallet`)
  - **Active Tab Styling**: Rounded `#FEEBC8` (`SaiOrangeContainer`) pill indicator, `#ED8936` (`SaiOrange`) icon, `#1A365D` (`SaiPrimaryBlue`) bold label. Inactive items in `#6B7280`.

### 8.4 Screen-by-Screen Visual Anatomy
1. **`LoginScreen` (Full-Window Branded Gate)**:
   - Full-window vertical gradient background: `#1A365D` (top) → `#0A3264` (mid) → `#F4F7FB` (bottom).
   - Centered column (max width `420px`):
     - `104×104px` white rounded square (`22px` radius) with **Sai Infotech logo**
     - **`SAI INFOTECH`** (`26px Bold White`, `1px` letter spacing) + **`Billing & Inventory Management`** (`13px #FEEBC8`)
     - White elevated card (`20px` radius, `22px` padding): **`Sign In`** (`20px Bold #1A365D`), `Username` outlined field (person icon), `Password` outlined field (lock icon + show/hide eye button), **`Keep me signed in`** orange checkbox (`#ED8936`), inline soft-red error pill on failure, full-width `52px` `#ED8936` **`Login`** button.
2. **`DashboardScreen` (Home — Clean, Zero Cloud Warning Banners)**:
   - Optional **Low Stock Alert** card (`#FEEBC8` background, `#E53E3E` warning icon & bold title, dark gray subtitle, clickable to Products).
   - **`Business Overview`** (`16px Bold #1A365D`) + **2×3 KPI Metric Grid** (or 3×2 on wide desktop):
     - `Sales Today` (green icon circle) | `Monthly Sales` (blue icon circle)
     - `Net Profit (Month)` (green/red) | `Expenses (Month)` (orange)
     - `To Receive` (green) | `To Pay` (red)
     - Each `MetricCard`: white `14px` rounded card, top row = gray label + `28px` tinted circular icon badge, bottom = `18px Bold` `₹` value.
   - **`Quick Actions`** (`16px Bold #1A365D`) + **2×3 Action Tile Grid** (alternating `#FEEBC8`/`#ED8936` and `#E2E8F0`/`#1A365D` tiles):
     - `New Bill` | `New Quotation` | `Add Product` | `Scan Barcode` | `Inventory` | `Customers`.
3. **`CreateInvoiceScreen` & `CreateQuotationScreen`**:
   - Clean vertical stack of white `12px` rounded cards (`max-width: 960px` centered or 2-column desktop split: Left = Customer + Items, Right = Summary + Printer + Actions):
     - **Card 1 — Bill & Customer Details**: `[Select Customer (#1A365D)]` `[New Customer (outlined)]`, `Invoice Number`, **`Customer Phone (auto-fills details from DB)`** with phone icon, live green checkmark + `"Auto-filled from database: <Name>"` supporting text, and clickable `#E2E8F0` suggestion list; `Customer Name`, `Customer Address`, `Customer GSTIN`; **Bill Type FilterChips** (`GST Bill` `#1A365D` | `Non-GST Bill` `#ED8936`); conditional `Intra-State (CGST+SGST)` | `Inter-State (IGST)` chips (hidden when Non-GST).
     - **Card 2 — Bill Items**: `[Add Product (#1A365D)]` `[Custom Item (outlined)]`; each item row shows bold blue product name, subtle `HSN • GST X%` meta (GST hidden in Non-GST mode), right-aligned bold line total, red delete icon, `#E2E8F0` `- qty +` pill stepper, `Rate` field, and `Disc ₹` field.
     - **Card 3 — Tax/Bill & Payment Summary**: `Sub Total`, `Discount`, conditional `CGST/SGST` or `IGST` (omitted in Non-GST), bold green **`Grand Total`**, orange `Payment Mode` chips (`Cash`, `UPI`, `Card`, `Bank Transfer`, `Credit`), `Amount Paid`, `[Full Paid]` `[Unpaid (Credit)]` quick buttons, `Notes`.
     - **Card 4 — Printer Selector Card**: displays active printer icon, name, type/paper size, and `Change` button.
     - **Action Row**: `[Save (outlined)]` `[PDF (#1A365D)]` `[Save & Print (#ED8936)]`.
4. **`InvoiceDetailScreen` & A4/A5 PDF Layout (Exact Match)**:
   - White invoice sheet on `#EFF3F8` canvas:
     - **Header**: Left `54–62px` **Sai Infotech logo** + bold business name, address, phone, GSTIN | Right bold **`GST INVOICE`** (or **`INVOICE`** for Non-GST — **NEVER `"Non-GST"`**), `Invoice: ...`, `Date: dd-MM-yyyy`.
     - Warm brown `#8B5A2B` horizontal divider (`1.2px`).
     - **`Bill To:`** customer name, address, phone, and customer GSTIN (only if non-blank).
     - **5-Column Bordered Table** (`#C5CED6` borders, `#1F4E79` navy header with white text & white vertical dividers): `SL NO | Description | Qty | Rate | Amount`.
     - Right-aligned totals (`Subtotal`, optional `Discount`, conditional `CGST/SGST` or `IGST` only when GST > 0, `#8B5A2B` divider, bold **`GRAND TOTAL`**).
     - Bold **`Amount in Words:`** & **`Payment Mode:`**.
     - **UPI Payment Box** (if enabled in Settings): `#F8FAFC` card with `#C5CED6` border containing crisp `72–76px` UPI QR code on left + **`Scan & Pay via UPI`**, `UPI ID: ...`, `Payee: ...` on right.
     - Centered `Thank you for your business!`, followed by `Customer Signature` (left) and `For SAI INFOTECH / Authorised Signature` (right).
5. **50mm / 58mm / 80mm Thermal Receipt Layout**:
   - Centered dithered **Sai Infotech logo** → bold uppercase Business Name, Address, Tel, Email, GSTIN → centered **`INVOICE`** (never `"Non-GST"`) → Date/Time, Invoice No, Bill To → dashed divider → 4-column `ITEM | QTY | PRICE | TOTAL` → item name line 1 + qty/price/total line 2 → dashed divider → right-aligned subtotal → `Items :`, `Sub Total :`, optional `Discount :`, conditional `CGST`/`SGST`/`IGST` → large bold centered `Total : ₹...` → `Payment Mode` → dashed divider → **`Scan & Pay via UPI`** + centered sharp non-dithered QR + `UPI: <id>` → dashed divider → `Thank You`.
6. **`SettingsScreen` & `PrinterSetupScreen`**:
   - Stacked white `12px` cards: **Business Logo**, **Cloud Database (Neon PostgreSQL)**, **Printers & Paper Size (`A4`/`A5`/`80MM`/`58MM`/`50MM`)**, **Business Profile**, **Invoice & Tax Defaults**, **UPI Payment Details & QR Code** (toggle, `90×90px` QR preview box, `Upload/Change UPI QR`, `Remove QR Image`, `UPI ID`, `UPI Payee Name`), **Bank Details**, **Data Backup & Restore (ZIP)**, full-width `#ED8936` **`Save Settings`** button, and **Account Session (`Sign Out`)** card.

---

## 9. Ready-to-Use Master Prompt (Build Windows `.exe` With the Exact Same UI)

Copy and paste the prompt below directly into any AI coding assistant to build the Windows desktop `.exe` with **100% UI & feature parity**:

````markdown
Build a standalone Windows Desktop application packaged as a single `.exe` for **SAI INFOTECH Billing & Inventory Management** that matches the exact UI, colors, layout, branding, features, and live Neon PostgreSQL database of our Android app.

### 1. Stack & Packaging
- Build with **Python 3.12+ + PySide6 (Qt6)** (modern QSS styling matching Material 3 cards/chips/elevations) — OR **Kotlin Compose Multiplatform Desktop** — and include a PyInstaller build script (`--onefile --windowed --icon=sai_infotech_logo.ico`) to produce `SAI_INFOTECH_Billing.exe`.
- Libraries: `PySide6`, `psycopg[binary]` (or Neon HTTPS `/sql`), `sqlite3` (offline-first local cache), `reportlab` (with `DejaVuSans.ttf` for `₹` symbol), `Pillow`, `qrcode[pil]`, `pyserial`, `pywin32` (`win32print` RAW ESC/POS printing).

### 2. EXACT Same UI & Design System (Must Match Pixel-for-Pixel Style)
- **Brand Colors**:
  - Primary Deep Blue: `#1A365D` (Top bar, primary buttons, headings, table accents)
  - Blue Container: `#E2E8F0` (Quick action cards, qty steppers, logo frames)
  - Vibrant Orange: `#ED8936` (Login, Save & Print, Save Settings, active tabs/chips, checked toggles)
  - Soft Orange Container: `#FEEBC8` (Active nav pill, header subtitles, Low Stock Alert card, Quick Action tiles)
  - Success Green: `#38A169` (Grand Total, Sales Today, To Receive, PAID badge, auto-fill check)
  - Alert Red: `#E53E3E` (Low Stock alert, To Pay, Delete, Sign Out)
  - App Background: `#F8FAFC` | Cards: `#FFFFFF` (`12–14px` rounded corners, subtle border `#E2E8F0` / shadow)
  - Invoice Table Header: `#1F4E79` | Warm Brown Divider: `#8B5A2B` | Table Borders: `#C5CED6`
- **Branding**: Bundle the Sai Infotech logo (`sai_infotech_logo.png` / `.ico`) for window icon, login card badge (`104×104px`), top app bar badge (`38×38px`), A4/A5 PDFs, and thermal receipts.
- **Login Screen**: Full-window vertical gradient (`#1A365D` → `#0A3264` → `#F4F7FB`), centered white logo badge + `SAI INFOTECH` + `Billing & Inventory Management`, elevated `20px` rounded white Sign In card with Username, Password (with show/hide toggle), orange `Keep me signed in` checkbox, and full-width `#ED8936` `Login` button.
  - Built-in credentials: username `saiinfotech` (case/space-insensitive), password `Samsung@123` (exact match).
- **Main Shell**:
  - `#1A365D` top bar with Sai Infotech logo badge, business name, `GSTIN`, and quiet right-aligned icon buttons (Sync spinner, Barcode Search, Settings).
  - Clean white navigation rail with the exact 5 sections (**Home**, **Bills**, **Products**, **Parties**, **Expenses**) using `#FEEBC8` active pill, `#ED8936` active icon, and `#1A365D` active label.
  - **Bills** section has `#1A365D` sub-tab bar with orange `#ED8936` pill chips: `Bills` | `Quotations`.
  - **Parties** section has sub-tab chips: `Customers` | `Suppliers`.
- **Dashboard (Home)**: Clean UI with **NO cloud sync warning/error banners**. Shows clickable `#FEEBC8` Low Stock Alert banner (when low stock > 0), `Business Overview` 6 KPI cards (`Sales Today`, `Monthly Sales`, `Net Profit (Month)`, `Expenses (Month)`, `To Receive`, `To Pay` with tinted circular icon badges), and `Quick Actions` 6 colorful tiles (`New Bill`, `New Quotation`, `Add Product`, `Scan Barcode`, `Inventory`, `Customers`).

### 3. Core Functional Requirements (100% Parity with Android)
1. **Shared Live Neon PostgreSQL Auto-Sync & Cross-Device Delete Propagation**:
   - Connect to our Neon PostgreSQL `DATABASE_URL` (`neondb`) with local SQLite offline cache.
   - Auto-sync automatically on startup, login, window focus, every 30 seconds, on network reconnect, and immediately after every create/update/delete across ALL tables: `company_settings` (including `upi_enabled`, `upi_id`, `upi_name`, `upi_qr_base64` uploaded QR PNG), `deleted_records`, `products` (including `barcode`), `inventory`, `customers`, `suppliers`, `invoices`, `quotations`, `expenses`, `purchases`, `invoice_payments`, `supplier_payments`.
   - **Cross-Device Global Delete (`deleted_records` tombstones)**: Whenever any Bill/Invoice, Product, Customer, Supplier, Quotation, or Expense is deleted on ANY device, atomically write a tombstone `(entity_type, record_key)` to `deleted_records` AND `DELETE` the row from Neon (queueing offline deletes locally until reconnect). During every sync, every device reads `deleted_records`, purges matching local SQLite records immediately, and NEVER re-uploads deleted rows back to Neon. Re-creating an item with the same key clears its tombstone from `deleted_records`.
2. **Phone-Number Customer Auto-Fill**:
   - In `Create Bill` and `Create Quotation`, place **Customer Phone** before Customer Name.
   - Typing 3+ digits displays clickable matching customer suggestions; typing 7+ digits auto-fetches from local SQLite + live Neon `customers` table (matching across `+91`, leading `0`, spaces, hyphens) and auto-fills **Name, Address, and GSTIN** with a green checkmark indicator.
3. **Auto-Create Inventory + Spelling Auto-Correction**:
   - Port our `TextAutoCorrector` dictionary (140+ IT/hardware/billing typos like `wirless keybord` → `Wireless Keyboard`, preserving acronyms `USB`, `SSD`, `NVMe`, `HDMI`, `UPS`, `CCTV`, `256GB`) and Levenshtein fuzzy matcher (guarding numeric capacities like `128GB` vs `256GB`).
   - Whenever a custom/unlisted item is added in Billing, Quotations, or Purchases, automatically create it in `products` + `inventory`, manage stock deduction (`max(0, stock - qty)` on bill, restore on cancel), and sync to Neon immediately.
4. **GST & Non-GST Bill / Quotation Option (CRITICAL PRINT RULE)**:
   - Include **`GST Bill`** / **`Non-GST Bill`** toggle chips in Create Bill & Create Quotation.
   - When **Non-GST** is selected: hide Intra/Inter-State chips, force `0%` GST on all items (`CGST = SGST = IGST = 0`), hide tax lines in summary.
   - **CRITICAL**: When printing or exporting PDF (A4, A5, 50mm, 58mm, 80mm, Thermal ESC/POS, or Bill Details), **NEVER print `"Non-GST"` or `"NON-GST"` anywhere**. Print it completely normally using clean title **`INVOICE`** (instead of `GST INVOICE`), omit zero CGST/SGST/IGST rows, and omit blank customer GSTIN.
5. **UPI Payment Details & QR Code in Settings (Synced in Neon DB)**:
   - Settings includes a **UPI Payment Details & QR Code** card: toggle `Show UPI QR / Details on Bills`, `Upload / Change / Remove UPI QR Image` (saved as max 512px PNG), `UPI ID`, `UPI Payee Name`, and live QR preview.
   - Sync `upi_enabled`, `upi_id`, `upi_name`, and `upi_qr_base64` (Base64 PNG) two-way with Neon PostgreSQL table `company_settings` (`id = 1`) so uploading/editing UPI QR on Android or Windows instantly appears on both devices.
   - If an uploaded QR image exists, print it; otherwise if `UPI ID` is entered, auto-generate a scannable `upi://pay?pa=<upiId>&pn=<payee>&cu=INR&am=<grandTotal>&tn=<invoiceNo>` QR code.
   - Render the UPI QR + `Scan & Pay via UPI` + `UPI ID` cleanly on A4/A5 PDFs, 50mm/58mm/80mm thermal PDFs, ESC/POS thermal receipts (nearest-neighbor crisp threshold, NO dithering on QR), and the Bill Details preview screen.
6. **Multi-Format PDF & Thermal Printer Support**:
   - Print size selector: `A4`, `A5`, `80MM (3 inch)`, `58MM (2 inch)`, `50MM (2 inch)`.
   - Support Windows System Printers, USB/Bluetooth Thermal Printers (`win32print` RAW / COM port), and TCP/IP LAN Thermal Printers (port `9100`) with `CONFIG-1` (203 DPI bitmap raster with Floyd-Steinberg dithered logo, `GS v 0` 32-row bands, sharp non-dithered UPI QR) and `CONFIG-2` (ESC/POS text + raster logo/QR), plus Cash Drawer & Auto-Cut options.
7. **ZIP Backup/Restore & Settings Sign Out**:
   - Settings includes Business Logo upload, Neon Cloud Server config (`Test Server`, `Sync Now`), Printer Setup, Business Profile, Invoice/GST defaults, UPI QR & details, Bank Details, ZIP Backup/Restore (SQLite + media folder), and `Sign Out`.
````

---

## 10. Recommended Windows `.exe` Packaging Blueprint
1. **Shared Live Database**: Point the Windows `.exe` at the exact same Neon `DATABASE_URL` (`neondb`) with matching `30s` auto-sync, instant write-push, and `saiinfotech` / `Samsung@123` login so Windows PC and Android stay 100% synchronized across **Products, Inventory Stock, Customers, Suppliers, Invoices, Quotations, Purchases, Expenses, and Payments**.
2. **Feature Parity Checklist for Windows `.exe`**:
   - Exact same **SAI INFOTECH Deep Blue (`#1A365D`) + Vibrant Orange (`#ED8936`)** Material-style card UI
   - Login dialog (`saiinfotech` / `Samsung@123`) with Remember Me + Sign Out
   - Silent background auto-sync (no cloud error banners on the Home dashboard)
   - Customer Phone field first → auto-fetch & auto-fill Customer Name, Address, GSTIN from local SQLite + Neon DB
   - Auto-create missing products in Inventory on Bill/Quotation/Purchase + port of [`TextAutoCorrector`](file:///C:/Users/ABHINASH%20EASWAR/AndroidStudioProjects/MyApplication/app/src/main/java/com/example/myapplication/util/TextAutoCorrector.kt) spelling/fuzzy matcher
   - **UPI Payment Details & QR Code in Settings**: upload custom UPI QR image or auto-generate dynamic `upi://pay?pa=...&pn=...&cu=INR&am=...&tn=...` QR on A4/A5/Thermal PDFs and ESC/POS receipts
   - **Non-GST Bill & Quotation Toggle**: forces `0%` GST cleanly, and **NEVER prints `"Non-GST"`** anywhere on generated PDFs or receipts (uses clean **`INVOICE`** title, omits zero CGST/SGST/IGST lines and blank customer GSTIN, and prints normally)
   - Sai Infotech logo bundled for app `.ico`, UI header, A4/A5 PDFs, and 50mm/58mm/80mm thermal receipts
3. **Recommended Stack**:
   - **Option A (Fastest — matches your existing `SAI_INFOTECH_Billing_v14` Python project)**: Python 3.12+ + `PySide6` (for crisp exact-match QSS cards, chips & rounded buttons) + `psycopg[binary]` + `SQLite` offline cache + `ReportLab` + `Pillow` + `qrcode[pil]` + `pywin32` (`win32print` RAW ESC/POS) + `PyInstaller --onefile --windowed --icon=sai_infotech_logo.ico`.
   - **Option B (Single Codebase Shared with Android — Literal Identical Compose UI)**: **Kotlin Multiplatform + Compose Multiplatform for Desktop** (reuses ~85% of your actual Jetpack Compose screens, exact colors, ViewModels, `TextAutoCorrector`, `UpiQrHelper`, `NeonPostgresClient`, and `BillingFormatUtils`, packaged as a native Windows `.exe`/`.msi` via `jpackage`).

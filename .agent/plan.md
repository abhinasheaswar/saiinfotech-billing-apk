p;p;;# Project Plan

Develop a complete, professional, premium Android billing and business management application for SAI INFOTECH.

Company Details:
- Business Name: SAI INFOTECH
- GSTIN: 32GDEPR4446G1ZH
- Brand Colours: Premium Blue and Orange
- Platform: Android APK (Android mobile only, 100% offline single-device)

Key Features:
1. Professional Dashboard (Today's sales, monthly sales, total purchases, expenses, gross/net profit, outstanding balances, low-stock alerts, recent invoices/quotations).
2. GST Invoice Management (Auto numbering INV-2026-0001, customer selection/entry, multi-product single invoice, HSN, qty, price, discount, GST rates 0, 5, 12, 18, 28%, CGST/SGST/IGST, amount in words, payment status, invoice edit/cancel, sales returns/credit notes, A4 PDF generation, thermal printer, WhatsApp sharing).
3. Quotation Management (QUO-2026-0001, validity, T&C, PDF, WhatsApp share, convert accepted quotation to invoice in 1 click).
4. Product & Inventory Management (Add/edit/delete, categories, images, purchase/selling price, HSN, GST, opening stock, auto deduct/add stock, barcode gen/scan, low stock alerts, stock valuation, adjustment history).
5. Customer Management (Ledger, outstanding, transaction history, payment collection).
6. Supplier & Purchase Management (Supplier database, GSTIN, purchase invoices, payment status, ledger).
7. Expense Management (Daily expenses, categories, reports, monthly summary).
8. Business Reports (Daily/Monthly/Yearly sales, purchase, GST, stock, customer/supplier outstanding, expense, gross profit, net profit/loss, PDF export).
9. PDF Design (A4 PDF for invoices & quotations with logo, GSTIN 32GDEPR4446G1ZH, item table, GST breakup, amount in words, T&C, signature. Disabled bank details by default).
10. WhatsApp & Native Sharing (Share PDF to WhatsApp/other apps, save to storage offline).
11. Offline Room Database, Backup & Restore (ZIP format).
12. Application Settings (Company info, logo, GST, invoice/quotation prefix & numbering, default GST, PDF settings, backup/restore, PIN lock).
13. Tech Stack: Kotlin, Jetpack Compose, Room DB, Android PDF API/PdfDocument, Android Share Intent, Camera Barcode scanning, Premium Blue & Orange design.

## Project Brief

# Project Brief: SAI INFOTECH Billing & Business Management App

## Features
- **GST Invoice & Quotation Management**: Create, edit, and track GST-compliant invoices (auto-numbered, multi-product, CGST/SGST/IGST tax breakups) and quotations with one-click conversion to invoices.
- **Product & Inventory Management**: Catalog products with HSN codes, categories, pricing, and stock levels; includes barcode scanning and low-stock alerts.
- **Dashboard & Business Analytics**: Real-time overview of daily/monthly sales, gross/net profit, expenses, and outstanding balances.
- **PDF Generation & Native Sharing**: Generate professional A4 PDF invoices and quotations styled with brand colors (Premium Blue & Orange) and share via WhatsApp or native Android intents.
- **Customer & Supplier Ledger**: Manage customer/supplier profiles, outstanding balances, payment collections, and transaction histories.

## High-Level Tech Stack
- **Language**: Kotlin
- **UI Framework**: Jetpack Compose (using custom Premium Blue & Orange theme)
- **Navigation & Adaptive Strategy**: Jetpack Navigation 3 (state-driven) and Compose Material Adaptive library
- **Architecture & Asynchronous Execution**: Kotlin Coroutines, StateFlow, ViewModel, and Android Architecture Components
- **Local Persistence & Data Management**: Room Database (100% offline single-device data persistence with ZIP backup/restore)
- **Document & Hardware Integration**: Android `PdfDocument` API for A4 rendering, CameraX / ML Kit for barcode scanning, and Android Native Share Intent for offline WhatsApp/PDF sharing

## Implementation Steps
**Total Duration:** 5h 32m 11s

### Task_1_DatabaseAndCoreRepository: Build Room database schema, entity models (Products, Customers, Suppliers, Invoices, Items, Quotations, Expenses, Settings), DAOs, repositories, and ZIP backup/restore logic.
- **Status:** COMPLETED
- **Updates:** Built Room database schema with all 14 entities (CompanySettings, Product, Customer, Supplier, Invoice, InvoiceItem, Quotation, QuotationItem, PurchaseInvoice, PurchaseItem, Expense, CustomerPayment, SupplierPayment, StockAdjustment), DAOs with dashboard aggregate queries, AppDatabase with initial SAI INFOTECH pre-population, BillingRepository for stock/balance updates, and BackupRestoreRepository for ZIP backup/restore. Verified build succeeds.
- **Acceptance Criteria:**
  - Room database schema created for all domain entities
  - DAOs and repositories implemented for offline CRUD operations
  - ZIP backup and restore functionality implemented
  - Build passes
- **Duration:** 5h 32m 11s

### Task_2_ProductsCustomersAndSuppliersUI: Implement UI and ViewModels for Product & Inventory Management (with HSN, stock alerts, barcode scanning), Customer & Supplier Ledgers, and Expense Tracking.
- **Status:** IN_PROGRESS
- **Acceptance Criteria:**
  - Product catalog with HSN codes, categories, pricing, and stock alerts functional
  - Barcode scanning integration implemented using CameraX/ML Kit
  - Customer and Supplier management with ledgers and payment entry working
  - Expense recording UI complete
  - Build passes
- **StartTime:** 2026-12-10 10:03:10 IST

### Task_3_InvoiceQuotationAndPdfGeneration: Implement GST Invoice & Quotation creation UI, multi-product tax calculations (CGST/SGST/IGST), quotation conversion, and A4 PDF generation with native WhatsApp sharing.
- **Status:** PENDING
- **Acceptance Criteria:**
  - GST-compliant multi-item invoice creation with automatic tax calculations functioning
  - Quotation creation and one-click quotation-to-invoice conversion implemented
  - A4 PDF generation using Android PdfDocument API with Blue & Orange styling complete
  - WhatsApp and native intent PDF sharing working
  - Build passes

### Task_4_DashboardSecurityAndBranding: Implement Dashboard analytics screen (sales, profit, expenses, balances), PIN lock authentication, and application theme with SAI INFOTECH Blue & Orange branding.
- **Status:** PENDING
- **Acceptance Criteria:**
  - Dashboard displaying business analytics, daily/monthly sales, and balances implemented
  - PIN lock authentication flow and app lock settings complete
  - Custom Jetpack Compose theme applied with Premium Blue & Orange branding
  - Build passes and app does not crash

### Task_5_RunAndVerify: Perform full end-to-end verification of application stability, test all feature flows (billing, PDF generation, backup/restore, PIN lock), and confirm alignment with user requirements.
- **Status:** PENDING
- **Acceptance Criteria:**
  - App builds and runs successfully with zero crashes
  - Make sure all existing tests pass
  - Build pass
  - App does not crash
  - Critic agent verifies application stability, user requirements alignment, and UI fidelity

